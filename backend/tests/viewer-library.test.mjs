import test from "node:test";
import assert from "node:assert/strict";
import {handleViewerLibrary} from "../viewer-library.js";
const env={VIEWER_ACCOUNTS_ENABLED:"1",VIEWER_LIBRARY_ENABLED:"1",SUPABASE_VIEWER_ENABLED:"1"};
const key="a".repeat(64),uid="b".repeat(64);
function invoke(path,options={},e=env){
 const request=new Request("https://example.test/v1/viewer/library"+path,options);
 return handleViewerLibrary(request,e,new URL(request.url),async()=>true);
}
test("library disabled by default and unauthorized reads fail closed",async()=>{
 assert.equal((await invoke("",{},{})).status,503);
 assert.equal((await invoke("")).status,401);
});
test("authenticated library mutations use resolved viewer, not client supplied viewer ID",async()=>{
 const writes=[];
 const DB={prepare(sql){return {sql,bind(...args){this.args=args;return this;},async first(){
 if(sql.includes("FROM viewer_supabase_sessions"))return {viewer_id:uid};
 if(sql.includes("SELECT number FROM episodes"))return {number:1};
 if(sql.includes("COUNT(*)"))return {n:0};
 throw Error("unexpected query");
 },async run(){writes.push(this);return {};}};},
 async batch(statements){writes.push(...statements);return [];}};
 const headers={Authorization:"Bearer ar1."+key,"Content-Type":"application/json"};
 const r=await invoke("/progress",{method:"PUT",headers,body:JSON.stringify({viewerId:"c".repeat(64),seriesId:"demo",episode:1,completed:true})},{...env,DB});
 assert.equal(r.status,200);
 assert.equal(writes.length,2);
 assert.ok(writes.every(s=>s.args[0]===uid));
 assert.match(writes[0].sql,/MAX\(completed,excluded.completed\)/);
});
