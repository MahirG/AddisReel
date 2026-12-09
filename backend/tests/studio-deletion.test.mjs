import test from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { readFileSync } from "node:fs";
import { allocateDraftStatements } from "../draft-allocation.js";
const read=p=>readFileSync(new URL("../"+p,import.meta.url),"utf8");
function fixture(){
 const db=new DatabaseSync(":memory:");
 db.exec(read("schema.sql"));db.exec(read("migrations/001_video_processing_jobs.sql"));
 // Minimal rights tables for isolated trigger tests.
 db.exec("CREATE TABLE title_rights(series_id TEXT); CREATE TABLE grandfathered_rights(series_id TEXT);");
 db.exec(read("auto-publication-schema.sql"));db.exec(read("studio-deletion-schema.sql"));
 db.exec("INSERT INTO series(id,title,genre) VALUES('demo','Demo','Drama'); INSERT INTO episodes(series_id,number,title,media_prefix) VALUES('demo',4,'Draft','series/demo/episodes/4')");
 return db;
}
test("confirmed draft removal retains tombstone and prevents identifier reuse",()=>{
 const db=fixture();
 db.exec("INSERT INTO video_processing_jobs(id,series_id,episode_number,source_key,status) VALUES('job','demo',4,'series/demo/episodes/4/source.bin','queued')");
 db.exec("DELETE FROM episodes WHERE series_id='demo' AND number=4");
 assert.equal(db.prepare("SELECT COUNT(*) AS n FROM video_processing_jobs").get().n,0);
 assert.equal(db.prepare("SELECT media_prefix FROM studio_deleted_content WHERE series_id='demo' AND episode_number=4").get().media_prefix,"series/demo/episodes/4");
 assert.throws(()=>db.exec("INSERT INTO episodes(series_id,number,title) VALUES('demo',4,'Reused')"),/cannot be reused/);
 const d1={prepare(sql){return {bind(...args){return ()=>db.prepare(sql).run(...args)}}}};
 for(const statement of allocateDraftStatements(d1,"request-b","demo","New",true))statement();
 assert.equal(db.prepare("SELECT number FROM episodes WHERE series_id='demo'").get().number,5);
});
test("active jobs, published history and nonempty movies cannot be removed",()=>{
 const db=fixture();
 assert.throws(()=>db.exec("DELETE FROM series WHERE id='demo'"),/history/);
 db.exec("INSERT INTO video_processing_jobs(id,series_id,episode_number,source_key,status) VALUES('job','demo',4,'series/demo/episodes/4/source.bin','processing')");
 assert.throws(()=>db.exec("DELETE FROM episodes WHERE series_id='demo' AND number=4"),/active processing/);
 db.exec("UPDATE video_processing_jobs SET status='failed'; INSERT INTO publication_video_keys VALUES('"+'a'.repeat(64)+"','demo',4)");
 assert.throws(()=>db.exec("DELETE FROM episodes WHERE series_id='demo' AND number=4"),/publication history/);
});
test("empty draft movie can be removed but its identifier cannot be recycled",()=>{
 const db=fixture();
 db.exec("INSERT INTO series(id,title,genre) VALUES('empty','Empty','Drama'); DELETE FROM series WHERE id='empty'");
 assert.equal(db.prepare("SELECT episode_number FROM studio_deleted_content WHERE series_id='empty'").get().episode_number,0);
 assert.throws(()=>db.exec("INSERT INTO series(id,title,genre) VALUES('empty','Reused','Drama')"),/cannot be reused/);
});
