/* One Flow transformation, based on live catalog Worker cf1c4ac7-9dfc-4810-aecc-ffc59e400035. Only Studio HTML/JS are changed. */
export function transform(modules){
 const decode=(name)=>{const s=modules[name];return JSON.parse(s.slice(s.indexOf("=")+1).trim().replace(/;$/,""));};
 let h=decode("studio.js"),j=decode("client.js");
 function change(s,a,b){if(s.split(a).length!==2)throw Error("Unexpected anchor: "+a.slice(0,100));return s.replace(a,b);}
 function cut(s,a,b,replacement=""){const p=s.indexOf(a),q=s.indexOf(b,p+a.length);if(p<0||q<p)throw Error("Missing section: "+a);return s.slice(0,p)+replacement+s.slice(q);}
 h=cut(h,' <div class="card productionGuide">','<details class="studioTools"><summary>More publishing tools',' ');
 h=change(h,'<h1>Upload a video</h1><p>First choose the video, then select a new movie or an existing draft.</p>','<h1>Upload movie</h1><p>Enter the details once. We prepare your video and save it as a draft.</p>');
 h=change(h,' <h2 style="margin:0 0 8px">Movie file</h2>',' <h2 style="margin:0 0 8px">New production</h2>');
 h=change(h,' <label class="label" for="quickTitle">Movie or episode title</label><input id="quickTitle" maxlength="150" placeholder="English or Amharic title / ርዕስ">',` <div id="newMovieFields">
 <label class="label" for="quickTitle">Movie title</label><input id="quickTitle" maxlength="150" placeholder="ርዕስ / Movie title" dir="auto">
 <label class="label" for="quickGenre">Genre</label><select id="quickGenre"><option>Drama</option><option>Romance</option><option>Comedy</option><option>Thriller</option><option>Action</option><option>Family</option><option>Documentary</option><option>Other</option></select>
 <label class="label" for="quickDescription">Description</label><textarea id="quickDescription" maxlength="2000" rows="3" dir="auto" placeholder="A short synopsis… / መግለጫ"></textarea>
 <label class="label" for="quickCover">Cover image</label><input id="quickCover" type="file" accept="image/jpeg,image/png,image/webp">
 <p class="hint">JPG, PNG or WebP · up to 5 MB.</p>
 </div><p id="existingMovieHint" class="hint" hidden>The next episode number and title are assigned automatically.</p>`);
 h=change(h,'>Upload movie</button>\n <p id="quickStatus"','>Upload &amp; prepare</button>\n <p id="quickStatus"');
 h=cut(h,' <details style="margin-bottom:18px"><summary>Movie details, episodes &amp; Smart Paste</summary>',' <div class="two">\n <div class="card"><h2>Series information',' <details id="editTools" style="margin-bottom:18px" hidden><summary>Edit saved details</summary>\n');
 h=change(h,'<label class="label" for="sid">Series ID / slug</label><input id="sid" required pattern="[a-z0-9-]+" placeholder="the-last-coffee-ceremony">','<input id="sid" type="hidden">');
 h=change(h,'<label class="label" for="eid">Series ID / slug</label><input id="eid" required>','<input id="eid" type="hidden">');
 h=change(h,'<label class="label" for="ssort">Sort order</label><input id="ssort" type="number" value="0">','<input id="ssort" type="hidden" value="0">');
 h=change(h,'<label class="label" for="enum">Episode number</label><input id="enum" required min="1" type="number" value="1">','<input id="enum" type="hidden" value="1">');
 h=change(h,'<label class="label" for="eduration">Duration (seconds)</label><input id="eduration" type="number" min="0" value="0">','<input id="eduration" type="hidden" value="0">');
 h=change(h,'<script src="/admin/importer.js" defer></script>','');
 // Keep existing edit controls for saved metadata, but hide them during normal upload and never use them for publishing.
 for(const id of ["sstatus","estatus"]){h=h.replace(new RegExp('<label class="label" for="'+id+'">Status</label><select id="'+id+'">'),'<select hidden id="'+id+'">');}
 h=h.replace('<label class="label"><input type="checkbox" id="slicensed"> Distribution rights independently verified</label>','<input hidden type="checkbox" id="slicensed">').replace('<label class="label"><input type="checkbox" id="elicensed"> Distribution rights independently verified</label>','<input hidden type="checkbox" id="elicensed">');
 j=change(j,'let pendingImport = null, installPrompt = null','let installPrompt = null');
 j=j.replaceAll('pendingImport=null;','');
 j=cut(j,'  function fillFromCopy(raw) {','  async function refreshProcessingJobs() {');
 j=cut(j,'    el("pasteMovie").addEventListener','    el("seriesForm").addEventListener');
 j=cut(j,'    const checkpoint=await uploadSessionStore("read",guideKey());','  }\n  function selectPage(name)',`    const returned=new URLSearchParams(window.location.search).get("resumeSeries");
    if(returned&&catalog.series.some(x=>x.id===returned)){selectPage("media");window.history?.replaceState(null,"","/admin");}
`);
 j=change(j,'    selectPage("create");\n    el("saveMovieDetails").textContent=','    selectPage("create");\n    el("editTools").hidden=false;el("seriesForm").closest(".card").hidden=false;el("episodeForm").closest(".card").hidden=true;\n    el("saveMovieDetails").textContent=');
 j=change(j,'    el("enum").value=e.number;','    el("seriesForm").closest(".card").hidden=true;el("episodeForm").closest(".card").hidden=false;\n    el("enum").value=e.number;');
 j=cut(j,'  function showMovieGuide(id,scroll=true){','  function renderRow(s,includeEpisodes) {',`  function showMovieGuide(id,scroll=true){
    const movie=catalog.series.find(s=>s.id===id),root=el("movieGuide");
    root.replaceChildren();root.hidden=true;guidedMovie="";guideStage=0;showGuideProgress();
    if(movie&&scroll)selectPage("media");
  }
  async function publishReady(id,onlyNumber){
    const movie=catalog.series.find(s=>s.id===id);
    if(!movie)throw Error("Movie not found. Refresh and try again.");
    const data=await api("/v1/admin/processing-jobs");
    const candidates=catalog.episodes.filter(e=>e.series_id===id&&(!onlyNumber||Number(e.number)===Number(onlyNumber))&&(data.jobs||[]).some(job=>job.series_id===id&&Number(job.episode_number)===Number(e.number)&&job.status==="ready"));
    if(!candidates.length)throw Error("No verified video is ready yet. Check Activity.");
    // The existing server routes enforce distribution rights and media integrity.
    // Never use the owner testing shortcut to establish new rights.
    for(const e of candidates)if(e.status!=="published"||!e.licensed)await api("/v1/admin/episodes","POST",{seriesId:id,number:Number(e.number),title:e.title,durationSeconds:Number(e.duration_seconds||0),status:"published",licensed:true});
    await api("/v1/admin/series","POST",{id,title:movie.title,genre:movie.genre,description:movie.description||"",sortOrder:Number(movie.sort_order||0),status:"published",licensed:true});
    await refresh();await refreshProcessingJobs();
    status("mediaNotice","Publication saved. Check the public catalog for availability.");
  }
`);
 j=cut(j,'    if(includeEpisodes&&ownerTesting){','    inner.append(actions);',`    if(includeEpisodes){
      const publish=button("Publish ready",async()=>{
        if(!window.confirm("Publish ready episodes for this movie? Only use content you have permission to distribute."))return;
        publish.disabled=true;
        try{await publishReady(s.id);selectPage("media");}
        catch(err){window.alert(err.message||"Publication failed");}
        finally{publish.disabled=false;}
      });
      actions.append(publish);
      const rights=node("a","btn secondary small","Rights");rights.href="/admin/rights?series="+encodeURIComponent(s.id);actions.append(rights);
    }
`);
 j=change(j,"const jobs=(result.jobs||[]).filter(job=>catalog.episodes.find(e=>e.series_id===job.series_id&&Number(e.number)===Number(job.episode_number))?.status!==\"published\").slice(0,30);",'const jobs=(result.jobs||[]).filter(job=>catalog.episodes.find(e=>e.series_id===job.series_id&&Number(e.number)===Number(job.episode_number))?.status!=="published"||catalog.series.find(s=>s.id===job.series_id)?.status!=="published").slice(0,30);');
 j=change(j,'        if(actions.childElementCount)card.append(actions);',`        if(series&&episode&&state==="ready"){
          const publish=button("Publish",async()=>{
            if(!window.confirm("Publish this verified video? Only use content you have permission to distribute."))return;
            publish.disabled=true;
            try{await publishReady(series.id,episode.number);}
            catch(err){status("mediaNotice",err.message,true);card.append(node("p","msg error",err.message));}
            finally{publish.disabled=false;}
          });
          actions.append(publish);
          const rights=node("a","btn secondary small","Rights");rights.href="/admin/rights?series="+encodeURIComponent(series.id);actions.append(rights);
        }
        if(actions.childElementCount)card.append(actions);`);
 j=change(j,'    el("quickVideo").addEventListener("change",()=>{const file=el("quickVideo").files?.[0];previewFile("video",file);if(file)el("quickTitle").value=file.name.replace(/\\.[^.]+$/,"").replace(/[_-]+/g," ").trim().slice(0,150);});',`    const updateMovieFields=()=>{
      const existing=!!el("quickSeries").value;
      el("newMovieFields").hidden=existing;el("existingMovieHint").hidden=!existing;
      el("editTools").hidden=true;
    };
    el("quickSeries").addEventListener("change",updateMovieFields);
    el("quickVideo").addEventListener("change",()=>{const file=el("quickVideo").files?.[0];previewFile("video",file);if(file&&!el("quickSeries").value&&!el("quickTitle").value.trim())el("quickTitle").value=file.name.replace(/\\.[^.]+$/,"").replace(/[_-]+/g," ").trim().slice(0,150);});
    all('[data-go="create"],[data-tab="create"]').forEach(b=>b.addEventListener("click",updateMovieFields));`);
 // Programmatic selection also updates fields for add episode.
 j=j.replaceAll('el("quickTitle").value="";','el("quickTitle").value="";el("newMovieFields").hidden=true;el("existingMovieHint").hidden=false;el("editTools").hidden=true;');
 j=cut(j,'    el("quickStart").addEventListener("click",async()=>{','    el("setupForm").addEventListener("submit"',`    el("quickStart").addEventListener("click",async()=>{
      const btn=el("quickStart"),file=el("quickVideo").files?.[0],chosen=el("quickSeries").value;
      const title=el("quickTitle").value.trim(),genre=el("quickGenre").value,description=el("quickDescription").value.trim(),cover=el("quickCover").files?.[0];
      if(!file||!/\\.(mp4|mov|mkv|avi|webm|m4v|mpeg|mpg|wmv|flv|3gp|ts|mts|m2ts|vob|ogv|asf)$/i.test(file.name)||file.size<1||file.size>512*1024*1024){status("quickStatus","Choose a supported video up to 512 MB.",true);return;}
      if(cover&&(cover.size<1||cover.size>5*1024*1024||!["image/jpeg","image/png","image/webp"].includes(cover.type))){status("quickStatus","Choose a JPEG, PNG or WebP cover up to 5 MB.",true);return;}
      if(!beginTransfer(btn,"Preparing movie draft"))return;
      try{
        const data=await api("/v1/admin/series");
        const normalized=v=>v.normalize("NFKC").toLowerCase().trim().replace(/\\s+/gu," ");
        const fingerprint=[file.name,file.size,file.lastModified,await sha256OfFile(file.slice(0,Math.min(262144,file.size))),await sha256OfFile(file.slice(Math.max(0,file.size-262144)))].join(":");
        const resumeKey="addisreel-one-flow-v1:"+email+":"+await sha256OfFile(new Blob([fingerprint]));
        let pending=await uploadSessionStore("read",resumeKey);
        const legacyKey="addisreel-quick-draft-v1",legacy=await uploadSessionStore("read",legacyKey);
        if(!pending&&legacy?.fingerprint===fingerprint){pending=legacy;if(!await uploadSessionStore("write",resumeKey,pending))throw Error("Could not restore the original draft.");await uploadSessionStore("remove",legacyKey);}
        if(!pending){
          if(!chosen&&(!title||!description||!cover))throw Error("Add the title, description and cover once before uploading.");
          if(!chosen&&data.series.some(x=>normalized(x.title)===normalized(title)))throw Error("A movie with this title already exists. Select it to add an episode.");
          const id=chosen||"movie-"+crypto.randomUUID();
          if(chosen&&!data.series.some(x=>x.id===chosen))throw Error("Selected movie not found.");
          pending={id,fingerprint,requestId:crypto.randomUUID(),title:chosen?"":title,newMovie:!chosen,metadata:chosen?null:{title,genre,description}};
          if(!await uploadSessionStore("write",resumeKey,pending))throw Error("Enable local storage to save upload progress.");
        }else if(chosen&&chosen!==pending.id)throw Error("This file has an unfinished draft for another movie. Select that movie or resume without changing it.");
        const id=pending.id;
        if(pending.newMovie&&!data.series.some(s=>s.id===id)){
          const m=pending.metadata;
          await api("/v1/admin/series","POST",{id,title:m.title,genre:m.genre,description:m.description,status:"draft",licensed:false,sortOrder:0});
        }
        if(!pending.number){
          const epTitle=pending.title||"Episode "+(Math.max(0,...data.episodes.filter(e=>e.series_id===id).map(e=>Number(e.number)))+1);
          pending.title=epTitle;
          if(!await uploadSessionStore("write",resumeKey,pending))throw Error("Could not save episode checkpoint.");
          const allocated=await api("/v1/admin/upload-drafts","POST",{seriesId:id,title:epTitle,requestId:pending.requestId});
          pending.number=allocated.number;
          if(!await uploadSessionStore("write",resumeKey,pending))throw Error("Could not save upload checkpoint. Retry the same file.");
        }
        const number=pending.number;
        el("hlsSeries").value=id;el("hlsEpisode").value=number;el("mediaSeries").value=id;
        if(pending.newMovie&&!pending.coverStored){
          const existing=data.series.find(s=>s.id===id);
          if(!existing?.poster_key){
            if(!cover)throw Error("Select the original cover to finish this saved draft.");
            await uploadBlob("/v1/admin/posters/"+encodeURIComponent(id),cover,(sent,total)=>reportTransfer("Uploading cover",sent,total));
          }
          pending.coverStored=true;
          if(!await uploadSessionStore("write",resumeKey,pending))throw Error("Could not save cover checkpoint.");
        }
        selectPage("media");
        if(!pending.mediaStored){
          if(file.size>16*1024*1024||!/\\.mp4$/i.test(file.name))await uploadLargeMp4(id,number,file);
          else await uploadBlob("/v1/admin/hls/"+encodeURIComponent(id)+"/"+number+"/source.mp4",file,(sent,total)=>reportTransfer("Uploading movie",sent,total));
          throwIfCancelled();
          pending.mediaStored=true;
          if(!await uploadSessionStore("write",resumeKey,pending))throw Error("Could not save media checkpoint.");
        }
        reportTransfer("Movie saved to R2",file.size,file.size,true);
        await api("/v1/admin/processing-jobs","POST",{seriesId:id,episode:number});
        // Keep the checkpoint until the queue is confirmed.
        await uploadSessionStore("remove",resumeKey);
        status("mediaNotice","Upload saved. Video preparation is queued. Publish from Activity once ready and rights are approved.");
        el("quickVideo").value="";el("quickCover").value="";el("quickTitle").value="";el("quickDescription").value="";resetPreview("video");
        await refresh();await refreshProcessingJobs();
      }catch(error){status("quickStatus",error.message,true);status("mediaNotice",error.message,true);}
      finally{endTransfer(btn);}
    });
`);
 // Simplify obsolete multi-step behavior even when users return from older cached guide.
 j=j.replace('    const meter=el("guidedStepMeter");meter.hidden=line.hidden;meter.value=Math.min(6,guideStage);','    const meter=el("guidedStepMeter");meter.hidden=true;line.hidden=true;');
 j=j.replace(/      if\(guideStage===3&&guided\?\.poster_key[^\n]*\n/,'');
 j=j.replace(/        if\(stage===2&&guidedMovie===id&&guideStage===stage\)await advanceGuide\(id,3\);\n        else if\(stage===6&&guidedMovie===id&&payload.status==="published"&&payload.licensed\)await advanceGuide\(id,7\);\n        else if\(stage===6\)status\("createNotice","Draft saved. Select Published and confirm rights when ready."\);/,'        el("editTools").hidden=true;selectPage("library");');
 j=j.replace(/        if\(stage===5&&guidedMovie===id&&guideStage===stage&&payload.status==="published"&&payload.licensed\)\{[\s\S]*?          else await advanceGuide\(id,6\);\n        \}/,'        el("editTools").hidden=true;selectPage("library");');
 if(/Smart Paste|id="smartImport"|\/admin\/importer\.js/.test(h)||/fillFromCopy|saveImported|pendingImport|testing-publish/.test(j))throw Error("Old workflow remains: "+JSON.stringify({html:h.match(/Smart Paste|id="smartImport"|\/admin\/importer\.js/g),js:j.match(/fillFromCopy|saveImported|pendingImport|testing-publish/g)}));
 modules["studio.js"]="export const studioHtml = "+JSON.stringify(h)+";\n";
 modules["client.js"]="export const clientScript = "+JSON.stringify(j)+";\n";
 return modules;
}
