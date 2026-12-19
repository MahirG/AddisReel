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
