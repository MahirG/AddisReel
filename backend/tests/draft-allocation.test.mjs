import test from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { readFileSync } from "node:fs";
import { allocateDraftStatements } from "../draft-allocation.js";
test("transactional allocation preserves existing episodes and retries reuse the original draft",()=>{
 const db=new DatabaseSync(":memory:");
 db.exec(readFileSync(new URL("../schema.sql",import.meta.url),"utf8"));
 db.exec("INSERT INTO series(id,title,genre) VALUES('demo','Demo','Drama'); INSERT INTO episodes(series_id,number,title,status,licensed) VALUES('demo',4,'Existing','published',1)");
 const d1={prepare(sql){return {bind(...args){return ()=>db.prepare(sql).run(...args)}}}};
 const allocate=(id,title)=>{
  db.exec("BEGIN");
  try{for(const statement of allocateDraftStatements(d1,id,"demo",title))statement();db.exec("COMMIT");}
  catch(error){db.exec("ROLLBACK");throw error;}
 };
 allocate("request-a","New");allocate("request-a","New");allocate("request-b","Another");allocate("request-a","Different title");
 const rows=db.prepare("SELECT number,title,status FROM episodes ORDER BY number").all();
 assert.deepEqual(rows.map(x=>[x.number,x.title,x.status]),[[4,"Existing","published"],[5,"New","draft"],[6,"Another","draft"]]);
});
