import service,{statsSQL} from './studio-insights.mjs'
import {DatabaseSync} from 'node:sqlite'
import assert from 'node:assert/strict'
const db=new DatabaseSync(':memory:')
db.exec(`create table creator_processing_links(series_id,episode_number,creator_episode_id);
create table episodes(series_id,number,status,licensed);
create table series(id,status,licensed);
create table viewer_library_progress(series_id,episode_number,viewer_id,completed,viewed_at);
create table episode_likes(series_id,episode_number,created_at);
create table viewer_comments(series_id,episode_number,created_at,status);
insert into series values('a','published',1);
insert into episodes values('a',1,'published',1),('a',2,'published',1),('a',3,'draft',1);
insert into creator_processing_links values('a',1,'own'),('a',2,'other'),('a',3,'draft');
insert into viewer_library_progress values('a',1,'a',1,10),('a',1,'b',0,20),('a',2,'c',1,10),('a',3,'d',1,10);
insert into viewer_comments values('a',1,10,'removed'),('a',1,10,'visible');
insert into episode_likes values('a',1,10);`)
const rows=db.prepare(statsSQL).all('["own","draft"]',10,20)
for(const id of ['unique','likes','comments','own'])assert.equal(rows.find(r=>r.id===id).tracked,1)
assert(!rows.some(r=>['draft','other'].includes(r.id)))
const endpoint='https://example.org/v1/insights'
assert.equal((await service.fetch(new Request(endpoint),{})).status,401)
assert.equal((await service.fetch(new Request(endpoint,{headers:{authorization:'Bearer test'}}),{CATALOG:{fetch:()=>new Response('',{status:403})}})).status,403)
console.log('Verified boundaries, ownership, draft exclusion, moderation and access checks')
import {readFileSync} from 'node:fs'
const fixture=new DatabaseSync(':memory:')
fixture.exec(`CREATE TABLE viewer_accounts(viewer_id TEXT PRIMARY KEY,session_hash,session_expires_at);
CREATE TABLE viewer_supabase_sessions(viewer_id TEXT, session_hash TEXT, expires_at INTEGER);
CREATE TABLE viewer_supabase_identities(viewer_id TEXT);
CREATE TABLE creator_profiles(id TEXT PRIMARY KEY,display_name,status,authority_confirmed,identity_confirmed);
CREATE TABLE creator_studio_projects(id TEXT PRIMARY KEY,creator_id);
CREATE TABLE creator_studio_episodes(id TEXT PRIMARY KEY,project_id);
CREATE TABLE creator_processing_links(creator_episode_id,series_id,episode_number INTEGER);
CREATE TABLE creator_content_events(episode_id,state,seq);
CREATE TABLE creator_viewer_applications(viewer_id,creator_id);
CREATE TABLE viewer_comments(id TEXT PRIMARY KEY,viewer_id,series_id,episode_number INTEGER,body,status);
INSERT INTO creator_profiles VALUES('mine','Studio','verified',1,1);
INSERT INTO creator_studio_projects VALUES('p','mine');
INSERT INTO creator_studio_episodes VALUES('ep','p');
INSERT INTO creator_processing_links VALUES('ep','movie',1);
INSERT INTO creator_content_events VALUES('ep','approved',1);
INSERT INTO creator_viewer_applications VALUES('a','mine');
INSERT INTO viewer_supabase_identities VALUES('a');
INSERT INTO viewer_comments VALUES('q','a','movie',1,'Continue?','visible'),('outside','a','movie',2,'Other','visible');`)
fixture.exec(readFileSync(new URL('./studio-audience.sql',import.meta.url),'utf8'))
fixture.exec(readFileSync(new URL('./studio-desk.sql',import.meta.url),'utf8'))
const env={DB:{prepare:sql=>({bind:(...args)=>({first:()=>fixture.prepare(sql).get(...args),run:()=>fixture.prepare(sql).run(...args)})})},CATALOG:{fetch:()=>new Response('{}')}}
for(const id of ['a','b']){
 const hash=Buffer.from(await crypto.subtle.digest('SHA-256',new TextEncoder().encode('addisreel-session-v1:'+id.repeat(64)))).toString('hex')
 fixture.prepare("insert into viewer_accounts values(?,?,unixepoch()+60)").run(id,hash)
}
async function act(id,a,status=200){
 const body=JSON.stringify(a)
 const r=await service.fetch(new Request('https://example.org/v1/audience/movie/1',{method:'POST',body,headers:{authorization:'Bearer ar1.'+id.repeat(64),'content-length':String(body.length)}}),env)
 assert.equal(r.status,status);return r.json()
}
await act('b',{action:'pin',id:'q'},403)
await act('a',{action:'pin',id:'outside'},404)
await act('a',{action:'poll',id:'q'})
assert.equal((await act('b',{action:'vote',id:'q',choice:1})).yes,1)
assert.equal((await act('b',{action:'vote',id:'q',choice:0})).votes,1)
assert.equal((await act('b',{action:'follow',active:true})).followers,1)
fixture.exec("insert into viewer_comments values('b1','b','movie',1,'Hi','visible'),('b2','b','movie',1,'Again','visible')")
const block={action:'block',id:'b1',active:true},inbox={action:'inbox',ids:['q','b1','b2']}
await act('b',block,403)
await act('a',{...block,id:'q'},404)
await act('a',block)
assert.deepEqual((await act('a',inbox)).blocked.sort(),['b1','b2'])
await act('a',{...block,active:false})
assert.deepEqual((await act('a',inbox)).blocked,[])
console.log('Verified creator-only author block, scope and unblock')
fixture.exec("update viewer_comments set status='removed'")
await act('b',{action:'vote',id:'q',choice:1},409)
console.log('Verified pin ownership, one vote per account, followers and removed polls')
const sample=JSON.stringify({seconds:10,segment:2,start:true,source:'Home'})
const sampleResp=await service.fetch(new Request('https://example.org/v1/audience/movie/1?sample=1',{method:'POST',body:sample,headers:{authorization:'Bearer ar1.'+'b'.repeat(64),'content-length':String(sample.length)}}),env)
assert.equal(sampleResp.status,200)
assert.equal(fixture.prepare('select seconds from studio_watch_buckets').get().seconds,10)
console.log('Verified aggregate playback sampling')
