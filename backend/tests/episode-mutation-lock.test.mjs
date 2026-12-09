import test from "node:test";
import assert from "node:assert/strict";
import {acquireEpisodeMutation,acquireJobMutation,approvedPublicationExists,conversionOwnsMedia} from "../episode-mutation-lock.js";
function mock(){
 const locks=new Map();const db={prepare(sql){return {bind(...args){return {async first(){if(sql.startsWith("INSERT INTO episode_mutation_locks")){const key=args.slice(0,2).join(":");if(locks.has(key))return null;locks.set(key,args[2]);return {owner:args[2]};}if(sql.includes("video_processing_jobs WHERE id="))return {series_id:"show",episode_number:1};return null;},async run(){const key=args.slice(0,2).join(":");if(locks.get(key)===args[2])locks.delete(key);return {meta:{changes:1}};}};}};}};
 return {DB:db,AUTO_PUBLICATION_ENABLED:"1"};
}
test("disabled mode uses no DB",async()=>{
 const env={};const lock=await acquireEpisodeMutation(env,"show",1);assert.equal(lock.allowed,true);await lock.release();assert.equal(await approvedPublicationExists(env,"show",1),false);assert.equal(await conversionOwnsMedia(env,"show",1),false);
});
test("same episode denies concurrent writer and allows different episodes",async()=>{
 const env=mock(),a=await acquireEpisodeMutation(env,"show",1),b=await acquireJobMutation(env,"job"),c=await acquireEpisodeMutation(env,"show",2);
 assert.equal(a.allowed,true);assert.equal(b.allowed,false);assert.equal(c.allowed,true);
 await a.release();const next=await acquireJobMutation(env,"job");assert.equal(next.allowed,true);
 await a.release();assert.equal((await acquireEpisodeMutation(env,"show",1)).allowed,false);
 await next.release();await c.release();
});
