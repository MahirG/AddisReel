import {resolveAccountViewer} from "./viewer-accounts.js";
// Separate viewer namespace; bearer credentials never grant owner permissions.
const json=(value,status=200)=>new Response(JSON.stringify(value),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"no-store","X-Content-Type-Options":"nosniff"}});
const digest=async value=>Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(value))),b=>b.toString(16).padStart(2,"0")).join("");
const keyOK=v=>typeof v==="string"&&/^[a-f0-9]{64}$/.test(v);
export const cleanComment=v=>typeof v==="string"?v.trim().normalize("NFC"):"";
export const validComment=v=>v.length>0&&v.length<=500&&!/[\u0000-\u0008\u000b\u000c\u000e-\u001f]/.test(v);
async function body(request){
 if(Number(request.headers.get("Content-Length")||0)>4096)throw Error("Request too large");
 const reader=request.body?.getReader();if(!reader)throw Error("Invalid request");
 const parts=[];let size=0;
 try{while(true){const {done,value}=await reader.read();if(done)break;size+=value.byteLength;if(size>4096){await reader.cancel();throw Error("Request too large");}parts.push(value);}}finally{reader.releaseLock();}
 const bytes=new Uint8Array(size);let offset=0;for(const part of parts){bytes.set(part,offset);offset+=part.byteLength;}
 const value=JSON.parse(new TextDecoder().decode(bytes));
 if(!value||typeof value!=="object"||Array.isArray(value))throw Error("Invalid request");
 return value;
}
async function viewer(request,env){return resolveAccountViewer(request,env);}
async function rate(env,key,limit){
 const window=Math.floor(Date.now()/60000);
 const row=await env.DB.prepare("INSERT INTO social_rate_limits(bucket,window,hits) VALUES(?,?,1) ON CONFLICT(bucket,window) DO UPDATE SET hits=hits+1 RETURNING hits").bind(key,window).first();
 return Number(row?.hits||0)<=limit;
}
export async function handleSocial(request,env,url,playableEpisode,requireAdmin){
 try{return await socialRoute(request,env,url,playableEpisode,requireAdmin);}catch(error){if(error instanceof SyntaxError||["Request too large","Invalid request"].includes(error.message))return json({error:"Invalid request"},400);throw error;}
}
async function socialRoute(request,env,url,playableEpisode,requireAdmin){
 const path=url.pathname,method=request.method;
 // Moderation is isolated behind existing owner session and exact Origin guard.
 if(path==="/v1/admin/social/comments"||path.startsWith("/v1/admin/social/comments/")){
  const access=await requireAdmin(request,env,url);if(access.error)return access.error;
  if(method==="GET"&&path==="/v1/admin/social/comments"){
   const rows=await env.DB.prepare("SELECT c.id,c.series_id,c.episode_number,c.body,c.status,c.created_at,(SELECT COUNT(*) FROM viewer_comment_reports r WHERE r.comment_id=c.id) AS reports FROM viewer_comments c WHERE c.status='visible' AND EXISTS(SELECT 1 FROM viewer_comment_reports r WHERE r.comment_id=c.id) ORDER BY c.created_at DESC LIMIT 100").all();
   return json({comments:rows.results});
  }
  const m=/^\/v1\/admin\/social\/comments\/([a-f0-9-]{36})$/.exec(path);
  if(method==="PATCH"&&m){const d=await body(request);if(d.status!=="removed")return json({error:"Invalid moderation action"},400);
   await env.DB.prepare("UPDATE viewer_comments SET status=? WHERE id=? AND status!='removed'").bind(d.status,m[1]).run();return json({ok:true});
  }
  return json({error:"Not found"},404);
 }
 const match=/^\/v1\/social\/([a-z0-9][a-z0-9-]{0,63})\/(\d{1,6})(?:\/(like|save|comments)(?:\/([a-f0-9-]{36})(?:\/(like|report))?)?)?$/.exec(path);
 if(!match)return json({error:"Not found"},404);
 const [,series,num,action,commentId,sub]=match,n=Number(num);
 if(n<1||!await playableEpisode(env,series,n))return json({error:"Episode unavailable"},404);
 const uid=await viewer(request,env);
 if(method!=="GET"){
  if(!uid)return json({code:"SIGN_IN_REQUIRED",error:"Sign in to participate"},401);
  const ip=request.headers.get("CF-Connecting-IP")||"unknown";
  // Hash network identifier; retain only coarse minute buckets.
  const pepper=env.ADMIN_TOKEN;if(typeof pepper!=="string"||pepper.length<32)return json({error:"Social service unavailable"},503);
  const rateKey=await crypto.subtle.importKey("raw",new TextEncoder().encode(pepper),{name:"HMAC",hash:"SHA-256"},false,["sign"]);
  const ipBucket=Array.from(new Uint8Array(await crypto.subtle.sign("HMAC",rateKey,new TextEncoder().encode("social-rate:"+ip+":"+Math.floor(Date.now()/86400000)))),b=>b.toString(16).padStart(2,"0")).join("");
  if(!await rate(env,"ip:"+ipBucket,120)||!await rate(env,"viewer:"+uid,30))return json({error:"Too many requests. Try again shortly."},429);
  await env.DB.prepare("DELETE FROM social_rate_limits WHERE rowid IN (SELECT rowid FROM social_rate_limits WHERE window<? LIMIT 100)").bind(Math.floor(Date.now()/60000)-60).run();
  await env.DB.prepare("INSERT OR IGNORE INTO viewer_identities(id) VALUES(?)").bind(uid).run();
 }
 async function summary(){
  const row=await env.DB.prepare("SELECT (SELECT COUNT(*) FROM episode_likes WHERE series_id=? AND episode_number=?) AS likes,(SELECT COUNT(*) FROM viewer_comments WHERE series_id=? AND episode_number=? AND status='visible') AS comments,EXISTS(SELECT 1 FROM episode_likes WHERE series_id=? AND episode_number=? AND viewer_id=?) AS liked,EXISTS(SELECT 1 FROM viewer_saves WHERE series_id=? AND viewer_id=?) AS saved").bind(series,n,series,n,series,n,uid||"",series,uid||"").first();
  return json({likes:Number(row.likes),comments:Number(row.comments),liked:!!row.liked,saved:!!row.saved});
 }
 if(method==="GET"&&!action)return summary();
 if(method==="PUT"&&["like","save"].includes(action)&&!commentId){
  const d=await body(request);if(typeof d.active!=="boolean")return json({error:"active must be boolean"},400);
  if(action==="like")await env.DB.prepare(d.active?"INSERT OR IGNORE INTO episode_likes(viewer_id,series_id,episode_number) VALUES(?,?,?)":"DELETE FROM episode_likes WHERE viewer_id=? AND series_id=? AND episode_number=?").bind(uid,series,n).run();
  else await env.DB.prepare(d.active?"INSERT OR IGNORE INTO viewer_saves(viewer_id,series_id) VALUES(?,?)":"DELETE FROM viewer_saves WHERE viewer_id=? AND series_id=?").bind(uid,series).run();
  return summary();
 }
 if(action!=="comments")return json({error:"Not found"},404);
 if(method==="GET"&&!commentId){
  const offset=Math.floor(Math.max(0,Math.min(1000,Number(url.searchParams.get("offset"))||0)));
  const order=url.searchParams.get("sort")==="top"?"likes DESC,c.created_at DESC,c.id":"c.created_at DESC,c.id";
  const rows=await env.DB.prepare("SELECT c.id,c.parent_id,c.body,c.status,c.created_at,c.edited_at,CASE WHEN c.viewer_id=? THEN 1 ELSE 0 END AS own,(SELECT COUNT(*) FROM viewer_comment_likes l WHERE l.comment_id=c.id) AS likes,EXISTS(SELECT 1 FROM viewer_comment_likes l WHERE l.comment_id=c.id AND l.viewer_id=?) AS liked,COALESCE(p.display_name,'Viewer '||substr(c.viewer_id,1,6)) AS author,COALESCE(p.avatar_id,'') AS avatar_id,p.photo_token FROM viewer_comments c LEFT JOIN viewer_public_profiles p ON p.viewer_id=c.viewer_id WHERE c.series_id=? AND c.episode_number=? AND (c.status='visible' OR (c.status='pending' AND c.viewer_id=?)) ORDER BY "+order+" LIMIT 21 OFFSET ?").bind(uid||"",uid||"",series,n,uid||"",offset).all();
  return json({comments:rows.results.slice(0,20),next:rows.results.length>20?offset+20:null});
 }
 if(method==="POST"&&!commentId){
  if(!await rate(env,"comment:"+uid,5))return json({error:"Please wait before commenting again."},429);
  const d=await body(request),text=cleanComment(d.body),parent=d.parentId||null,id=d.id;
  if(!validComment(text)||typeof id!=="string"||! /^[a-f0-9-]{36}$/.test(id))return json({error:"Enter a comment of 1–500 characters"},400);
  if(parent){const p=await env.DB.prepare("SELECT id FROM viewer_comments WHERE id=? AND series_id=? AND episode_number=? AND status='visible'").bind(parent,series,n).first();if(!p)return json({error:"Reply unavailable"},404);}
  await env.DB.prepare("INSERT OR IGNORE INTO viewer_comments(id,viewer_id,series_id,episode_number,parent_id,body,status) VALUES(?,?,?,?,?,?,'visible')").bind(id,uid,series,n,parent,text).run();
  const stored=await env.DB.prepare("SELECT id,status FROM viewer_comments WHERE id=? AND viewer_id=? AND series_id=? AND episode_number=?").bind(id,uid,series,n).first();
  return stored?json({id,status:stored.status},201):json({error:"Comment ID conflict"},409);
 }
 if(!commentId)return json({error:"Not found"},404);
 const c=await env.DB.prepare("SELECT id,viewer_id,status FROM viewer_comments WHERE id=? AND series_id=? AND episode_number=? AND status!='removed'").bind(commentId,series,n).first();
 if(!c||(c.status!=="visible"&&c.viewer_id!==uid))return json({error:"Comment unavailable"},404);
 if(method==="DELETE"&&!sub&&c.viewer_id===uid){await env.DB.prepare("UPDATE viewer_comments SET status='removed' WHERE id=? AND viewer_id=?").bind(commentId,uid).run();return json({ok:true});}
 if((method==="PATCH"||method==="POST")&&!sub&&c.viewer_id===uid){const d=await body(request),text=cleanComment(d.body);if(!validComment(text))return json({error:"Invalid comment"},400);await env.DB.prepare("UPDATE viewer_comments SET body=?,status='visible',edited_at=unixepoch() WHERE id=? AND viewer_id=? AND status!='removed'").bind(text,commentId,uid).run();return json({ok:true,status:"visible"});}
 if(method==="PUT"&&sub==="like"&&c.status==="visible"){const d=await body(request);if(typeof d.active!=="boolean")return json({error:"Invalid reaction"},400);await env.DB.prepare(d.active?"INSERT OR IGNORE INTO viewer_comment_likes(viewer_id,comment_id) VALUES(?,?)":"DELETE FROM viewer_comment_likes WHERE viewer_id=? AND comment_id=?").bind(uid,commentId).run();return json({ok:true});}
 if(method==="POST"&&sub==="report"&&c.status==="visible"){const d=await body(request),reason=cleanComment(d.reason);if(!reason||reason.length>200)return json({error:"Enter a reason"},400);await env.DB.prepare("INSERT OR IGNORE INTO viewer_comment_reports(viewer_id,comment_id,reason) VALUES(?,?,?)").bind(uid,commentId,reason).run();return json({ok:true});}
 return json({error:"Not allowed"},403);
}

