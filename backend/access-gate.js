import {viewerAccountsEnabled,resolveAccountViewer} from "./viewer-accounts.js";
// Feature-gated viewer access. Rights and drip scheduling must be checked before calling.
export const accessEnabled=env=>env.ACCESS_GATE_ENABLED==="1";
export function isEpisodeLocked(number,policy,override){
 if(policy!==null&&policy!==undefined&&number<=Number(policy))return false;
 if(override!==null&&override!==undefined)return Number(override)===1;
 return policy!==null&&policy!==undefined&&number>Number(policy);
}
export async function viewerId(request){
 const match=/^Bearer ([a-f0-9]{64})$/.exec(request.headers.get("Authorization")||"");
 if(!match)return null;
 const bytes=await crypto.subtle.digest("SHA-256",new TextEncoder().encode("addisreel-viewer-v1:"+match[1]));
 return Array.from(new Uint8Array(bytes),b=>b.toString(16).padStart(2,"0")).join("");
}
export async function episodeAccess(request,env,episode){
 if(!accessEnabled(env))return {allowed:true,locked:false};
 const policy=await env.DB.prepare("SELECT (SELECT free_episodes_count FROM series_access_policy WHERE series_id=?) AS free_count,(SELECT is_locked FROM episode_access_override WHERE series_id=? AND episode_number=?) AS override").bind(episode.series_id,episode.series_id,episode.number).first();
 if(!policy)throw Error("Access policy query failed");
 if(!isEpisodeLocked(episode.number,policy.free_count,policy.override))return {allowed:true,locked:false};
 // When recoverable accounts are enabled, guest credentials cannot authorize paid media.
 const uid=viewerAccountsEnabled(env)?await resolveAccountViewer(request,env):await viewerId(request);
 if(!uid)return {allowed:false,locked:true,reason:"VIEWER_REQUIRED"};
 const grant=await env.DB.prepare("SELECT grant_id FROM viewer_access_grants WHERE viewer_id=? AND series_id=? AND (episode_number=? OR (kind='pass' AND episode_number IS NULL)) AND starts_at<=unixepoch() AND (expires_at IS NULL OR expires_at>unixepoch()) AND revoked_at IS NULL LIMIT 1").bind(uid,episode.series_id,episode.number).first();
 return {allowed:!!grant,locked:true,reason:grant?null:"UNLOCK_REQUIRED"};
}
export function unlockPayload(episode,access){
 return {code:access.reason,error:"Episode requires an unlock",seriesId:episode.series_id,episode:episode.number,title:episode.title,locked:true,
  options:[{type:"pass",available:false},{type:"coin",available:false},{type:"ad",available:false}]};
}
