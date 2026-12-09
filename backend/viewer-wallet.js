import {resolveAccountViewer,viewerAccountsEnabled} from "./viewer-accounts.js";
const json=(data,status=200)=>new Response(JSON.stringify(data),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"private, no-store","Vary":"Authorization","X-Content-Type-Options":"nosniff"}});
// A read-only wallet, independent from payment activation and episode pricing.
export async function handleViewerWallet(request,env,url){
 if(!viewerAccountsEnabled(env)||env.VIEWER_WALLET_ENABLED!=="1")return json({code:"WALLET_DISABLED"},503);
 if(request.method!=="GET")return json({error:"Method not allowed"},405);
 const uid=await resolveAccountViewer(request,env);
 if(!uid)return json({code:"VIEWER_REQUIRED"},401);
 const cursor=url.searchParams.get("cursor");
 let filter="",args=[uid];
 if(cursor!==null){
  const m=/^(\d{1,12}):([a-zA-Z0-9:_-]{1,128})$/.exec(cursor);
  if(!m||!Number.isSafeInteger(Number(m[1])))return json({error:"Invalid cursor"},400);
  filter=" AND (created_at,event_id)<(?,?)";args.push(Number(m[1]),m[2]);
 }
 const [balance,ledger,grants]=await env.DB.batch([
  env.DB.prepare("SELECT balance FROM viewer_coin_accounts WHERE viewer_id=?").bind(uid),
  env.DB.prepare("SELECT event_id,delta,series_id,episode_number,created_at FROM viewer_coin_ledger WHERE viewer_id=?"+filter+" ORDER BY created_at DESC,event_id DESC LIMIT 21").bind(...args),
  env.DB.prepare("SELECT series_id,episode_number,kind,expires_at FROM viewer_access_grants WHERE viewer_id=? AND kind IN ('coin','pass') AND revoked_at IS NULL AND starts_at<=unixepoch() AND (expires_at IS NULL OR expires_at>unixepoch()) ORDER BY starts_at DESC LIMIT 201").bind(uid)
 ]);
 const rows=ledger.results||[],items=rows.slice(0,20),last=items.at(-1);
 const n=Number(balance.results?.[0]?.balance??0);
 if(!Number.isSafeInteger(n)||n<0)return json({code:"WALLET_UNAVAILABLE"},503);
 return json({balance:n,transactions:items,next:rows.length>20&&last?last.created_at+":"+last.event_id:null,entitlements:(grants.results||[]).slice(0,200),entitlementsTruncated:(grants.results||[]).length>200,topUpAvailable:false,purchaseAvailable:false});
}
