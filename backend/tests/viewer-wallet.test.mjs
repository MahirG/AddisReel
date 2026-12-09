import test from "node:test";
import assert from "node:assert/strict";
import {handleViewerWallet} from "../viewer-wallet.js";
const uid="b".repeat(64),key="a".repeat(64);
const env={VIEWER_ACCOUNTS_ENABLED:"1",SUPABASE_VIEWER_ENABLED:"1",VIEWER_WALLET_ENABLED:"1"};
function call(e=env,options={},suffix=""){
 const request=new Request("https://example.test/v1/viewer/wallet"+suffix,options);
 return handleViewerWallet(request,e,new URL(request.url));
}
test("wallet disabled, unauthorized and non-read requests fail closed",async()=>{
 assert.equal((await call({})).status,503);
 assert.equal((await call()).status,401);
 assert.equal((await call(env,{method:"POST"})).status,405);
});
test("wallet scopes every query to verified viewer and never enables charges",async()=>{
 const headers={Authorization:"Bearer ar1."+key};
 const DB={prepare(sql){return {sql,bind(...args){this.args=args;return this;},async first(){assert.match(sql,/viewer_supabase_sessions/);return {viewer_id:uid};}};},async batch(statements){
  assert.equal(statements.length,3);
  assert.ok(statements.every(s=>s.args[0]===uid&&s.sql.includes("viewer_id=?")));
  assert.match(statements[2].sql,/revoked_at IS NULL/);
  return [{results:[{balance:42}]},{results:[]},{results:[]}];
 }};
 const r=await call({...env,DB},{headers});
 assert.equal(r.status,200);
 const body=await r.json();
 assert.equal(body.balance,42);
 assert.equal(body.topUpAvailable,false);
 assert.equal(body.purchaseAvailable,false);
 assert.equal((await call({...env,DB},{headers},"?cursor=invalid")).status,400);
});
