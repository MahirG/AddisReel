const json=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"private, no-store","X-Content-Type-Options":"nosniff"}});
const bad=(error,status=400)=>json({error},status);
const latest="COALESCE((SELECT state FROM creator_content_events WHERE episode_id=e.id ORDER BY seq DESC LIMIT 1),'submitted')";
export function allowedReview(from,to){return ({submitted:["under_review","rejected"],under_review:["changes_required","approved","rejected"],changes_required:[],approved:[],rejected:[]}[from]||[]).includes(to)}
async function input(request){
 const reader=request.body?.getReader();if(!reader)throw Error("body");let size=0,raw="";const decoder=new TextDecoder();
 try{while(true){const {value,done}=await reader.read();if(done)break;size+=value.byteLength;if(size>4096){await reader.cancel();throw Error("large")}raw+=decoder.decode(value,{stream:true})}return JSON.parse(raw+decoder.decode())}finally{reader.releaseLock()}
}
export async function creatorCommand(env,cid){
 const rows=await env.DB.prepare("SELECT e.id,e.project_id,e.number,e.title,e.status,e.source_bytes,"+latest+" AS review_state,(SELECT note FROM creator_content_events WHERE episode_id=e.id ORDER BY seq DESC LIMIT 1) AS review_note,l.series_id,l.episode_number,j.status AS processing_state,j.progress AS processing_progress,ep.status AS catalog_status,ep.licensed AS catalog_licensed,s.status AS series_status,s.licensed AS series_licensed,CASE WHEN s.poster_key IS NOT NULL AND length(trim(s.poster_key))>0 THEN 1 ELSE 0 END AS catalog_poster_recorded,ps.premiere_at,ps.state AS premiere_state,es.release_at,es.state AS release_state,(SELECT release_at FROM creator_premiere_requests WHERE episode_id=e.id ORDER BY seq DESC LIMIT 1) AS requested_at,CASE WHEN l.series_id IS NOT NULL AND EXISTS(SELECT 1 FROM title_rights r WHERE r.series_id=l.series_id AND r.creator_id=p.creator_id AND r.status='approved' AND r.checked_chain_of_title=1 AND r.checked_exclusivity=1 AND r.evidence_key IS NOT NULL AND r.start_date<=date('now') AND (r.end_date IS NULL OR r.end_date>=date('now'))) THEN 1 ELSE 0 END AS rights_valid FROM creator_studio_episodes e JOIN creator_studio_projects p ON p.id=e.project_id LEFT JOIN creator_processing_links l ON l.creator_episode_id=e.id LEFT JOIN video_processing_jobs j ON j.id=l.job_id LEFT JOIN episodes ep ON ep.series_id=l.series_id AND ep.number=l.episode_number LEFT JOIN series s ON s.id=l.series_id LEFT JOIN premiere_schedules ps ON ps.series_id=l.series_id LEFT JOIN episode_release_schedules es ON es.series_id=l.series_id AND es.episode_number=l.episode_number WHERE p.creator_id=? ORDER BY e.created_at DESC LIMIT 500").bind(cid).all();
 const activity=await env.DB.prepare("SELECT v.seq,v.episode_id,v.state,v.note,v.created_at,e.title FROM creator_content_events v JOIN creator_studio_episodes e ON e.id=v.episode_id JOIN creator_studio_projects p ON p.id=e.project_id WHERE p.creator_id=? ORDER BY v.seq DESC LIMIT 100").bind(cid).all();
 return {episodes:rows.results||[],activity:activity.results||[]};
}
export async function handleCreatorCommand(request,env,url,cid){
 try{
  if(url.pathname==="/v1/creator/studio/command"&&request.method==="GET")return json(await creatorCommand(env,cid));
  const m=/^\/v1\/creator\/studio\/command\/([a-f0-9-]{36})\/(resubmit|premiere)$/.exec(url.pathname);
  if(!m||request.method!=="POST")return bad("Command route not found",404);
  const row=await env.DB.prepare("SELECT e.id,e.status,"+latest+" AS review_state FROM creator_studio_episodes e JOIN creator_studio_projects p ON p.id=e.project_id WHERE e.id=? AND p.creator_id=?").bind(m[1],cid).first();
  if(!row||row.status!=="submitted")return bad("Submission not found",404);
  let d;try{d=await input(request)}catch{return bad("Invalid request")}
  if(m[2]==="resubmit"){
   if(row.review_state!=="changes_required"||typeof d.note!=="string"||d.note.trim().length<5||d.note.length>1000)return bad("Explain how the requested changes were addressed",409);
   const event=await env.DB.prepare("INSERT INTO creator_content_events(episode_id,actor,state,note) SELECT ?,'creator','submitted',? WHERE (SELECT state FROM creator_content_events WHERE episode_id=? ORDER BY seq DESC LIMIT 1)='changes_required' RETURNING seq").bind(row.id,d.note.trim(),row.id).first();
   return event?json({state:"submitted"}):bad("Review state changed",409);
  }
  const date=d.releaseAt;
  if(row.review_state!=="approved"||typeof date!=="string"||!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$/.test(date)||!Number.isFinite(Date.parse(date))||new Date(date).toISOString().replace(".000Z","Z")!==date||Date.parse(date)<Date.now()+300000||Date.parse(date)>Date.now()+63072000000)return bad("Approved review and a valid future UTC release date required",409);
  await env.DB.prepare("INSERT INTO creator_premiere_requests(episode_id,release_at) SELECT ?,? WHERE NOT EXISTS(SELECT 1 FROM creator_premiere_requests WHERE episode_id=? AND release_at=?)").bind(row.id,date,row.id,date).run();
  return json({requestedAt:date,status:"requested"});
 }catch{return bad("Creator command unavailable",503)}
}
export async function handleOwnerReview(request,env,url){
 try{
  const m=/^\/v1\/admin\/creator-inbox\/([a-f0-9-]{36})\/review$/.exec(url.pathname);
  if(!m||request.method!=="POST")return bad("Review route not found",404);
  const d=await input(request),row=await env.DB.prepare("SELECT e.id,"+latest+" AS review_state FROM creator_studio_episodes e WHERE e.id=? AND e.status='submitted'").bind(m[1]).first();
  if(!row)return bad("Submission not found",404);
  if(!allowedReview(row.review_state,d.state)||typeof d.note!=="string"||d.note.trim().length<10||d.note.length>1000)return bad("Invalid review transition or missing review note",409);
  const inserted=await env.DB.prepare("INSERT INTO creator_content_events(episode_id,actor,state,note) SELECT ?,'owner',?,? WHERE COALESCE((SELECT state FROM creator_content_events WHERE episode_id=? ORDER BY seq DESC LIMIT 1),'submitted')=? RETURNING seq").bind(row.id,d.state,d.note.trim(),row.id,row.review_state).first();
  return inserted?json({state:d.state}):bad("Review changed; refresh",409);
 }catch{return bad("Review unavailable",503)}
}
