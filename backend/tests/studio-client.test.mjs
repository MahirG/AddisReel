import test from "node:test";
import assert from "node:assert/strict";
import vm from "node:vm";
import { clientScript } from "../client.js";
import { studioHtml } from "../studio.js";
import { parseMovieFields } from "../importer.js";

function browser(initial,records={series:[],episodes:[]}) {
  const elements=new Map(),calls=[];
  const createNode=()=>({
    hidden:false,value:"",textContent:"",checked:false,disabled:false,
    dataset:{},classList:{toggle(){},remove(){},add(){}},handlers:{},
    addEventListener(name,fn){this.handlers[name]=fn;},
    removeAttribute(){},replaceChildren(...xs){this.children=xs;},append(...xs){this.children=(this.children||[]).concat(xs);},
    setAttribute(){},focus(){}
  });
  const el=id=>{
    if(!elements.has(id))elements.set(id,createNode());
    return elements.get(id);
  };
  async function fetch(path,opts={}) {
    calls.push({path,method:opts.method||"GET"});
    let json,code=200;
    if(path==="/v1/auth/session")json=initial;
    else if(path==="/v1/admin/series")json=records;
    else if(path==="/v1/auth/logout")json={authenticated:false};
    else if(path==="/v1/auth/login")json={authenticated:true,email:"admin@example.com"};
    else if(path==="/v1/auth/salt")json={salt:"AbCdEfGhIjKlMnOpQrStUv",iterations:180000};
    else if(path==="/v1/auth/setup")json={authenticated:true,email:"admin@example.com"};
    else {json={saved:true};code=200}
    return {ok:true,status:code,async json(){return json}};
  }
  const doc={readyState:"complete",hidden:false,getElementById:el,querySelectorAll(){return[]},createElement:createNode,addEventListener(){}};
  const window={location:{search:""},parseMovieFields,addisreelPassword:{newSalt(){return "AbCdEfGhIjKlMnOpQrStUv"},async deriveProof(){return "a".repeat(64)}},scrollTo(){},addEventListener(){}};
  vm.runInNewContext(clientScript,{document:doc,window,navigator:{},fetch,Blob,console,URLSearchParams,Option:function(text,value){this.text=text;this.value=value;},setInterval:()=>0,clearInterval:()=>{}});
  const settle=()=>new Promise(resolve=>setTimeout(resolve,10));
  return {el,calls,settle};
}

test("PWA has setup/login/account screens and no token storage",()=>{
  for(const id of ["setupForm","loginForm","logoutButton","accountEmail","quickVideo","quickTitle","quickCover"])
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

test("Existing series selection hides repeated metadata and preserves existing records",async()=>{
 const series={id:"the-last-coffee-ceremony",title:"The Last Coffee Ceremony",genre:"Family",description:"A story",status:"published",licensed:1,sort_order:3};
 const app=browser({authenticated:true,email:"admin@example.com"},{series:[series],episodes:[]});
 await app.settle();
 app.el("quickSeries").value=series.id;
 app.el("quickSeries").handlers.change();
 assert.equal(app.el("newMovieFields").hidden,true);
 assert.equal(app.el("existingMovieHint").hidden,false);
 assert.equal(app.calls.filter(c=>c.method==="POST"&&c.path.startsWith("/v1/admin/")).length,0);
 assert.equal(series.status,"published");
});

test("Cinema Elite keeps primary upload and processing controls unique and advanced tools collapsed",()=>{
 for(const id of ["quickVideo","quickStart","processingJobs","refreshProcessing","processingState","uploadHls","queueProcessing","mediaNotice"]){assert.equal((studioHtml.match(new RegExp('id="'+id+'"','g'))||[]).length,1,id);}
 assert.match(studioHtml,/<details class="studioTools"><summary>Cover artwork &amp; advanced video tools/);
 assert.match(clientScript,/Waiting for a processing slot/);
 assert.match(clientScript,/Ready to review/);
});

test("Director: Amharic search, continue, add episodes and contextual back preserve metadata",async()=>{
 const a={id:"movie-a",title:"አወጣዋት!",genre:"Drama",description:"A story",status:"draft",licensed:0};
 const b={id:"movie-b",title:"Another title",genre:"Family",description:"Another",status:"published",licensed:1};
 const app=browser({authenticated:true,email:"admin@example.com"},{series:[a,b],episodes:[]});
 await app.settle();
 const flatten=(n)=>[n,...(n.children||[]).flatMap(flatten)];
 app.el("movieSearch").value="አወጣ";app.el("movieSearch").handlers.input();
 assert.equal(app.el("catalogList").children.length,1);
 const draft=flatten(app.el("continueList")).find(n=>n.textContent==="Continue");
 assert.ok(draft);draft.handlers.click();
 assert.equal(app.el("currentPage").textContent,"Movie workspace");
 const add=flatten(app.el("movieWorkspace")).find(n=>n.textContent==="Add episodes");
 assert.ok(add);add.handlers.click();
 assert.equal(app.el("quickSeries").value,"movie-a");
 assert.equal(app.el("newMovieFields").hidden,true);
 app.el("uploadBack").handlers.click();
 assert.equal(app.el("currentPage").textContent,"Movie workspace");
 app.el("movieBack").handlers.click();
 assert.equal(app.el("currentPage").textContent,"Movies");
 assert.equal(app.calls.filter(c=>c.method==="POST"&&c.path.startsWith("/v1/admin/")).length,0);
});
