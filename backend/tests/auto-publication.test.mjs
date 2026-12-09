import test from 'node:test';
import assert from 'node:assert/strict';
import {approveAutoPublication,cancelAutoPublication,reconcileAutoPublication} from '../auto-publication.js';
const job='00000000-0000-4000-8000-000000000001';
function env(row){let queries=[];return {AUTO_PUBLICATION_ENABLED:'1',queries,DB:{prepare(sql){queries.push(sql);return{bind(){return{first:async()=>row,run:async()=>({meta:{changes:1}})}}}}}}}
test('disabled autopublish never touches the database',async()=>{
 const e={AUTO_PUBLICATION_ENABLED:'0'};
 assert.deepEqual(await approveAutoPublication(e,job),{status:'disabled'});
 assert.deepEqual(await reconcileAutoPublication(e,job,()=>{throw Error('unexpected')}),{status:'disabled'});
});
test('no eligible intent, no media check',async()=>{
 assert.equal((await reconcileAutoPublication(env(null),job,()=>{throw Error('unexpected')})).status,'not_eligible');
});
test('ready job cannot publish without owner approval',async()=>{
 assert.equal((await reconcileAutoPublication(env({state:'canceled',status:'ready',episode_status:'draft'}),job,()=>{throw Error('unexpected')})).status,'waiting');
});
test('approved job waits until conversion ready',async()=>{
 assert.equal((await reconcileAutoPublication(env({state:'approved',status:'processing',episode_status:'draft'}),job,()=>{throw Error('unexpected')})).status,'waiting');
});
test('incomplete HLS never reaches publication',async()=>{
 const e=env({state:'approved',status:'ready',episode_status:'draft',media_prefix:'series/demo/episodes/1',source_key:'series/demo/episodes/1/source.bin'});
 assert.equal((await reconcileAutoPublication(e,job,async()=> 'Missing segment')).status,'media_invalid');
});
test('source mismatch fails before storage validation',async()=>{
 const e=env({state:'approved',status:'ready',episode_status:'draft',media_prefix:'series/demo/episodes/1',source_key:'other/source.bin'});
 assert.equal((await reconcileAutoPublication(e,job,()=>{throw Error('unexpected')})).status,'source_mismatch');
});
