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
