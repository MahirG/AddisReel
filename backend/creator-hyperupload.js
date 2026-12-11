// The caller authenticates the viewer and resolves a currently verified creator.
export const HYPER_MAX=512*1024*1024;
export const PART=8*1024*1024;
const json=(v,status=200)=>new Response(JSON.stringify(v),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"private, no-store","X-Content-Type-Options":"nosniff"}});
const bad=(error,status=400)=>json({error},status);
const shaOk=v=>typeof v==="string"&&/^[a-f0-9]{64}$/.test(v);
const active="EXISTS(SELECT 1 FROM creator_profiles c WHERE c.id=? AND c.status='verified' AND c.identity_confirmed=1 AND c.authority_confirmed=1)";
async function bytes(request,max){
 const reader=request.body?.getReader();if(!reader)throw Error("body");
 const chunks=[];let n=0;
 try{while(true){const {done,value}=await reader.read();if(done)break;n+=value.byteLength;if(n>max){await reader.cancel();throw Error("size")}chunks.push(value)}}finally{reader.releaseLock()}
 const out=new Uint8Array(n);let i=0;for(const chunk of chunks){out.set(chunk,i);i+=chunk.byteLength}return out;
}
async function input(request){return JSON.parse(new TextDecoder().decode(await bytes(request,4096)))}
const digest=async b=>Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",b)),x=>x.toString(16).padStart(2,"0")).join("");
export function partLength(total,n){const count=Math.ceil(total/PART);return Number.isInteger(n)&&n>=1&&n<=count?Math.min(PART,total-(n-1)*PART):0}
async function state(env,id){return env.DB.prepare("SELECT * FROM creator_upload_sessions WHERE episode_id=?").bind(id).first()}
async function parts(env,id){return (await env.DB.prepare("SELECT part_number,size,sha,etag FROM creator_upload_parts WHERE episode_id=? ORDER BY part_number").bind(id).all()).results||[]}
async function response(env,s){return json({state:s.state,totalBytes:s.total_bytes,partSize:PART,fileSha:s.file_sha,parts:(await parts(env,s.episode_id)).map(p=>({number:p.part_number,bytes:p.size,sha:p.sha}))})}
export async function handleHyperUpload(request,env,url,cid,id){
 let lock=null;
 try{
  const episode=await env.DB.prepare("SELECT e.id,e.status,e.source_key FROM creator_studio_episodes e JOIN creator_studio_projects p ON p.id=e.project_id WHERE e.id=? AND p.creator_id=?").bind(id,cid).first();
  if(!episode)return bad("Episode not found",404);
  const action=url.searchParams.get("action"),method=request.method;
  let s=await state(env,id);
  if(method==="GET")return s?response(env,s):json({state:"none",partSize:PART});
  if(method==="POST"&&action==="start"){
   let d;try{d=await input(request)}catch{return bad("Invalid upload request")}
   if(!d||!Number.isSafeInteger(d.size)||d.size<12||d.size>HYPER_MAX||!shaOk(d.fileSha))return bad("Select an MP4 between 12 bytes and 512 MiB");
   if(s){if(s.total_bytes!==d.size||s.file_sha!==d.fileSha)return bad("Select the original file to resume",409);return response(env,s)}
   if(episode.status!=="draft"||episode.source_key)return bad("Episode is no longer an empty draft",409);
   const key="private/creator-studio/"+cid+"/"+id+"/"+crypto.randomUUID()+".mp4";
   const upload=await env.MEDIA.createMultipartUpload(key,{httpMetadata:{contentType:"video/mp4"}});
   try{
    const created=await env.DB.prepare("INSERT INTO creator_upload_sessions(episode_id,object_key,upload_id,total_bytes,file_sha) SELECT ?,?,?,?,? WHERE "+active+" AND EXISTS(SELECT 1 FROM creator_studio_episodes WHERE id=? AND status='draft' AND source_key IS NULL) ON CONFLICT DO NOTHING RETURNING episode_id").bind(id,key,upload.uploadId,d.size,d.fileSha,cid,id).first();
    if(!created)await upload.abort();
   }catch(e){try{await upload.abort()}catch{}throw e}
   s=await state(env,id);if(!s||s.total_bytes!==d.size||s.file_sha!==d.fileSha)return bad("Upload could not be started; refresh",409);
   return response(env,s);
  }
  if(!s)return bad("Start an upload first",409);
  if(s.state==="complete")return response(env,s);
  if(episode.status!=="draft"||episode.source_key&&episode.source_key!==s.object_key)return bad("Episode is no longer available for upload",409);
  const token=crypto.randomUUID();
  const acquired=await env.DB.prepare("UPDATE creator_upload_sessions SET lock_token=?,lock_until=unixepoch()+300 WHERE episode_id=? AND state='open' AND lock_until<=unixepoch() AND "+active+" RETURNING episode_id").bind(token,id,cid).first();
  if(!acquired)return bad("Upload is busy; retry shortly",409);
  lock=token;s=await state(env,id);
  const upload=env.MEDIA.resumeMultipartUpload(s.object_key,s.upload_id);
  if(method==="PUT"&&action==="part"){
   const n=Number(url.searchParams.get("part")),size=partLength(s.total_bytes,n),expected=request.headers.get("X-Upload-SHA256");
   if(!size||!shaOk(expected))return bad("Invalid part");
   const old=await env.DB.prepare("SELECT sha,size FROM creator_upload_parts WHERE episode_id=? AND part_number=?").bind(id,n).first();
   if(old)return old.sha===expected&&old.size===size?json({number:n,bytes:size}):bad("Part differs from original file",409);
   let data;try{data=await bytes(request,PART)}catch{return bad("Part too large",413)}
   if(data.length!==size||await digest(data)!==expected)return bad("Part checksum mismatch",422);
   if(n===1&&(data.length<12||String.fromCharCode(...data.slice(4,8))!=="ftyp"))return bad("Invalid MP4 container",415);
   const stored=await upload.uploadPart(n,data);
   const saved=await env.DB.prepare("INSERT INTO creator_upload_parts(episode_id,part_number,size,sha,etag) SELECT ?,?,?,?,? WHERE EXISTS(SELECT 1 FROM creator_upload_sessions WHERE episode_id=? AND lock_token=? AND state='open') AND "+active+" ON CONFLICT DO NOTHING RETURNING part_number").bind(id,n,size,expected,stored.etag,id,token,cid).first();
   return saved?json({number:n,bytes:size}):bad("Part not confirmed; retry",409);
  }
  if(method==="POST"&&action==="complete"){
   const all=await parts(env,id),count=Math.ceil(s.total_bytes/PART);
   if(all.length!==count||all.some((p,i)=>p.part_number!==i+1||p.size!==partLength(s.total_bytes,i+1)))return bad("Upload is incomplete",409);
   // A lost response after R2 completion is recoverable without re-uploading.
   let object=await env.MEDIA.head(s.object_key);
   if(!object){try{object=await upload.complete(all.map(p=>({partNumber:p.part_number,etag:p.etag})))}catch{object=await env.MEDIA.head(s.object_key)}}
   if(!object||object.size!==s.total_bytes)return bad("Object completion not verified; retry",409);
   const attached=await env.DB.prepare("UPDATE creator_studio_episodes SET source_key=?,source_bytes=? WHERE id=? AND status='draft' AND (source_key IS NULL OR source_key=?) AND "+active+" RETURNING id").bind(s.object_key,s.total_bytes,id,s.object_key,cid).first();
   if(!attached)return bad("Source attachment could not be confirmed",409);
   await env.DB.prepare("UPDATE creator_upload_sessions SET state='complete' WHERE episode_id=? AND lock_token=?").bind(id,token).run();
   return json({state:"complete",totalBytes:s.total_bytes});
  }
  if(method==="DELETE"&&action==="abort"){
   if(await env.MEDIA.head(s.object_key))return bad("Completed object exists; retry completion instead",409);
   try{await upload.abort()}catch{/* R2 may already have expired the multipart session */}
   await env.DB.prepare("DELETE FROM creator_upload_parts WHERE episode_id=? AND EXISTS(SELECT 1 FROM creator_upload_sessions WHERE episode_id=? AND lock_token=?)").bind(id,id,token).run();
   await env.DB.prepare("DELETE FROM creator_upload_sessions WHERE episode_id=? AND lock_token=?").bind(id,token).run();
   return json({state:"aborted"});
  }
  return bad("Upload route not found",404);
 }catch{return bad("Transfer interrupted. Resume or refresh upload status.",503)}
 finally{if(lock)try{await env.DB.prepare("UPDATE creator_upload_sessions SET lock_token=NULL,lock_until=0 WHERE episode_id=? AND lock_token=?").bind(id,lock).run()}catch{}}
}
// Owner explicitly chooses a draft and approved title rights. The private source
// is streamed to the existing canonical processor prefix; never auto-published.
export async function queueCreatorSource(env,id,series,number){
 try{
  const existing=await env.DB.prepare("SELECT l.series_id,l.episode_number,l.job_id,j.status,j.progress FROM creator_processing_links l JOIN video_processing_jobs j ON j.id=l.job_id WHERE l.creator_episode_id=?").bind(id).first();
  if(existing)return existing.series_id===series&&existing.episode_number===number?json(existing):bad("Submission already linked to another episode",409);
  const source=await env.DB.prepare("SELECT e.source_key,e.source_bytes,p.creator_id,p.title AS project_title FROM creator_studio_episodes e JOIN creator_studio_projects p ON p.id=e.project_id JOIN creator_profiles c ON c.id=p.creator_id WHERE e.id=? AND e.status='submitted' AND (SELECT state FROM creator_content_events WHERE episode_id=e.id ORDER BY seq DESC LIMIT 1)='approved' AND c.status='verified' AND c.identity_confirmed=1 AND c.authority_confirmed=1").bind(id).first();
  const target=await env.DB.prepare("SELECT e.media_prefix,s.title FROM episodes e JOIN series s ON s.id=e.series_id WHERE e.series_id=? AND e.number=? AND e.status='draft' AND e.licensed=0").bind(series,number).first();
  if(!source?.source_key||!target?.media_prefix)return bad("Submitted source and unlicensed draft required",409);
  const rights=await env.DB.prepare("SELECT id FROM title_rights WHERE series_id=? AND creator_id=? AND status='approved' AND checked_chain_of_title=1 AND checked_exclusivity=1 AND evidence_key IS NOT NULL AND start_date<=date('now') AND (end_date IS NULL OR end_date>=date('now'))").bind(series,source.creator_id).first();
  if(!rights)return bad("Approved title rights for this creator are required",409);
  if(await env.DB.prepare("SELECT id FROM video_processing_jobs WHERE series_id=? AND episode_number=?").bind(series,number).first())return bad("Destination already has a processing job",409);
  const prefix=target.media_prefix,key=prefix+"/source.bin";
  if(await env.MEDIA.head(prefix+"/source.mp4")||await env.MEDIA.head(prefix+"/master.m3u8")||await env.MEDIA.head(prefix+"/video.mp4"))return bad("Choose an empty draft",409);
  let copied=await env.MEDIA.head(key);
  if(copied&&copied.customMetadata?.creatorSubmission!==id)return bad("Destination source already exists",409);
  if(!copied){
   const object=await env.MEDIA.get(source.source_key);
   if(!object?.body||object.size!==source.source_bytes)return bad("Private source is unavailable",409);
   const stream=new FixedLengthStream(object.size);
   const [result]=await Promise.all([env.MEDIA.put(key,stream.readable,{onlyIf:{etagDoesNotMatch:"*"},httpMetadata:{contentType:"application/octet-stream"},customMetadata:{creatorSubmission:id}}),object.body.pipeTo(stream.writable)]);
   copied=result||await env.MEDIA.head(key);
  }
  if(!copied||copied.size!==source.source_bytes||copied.customMetadata?.creatorSubmission!==id)return bad("Source copy not verified",409);
  const job=crypto.randomUUID();
  await env.DB.batch([
   env.DB.prepare("INSERT INTO video_processing_jobs(id,series_id,episode_number,source_key,status) VALUES(?,?,?,?,'queued')").bind(job,series,number,key),
   env.DB.prepare("INSERT INTO creator_processing_links(creator_episode_id,series_id,episode_number,job_id) VALUES(?,?,?,?)").bind(id,series,number,job)
  ]);
  return json({jobId:job,status:"queued"},202);
 }catch{return bad("Processing handoff could not be confirmed; retry",503)}
}
