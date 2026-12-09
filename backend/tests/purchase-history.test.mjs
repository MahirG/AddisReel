import test from "node:test";
import assert from "node:assert/strict";
import {handlePurchaseHistory} from "../purchase-history.js";
const uid="a".repeat(64),id="12345678-1234-1234-1234-123456789abc";
function mock(authorized=true,rows=[]){
 const queries=[];
 return {queries,VIEWER_ACCOUNTS_ENABLED:"1",PURCHASE_HISTORY_ENABLED:"1",DB:{prepare(sql){return {bind(...args){queries.push({sql,args});return {async first(){return sql.includes("FROM viewer_accounts")?(authorized?{viewer_id:uid}:null):rows[0]||null},async all(){return {results:rows}}};}};}}};
}
async function call(env,path="/v1/viewer/purchases",method="GET"){
 const r=new Request("https://example.test"+path,{method,headers:{Authorization:"Bearer ar1."+"b".repeat(64)}});
 return handlePurchaseHistory(r,env,new URL(r.url));
}
test("history disabled before querying DB",async()=>assert.equal((await call({})).status,503));
test("unauthenticated viewer cannot query receipts",async()=>{const e=mock(false);assert.equal((await call(e)).status,401);assert.equal(e.queries.length,1);});
test("both receipt sources scoped to authenticated viewer",async()=>{const e=mock();const r=await call(e);assert.equal(r.headers.get("Cache-Control"),"private, no-store");assert.deepEqual(await r.json(),{receipts:[],next:null});assert.deepEqual(e.queries.at(-1).args,[uid,uid]);assert.equal((e.queries.at(-1).sql.match(/o.viewer_id=\?/g)||[]).length,2);});
test("receipt details also require ownership",async()=>{const e=mock();assert.equal((await call(e,"/v1/viewer/purchases/coins/"+id)).status,404);assert.deepEqual(e.queries.at(-1).args,[uid,uid,"coins",id]);});
test("invalid cursor and mutation rejected",async()=>{assert.equal((await call(mock(),"/v1/viewer/purchases?cursor=bad")).status,400);assert.equal((await call(mock(),"/v1/viewer/purchases","POST")).status,405);});
test("bounded page with stable cursor",async()=>{const rows=Array.from({length:21},(_,i)=>({id,kind:"coins",recorded_at:100-i}));const e=mock(true,rows);const result=await(await call(e)).json();assert.equal(result.receipts.length,20);assert.equal(result.next,"81:coins:"+id);await call(e,"/v1/viewer/purchases?cursor="+encodeURIComponent(result.next));assert.deepEqual(e.queries.at(-1).args,[uid,uid,81,"coins",id]);});