const escapeHtml=value=>String(value||"").replace(/&/g,"&amp;").replace(/</g,"&lt;").replace(/>/g,"&gt;").replace(/"/g,"&quot;").replace(/'/g,"&#39;");
export async function sharePage(env,series,n,playableEpisode,seriesOnly=false){
 const episode=await playableEpisode(env,series,n);if(!episode)return json({error:"Episode unavailable"},404);
 const drama=await env.DB.prepare("SELECT title,description FROM series WHERE id=?").bind(series).first();
 const title=escapeHtml(drama?.title||episode.title),description=escapeHtml(String(drama?.description||"").slice(0,300));
 const url="https://addisreel-catalog.eddieaman475.workers.dev";
 const heading=seriesOnly?title:title+" · Episode "+n;
 const subtitle=seriesOnly?"Short-drama series":"Episode "+n;
 const canonical=url+"/watch/"+series+(seriesOnly?"":"/"+n);
 const image=url+"/v1/posters/"+series;
 const html='<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><meta property="og:title" content="'+heading+'"><meta property="og:description" content="'+description+'"><meta property="og:type" content="website"><meta property="og:site_name" content="AddisReel"><meta property="og:url" content="'+canonical+'"><meta property="og:image" content="'+image+'"><meta property="og:image:alt" content="'+title+'"><meta name="twitter:card" content="summary_large_image"><meta name="twitter:title" content="'+heading+'"><meta name="twitter:description" content="'+description+'"><meta name="twitter:image" content="'+image+'"><link rel="canonical" href="'+canonical+'"><title>'+title+' · AddisReel</title><style>body{margin:0;background:#101318;color:#f6f2ea;font:16px system-ui}main{max-width:380px;margin:24px auto;padding:20px}img{width:100%;aspect-ratio:2/3;object-fit:cover;border-radius:24px}h1{font:32px Georgia}p{line-height:1.6}a{display:block;text-align:center;border-radius:18px;background:#d6e2f4;color:#101318;padding:16px;text-decoration:none;font-weight:700}</style></head><body><main><p>ADDISREEL · CINEMA</p><img src="'+url+'/v1/posters/'+series+'" alt="Movie poster"><h1>'+title+'</h1><p>'+subtitle+'</p><p>'+description+'</p><a href="addisreel://watch/'+series+'/'+n+'">Open AddisReel</a><p>Open the installed AddisReel app to watch.</p></main></body></html>';
 return new Response(html,{headers:{"Content-Type":"text/html; charset=utf-8","Cache-Control":"no-store","X-Content-Type-Options":"nosniff","Content-Security-Policy":"default-src 'none'; img-src 'self'; style-src 'unsafe-inline'; base-uri 'none'; frame-ancestors 'none'","Referrer-Policy":"no-referrer"}});
}
export const moderationHtml='<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>Comment moderation · AddisReel Studio</title><style>body{margin:0;background:#101318;color:#f6f2ea;font:16px system-ui}main{max-width:640px;margin:auto;padding:20px}a{color:#d6e2f4}article{border:1px solid #394555;background:#232933;padding:16px;border-radius:18px;margin:12px 0;overflow-wrap:anywhere}button{border:0;border-radius:12px;padding:12px;margin:4px;background:#d6e2f4;color:#101318;font-weight:600}p{white-space:pre-wrap;line-height:1.5}small{color:#b6c3d5}</style></head><body><main><a href="/admin">← Studio</a><h1>Comment moderation</h1><p>Comments publish immediately. Only reported comments appear here.</p><button id="refresh">Refresh</button><p id="notice" role="status"></p><section id="queue"></section></main><script src="/admin/social.js" defer></script></body></html>';
export const moderationClient=`(()=>{const queue=document.getElementById("queue"),notice=document.getElementById("notice");async function load(){notice.textContent="Loading…";try{const r=await fetch("/v1/admin/social/comments",{credentials:"same-origin"});if(!r.ok)throw Error("Sign in to Studio");const data=await r.json();queue.replaceChildren();for(const c of data.comments){const card=document.createElement("article"),info=document.createElement("small"),p=document.createElement("p");info.textContent=c.series_id+" · Episode "+c.episode_number+" · "+c.status+" · "+c.reports+" reports";p.textContent=c.body;card.append(info,p);for(const [label,status] of [["Remove","removed"]]){if(status==="visible"&&c.status==="visible")continue;const button=document.createElement("button");button.textContent=label;button.onclick=async()=>{button.disabled=true;try{const result=await fetch("/v1/admin/social/comments/"+c.id,{method:"PATCH",credentials:"same-origin",headers:{"Content-Type":"application/json"},body:JSON.stringify({status})});if(!result.ok)throw Error("Unable to update");await load()}catch(e){notice.textContent=e.message;button.disabled=false}};card.append(button)}queue.append(card)}notice.textContent=data.comments.length?data.comments.length+" reported comments":"No reported comments."}catch(e){notice.textContent=e.message}}document.getElementById("refresh").onclick=load;load()})();`;
