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
