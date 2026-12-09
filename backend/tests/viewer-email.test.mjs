import test from "node:test";
import assert from "node:assert/strict";
import {handleViewerEmail} from "../viewer-email.js";
const base="https://example.test";
const env={VIEWER_ACCOUNTS_ENABLED:"1",VIEWER_EMAIL_ENABLED:"1",VIEWER_EMAIL_SECRET:"x".repeat(40),VIEWER_EMAIL_DELIVERY:{fetch(){throw Error("Unexpected delivery");}}};
function req(path,body){return new Request(base+"/v1/viewer/email/"+path,body===undefined?{}:{method:"POST",headers:{"CF-Connecting-IP":"192.0.2.1"},body:JSON.stringify(body)});}
async function call(e,path,body){const r=req(path,body);return handleViewerEmail(r,e,new URL(r.url));}
test("email verification fails closed without delivery configuration",async()=>{
 assert.equal((await call({},"start",{email:"reader@example.com"})).status,503);
 assert.equal((await call({...env,VIEWER_EMAIL_DELIVERY:undefined},"start",{email:"reader@example.com"})).status,503);
});
test("owner address is excluded from public viewer registration",async()=>{
 assert.equal((await call(env,"start",{email:" YENEDEEN@gmail.com "})).status,400);
});
test("invalid verification never consumes a challenge or grants a session",async()=>{
 assert.equal((await call(env,"verify",{challengeId:"bad",code:"12345678",sessionKey:"a".repeat(64)})).status,400);
 assert.equal((await call(env,"verify",{challengeId:"a".repeat(36),code:"123456",sessionKey:"a".repeat(64)})).status,400);
});
test("account email requires an authenticated viewer token",async()=>{
 assert.equal((await call(env,"me")).status,401);
});
