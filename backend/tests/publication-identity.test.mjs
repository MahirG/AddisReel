import test from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { readFileSync } from "node:fs";
import { titleKey, seriesClaim, videoClaim, duplicateError } from "../publication-identity.js";
function fixture(){
 const db=new DatabaseSync(":memory:");
 db.exec(readFileSync(new URL("../migrations/005_publication_identity.sql",import.meta.url),"utf8"));
 return {db,d1:{prepare(sql){return {bind(...args){return {run(){return db.prepare(sql).run(...args)}}}}}}};
}
test("title normalization handles case spacing and Unicode compatibility",()=>{
 assert.equal(titleKey("  THE   Forgotten Heir "),titleKey("the forgotten heir"));
 assert.equal(titleKey("Ａddis"),titleKey("Addis"));
});
test("same title can be republished only by its original series",()=>{
 const {d1}=fixture();
 seriesClaim(d1,"original","The Forgotten Heir").run();
 seriesClaim(d1,"original","  the forgotten heir ").run();
 assert.throws(()=>seriesClaim(d1,"copy","THE FORGOTTEN HEIR").run(),duplicateError);
});
test("identical video cannot be published under a different series or episode",()=>{
 const {d1}=fixture(); const digest="a".repeat(64);
 videoClaim(d1,"original",1,digest).run();
 videoClaim(d1,"original",1,digest).run();
 assert.throws(()=>videoClaim(d1,"original",2,digest).run(),duplicateError);
 assert.throws(()=>videoClaim(d1,"copy",1,digest).run(),duplicateError);
 videoClaim(d1,"original",2,"b".repeat(64)).run();
});
test("a duplicate fingerprint aborts the entire publication transaction",()=>{
 const {db,d1}=fixture();
 videoClaim(d1,"original",1,"a".repeat(64)).run();
 db.exec("BEGIN");
 try {videoClaim(d1,"copy",1,"b".repeat(64)).run();videoClaim(d1,"copy",1,"a".repeat(64)).run();assert.fail("should reject");}
 catch(error){db.exec("ROLLBACK");assert.ok(duplicateError(error));}
 assert.equal(db.prepare("SELECT COUNT(*) AS n FROM publication_video_keys").get().n,1);
});
