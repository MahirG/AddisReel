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
  return response({days,start,current,previous})
 }catch{return response({error:'Report unavailable'},503)}
}}
