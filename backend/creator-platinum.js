import {resolveAccountViewer} from "./viewer-accounts.js";
import {handleHyperUpload,HYPER_MAX} from "./creator-hyperupload.js";
import {handleCreatorCommand} from "./creator-command.js";
const json=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"private, no-store","X-Content-Type-Options":"nosniff"}});
const idOk=v=>typeof v==="string"&&/^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/.test(v);
const text=(v,min,max)=>typeof v==="string"&&v.trim().length>=min&&v.trim().length<=max;
const MAX=25*1024*1024;
const active="EXISTS(SELECT 1 FROM creator_profiles c WHERE c.id=? AND c.status='verified' AND c.identity_confirmed=1 AND c.authority_confirmed=1)";
async function bounded(request,max){
 const reader=request.body?.getReader();if(!reader)throw Error("body");
 let size=0;const chunks=[];
 try{while(true){const {done,value}=await reader.read();if(done)break;size+=value.byteLength;if(size>max){await reader.cancel();throw Error("size")}chunks.push(value)}}finally{reader.releaseLock()}
 const data=new Uint8Array(size);let offset=0;for(const part of chunks){data.set(part,offset);offset+=part.byteLength}return data;
}
async function body(request){return JSON.parse(new TextDecoder().decode(await bounded(request,8192)))}
const deny=()=>json({error:"Verified creator access required"},403);
export async function handleCreatorStudio(request,env,url){
 let writtenKey=null;
 try{
  const uid=await resolveAccountViewer(request,env);if(!uid)return json({error:"Sign in required"},401);
  const creator=await env.DB.prepare("SELECT c.id,c.display_name FROM creator_viewer_applications a JOIN creator_profiles c ON c.id=a.creator_id JOIN viewer_supabase_identities i ON i.viewer_id=a.viewer_id WHERE a.viewer_id=? AND c.status='verified' AND c.identity_confirmed=1 AND c.authority_confirmed=1").bind(uid).first();
  if(!creator)return deny();
  const cid=creator.id,root="/v1/creator/studio",path=url.pathname,method=request.method;
  if(path===root+"/command"||path.startsWith(root+"/command/"))return await handleCreatorCommand(request,env,url,cid);
  if(path===root&&method==="GET"){
   const projects=await env.DB.prepare("SELECT id,title,genre,synopsis,created_at FROM creator_studio_projects WHERE creator_id=? ORDER BY created_at DESC LIMIT 100").bind(cid).all();
   const episodes=await env.DB.prepare("SELECT e.id,e.project_id,e.number,e.title,e.status,e.source_bytes,e.submitted_at FROM creator_studio_episodes e JOIN creator_studio_projects p ON p.id=e.project_id WHERE p.creator_id=? ORDER BY e.created_at DESC LIMIT 500").bind(cid).all();
   return json({displayName:creator.display_name,projects:projects.results,episodes:episodes.results,maxUploadBytes:HYPER_MAX});
  }
  if(path===root+"/projects"&&method==="POST"){
   let d;try{d=await body(request)}catch{return json({error:"Invalid project"},400)}
   if(!d||!idOk(d.id)||!text(d.title,2,150)||!text(d.genre,2,80)||!text(d.synopsis,2,2000))return json({error:"Title, genre and synopsis are required"},400);
   const existing=await env.DB.prepare("SELECT id,title,genre,synopsis FROM creator_studio_projects WHERE id=? AND creator_id=?").bind(d.id,cid).first();
   if(existing)return json({id:existing.id});
   const row=await env.DB.prepare("INSERT INTO creator_studio_projects(id,creator_id,title,genre,synopsis) SELECT ?,?,?,?,? WHERE "+active+" AND (SELECT COUNT(*) FROM creator_studio_projects WHERE creator_id=?)<100 ON CONFLICT DO NOTHING RETURNING id").bind(d.id,cid,d.title.trim(),d.genre.trim(),d.synopsis.trim(),cid,cid).first();
   return row?json(row,201):json({error:"Project could not be created"},409);
  }
  const project=/^\/v1\/creator\/studio\/projects\/([a-f0-9-]{36})\/episodes$/.exec(path);
  if(project&&method==="POST"){
   let d;try{d=await body(request)}catch{return json({error:"Invalid episode"},400)}
   if(!d||!idOk(d.id)||!text(d.title,1,150)||!Number.isInteger(d.number)||d.number<1||d.number>10000)return json({error:"Valid episode number and title required"},400);
   const owned=await env.DB.prepare("SELECT id FROM creator_studio_projects WHERE id=? AND creator_id=?").bind(project[1],cid).first();if(!owned)return json({error:"Project not found"},404);
   const existing=await env.DB.prepare("SELECT id FROM creator_studio_episodes WHERE id=? AND project_id=?").bind(d.id,owned.id).first();if(existing)return json(existing);
   const row=await env.DB.prepare("INSERT INTO creator_studio_episodes(id,project_id,number,title) SELECT ?,?,?,? WHERE "+active+" AND (SELECT COUNT(*) FROM creator_studio_episodes e JOIN creator_studio_projects p ON p.id=e.project_id WHERE p.creator_id=?)<500 ON CONFLICT DO NOTHING RETURNING id").bind(d.id,owned.id,d.number,d.title.trim(),cid,cid).first();
   return row?json(row,201):json({error:"Episode already exists or limit reached"},409);
  }
  const hyper=/^\/v1\/creator\/studio\/episodes\/([a-f0-9-]{36})\/upload$/.exec(path);
  if(hyper)return await handleHyperUpload(request,env,url,cid,hyper[1]);
  const ep=/^\/v1\/creator\/studio\/episodes\/([a-f0-9-]{36})\/(source|submit)$/.exec(path);
  if(ep){
   const row=await env.DB.prepare("SELECT e.id,e.status,e.source_key FROM creator_studio_episodes e JOIN creator_studio_projects p ON p.id=e.project_id WHERE e.id=? AND p.creator_id=?").bind(ep[1],cid).first();
   if(!row)return json({error:"Episode not found"},404);
   if(ep[2]==="source"&&method==="PUT"){
    if(row.status!=="draft"||row.source_key)return json({error:"Source already uploaded or episode submitted"},409);
    if(request.headers.get("Content-Type")?.split(";")[0]!=="video/mp4")return json({error:"Choose an MP4 file"},415);
    const size=Number(request.headers.get("Content-Length"));if(size>MAX)return json({error:"MP4 exceeds 25 MiB"},413);
    let bytes;try{bytes=await bounded(request,MAX)}catch{return json({error:"Invalid or oversized upload"},413)}
    if(bytes.length<12||String.fromCharCode(...bytes.slice(4,8))!=="ftyp")return json({error:"Invalid MP4 container"},415);
    const key="private/creator-studio/"+cid+"/"+row.id+"/"+crypto.randomUUID()+".mp4";
    await env.MEDIA.put(key,bytes,{httpMetadata:{contentType:"video/mp4"}});writtenKey=key;
    const changed=await env.DB.prepare("UPDATE creator_studio_episodes SET source_key=?,source_bytes=? WHERE id=? AND status='draft' AND source_key IS NULL AND "+active+" RETURNING id").bind(key,bytes.length,row.id,cid).first();
    if(!changed){await env.MEDIA.delete(key);writtenKey=null;return json({error:"Upload could not be attached"},409)}
    writtenKey=null;return json({uploaded:true,bytes:bytes.length},201);
   }
   if(ep[2]==="submit"&&method==="POST"){
    let d;try{d=await body(request)}catch{return json({error:"Invalid submission"},400)}
    if(d?.rightsConfirmed!==true)return json({error:"Confirm title-specific production rights"},400);
    if(row.status==="submitted")return json({status:"submitted"});
    if(!row.source_key||!await env.MEDIA.head(row.source_key))return json({error:"Upload the episode first"},409);
    const changed=await env.DB.prepare("UPDATE creator_studio_episodes SET status='submitted',submitted_at=datetime('now') WHERE id=? AND status='draft' AND source_key=? AND "+active+" RETURNING id").bind(row.id,row.source_key,cid).first();
    return changed?json({status:"submitted"}):json({error:"Submission changed; refresh"},409);
   }
  }
  return json({error:"Studio route not found"},404);
 }catch{if(writtenKey)try{await env.MEDIA.delete(writtenKey)}catch{}return json({error:"Studio temporarily unavailable. Refresh before retrying."},503)}
}
// Only called after requireAdmin in worker.js. Private review inbox, not public publication.
export async function handleCreatorInbox(request,env,url){
 try{
  if(request.method!=="GET")return json({error:"Method not allowed"},405);
  if(url.pathname==="/v1/admin/creator-inbox"){
   const rows=await env.DB.prepare("SELECT e.id,e.number,e.title,e.source_bytes,e.submitted_at,p.id AS project_id,p.title AS project_title,p.genre,p.synopsis,c.id AS creator_id,c.display_name,COALESCE((SELECT state FROM creator_content_events WHERE episode_id=e.id ORDER BY seq DESC LIMIT 1),'submitted') AS review_state,(SELECT note FROM creator_content_events WHERE episode_id=e.id ORDER BY seq DESC LIMIT 1) AS review_note,(SELECT release_at FROM creator_premiere_requests WHERE episode_id=e.id ORDER BY seq DESC LIMIT 1) AS requested_at FROM creator_studio_episodes e JOIN creator_studio_projects p ON p.id=e.project_id JOIN creator_profiles c ON c.id=p.creator_id WHERE e.status='submitted' ORDER BY e.submitted_at DESC LIMIT 200").all();
   return json({submissions:rows.results});
  }
  const match=/^\/v1\/admin\/creator-inbox\/([a-f0-9-]{36})\/source$/.exec(url.pathname);
  if(!match)return json({error:"Not found"},404);
  const row=await env.DB.prepare("SELECT source_key FROM creator_studio_episodes WHERE id=? AND status='submitted'").bind(match[1]).first();
  const object=row?.source_key?await env.MEDIA.get(row.source_key):null;
  if(!object)return json({error:"Not found"},404);
  return new Response(object.body,{headers:{"Content-Type":"video/mp4","Content-Disposition":'attachment; filename="creator-episode.mp4"',"Cache-Control":"private, no-store","X-Content-Type-Options":"nosniff"}});
 }catch{return json({error:"Inbox unavailable"},503)}
}
