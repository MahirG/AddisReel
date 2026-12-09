import test from "node:test";
import assert from "node:assert/strict";
import {handleSupabaseViewer} from "../viewer-supabase.js";
const origin="https://catalog.example.test";
const env={VIEWER_ACCOUNTS_ENABLED:"1",SUPABASE_VIEWER_ENABLED:"1",SUPABASE_PUBLISHABLE_KEY:"sb_publishable_test"};
const run=(path,e=env,options={})=>{const r=new Request(origin+"/v1/viewer/supabase/"+path,options);return handleSupabaseViewer(r,e,new URL(r.url));};
test("disabled configuration never exposes a key or accepts a session",async()=>{
 assert.equal((await run("config",{})).status,503);
 assert.equal((await run("config",{...env,SUPABASE_PUBLISHABLE_KEY:"sb_secret_not_allowed"})).status,503);
});
test("public config is pinned to AddisReel Supabase and contains no secret key",async()=>{
 const r=await run("config");assert.equal(r.status,200);
 assert.deepEqual(await r.json(),{url:"https://plouhhhdmxtpcacgvhhm.supabase.co",publishableKey:"sb_publishable_test"});
});
test("exchange requires both valid candidate and a provider access token",async()=>{
 assert.equal((await run("exchange",env,{method:"POST"})).status,400);
 assert.equal((await run("exchange",env,{method:"POST",headers:{"X-AddisReel-Session":"a".repeat(64)}})).status,401);
});
test("account status is not trusted without an authenticated app session",async()=>{
 assert.equal((await run("me")).status,401);
});

test("verified identity, not email or device key, controls independent sessions",async()=>{
 const originalFetch=globalThis.fetch;
 const now=Math.floor(Date.now()/1000);
 const token="abc."+Buffer.from(JSON.stringify({exp:now+600})).toString("base64url")+".abc";
 const rows=new Map();const ids=new Set();let email="viewer@example.test";
 const DB={
  prepare(sql){return {sql,bind(...args){this.args=args;return this;},async first(){
   if(sql.includes("FROM viewer_supabase_sessions")){const row=rows.get(this.args[0]);return row&&row.expires>now?{viewer_id:row.uid}:null;}
   throw Error("unexpected query");
  }};},
  async batch(statements){
   for(const s of statements){
    if(s.sql.startsWith("INSERT INTO viewer_accounts"))ids.add(s.args[0]);
    if(s.sql.startsWith("INSERT INTO viewer_supabase_sessions")){
     const [key,uid,expires]=s.args;
     if(!rows.has(key)||rows.get(key).uid===uid)rows.set(key,{uid,expires});
    }
   }
   return [];
  }
 };
 try{
  globalThis.fetch=async url=>{
   assert.equal(url,"https://plouhhhdmxtpcacgvhhm.supabase.co/auth/v1/user");
   return new Response(JSON.stringify({id:"12345678-1234-1234-1234-123456789012",email,email_confirmed_at:"2026-12-01T00:00:00Z",is_anonymous:false}),{status:200});
  };
  for(const key of ["a".repeat(64),"b".repeat(64)]){
   const r=await run("exchange",{...env,DB},{method:"POST",headers:{Authorization:"Bearer "+token,"X-AddisReel-Session":key}});
   assert.equal(r.status,200);
   assert.ok((await r.json()).expiresIn<=600);
  }
  assert.equal(rows.size,2);
  assert.equal(ids.size,1);
  assert.equal(new Set([...rows.values()].map(v=>v.uid)).size,1);
  email="yenedeen@gmail.com";
  const denied=await run("exchange",{...env,DB},{method:"POST",headers:{Authorization:"Bearer "+token,"X-AddisReel-Session":"c".repeat(64)}});
  assert.equal(denied.status,401);
  assert.equal(rows.size,2);
 }finally{globalThis.fetch=originalFetch;}
});
