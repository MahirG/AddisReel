import {resolveAccountViewer,viewerAccountsEnabled} from "./viewer-accounts.js";
import {accessEnabled,episodeAccess} from "./access-gate.js";
const json=(data,status=200)=>new Response(JSON.stringify(data),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"private, no-store","Vary":"Authorization","X-Content-Type-Options":"nosniff"}});
// Read-only server-authoritative pricing. No credit, debit or grant endpoint here.
export async function handleRevenueQuote(request,env,url,playableEpisode){
 if(!viewerAccountsEnabled(env)||!accessEnabled(env))return json({code:"REVENUE_DISABLED"},503);
 if(request.method!=="GET")return json({error:"Method not allowed"},405);
 const path=url.pathname;
 const quote=/^\/v1\/viewer\/quote\/([a-z0-9][a-z0-9-]{0,63})\/([1-9][0-9]{0,3}|10000)$/.exec(path);
 if(!quote&&path!=="/v1/viewer/balance")return json({error:"Not found"},404);
 const uid=await resolveAccountViewer(request,env);
 if(!uid)return json({code:"VIEWER_REQUIRED"},401);
 if(!quote){
  const row=await env.DB.prepare("SELECT balance FROM viewer_coin_accounts WHERE viewer_id=?").bind(uid).first();
  return json({balance:Number(row?.balance||0),topUpAvailable:false});
 }
 const episode=await playableEpisode(env,quote[1],Number(quote[2]));
 if(!episode)return json({code:"EPISODE_UNAVAILABLE"},404);
 const access=await episodeAccess(request,env,episode);
 if(access.allowed)return json({seriesId:episode.series_id,episode:episode.number,locked:false,coins:0,purchaseAvailable:false});
 if(access.reason!=="UNLOCK_REQUIRED")return json({code:"VIEWER_REQUIRED"},401);
 const row=await env.DB.prepare("SELECT (SELECT coins FROM series_coin_prices WHERE series_id=?) AS coins, COALESCE((SELECT balance FROM viewer_coin_accounts WHERE viewer_id=?),0) AS balance").bind(episode.series_id,uid).first();
 if(!row)throw Error("Revenue quote unavailable");
 return json({seriesId:episode.series_id,episode:episode.number,locked:true,coins:row.coins===null?null:Number(row.coins),balance:Number(row.balance),purchaseAvailable:false,topUpAvailable:false,adAvailable:false,passAvailable:false});
}
