const json=(data,status=200)=>new Response(JSON.stringify(data),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"no-store","X-Content-Type-Options":"nosniff"}});
const idOK=v=>typeof v==="string"&&/^[a-z0-9][a-z0-9-]{0,63}$/.test(v);
const int=(v,min,max)=>Number.isSafeInteger(v)&&v>=min&&v<=max;
async function body(request){
 const reader=request.body?.getReader();if(!reader)throw Error("Invalid body");
 let size=0;const chunks=[];
 try{while(true){const {done,value}=await reader.read();if(done)break;size+=value.length;if(size>4096){await reader.cancel();throw Error("Body too large");}chunks.push(value);}}finally{reader.releaseLock();}
 const bytes=new Uint8Array(size);let offset=0;for(const c of chunks){bytes.set(c,offset);offset+=c.length;}
 return JSON.parse(new TextDecoder().decode(bytes));
}
// Called only behind existing owner authentication. Staged offers cannot activate checkout.
export async function handleRevenueAdmin(request,env,url){
 if(env.REVENUE_ADMIN_ENABLED!=="1")return json({error:"Revenue configuration is not enabled"},503);
 const path=url.pathname;
 if(request.method==="GET"&&path==="/v1/admin/revenue"){
  const [packages,passes]=await Promise.all([
   env.DB.prepare("SELECT id,title,coins,amount_minor,enabled FROM coin_package_offers ORDER BY coins,id LIMIT 100").all(),
   env.DB.prepare("SELECT s.id AS series_id,s.title,o.amount_minor,o.duration_seconds,o.enabled FROM series s LEFT JOIN series_pass_offers o ON o.series_id=s.id ORDER BY s.title LIMIT 500").all()
  ]);
  return json({checkoutAvailable:false,packages:packages.results||[],passes:passes.results||[]});
 }
 if(request.method==="GET"&&path==="/v1/admin/revenue/report"){
  const days=Number(url.searchParams.get("days")??30);
  if(![7,30,90].includes(days))return json({error:"Invalid reporting period"},400);
  const until=Math.floor(Date.now()/1000),since=until-days*86400;
  // Gross verified receipts only. Not net revenue: fees, refunds and taxes are not reconciled.
  const row=await env.DB.prepare(`SELECT
   (SELECT COUNT(*) FROM verified_coin_payments WHERE paid_at>=? AND paid_at<? AND currency='ETB') AS coin_count,
   (SELECT COALESCE(SUM(amount_minor),0) FROM verified_coin_payments WHERE paid_at>=? AND paid_at<? AND currency='ETB') AS coin_minor,
   (SELECT COUNT(*) FROM verified_pass_payments WHERE paid_at>=? AND paid_at<? AND currency='ETB') AS pass_count,
   (SELECT COALESCE(SUM(amount_minor),0) FROM verified_pass_payments WHERE paid_at>=? AND paid_at<? AND currency='ETB') AS pass_minor`).bind(since,until,since,until,since,until,since,until).first();
  if(!row)throw Error("Report unavailable");
  const values=[row.coin_count,row.coin_minor,row.pass_count,row.pass_minor].map(Number);
  if(!values.every(v=>Number.isSafeInteger(v)&&v>=0)||!Number.isSafeInteger(values[1]+values[3]))throw Error("Invalid receipt totals");
  return json({currency:"ETB",days,since,until,coinCount:values[0],coinMinor:values[1],passCount:values[2],passMinor:values[3],grossMinor:values[1]+values[3],checkoutAvailable:false});
 }
 if(request.method!=="PUT")return json({error:"Not found"},404);
 let d;try{d=await body(request);}catch{return json({error:"Invalid request"},400);}
 if(!d||Array.isArray(d)||!int(d.amountMinor,1,100000000)||![0,1].includes(d.enabled))return json({error:"Invalid offer"},400);
 if(path==="/v1/admin/revenue/packages"){
  if(!idOK(d.id)||typeof d.title!=="string"||!d.title.trim()||d.title.length>100||!int(d.coins,1,1000000))return json({error:"Invalid coin package"},400);
  await env.DB.prepare("INSERT INTO coin_package_offers(id,title,coins,amount_minor,enabled) VALUES(?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET title=excluded.title,coins=excluded.coins,amount_minor=excluded.amount_minor,enabled=excluded.enabled,updated_at=unixepoch()").bind(d.id,d.title.trim(),d.coins,d.amountMinor,d.enabled).run();
 }else if(path==="/v1/admin/revenue/passes"){
  if(!idOK(d.seriesId)||!int(d.durationSeconds,3600,31536000))return json({error:"Invalid pass offer"},400);
  if(!await env.DB.prepare("SELECT id FROM series WHERE id=?").bind(d.seriesId).first())return json({error:"Series not found"},404);
  await env.DB.prepare("INSERT INTO series_pass_offers(series_id,amount_minor,duration_seconds,enabled) VALUES(?,?,?,?) ON CONFLICT(series_id) DO UPDATE SET amount_minor=excluded.amount_minor,duration_seconds=excluded.duration_seconds,enabled=excluded.enabled").bind(d.seriesId,d.amountMinor,d.durationSeconds,d.enabled).run();
 }else return json({error:"Not found"},404);
 return json({ok:true,checkoutAvailable:false});
}
