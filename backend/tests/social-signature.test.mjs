import {createHash} from "node:crypto";
import test from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { readFileSync } from "node:fs";
import { handleSocial, validComment, cleanComment, sharePage, moderationClient } from "../social.js";

function fixture(){
 const db=new DatabaseSync(":memory:");
 db.exec("PRAGMA foreign_keys=ON; CREATE TABLE series(id TEXT PRIMARY KEY,title TEXT,description TEXT); CREATE TABLE episodes(series_id TEXT,number INTEGER,PRIMARY KEY(series_id,number)); INSERT INTO series VALUES('show','<script>alert(1)</script>','A & B'); INSERT INTO episodes VALUES('show',1);");
 db.exec(readFileSync(new URL("../migrations/007_social_signature.sql",import.meta.url),"utf8"));
 db.exec(readFileSync(new URL("../viewer-account-schema.sql",import.meta.url),"utf8"));
 db.exec(readFileSync(new URL("../migrations/social-identity-987.sql",import.meta.url),"utf8"));
 const hash=token=>createHash("sha256").update("addisreel-session-v1:"+token).digest("hex");
 const insert=db.prepare("INSERT INTO viewer_accounts(viewer_id,recovery_hash,session_hash,session_expires_at) VALUES(?,?,?,unixepoch()+3600)");
 insert.run("c".repeat(64),"e".repeat(64),hash("a".repeat(64)));insert.run("d".repeat(64),"f".repeat(64),hash("b".repeat(64)));
 const env={VIEWER_ACCOUNTS_ENABLED:"1",ADMIN_TOKEN:"test-secret-".repeat(4),DB:{prepare(sql){
  let params=[];const stmt=db.prepare(sql);return {bind(...p){params=p;return this},async first(){return stmt.get(...params)||null},async run(){return stmt.run(...params)},async all(){return {results:stmt.all(...params)}}};
 }}};
 const playable=async(_env,id,n)=>id==="show"&&n===1?{title:"episode"}:null;
 const requireAdmin=async(req)=>req.headers.get("X-Test-Owner")==="yes"?{user:{id:1}}:{error:new Response("Denied",{status:401})};
 const key="a".repeat(64),other="b".repeat(64),comment="aaaaaaaa-aaaa-4aaa-aaaa-aaaaaaaaaaaa";
 async function call(path,method="GET",payload,token=key,admin=false){
  const url=new URL(path,"https://example.test");const headers={"CF-Connecting-IP":"192.0.2.1"};
  if(token)headers.Authorization="Bearer "+(token==="guest"?"a".repeat(64):"ar1."+token);
  if(admin)headers["X-Test-Owner"]="yes";
  const req=new Request(url,{method,headers,...(payload===undefined?{}:{body:JSON.stringify(payload)})});
  const response=await handleSocial(req,env,url,playable,requireAdmin);
  return {status:response.status,body:response.headers.get("Content-Type")?.includes("application/json")?await response.json():null};
 }
 return {call,env,playable,key,other,comment,db};
}
test("likes and saves are idempotent, private to an identity, and gated on playable episodes",async()=>{
 const {call,other}=fixture();const root="/v1/social/show/1";
 assert.equal((await call(root+"/like","PUT",{active:true},null)).status,401);
 assert.equal((await call("/v1/social/show/2/like","PUT",{active:true})).status,404);
 assert.equal((await call(root+"/like","PUT",{active:"yes"})).status,400);
 assert.equal((await call(root+"/like","PUT",{active:true})).body.likes,1);
 assert.equal((await call(root+"/like","PUT",{active:true})).body.likes,1);
 assert.deepEqual((await call(root,"GET",undefined,other)).body,{likes:1,comments:0,liked:false,saved:false});
 assert.equal((await call(root+"/save","PUT",{active:true})).body.saved,true);
 assert.equal((await call(root,"GET",undefined,other)).body.saved,false);
 assert.equal((await call(root+"/like","PUT",{active:false})).body.likes,0);
});
test("immediate comment publication, idempotence, ownership, edits and reports",async()=>{
 const {call,comment,other,key}=fixture();const root="/v1/social/show/1";
 assert.equal((await call(root+"/comments","POST",{id:comment,body:" Hello "})).body.status,"visible");
 assert.equal((await call(root+"/comments","POST",{id:comment,body:" Hello "})).status,201);
 assert.equal((await call(root+"/comments")).body.comments.length,1);
 assert.equal((await call(root+"/comments","GET",undefined,other)).body.comments.length,1);
 assert.equal((await call(root)).body.comments,1);
 assert.equal((await call("/v1/admin/social/comments","GET",undefined,key)).status,401);
 assert.equal((await call("/v1/admin/social/comments","GET",undefined,key,true)).body.comments.length,0);
 assert.equal((await call("/v1/admin/social/comments/"+comment,"PATCH",{status:"visible"},key,true)).status,400);
 assert.equal((await call(root,"GET",undefined,other)).body.comments,1);
 assert.equal((await call(root+"/comments/"+comment,"DELETE",undefined,other)).status,403);
 assert.equal((await call(root+"/comments/"+comment+"/like","PUT",{active:true},other)).status,200);
 assert.equal((await call(root+"/comments/"+comment+"/like","PUT",{active:true},other)).status,200);
 assert.equal((await call(root+"/comments?sort=top","GET",undefined,other)).body.comments[0].likes,1);
 assert.equal((await call(root+"/comments/"+comment+"/report","POST",{reason:"Spam"},other)).status,200);
 assert.equal((await call("/v1/admin/social/comments","GET",undefined,key,true)).body.comments[0].reports,1);
 assert.equal((await call(root+"/comments/"+comment,"POST",{body:"Edited"})).status,200);
 assert.equal((await call(root,"GET",undefined,other)).body.comments,1);
 assert.equal((await call(root+"/comments","GET",undefined,other)).body.comments[0].body,"Edited");
 assert.equal((await call(root+"/comments/"+comment,"DELETE")).status,200);
 assert.equal((await call(root,"GET",undefined,other)).body.comments,0);
});
test("validation, bounded input, and escaped public share landing",async()=>{
 const {call,env,playable,comment}=fixture();
 assert.equal(validComment(cleanComment("   ")),false);
 assert.equal(validComment("a".repeat(501)),false);
 assert.equal((await call("/v1/social/show/1/comments","POST",{id:comment,body:"a".repeat(5000)})).status,400);
 const html=await (await sharePage(env,"show",1,playable)).text();
 assert.match(html,/&lt;script&gt;/);assert.doesNotMatch(html,/<script>alert/);assert.match(html,/addisreel:\/\/watch\/show\/1/);assert.doesNotMatch(html,/\/v1\/media\//);
 assert.equal((await sharePage(env,"show",2,playable)).status,404);
 assert.doesNotThrow(()=>new Function(moderationClient));
});

test("guest installation credentials may read but not mutate social data",async()=>{const {call}=fixture();const root="/v1/social/show/1";assert.equal((await call(root,"GET",undefined,"guest")).status,200);assert.equal((await call(root+"/like","PUT",{active:true},"guest")).status,401);assert.equal((await call(root+"/save","PUT",{active:true},"guest")).status,401);assert.equal((await call(root+"/comments","GET",undefined,"guest")).status,200);assert.equal((await call(root+"/comments","POST",{body:"Guest"},"guest")).status,401);});
