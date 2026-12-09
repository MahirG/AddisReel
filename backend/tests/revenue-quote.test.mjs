import test from "node:test";
import assert from "node:assert/strict";
import {handleRevenueQuote} from "../revenue-quote.js";
const origin="https://example.test",token="a".repeat(64);
function env({account=true,grant=false,free=1}={}){
 return {VIEWER_ACCOUNTS_ENABLED:"1",ACCESS_GATE_ENABLED:"1",DB:{prepare(sql){return {bind(){return {async first(){if(sql.includes("FROM viewer_accounts"))return account?{viewer_id:"b".repeat(64)}:null;if(sql.includes("free_episodes_count"))return {free_count:free,override:null};if(sql.includes("grant_id"))return grant?{grant_id:"demo"}:null;if(sql.includes("AS coins"))return {coins:10,balance:20};if(sql.includes("SELECT balance"))return {balance:20};throw Error("Unexpected query");}};}};}}};
}
async function call(e,path,auth=true,available=true,method="GET"){
 const request=new Request(origin+path,{method,headers:auth?{Authorization:"Bearer ar1."+token}:{}});
 return handleRevenueQuote(request,e,new URL(request.url),async(_,series,n)=>available?{series_id:series,number:n}:null);
}
test("disabled and unauthenticated requests never expose prices or balance",async()=>{assert.equal((await call({},"/v1/viewer/balance")).status,503);assert.equal((await call(env(),"/v1/viewer/balance",false)).status,401);assert.equal((await call(env({account:false}),"/v1/viewer/balance")).status,401);});
test("balance remains private and cannot be changed using this endpoint",async()=>{const r=await call(env(),"/v1/viewer/balance");assert.equal(r.headers.get("Cache-Control"),"private, no-store");assert.deepEqual(await r.json(),{balance:20,topUpAvailable:false});assert.equal((await call(env(),"/v1/viewer/balance",true,true,"POST")).status,405);});
test("free and already owned episodes do not show a purchase price",async()=>{for(const [e,n] of [[env(),1],[env({grant:true}),2]]){const d=await (await call(e,"/v1/viewer/quote/show/"+n)).json();assert.equal(d.locked,false);assert.equal(d.coins,0);}});
test("locked episode uses server pricing without activating purchases",async()=>{const d=await(await call(env(),"/v1/viewer/quote/show/2")).json();assert.equal(d.coins,10);assert.equal(d.balance,20);assert.equal(d.purchaseAvailable,false);assert.equal(d.adAvailable,false);});
test("unpublished and invalid episode identities are rejected",async()=>{assert.equal((await call(env(),"/v1/viewer/quote/show/2",true,false)).status,404);assert.equal((await call(env(),"/v1/viewer/quote/show/0")).status,404);});
