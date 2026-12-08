import test from "node:test";
import assert from "node:assert/strict";
import vm from "node:vm";
import { clientScript } from "../client.js";
import { studioHtml } from "../studio.js";
import { parseMovieFields } from "../importer.js";

function browser(initial,records={series:[],episodes:[]},rejectSave=false) {
  const elements=new Map(),calls=[];
  const createNode=()=>({
    hidden:false,value:"",textContent:"",checked:false,disabled:false,
    dataset:{},classList:{toggle(){}},handlers:{},
    addEventListener(name,fn){this.handlers[name]=fn;},
    replaceChildren(){this.children=[];},append(...xs){this.children=(this.children||[]).concat(xs);},
    setAttribute(){},removeAttribute(name){delete this[name]},focus(){},closest(){return this},scrollIntoView(){},pause(){},load(){}
  });
  const el=id=>{
    if(!elements.has(id))elements.set(id,createNode());
    return elements.get(id);
  };
  async function fetch(path,opts={}) {
    calls.push({path,method:opts.method||"GET"});
    let json,code=200;
    if(path==="/v1/admin/series"&&opts.method==="POST"&&rejectSave)return {ok:false,status:409,async json(){return {error:"Save blocked"}}};
    if(path==="/v1/auth/session")json=initial;
    else if(path==="/v1/admin/series")json=records;
    else if(path==="/v1/auth/logout")json={authenticated:false};
    else if(path==="/v1/auth/login")json={authenticated:true,email:"admin@example.com"};
    else if(path==="/v1/auth/salt")json={salt:"AbCdEfGhIjKlMnOpQrStUv",iterations:180000};
    else if(path==="/v1/auth/setup")json={authenticated:true,email:"admin@example.com"};
    else {json={saved:true};code=200}
    return {ok:true,status:code,async json(){return json}};
  }
  const doc={readyState:"complete",hidden:false,createElement:createNode,getElementById:el,querySelectorAll(){return[]},addEventListener(){}};
  const revoked=[],window={URL:{createObjectURL:()=> "blob:local-preview",revokeObjectURL:url=>revoked.push(url)},parseMovieFields,addisreelPassword:{newSalt(){return "AbCdEfGhIjKlMnOpQrStUv"},async deriveProof(){return "a".repeat(64)}},scrollTo(){},addEventListener(){}};
  vm.runInNewContext(clientScript,{document:doc,window,navigator:{},fetch,Blob,console,setInterval:()=>1,clearInterval:()=>{},Option:function(text,value){return {text,value}}});
  const settle=()=>new Promise(resolve=>setTimeout(resolve,10));
  return {el,calls,settle,revoked};
}

test("PWA has setup/login/account screens and no token storage",()=>{
  for(const id of ["setupForm","loginForm","logoutButton","accountEmail","importText","saveImported"])
    assert.match(studioHtml,new RegExp('id="'+id+'"'));
  assert.match(studioHtml,/manifest.webmanifest/);
  assert.match(studioHtml,/data-page="overview"/);
  assert.match(studioHtml,/data-page="library"/);
  assert.match(studioHtml,/data-page="media"/);
  assert.doesNotMatch(clientScript,/localStorage|sessionStorage/);
});

test("fresh owner sees one-time account setup, with password-only sign-in after setup",async()=>{
 const app=browser({authenticated:false,setupRequired:true});
 await app.settle();
 assert.equal(app.el("authScreen").hidden,false);
 assert.equal(app.el("setupForm").hidden,false);
 assert.equal(app.el("loginForm").hidden,true);
 app.el("setupToken").value="token-that-should-never-be-stored";
 app.el("setupEmail").value="admin@example.com";
 app.el("setupPassword").value="a-long-private-password";
 await app.el("setupForm").handlers.submit({preventDefault(){}});
 await app.settle();
 assert.equal(app.el("setupToken").value,"");
 assert.equal(app.el("setupPassword").value,"");
 assert.equal(app.el("appShell").hidden,false);
 assert.equal(app.el("authScreen").hidden,true);
 assert.ok(app.calls.some(c=>c.path==="/v1/auth/setup"));
 assert.ok(!clientScript.includes("localStorage"));
});

test("authenticated device restores Studio without requesting token on refresh",async()=>{
 const app=browser({authenticated:true,email:"admin@example.com",setupRequired:false});
 await app.settle();
 assert.equal(app.el("appShell").hidden,false);
 assert.equal(app.el("authScreen").hidden,true);
 assert.equal(app.el("accountEmail").textContent,"admin@example.com");
 assert.ok(app.calls.some(c=>c.path==="/v1/auth/session"));
 assert.ok(app.calls.some(c=>c.path==="/v1/admin/series"));
 assert.ok(!app.calls.some(c=>c.path==="/v1/auth/login"||c.path==="/v1/auth/setup"));
 await app.el("logoutButton").handlers.click();
 assert.equal(app.el("appShell").hidden,true);
 assert.equal(app.el("loginForm").hidden,false);
 assert.ok(app.calls.some(c=>c.path==="/v1/auth/logout"));
});

