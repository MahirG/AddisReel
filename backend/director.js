// These routes are called ONLY after requireAdmin and the owner check.
const result=(value,status=200)=>new Response(JSON.stringify(value),{status,headers:{"Content-Type":"application/json","Cache-Control":"no-store","X-Content-Type-Options":"nosniff"}});
const fail=(error,status)=>result({error},status);
async function stream(env,key,type,request){
  const range=request.headers.get("Range");
  if(range&&!/^bytes=(?:\d+-\d*|-\d+)$/.test(range))return new Response(null,{status:416,headers:{"Cache-Control":"no-store"}});
  const o=await env.MEDIA.get(key,range?{range:request.headers}:{});
  if(!o)return fail("Media unavailable",404);
  const headers=new Headers({"Content-Type":type,"Cache-Control":"private, no-store","X-Content-Type-Options":"nosniff","Accept-Ranges":"bytes"});
  if(range&&o.range){
    const offset=o.range.offset??0,length=o.range.length??o.size;
    headers.set("Content-Range","bytes "+offset+"-"+(offset+length-1)+"/"+o.size);
    headers.set("Content-Length",String(length));
    return new Response(o.body,{status:206,headers});
  }
  headers.set("Content-Length",String(o.size));
  return new Response(o.body,{headers});
}
export async function handleDirector(request,env,url,access){
  if(String(access?.user?.id)!=="1"||access.user.email?.toLowerCase()!=="yenedeen@gmail.com")return fail("Studio owner required",403);
  const path=url.pathname;
  const cover=/^\/v1\/admin\/studio-cover\/([a-z0-9-]+)$/.exec(path);
  if(request.method==="GET"&&cover){
    const s=await env.DB.prepare("SELECT poster_key FROM series WHERE id=?").bind(cover[1]).first();
    const key=s?.poster_key;
    if(!key||!/^posters\/[a-z0-9-]+\.(jpg|jpeg|png|webp)$/i.test(key))return fail("Cover unavailable",404);
    return stream(env,key,key.endsWith(".png")?"image/png":key.endsWith(".webp")?"image/webp":"image/jpeg",request);
  }
  const preview=/^\/v1\/admin\/studio-preview\/([a-z0-9-]+)\/([1-9][0-9]{0,4})$/.exec(path);
  if(request.method==="GET"&&preview){
    const n=Number(preview[2]);if(n>10000)return fail("Invalid episode",400);
    if(!await env.DB.prepare("SELECT number FROM episodes WHERE series_id=? AND number=?").bind(preview[1],n).first())return fail("Episode not found",404);
    const prefix="series/"+preview[1]+"/episodes/"+n;
    for(const name of ["source.mp4","video.mp4"]){
      const key=prefix+"/"+name;if(await env.MEDIA.head(key))return stream(env,key,"video/mp4",request);
    }
    return fail("MP4 preview unavailable for this format",404);
  }
  const episodeDraft=/^\/v1\/admin\/studio-drafts\/([a-z0-9-]{1,64})\/([1-9][0-9]{0,4})$/.exec(path);
  if(request.method==="DELETE"&&episodeDraft){
    const d=await request.json().catch(()=>null),id=episodeDraft[1],n=Number(episodeDraft[2]);
    if(d?.confirm!=="DELETE_DRAFT_EPISODE"||n>10000)return fail("Explicit episode deletion confirmation required",400);
    const schema=(await env.DB.prepare("SELECT name,sql FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'").all()).results||[];
    const names=new Set(schema.map(t=>t.name));
    if(!["studio_removed_episodes","upload_draft_requests","publication_video_keys","video_processing_jobs"].every(t=>names.has(t)))return fail("Episode deletion is unavailable until the storage safeguards are installed",503);
    const excluded=new Set(["studio_removed_episodes","upload_draft_requests","video_processing_jobs","video_jobs"]);
    const refs=schema.filter(t=>!excluded.has(t.name)&&/\bseries_id\b/i.test(t.sql||"")&&/\bepisode_number\b/i.test(t.sql||"")).map(t=>t.name);
    if(refs.some(t=>!/^[a-z_][a-z0-9_]*$/i.test(t)))return fail("Protected references require review",409);
    const guards=refs.map(t=>'NOT EXISTS (SELECT 1 FROM "'+t+'" WHERE series_id=episodes.series_id AND episode_number=episodes.number)');
    for(const table of ["video_processing_jobs","video_jobs"])if(names.has(table))guards.push("NOT EXISTS (SELECT 1 FROM "+table+" WHERE series_id=episodes.series_id AND episode_number=episodes.number AND status='processing')");
    try{
      const deleted=await env.DB.prepare("DELETE FROM episodes WHERE series_id=? AND number=? AND status='draft' AND licensed=0 AND "+guards.join(" AND ")).bind(id,n).run();
      if(deleted.meta?.changes!==1)return fail("Only unlicensed draft episodes without active conversion or protected history can be deleted. Published episodes can be unpublished.",409);
      return result({deleted:true,mediaRetained:true});
    }catch(error){console.error("Draft episode removal failed",error);return fail("Episode could not be safely removed; original media is preserved.",409);}
  }
  const draft=/^\/v1\/admin\/studio-drafts\/([a-z0-9-]+)$/.exec(path);
  if(request.method==="DELETE"&&draft){
    const d=await request.json().catch(()=>null);
    if(d?.confirm!=="DELETE_EMPTY_DRAFT")return fail("Explicit draft deletion confirmation required",400);
    const id=draft[1];
    // Protect all existing references, legal records, historical keys and viewer data.
    // Inspect schema, rather than assuming the test database and production have identical tables.
    const schema=(await env.DB.prepare("SELECT name,sql FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'").all()).results||[];
    const refs=schema.filter(t=>t.name!=="series"&&/\bseries_id\b/i.test(t.sql||"")).map(t=>t.name);
    if(!refs.includes("episodes")||!refs.includes("title_rights")||refs.some(n=>!/^[a-z_][a-z0-9_]*$/i.test(n)))return fail("Draft deletion is unavailable until schema checks pass",409);
    const guard=refs.map(n=>'NOT EXISTS (SELECT 1 FROM "'+n+'" WHERE series_id=series.id)').join(" AND ");
    const objects=await env.MEDIA.list({prefix:"series/"+id+"/",limit:1});
    if(objects.objects.length||objects.truncated)return fail("This draft contains uploaded media; it cannot be permanently deleted here.",409);
    const deleted=await env.DB.prepare("DELETE FROM series WHERE id=? AND status='draft' AND licensed=0 AND poster_key IS NULL AND "+guard).bind(id).run();
    if(deleted.meta?.changes!==1)return fail("Only empty, unlicensed drafts without references or artwork can be deleted. Existing content is preserved.",409);
    return result({deleted:true});
  }
  return fail("Studio action not found",404);
}
