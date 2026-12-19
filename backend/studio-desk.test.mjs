import service,{codeFor,base32} from './studio-desk.mjs'
import {DatabaseSync} from 'node:sqlite'
import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'
import {createHash,createHmac} from 'node:crypto'
const db=new DatabaseSync(':memory:')
db.exec(`CREATE TABLE viewer_supabase_sessions(viewer_id,session_hash,expires_at);
CREATE TABLE viewer_supabase_identities(viewer_id);
CREATE TABLE creator_viewer_applications(viewer_id,creator_id);
CREATE TABLE creator_profiles(id TEXT PRIMARY KEY,display_name,status,identity_confirmed,authority_confirmed);
CREATE TABLE creator_studio_episodes(id TEXT PRIMARY KEY,project_id,number);
CREATE TABLE creator_studio_projects(id,creator_id,title);
INSERT INTO creator_profiles VALUES('A','Studio','verified',1,1),('B','Other','verified',1,1);
INSERT INTO creator_studio_projects VALUES('p','A','Film');
INSERT INTO creator_studio_episodes VALUES('e','p',1);`)
db.exec(readFileSync(new URL('./studio-desk.sql',import.meta.url),'utf8'))
for(const id of ['a','b']){
 const key=createHash('sha256').update('addisreel-session-v1:'+id.repeat(64)).digest('hex')
 db.prepare('insert into viewer_supabase_sessions values(?,?,unixepoch()+500)').run(id,key)
 db.prepare('insert into viewer_supabase_identities values(?)').run(id)
 db.prepare('insert into creator_viewer_applications values(?,?)').run(id,id.toUpperCase())
}
const env={OTP_KEY:crypto.randomUUID(),AI:{run:async()=>({response:'A film'})},DB:{prepare:sql=>({bind:(...args)=>{const s=db.prepare(sql);return {first:()=>s.get(...args),all:()=>({results:s.all(...args)}),run:()=>s.run(...args)}}})}}
async function call(action,input,status=200,id='a'){
 const body=JSON.stringify(input)
 const req=new Request('https://example.org/v1/desk/'+action,{method:body?'POST':'GET',headers:{authorization:'Bearer ar1.'+id.repeat(64),'content-length':String(body?.length||0)},body})
 const res=await service.fetch(req,env),j=await res.json()
 assert.equal(res.status,status,action+' '+JSON.stringify(j))
 return j
}
assert.equal(await codeFor(Buffer.from('12345678901234567890'),1),'287082')
assert.equal(base32(Buffer.from('fooba')),'MZXW6YTB')
await call('overview',undefined,403,'c')
await call('withdraw',{amount:1},403)
await call('profile',{handle:'test',bio:'x',company:'A',link:'javascript:invalid'},400)
await call('profile',{handle:'test',bio:'x',company:'A',link:'https://example.org'})
await call('profile',{handle:'TEST',bio:'x',company:'B',link:''},409,'b')
db.exec("insert into studio_income(ref,creator,episode,source,gross,fee,state) values('a1','A','e','Coins',3000,500,'settled'),('a2','A','e','Ads',600,100,'pending')")
assert.equal((await call('overview')).available,2500)
assert.equal((await call('overview',undefined,200,'b')).entries.length,0)
const now=Date.now()
let step=Math.floor(now/30000)
Date.now=()=>step*30000
await call('setup',{})
db.exec('update studio_authenticators set issued=issued-700')
await call('enable',{code:'000000'},403)
const setup=await call('setup',{})
const salt=db.prepare('select salt from studio_authenticators').get().salt
const key=createHmac('sha256',env.OTP_KEY).update('studio:A:'+salt).digest().subarray(0,20)
assert.equal(base32(key),setup.secret)
const code=await codeFor(key,step)
assert.equal((await call('enable',{code})).secure,true)
await call('revoke',{code},409)
const withdraw=async(amount,status,ref=crypto.randomUUID())=>call('withdraw',{id:ref,amount,code:await codeFor(key,++step),route:'CBE ••4444'},status)
await withdraw(100,409)
db.exec("insert into studio_destinations values('A','CBE','4444','route','contract',1)")
step+=11
const id=crypto.randomUUID()
assert.equal((await withdraw(1500,200,id)).available,1000)
await withdraw(1500,409,id)
await withdraw(1200,409)
assert.equal((await call('overview')).reserved,1500)
await call('generate',{task:'Subtitles',text:'WEBVTT\n\n00:00.000 --> 00:02.000\nHi',language:'Amharic'},422)
assert.equal((await call('generate',{task:'Titles',text:'A young filmmaker',language:'English'})).draft,'A film')
db.exec("update creator_profiles set status='pending' where id='A'")
await call('overview',undefined,403)
console.log('Passed verification, profile restrictions, account separation, TOTP setup, expiration, replay, locked routes, duplicate requests, balances, subtitle timing and mock generation')