test("Smart Paste reuses already-saved titles rather than overwriting on the new UI",async()=>{
 const series={id:"the-last-coffee-ceremony",title:"The Last Coffee Ceremony",genre:"Family",
   description:"A story",status:"published",licensed:0,sort_order:3};
 const episode={series_id:series.id,number:1,title:"Homecoming",status:"published",licensed:0};
 const app=browser({authenticated:true,email:"admin@example.com"}, {series:[series],episodes:[episode]});
 await app.settle();
 const copied=[
   "Series slug: the-last-coffee-ceremony","Title: The Last Coffee Ceremony",
   "Genre: Family","Description: Three siblings reunite.",
   "Episode number: 1","Episode title: Homecoming"].join("\n");
 app.el("importText").value=copied;
 app.el("fillMovie").handlers.click();
 assert.equal(app.el("saveImported").disabled,false);
 await app.el("saveImported").handlers.click();
 assert.match(app.el("importStatus").textContent,/Already saved/i);
 assert.equal(app.calls.filter(c=>c.method==="POST"&&c.path.startsWith("/v1/admin/")).length,0);
 assert.equal(series.status,"published");
});

test("Cinema Elite keeps primary upload and processing controls unique and advanced tools collapsed",()=>{
 for(const id of ["quickVideo","quickStart","processingJobs","refreshProcessing","processingState","uploadHls","queueProcessing","mediaNotice"]){assert.equal((studioHtml.match(new RegExp('id="'+id+'"','g'))||[]).length,1,id);}
 assert.match(studioHtml,/<details class="studioTools"><summary>Cover artwork &amp; advanced video tools/);
 assert.match(clientScript,/Waiting for a processing slot/);
 assert.match(clientScript,/Ready to review/);
});

test("Studio publishing guide preserves navigation and hides technical metrics",()=>{
 assert.match(studioHtml,/class="guideSteps"/);
 const guide=studioHtml.split('class="guideSteps"')[1].split('</div></div></div>')[0];
 for(const label of ["Upload video","Movie details","Prepare video","Verify distribution rights","Publish your movie"])assert.ok(guide.includes(label),label);
 for(const tab of ["create","library","media"])assert.ok(guide.includes('data-go="'+tab+'"'),tab);
 assert.ok(guide.includes('href="/admin/rights"'));
 assert.match(studioHtml,/<details class="studioTools"><summary>Technical preparation statistics/);
});

test("Movie actions open the corresponding forms and preselect the existing movie",async()=>{
 const series={id:"story",title:"A story",genre:"Drama",status:"draft",licensed:0};
 const app=browser({authenticated:true,email:"admin@example.com"},{series:[series],episodes:[{series_id:"story",number:1,title:"Opening",status:"draft",licensed:0}]});
 await app.settle();
 const row=app.el("catalogList").children[0],body=row.children[1],actions=body.children[3];
 assert.equal(actions.children[0].textContent,"Movie details");
 actions.children[0].handlers.click();assert.equal(app.el("sid").value,"story");assert.equal(app.el("seriesForm").open,true);
 actions.children[1].handlers.click();assert.equal(app.el("quickSeries").value,"story");
 actions.children[2].handlers.click();assert.equal(app.el("mediaSeries").value,"story");assert.equal(app.el("poster").open,true);
 const episodes=body.children[4];assert.equal(episodes.children[0].textContent,"1 episode · Manage episodes");
 assert.equal(app.calls.filter(c=>c.method==="POST"&&c.path.startsWith("/v1/admin/")).length,0);
});

test("Selected movie checklist retains identity without publishing anything",async()=>{
 const movie={id:"story",title:"A story",genre:"Drama",description:"Synopsis",status:"draft",licensed:0};
 const app=browser({authenticated:true,email:"admin@example.com"},{series:[movie],episodes:[{series_id:"story",number:1,title:"Opening",status:"draft",licensed:0}]});
 await app.settle();
 const actions=app.el("catalogList").children[0].children[1].children[3];
 const guide=actions.children.find(x=>x.textContent==="Publishing checklist");
 assert.ok(guide);guide.handlers.click();
 const panel=app.el("movieGuide");assert.equal(panel.hidden,false);
 assert.equal(panel.children[0].children[0].textContent,"A story");
 assert.equal(panel.children[2].children[1].children[0].textContent,"Video & episodes");
 panel.children[2].children[2].handlers.click();assert.equal(app.el("quickSeries").value,"story");
 panel.children[3].children[2].handlers.click();assert.equal(app.el("sid").value,"story");
 panel.children[6].children[2].handlers.click();assert.equal(app.el("enum").value,1);
 assert.equal(app.calls.filter(c=>c.method==="POST"&&c.path.startsWith("/v1/admin/")).length,0);
});

