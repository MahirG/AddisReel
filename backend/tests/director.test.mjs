import test from "node:test";
import assert from "node:assert/strict";
import {handleDirector} from "../director.js";
const owner={user:{id:1,email:"yenedeen@gmail.com"}};
const req=(path,opts)=>new Request("https://studio.test"+path,opts);
const call=(r,env,access=owner)=>handleDirector(r,env,new URL(r.url),access);
test("director private actions reject non-owner without touching storage",async()=>{
 const r=await call(req("/v1/admin/studio-preview/movie-a/1"),{}, {user:{id:2,email:"other@example.test"}});
 assert.equal(r.status,403);
});
test("director preview serves only fixed MP4 paths, no public caching",async()=>{
 const keys=[];
 const env={DB:{prepare:()=>({bind:()=>({first:async()=>({number:1})})})},MEDIA:{head:async k=>{keys.push(k);return {size:4}},get:async k=>{keys.push(k);return {size:4,body:new Uint8Array([1,2,3,4])}}}};
 const res=await call(req("/v1/admin/studio-preview/movie-a/1"),env);
 assert.equal(res.status,200);assert.equal(res.headers.get("cache-control"),"private, no-store");
 assert.deepEqual(keys,["series/movie-a/episodes/1/source.mp4","series/movie-a/episodes/1/source.mp4"]);
 assert.equal((await call(req("/v1/admin/studio-preview/movie-a/10001"),env)).status,400);
});
test("draft deletion needs explicit confirmation and refuses existing media",async()=>{
 const r=req("/v1/admin/studio-drafts/movie-a",{method:"DELETE",body:JSON.stringify({confirm:"DELETE_EMPTY_DRAFT"})});
 const env={DB:{prepare:sql=>{assert.match(sql,/sqlite_master/);return {all:async()=>({results:[{name:"episodes",sql:"CREATE TABLE episodes(series_id TEXT)"},{name:"title_rights",sql:"CREATE TABLE title_rights(series_id TEXT)"}]})}}},MEDIA:{list:async()=>({objects:[{key:"existing"}]})}};
 assert.equal((await call(r,env)).status,409);
 assert.equal((await call(req("/v1/admin/studio-drafts/movie-a",{method:"DELETE",body:"{}"}),{})).status,400);
});
test("empty draft deletion uses guarded SQL and never deletes media",async()=>{
 let write="";
 const env={DB:{prepare:sql=>sql.includes("sqlite_master")?{all:async()=>({results:[{name:"episodes",sql:"CREATE TABLE episodes(series_id TEXT)"},{name:"title_rights",sql:"CREATE TABLE title_rights(series_id TEXT)"},{name:"viewer_saves",sql:"CREATE TABLE viewer_saves(series_id TEXT)"}]})}:{bind:id=>({run:async()=>{assert.equal(id,"empty");write=sql;return {meta:{changes:1}}}})}},MEDIA:{list:async()=>({objects:[],truncated:false})}};
 const r=await call(req("/v1/admin/studio-drafts/empty",{method:"DELETE",body:JSON.stringify({confirm:"DELETE_EMPTY_DRAFT"})}),env);
 assert.equal(r.status,200);assert.match(write,/status='draft' AND licensed=0 AND poster_key IS NULL/);assert.match(write,/NOT EXISTS \(SELECT 1 FROM "viewer_saves"/);
});

test("episode deletion is guarded and requires explicit confirmation",async()=>{
 const path="/v1/admin/studio-drafts/movie-a/2";
 const make=confirm=>req(path,{method:"DELETE",body:JSON.stringify({confirm})});
 assert.equal((await call(make(""),{})).status,400);
 let write="",args=[];
 const schema=["studio_removed_episodes","upload_draft_requests","publication_video_keys","video_processing_jobs","video_jobs","viewer_coin_ledger","episode_release_schedules"].map(name=>({name,sql:"CREATE TABLE "+name+"(series_id TEXT,episode_number INTEGER)"}));
 const env={DB:{prepare:sql=>sql.includes("sqlite_master")?{all:async()=>({results:schema})}:{bind:(...a)=>({run:async()=>{write=sql;args=a;return {meta:{changes:1}}}})}}};
 const res=await call(make("DELETE_DRAFT_EPISODE"),env);
 assert.equal(res.status,200);assert.deepEqual(args,["movie-a",2]);
 assert.match(write,/status='draft' AND licensed=0/);assert.match(write,/publication_video_keys/);assert.match(write,/viewer_coin_ledger/);assert.match(write,/status='processing'/);assert.equal((await res.json()).mediaRetained,true);
});
