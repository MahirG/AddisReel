import {autoPublicationEnabled} from "./auto-publication.js";
export async function acquireEpisodeMutation(env,series,number){
 if(!autoPublicationEnabled(env))return {allowed:true,release:async()=>{}};
 const owner=crypto.randomUUID();
 const lock=await env.DB.prepare("INSERT INTO episode_mutation_locks(series_id,episode_number,owner) VALUES(?,?,?) ON CONFLICT DO NOTHING RETURNING owner").bind(series,number,owner).first();
 if(!lock)return {allowed:false};
 return {allowed:true,release:async()=>{await env.DB.prepare("DELETE FROM episode_mutation_locks WHERE series_id=? AND episode_number=? AND owner=?").bind(series,number,owner).run();}};
}
export async function acquireJobMutation(env,id){
 if(!autoPublicationEnabled(env))return {allowed:true,release:async()=>{}};
 const job=await env.DB.prepare("SELECT series_id,episode_number FROM video_processing_jobs WHERE id=?").bind(id).first();
 if(!job)return {allowed:false};
 return acquireEpisodeMutation(env,job.series_id,job.episode_number);
}
export async function approvedPublicationExists(env,series,number){
 if(!autoPublicationEnabled(env))return false;
 return !!await env.DB.prepare("SELECT job_id FROM auto_publication_intents WHERE series_id=? AND episode_number=? AND state='approved'").bind(series,number).first();
}

export async function conversionOwnsMedia(env,series,number){
 if(!autoPublicationEnabled(env))return false;
 return !!await env.DB.prepare("SELECT id FROM video_processing_jobs WHERE series_id=? AND episode_number=? AND status IN ('queued','processing','ready') LIMIT 1").bind(series,number).first();
}
