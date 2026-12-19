const hash=async(domain,value)=>Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(domain+value))),b=>b.toString(16).padStart(2,"0")).join("");
const sessionHash=v=>hash("addisreel-session-v1:",v);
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
async function audience(req,env,path){
 const m=/^\/v1\/audience\/([a-z0-9-]{1,64})\/([1-9][0-9]{0,4})$/.exec(path)
 if(!m||!['GET','POST'].includes(req.method))return response({error:'Unavailable'},404)
 const auth=req.headers.get('Authorization')||''
 const uid=await resolveAccountViewer(req,{DB:env.DB,VIEWER_ACCOUNTS_ENABLED:'1',SUPABASE_VIEWER_ENABLED:'1'})
 if(!uid)return response({error:'Sign in required'},401)
 const [,series,number]=m
 const live=await env.CATALOG.fetch('https://addisreel-catalog.eddieaman475.workers.dev/v1/social/'+series+'/'+number,{headers:{Authorization:auth},redirect:'manual'})
 if(!live.ok)return response({error:'Episode unavailable'},404)
 const db=env.DB
 const one=(s,...args)=>db.prepare(s).bind(...args).first()
 const run=(s,...args)=>db.prepare(s).bind(...args).run()
 const owner=await one(`SELECT c.id,c.display_name,e.id AS episode FROM creator_processing_links l
 JOIN creator_studio_episodes e ON e.id=l.creator_episode_id JOIN creator_studio_projects p ON e.project_id=p.id
 JOIN creator_profiles c ON p.creator_id=c.id WHERE l.series_id=? AND l.episode_number=? AND c.status='verified'
 AND c.authority_confirmed=1 AND c.identity_confirmed=1 AND
 (SELECT state FROM creator_content_events WHERE episode_id=e.id ORDER BY seq DESC LIMIT 1)='approved'`,series,Number(number))
 if(!owner)return response({error:'Creator unavailable'},404)
 const eid=owner.episode
 if(req.method==='POST' && new URL(req.url).searchParams.get('sample')==='1'){
  if(Number(req.headers.get('content-length')||9999)>512)return response({error:'Short request required'},400)
  const {seconds,segment,start,source}=await req.json()
  if(!Number.isInteger(seconds)||seconds<1||seconds>15||!Number.isInteger(segment)||segment<0||segment>9||typeof start!=='boolean'||!['Home','Discover','Library','Next episode','Player'].includes(source))return response({error:'Invalid sample'},400)
  const day=Math.floor((Date.now()/1000+10800)/86400)*86400-10800
  const region=/^[A-Z]{2}$/.test(req.cf?.country||'')?req.cf.country:'Unknown'
  await run(`INSERT INTO studio_watch_buckets(episode,day,region,source,segment,seconds,starts) VALUES(?,?,?,?,?,?,?)
    ON CONFLICT(episode,day,region,source,segment) DO UPDATE SET seconds=seconds+excluded.seconds,starts=starts+excluded.starts`,eid,day,region,source,segment,seconds,start?1:0)
  return response({ok:true})
 }
 const getBoard=()=>one(`SELECT d.pinned,d.poll,p.body AS highlight,q.body AS question FROM studio_discussions d
 LEFT JOIN viewer_comments p ON p.id=d.pinned AND p.status='visible'
 LEFT JOIN viewer_comments q ON q.id=d.poll AND q.status='visible' WHERE d.episode=?`,eid)
 if(req.method==='POST'){
  if(Number(req.headers.get('content-length')||9999)>2048)return response({error:'Short request required'},400)
  const input=await req.json().catch(()=>({}))
  if(input.action==='follow'&&typeof input.active==='boolean'){
   await run(input.active?'INSERT OR IGNORE INTO studio_followers VALUES(?,?)':'DELETE FROM studio_followers WHERE creator_id=? AND viewer_id=?',owner.id,uid)
  }else if(input.action==='vote'&&[0,1].includes(input.choice)){
   const board=await getBoard()
   if(!board?.question||input.id!==board.poll)return response({error:'Refresh this poll'},409)
   await run('INSERT INTO studio_votes VALUES(?,?,?) ON CONFLICT(poll,viewer_id) DO UPDATE SET choice=excluded.choice',board.poll,uid,input.choice)
  }else if(['pin','poll','inbox','block'].includes(input.action)){
   const creator=await one('SELECT 1 AS ok FROM creator_viewer_applications a JOIN viewer_supabase_identities i ON i.viewer_id=a.viewer_id WHERE a.viewer_id=? AND a.creator_id=?',uid,owner.id)
   if(!creator)return response({error:'Verified creator required'},403)
   if(input.action==='inbox'){
    if(!Array.isArray(input.ids)||input.ids.length>20||input.ids.some(id=>typeof id!=='string'||id.length>80))return response({error:'Invalid page'},400)
    const result=await one(`SELECT json_group_array(c.id) AS ids FROM viewer_comments c JOIN studio_inbox_blocks b ON c.viewer_id=b.author_id
      WHERE b.creator_id=? AND c.series_id=? AND c.episode_number=? AND c.status='visible' AND c.id IN (SELECT value FROM json_each(?))`,owner.id,series,Number(number),JSON.stringify(input.ids))
    return response({blocked:JSON.parse(result.ids)})
   }
   if(input.action==='block'){
    if(typeof input.active!=='boolean'||typeof input.id!=='string')return response({error:'Invalid request'},400)
    const target=await one("SELECT viewer_id FROM viewer_comments WHERE id=? AND series_id=? AND episode_number=? AND status='visible'",input.id,series,Number(number))
    if(!target||target.viewer_id===uid)return response({error:'Comment unavailable'},404)
    await run(input.active?'INSERT OR IGNORE INTO studio_inbox_blocks VALUES(?,?)':'DELETE FROM studio_inbox_blocks WHERE creator_id=? AND author_id=?',owner.id,target.viewer_id)
    return response({ok:true})
   }
   const field=input.action==='pin'?'pinned':'poll'
   if(input.id!==null){
    const comment=await one("SELECT viewer_id FROM viewer_comments WHERE id=? AND series_id=? AND episode_number=? AND status='visible'",input.id,series,Number(number))
    if(!comment||(field==='poll'&&comment.viewer_id!==uid))return response({error:'Comment unavailable'},404)
   }
   await run('INSERT INTO studio_discussions(episode,'+field+') VALUES(?,?) ON CONFLICT(episode) DO UPDATE SET '+field+'=excluded.'+field,eid,input.id)
  }else return response({error:'Invalid action'},400)
 }
 const board=await getBoard()
 const card=await one('SELECT handle,bio,company,link FROM studio_public_cards WHERE creator=?',owner.id)
 const counts=await one('SELECT count(*) AS followers, coalesce(max(viewer_id=?),0) AS following FROM studio_followers WHERE creator_id=?',uid,owner.id)
 const poll=board?.question?await one('SELECT count(*) AS votes,coalesce(sum(choice),0) AS yes,max(CASE WHEN viewer_id=? THEN choice END) AS choice FROM studio_votes WHERE poll=?',uid,board.poll):null
 return response({creator:owner.display_name,...card,...counts,highlight:board?.highlight||'',pinned:board?.highlight?board.pinned:'',question:board?.question||'',poll:poll?board.poll:'',...poll})
}
// D1 read-only reporting. The existing catalog checks creator verification on every request.
// No creator or viewer identity is accepted from a query parameter.
const response=(value,status=200)=>Response.json(value,{status,headers:{"Cache-Control":"private, no-store"}})
export const statsSQL=`WITH linked AS (
 SELECT l.series_id AS sid,l.episode_number AS num,l.creator_episode_id AS id
 FROM creator_processing_links l JOIN episodes ep ON ep.series_id=l.series_id AND ep.number=l.episode_number
 JOIN series s ON s.id=l.series_id
 WHERE l.creator_episode_id IN (SELECT value FROM json_each(?1))
 AND ep.status='published' AND ep.licensed=1 AND s.status='published' AND s.licensed=1
), progress AS (
 SELECT l.id,x.viewer_id,x.completed,x.viewed_at FROM linked l JOIN viewer_library_progress x
 ON x.series_id=l.sid AND x.episode_number=l.num WHERE x.viewed_at>=?2 AND x.viewed_at<?3
)
SELECT id,COUNT(*) AS tracked,SUM(completed) AS finished FROM progress GROUP BY id
UNION ALL SELECT 'unique',COUNT(DISTINCT viewer_id),0 FROM progress
UNION ALL SELECT 'day-'||date(viewed_at+10800,'unixepoch'),COUNT(DISTINCT viewer_id),SUM(completed)
 FROM progress GROUP BY date(viewed_at+10800,'unixepoch')
UNION ALL SELECT 'likes',COUNT(*),0 FROM linked l JOIN episode_likes x ON x.series_id=l.sid AND x.episode_number=l.num WHERE x.created_at>=?2 AND x.created_at<?3
UNION ALL SELECT 'comments',COUNT(*),0 FROM linked l JOIN viewer_comments x ON x.series_id=l.sid AND x.episode_number=l.num WHERE x.status='visible' AND x.created_at>=?2 AND x.created_at<?3`
export default {async fetch(req,env){
 const url=new URL(req.url)
 if(url.pathname.startsWith('/v1/audience/')){
  try{return await audience(req,env,url.pathname)}catch{return response({error:'Community unavailable'},503)}
 }
 if(url.pathname!='/v1/insights'||req.method!=='GET')return response({error:'Route unavailable'},404)
 const days=Number(url.searchParams.get('days')||7)
 if(![1,7,30].includes(days))return response({error:'Invalid period'},400)
 const auth=req.headers.get('Authorization')
 if(!auth)return response({error:'Sign in required'},401)
 try{
  const access=await env.CATALOG.fetch('https://addisreel-catalog.eddieaman475.workers.dev/v1/creator/studio/command',{headers:{Authorization:auth},redirect:'manual'})
  if(!access.ok)return response({error:'Verified access required'},access.status===401?401:403)
  const ids=(await access.json()).episodes.filter(x=>x.series_id&&x.review_state==='approved').map(x=>x.id)
  const end=Math.floor(Date.now()/1000)+1
  const start=Math.floor((end+10800)/86400)*86400-10800-(days-1)*86400
  const read=async(a,b)=>(await env.DB.prepare(statsSQL).bind(JSON.stringify(ids),a,b).all()).results
  const current=await read(start,end)
  const previous=await read(start-days*86400,end-days*86400)
  const watch=(await env.DB.prepare(`WITH samples AS (SELECT * FROM studio_watch_buckets WHERE episode IN (SELECT value FROM json_each(?1)) AND day>=?2 AND day<?3)
   SELECT 'total' AS dimension,'all' AS label,SUM(seconds) AS seconds,SUM(starts) AS starts FROM samples
   UNION ALL SELECT 'region',region,SUM(seconds),SUM(starts) FROM samples GROUP BY region HAVING SUM(starts)>=5
   UNION ALL SELECT 'source',source,SUM(seconds),SUM(starts) FROM samples GROUP BY source
   UNION ALL SELECT 'segment',segment,SUM(seconds),SUM(starts) FROM samples GROUP BY segment
   UNION ALL SELECT 'episode',episode,SUM(seconds),SUM(starts) FROM samples GROUP BY episode`).bind(JSON.stringify(ids),start,end).all()).results
  return response({days,start,current,previous,watch})
 }catch{return response({error:'Report unavailable'},503)}
}}
