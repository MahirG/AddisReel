import test from "node:test";
import assert from "node:assert/strict";
import {handleRevenueAdmin} from "../revenue-admin.js";
function mock(){
 const calls=[];
 return {calls,REVENUE_ADMIN_ENABLED:"1",DB:{prepare(sql){return {all:async()=>({results:[]}),bind(...args){calls.push({sql,args});return {first:async()=>({id:"show"}),run:async()=>({meta:{changes:1}})};}};}}};
}
async function call(env,path,data){const req=new Request("https://example.test/v1/admin/revenue"+path,data===undefined?{}:{method:"PUT",body:JSON.stringify(data)});return handleRevenueAdmin(req,env,new URL(req.url));}
test("disabled configuration has no DB dependency",async()=>assert.equal((await call({},"")).status,503));
test("configuration listing never enables checkout",async()=>assert.deepEqual(await(await call(mock(),"")).json(),{checkoutAvailable:false,packages:[],passes:[]}));
test("coin package accepts integer santim and bounded quantities",async()=>{const env=mock();const r=await call(env,"/packages",{id:"basic",title:"Basic",coins:100,amountMinor:5000,enabled:1});assert.equal(r.status,200);assert.deepEqual(env.calls.at(-1).args,["basic","Basic",100,5000,1]);assert.equal((await r.json()).checkoutAvailable,false);});
test("invalid package and pass prices do not write",async()=>{const env=mock();for(const amountMinor of [0,-1,12.5,100000001])assert.equal((await call(env,"/packages",{id:"basic",title:"Basic",coins:100,amountMinor,enabled:1})).status,400);assert.equal(env.calls.length,0);});
test("pass duration bounded and offer scoped",async()=>{const env=mock();assert.equal((await call(env,"/passes",{seriesId:"show",amountMinor:9900,durationSeconds:0,enabled:1})).status,400);const r=await call(env,"/passes",{seriesId:"show",amountMinor:9900,durationSeconds:86400,enabled:1});assert.equal(r.status,200);assert.deepEqual(env.calls.at(-1).args,["show",9900,86400,1]);});

test("verified report uses only settled receipts with bounded period",async()=>{
 const env=mock();let query;
 env.DB={prepare(sql){return {bind(...args){query={sql,args};return {first:async()=>({coin_count:2,coin_minor:10000,pass_count:1,pass_minor:9900})};}};}};
 const response=await call(env,"/report?days=7"),d=await response.json();
 assert.equal(response.status,200);assert.equal(d.grossMinor,19900);assert.equal(d.currency,"ETB");assert.equal(d.coinCount,2);assert.equal(d.passCount,1);assert.equal(d.until-d.since,7*86400);assert.equal(d.checkoutAvailable,false);
 assert.match(query.sql,/verified_coin_payments/);assert.match(query.sql,/verified_pass_payments/);assert.equal(query.args.length,8);
});
test("invalid report period never queries database",async()=>{const env=mock();assert.equal((await call(env,"/report?days=365")).status,400);assert.equal(env.calls.length,0);});
test("missing report is not displayed as zero receipts",async()=>{const env=mock();env.DB={prepare(){return {bind(){return {first:async()=>null};}};}};await assert.rejects(()=>call(env,"/report"),/Report unavailable/);});
