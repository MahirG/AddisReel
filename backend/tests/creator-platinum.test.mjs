import test from "node:test";
import assert from "node:assert/strict";
import {createHash} from "node:crypto";
import {DatabaseSync} from "node:sqlite";
import {readFileSync} from "node:fs";
import {handleCreatorStudio} from "../creator-platinum.js";
const project="aaaaaaaa-aaaa-4aaa-aaaa-aaaaaaaaaaaa";
const episode="bbbbbbbb-bbbb-4bbb-bbbb-bbbbbbbbbbbb";
function fixture(){
 const db=new DatabaseSync(":memory:");
 db.exec("PRAGMA foreign_keys=ON");
 for(const file of ["viewer-account-schema.sql","viewer-supabase-schema.sql","migrations/002_creator_onboarding.sql","migrations/008_creator_gateway.sql","migrations/009_creator_platinum.sql"])db.exec(readFileSync(new URL("../"+file,import.meta.url),"utf8"));
 const tokens=["a","b","c"].map(x=>x.repeat(64));
 for(let i=0;i<3;i++){
  const uid=["d","e","f"][i].repeat(64),cid="00000000-0000-4000-8000-00000000000"+i;
  const digest=createHash("sha256").update("addisreel-session-v1:"+tokens[i]).digest("hex");
  db.prepare("INSERT INTO viewer_accounts(viewer_id,recovery_hash,session_hash,session_expires_at) VALUES(?,?,?,unixepoch()+3600)").run(uid,String(i).repeat(64),digest);
  db.prepare("INSERT INTO viewer_supabase_identities(supabase_user_id,viewer_id) VALUES(?,?)").run("10000000-0000-4000-8000-00000000000"+i,uid);
  db.prepare("INSERT INTO creator_profiles(id,kind,display_name,legal_name,email,status,identity_confirmed,authority_confirmed) VALUES(?,'filmmaker','Studio','Test Name',?,?,?,?)").run(cid,"test"+i+"@example.test",i===2?"pending":"verified",i===2?0:1,i===2?0:1);
  db.prepare("INSERT INTO creator_viewer_applications(viewer_id,creator_id,document_type,document_last4,adult_declared,rights_declared,consent_version) VALUES(?,?,'national_id','1234',1,1,'test')").run(uid,cid);
 }
 const objects=new Map();
 const env={VIEWER_ACCOUNTS_ENABLED:"1",DB:{prepare(sql){let args=[];const stmt=db.prepare(sql);return{bind(...p){args=p;return this},async first(){return stmt.get(...args)||null},async all(){return{results:stmt.all(...args)}}}}},MEDIA:{async put(k,b){objects.set(k,b)},async head(k){return objects.has(k)?{}:null},async delete(k){objects.delete(k)}}};
 async function call(path="",method="GET",payload,who=0){
  const url=new URL("https://example.test/v1/creator/studio"+path),headers={};
  if(who!==null)headers.Authorization="Bearer ar1."+tokens[who];
  if(payload instanceof Uint8Array)headers["Content-Type"]="video/mp4";
  const req=new Request(url,{method,headers,...(payload===undefined?{}:{body:payload instanceof Uint8Array?payload:JSON.stringify(payload)})});
  const res=await handleCreatorStudio(req,env,url);return {status:res.status,body:await res.json()};
 }
 return {call,db,objects};
}
test("creator access is denied to guests and pending applicants; private drafts are isolated",async()=>{
 const {call}=fixture();
 assert.equal((await call("","GET",undefined,null)).status,401);
 assert.equal((await call("","GET",undefined,2)).status,403);
 assert.equal((await call("/projects","POST",{id:project,title:"A film",genre:"Drama",synopsis:"A story"})).status,201);
 assert.equal((await call()).body.projects.length,1);
 assert.equal((await call("","GET",undefined,1)).body.projects.length,0);
 assert.equal((await call("/projects/"+project+"/episodes","POST",{id:episode,number:1,title:"First"},1)).status,404);
 assert.equal((await call("/projects/"+project+"/episodes","POST",{id:episode,number:1,title:"First"})).status,201);
 assert.equal((await call("/episodes/"+episode+"/submit","POST",{rightsConfirmed:true},1)).status,404);
 assert.equal((await call("/episodes/"+episode+"/submit","POST",{rightsConfirmed:true})).status,409);
});
test("private source required for submission; revoked creator loses access",async()=>{
 const {call,db,objects}=fixture();
 await call("/projects","POST",{id:project,title:"A film",genre:"Drama",synopsis:"A story"});
 await call("/projects/"+project+"/episodes","POST",{id:episode,number:1,title:"First"});
 const sample=new Uint8Array([0,0,0,12,102,116,121,112,0,0,0,0]);
 assert.equal((await call("/episodes/"+episode+"/source","PUT",sample,1)).status,404);
 assert.equal((await call("/episodes/"+episode+"/source","PUT",sample)).status,201);
 assert.equal(objects.size,1);
 assert.equal((await call("/episodes/"+episode+"/submit","POST",{rightsConfirmed:false})).status,400);
 assert.equal((await call("/episodes/"+episode+"/submit","POST",{rightsConfirmed:true})).body.status,"submitted");
 assert.equal((await call("/episodes/"+episode+"/source","PUT",sample)).status,409);
 db.prepare("UPDATE creator_profiles SET status='rejected' WHERE id=?").run("00000000-0000-4000-8000-000000000000");
 assert.equal((await call()).status,403);
});
