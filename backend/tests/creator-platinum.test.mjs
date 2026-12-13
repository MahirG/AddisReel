import test from "node:test";
import assert from "node:assert/strict";
import {createHash} from "node:crypto";
import {DatabaseSync} from "node:sqlite";
import {readFileSync} from "node:fs";
import {handleCreatorStudio} from "../creator-platinum.js";
import {allowedReview} from "../creator-command.js";
const project="aaaaaaaa-aaaa-4aaa-aaaa-aaaaaaaaaaaa";
const episode="bbbbbbbb-bbbb-4bbb-bbbb-bbbbbbbbbbbb";
function fixture(){
 const db=new DatabaseSync(":memory:");
 db.exec("PRAGMA foreign_keys=ON");
 for(const file of ["viewer-account-schema.sql","viewer-supabase-schema.sql","migrations/002_creator_onboarding.sql","migrations/008_creator_gateway.sql","migrations/009_creator_platinum.sql","schema.sql","migrations/001_video_processing_jobs.sql","migrations/010_creator_hyperupload.sql","migrations/003_exclusive_rights.sql","migrations/004_premiere_scheduling.sql","migrations/011_creator_command.sql","migrations/012_creator_intelligence.sql"])db.exec(readFileSync(new URL("../"+file,import.meta.url),"utf8"));
 const tokens=["a","b","c"].map(x=>x.repeat(64));
 for(let i=0;i<3;i++){
  const uid=["d","e","f"][i].repeat(64),cid="00000000-0000-4000-8000-00000000000"+i;
  const digest=createHash("sha256").update("addisreel-session-v1:"+tokens[i]).digest("hex");
  db.prepare("INSERT INTO viewer_accounts(viewer_id,recovery_hash,session_hash,session_expires_at) VALUES(?,?,?,unixepoch()+3600)").run(uid,String(i).repeat(64),digest);
  db.prepare("INSERT INTO viewer_supabase_identities(supabase_user_id,viewer_id) VALUES(?,?)").run("10000000-0000-4000-8000-00000000000"+i,uid);
  db.prepare("INSERT INTO creator_profiles(id,kind,display_name,legal_name,email,status,identity_confirmed,authority_confirmed) VALUES(?,'filmmaker','Studio','Test Name',?,?,?,?)").run(cid,"test"+i+"@example.test",i===2?"pending":"verified",i===2?0:1,i===2?0:1);
  db.prepare("INSERT INTO creator_viewer_applications(viewer_id,creator_id,document_type,document_last4,adult_declared,rights_declared,consent_version) VALUES(?,?,'national_id','1234',1,1,'test')").run(uid,cid);
 }
 const objects=new Map(),uploads=new Map();
 const env={VIEWER_ACCOUNTS_ENABLED:"1",DB:{prepare(sql){let args=[];const stmt=db.prepare(sql);return{bind(...p){args=p;return this},async first(){return stmt.get(...args)||null},async run(){return stmt.run(...args)},async all(){return{results:stmt.all(...args)}}}}},MEDIA:{async put(k,b){objects.set(k,b)},async head(k){return objects.has(k)?{size:objects.get(k).length}:null},async delete(k){objects.delete(k)},async createMultipartUpload(k){const id=crypto.randomUUID();uploads.set(id,new Map());return {uploadId:id,async abort(){uploads.delete(id)}}},resumeMultipartUpload(k,id){return {async uploadPart(n,b){uploads.get(id).set(n,b);return {partNumber:n,etag:"part-"+n}},async complete(parts){const chunks=parts.map(p=>uploads.get(id).get(p.partNumber));const total=chunks.reduce((a,b)=>a+b.length,0);const data=new Uint8Array(total);let offset=0;for(const b of chunks){data.set(b,offset);offset+=b.length}objects.set(k,data);uploads.delete(id);return {size:total}},async abort(){uploads.delete(id)}}}}};
 async function call(path="",method="GET",payload,who=0,hashOverride=null){
  const url=new URL("https://example.test/v1/creator/studio"+path),headers={};
  if(who!==null)headers.Authorization="Bearer ar1."+tokens[who];
  if(payload instanceof Uint8Array){headers["Content-Type"]="video/mp4";headers["X-Upload-SHA256"]=hashOverride||createHash("sha256").update(payload).digest("hex")}
  const req=new Request(url,{method,headers,...(payload===undefined?{}:{body:payload instanceof Uint8Array?payload:JSON.stringify(payload)})});
  const res=await handleCreatorStudio(req,env,url);return {status:res.status,body:await res.json()};
 }
 return {call,db,objects,env,tokens};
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

test("multipart resume validates checksums and keeps completed uploads private",async()=>{
 const {call,objects}=fixture();
 await call("/projects","POST",{id:project,title:"A film",genre:"Drama",synopsis:"A story"});
 await call("/projects/"+project+"/episodes","POST",{id:episode,number:1,title:"First"});
 const root="/episodes/"+episode+"/upload";
 const first=new Uint8Array(8*1024*1024);first.set([0,0,0,12,102,116,121,112,0,0,0,0]);
 const last=new Uint8Array(16).fill(9);
 const hash=createHash("sha256").update(first).update(last).digest("hex");
 const meta={size:first.length+last.length,fileSha:hash};
 assert.equal((await call(root+"?action=start","POST",meta,1)).status,404);
 assert.equal((await call(root+"?action=start","POST",meta)).body.state,"open");
 assert.equal((await call(root+"?action=part&part=1","PUT",first,0,"0".repeat(64))).status,422);
 assert.equal((await call(root+"?action=part&part=1","PUT",first)).status,200);
 assert.equal((await call(root+"?action=start","POST",meta)).body.parts.length,1);
 assert.equal((await call(root+"?action=start","POST",{...meta,fileSha:"0".repeat(64)})).status,409);
 assert.equal((await call(root+"?action=complete","POST",{})).status,409);
 assert.equal((await call(root+"?action=part&part=2","PUT",last)).status,200);
 assert.equal((await call(root+"?action=complete","POST",{})).body.state,"complete");
 assert.equal((await call(root+"?action=complete","POST",{})).body.state,"complete");
 assert.equal(objects.size,1);
 assert.ok([...objects.keys()][0].startsWith("private/creator-studio/"));
 assert.equal((await call(root,"GET",undefined,1)).status,404);
 assert.equal((await call("/episodes/"+episode+"/submit","POST",{rightsConfirmed:true})).status,200);
});

test("review transitions cannot skip owner review",()=>{assert.equal(allowedReview("submitted","approved"),false);assert.equal(allowedReview("submitted","under_review"),true);assert.equal(allowedReview("under_review","approved"),true);assert.equal(allowedReview("rejected","approved"),false);assert.equal(allowedReview("approved","changes_required"),false);});
test("command is scoped to verified creator and does not leak other productions",async()=>{const {call}=fixture();await call("/projects","POST",{id:project,title:"A film",genre:"Drama",synopsis:"A story"});await call("/projects/"+project+"/episodes","POST",{id:episode,number:1,title:"First"});assert.equal((await call("/command")).body.episodes.length,1);assert.equal((await call("/command","GET",undefined,1)).body.episodes.length,0);assert.equal((await call("/command","GET",undefined,2)).status,403);assert.equal((await call("/command/"+episode+"/premiere","POST",{releaseAt:"2027-01-01T12:00:00Z"},1)).status,404);});

test("linked episodes cannot be staged without approved review, ready media, poster and matching rights",async()=>{
 const {call,db}=fixture();await call("/projects","POST",{id:project,title:"A film",genre:"Drama",synopsis:"A story"});await call("/projects/"+project+"/episodes","POST",{id:episode,number:1,title:"First"});
 db.exec("INSERT INTO series(id,title,genre,poster_key) VALUES('creator-film','A film','Drama','poster.jpg'); INSERT INTO episodes(series_id,number,title,media_prefix) VALUES('creator-film',1,'First','series/creator-film/episodes/1'); INSERT INTO video_processing_jobs(id,series_id,episode_number,source_key,status,progress) VALUES('job','creator-film',1,'series/creator-film/episodes/1/source.bin','ready',100)");
 db.prepare("INSERT INTO creator_processing_links(creator_episode_id,series_id,episode_number,job_id) VALUES(?,'creator-film',1,'job')").run(episode);
 assert.throws(()=>db.exec("UPDATE episodes SET status='published',licensed=1 WHERE series_id='creator-film'"),/Creator publication requires/);
 db.prepare("UPDATE creator_studio_episodes SET status='submitted' WHERE id=?").run(episode);
 db.prepare("INSERT INTO creator_content_events(episode_id,actor,state,note) VALUES(?,'owner','approved','Approved source')").run(episode);
 assert.throws(()=>db.exec("UPDATE episodes SET status='published',licensed=1 WHERE series_id='creator-film'"),/Creator publication requires/);
 db.prepare("INSERT INTO title_rights(id,series_id,creator_id,agreement_ref,title_name,start_date,signed_on,original_unreleased,evidence_key,status,checked_chain_of_title,checked_exclusivity) VALUES('r','creator-film','00000000-0000-4000-8000-000000000000','agreement-1','A film','2020-01-01','2020-01-01',1,'private/evidence.pdf','approved',1,1)").run();
 db.exec("UPDATE episodes SET status='published',licensed=1 WHERE series_id='creator-film'");
 assert.equal(db.prepare("SELECT status FROM episodes WHERE series_id='creator-film'").get().status,"published");
});

test("draft management stays isolated and submitted metadata remains locked",async()=>{
 const {call,db}=fixture();
 await call("/projects","POST",{id:project,title:"A film",genre:"Drama",synopsis:"A story"});
 const path="/projects/"+project,edit={title:"New title",genre:"Drama",synopsis:"New synopsis"};
 assert.equal((await call(path,"PATCH",edit,1)).status,404);
 assert.equal((await call(path,"PATCH",edit)).status,200);
 const jpeg=Buffer.from([255,216,0,0,0,0,0,0,0,0,0,0,0,0,255,217]).toString("base64");
 assert.equal((await call(path+"/cover","PUT",{jpeg})).status,200);
 assert.equal((await call(path+"/cover","GET",undefined,1)).status,404);
 assert.equal((await call(path+"/cover")).body.jpeg,jpeg);
 await call(path+"/episodes","POST",{id:episode,number:1,title:"First"});
 assert.equal((await call(path,"DELETE")).status,409);
 assert.equal((await call("/episodes/"+episode,"PATCH",{number:2,title:"Second"})).status,200);
 assert.equal((await call("/episodes/"+episode,"DELETE",undefined,1)).status,409);
 db.prepare("UPDATE creator_studio_episodes SET status='submitted' WHERE id=?").run(episode);
 assert.equal((await call(path,"PATCH",edit)).status,409);
 assert.equal((await call(path+"/cover","PUT",{jpeg})).status,409);
 assert.equal((await call("/episodes/"+episode,"DELETE")).status,409);
});

import {handleCreatorAdmin} from "../creators.js";
import {handleCreatorGateway} from "../creator-gateway.js";
test("same signed-in creator moves from pending to approved, uploads privately and loses access after revocation",async()=>{
 const {call,env,tokens,objects}=fixture()
 env.DB.batch=async stmts=>Promise.all(stmts.map(s=>s.run()))
 const url=new URL("https://example.test/v1/admin/creators/00000000-0000-4000-8000-000000000002/review")
 const getStatus=async()=> (await handleCreatorGateway(new Request("https://example.test/v1/viewer/creator",{headers:{Authorization:"Bearer ar1."+tokens[2]}}),env)).json()
 const review=(authorityConfirmed,status="verified")=>handleCreatorAdmin(new Request(url,{method:"PATCH",headers:{"Content-Type":"application/json"},body:JSON.stringify({identityConfirmed:true,authorityConfirmed,status,note:"Isolated review of identity and production authority"})}),env,url)
 const createFilm=()=>call("/projects","POST",{id:project,title:"A film",genre:"Drama",synopsis:"A story"},2)
 assert.equal((await getStatus()).status,"pending")
 assert.equal((await createFilm()).status,403)
 assert.equal((await review(false)).status,400)
 assert.equal((await getStatus()).verified,false)
 assert.equal((await review(true)).status,200)
 assert.equal((await getStatus()).verified,true)
 assert.equal((await createFilm()).status,201)
 assert.equal((await call("/projects/"+project+"/episodes","POST",{id:episode,number:1,title:"First"},2)).status,201)
 const bytes=new Uint8Array(4096);bytes.set([0,0,0,12,102,116,121,112,0,0,0,0])
 const meta={size:bytes.length,fileSha:createHash("sha256").update(bytes).digest("hex")}
 const upload="/episodes/"+episode+"/upload?action="
 assert.equal((await call(upload+"start","POST",meta,2)).body.state,"open")
 assert.equal((await call(upload+"part&part=1","PUT",bytes,2)).status,200)
 assert.equal((await call(upload+"complete","POST",{},2)).body.state,"complete")
 assert.ok([...objects.keys()][0].startsWith("private/creator-studio/"))
 assert.equal((await call("","GET",undefined,2)).body.episodes[0].status,"draft")
 assert.equal((await review(false,"rejected")).status,200)
 assert.equal((await getStatus()).verified,false)
 assert.equal((await call(upload+"start","POST",meta,2)).status,403)
})
