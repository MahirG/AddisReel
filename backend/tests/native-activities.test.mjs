import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
const java=name=>readFileSync("studio/src/main/java/et/addisreel/studio/"+name+".java","utf8");

test("Native Studio header exposes actionable live activity and unread notification bell",()=>{
  const activity=java("StudioActivity");
  assert.match(activity,/activityBell\.setOnClickListener/);
  assert.match(activity,/status\.setOnClickListener/);
  assert.match(activity,/ActivityJournal\.unread\(this\)/);
  assert.match(activity,/OptimizationClient\.matching/);
  assert.match(activity,/WindowInsets\.Type\.displayCutout/);
});
test("Live Activity Center uses verified progression without fake optimizer percentages",()=>{
  const center=java("ActivityCenter");
  assert.match(center,/Verifying storage/);
  assert.match(center,/Waiting for optimizer/);
  assert.match(center,/Optimizing on connected processor/);
  assert.match(center,/Checking output quality/);
  assert.match(center,/ready.*original/);
  assert.match(center,/confirmedBytes/);
  assert.match(center,/Pause/);assert.match(center,/Retry optimization/);
  assert.match(center,/ActivityJournal\.markRead/);
});
test("Native event journal writes private, capped history and avoids raw credentials",()=>{
  const journal=java("ActivityJournal");
  assert.match(journal,/LIMIT=60/);
  assert.match(journal,/MODE_PRIVATE/);
  assert.doesNotMatch(journal,/CookieManager|Authorization|Processor-Lease/);
  const client=java("OptimizationClient");
  assert.match(client,/\/v1\/admin\/optimization\/jobs/);
  assert.match(client,/\/v1\/admin\/optimization\/retry/);
  assert.match(client,/CookieManager\.getInstance/);
  assert.match(client,/hadPrevious/);
  assert.match(client,/\/v1\/admin\/processing-jobs/);
  assert.match(client,/error\.status!=404/);
});
test("Real native multipart encoder journals independent stages and confirmed bytes",()=>{
  const engine=java("UploadEngine");
  assert.match(engine,/UploadStore\.stage\(app,"preparing"/);
  assert.match(engine,/UploadStore\.stage\(app,"uploading"/);
  assert.match(engine,/UploadStore\.stage\(app,"verifying"/);
  assert.match(engine,/UploadStore\.updateConfirmedBytes/);
  assert.match(engine,/UploadStore\.changeState\(app,"done"/);
  assert.match(java("UploadController"),/UploadStore\.changeState\(context,"cancelled"/);
});
test("New APK retains Studio package, signature compatibility and increments version",()=>{
  const gradle=readFileSync("studio/build.gradle.kts","utf8");
  assert.match(gradle,/applicationId = "et\.addisreel\.studio"/);
  assert.match(gradle,/versionCode = 6/);
  assert.match(gradle,/versionName = "2\.2\.0"/);
  assert.match(gradle,/signingConfigs/);
});

test("Studio always shows upload details above content and pins progress in Activity Center",()=>{
  const screen=java("StudioActivity"), center=java("ActivityCenter");
  assert.match(screen,/transferTitle\.setText\("● EPISODE "/);
  assert.match(screen,/transferText\.setText\(mb\(sending\)/);
  assert.match(screen,/pauseButton\.setOnClickListener/);
  assert.match(screen,/uploadButton\.setText\(done\?"Upload movie":"View upload"\)/);
  assert.match(screen,/openActivityCenter\(\);\s*return;\s*}\s*String current=/);
  assert.match(center,/dialogRoot\.addView\(active/);
  assert.match(center,/dialogRoot\.addView\(scroll/);
  assert.match(center,/size\(confirmed\).*size\(original\).*verified/);
  assert.match(screen,/sendingPercent/);
  assert.match(java("UploadStore"),/updateSendingBytes/);
  assert.match(java("UploadEngine"),/pending R2 verification/);
});
test("Invalid multipart sessions can restart without losing chosen episode and file",()=>{
  const engine=java("UploadEngine"),store=java("UploadStore");
  assert.match(engine,/UploadStore\.resetMultipartSession\(app\)/);
  assert.match(engine,/Upload session reset\. Tap Resume/);
  assert.match(engine,/return false;\s*}\s*JSONObject persisted=UploadStore\.read\(app\)/);
  assert.match(store,/static synchronized void resetMultipartSession/);
  assert.match(store,/current\.remove\("uploadId"\)/);
  assert.match(store,/current\.put\("confirmedBytes",0\)/);
});

test("Native uploader negotiates advanced protocol without switching existing sessions",()=>{
 const engine=java("UploadEngine"),store=java("UploadStore");
 assert.match(engine,/\/v1\/admin\/upload-capabilities/);
 assert.match(engine,/\/v1\/admin\/upload-drafts/);
 assert.match(engine,/X-Upload-SHA256/);
 assert.match(engine,/\/v1\/admin\/multipart\//);
 assert.match(engine,/\/v1\/admin\/uploads\//);
 assert.match(store,/"protocol","requestId","episodeNumber"/);
 assert.match(engine,/\/v1\/admin\/processing-jobs/);
});

test("Studio update menu preserves updater access without a permanent extra row",()=>{const activity=java("StudioActivity");assert.match(activity,/PopupMenu/);assert.match(activity,/updater\.open\(\)/);assert.match(activity,/transferStrip\.setVisibility\(View\.GONE\)/);});
