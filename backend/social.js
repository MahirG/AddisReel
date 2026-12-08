// Separate viewer namespace; bearer credentials never grant owner permissions.
const json=(value,status=200)=>new Response(JSON.stringify(value),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"no-store","X-Content-Type-Options":"nosniff"}});
const digest=async value=>Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(value))),b=>b.toString(16).padStart(2,"0")).join("");
const keyOK=v=>typeof v==="string"&&/^[a-f0-9]{64}$/.test(v);
export const cleanComment=v=>typeof v==="string"?v.trim().normalize("NFC"):"";
export const validComment=v=>v.length>0&&v.length<=500&&!/[\u0000-\u0008\u000b\u000c\u000e-\u001f]/.test(v);
async function body(request){
 const bytes=await request.arrayBuffer();
 if(bytes.byteLength>4096)throw Error("Request too large");
 const value=JSON.parse(new TextDecoder().decode(bytes));
 if(!value||typeof value!=="object"||Array.isArray(value))throw Error("Invalid request");
 return value;
}
async function viewer(request,env){
 const token=(request.headers.get("Authorization")||"").replace(/^Bearer /,"");
 if(!keyOK(token))return null;
 const id=await digest("addisreel-viewer-v1:"+token);
 return id;
}
async function rate(env,key,limit){
 const window=Math.floor(Date.now()/60000);
 const row=await env.DB.prepare("INSERT INTO social_rate_limits(bucket,window,hits) VALUES(?,?,1) ON CONFLICT(bucket,window) DO UPDATE SET hits=hits+1 RETURNING hits").bind(key,window).first();
 return Number(row?.hits||0)<=limit;
}
export async function handleSocial(request,env,url,playableEpisode,requireAdmin){
 const path=url.pathname,method=request.method;
 // Moderation is isolated behind existing owner session and exact Origin guard.
 if(path==="/v1/admin/social/comments"||path.startsWith("/v1/admin/social/comments/")){
  const access=await requireAdmin(request,env,url);if(access.error)return access.error;
  if(method==="GET"&&path==="/v1/admin/social/comments"){
   const rows=await env.DB.prepare("SELECT c.id,c.series_id,c.episode_number,c.body,c.status,c.created_at,(SELECT COUNT(*) FROM viewer_comment_reports r WHERE r.comment_id=c.id) AS reports FROM viewer_comments c WHERE c.status='pending' OR (c.status='visible' AND EXISTS(SELECT 1 FROM viewer_comment_reports r WHERE r.comment_id=c.id)) ORDER BY c.created_at DESC LIMIT 100").all();
   return json({comments:rows.results});
  }
  const m=/^\/v1\/admin\/social\/comments\/([a-f0-9-]{36})$/.exec(path);
  if(method==="PATCH"&&m){const d=await body(request);if(!["visible","removed"].includes(d.status))return json({error:"Invalid moderation action"},400);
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
  if(!uid)return json({error:"Viewer credential required"},401);
  const ip=request.headers.get("CF-Connecting-IP")||"unknown";
  // Hash network identifier; retain only coarse minute buckets.
  const ipBucket=await digest("social-rate:"+ip+":"+Math.floor(Date.now()/86400000));
  if(!await rate(env,"ip:"+ipBucket,120)||!await rate(env,"viewer:"+uid,30))return json({error:"Too many requests. Try again shortly."},429);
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
  const offset=Math.max(0,Math.min(1000,Number(url.searchParams.get("offset"))||0));
  const order=url.searchParams.get("sort")==="top"?"likes DESC,c.created_at DESC,c.id":"c.created_at DESC,c.id";
  const rows=await env.DB.prepare("SELECT c.id,c.parent_id,c.body,c.status,c.created_at,c.edited_at,CASE WHEN c.viewer_id=? THEN 1 ELSE 0 END AS own,(SELECT COUNT(*) FROM viewer_comment_likes l WHERE l.comment_id=c.id) AS likes,EXISTS(SELECT 1 FROM viewer_comment_likes l WHERE l.comment_id=c.id AND l.viewer_id=?) AS liked,'Viewer '||substr(c.viewer_id,1,6) AS author FROM viewer_comments c WHERE c.series_id=? AND c.episode_number=? AND (c.status='visible' OR (c.status='pending' AND c.viewer_id=?)) ORDER BY "+order+" LIMIT 21 OFFSET ?").bind(uid||"",uid||"",series,n,uid||"",offset).all();
  return json({comments:rows.results.slice(0,20),next:rows.results.length>20?offset+20:null});
 }
 if(method==="POST"&&!commentId){
  if(!await rate(env,"comment:"+uid,5))return json({error:"Please wait before commenting again."},429);
  const d=await body(request),text=cleanComment(d.body),parent=d.parentId||null,id=d.id;
  if(!validComment(text)||typeof id!=="string"||! /^[a-f0-9-]{36}$/.test(id))return json({error:"Enter a comment of 1–500 characters"},400);
  if(parent){const p=await env.DB.prepare("SELECT id FROM viewer_comments WHERE id=? AND series_id=? AND episode_number=? AND status='visible'").bind(parent,series,n).first();if(!p)return json({error:"Reply unavailable"},404);}
  await env.DB.prepare("INSERT OR IGNORE INTO viewer_comments(id,viewer_id,series_id,episode_number,parent_id,body) VALUES(?,?,?,?,?,?)").bind(id,uid,series,n,parent,text).run();
  const stored=await env.DB.prepare("SELECT id FROM viewer_comments WHERE id=? AND viewer_id=? AND series_id=? AND episode_number=?").bind(id,uid,series,n).first();
  return stored?json({id,status:"pending"},201):json({error:"Comment ID conflict"},409);
 }
 if(!commentId)return json({error:"Not found"},404);
 const c=await env.DB.prepare("SELECT id,viewer_id,status FROM viewer_comments WHERE id=? AND series_id=? AND episode_number=? AND status!='removed'").bind(commentId,series,n).first();
 if(!c||(c.status!=="visible"&&c.viewer_id!==uid))return json({error:"Comment unavailable"},404);
 if(method==="DELETE"&&!sub&&c.viewer_id===uid){await env.DB.prepare("UPDATE viewer_comments SET status='removed' WHERE id=? AND viewer_id=?").bind(commentId,uid).run();return json({ok:true});}
 if(method==="PATCH"&&!sub&&c.viewer_id===uid){const d=await body(request),text=cleanComment(d.body);if(!validComment(text))return json({error:"Invalid comment"},400);await env.DB.prepare("UPDATE viewer_comments SET body=?,status='pending',edited_at=unixepoch() WHERE id=? AND viewer_id=? AND status!='removed'").bind(text,commentId,uid).run();return json({ok:true,status:"pending"});}
 if(method==="PUT"&&sub==="like"&&c.status==="visible"){const d=await body(request);if(typeof d.active!=="boolean")return json({error:"Invalid reaction"},400);await env.DB.prepare(d.active?"INSERT OR IGNORE INTO viewer_comment_likes(viewer_id,comment_id) VALUES(?,?)":"DELETE FROM viewer_comment_likes WHERE viewer_id=? AND comment_id=?").bind(uid,commentId).run();return json({ok:true});}
 if(method==="POST"&&sub==="report"&&c.status==="visible"){const d=await body(request),reason=cleanComment(d.reason);if(!reason||reason.length>200)return json({error:"Enter a reason"},400);await env.DB.prepare("INSERT OR IGNORE INTO viewer_comment_reports(viewer_id,comment_id,reason) VALUES(?,?,?)").bind(uid,commentId,reason).run();return json({ok:true});}
 return json({error:"Not allowed"},403);
}