test("Save and continue advances only after confirmed server save",async()=>{
 for(const reject of [false,true]){
  const movie={id:"story",title:"A story",genre:"Drama",description:"Synopsis",status:"draft",licensed:0};
  const app=browser({authenticated:true,email:"admin@example.com"},{series:[movie],episodes:[{series_id:"story",number:1,title:"Opening",status:"draft",licensed:0}]},reject);
  await app.settle();
  app.el("catalogList").children[0].children[1].children[3].children.find(x=>x.textContent==="Publishing checklist").handlers.click();
  app.el("movieGuide").children[3].children[2].handlers.click();
  assert.match(app.el("guidedProgress").textContent,/Step 2 of 6/);
  await app.el("seriesForm").handlers.submit({preventDefault(){}});
  assert.match(app.el("guidedProgress").textContent,reject?/Step 2 of 6/:/Step 3 of 6/);
  if(reject)assert.match(app.el("createNotice").textContent,/Save blocked/);
  else assert.equal(app.el("mediaSeries").value,"story");
 }
});

test("Titanium Fluidity preserves single upload controls and previews local selections",async()=>{
 const app=browser({authenticated:true,email:"admin@example.com"});
 await app.settle();
 for(const id of ["guidedStepMeter","globalTransfer","globalTransferMeter","localVideoPreview","localPosterPreview","quickVideo","quickStart","transferProgress"]){
  assert.equal((studioHtml.match(new RegExp('id="'+id+'"','g'))||[]).length,1,id);
 }
 app.el("quickVideo").files=[{name:"episode.mp4",size:1024,type:"video/mp4"}];
 app.el("quickVideo").handlers.change();
 assert.equal(app.el("videoPreviewPanel").hidden,false);
 assert.equal(app.el("localVideoPreview").src,"blob:local-preview");
 assert.equal(app.el("videoPreviewName").textContent,"episode.mp4");
 app.el("quickVideo").files=[];
 app.el("quickVideo").handlers.change();
 assert.equal(app.el("videoPreviewPanel").hidden,true);
 assert.deepEqual(app.revoked,["blob:local-preview"]);
 assert.equal(app.calls.filter(c=>c.method==="POST"&&c.path.startsWith("/v1/admin/")).length,0);
});

test("Amharic three-field metadata and punctuation work without a Latin slug",()=>{
 const title="የተረሳው ወራሽ";
 const a=parseMovieFields("ርዕስ፦ "+title+"\nዘውግ: ድራማ\nማጠቃለያ: የቤተሰብ ምስጢር ይገለጣል።");
 assert.equal(a.title,title);assert.equal(a.genre,"ድራማ");assert.equal(a.description,"የቤተሰብ ምስጢር ይገለጣል።");
 assert.match(a.slug,/^movie-[0-9a-f]{8}$/);
 assert.equal(a.slug,parseMovieFields("Title: "+title+"\nGenre: Drama\nSynopsis: A secret.").slug);
 assert.notEqual(a.slug,parseMovieFields("ርዕስ: የነገ ተስፋ\nዘውግ: ድራማ\nማጠቃለያ: አዲስ ታሪክ").slug);
 assert.equal(a.licensed,false);assert.equal(a.status,"draft");
});
test("Guided movie metadata shows only the editable story fields",async()=>{
 const movie={id:"story",title:"የተረሳው ወራሽ",genre:"ድራማ",description:"ታሪክ",status:"draft",licensed:0};
 const app=browser({authenticated:true,email:"admin@example.com"},{series:[movie],episodes:[]});
 await app.settle();
 app.el("catalogList").children[0].children[1].children[3].children.find(x=>x.textContent==="Publishing checklist").handlers.click();
 app.el("movieGuide").children[3].children[2].handlers.click();
 assert.equal(app.el("seriesEditor").hidden,false);
 for(const id of ["episodeEditor","simpleUpload","smartImport","seriesPublication","technicalSeries"])assert.equal(app.el(id).hidden,true,id);
 assert.equal(app.el("stitle").value,movie.title);
 assert.equal(app.el("sgenre").value,movie.genre);
 assert.equal(app.el("sid").value,"story");
 assert.equal(app.calls.filter(c=>c.method==="POST"&&c.path.startsWith("/v1/admin/")).length,0);
});
