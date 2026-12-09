import {resolveAccountViewer,viewerAccountsEnabled} from "./viewer-accounts.js";
const json=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"no-store","X-Content-Type-Options":"nosniff"}});
const idOK=v=>typeof v==="string"&&/^[a-z0-9][a-z0-9-]{0,63}$/.test(v);
async function body(request){
 const reader=request.body?.getReader();if(!reader)throw Error("Invalid body");
 let size=0;const chunks=[];
 try{while(true){const {done,value}=await reader.read();if(done)break;size+=value.byteLength;if(size>2048){await reader.cancel();throw Error("Too large");}chunks.push(value);}}finally{reader.releaseLock();}
 const b=new Uint8Array(size);let i=0;for(const c of chunks){b.set(c,i);i+=c.length;}
 return JSON.parse(new TextDecoder().decode(b));
}
export async function handleViewerLibrary(request,env,url,playableEpisode){
 if(!viewerAccountsEnabled(env)||env.VIEWER_LIBRARY_ENABLED!=="1")return json({code:"LIBRARY_DISABLED"},503);
 const uid=await resolveAccountViewer(request,env);
 if(!uid)return json({error:"Sign-in required"},401);
 const path=url.pathname;
 if(request.method==="GET"&&path==="/v1/viewer/library"){
  const [saves,history,progress]=await env.DB.batch([
   env.DB.prepare("SELECT series_id FROM viewer_library_saves WHERE viewer_id=? ORDER BY saved_at DESC,series_id LIMIT 500").bind(uid),
   env.DB.prepare("SELECT series_id,episode_number FROM viewer_library_history WHERE viewer_id=? ORDER BY viewed_at DESC,series_id LIMIT 100").bind(uid),
   env.DB.prepare("SELECT series_id,episode_number FROM viewer_library_progress WHERE viewer_id=? AND completed=1 ORDER BY viewed_at DESC,series_id,episode_number LIMIT 5000").bind(uid)
  ]);
  return json({saved:saves.results,history:history.results,completed:progress.results});
 }
 if(request.method==="DELETE"&&path==="/v1/viewer/library/history"){
  await env.DB.prepare("DELETE FROM viewer_library_history WHERE viewer_id=?").bind(uid).run();return json({ok:true});
 }
 if(request.method!=="PUT"||!["/v1/viewer/library/save","/v1/viewer/library/progress"].includes(path))return json({error:"Not found"},404);
 let d;try{d=await body(request);}catch{return json({error:"Invalid request"},400);}
 if(!d||!idOK(d.seriesId))return json({error:"Invalid series"},400);
 if(path.endsWith("/save")){
  if(typeof d.active!=="boolean")return json({error:"Invalid bookmark"},400);
  if(d.active){
   const available=await env.DB.prepare("SELECT number FROM episodes WHERE series_id=? AND status='published' AND licensed=1 AND media_prefix IS NOT NULL ORDER BY number LIMIT 1").bind(d.seriesId).first();
   if(!available||!await playableEpisode(env,d.seriesId,available.number))return json({error:"Unavailable"},404);
   const limit=await env.DB.prepare("SELECT COUNT(*) AS n FROM viewer_library_saves WHERE viewer_id=?").bind(uid).first();
   if(Number(limit?.n)>=500)return json({error:"Library limit reached"},409);
  }
  await env.DB.prepare(d.active?"INSERT OR IGNORE INTO viewer_library_saves(viewer_id,series_id) VALUES(?,?)":"DELETE FROM viewer_library_saves WHERE viewer_id=? AND series_id=?").bind(uid,d.seriesId).run();
  return json({saved:d.active});
 }
 if(!Number.isInteger(d.episode)||d.episode<1||d.episode>10000||typeof d.completed!=="boolean")return json({error:"Invalid progress"},400);
 if(!await playableEpisode(env,d.seriesId,d.episode))return json({error:"Unavailable"},404);
 await env.DB.batch([
  env.DB.prepare("INSERT INTO viewer_library_progress(viewer_id,series_id,episode_number,completed) VALUES(?,?,?,?) ON CONFLICT(viewer_id,series_id,episode_number) DO UPDATE SET completed=MAX(completed,excluded.completed),viewed_at=unixepoch()").bind(uid,d.seriesId,d.episode,d.completed?1:0),
  env.DB.prepare("INSERT INTO viewer_library_history(viewer_id,series_id,episode_number) VALUES(?,?,?) ON CONFLICT(viewer_id,series_id) DO UPDATE SET episode_number=excluded.episode_number,viewed_at=unixepoch()").bind(uid,d.seriesId,d.episode)
 ]);
 return json({ok:true});
}
