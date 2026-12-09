const valid=v=>typeof v==="string"&&/^[a-f0-9]{64}$/.test(v);
const hash=async(domain,value)=>Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(domain+value))),b=>b.toString(16).padStart(2,"0")).join("");
const recoveryHash=v=>hash("addisreel-recovery-v1:",v);
const sessionHash=v=>hash("addisreel-session-v1:",v);
const guestHash=v=>hash("addisreel-viewer-v1:",v);
const json=(data,status=200)=>new Response(JSON.stringify(data),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"no-store","X-Content-Type-Options":"nosniff"}});
export const viewerAccountsEnabled=env=>env.VIEWER_ACCOUNTS_ENABLED==="1";
export async function resolveAccountViewer(request,env){
 if(!viewerAccountsEnabled(env))return null;
 const match=/^Bearer ar1\.([a-f0-9]{64})$/.exec(request.headers.get("Authorization")||"");
 if(!match)return null;
 const digest=await sessionHash(match[1]);
 if(env.SUPABASE_VIEWER_ENABLED==="1"){
  const device=await env.DB.prepare("SELECT viewer_id FROM viewer_supabase_sessions WHERE session_hash=? AND expires_at>unixepoch()").bind(digest).first();
  if(device)return device.viewer_id;
 }
 const row=await env.DB.prepare("SELECT viewer_id FROM viewer_accounts WHERE session_hash=? AND session_expires_at>unixepoch()").bind(digest).first();
 return row?.viewer_id||null;
}
async function boundedJson(request){
 if(Number(request.headers.get("Content-Length")||0)>2048)throw Error("invalid");
 const reader=request.body?.getReader();if(!reader)throw Error("invalid");
 const parts=[];let n=0;
 try{while(true){const {done,value}=await reader.read();if(done)break;n+=value.byteLength;if(n>2048){await reader.cancel();throw Error("invalid");}parts.push(value);}}finally{reader.releaseLock();}
 const data=new Uint8Array(n);let offset=0;for(const part of parts){data.set(part,offset);offset+=part.length;}
 const d=JSON.parse(new TextDecoder().decode(data));if(!d||typeof d!=="object"||Array.isArray(d))throw Error("invalid");return d;
}
export async function handleViewerAccount(request,env,url){
 if(!viewerAccountsEnabled(env))return json({code:"ACCOUNTS_DISABLED"},503);
 const path=url.pathname;
 if(request.method==="GET"&&path==="/v1/viewer/account"){
  const uid=await resolveAccountViewer(request,env);return uid?json({authenticated:true}):json({authenticated:false},401);
 }
 if(request.method!=="POST"||!["/v1/viewer/enroll","/v1/viewer/recover","/v1/viewer/logout"].includes(path))return json({error:"Not found"},404);
 if(path==="/v1/viewer/logout"){
  const match=/^Bearer ar1\.([a-f0-9]{64})$/.exec(request.headers.get("Authorization")||"");
  if(!match)return json({error:"Account credential required"},401);
  const digest=await sessionHash(match[1]);
  if(env.SUPABASE_VIEWER_ENABLED==="1")await env.DB.prepare("DELETE FROM viewer_supabase_sessions WHERE session_hash=?").bind(digest).run();
  await env.DB.prepare("UPDATE viewer_accounts SET session_expires_at=0,updated_at=unixepoch() WHERE session_hash=?").bind(digest).run();
  return json({ok:true});
 }
 let d;try{d=await boundedJson(request);}catch{return json({error:"Invalid request"},400);}
 if(!valid(d.recoveryKey)||!valid(d.sessionKey)||d.recoveryKey===d.sessionKey)return json({error:"Invalid credential format"},400);
 const [recovery,session]=await Promise.all([recoveryHash(d.recoveryKey),sessionHash(d.sessionKey)]);
 if(path==="/v1/viewer/enroll"){
  const guest=/^Bearer ([a-f0-9]{64})$/.exec(request.headers.get("Authorization")||"");
  if(!guest)return json({error:"Guest credential required"},401);
  if(guest[1]===d.recoveryKey||guest[1]===d.sessionKey)return json({error:"Credentials must be independent"},400);
  const uid=await guestHash(guest[1]);
  const row=await env.DB.prepare("INSERT INTO viewer_accounts(viewer_id,recovery_hash,session_hash,session_expires_at) VALUES(?,?,?,unixepoch()+7776000) ON CONFLICT DO NOTHING RETURNING viewer_id").bind(uid,recovery,session).first();
  if(row)return json({ok:true},201);
  const same=await env.DB.prepare("SELECT viewer_id FROM viewer_accounts WHERE viewer_id=? AND recovery_hash=? AND session_hash=? AND session_expires_at>unixepoch()").bind(uid,recovery,session).first();
  return same?json({ok:true}):json({error:"Account already enrolled or credential unavailable"},409);
 }
 if(!valid(d.previousRecoveryKey)||[d.recoveryKey,d.sessionKey].includes(d.previousRecoveryKey))return json({error:"Invalid recovery request"},400);
 const previous=await recoveryHash(d.previousRecoveryKey);
 // Atomic compare-and-replace: only one recovery attempt can consume a key.
 const changed=await env.DB.prepare("UPDATE viewer_accounts SET recovery_hash=?,session_hash=?,session_expires_at=unixepoch()+7776000,updated_at=unixepoch() WHERE recovery_hash=? RETURNING viewer_id").bind(recovery,session,previous).first();
 return changed?json({ok:true}):json({error:"Recovery unavailable"},401);
}
