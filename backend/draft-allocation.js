export function allocateDraftStatements(db,requestId,seriesId,title,retainDeletedNumbers=false){
  const deletedMax=retainDeletedNumbers?",COALESCE((SELECT MAX(episode_number) FROM studio_deleted_content WHERE series_id=?),0)":"";
  return [
    db.prepare("INSERT INTO upload_draft_requests(request_id,series_id,episode_number,title) SELECT ?,?,1+MAX(COALESCE((SELECT MAX(number) FROM episodes WHERE series_id=?),0),COALESCE((SELECT MAX(episode_number) FROM upload_draft_requests WHERE series_id=?),0)"+deletedMax+"),? WHERE NOT EXISTS(SELECT 1 FROM upload_draft_requests WHERE request_id=?)").bind(requestId,seriesId,seriesId,seriesId,...(retainDeletedNumbers?[seriesId]:[]),title,requestId),
    db.prepare("INSERT INTO episodes(series_id,number,title,media_prefix,status,licensed) SELECT series_id,episode_number,title,'series/'||series_id||'/episodes/'||episode_number,'draft',0 FROM upload_draft_requests WHERE request_id=? AND series_id=? AND title=? ON CONFLICT(series_id,number) DO NOTHING").bind(requestId,seriesId,title)
  ];
}
