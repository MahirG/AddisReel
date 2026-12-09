import {resolveAccountViewer,viewerAccountsEnabled} from "./viewer-accounts.js";
import {accessEnabled,episodeAccess} from "./access-gate.js";
const enabled=env=>env.REWARDED_ADS_ENABLED==="1"&&viewerAccountsEnabled(env)&&accessEnabled(env);
const randomId=()=>Array.from(crypto.getRandomValues(new Uint8Array(32)),b=>b.toString(16).padStart(2,"0")).join("");
const idOK=v=>typeof v==="string"&&/^[a-f0-9]{64}$/.test(v);
const providerOK=v=>typeof v==="string"&&/^[a-z0-9_-]{1,40}$/.test(v);
const placementOK=v=>typeof v==="string"&&v.length>=1&&v.length<=128;
// Internal only: configured provider and placement come from a trusted adapter,
// never from viewer-supplied parameters. No client-facing challenge route yet.
export async function prepareRewardedAd(request,env,{seriesId,episodeNumber,provider,placement},playableEpisode){
 if(!enabled(env))return {status:"disabled"};
 if(!providerOK(provider)||!placementOK(placement)||typeof seriesId!=="string"||!/^[a-z0-9][a-z0-9-]{0,63}$/.test(seriesId)||!Number.isSafeInteger(episodeNumber)||episodeNumber<1||episodeNumber>10000)return {status:"invalid"};
 const viewer=await resolveAccountViewer(request,env);
 if(!viewer)return {status:"account_required"};
 const episode=await playableEpisode(env,seriesId,episodeNumber);
 if(!episode)return {status:"episode_unavailable"};
 const access=await episodeAccess(request,env,episode);
 if(access.allowed)return {status:"already_unlocked"};
 if(access.reason!=="UNLOCK_REQUIRED")return {status:"account_required"};
 const id=randomId();
 const row=await env.DB.prepare("INSERT INTO rewarded_ad_intents(id,viewer_id,series_id,episode_number,provider,placement,expires_at) SELECT ?,?,?,?,?,?,unixepoch()+1800 WHERE NOT EXISTS(SELECT 1 FROM rewarded_ad_intents i WHERE i.viewer_id=? AND i.series_id=? AND i.episode_number=? AND i.expires_at>unixepoch() AND NOT EXISTS(SELECT 1 FROM verified_ad_rewards r WHERE r.intent_id=i.id)) AND NOT EXISTS(SELECT 1 FROM viewer_access_grants g WHERE g.viewer_id=? AND g.series_id=? AND (g.episode_number=? OR (g.kind='pass' AND g.episode_number IS NULL)) AND g.starts_at<=unixepoch() AND (g.expires_at IS NULL OR g.expires_at>unixepoch()) AND g.revoked_at IS NULL) RETURNING id,expires_at").bind(id,viewer,seriesId,episodeNumber,provider,placement,viewer,seriesId,episodeNumber,viewer,seriesId,episodeNumber).first();
 return row?{status:"prepared",challenge:row.id,expiresAt:Number(row.expires_at)}:{status:"already_pending_or_unlocked"};
}
// Only call after independently verifying the ad provider's server-side
// completion signature, reward type, application, placement and challenge.
// No SDK callback or viewer-submitted completion may call this directly.
export async function settleVerifiedAdReward(env,receipt){
 if(!enabled(env))return {status:"disabled"};
 const {challenge,provider,transactionId,placement,completedAt}=receipt||{};
 if(!idOK(challenge)||!providerOK(provider)||typeof transactionId!=="string"||transactionId.length<1||transactionId.length>128||!placementOK(placement)||!Number.isSafeInteger(completedAt)||completedAt<1||completedAt>Math.floor(Date.now()/1000)+60)return {status:"invalid"};
 const row=await env.DB.prepare("SELECT provider,placement,created_at,expires_at FROM rewarded_ad_intents WHERE id=?").bind(challenge).first();
 if(!row||row.provider!==provider||row.placement!==placement||completedAt<Number(row.created_at)||completedAt>Number(row.expires_at))return {status:"manual_review"};
 const result=await env.DB.prepare("INSERT INTO verified_ad_rewards(intent_id,provider,transaction_id,placement,completed_at) VALUES(?,?,?,?,?) ON CONFLICT DO NOTHING").bind(challenge,provider,transactionId,placement,completedAt).run();
 if(Number(result.meta?.changes||0)===1)return {status:"granted"};
 const prior=await env.DB.prepare("SELECT provider,transaction_id,placement,completed_at FROM verified_ad_rewards WHERE intent_id=?").bind(challenge).first();
 return prior&&prior.provider===provider&&prior.transaction_id===transactionId&&prior.placement===placement&&Number(prior.completed_at)===completedAt?{status:"already_granted"}:{status:"manual_review"};
}
