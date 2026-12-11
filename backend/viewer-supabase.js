import {resolveAccountViewer,viewerAccountsEnabled} from "./viewer-accounts.js";
import {OWNER_EMAIL} from "./auth.js";
// Authentication goes straight to Supabase; this bridge never issues an OTP.
const origin="https://plouhhhdmxtpcacgvhhm.supabase.co";
const json=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"no-store","X-Content-Type-Options":"nosniff"}});
const hex=bytes=>Array.from(new Uint8Array(bytes),v=>v.toString(16).padStart(2,"0")).join("");
const hash=async value=>hex(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(value)));
const enabled=env=>viewerAccountsEnabled(env)&&env.SUPABASE_VIEWER_ENABLED==="1"&&typeof env.SUPABASE_PUBLISHABLE_KEY==="string"&&/^sb_publishable_[A-Za-z0-9_-]+$/.test(env.SUPABASE_PUBLISHABLE_KEY);
const validUuid=id=>typeof id==="string"&&/^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/.test(id);
export async function verifiedUser(request,env){
 const auth=request.headers.get("Authorization")||"";
 if(auth.length>8192||!/^Bearer [A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/.test(auth))return null;
 // Explicit timeout controller and manual redirect rejection; never forward credentials to a redirect.
 const controller=new AbortController();
 const timer=setTimeout(()=>controller.abort(),10000);
 let upstream;
 try{upstream=await fetch(origin+"/auth/v1/user",{method:"GET",headers:{apikey:env.SUPABASE_PUBLISHABLE_KEY,Authorization:auth,Accept:"application/json"},redirect:"manual",signal:controller.signal});}
 catch{throw Error("PROVIDER_NETWORK");}
 finally{clearTimeout(timer);}
 if(upstream.status===400||upstream.status===401||upstream.status===403)return null;
 if(!upstream.ok)throw Error("PROVIDER_HTTP_"+upstream.status);
 const user=await upstream.json();
 const email=typeof user.email==="string"?user.email.trim().toLowerCase():"";
 if(!validUuid(user.id)||!user.email_confirmed_at||user.is_anonymous||!email||email===OWNER_EMAIL)return null;
 // The JWT is parsed only after the provider has authenticated it.
 let expires;try{const p=auth.split(".")[1].replace(/-/g,"+").replace(/_/g,"/");expires=JSON.parse(atob(p)).exp;}catch{return null;}
 const now=Math.floor(Date.now()/1000);
 if(!Number.isSafeInteger(expires)||expires<=now+30)return null;
 return {id:user.id,email,expires:Math.min(expires,now+3600)};
}
export async function handleSupabaseViewer(request,env,url){
 if(!enabled(env))return json({code:"EMAIL_UNAVAILABLE"},503);
 const path=url.pathname;
 if(request.method==="GET"&&path==="/v1/viewer/supabase/config")return json({url:origin,publishableKey:env.SUPABASE_PUBLISHABLE_KEY});
 if(request.method==="GET"&&path==="/v1/viewer/supabase/me"){
  const uid=await resolveAccountViewer(request,env);if(!uid)return json({authenticated:false},401);
  const row=await env.DB.prepare("SELECT supabase_user_id FROM viewer_supabase_identities WHERE viewer_id=?").bind(uid).first();
  return row?json({authenticated:true}):json({authenticated:false},404);
 }
 if(request.method!=="POST"||path!=="/v1/viewer/supabase/exchange")return json({error:"Not found"},404);
 // The candidate app token must be independently random. No client-provided identity or admin flag.
 const key=request.headers.get("X-AddisReel-Session")||"";
 if(!/^[a-f0-9]{64}$/.test(key))return json({error:"Invalid request"},400);
 let stage="PROVIDER";
 try{
  const user=await verifiedUser(request,env);if(!user)return json({error:"Verification required"},401);
  stage="IDENTITY";
  const uid=await hash("addisreel-supabase-v1:plouhhhdmxtpcacgvhhm:"+user.id);
  const session=await hash("addisreel-session-v1:"+key);
  const recovery=await hash("addisreel-recovery-v1:"+hex(crypto.getRandomValues(new Uint8Array(32))));
  // Short application session. No legacy email matching or guest purchase reassignment.
  stage="DATABASE_WRITE";
  await env.DB.batch([
   env.DB.prepare("INSERT INTO viewer_accounts(viewer_id,recovery_hash,session_hash,session_expires_at) VALUES(?,?,?,0) ON CONFLICT(viewer_id) DO NOTHING").bind(uid,recovery,await hash("addisreel-disabled:"+hex(crypto.getRandomValues(new Uint8Array(32))))),
   env.DB.prepare("INSERT INTO viewer_supabase_identities(supabase_user_id,viewer_id) VALUES(?,?) ON CONFLICT(supabase_user_id) DO NOTHING").bind(user.id,uid),
   env.DB.prepare("INSERT INTO viewer_supabase_sessions(session_hash,viewer_id,expires_at) VALUES(?,?,?) ON CONFLICT(session_hash) DO UPDATE SET expires_at=excluded.expires_at WHERE viewer_supabase_sessions.viewer_id=excluded.viewer_id").bind(session,uid,user.expires)
  ]);
  stage="DATABASE_READ";
  const confirmed=await env.DB.prepare("SELECT viewer_id FROM viewer_supabase_sessions WHERE session_hash=? AND expires_at>unixepoch()").bind(session).first();
  if(confirmed?.viewer_id!==uid)return json({error:"Session conflict"},409);
  return json({ok:true,email:user.email,expiresIn:Math.max(0,user.expires-Math.floor(Date.now()/1000))});
 }catch(error){
  const reason=stage==="PROVIDER"&&/^PROVIDER_(NETWORK|HTTP_[1-5][0-9]{2})$/.test(error?.message||"")?error.message:stage;
  // Only coarse failure stages, no email, token, SQL parameters or provider body.
  console.warn("viewer_exchange_failed",reason);
  return json({code:"EMAIL_UNAVAILABLE",stage:reason},503);
 }
}
