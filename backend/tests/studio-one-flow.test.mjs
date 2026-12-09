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

test("MultiUpload keeps one set of metadata, reserved navigation rows and resumable order",()=>{
 assert.match(studioHtml,/id="quickVideo" type="file" multiple/);
 for(const id of ["quickTitle","quickGenre","quickDescription","quickCover","batchList","batchActivity","currentPage","connectionStatus","avatar"])assert.equal((studioHtml.match(new RegExp('id="'+id+'"','g'))||[]).length,1,id);
 assert.match(studioHtml,/#appShell\{height:100vh;height:100dvh;min-height:0;overflow:hidden\}/);
 assert.match(studioHtml,/\.main\{flex:1 1 auto;min-height:0;overflow:auto/);
 assert.match(studioHtml,/\.bottomNav\{position:relative;inset:auto;flex:0 0 auto/);
 assert.match(clientScript,/addisreel-batch-v1:/);
 assert.match(clientScript,/saved\.order\.join/);
 assert.match(clientScript,/if\(item\.queued\)/);
 assert.match(clientScript,/item\.queued=true;await persist\(\)/);
 assert.match(clientScript,/saved\.complete=true;await persist\(\)/);
});

test("Studio launcher identity and hero-free icon-only navigation",async()=>{
 const {manifest,serviceWorker}=await import("../pwa.js");
 const m=JSON.parse(manifest);
 assert.equal(m.name,"AddisReel Studio");assert.equal(m.short_name,"AddisReel Studio");assert.equal(m.display,"standalone");assert.equal(m.start_url,"/admin");
 assert.doesNotMatch(serviceWorker,/importer\.js/);
 assert.doesNotMatch(studioHtml,/<div class="hero">|<span class="eyebrow">/);
 assert.match(studioHtml,/<header class="topbar">[\s\S]*?<button type="button" class="studioLogo"/);
 assert.match(studioHtml,/id="dashboardInstall"/);
 const icons=await import("../icons.js");
 for(const size of [192,512]){const b=Buffer.from(icons["icon"+size+"Base64"],"base64");assert.equal(b.readUInt32BE(16),size);assert.equal(b.readUInt32BE(20),size);}
});

test("Crimson Studio uses exact vector paths, cache-busted icons and separate grid tracks",async()=>{
 const {manifest,serviceWorker}=await import("../pwa.js");
 const {readFileSync}=await import("node:fs");
 const vector=readFileSync(new URL("../../app/src/main/res/drawable/ic_addisreel_foreground.xml",import.meta.url),"utf8");
 for(const [,color,path] of vector.matchAll(/android:fillColor="([^"]+)" android:pathData="([^"]+)"/g))assert.ok(studioHtml.includes('<path fill="'+color+'" d="'+path+'"/>'));
 assert.match(studioHtml,/grid-template-rows:auto minmax\(0,1fr\) auto/);
 assert.match(studioHtml,/\.movieBody\{display:flex;flex-direction:column;align-items:flex-start;gap:8px/);
 assert.ok(JSON.parse(manifest).icons.every(i=>i.src.includes("?v=crimson10")));
 assert.match(serviceWorker,/v10-crimson-studio/);
});

test("Director workspace is a real navigation destination with inline actions",()=>{
 for(const id of ["movieWorkspace","movieSearch","movieFilter","continueList","movieBack","uploadBack","movieEditHost","cancelEdit","cancelDirectorUpload","movieBatchActivity"])assert.match(studioHtml,new RegExp('id="'+id+'"'));
 assert.match(studioHtml,/data-page="movie"/);
 assert.match(clientScript,/el\("movieEditHost"\).append\(edit\)/);
 assert.match(clientScript,/openDirectorMovie\(id\);status\("movieNotice","Changes saved."\)/);
 assert.match(clientScript,/\/v1\/admin\/studio-preview\//);
 assert.match(clientScript,/DELETE_EMPTY_DRAFT/);
 assert.match(clientScript,/Unpublish movie/);
});
