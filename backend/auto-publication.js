import {rightsPredicate} from "./rights.js";
import {videoDigests,duplicateError} from "./publication-identity.js";
export const autoPublicationEnabled=env=>env.AUTO_PUBLICATION_ENABLED==="1";
export async function approveAutoPublication(env,jobId){
 if(!autoPublicationEnabled(env))return {status:"disabled"};
 // Require an already uploaded, queued/processing/ready source and an existing licensed series.
 const row=await env.DB.prepare("INSERT INTO auto_publication_intents(job_id,series_id,episode_number) SELECT j.id,j.series_id,j.episode_number FROM video_processing_jobs j JOIN episodes e ON e.series_id=j.series_id AND e.number=j.episode_number JOIN series s ON s.id=j.series_id WHERE j.id=? AND j.status IN ('queued','processing','ready') AND e.status='draft' AND s.status='published' AND s.licensed=1 AND NOT EXISTS(SELECT 1 FROM video_processing_jobs other WHERE other.series_id=j.series_id AND other.episode_number=j.episode_number AND other.id<>j.id AND other.status IN ('queued','processing','ready')) AND "+rightsPredicate("s")+" ON CONFLICT DO NOTHING RETURNING job_id").bind(jobId).first();
 if(row)return {status:"approved"};
 const existing=await env.DB.prepare("SELECT state FROM auto_publication_intents WHERE job_id=?").bind(jobId).first();
 return {status:existing?.state||"not_eligible"};
}
// Separately gated rollout: automatic consent is only for never-published draft
// episodes in a rights-cleared published series. Canceled intents remain canceled.
export const defaultAutoPublicationEnabled=env=>autoPublicationEnabled(env)&&env.AUTO_PUBLICATION_DEFAULT==="1";
export async function authorizeDefaultPublication(env,jobId){
 if(!defaultAutoPublicationEnabled(env))return {status:"disabled"};
 const candidate=await env.DB.prepare("SELECT j.id FROM video_processing_jobs j JOIN episodes e ON e.series_id=j.series_id AND e.number=j.episode_number WHERE j.id=? AND j.status IN ('queued','processing','ready') AND e.status='draft' AND NOT EXISTS(SELECT 1 FROM publication_video_keys k WHERE k.series_id=e.series_id AND k.episode_number=e.number)").bind(jobId).first();
 if(!candidate)return {status:"not_eligible"};
 return approveAutoPublication(env,jobId);
}
export async function cancelAutoPublication(env,jobId){
 if(!autoPublicationEnabled(env))return {status:"disabled"};
 const result=await env.DB.prepare("UPDATE auto_publication_intents SET state='canceled' WHERE job_id=? AND state='approved'").bind(jobId).run();
 return {status:result.meta?.changes?"canceled":"not_eligible"};
}
// A verified conversion is necessary, never sufficient. Check rights, owner intent,
// duplicate identities, and current job/episode state again in the publication batch.
export async function reconcileAutoPublication(env,jobId,verifyHlsPackage){
 if(!autoPublicationEnabled(env))return {status:"disabled"};
 const record=await env.DB.prepare("SELECT i.state,j.status,e.status AS episode_status,j.source_key,e.media_prefix,e.series_id,e.number FROM auto_publication_intents i JOIN video_processing_jobs j ON j.id=i.job_id AND j.series_id=i.series_id AND j.episode_number=i.episode_number JOIN episodes e ON e.series_id=i.series_id AND e.number=i.episode_number JOIN series s ON s.id=e.series_id WHERE i.job_id=? AND s.status='published' AND s.licensed=1 AND "+rightsPredicate("s")).bind(jobId).first();
 if(!record)return {status:"not_eligible"};
 if(record.state==="published")return {status:"published"};
 if(record.state!=="approved"||record.status!=="ready"||record.episode_status!=="draft")return {status:"waiting"};
 if(!record.media_prefix||record.source_key!==record.media_prefix+"/source.bin"&&record.source_key!==record.media_prefix+"/source.mp4")return {status:"source_mismatch"};
 const invalid=await verifyHlsPackage(env,record.media_prefix);if(invalid)return {status:"media_invalid"};
 const hashes=await videoDigests(env,record.series_id,record.number,record.media_prefix);
 const guard="EXISTS(SELECT 1 FROM auto_publication_intents i JOIN video_processing_jobs j ON j.id=i.job_id AND j.series_id=i.series_id AND j.episode_number=i.episode_number JOIN episodes e ON e.series_id=i.series_id AND e.number=i.episode_number JOIN series s ON s.id=e.series_id WHERE i.job_id=? AND i.state='approved' AND j.status='ready' AND NOT EXISTS(SELECT 1 FROM video_processing_jobs other WHERE other.series_id=j.series_id AND other.episode_number=j.episode_number AND other.id<>j.id AND other.status IN ('queued','processing','ready')) AND j.source_key=? AND e.status='draft' AND e.media_prefix=? AND s.status='published' AND s.licensed=1 AND "+rightsPredicate("s")+") AND NOT EXISTS(SELECT 1 FROM episodes e WHERE e.status='published' AND e.licensed=1 AND NOT EXISTS(SELECT 1 FROM publication_video_keys k WHERE k.series_id=e.series_id AND k.episode_number=e.number))";
 const args=[jobId,record.source_key,record.media_prefix];
 const claims=hashes.map(hash=>env.DB.prepare("INSERT INTO publication_video_keys(digest,series_id,episode_number) SELECT ?,?,? WHERE "+guard+" AND NOT EXISTS(SELECT 1 FROM publication_video_keys WHERE digest=? AND series_id=? AND episode_number=?)").bind(hash,record.series_id,record.number,...args,hash,record.series_id,record.number));
 try{
 const result=await env.DB.batch([...claims,
 env.DB.prepare("UPDATE episodes SET status='published',licensed=1,updated_at=datetime('now') WHERE series_id=? AND number=? AND "+guard).bind(record.series_id,record.number,...args),
 env.DB.prepare("UPDATE auto_publication_intents SET state='published',published_at=datetime('now') WHERE job_id=? AND state='approved' AND changes()=1").bind(jobId)]);
 return {status:result[claims.length]?.meta?.changes===1?"published":"not_eligible"};
 }catch(e){if(duplicateError(e))return {status:"duplicate_review"};throw e;}
}
