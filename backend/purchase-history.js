import {resolveAccountViewer,viewerAccountsEnabled} from "./viewer-accounts.js";
const json=(data,status=200)=>new Response(JSON.stringify(data),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"private, no-store","Vary":"Authorization","X-Content-Type-Options":"nosniff"}});
const records=`SELECT 'coins' AS kind,o.id AS id,p.provider,p.amount_minor,p.currency,p.paid_at,p.recorded_at,o.coins,NULL AS series_id,NULL AS duration_seconds FROM verified_coin_payments p JOIN coin_purchase_orders o ON o.id=p.order_id WHERE o.viewer_id=?
 UNION ALL SELECT 'pass' AS kind,o.id AS id,p.provider,p.amount_minor,p.currency,p.paid_at,p.recorded_at,NULL AS coins,o.series_id,o.duration_seconds FROM verified_pass_payments p JOIN series_pass_orders o ON o.id=p.order_id WHERE o.viewer_id=?`;
// Receipt history only describes verified settlement, not current entitlement or refunds.
export async function handlePurchaseHistory(request,env,url){
 if(!viewerAccountsEnabled(env)||env.PURCHASE_HISTORY_ENABLED!=="1")return json({code:"HISTORY_DISABLED"},503);
 if(request.method!=="GET")return json({error:"Method not allowed"},405);
 const uid=await resolveAccountViewer(request,env);
 if(!uid)return json({code:"VIEWER_REQUIRED"},401);
 const detail=/^\/v1\/viewer\/purchases\/(coins|pass)\/([a-f0-9-]{36})$/.exec(url.pathname);
 if(detail){
  const row=await env.DB.prepare("SELECT * FROM ("+records+") WHERE kind=? AND id=?").bind(uid,uid,detail[1],detail[2]).first();
  return row?json({receipt:row}):json({error:"Receipt not found"},404);
 }
 if(url.pathname!=="/v1/viewer/purchases")return json({error:"Not found"},404);
 const cursor=url.searchParams.get("cursor");
 let sql="SELECT * FROM ("+records+")",args=[uid,uid];
 if(cursor!==null){
  const m=/^(\d{1,12}):(coins|pass):([a-f0-9-]{36})$/.exec(cursor);
  if(!m||!Number.isSafeInteger(Number(m[1])))return json({error:"Invalid cursor"},400);
  sql+=" WHERE (recorded_at,kind,id)<(?,?,?)";args.push(Number(m[1]),m[2],m[3]);
 }
 const result=await env.DB.prepare(sql+" ORDER BY recorded_at DESC,kind DESC,id DESC LIMIT 21").bind(...args).all();
 const rows=result.results||[],items=rows.slice(0,20),last=items.at(-1);
 return json({receipts:items,next:rows.length>20&&last?last.recorded_at+":"+last.kind+":"+last.id:null});
}
