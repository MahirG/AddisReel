import {resolveAccountViewer,viewerAccountsEnabled} from "./viewer-accounts.js";
import {OWNER_EMAIL} from "./auth.js";
const encoder=new TextEncoder(),hex=bytes=>Array.from(new Uint8Array(bytes),v=>v.toString(16).padStart(2,"0")).join("");
const json=(data,status=200)=>new Response(JSON.stringify(data),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"no-store","X-Content-Type-Options":"nosniff"}});
const hash=async value=>hex(await crypto.subtle.digest("SHA-256",encoder.encode(value)));
async function mac(env,value){
 const key=await crypto.subtle.importKey("raw",encoder.encode(env.VIEWER_EMAIL_SECRET),{name:"HMAC",hash:"SHA-256"},false,["sign"]);
 return hex(await crypto.subtle.sign("HMAC",key,encoder.encode(value)));
}
function normalizeEmail(value){
 if(typeof value!=="string")return null;
 const email=value.trim().toLowerCase();
 return email.length<=254&&/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)&&email!==OWNER_EMAIL?email:null;
}
async function boundedBody(request){
 const reader=request.body?.getReader();if(!reader)throw Error("Invalid body");
 let size=0;const chunks=[];
 try{while(true){const {done,value}=await reader.read();if(done)break;size+=value.byteLength;if(size>2048){await reader.cancel();throw Error("Too large");}chunks.push(value);}}finally{reader.releaseLock();}
 const data=new Uint8Array(size);let i=0;for(const chunk of chunks){data.set(chunk,i);i+=chunk.length;}
 const d=JSON.parse(new TextDecoder().decode(data));if(!d||typeof d!=="object"||Array.isArray(d))throw Error("Invalid body");return d;
}
function randomCode(){
 const word=new Uint32Array(1);
 do{crypto.getRandomValues(word);}while(word[0]>=4200000000);
 return String(word[0]%100000000).padStart(8,"0");
}
async function limit(env,bucket,seconds,max){
 const window=Math.floor(Date.now()/1000/seconds);
 return !!await env.DB.prepare("INSERT INTO viewer_email_rate(bucket,window,count) VALUES(?,?,1) ON CONFLICT(bucket) DO UPDATE SET window=excluded.window,count=CASE WHEN viewer_email_rate.window=excluded.window THEN viewer_email_rate.count+1 ELSE 1 END WHERE viewer_email_rate.window<>excluded.window OR viewer_email_rate.count<? RETURNING count").bind(bucket,window,max).first();
}
const enabled=env=>viewerAccountsEnabled(env)&&env.VIEWER_EMAIL_ENABLED==="1"&&typeof env.VIEWER_EMAIL_SECRET==="string"&&env.VIEWER_EMAIL_SECRET.length>=32&&typeof env.VIEWER_EMAIL_DELIVERY?.fetch==="function";
export async function handleViewerEmail(request,env,url){
 if(!enabled(env))return json({code:"EMAIL_UNAVAILABLE"},503);
 const path=url.pathname;
 if(request.method==="GET"&&path==="/v1/viewer/email/me"){
  const uid=await resolveAccountViewer(request,env);if(!uid)return json({authenticated:false},401);
  const row=await env.DB.prepare("SELECT email FROM viewer_email_identities WHERE viewer_id=?").bind(uid).first();
  return row?json({authenticated:true,email:row.email}):json({authenticated:false},404);
 }
 if(request.method!=="POST")return json({error:"Not found"},404);
 let d;try{d=await boundedBody(request);}catch{return json({error:"Invalid request"},400);}
 if(path==="/v1/viewer/email/start"){
  const email=normalizeEmail(d.email);if(!email)return json({error:"Enter a valid email address"},400);
  const ip=request.headers.get("CF-Connecting-IP");if(!ip)return json({error:"Request unavailable"},503);
  if(!await limit(env,"send-ip:"+await mac(env,"ip:"+ip),900,12)||!await limit(env,"send-email:"+await mac(env,"email:"+email),900,3)||!await limit(env,"send-global",86400,100))return json({error:"Please try later"},429);
  const id=crypto.randomUUID(),code=randomCode(),proof=await mac(env,"code:"+id+":"+code);
  await env.DB.prepare("DELETE FROM viewer_email_challenges WHERE expires_at<unixepoch()-86400").run();
  await env.DB.prepare("INSERT INTO viewer_email_challenges(id,email,code_hash,expires_at) VALUES(?,?,?,unixepoch()+600)").bind(id,email,proof).run();
  try{
   const response=await env.VIEWER_EMAIL_DELIVERY.fetch("https://email-delivery.internal/v1/send",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({to:email,subject:"Your AddisReel verification code",text:"Your verification code is "+code+". It expires in 10 minutes. Never share it."})});
   if(!response.ok)throw Error("Delivery failed");
  }catch{await env.DB.prepare("DELETE FROM viewer_email_challenges WHERE id=?").bind(id).run();return json({code:"EMAIL_UNAVAILABLE"},503);}
  return json({challengeId:id,expiresIn:600},202);
 }
 if(path==="/v1/viewer/email/verify"){
  if(typeof d.challengeId!=="string"||!/^[a-f0-9-]{36}$/.test(d.challengeId)||typeof d.code!=="string"||!/^\d{8}$/.test(d.code)||typeof d.sessionKey!=="string"||! /^[a-f0-9]{64}$/.test(d.sessionKey))return json({error:"Invalid verification"},400);
  const ip=request.headers.get("CF-Connecting-IP");if(!ip)return json({error:"Request unavailable"},503);
  if(!await limit(env,"verify-ip:"+await mac(env,"ip:"+ip),900,60))return json({error:"Please try later"},429);
  const proof=await mac(env,"code:"+d.challengeId+":"+d.code);
  const row=await env.DB.prepare("UPDATE viewer_email_challenges SET attempts=attempts+1,consumed_at=CASE WHEN code_hash=? THEN unixepoch() ELSE NULL END WHERE id=? AND attempts<5 AND consumed_at IS NULL AND expires_at>unixepoch() RETURNING email,consumed_at").bind(proof,d.challengeId).first();
  if(!row?.consumed_at||!normalizeEmail(row.email))return json({error:"Invalid or expired verification code"},401);
  const existing=await env.DB.prepare("SELECT viewer_id FROM viewer_email_identities WHERE email=?").bind(row.email).first();
  const uid=existing?.viewer_id||await mac(env,"viewer-id:"+row.email);
  const session=await hash("addisreel-session-v1:"+d.sessionKey);
  const recovery=await hash("addisreel-recovery-v1:"+hex(crypto.getRandomValues(new Uint8Array(32))));
  await env.DB.batch([
   env.DB.prepare("INSERT INTO viewer_accounts(viewer_id,recovery_hash,session_hash,session_expires_at) VALUES(?,?,?,unixepoch()+7776000) ON CONFLICT(viewer_id) DO UPDATE SET session_hash=excluded.session_hash,session_expires_at=excluded.session_expires_at,updated_at=unixepoch()").bind(uid,recovery,session),
   env.DB.prepare("INSERT INTO viewer_email_identities(email,viewer_id) VALUES(?,?) ON CONFLICT(email) DO NOTHING").bind(row.email,uid)
  ]);
  return json({ok:true});
 }
 return json({error:"Not found"},404);
}
