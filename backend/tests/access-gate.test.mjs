import test from 'node:test';
import assert from 'node:assert/strict';
import {isEpisodeLocked,episodeAccess,viewerId,unlockPayload} from '../access-gate.js';
const e={series_id:'sample',number:4,title:'Episode 4'};
const req=(token)=>new Request('https://example.test/v1/play/sample/4',{headers:token?{Authorization:'Bearer '+token}:{}});
function env(policy,grant=null,enabled='1'){
 const queries=[];
 return {ACCESS_GATE_ENABLED:enabled,queries,DB:{prepare(sql){return {bind(...args){queries.push({sql,args});return {async first(){return sql.includes('series_access_policy')?policy:grant;}};}};}}};
}
test('free count and overrides preserve existing catalog',()=>{
 assert.equal(isEpisodeLocked(3,3,null),false);
 assert.equal(isEpisodeLocked(4,3,null),true);
 assert.equal(isEpisodeLocked(4,null,null),false);
 assert.equal(isEpisodeLocked(4,3,0),false);
 assert.equal(isEpisodeLocked(1,3,1),false);
 assert.equal(isEpisodeLocked(4,3,1),true);
});
test('disabled feature does not query D1',async()=>{
 const x=env(null,null,'0');assert.equal((await episodeAccess(req(),x,e)).allowed,true);assert.equal(x.queries.length,0);
});
test('free episodes do not require viewer identity',async()=>{
 const x=env({free_count:4,override:null});assert.equal((await episodeAccess(req(),x,e)).allowed,true);assert.equal(x.queries.length,1);
});
test('locked anonymous requests do not receive media URLs',async()=>{
 const a=await episodeAccess(req(),env({free_count:3,override:null}),e);
 assert.equal(a.allowed,false);assert.equal(a.reason,'VIEWER_REQUIRED');assert.equal('playbackUrl' in unlockPayload(e,a),false);
 assert.ok(unlockPayload(e,a).options.every(o=>!o.available));
});
test('grant lookup scoped to viewer, series and episode with expiry and revocation',async()=>{
 const token='a'.repeat(64),request=req(token),x=env({free_count:3,override:null},{grant_id:'g'});
 assert.equal((await episodeAccess(request,x,e)).allowed,true);
 assert.deepEqual(x.queries[1].args,[await viewerId(request),'sample',4]);
 assert.match(x.queries[1].sql,/revoked_at IS NULL/);assert.match(x.queries[1].sql,/expires_at>unixepoch/);
 assert.equal((await episodeAccess(request,env({free_count:3,override:null}),e)).reason,'UNLOCK_REQUIRED');
});
test('policy lookup failure does not permit access',async()=>{
 await assert.rejects(episodeAccess(req(),env(null),e),/policy query failed/);
});
