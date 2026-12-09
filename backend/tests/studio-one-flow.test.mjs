import test from "node:test";
import assert from "node:assert/strict";
import {Script} from "node:vm";
import {studioHtml} from "../studio.js";
import {clientScript} from "../client.js";
test("One Flow browser script compiles and has no stale importer bindings",()=>{
 new Script(clientScript);
 assert.doesNotMatch(studioHtml,/Smart Paste|id="smartImport"|src="\/admin\/importer.js"/);
 assert.doesNotMatch(clientScript,/fillFromCopy|saveImported|pendingImport|testing-publish/);
 const ids=new Set(Array.from(studioHtml.matchAll(/\bid="([^"]+)"/g),m=>m[1]));
 for(const m of clientScript.matchAll(/\bel\("([^"]+)"\)/g)){
   if(m[1]==="guideNotice")continue;
   assert.ok(ids.has(m[1]),"missing DOM id: "+m[1]);
 }
 for(const id of ["quickVideo","quickTitle","quickGenre","quickDescription","quickCover","quickSeries","quickStart"])assert.ok(ids.has(id));
 assert.ok(clientScript.indexOf('await api("/v1/admin/processing-jobs","POST",{seriesId:id,episode:number});')<clientScript.indexOf('await uploadSessionStore("remove",resumeKey);'));
});
