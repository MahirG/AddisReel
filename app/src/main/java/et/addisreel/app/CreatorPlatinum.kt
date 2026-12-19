package et.addisreel.app
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import org.json.JSONArray
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

private const val STUDIO_MAX=25*1024*1024
internal suspend fun studioRequest(c:Context,path:String="",method:String="GET",payload:JSONObject?=null,uri:Uri?=null,expectedAccount:String?=null):JSONObject=withContext(Dispatchers.IO){
    if(!EmailAccountApi.renew(c))throw IllegalStateException("Sign in again.")
    val auth=ViewerAccountApi.authorization(c)?:throw IllegalStateException("Sign in again.")
    if(expectedAccount!=null)check(auth=="Bearer ar1."+expectedAccount)
    val host="https://addisreel-catalog.eddieaman475.workers.dev"
    val endpoint=when{
        path.startsWith("/social/")->host+"/v1"+path
        path.startsWith("/desk/")->"https://addisreel-studio-desk.eddieaman475.workers.dev/v1"+path
        path.startsWith("/insights?")||path.startsWith("/audience/")->"https://addisreel-studio-insights.eddieaman475.workers.dev/v1"+path
        else->host+"/v1/creator/studio"+path
    }
    val conn=URL(endpoint).openConnection() as HttpURLConnection
    try{
        conn.instanceFollowRedirects=false;conn.connectTimeout=10000;conn.readTimeout=45000;conn.requestMethod=method
        conn.setRequestProperty("Authorization",auth);conn.setRequestProperty("Accept","application/json")
        if(uri!=null){
            val size=c.contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.SIZE),null,null,null)?.use{if(it.moveToFirst()&&!it.isNull(0))it.getLong(0) else -1L}?:-1L
            require(size in 12L..STUDIO_MAX.toLong()){"Choose an MP4 of up to 25 MiB with a known file size."}
            conn.doOutput=true;conn.setRequestProperty("Content-Type","video/mp4");conn.setFixedLengthStreamingMode(size)
            c.contentResolver.openInputStream(uri)?.use{input->conn.outputStream.use{output->val buffer=ByteArray(65536);var total=0L;while(true){val n=input.read(buffer);if(n<0)break;total+=n;require(total<=size){"File changed during upload."};output.write(buffer,0,n)};require(total==size){"File changed during upload."}}}?:throw IllegalArgumentException("Unable to read the selected file.")
        }else if(payload!=null){conn.doOutput=true;conn.setRequestProperty("Content-Type","application/json");conn.outputStream.use{it.write(payload.toString().toByteArray(Charsets.UTF_8))}}
        val code=conn.responseCode
        val raw=(if(code in 200..299)conn.inputStream else conn.errorStream)?.bufferedReader()?.use{it.readText()}.orEmpty()
        val result=runCatching{JSONObject(raw)}.getOrDefault(JSONObject())
        if(code !in 200..299)throw IllegalStateException(result.optString("error","Studio request failed."))
        result
    }finally{conn.disconnect()}
}
private fun studioDateFormat(pattern:String,zone:String)=java.text.SimpleDateFormat(pattern,java.util.Locale.US).apply{isLenient=false;timeZone=java.util.TimeZone.getTimeZone(zone)}
private fun studioLocalToUtc(value:String):String?=runCatching{
    require(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}").matches(value))
    val local=studioDateFormat("yyyy-MM-dd HH:mm","Africa/Addis_Ababa")
    val date=local.parse(value)?:error("Invalid date")
    require(local.format(date)==value)
    studioDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'","UTC").format(date)
}.getOrNull()
private fun studioUtcToLocal(value:String):String=runCatching{
    val d=java.util.Date(releaseMillis(value)?:error("Invalid date"))
    studioDateFormat("dd MMM yyyy · HH:mm","Africa/Addis_Ababa").format(d)+" EAT"
}.getOrDefault(value)
private fun studioRows(j:JSONObject,key:String):List<JSONObject>{val a=j.optJSONArray(key)?:return emptyList();return (0 until a.length()).mapNotNull{a.optJSONObject(it)}}
@Composable internal fun CreatorPlatinum(onClose:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val palette=AddisColors.current
    val red=Color(0xFFFF174F)
    val focus=LocalFocusManager.current
    var data by remember{mutableStateOf<JSONObject?>(null)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var section by remember{mutableStateOf("home")}
    var command by remember{mutableStateOf<JSONObject?>(null)}
    val account=remember(context){ViewerAccountApi.emailSession(context)?.key.orEmpty()}
    val transferState by StudioTransfers.state.collectAsState()
    val transfer=transferState.takeIf{it.account==account}?.progress
    var batch by remember{mutableStateOf<JSONArray?>(null)}
    var queued by remember{mutableStateOf(false)}
    var productionSearch by remember{mutableStateOf("")}
    var filter by remember{mutableStateOf("All")}
    
    var requestEpisode by remember{mutableStateOf("")}
    var requestDate by remember{mutableStateOf("")}
    var feedbackEpisode by remember{mutableStateOf("")}
    var feedback by remember{mutableStateOf("")}
    var project by remember{mutableStateOf("")}
    var title by remember{mutableStateOf("")}
    var genre by remember{mutableStateOf("")}
    var synopsis by remember{mutableStateOf("")}
    var number by remember{mutableStateOf("")}
    var requestId by remember{mutableStateOf(UUID.randomUUID().toString())}
    var target by androidx.compose.runtime.saveable.rememberSaveable{mutableStateOf("")}
    val prefs=remember(context){CinemaProfileStore.preferences(context,ViewerAccountApi.emailSession(context)?.key)}
    var art by remember{mutableIntStateOf(prefs.getInt("studio_art",0).coerceIn(0,2))}
    var compactHome by remember{mutableStateOf(prefs.getBoolean("studio_compact",false))}
    var pendingPicker by remember{mutableStateOf("")}
    var commandError by remember{mutableStateOf(false)}
    LaunchedEffect(data){
        command=null;commandError=false
        if(data!=null)try{command=studioRequest(context,"/command")}
        catch(e:CancellationException){throw e}
        catch(_:Exception){commandError=true}
    }
    var confirm by remember{mutableStateOf("")}
    var archived by remember(prefs){mutableStateOf(prefs.getStringSet("studio_archive",emptySet()).orEmpty().toSet())}
    var restartTarget by remember{mutableStateOf("")}
    var editProject by remember{mutableStateOf(false)}
    var editEpisode by remember{mutableStateOf("")}
    var deletePath by remember{mutableStateOf("")}
    var previewCover by remember{mutableStateOf<android.graphics.Bitmap?>(null)}
    var coverLoading by remember{mutableStateOf(false)}
    var metrics by remember{mutableStateOf<JSONObject?>(null)}
    var metricsError by remember{mutableStateOf(false)}
    suspend fun reload(confirmed:String=""){
        try {
            val snapshot=studioRequest(context)
        data=snapshot

            message=confirmed
        }catch(e:CancellationException){throw e}
        catch(e:Exception){
            data=null
            command=null
            message=if(confirmed.startsWith("Upload complete"))"Upload complete. Refresh to check processing."
                else if(confirmed.isBlank())"Couldn’t load Studio. Check your connection and sign-in."
                else "$confirmed Refresh to see the latest status."
        }
    }
    fun load(){
        if(busy)return
        busy=true
        message=""
        scope.launch{try{reload()}finally{busy=false}}
    }
    fun act(path:String,method:String,payload:JSONObject?=null,uri:Uri?=null,done:()->Unit={}){
        if(busy)return;busy=true;message=""
        scope.launch{try{studioRequest(context,path,method,payload,uri);done();reload("Changes saved.")}
            catch(e:CancellationException){throw e}catch(e:Exception){message=e.message?:"Could not complete request."}
            finally{busy=false}}
    }
    fun startQueue(q:JSONArray?){
        if(StudioTransfers.start(context,account,q)){queued=true;message=""}
        else message="Finish or clear the existing upload queue before adding files."
    }
    fun retain(uri:Uri){
        runCatching{context.contentResolver.takePersistableUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)}
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null&&target.isNotBlank()&&!busy){
            retain(uri)
            startQueue(JSONArray().put(JSONObject().put("id",target).put("uri",uri.toString())))
        }
    }
    val multi=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){uris->
        if(uris.isNotEmpty()&&!busy){
            val pid=project
            val first=(data?.let{studioRows(it,"episodes")}?.filter{it.optString("project_id")==pid}?.maxOfOrNull{it.optInt("number")}?:0)+1
            if(uris.size>12||first+uris.size>10001)message="Choose up to 12 files within the episode limit."
            else{
                busy=true
                scope.launch{
                    try{
                        batch=withContext(Dispatchers.IO){
                            val files=JSONArray()
                            uris.distinct().forEachIndexed{i,u->
                                val filename=context.contentResolver.query(u,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}
                                files.put(JSONObject().put("project",pid).put("number",first+i).put("id",UUID.randomUUID().toString())
                                    .put("title",filename.orEmpty().substringBeforeLast('.').trim().take(150).ifBlank{"Episode "+(first+i)}).put("uri",u.toString()))
                            }
                            files
                        }
                    }catch(e:CancellationException){throw e}catch(_:Exception){message="Cannot read the selected videos."}finally{busy=false}
                }
            }
        }
    }
    fun chooseVideo(id:String){
        target=id
        try{picker.launch(arrayOf("video/mp4"))}catch(_:android.content.ActivityNotFoundException){message="Install a file picker to select your MP4."}
    }
    LaunchedEffect(busy,pendingPicker){
        if(!busy&&pendingPicker.isNotBlank()){
            val id=pendingPicker;pendingPicker=""
            if(data!=null)chooseVideo(id)
        }
    }
    val framePicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null&&!busy&&project.isNotBlank()){
            val id=project;busy=true;message=""
            scope.launch{try{
                val jpeg=withContext(Dispatchers.IO){
                    val reader=android.media.MediaMetadataRetriever()
                    try{
                        reader.setDataSource(context,uri)
                        val frame=if(android.os.Build.VERSION.SDK_INT>=27)reader.getScaledFrameAtTime(-1,android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,1280,1440) else reader.getFrameAtTime()
                        compressStudioCover(frame?:error("No video frame"))
                    }finally{reader.release()}
                }
                studioRequest(context,"/projects/"+id+"/cover","PUT",JSONObject().put("jpeg",jpeg))
                previewCover=withContext(Dispatchers.Default){studioDecodeCover(jpeg)}
                reload("Video frame saved as private cover.")
            }catch(e:CancellationException){throw e}catch(_:Exception){message="Frame unavailable. Choose a cover image instead."}finally{busy=false}}
        }
    }
    val coverPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null&&!busy&&project.isNotBlank()){
            val id=project;busy=true;message=""
            scope.launch{try{val jpeg=withContext(Dispatchers.IO){studioCoverJpeg(context,uri)};studioRequest(context,"/projects/"+id+"/cover","PUT",JSONObject().put("jpeg",jpeg));previewCover=withContext(Dispatchers.Default){studioDecodeCover(jpeg)};reload("Private cover saved.")}catch(e:CancellationException){throw e}catch(e:Exception){message=e.message?:"Cover upload failed."}finally{busy=false}}
        }
    }
    LaunchedEffect(transferState.revision){
        queued=prefs.contains(StudioTransfers.QUEUE)
        if(transferState.account==account&&transferState.revision>0L){
            snapshotFlow{busy}.first{!it}
            busy=true
            try{reload(transferState.note)}finally{busy=false}
        }else load()
    }
    LaunchedEffect(section,project,data){
        if(section=="preview"){previewCover=null;coverLoading=true;try{val j=studioRequest(context,"/projects/"+project+"/cover");if(!j.isNull("jpeg"))previewCover=withContext(Dispatchers.Default){studioDecodeCover(j.optString("jpeg"))}}catch(e:CancellationException){throw e}catch(_:Exception){message="Cover unavailable. Refresh or reopen preview."}finally{coverLoading=false}}
        if(data!=null&&(section=="analytics"||section=="home")){metrics=null;metricsError=false;try{metrics=studioRequest(context,"/intelligence")}catch(e:CancellationException){throw e}catch(_:Exception){metricsError=true}}
    }
    val projects=data?.let{studioRows(it,"projects")}.orEmpty()
    val episodes=data?.let{studioRows(it,"episodes")}.orEmpty()
    val monitored=command?.let{studioRows(it,"episodes")}.orEmpty()
    val activity=command?.let{studioRows(it,"activity")}.orEmpty()
    fun back(){if(!busy){focus.clearFocus();when(section){"home"->onClose();"new"->section=if(editProject)"project" else "content";"project"->section="content";"episode","preview","brief"->section="project";else->section="home"}}}
    fun newProduction(){if(!busy){editProject=false;title="";genre="";synopsis="";requestId=UUID.randomUUID().toString();section="new"}}
    Dialog(onDismissRequest={back()},properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false,securePolicy=SecureFlagPolicy.SecureOn)){
        // Read insets in the Studio dialog, not the parent viewer window.
        val density=LocalDensity.current
        val keyboardOpen=WindowInsets.ime.getBottom(density)>0
        Surface(Modifier.fillMaxSize(),color=palette.background){
            Column(Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing).imePadding()){
            Column(Modifier.weight(1f).fillMaxWidth()){

                Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick={back()},enabled=!busy){Icon(Icons.Outlined.ArrowBack,"Back")}
                    OriginRibbon(Modifier.size(28.dp),1f);Spacer(Modifier.width(8.dp))
                    Text("Creator Studio",style=AddisType.subtitle,color=palette.textPrimary,modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                    IconButton(onClick={section="activity"},enabled=!busy){Icon(Icons.Outlined.NotificationsNone,"Activity")}
                    IconButton(onClick={section="account"},enabled=!busy){Icon(Icons.Outlined.PersonOutline,"Creator account")}
                    IconButton(onClick={load()},enabled=!busy){Icon(Icons.Outlined.Refresh,"Refresh")}
                }
                if(busy&&transfer==null)LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp),color=red)
                transfer?.let{t->
                    Surface(shape=RoundedCornerShape(16.dp),color=palette.surface,modifier=Modifier.fillMaxWidth()){
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                            Row(verticalAlignment=Alignment.CenterVertically){Icon(Icons.Outlined.CloudUpload,null,tint=red);Spacer(Modifier.width(8.dp));Text(t.label,style=AddisType.action,modifier=Modifier.weight(1f));}
                            if(t.total>0){
                                Text(SignaturePolicy.transferLabel(t.done,t.sent,t.total),style=AddisType.action,color=palette.textPrimary)
                                Box(Modifier.fillMaxWidth().height(5.dp).background(palette.elevated,RoundedCornerShape(4.dp))){
                                    Box(Modifier.fillMaxWidth((t.sent.toFloat()/t.total).coerceIn(0f,1f)).fillMaxHeight().background(red.copy(alpha=.34f)))
                                    Box(Modifier.fillMaxWidth((t.done.toFloat()/t.total).coerceIn(0f,1f)).fillMaxHeight().background(red))
                                }
                            }else LinearProgressIndicator(Modifier.fillMaxWidth(),color=red)
                            if(t.total>0)Text(String.format(java.util.Locale.US,"%.1f / %.1f MiB",t.done/1048576.0,t.total/1048576.0),style=AddisType.caption,color=palette.textMuted)
                            if(!t.label.contains("Verifying")&&!t.label.contains("complete"))
                                TextButton(onClick={StudioTransfers.pause(context)}){Text("Pause upload")}
                        }
                    }
                }
                val scroll=rememberScrollState()
                LaunchedEffect(section){scroll.scrollTo(0)}
                LaunchedEffect(message){if(message.isNotBlank())scroll.scrollTo(0)}
                val reduced=AddisMotion.isReduced()
                val entrance=remember(section){androidx.compose.animation.core.Animatable(if(reduced)1f else 0f)}
                LaunchedEffect(section){entrance.animateTo(1f,androidx.compose.animation.core.tween(if(reduced)0 else 220))}
                Column(Modifier.weight(1f).fillMaxWidth().graphicsLayer{alpha=entrance.value;translationY=(1f-alpha)*10.dp.toPx()}.verticalScroll(scroll).padding(start=14.dp,end=14.dp,top=4.dp,bottom=18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    if((queued||prefs.contains(StudioTransfers.QUEUE))&&!transferState.running&&data!=null){
                        Row(verticalAlignment=Alignment.CenterVertically){
                            TextButton(enabled=!busy,onClick={startQueue(null)}){Text("Resume queue")}
                            TextButton(enabled=!busy,onClick={prefs.edit().remove(StudioTransfers.QUEUE).apply();queued=false;message="Queue cleared. Drafts and confirmed parts are kept."}){Text("Clear queue")}
                        }
                    }
                    if(data!=null&&commandError){
                        StudioNotice(Icons.Outlined.CloudOff,"Review updates unavailable","Refresh to retry. Your private uploads are still available.")
                    }
                    if(message.isNotBlank()){
                        Surface(color=palette.surface,shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth()){
                            Row(Modifier.padding(start=14.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically){
                                Text(message,style=AddisType.description,color=palette.textPrimary,modifier=Modifier.weight(1f).padding(vertical=12.dp))
                                IconButton(onClick={message=""}){Icon(Icons.Outlined.Close,"Dismiss message")}
                            }
                        }
                    }
                    if(data==null){
                        StudioEmpty(if(busy)Icons.Outlined.Movie else Icons.Outlined.CloudOff,if(busy)"Opening your studio" else "Studio unavailable",if(busy)"Checking your verified creator session." else "Reconnect to load your private workspace.")
                        if(!busy)StudioAction("Try again",Icons.Outlined.Refresh,true){load()}
                    }else if(command==null&&section in listOf("review","activity","processing","premieres","rights","readiness","community")){
                        if(commandError)StudioAction("Retry",Icons.Outlined.Refresh,!busy){load()} else LinearProgressIndicator(Modifier.fillMaxWidth())
                    }else when(section){
                        "home"->{
                            var artwork by remember{mutableStateOf<android.graphics.Bitmap?>(null)}
                            LaunchedEffect(data){
                                val film=projects.firstOrNull{it.optInt("has_cover")==1&&it.optString("id") !in archived}
                                if(film!=null)try{
                                    val image=studioRequest(context,"/projects/"+film.optString("id")+"/cover")
                                    artwork=withContext(Dispatchers.Default){studioDecodeCover(image.optString("jpeg"))}
                                }catch(e:CancellationException){throw e}catch(_:Exception){artwork=null}
                            }
                            StudioBanner(data?.optString("displayName").orEmpty().ifBlank{"My studio"},"VERIFIED CREATOR",art,action={if(projects.isEmpty())newProduction() else section="upload"},enabled=!busy,artwork=artwork)
                            StudioOverview(metrics,monitored,episodes){section=it}
                            if(projects.isEmpty()){
                                StudioNotice(Icons.Outlined.Movie,"Your first film","Enter a title, genre and synopsis. Choose your video, then confirm rights to submit it for review.")
                            }else{
                                val changes=monitored.count{it.optString("review_state")=="changes_required"}
                                val failed=monitored.count{it.optString("processing_state")=="failed"}
                                if(changes>0)StudioAccountLink(Icons.Outlined.Edit,"Changes requested","$changes awaiting your response",!busy){section="review"}
                                if(failed>0)StudioAccountLink(Icons.Outlined.Memory,"Processing failed","$failed need attention",!busy){section="processing"}
                                if(!compactHome)StudioProgress(episodes,!busy){section=it}
                                Row(verticalAlignment=Alignment.CenterVertically){
                                    Text("Productions · "+projects.size,style=AddisType.subtitle,color=palette.textPrimary,modifier=Modifier.weight(1f))
                                    TextButton(enabled=!busy,onClick={section="content"}){Text("View all")}
                                }
                                projects.filterNot{it.optString("id") in archived}.take(3).forEach{p->StudioProject(p,!busy){project=p.optString("id");section="project"}}
                            }
                            StudioPanel{
                                StudioAccountLink(Icons.Outlined.DateRange,"Publishing calendar","Premieres and episode releases",!busy){section="premieres"}
                                StudioAccountLink(Icons.Outlined.VerifiedUser,"Creator tools","Security, earnings and AI drafts",!busy){section="revenue"}
                                StudioAccountLink(Icons.Outlined.Memory,"Processing queue","Encoding status and errors",!busy){section="processing"}
                                StudioAccountLink(Icons.Outlined.BarChart,"Analytics","Engagement by episode",!busy){section="analytics"}
                                StudioAccountLink(Icons.Outlined.NotificationsNone,"Activity","Updates from your reviewers",!busy){section="activity"}
                                StudioAccountLink(Icons.Outlined.VerifiedUser,"Rights & licensing","Check release requirements",!busy){section="rights"}
                            }
                        }
                        "upload"->{
                            StudioHeading("Upload movie","Start a new film or select a production to add or resume an episode.")
                            StudioAction("New production",Icons.Outlined.Add,!busy){newProduction()}
                            episodes.filter{it.optLong("source_bytes")==0L&&it.optString("status")=="draft"}.forEach{e->
                                val id=e.optString("project_id")
                                val film=projects.firstOrNull{it.optString("id")==id}?.optString("title").orEmpty()
                                StudioAccountLink(Icons.Outlined.CloudUpload,film+" · "+e.optInt("number"),"Upload or resume · "+e.optString("title"),!busy){
                                    project=id;section="project";chooseVideo(e.optString("id"))
                                }
                            }
                            Text("Existing productions",style=AddisType.subtitle,color=palette.textPrimary)
                            projects.forEach{p->StudioProject(p,!busy){project=p.optString("id");section="project"}}
                        }

                        "content"->{
                            StudioHeading("My productions","Search by title, genre or episode. Archives are local to this device.")
                            StudioAction("New production",Icons.Outlined.Add,!busy){newProduction()}
                            StudioInput("Find a production",productionSearch,{productionSearch=it},100,icon=Icons.Outlined.Search)
                            val options=listOf("All","Draft","Uploaded","In review","Changes","Rejected","Approved","Processing","Scheduled","Published","Archived")
                            StudioChips(options,filter){filter=it}
                            val byId=monitored.associateBy{it.optString("id")}
                            val matching=projects.filter{film->
                                val id=film.optString("id")
                                val parts=episodes.filter{it.optString("project_id")==id}
                                val matches=listOf(film.optString("title"),film.optString("genre")).any{it.contains(productionSearch,true)}||parts.any{it.optString("title").contains(productionSearch,true)}
                                matches&&((filter=="Archived")==archived.contains(id))&&(filter in listOf("All","Archived")||(parts.isEmpty()&&filter=="Draft")||parts.any{productionStage(it,byId[it.optString("id")])==filter})
                            }
                            if(matching.isEmpty())StudioEmpty(Icons.Outlined.Movie,"No matching productions","Change the filter or create a new production.")
                            matching.forEach{film->StudioProject(film,!busy){project=film.optString("id");section="project"}}
                        }
                        "new"->{
                            StudioHeading(if(editProject)"Edit production" else "New production","Start with the essential details.")
                            StudioPanel{
                                StudioInput("Production title",title,{title=it},150,icon=Icons.Outlined.Movie,enabled=!busy)
                                StudioInput("Genre",genre,{genre=it},80,icon=Icons.Outlined.Category,enabled=!busy)
                                StudioInput("Synopsis",synopsis,{synopsis=it},2000,false,Icons.Outlined.Description,!busy)
                            }
                            StudioNotice(Icons.Outlined.Lock,"Private draft","Saving does not publish your production.")
                        }
                        "project"->{
                            val selected=projects.firstOrNull{it.optString("id")==project}
                            val parts=episodes.filter{it.optString("project_id")==project}.sortedBy{it.optInt("number")}
                            if(selected==null){StudioEmpty(Icons.Outlined.Movie,"Production unavailable","Return to your productions or refresh.");StudioAction("My productions",Icons.Outlined.ArrowBack,!busy){section="content"}}
                            else{
                                StudioPanel{
                                    Text(selected.optString("title"),style=AddisType.title,color=palette.textPrimary)
                                    Text(selected.optString("genre"),style=AddisType.caption,color=palette.textMuted)
                                    Text(selected.optString("synopsis"),style=AddisType.description,color=palette.textSecondary)
                                StudioStatus(if(selected.optInt("locked")==1)"submitted" else "private draft")
                                }
                                StudioAction("Cover & premiere preview",Icons.Outlined.Image,!busy){section="preview"}
                                if(selected.optInt("locked")==0){
                                    OutlinedButton(onClick={editProject=true;title=selected.optString("title");genre=selected.optString("genre");synopsis=selected.optString("synopsis");section="new"},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Edit production details")}
                                    if(parts.isEmpty())TextButton(onClick={deletePath="/projects/"+project},enabled=!busy){Text("Delete empty production",color=palette.error)}
                                }
                                StudioAction("Add episode",Icons.Outlined.Add,!busy){editEpisode="";title="";number=((parts.maxOfOrNull{it.optInt("number")}?:0)+1).toString();requestId=UUID.randomUUID().toString();section="episode"}
                                OutlinedButton(onClick={multi.launch(arrayOf("video/mp4"))},enabled=!busy&&!queued&&!transferState.running,modifier=Modifier.fillMaxWidth()){Text("Upload multiple episodes")}
                                TextButton(enabled=!busy,onClick={
                                    archived=if(project in archived)archived-project else archived+project
                                    prefs.edit().putStringSet("studio_archive",archived).apply()
                                    filter="All";section="content"
                                }){Text(if(project in archived)"Restore on this device" else "Archive on this device")}
                                TextButton(enabled=!busy,onClick={section="brief"}){Text("Release plan & attachments")}
                                StudioHeading("Episodes",parts.size.toString()+" in this production")
                                if(parts.isEmpty())StudioEmpty(Icons.Outlined.VideoLibrary,"No episodes yet","Add the first episode to upload a source.")
                                parts.forEach{e->
                                    val sent=e.optString("status")=="submitted"
                                    val uploaded=e.optLong("source_bytes",0)>0
                                    StudioPanel{
                                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                            StudioGlyph(Icons.Outlined.PlayCircleOutline)
                                            Column(Modifier.weight(1f)){Text("EPISODE "+e.optInt("number"),style=AddisType.metadata,color=palette.textMuted);Text(e.optString("title"),style=AddisType.subtitle,color=palette.textPrimary)}
                                        }
                                        StudioStatus(productionStage(e,monitored.firstOrNull{it.optString("id")==e.optString("id")}))
                                        if(uploaded)Text(String.format(java.util.Locale.US,"Source · %.1f MiB",e.optLong("source_bytes")/1048576.0),style=AddisType.caption,color=palette.textMuted)
                                        if(!sent&&!uploaded){
                                            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                                TextButton(onClick={editEpisode=e.optString("id");title=e.optString("title");number=e.optInt("number").toString();section="episode"},enabled=!busy){Text("Edit draft")}
                                                TextButton(onClick={deletePath="/episodes/"+e.optString("id")},enabled=!busy){Text("Delete",color=palette.error)}
                                            }
                                            StudioAction("Upload / resume MP4",Icons.Outlined.CloudUpload,!busy&&!queued&&!transferState.running){chooseVideo(e.optString("id"))}
                                            TextButton(onClick={restartTarget=e.optString("id")},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Reset interrupted upload")}
                                        }
                                        if(!sent&&uploaded)StudioAction("Submit for review",Icons.Outlined.FactCheck,!busy){confirm=e.optString("id")}
                                    }
                                }
                                StudioNotice(Icons.Outlined.CloudUpload,"HyperUpload · 512 MiB","Select the same MP4 to resume confirmed parts. Compression runs after owner rights review.")
                            }
                        }
                        "episode"->{
                            StudioHeading(if(editEpisode.isNotBlank())"Edit episode" else "New episode","Set the episode number and title.")
                            StudioPanel{
                                StudioInput("Episode number",number,{number=it.filter(Char::isDigit)},5,icon=Icons.Outlined.FormatListNumbered,enabled=!busy,keyboard=androidx.compose.ui.text.input.KeyboardType.Number)
                                StudioInput("Episode title",title,{title=it},150,icon=Icons.Outlined.Movie,enabled=!busy)
                            }
                            StudioNotice(Icons.Outlined.Info,"Next: source upload","After saving, choose an MP4 from your device.")
                        }
                        "brief"->{
                            projects.firstOrNull{it.optString("id")==project}?.let{film->
                                StudioReleaseBrief(film,episodes.filter{it.optString("project_id")==project}.sortedBy{it.optInt("number")},prefs)
                            }
                        }
                        "preview"->{
                            val selected=projects.firstOrNull{it.optString("id")==project}
                            StudioHeading("Cover & premiere preview","Private 2:3 poster preview. The owner controls the final public artwork.")
                            StudioPanel{
                                if(coverLoading)CircularProgressIndicator(color=red)
                                else if(previewCover!=null)Image(previewCover!!.asImageBitmap(),"Private cover",modifier=Modifier.fillMaxWidth().aspectRatio(2f/3f),contentScale=ContentScale.Crop)
                                else StudioEmpty(Icons.Outlined.Image,"No cover yet","Choose an image to crop and compress automatically.")
                                Text(selected?.optString("title").orEmpty(),style=AddisType.headline,color=palette.textPrimary)
                                Text(selected?.optString("genre").orEmpty(),style=AddisType.caption,color=palette.textMuted)
                                Text(selected?.optString("synopsis").orEmpty(),style=AddisType.description,color=palette.textSecondary)
                                if(selected?.optInt("locked")==0)StudioAction("Choose / replace cover",Icons.Outlined.Image,!busy&&!coverLoading){coverPicker.launch(arrayOf("image/*"))}
                                else StudioNotice(Icons.Outlined.Lock,"Cover locked","Submitted productions require owner-assisted changes.")
                            }
                            if(selected?.optInt("locked")==0)OutlinedButton(onClick={framePicker.launch(arrayOf("video/mp4"))},enabled=!busy&&!coverLoading){Text("Use video frame as cover")}
                            StudioHeading("Publication readiness","Recorded checks are not publication permission.")
                            val rows=monitored.filter{it.optString("project_id")==project}
                            if(rows.isEmpty())StudioEmpty(Icons.Outlined.FactCheck,"Add an episode","Readiness checks appear for your episodes.")
                            rows.forEach{e->StudioPanel{
                                Text(e.optString("title"),style=AddisType.subtitle,color=palette.textPrimary)
                                StudioReadiness("Source uploaded",e.optLong("source_bytes")>0)
                                StudioReadiness("Content approved",e.optString("review_state")=="approved")
                                StudioReadiness("Encoding ready",e.optString("processing_state")=="ready"&&e.optInt("processing_progress")==100)
                                StudioReadiness("Rights valid",e.optInt("rights_valid")==1)
                                StudioReadiness("Catalog episode staged",e.optString("catalog_status")=="published"&&e.optInt("catalog_licensed")==1)
                            }}
                        }
                        "analytics"->key(data){StudioReports(metrics,metricsError)}
                        "community"->key(data){CreatorCommunity(monitored,prefs)}
                        "revenue"->StudioDesk(projects,prefs)
                        "review"->{
                            StudioHeading("Review center","Track submissions and reviewer feedback.")
                            val sent=monitored.filter{it.optString("status")=="submitted"}
                            if(sent.isEmpty())StudioEmpty(Icons.Outlined.FactCheck,"No submissions yet","Submit an uploaded episode when it is ready for review.")
                            sent.forEach{e->StudioPanel{
                                Text("EPISODE "+e.optInt("number"),style=AddisType.metadata,color=palette.textMuted)
                                Text(e.optString("title"),style=AddisType.subtitle,color=palette.textPrimary)
                                StudioStatus(e.optString("review_state").ifBlank{"submitted"})
                                if(!e.isNull("review_note")&&e.optString("review_note").isNotBlank())StudioNotice(Icons.Outlined.Comment,"Reviewer feedback",e.optString("review_note"))
                                if(e.optString("review_state")=="changes_required")StudioAction("Respond to review",Icons.Outlined.Edit,!busy){feedbackEpisode=e.optString("id");feedback=""}
                            }}
                        }
                        "processing"->{
                            StudioHeading("HyperEncode","Server-confirmed media processing.")
                            val jobs=monitored.filter{!it.isNull("processing_state")}
                            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                StudioAccountMetric("Active",jobs.count{it.optString("processing_state") in listOf("queued","processing")},Modifier.weight(1f))
                                StudioAccountMetric("Ready",jobs.count{it.optString("processing_state")=="ready"},Modifier.weight(1f))
                            }
                            if(jobs.isEmpty())StudioEmpty(Icons.Outlined.Memory,"No processing jobs","Approved submissions appear here after processing starts.")
                            jobs.forEach{e->StudioPanel{
                                Text(e.optString("title"),style=AddisType.subtitle,color=palette.textPrimary)
                                StudioStatus(e.optString("processing_state"))
                                val progress=e.optInt("processing_progress").coerceIn(0,100)
                                Row(verticalAlignment=Alignment.CenterVertically){Text("Encoding progress",style=AddisType.caption,color=palette.textMuted,modifier=Modifier.weight(1f));Text("$progress%",style=AddisType.action,color=palette.textPrimary)}
                                LinearProgressIndicator(progress=progress/100f,modifier=Modifier.fillMaxWidth().height(5.dp),color=red,trackColor=palette.elevated)
                            }}
                        }
                        "premieres"->{
                            StudioHeading("Premiere calendar","Plan releases after approval. Times are Addis Ababa time (EAT).")
                            val approved=monitored.filter{it.optString("review_state")=="approved"}.sortedBy{releaseTime(it)}
                            StudioAccountLink(Icons.Outlined.FactCheck,"Review history","Approvals and corrections",!busy){section="review"}
                            if(approved.isEmpty())StudioEmpty(Icons.Outlined.DateRange,"No approved episodes","Approval is required before requesting a premiere.")
                            approved.forEach{e->StudioPanel{
                                Text(e.optString("title"),style=AddisType.subtitle,color=palette.textPrimary)
                                StudioStatus(productionStage(e,e))
                                Text("Episode "+e.optInt("number")+" · "+projects.firstOrNull{it.optString("id")==e.optString("project_id")}?.optString("title").orEmpty(),style=AddisType.caption)
                                if(releaseTime(e)!="~")CalendarReminder(e)
                                if(!e.isNull("requested_at"))StudioNotice(Icons.Outlined.Schedule,"Requested",studioUtcToLocal(e.optString("requested_at")))
                                if(!e.isNull("release_at"))StudioNotice(Icons.Outlined.Movie,"Episode release",studioUtcToLocal(e.optString("release_at"))+" · "+e.optString("release_state"))
                                if(!e.isNull("premiere_at"))StudioNotice(Icons.Outlined.DateRange,"Premiere",studioUtcToLocal(e.optString("premiere_at"))+" · "+e.optString("premiere_state"))
                                if(productionStage(e,e)!="Published")StudioAction("Request a release",Icons.Outlined.DateRange,!busy){requestEpisode=e.optString("id");requestDate=nextReleaseDate()}
                            }}
                        }
                        "activity"->{
                            StudioHeading("Notifications & activity","Private review events and current submission updates.")
                            monitored.filter{it.optString("status")=="submitted"}.forEach{e->StudioPanel{Text(e.optString("title"),style=AddisType.subtitle,color=palette.textPrimary);StudioStatus(e.optString("review_state"));if(!e.isNull("processing_state"))StudioStatus(e.optString("processing_state"));if(!e.isNull("release_at"))Text("Release: "+studioUtcToLocal(e.optString("release_at")),style=AddisType.caption,color=palette.textMuted)}}
                            if(activity.isEmpty())StudioEmpty(Icons.Outlined.History,"You're all caught up","Review events appear here as submissions progress.")
                            activity.forEach{e->StudioPanel{
                                Row(verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                    StudioGlyph(Icons.Outlined.History)
                                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                        Text(e.optString("title"),style=AddisType.subtitle,color=palette.textPrimary)
                                        StudioStatus(e.optString("state"))
                                        if(e.optString("note").isNotBlank())Text(e.optString("note"),style=AddisType.description,color=palette.textSecondary)
                                        Text(e.optString("created_at")+" UTC",style=AddisType.caption,color=palette.textMuted)
                                    }
                                }
                            }}
                        }
                        "account"->{
                            StudioAccountLink(Icons.Outlined.VerifiedUser,"Creator tools","Security, earnings and AI drafts",!busy){section="revenue"}
                            StudioPanel{
                                Text("Customize Studio",style=AddisType.subtitle,color=palette.textPrimary)
                                Row(horizontalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.fillMaxWidth().selectableGroup()){
                                    studioArt.forEachIndexed{i,res->
                                        Surface(Modifier.weight(1f).height(84.dp).selectable(selected=art==i,role=Role.RadioButton,onClick={art=i;prefs.edit().putInt("studio_art",i).apply()}),shape=RoundedCornerShape(12.dp),border=if(art==i)BorderStroke(3.dp,red)else null){
                                            Image(androidx.compose.ui.res.painterResource(res),"Cover "+(i+1),contentScale=ContentScale.Crop,modifier=Modifier.fillMaxSize())
                                        }
                                    }
                                }
                                Row(verticalAlignment=Alignment.CenterVertically){
                                    Text("Compact dashboard",modifier=Modifier.weight(1f),style=AddisType.action,color=palette.textPrimary)
                                    Switch(checked=compactHome,onCheckedChange={compactHome=it;prefs.edit().putBoolean("studio_compact",it).apply()})
                                }
                            }
                            StudioCreatorAccount(data?.optString("displayName").orEmpty(),projects.size,episodes.count{it.optString("status")=="submitted"},monitored.count{it.optString("review_state")=="approved"},busy,{section=it},onClose)
                        }
                        "rights"->{
                            StudioHeading("Rights & licensing","Publication eligibility and distribution requirements.")
                            StudioNotice(Icons.Outlined.VerifiedUser,"Identity is verified","Creator verification is separate from title-specific distribution rights.")
                            StudioPanel{
                                Text("Before publication",style=AddisType.subtitle,color=palette.textPrimary)
                                StudioNotice(Icons.Outlined.Shield,"Title-specific rights","Evidence of distribution authority")
                                StudioNotice(Icons.Outlined.FactCheck,"Content review","Owner approval of the exact submission")
                                StudioNotice(Icons.Outlined.Memory,"Media processing","Verified encoding and release readiness")
                            }
                            val linked=monitored.filter{!it.isNull("series_id")}
                            if(linked.isEmpty())StudioEmpty(Icons.Outlined.Lock,"No linked rights records","Rights are reviewed before a production can go live.")
                            linked.forEach{e->StudioPanel{Text(e.optString("title"),style=AddisType.subtitle,color=palette.textPrimary);StudioStatus(if(e.optInt("rights_valid")==1)"rights valid" else "rights not verified")}}
                            Text("Private submissions are not publicly playable.",style=AddisType.caption,color=palette.textMuted)
                        }
                    }

                }
                }
                if(data!=null&&(section=="new"||section=="episode")){
                    Column(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=8.dp)){
                        if(section=="new")StudioAction(if(editProject)"Save changes" else "Continue to episode",Icons.Outlined.Check,!busy&&title.trim().length>=2&&genre.trim().length>=2&&synopsis.trim().length>=2){
                            focus.clearFocus();if(editProject)act("/projects/"+project,"PATCH",JSONObject().put("title",title).put("genre",genre).put("synopsis",synopsis)){editProject=false;section="project"} else act("/projects","POST",JSONObject().put("id",requestId).put("title",title).put("genre",genre).put("synopsis",synopsis)){project=requestId;requestId=UUID.randomUUID().toString();editEpisode="";number="1";section="episode"}
                        }else StudioAction(if(editEpisode.isNotBlank())"Save changes" else "Save & choose MP4",Icons.Outlined.Check,!busy&&(number.toIntOrNull()?:0) in 1..10000&&title.isNotBlank()){
                            focus.clearFocus();if(editEpisode.isNotBlank())act("/episodes/"+editEpisode,"PATCH",JSONObject().put("number",number.toInt()).put("title",title)){editEpisode="";section="project"} else act("/projects/"+project+"/episodes","POST",JSONObject().put("id",requestId).put("number",number.toInt()).put("title",title)){pendingPicker=requestId;section="project"}
                        }
                    }
                }
                // Separate custom dock: icons and labels have their own measurable row,
                // never depend on Material NavigationBar defaults or a 64dp clipped slot.
                if(!keyboardOpen&&section!="new"&&section!="episode")StudioSignatureDock(section,busy,data!=null){destination->
                    focus.clearFocus()
                    section=destination
                }

            }
        }
    }
    if(deletePath.isNotBlank())AlertDialog(onDismissRequest={deletePath=""},title={Text("Delete private draft?")},text={Text("Only empty productions or unsubmitted episodes without uploaded media can be removed. This cannot be undone.")},confirmButton={TextButton(onClick={val path=deletePath;deletePath="";act(path,"DELETE"){if(path.startsWith("/projects/"))section="content"}}){Text("Delete")}},dismissButton={TextButton(onClick={deletePath=""}){Text("Cancel")}})
    batch?.let{list->
        AlertDialog(onDismissRequest={batch=null},title={Text("Confirm upload order")},text={
            Column(Modifier.verticalScroll(rememberScrollState())){
                Text("Up to 512 MiB per MP4. Files become private drafts and still require submission.")
                repeat(list.length()){i->val item=list.getJSONObject(i);Text("EP "+item.getInt("number")+" · "+item.getString("title"),Modifier.padding(vertical=6.dp))}
            }
        },confirmButton={TextButton(onClick={repeat(list.length()){retain(Uri.parse(list.getJSONObject(it).getString("uri")))};startQueue(list);batch=null}){Text("Start uploads")}},dismissButton={TextButton(onClick={batch=null}){Text("Cancel")}})
    }
    if(requestEpisode.isNotBlank())AlertDialog(onDismissRequest={requestEpisode=""},title={Text("Request premiere · EAT")},text={ReleasePicker(requestDate){requestDate=it}},confirmButton={TextButton(onClick={val id=requestEpisode;val utc=studioLocalToUtc(requestDate);if(utc!=null){requestEpisode="";act("/command/"+id+"/premiere","POST",JSONObject().put("releaseAt",utc))}},enabled=validRelease(requestDate)){Text("Send request")}},dismissButton={TextButton(onClick={requestEpisode=""}){Text("Cancel")}})
    if(feedbackEpisode.isNotBlank())AlertDialog(onDismissRequest={feedbackEpisode=""},title={Text("Respond to requested changes")},text={Column{Text("Explain corrections. If a new video is required, coordinate a new draft with the reviewer.");OutlinedTextField(feedback,{feedback=it.take(1000)},label={Text("Correction notes")})}},confirmButton={TextButton(onClick={val id=feedbackEpisode;feedbackEpisode="";act("/command/"+id+"/resubmit","POST",JSONObject().put("note",feedback))},enabled=feedback.trim().length>=5){Text("Resubmit for review")}},dismissButton={TextButton(onClick={feedbackEpisode=""}){Text("Cancel")}})
    if(restartTarget.isNotBlank())AlertDialog(onDismissRequest={restartTarget=""},title={Text("Reset upload?")},text={Text("This discards confirmed parts of an interrupted upload. It will not delete a completed episode.")},confirmButton={TextButton(onClick={val id=restartTarget;restartTarget="";act("/episodes/"+id+"/upload?action=abort","DELETE")}){Text("Reset")}},dismissButton={TextButton(onClick={restartTarget=""}){Text("Cancel")}})
    if(confirm.isNotBlank())AlertDialog(onDismissRequest={confirm=""},title={Text("Confirm production rights")},text={Text("I own or am authorized to submit this episode for review. Submission does not publish it or grant distribution rights.")},confirmButton={TextButton(onClick={val id=confirm;confirm="";act("/episodes/"+id+"/submit","POST",JSONObject().put("rightsConfirmed",true))}){Text("Confirm & submit")}},dismissButton={TextButton(onClick={confirm=""}){Text("Cancel")}})
}
@Composable private fun StudioSignatureDock(section:String,busy:Boolean,hasData:Boolean,onNavigate:(String)->Unit){
    val p=AddisColors.current
    val selectedColor=if(p.isDark)Color(0xFFFFA6AD)else Color(0xFFC91D2B)
    val destinations=listOf(
        Triple("home","Studio",Icons.Outlined.Home),
        Triple("content","Films",Icons.Outlined.Movie),
        Triple("upload","Upload",Icons.Outlined.Add),
        Triple("analytics","Insights",Icons.Outlined.BarChart),
        Triple("community","Audience",Icons.Outlined.Forum)
    )
    val active=when(section){
        "new","project","episode","preview","brief","readiness","review","rights"->"content"
        "activity","revenue","processing","premieres","account"->"home"
        else->section
    }
    val compact=LocalDensity.current.fontScale>1.12f || androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp<315
    Surface(
        modifier=Modifier.fillMaxWidth(),color=p.navigation
    ){
        Row(Modifier.fillMaxWidth().padding(horizontal=3.dp,vertical=6.dp).selectableGroup(),
            verticalAlignment=Alignment.CenterVertically){
            destinations.forEach{(key,label,icon)->
                val selected=key==active
                val enabled=!busy&&(key=="home"||hasData)
                val tint=if(selected)selectedColor else p.textPrimary
                Column(
                    Modifier.weight(1f).heightIn(min=if(compact)50.dp else 62.dp)
                        .selectable(selected=selected,enabled=enabled,role=Role.Tab,onClick={onNavigate(key)})
                        .padding(horizontal=2.dp,vertical=5.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,
                    verticalArrangement=Arrangement.spacedBy(3.dp,Alignment.CenterVertically)
                ){
                    Box(Modifier.size(width=42.dp,height=30.dp).background(if(key=="upload")Color(0xFFFF174F) else if(selected)selectedColor.copy(alpha=.13f)else Color.Transparent,RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){
                        Icon(icon,contentDescription=if(compact)label else null,tint=if(key=="upload")Color.White else if(enabled)tint else p.textMuted,modifier=Modifier.size(24.dp))
                    }
                    if(!compact)Text(label,fontSize=11.sp,letterSpacing=0.sp,style=AddisType.caption,color=if(selected)tint else p.textMuted,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
}
@Composable private fun StudioCreatorAccount(name:String,productions:Int,submissions:Int,approved:Int,busy:Boolean,onNavigate:(String)->Unit,onClose:()->Unit){
    val p=AddisColors.current
    val red=Color(0xFFFF174F)
    val initials=name.trim().split(Regex("\\s+")).filter{it.isNotEmpty()}.take(2).map{it.first().uppercaseChar()}.joinToString("").ifBlank{"C"}
    Text("Creator account",style=AddisType.headline,color=p.textPrimary)
    Surface(shape=RoundedCornerShape(22.dp),color=Color(0xFF232933),modifier=Modifier.fillMaxWidth()){
        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF202630),Color(0xFF36252D),Color(0xFF5C2632)))).padding(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                Box(Modifier.size(56.dp).background(Color.White.copy(alpha=.12f),CircleShape),contentAlignment=Alignment.Center){
                    Text(initials,style=AddisType.title,color=Color.White)
                }
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Text(name.ifBlank{"Creator"},style=AddisType.subtitle,color=Color(0xFFFFF6F4),maxLines=2,overflow=TextOverflow.Ellipsis)
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                        Icon(Icons.Outlined.VerifiedUser,null,tint=Color(0xFFA5E0B5),modifier=Modifier.size(16.dp))
                        Text("Verified creator",style=AddisType.caption,color=Color(0xFFA5E0B5))
                    }
                }
            }
            HorizontalDivider(color=Color.White.copy(alpha=.15f))
            Text("Your private production workspace",style=AddisType.caption,color=Color(0xFFF1D4D8))
        }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        StudioAccountMetric("Films",productions,Modifier.weight(1f))
        StudioAccountMetric("Sent",submissions,Modifier.weight(1f))
        StudioAccountMetric("Approved",approved,Modifier.weight(1f))
    }
    Text("Workspace",style=AddisType.subtitle,color=p.textPrimary)
    Surface(shape=RoundedCornerShape(18.dp),color=p.surface,modifier=Modifier.fillMaxWidth(),border=BorderStroke(1.dp,p.border.copy(alpha=.15f))){
        Column{
            StudioAccountLink(Icons.Outlined.Movie,"My productions","Manage your private drafts",!busy){onNavigate("content")}
            HorizontalDivider(Modifier.padding(horizontal=14.dp),color=p.border.copy(alpha=.16f))
            StudioAccountLink(Icons.Outlined.FactCheck,"Review history","Track submitted episodes",!busy){onNavigate("review")}
            HorizontalDivider(Modifier.padding(horizontal=14.dp),color=p.border.copy(alpha=.16f))
            StudioAccountLink(Icons.Outlined.VerifiedUser,"Rights & licensing","Publication eligibility",!busy){onNavigate("rights")}
            HorizontalDivider(Modifier.padding(horizontal=14.dp),color=p.border.copy(alpha=.16f))
            StudioAccountLink(Icons.Outlined.History,"Activity","Review events and updates",!busy){onNavigate("activity")}
        }
    }
    Text("Switch experience",style=AddisType.subtitle,color=p.textPrimary)
    Surface(onClick=onClose,enabled=!busy,shape=RoundedCornerShape(16.dp),color=p.surface,modifier=Modifier.fillMaxWidth(),border=BorderStroke(1.dp,red.copy(alpha=.35f))){
        Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Icon(Icons.Outlined.PlayCircleOutline,null,tint=if(p.isDark)Color(0xFFFF8790)else red)
            Column(Modifier.weight(1f)){Text("Switch to viewer mode",style=AddisType.action,color=p.textPrimary);Text("Return to your personal cinema",style=AddisType.caption,color=p.textMuted)}
            Icon(Icons.Outlined.ArrowForward,null,tint=p.textMuted,modifier=Modifier.size(20.dp))
        }
    }
    Text("Creator verification is separate from title-specific distribution rights.",style=AddisType.caption,color=p.textMuted)
}
@Composable private fun StudioAccountMetric(label:String,count:Int,modifier:Modifier){
    val p=AddisColors.current
    Surface(modifier=modifier,shape=RoundedCornerShape(14.dp),color=p.surface){
        Column(Modifier.padding(horizontal=10.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Text(count.toString(),style=AddisType.statistics,color=p.textPrimary)
            Text(label,style=AddisType.caption,color=p.textMuted)
        }
    }
}
@Composable private fun StudioAccountLink(icon:androidx.compose.ui.graphics.vector.ImageVector,label:String,detail:String,enabled:Boolean,onClick:()->Unit){
    val p=AddisColors.current
    Surface(onClick=onClick,enabled=enabled,color=Color.Transparent,modifier=Modifier.fillMaxWidth()){
        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Box(Modifier.size(36.dp).background(p.elevated,RoundedCornerShape(10.dp)),contentAlignment=Alignment.Center){
                Icon(icon,null,tint=p.accent,modifier=Modifier.size(21.dp))
            }
            Column(Modifier.weight(1f)){Text(label,style=AddisType.action,color=p.textPrimary);Text(detail,style=AddisType.caption,color=p.textMuted)}
            Icon(Icons.Outlined.ChevronRight,null,tint=p.textMuted,modifier=Modifier.size(18.dp))
        }
    }
}
@Composable private fun StudioHeading(title:String,detail:String){
    val p=AddisColors.current
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)){Text(title,style=AddisType.headline,color=p.textPrimary);Text(detail,style=AddisType.description,color=p.textSecondary)}
}
@Composable private fun StudioGlyph(icon:androidx.compose.ui.graphics.vector.ImageVector){
    val p=AddisColors.current
    val red=if(p.isDark)Color(0xFFFFA6AD)else Color(0xFFC91D2B)
    Box(Modifier.size(42.dp).background(red.copy(alpha=.10f),RoundedCornerShape(13.dp)),contentAlignment=Alignment.Center){Icon(icon,null,tint=red,modifier=Modifier.size(23.dp))}
}
@Composable private fun StudioPanel(content:@Composable ColumnScope.()->Unit){
    val p=AddisColors.current
    Surface(shape=RoundedCornerShape(18.dp),color=p.surface,modifier=Modifier.fillMaxWidth(),border=BorderStroke(1.dp,p.border.copy(alpha=.15f))){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
    }
}
@Composable private fun StudioAction(label:String,icon:androidx.compose.ui.graphics.vector.ImageVector,enabled:Boolean,onClick:()->Unit){
    Button(onClick=onClick,enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(13.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFC91D2B),contentColor=Color.White)){
        Icon(icon,null,modifier=Modifier.size(19.dp));Spacer(Modifier.width(8.dp));Text(label,style=AddisType.action)
    }
}
@Composable private fun StudioNotice(icon:androidx.compose.ui.graphics.vector.ImageVector,title:String,detail:String){
    val p=AddisColors.current
    Surface(shape=RoundedCornerShape(13.dp),color=p.elevated,modifier=Modifier.fillMaxWidth()){
        Row(Modifier.padding(11.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.Top){
            Icon(icon,null,tint=p.accent,modifier=Modifier.size(20.dp))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){Text(title,style=AddisType.action,color=p.textPrimary);Text(detail,style=AddisType.caption,color=p.textSecondary)}
        }
    }
}
@Composable private fun StudioEmpty(icon:androidx.compose.ui.graphics.vector.ImageVector,title:String,detail:String){
    val p=AddisColors.current
    StudioPanel{
        Column(Modifier.fillMaxWidth().padding(vertical=12.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(9.dp)){
            StudioGlyph(icon)
            Text(title,style=AddisType.subtitle,color=p.textPrimary,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
            Text(detail,style=AddisType.description,color=p.textMuted,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
@Composable private fun StudioStatus(raw:String){
    val p=AddisColors.current
    val state=raw.replace('_',' ').lowercase().ifBlank{"unknown"}
    val tone=when(state){"published","scheduled","approved","ready","rights valid","source uploaded"->p.success;"rejected","failed","rights not verified"->p.error;"submitted","under review","changes required","queued","processing"->p.warning;else->p.textSecondary}
    Surface(shape=RoundedCornerShape(8.dp),color=tone.copy(alpha=.10f)){
        Text(state.replaceFirstChar{it.uppercaseChar()},style=AddisType.metadata,color=tone,modifier=Modifier.padding(horizontal=9.dp,vertical=4.dp))
    }
}

@Composable private fun StudioProject(project:JSONObject,enabled:Boolean,onClick:()->Unit){
    val p=AddisColors.current
    Surface(onClick=onClick,enabled=enabled,color=p.surface,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth(),border=BorderStroke(1.dp,p.border.copy(alpha=.15f))){
        Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            StudioGlyph(Icons.Outlined.Movie)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){Text(project.optString("title"),style=AddisType.subtitle,color=p.textPrimary,maxLines=2,overflow=TextOverflow.Ellipsis);Text(project.optString("genre"),style=AddisType.caption,color=p.textMuted);StudioStatus(if(project.optInt("locked")==1)"submitted" else "private draft")}
            Icon(Icons.Outlined.ChevronRight,null,tint=p.textMuted)
        }
    }
}
@Composable private fun StudioInput(label:String,value:String,change:(String)->Unit,max:Int,single:Boolean=true,icon:androidx.compose.ui.graphics.vector.ImageVector=Icons.Outlined.Edit,enabled:Boolean=true,keyboard:androidx.compose.ui.text.input.KeyboardType=androidx.compose.ui.text.input.KeyboardType.Text){
    val p=AddisColors.current
    val red=if(p.isDark)Color(0xFFFFA6AD)else Color(0xFFC91D2B)
    OutlinedTextField(value,{if(it.length<=max)change(it)},label={Text(label)},leadingIcon={Icon(icon,null,tint=p.textMuted,modifier=Modifier.size(20.dp))},singleLine=single,minLines=if(single)1 else 3,maxLines=if(single)1 else 6,enabled=enabled,textStyle=AddisType.description,visualTransformation=if(keyboard==androidx.compose.ui.text.input.KeyboardType.NumberPassword)androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=keyboard),modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(13.dp),colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=red,focusedLabelColor=red,unfocusedBorderColor=p.border.copy(alpha=.5f),focusedTextColor=p.textPrimary,unfocusedTextColor=p.textPrimary))
}

private fun studioDecodeCover(value:String):android.graphics.Bitmap?=runCatching{
    val bytes=android.util.Base64.decode(value,android.util.Base64.DEFAULT)
    val bounds=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
    android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
    if(bounds.outWidth !in 1..1200||bounds.outHeight !in 1..1800)null
    else android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size)
}.getOrNull()
private fun studioCoverJpeg(context:Context,uri:Uri):String{
    val bounds=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
    context.contentResolver.openInputStream(uri)?.use{android.graphics.BitmapFactory.decodeStream(it,null,bounds)}
    require(bounds.outWidth>0&&bounds.outHeight>0){"Unsupported image."}
    var sample=1
    while(maxOf(bounds.outWidth,bounds.outHeight)/sample>1800)sample*=2
    val source=context.contentResolver.openInputStream(uri)?.use{android.graphics.BitmapFactory.decodeStream(it,null,android.graphics.BitmapFactory.Options().apply{inSampleSize=sample})}?:error("Unable to decode image.")
    return compressStudioCover(source)
}
private fun compressStudioCover(source:android.graphics.Bitmap):String{
    val output=android.graphics.Bitmap.createBitmap(480,720,android.graphics.Bitmap.Config.ARGB_8888)
    try{
        val cropW=minOf(source.width,(source.height*2/3).coerceAtLeast(1))
        val cropH=minOf(source.height,(cropW*3/2).coerceAtLeast(1))
        val left=(source.width-cropW)/2;val top=(source.height-cropH)/2
        val canvas=android.graphics.Canvas(output);canvas.drawColor(android.graphics.Color.BLACK)
        canvas.drawBitmap(source,android.graphics.Rect(left,top,left+cropW,top+cropH),android.graphics.Rect(0,0,480,720),android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        val buffer=java.io.ByteArrayOutputStream()
        for(q in listOf(86,76,65,50,35)){buffer.reset();output.compress(android.graphics.Bitmap.CompressFormat.JPEG,q,buffer);if(buffer.size()<=163840)return android.util.Base64.encodeToString(buffer.toByteArray(),android.util.Base64.NO_WRAP)}
        error("Image could not be compressed.")
    }finally{source.recycle();output.recycle()}
}
@Composable private fun StudioReadiness(label:String,ready:Boolean){
    val p=AddisColors.current
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Icon(if(ready)Icons.Outlined.CheckCircle else Icons.Outlined.HourglassEmpty,null,tint=if(ready)p.success else p.warning,modifier=Modifier.size(19.dp))
        Text(label,style=AddisType.description,color=p.textPrimary,modifier=Modifier.weight(1f))
        Text(if(ready)"Ready" else "Pending",style=AddisType.caption,color=p.textMuted)
    }
}

private val studioArt=listOf(R.drawable.addis_dusk,R.drawable.welcome_3,R.drawable.welcome_5)

@Composable internal fun StudioBanner(title:String,eyebrow:String,art:Int,close:(()->Unit)?=null,action:(()->Unit)?=null,enabled:Boolean=true,artwork:android.graphics.Bitmap?=null){
    val reduced=AddisMotion.isReduced()
    val reveal=remember(art){androidx.compose.animation.core.Animatable(if(reduced)1f else 0f)}
    LaunchedEffect(art){reveal.animateTo(1f,androidx.compose.animation.core.tween(if(reduced)0 else 440))}
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(if(close==null)22.dp else 0.dp)).background(Color(0xFF15141C))){
        Image(androidx.compose.ui.res.painterResource(studioArt[art]),null,Modifier.matchParentSize().graphicsLayer{
            scaleX=1f+.035f*(1f-reveal.value);scaleY=scaleX
        },alignment=androidx.compose.ui.BiasAlignment(0f,-.55f),contentScale=ContentScale.Crop)
        if(artwork!=null)Image(artwork.asImageBitmap(),null,Modifier.matchParentSize(),contentScale=ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x22000000),Color(0x3312101A),Color(0xFA100D15)))))
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            if(close!=null)IconButton(onClick=close,modifier=Modifier.background(Color.Black.copy(alpha=.42f),CircleShape)){Icon(Icons.Outlined.ArrowBack,"Back",tint=Color.White)}
            Spacer(Modifier.height(if(close!=null)68.dp else 48.dp))
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
                if(action!=null)Icon(Icons.Outlined.Verified,null,tint=Color(0xFF93EDCF),modifier=Modifier.size(17.dp)) else OriginRibbon(Modifier.size(22.dp),1f)
                Text(eyebrow,fontSize=11.sp,letterSpacing=1.4.sp,fontWeight=FontWeight.Bold,color=Color.White)
            }
            Text(title,fontFamily=cinemaFamily(title),style=AddisScript.titleStyle(title,AddisType.headline),fontWeight=FontWeight.ExtraBold,fontSize=30.sp,lineHeight=36.sp,letterSpacing=(-.6).sp,color=Color.White)
            if(action!=null)StudioAction("Upload movie",Icons.Outlined.CloudUpload,enabled,action)
        }
    }
}

@Composable private fun StudioProgress(episodes:List<JSONObject>,enabled:Boolean,onOpen:(String)->Unit){
    val p=AddisColors.current
    val submitted=episodes.count{it.optString("status")=="submitted"}
    val uploaded=episodes.count{it.optString("status")=="draft"&&it.optLong("source_bytes")>0}
    val drafts=episodes.size-submitted-uploaded
    val counts=listOf(drafts,uploaded,submitted)
    val tones=listOf(Color(0xFFFF6473),Color(0xFFFFBE65),Color(0xFF41CDA4))
    StudioPanel{
        Text("Episode progress",style=AddisType.subtitle,color=p.textPrimary)
        Row(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(p.elevated),horizontalArrangement=Arrangement.spacedBy(3.dp)){
            counts.forEachIndexed{i,n->if(n>0)Box(Modifier.weight(n.toFloat()).fillMaxHeight().background(tones[i]))}
        }
        listOf("Awaiting video","Ready for review","Submitted").forEachIndexed{i,label->
            Row(Modifier.fillMaxWidth().clickable(enabled=enabled){onOpen(if(i==2)"review" else "content")}.heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Box(Modifier.size(9.dp).background(tones[i],CircleShape))
                Text(label,style=AddisType.description,color=p.textSecondary,modifier=Modifier.weight(1f))
                Text(counts[i].toString(),style=AddisType.subtitle,color=p.textPrimary)
                Icon(Icons.Outlined.ChevronRight,null,tint=p.textMuted,modifier=Modifier.size(17.dp))
            }
        }
    }
}

@Composable private fun StudioChips(items:List<String>,selected:String,onPick:(String)->Unit){
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        items.forEach{label->FilterChip(selected==label,{onPick(label)},{Text(label)})}
    }
}
private fun releaseTime(e:JSONObject):String{
    val dates=listOf("premiere_at","release_at").mapNotNull{k->if(e.isNull(k))null else e.optString(k)}
    return dates.maxOrNull()?:if(e.isNull("requested_at"))"~" else e.optString("requested_at")
}
private fun releaseMillis(raw:String):Long?=runCatching{
    studioDateFormat("yyyy-MM-dd'T'HH:mm:ss","UTC").parse(raw.replace(' ','T'))?.time
}.getOrNull()
private fun productionStage(e:JSONObject,m:JSONObject?):String{
    if(e.optString("status")=="draft")return if(e.optLong("source_bytes")>0)"Uploaded" else "Draft"
    if(m==null)return "In review"
    return when(m.optString("review_state")){
        "changes_required"->"Changes"
        "rejected"->"Rejected"
        "approved"->when{
            m.optString("processing_state") in listOf("queued","processing","running")->"Processing"
            listOf("premiere_state","release_state").any{m.optString(it) in listOf("paused","canceled")}->"Approved"
            listOf("premiere_at","release_at").any{(releaseMillis(m.optString(it))?:0L)>System.currentTimeMillis()}->"Scheduled"
            m.optString("catalog_status")=="published"&&m.optString("series_status")=="published"&&m.optInt("catalog_licensed")==1&&m.optInt("series_licensed")==1&&m.optInt("rights_valid")==1->"Published"
            else->"Approved"
        }
        else->"In review"
    }
}
@Composable private fun StudioOverview(metrics:JSONObject?,records:List<JSONObject>,episodes:List<JSONObject>,go:(String)->Unit){
    val p=AddisColors.current
    val rows=metrics?.let{studioRows(it,"episodes")}
    val tracked=rows?.sumOf{it.optInt("tracked_viewers")}?:0
    val completed=rows?.sumOf{it.optInt("completed_viewers")}?:0
    val percent=if(tracked==0)0 else (completed*100L/tracked).toInt()
    val ratio by androidx.compose.animation.core.animateFloatAsState(percent/100f,androidx.compose.animation.core.tween(if(AddisMotion.isReduced())0 else 540),label="Completion")
    Row(Modifier.fillMaxWidth().padding(vertical=6.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        listOf("Drafts" to episodes.count{it.optString("status")=="draft"},"In review" to records.count{productionStage(it,it)=="In review"},"Live" to records.count{productionStage(it,it)=="Published"}).forEachIndexed{i,(label,n)->
            Column(Modifier.weight(1f).clickable{go(if(i==1)"review" else "content")}.padding(6.dp)){
                Text(n.toString(),fontFamily=CinemaLatin,fontSize=26.sp,fontWeight=FontWeight.ExtraBold,color=p.textPrimary)
                Text(label,style=AddisType.caption,color=p.textSecondary)
            }
        }
    }
    if(rows!=null&&rows.isNotEmpty()){
        val shape=RoundedCornerShape(22.dp)
        Column(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(Color(0xFF36172B),Color(0xFF141622)))).clickable{go("analytics")}.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Text("Episode completion",Modifier.weight(1f),color=Color.White,style=AddisType.subtitle)
                Text(if(tracked==0)"—" else "$percent%",color=Color(0xFFFF8AAB),fontFamily=CinemaLatin,fontWeight=FontWeight.Bold,fontSize=23.sp)
            }
            Box(Modifier.fillMaxWidth().height(6.dp).background(Color.White.copy(alpha=.13f),CircleShape)){
                Box(Modifier.fillMaxWidth(ratio.coerceIn(0f,1f)).fillMaxHeight().background(Color(0xFFFF396F),CircleShape))
            }
            Text("$completed of $tracked signed-in episode records",style=AddisType.caption,color=Color(0xFFE5CDD9))
            Text(rows.sumOf{it.optInt("likes")}.toString()+" likes   ·   "+rows.sumOf{it.optInt("comments")}+" comments    ›",color=Color.White,style=AddisType.action)
        }
    }
}
@Composable private fun StudioReports(metrics:JSONObject?,failed:Boolean){
    val c=LocalContext.current
    val p=AddisColors.current
    var period by remember{mutableStateOf("7 days")}
    var sort by remember{mutableStateOf("Viewers")}
    var report by remember{mutableStateOf<JSONObject?>(null)}
    var error by remember{mutableStateOf(false)}
    var selected by remember(period){mutableIntStateOf(-1)}
    val days=when(period){"Today"->1;"7 days"->7;else->30}
    LaunchedEffect(period){
        report=null;error=false
        try{report=studioRequest(c,"/insights?days=$days")}catch(e:CancellationException){throw e}catch(_:Exception){error=true}
    }
    StudioHeading("Audience insights","Signed-in progress by last recorded activity · Addis Ababa time")
    StudioChips(listOf("Today","7 days","30 days"),period){period=it}
    if(error)StudioNotice(Icons.Outlined.CloudOff,"Period unavailable","Refresh to try again. All-time totals appear below.")
    else if(report==null)LinearProgressIndicator(Modifier.fillMaxWidth())
    report?.let{j->
        val now=studioRows(j,"current").associateBy{it.optString("id")}
        val previous=studioRows(j,"previous").associateBy{it.optString("id")}
        val n=now["unique"]?.optInt("tracked")?:0
        val delta=n-(previous["unique"]?.optInt("tracked")?:0)
        StudioPanel{
            Text("$n unique viewers",style=AddisType.headline,color=p.textPrimary)
            Text((if(delta>0)"+" else "")+"$delta versus the same interval one period earlier",style=AddisType.caption,color=p.textSecondary)
            val format=studioDateFormat("yyyy-MM-dd","Africa/Addis_Ababa")
            val points=List(days){i->
                val date=format.format(java.util.Date((j.optLong("start")+86400L*i)*1000))
                date to (now["day-"+date]?.optInt("tracked")?:0)
            }
            val peak=(points.maxOfOrNull{it.second}?:0).coerceAtLeast(1)
            val active=if(selected in points.indices)selected else days-1
            Row(Modifier.fillMaxWidth().height(92.dp),verticalAlignment=Alignment.Bottom){
                points.forEachIndexed{i,point->
                    Box(Modifier.weight(1f).fillMaxHeight().clickable{selected=i}.padding(horizontal=1.dp),contentAlignment=Alignment.BottomCenter){
                        Box(Modifier.widthIn(max=34.dp).fillMaxWidth().fillMaxHeight((point.second.toFloat()/peak).coerceAtLeast(.035f)).background(if(i==active)Color(0xFFFF174F)else Color(0xFFB55176),RoundedCornerShape(5.dp)))
                    }
                }
            }
            Text(points[active].first+"   ·   "+points[active].second+" viewers",style=AddisType.caption,color=p.textSecondary)
            Text((now["likes"]?.optInt("tracked")?:0).toString()+" likes   ·   "+(now["comments"]?.optInt("tracked")?:0)+" comments",style=AddisType.action)
        }
    }
    report?.let{WatchReport(it,metrics)}
    StudioHeading("Episode rankings","All-time linked episodes · completed and tracked progress")
    StudioChips(listOf("Viewers","Completion","Likes","Comments"),sort){sort=it}
    if(failed)StudioNotice(Icons.Outlined.Info,"Episode data unavailable","Refresh to retry.")
    else if(metrics==null)LinearProgressIndicator(Modifier.fillMaxWidth())
    else{
        fun percent(e:JSONObject)=100L*e.optInt("completed_viewers")/e.optInt("tracked_viewers").coerceAtLeast(1)
        val rows=studioRows(metrics,"episodes").sortedByDescending{e->when(sort){
            "Completion"->percent(e);"Likes"->e.optLong("likes");"Comments"->e.optLong("comments");else->e.optLong("tracked_viewers")
        }}
        if(rows.isEmpty())StudioEmpty(Icons.Outlined.BarChart,"No published episodes","Publish a linked episode to see its performance.")
        var limit by remember{mutableIntStateOf(12)}
        rows.take(limit).forEachIndexed{i,e->
            StudioPanel{
                Text((i+1).toString()+"   "+e.optString("title"),style=AddisType.subtitle,color=p.textPrimary)
                val count=e.optInt("tracked_viewers")
                Text(if(count==0)"No recorded progress" else "${percent(e)}% finished · ${e.optInt("completed_viewers")} of $count",style=AddisType.action)
                LinearProgressIndicator(progress=percent(e)/100f,modifier=Modifier.fillMaxWidth(),color=Color(0xFFFF174F))
                Text("${e.optInt("likes")} likes   ·   ${e.optInt("comments")} comments",style=AddisType.caption,color=p.textSecondary)
            }
        }
        if(rows.size>limit)TextButton(onClick={limit+=12}){Text("Show more")}
    }
}
private fun nextReleaseDate():String=studioDateFormat("yyyy-MM-dd HH:mm","Africa/Addis_Ababa").format(java.util.Date(System.currentTimeMillis()+86400000))
private fun validRelease(value:String):Boolean{
    val millis=releaseMillis(studioLocalToUtc(value)?:return false)?:return false
    return millis-System.currentTimeMillis() in 300001L..63072000000L
}
@Composable private fun ReleasePicker(value:String,onChange:(String)->Unit){
    val c=LocalContext.current
    val zone=java.util.TimeZone.getTimeZone("Africa/Addis_Ababa")
    val cal=java.util.Calendar.getInstance(zone)
    val fmt=studioDateFormat("yyyy-MM-dd HH:mm",zone.id)
    cal.time=fmt.parse(value)?:java.util.Date()
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text("Choose an Addis Ababa time. The owner must confirm the release.")
        OutlinedButton(onClick={
            android.app.DatePickerDialog(c,{_,y,m,d->cal.set(y,m,d);onChange(fmt.format(cal.time))},cal.get(1),cal.get(2),cal.get(5)).show()
        }){Text(value.take(10))}
        OutlinedButton(onClick={
            android.app.TimePickerDialog(c,{_,h,m->cal.set(11,h);cal.set(12,m);onChange(fmt.format(cal.time))},cal.get(11),cal.get(12),true).show()
        }){Text(value.takeLast(5)+" EAT")}
        if(!validRelease(value))Text("Choose a time at least five minutes ahead and within two years.")
    }
}
@Composable private fun CalendarReminder(e:JSONObject){
    val c=LocalContext.current
    val start=releaseMillis(releaseTime(e))?:return
    if(start<=System.currentTimeMillis()||productionStage(e,e)!="Scheduled")return
    TextButton(onClick={
        val intent=android.content.Intent(android.content.Intent.ACTION_INSERT,android.provider.CalendarContract.Events.CONTENT_URI)
            .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME,start)
            .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME,start+3600000)
            .putExtra(android.provider.CalendarContract.Events.TITLE,e.optString("title")+" · AddisReel")
        runCatching{c.startActivity(intent)}.onFailure{android.widget.Toast.makeText(c,"No calendar app available",android.widget.Toast.LENGTH_SHORT).show()}
    }){Text("Add to calendar")}
}

@Composable private fun CreatorCommunity(monitored:List<JSONObject>,prefs:android.content.SharedPreferences){
    val c=LocalContext.current
    val palette=AddisColors.current
    val scope=rememberCoroutineScope()
    val available=monitored.filter{productionStage(it,it)=="Published"&&it.optString("series_id").matches(Regex("[a-z0-9-]{1,64}"))&&it.optInt("episode_number")>0}
    StudioHeading("Community","Reply as your public profile. Post a question, then choose Make poll on your post.")
    if(available.isEmpty()){
        StudioEmpty(Icons.Outlined.Forum,"No live discussions","Your linked, released episodes with active rights appear here.")
        return
    }
    var chosen by remember{mutableStateOf("")}
    var expanded by remember{mutableStateOf(false)}
    val episode=available.firstOrNull{it.optString("id")==chosen}?:available.first()
    val path="/social/"+episode.getString("series_id")+"/"+episode.getInt("episode_number")+"/comments"
    var working by remember{mutableStateOf(false)}
    Box{
        OutlinedButton(onClick={expanded=true},enabled=!working,modifier=Modifier.fillMaxWidth()){
            Text("EP "+episode.optInt("number")+"  ·  "+episode.optString("title"),Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
            Icon(Icons.Outlined.ArrowDropDown,null)
        }
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}){
            available.forEach{e->DropdownMenuItem(text={Text("EP "+e.optInt("number")+" · "+e.optString("title"))},onClick={chosen=e.optString("id");expanded=false})}
        }
    }
    key(path){
        var operation by remember{mutableStateOf<JSONObject?>(null)}
        var publish by remember{mutableStateOf<JSONObject?>(null)}
        StudioAudienceCard(episode.getString("series_id"),episode.getInt("episode_number"),true,operation){operation=null}
        publish?.let{op->
            AlertDialog(onDismissRequest={publish=null},title={Text(if(op.getString("action")=="pin")"Highlight this comment?" else "Use this post as a yes/no poll?")},
                text={Text("This replaces the current selection for this episode on the movie details screen.")},
                confirmButton={TextButton(onClick={operation=op;publish=null}){Text("Confirm")}},
                dismissButton={TextButton(onClick={publish=null}){Text("Cancel")}})
        }
        var sort by remember{mutableStateOf("Latest")}
        var query by remember{mutableStateOf("")}
        var offset by remember{mutableIntStateOf(0)}
        var revision by remember{mutableIntStateOf(0)}
        var result by remember{mutableStateOf<JSONObject?>(null)}
        var error by remember{mutableStateOf("")}
        var reply by remember{mutableStateOf<JSONObject?>(null)}
        var reporting by remember{mutableStateOf(false)}
        var text by remember{mutableStateOf("")}
        var id by remember{mutableStateOf(UUID.randomUUID().toString())}
        val pinsKey="studio_private_pins_"+episode.optString("id")
        var hideWords by remember{mutableStateOf(prefs.getString("studio_muted_terms","").orEmpty())}
        var filters by remember{mutableStateOf(false)}
        var pins by remember{mutableStateOf(prefs.getStringSet(pinsKey,emptySet()).orEmpty().toSet())}
        val inboxPath=path.removeSuffix("/comments").replaceFirst("/social/","/audience/")
        var blocked by remember{mutableStateOf(emptySet<String>())}
        fun blockAuthor(id:String,active:Boolean){
            if(working)return
            working=true
            scope.launch{
                try{
                    studioRequest(c,inboxPath,"POST",JSONObject().put("action","block").put("active",active).put("id",id))
                    revision++
                }catch(e:CancellationException){throw e}catch(_:Exception){error="Could not change this inbox block. Try again."}
                finally{working=false}
            }
        }
        LaunchedEffect(offset,sort,revision){
            result=null;error=""
            try{
                val page=studioRequest(c,path+"?offset=$offset&sort="+if(sort=="Top")"top" else "latest")
                val ids=studioRows(page,"comments").map{it.getString("id")}
                val hidden=if(ids.isEmpty())null else studioRequest(c,inboxPath,"POST",JSONObject().put("action","inbox").put("ids",JSONArray(ids))).optJSONArray("blocked")
                blocked=if(hidden==null)emptySet() else (0 until hidden.length()).map{hidden.getString(it)}.toSet()
                result=page
            }
            catch(e:CancellationException){throw e}catch(_:Exception){error="Could not load this discussion. Refresh to retry."}
        }
        fun post(suffix:String,method:String,body:JSONObject){
            if(working)return
            working=true;error=""
            scope.launch{
                try{
                    studioRequest(c,path+suffix,method,body)
                    if(suffix.isEmpty()){offset=0;sort="Latest"}
                    reply=null;text="";id=UUID.randomUUID().toString();revision++
                }catch(e:CancellationException){throw e}catch(e:Exception){error=e.message?:"Action failed. Retry."}
                finally{working=false}
            }
        }
        StudioChips(listOf("Latest","Top"),sort){if(!working){offset=0;sort=it}}
        StudioInput("Search this page",query,{query=it},80,icon=Icons.Outlined.Search)
        TextButton(onClick={filters=!filters}){Text(if(filters)"Close filter" else "Filter words in my inbox")}
        if(filters)StudioInput("Muted words, comma separated",hideWords,{hideWords=it;prefs.edit().putString("studio_muted_terms",it).apply()},300,false)
        StudioAction("Post episode update",Icons.Outlined.Add,!working){reply=JSONObject();reporting=false;text=""}
        if(error.isNotBlank())Text(error,color=palette.error)
        if(working||result==null&&error.isBlank())LinearProgressIndicator(Modifier.fillMaxWidth())
        result?.let{j->
            val muted=hideWords.split(",").map{it.trim()}.filter{it.isNotBlank()}
            val list=studioRows(j,"comments").filterNot{row->muted.any{row.optString("body").contains(it,true)}}.filter{it.optString("body").contains(query,true)||it.optString("author").contains(query,true)}
                .sortedByDescending{it.optString("id") in pins}
            if(list.isEmpty())StudioEmpty(Icons.Outlined.Forum,"No comments here","Try another episode or clear your search.")
            list.forEach{comment->
                val cid=comment.optString("id")
                if(cid in blocked){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text("Blocked in Studio",modifier=Modifier.weight(1f))
                        TextButton(enabled=!working,onClick={blockAuthor(cid,false)}){Text("Unblock author")}
                    }
                    return@forEach
                }
                val liked=comment.optInt("liked")==1
                StudioPanel{
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text(comment.optString("author"),Modifier.weight(1f),style=AddisType.subtitle,color=palette.textPrimary)
                        IconButton(onClick={pins=if(cid in pins)pins-cid else pins+cid;prefs.edit().putStringSet(pinsKey,pins).apply()}){
                            Icon(Icons.Outlined.PushPin,"Pin on this page for me",tint=if(cid in pins)Color(0xFFFF174F) else palette.textMuted)
                        }
                    }
                    Text(comment.optString("body"),style=AddisType.description,color=palette.textPrimary)
                    Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically){
                        TextButton(enabled=!working,onClick={post("/$cid/like","PUT",JSONObject().put("active",!liked))}){
                            Icon(if(liked)Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,if(liked)"Unlike" else "Like",tint=if(liked)Color(0xFFFF174F) else palette.textSecondary)
                            Text(" "+comment.optInt("likes"))
                        }
                        TextButton(enabled=!working,onClick={reporting=false;reply=comment;text=""}){Text("Reply")}
                        TextButton(enabled=!working,onClick={publish=JSONObject().put("action","pin").put("id",cid)}){Text("Highlight")}
                        if(comment.optInt("own")==1)TextButton(enabled=!working,onClick={publish=JSONObject().put("action","poll").put("id",cid)}){Text("Make poll")}
                        if(comment.optInt("own")!=1)TextButton(enabled=!working,onClick={reporting=true;reply=comment;text=""}){Text("Report")}
                        if(comment.optInt("own")!=1)TextButton(enabled=!working,onClick={blockAuthor(cid,true)}){Text("Block in Studio")}
                    }
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                TextButton(enabled=offset>0&&!working,onClick={offset=(offset-20).coerceAtLeast(0)}){Text("Previous")}
                TextButton(enabled=!j.isNull("next")&&offset<1000&&!working,onClick={offset=j.optInt("next")}){Text("Next")}
            }
            Text("Blocks hide an author across your Studio inbox. Public comments stay visible. Reports go to moderation.",style=AddisType.caption,color=palette.textSecondary)
        }
        reply?.let{item->
            val cid=item.optString("id")
            AlertDialog(onDismissRequest={if(!working)reply=null},title={Text(if(reporting)"Report comment" else if(cid.isBlank())"Public episode update" else "Reply to "+item.optString("author"))},text={
                Column{
                    StudioInput(if(reporting)"Reason" else "Message",text,{text=it},if(reporting)200 else 500,false,enabled=!working)
                    if(error.isNotBlank())Text(error,color=palette.error)
                }
            },confirmButton={TextButton(enabled=text.isNotBlank()&&!working,onClick={
                if(reporting)post("/$cid/report","POST",JSONObject().put("reason",text.trim()))
                else post("","POST",JSONObject().put("id",id).put("body",text.trim()).apply{if(cid.isNotEmpty())put("parentId",cid)})
            }){Text(if(reporting)"Report" else "Post")}},dismissButton={TextButton(enabled=!working,onClick={reply=null;id=UUID.randomUUID().toString()}){Text("Cancel")}})
        }
    }
}

@Composable internal fun StudioAudienceCard(series:String,episode:Int,creator:Boolean=false,manage:JSONObject?=null,onDone:()->Unit={}){
    val c=LocalContext.current
    val p=AddisColors.current
    val scope=rememberCoroutineScope()
    val path="/audience/$series/$episode"
    var data by remember(path){mutableStateOf<JSONObject?>(null)}
    var working by remember(path){mutableStateOf(false)}
    var error by remember(path){mutableStateOf("")}
    suspend fun update(body:JSONObject?){
        working=true;error=""
        try{data=studioRequest(c,path,if(body==null)"GET" else "POST",body)}
        catch(e:CancellationException){throw e}
        catch(_:Exception){if(creator||body!=null)error="Audience tools unavailable. Refresh to retry."}
        finally{working=false}
    }
    LaunchedEffect(path,manage){
        if(manage!=null){
            try{update(manage)}finally{onDone()}
        }else update(null)
    }
    if(error.isNotBlank())Text(error,style=AddisType.caption,color=p.error)
    val j=data?:return
    StudioPanel{
        Row(verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){
                Text(j.optString("creator"),style=AddisType.subtitle,color=p.textPrimary)
                if(j.optString("handle").isNotBlank()){
                    Text("@"+j.optString("handle")+"  ✓",style=AddisType.action,color=p.textPrimary)
                    listOf("company","bio","link").forEach{field->if(j.optString(field).isNotBlank())Text(j.optString(field),style=AddisType.description,color=p.textSecondary)}
                }
                Text(j.optInt("followers").toString()+" followers",style=AddisType.caption,color=p.textSecondary)
            }
            if(!creator){
                val following=j.optInt("following")==1
                OutlinedButton(enabled=!working,onClick={scope.launch{update(JSONObject().put("action","follow").put("active",!following))}}){Text(if(following)"Unfollow" else "Follow")}
            }
        }
        if(j.optString("highlight").isNotBlank()){
            Text("Pinned by creator",style=AddisType.caption,color=p.textSecondary)
            Text(j.optString("highlight"),style=AddisType.description,color=p.textPrimary)
            if(creator)TextButton(enabled=!working,onClick={scope.launch{update(JSONObject().put("action","pin").put("id",JSONObject.NULL))}}){Text("Unpin")}
        }
        if(j.optString("question").isNotBlank()){
            Text(j.optString("question"),style=AddisType.action,color=p.textPrimary)
            val votes=j.optInt("votes")
            val yes=j.optInt("yes")
            Text("$votes votes  ·  $yes yes  ·  ${votes-yes} no",style=AddisType.caption,color=p.textSecondary)
            if(creator)TextButton(enabled=!working,onClick={scope.launch{update(JSONObject().put("action","poll").put("id",JSONObject.NULL))}}){Text("Close poll")}
            else Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                listOf(1 to "Yes",0 to "No").forEach{(value,label)->
                    FilterChip(selected=j.optInt("choice",-1)==value,enabled=!working,onClick={scope.launch{update(JSONObject().put("action","vote").put("id",j.optString("poll")).put("choice",value))}},label={Text(label)})
                }
            }
        }
    }
}

@Composable internal fun CreatorSamplingSetting(prefs:android.content.SharedPreferences){
    var enabled by remember(prefs){mutableStateOf(prefs.getBoolean("creator_samples_v1",false))}
    Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){
            Text("Share playback statistics",style=AddisType.action,color=AddisColors.textPrimary)
            Text("Optional. Send signed-in playback samples including time watched, video section, entry screen and country. Creators receive totals only.",style=AddisType.caption,color=AddisColors.textSecondary)
        }
        Switch(checked=enabled,onCheckedChange={enabled=it;prefs.edit().putBoolean("creator_samples_v1",it).apply()})
    }
}
@Composable internal fun StudioPlaybackSamples(player:androidx.media3.exoplayer.ExoPlayer,series:String,number:Int,source:String,prefs:android.content.SharedPreferences){
    val c=LocalContext.current
    LaunchedEffect(player,series,number,prefs){
        val user=ViewerAccountApi.emailSession(c)?.key?:return@LaunchedEffect
        var started=false
        var pending=0
        var errors=0
        var inFlight:kotlinx.coroutines.Job?=null
        while(prefs.getBoolean("creator_samples_v1",false)&&errors<2){
            kotlinx.coroutines.delay(1000)
            if(!player.isPlaying||player.duration<=0)continue
            pending++
            if((pending>=10||(!started&&pending>=3)||player.duration-player.currentPosition<1200)&&inFlight?.isActive!=true){
                val seconds=pending.coerceAtMost(15)
                val segment=(player.currentPosition*10/player.duration).toInt().coerceIn(0,9)
                pending=0
                inFlight=launch{
                    try{
                        studioRequest(c,"/audience/$series/$number?sample=1","POST",JSONObject().put("seconds",seconds).put("segment",segment).put("source",source).put("start",!started),expectedAccount=user)
                        started=true
                    }catch(e:CancellationException){throw e}catch(_:Exception){errors++}
                }
            }
        }
    }
}
@Composable private fun WatchReport(j:JSONObject,metrics:JSONObject?){
    val p=AddisColors.current
    val samples=studioRows(j,"watch")
    val total=samples.firstOrNull{it.optString("dimension")=="total"}
    val seconds=total?.optLong("seconds")?:0L
    val starts=total?.optLong("starts")?:0L
    StudioHeading("Watch time","Opt-in playback samples · estimated, excludes sessions under three seconds")
    if(seconds==0L){Text("No playback samples yet.",style=AddisType.caption,color=p.textSecondary);return}
    StudioPanel{
        Text("${seconds/3600}h ${seconds/60%60}m ${seconds%60}s  ·  $starts starts",style=AddisType.subtitle,color=p.textPrimary)
        if(starts>0)Text("Approx. ${seconds/starts}s per start",style=AddisType.caption,color=p.textSecondary)
        val segments=samples.filter{it.optString("dimension")=="segment"}.associate{it.optInt("label") to it.optLong("seconds")}
        val peak=(segments.values.maxOrNull()?:1L).coerceAtLeast(1)
        var active by remember{mutableIntStateOf(0)}
        Text("Viewing time by part of episode",style=AddisType.action)
        Row(Modifier.fillMaxWidth().height(74.dp),verticalAlignment=Alignment.Bottom){
            repeat(10){i->Box(Modifier.weight(1f).fillMaxHeight().clickable{active=i}.padding(horizontal=2.dp),contentAlignment=Alignment.BottomCenter){
                Box(Modifier.fillMaxWidth().fillMaxHeight(((segments[i]?:0L).toFloat()/peak).coerceAtLeast(.03f)).background(if(i==active)Color(0xFFFF174F)else Color(0xFF855779),RoundedCornerShape(4.dp)))
            }}
        }
        Text("${active*10}–${active*10+10}%  ·  ${segments[active]?:0}s sampled",style=AddisType.caption)
        val names=metrics?.let{studioRows(it,"episodes")}?.associate{it.optString("id") to it.optString("title")}.orEmpty()
        for((field,label) in listOf("source" to "Entry screen","region" to "Countries with 5+ starts","episode" to "Most watched")){
            val items=samples.filter{it.optString("dimension")==field}.sortedByDescending{it.optLong("seconds")}.take(5)
            if(items.isNotEmpty())Text(label,style=AddisType.action)
            items.forEach{entry->
                val key=entry.optString("label")
                Text((if(field=="episode")names[key]?:"Linked episode" else key)+"  ·  "+entry.optLong("seconds")+"s",style=AddisType.caption,color=p.textSecondary)
            }
        }
    }
}

@Composable private fun StudioReleaseBrief(film:JSONObject,parts:List<JSONObject>,prefs:android.content.SharedPreferences){
    val context=LocalContext.current
    val key="release_brief_"+film.getString("id")
    val saved=remember(key){JSONObject(prefs.getString(key,"{}")?:"{}")}
    var free by remember(key){mutableStateOf(saved.optString("free",""))}
    var price by remember(key){mutableStateOf(saved.optString("price",""))}
    var rating by remember(key){mutableStateOf(saved.optString("rating","Unrated"))}
    var territories by remember(key){mutableStateOf(saved.optString("territories",""))}
    var languages by remember(key){mutableStateOf(saved.optString("languages",""))}
    var notes by remember(key){mutableStateOf(saved.optString("notes",""))}
    var trailer by remember(key){mutableStateOf<Uri?>(null)}
    var captions by remember(key){mutableStateOf<List<Uri>>(emptyList())}
    var status by remember(key){mutableStateOf("")}
    val media=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){if(it!=null)trailer=it}
    var rightsFile by remember{mutableStateOf<Uri?>(null)}
    val evidence=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){rightsFile=it}
    val subtitles=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){if(it.isNotEmpty())captions=it.take(20)}
    fun save(){
        prefs.edit().putString(key,JSONObject().put("free",free).put("price",price).put("rating",rating)
            .put("territories",territories).put("languages",languages).put("notes",notes).toString()).apply()
        status="Plan saved on this device. Attachments are kept only for this visit."
    }
    val valid=(free.isBlank()||(free.toIntOrNull()?:-1) in 0..parts.size)&&(price.isBlank()||(price.toIntOrNull()?:0) in 1..100000)
    StudioHeading("Release plan",film.optString("title")+" · Send your proposals to the owner. Pricing, rights and public assets require approval.")
    StudioInput("Free opening episodes (0–${parts.size})",free,{free=it.filter{ch->ch.isDigit()}},5,keyboard=androidx.compose.ui.text.input.KeyboardType.Number)
    StudioInput("Proposed coins per unlock",price,{price=it.filter{ch->ch.isDigit()}},6,keyboard=androidx.compose.ui.text.input.KeyboardType.Number)
    StudioChips(listOf("Unrated","All","13+","16+","18+"),rating){rating=it}
    StudioInput("Licensed territories",territories,{territories=it},300)
    StudioInput("Audio and subtitle languages",languages,{languages=it},240)
    StudioInput("Release and licensing notes",notes,{notes=it},1000,false)
    OutlinedButton(onClick={if(rightsFile==null)evidence.launch(arrayOf("application/pdf")) else rightsFile=null}){Text(if(rightsFile==null)"Attach ownership PDF" else "Remove ownership PDF")}
    if(rightsFile!=null)Text("Sharing includes your ownership PDF. Only send it to the authorized reviewer.",style=AddisType.caption)
    Text("Name subtitle files by episode and language, for example E01-am.vtt.",style=AddisType.caption)
    OutlinedButton(onClick={subtitles.launch(arrayOf("text/vtt","text/plain","application/x-subrip"))}){Text("Attach subtitles · "+captions.size)}
    OutlinedButton(onClick={media.launch(arrayOf("video/mp4"))}){Text(if(trailer==null)"Attach trailer or teaser" else "Replace attached trailer")}
    if(captions.isNotEmpty()||trailer!=null)TextButton(onClick={trailer=null;captions=emptyList()}){Text("Remove attachments")}
    if(!valid)Text("Check the episode count and proposed price.",color=AddisColors.error)
    if(status.isNotBlank())Text(status,style=AddisType.caption)
    OutlinedButton(onClick={save()},enabled=valid){Text("Save plan")}
    StudioAction("Share for owner review",Icons.Outlined.Share,valid){
        save()
        val text=buildString{
            appendLine("AddisReel release proposal · "+film.optString("title"))
            appendLine("Production "+film.getString("id"))
            appendLine("Rating: $rating")
            if(free.isNotEmpty())appendLine("Free opening episodes: $free")
            if(price.isNotEmpty())appendLine("Coins per unlock: $price")
            appendLine("Territories: $territories")
            appendLine("Languages: $languages")
            appendLine(notes)
            parts.forEach{appendLine("EP "+it.optInt("number")+" — "+it.optString("title"))}
        }
        val attachments=ArrayList(captions+listOfNotNull(trailer,rightsFile))
        val intent=android.content.Intent(if(attachments.isEmpty())android.content.Intent.ACTION_SEND else android.content.Intent.ACTION_SEND_MULTIPLE)
            .setType(if(attachments.isEmpty())"text/plain" else "*/*").putExtra(android.content.Intent.EXTRA_TEXT,text)
        if(attachments.isNotEmpty()){
            intent.putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM,attachments)
            intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching{context.startActivity(android.content.Intent.createChooser(intent,"Choose a trusted recipient"))}.onFailure{status="No sharing app available."}
    }
}

private fun studioMoney(cents:Long)=String.format(java.util.Locale.US,"%,.2f ETB",cents/100.0)
@Composable private fun StudioDesk(projects:List<JSONObject>,prefs:android.content.SharedPreferences){
    val ctx=LocalContext.current
    val p=AddisColors.current
    val scope=rememberCoroutineScope()
    var tab by remember{mutableStateOf("Security")}
    var info by remember{mutableStateOf<JSONObject?>(null)}
    var working by remember{mutableStateOf(false)}
    var notice by remember{mutableStateOf("")}
    var otp by remember{mutableStateOf("")}
    var secret by remember{mutableStateOf("")}
    var draft by remember{mutableStateOf(prefs.getString("desk_draft","").orEmpty())}
    var requestId by remember{mutableStateOf(UUID.randomUUID().toString())}
    var confirm by remember{mutableStateOf("")}
    var amount by remember{mutableStateOf("")}
    var prompt by remember{mutableStateOf("")}
    var task by remember{mutableStateOf("Titles")}
    var language by remember{mutableStateOf("English")}
    var export by remember{mutableStateOf("")}
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")){uri->
        if(uri!=null)scope.launch{
            val ok=withContext(Dispatchers.IO){runCatching{requireNotNull(ctx.contentResolver.openOutputStream(uri)).bufferedWriter().use{it.write(export)}}.isSuccess}
            notice=if(ok)"File saved" else "File could not be saved"
        }
    }
    fun send(action:String,body:JSONObject=JSONObject()){
        if(working)return
        working=true;notice=""
        scope.launch{
            try{
                val r=studioRequest(ctx,"/desk/"+action,if(action=="overview")"GET" else "POST",if(action=="overview")null else body)
                when(action){
                    "generate"->{draft=r.getString("draft");notice="Review the draft below before saving."}
                    "setup"->{secret=r.getString("secret");notice="Enter this setup key in your authenticator within 10 minutes."}
                    else->{
                        info=r;secret="";otp=""
                        if(action=="withdraw"){amount="";requestId=UUID.randomUUID().toString()}
                        notice=r.optString("message","")
                    }
                }
            }catch(e:CancellationException){throw e}catch(e:Exception){notice=(e.message?:"Check your connection and retry.").take(155)}
            finally{working=false}
        }
    }
    LaunchedEffect(Unit){send("overview")}
    StudioHeading("Creator tools","Manage your identity, track income and prepare your next release.")
    StudioChips(listOf("Security","Earnings","AI drafts"),tab){if(!working){tab=it;otp="";secret="";notice=""}}
    if(working)LinearProgressIndicator(Modifier.fillMaxWidth())
    val j=info
    if(j==null){
        if(!working){Text(notice);StudioAction("Retry",Icons.Outlined.Refresh,true){send("overview")}}
        return
    }
    val secure=j.optBoolean("secure")
    val numberKey=androidx.compose.ui.text.input.KeyboardType.NumberPassword
    if(notice.isNotEmpty())Text(notice,color=p.textPrimary,style=AddisType.description)
    when(tab){
        "Security"->{
            StudioPanel{
                StudioNotice(Icons.Outlined.VerifiedUser,j.optString("name"),"Identity and production authority verified. Each film still requires rights approval.")
                Text(if(secure)"Authenticator enabled" else "Protect sensitive actions",style=AddisType.subtitle,color=p.textPrimary)
                Text("Use an authenticator code for withdrawal requests and account changes. Keep your setup key private.",style=AddisType.description,color=p.textSecondary)
                if(!secure&&secret.isBlank())StudioAction("Set up authenticator",Icons.Outlined.Lock,!working){send("setup")}
                if(secret.isNotEmpty())Text(secret.chunked(4).joinToString(" "),style=AddisType.subtitle,color=p.textPrimary)
                if(secure||secret.isNotEmpty())StudioInput("6-digit code",otp,{otp=it.filter(Char::isDigit)},6,keyboard=numberKey)
                if(secret.isNotEmpty())StudioAction("Confirm setup",Icons.Outlined.Lock,!working&&otp.length==6){send("enable",JSONObject().put("code",otp))}
            }
            StudioPanel{
                Text("Active app sessions",style=AddisType.subtitle,color=p.textPrimary)
                Text(j.optInt("sessions").toString()+" signed in · Other apps may reconnect if still signed in with the login provider.",style=AddisType.description,color=p.textSecondary)
                OutlinedButton(enabled=!working&&j.optInt("sessions")>1&&(!secure||otp.length==6),onClick={confirm="revoke"}){Text("End other app sessions")}
            }
            var handle by remember(j){mutableStateOf(j.optString("handle",""))}
            var company by remember(j){mutableStateOf(j.optString("company",""))}
            var bio by remember(j){mutableStateOf(j.optString("bio",""))}
            var link by remember(j){mutableStateOf(j.optString("link",""))}
            StudioHeading("Creator profile","These details appear with your released films. Keep identity documents private.")
            StudioInput("Username",handle,{handle=it},24)
            StudioInput("Production company",company,{company=it},80)
            StudioInput("Biography",bio,{bio=it},350,false)
            StudioInput("Website or social link",link,{link=it},180)
            StudioAction("Save public profile",Icons.Outlined.Edit,!working&&handle.length>=3&&(!secure||otp.length==6)){
                send("profile",JSONObject().put("handle",handle).put("company",company).put("bio",bio).put("link",link).put("code",otp))
            }
        }
        "Earnings"->{
            val available=j.optLong("available")
            Surface(shape=RoundedCornerShape(20.dp),color=Color(0xFF251D32),modifier=Modifier.fillMaxWidth()){
                Column(Modifier.background(Brush.linearGradient(listOf(Color(0xFF211D31),Color(0xFF681C37)))).padding(20.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
                    Text("Available to request",color=Color.White)
                    Text(studioMoney(available),style=AddisType.headline,color=Color.White)
                    Text("Pending  ·  "+studioMoney(j.optLong("pending")),color=Color.White)
                    Text("Reserved  ·  "+studioMoney(j.optLong("reserved")),color=Color.White)
                }
            }
            val route=j.optString("route","")
            StudioPanel{
                Text("Withdrawals",style=AddisType.subtitle,color=p.textPrimary)
                Text(when{route.isBlank()->"Awaiting approved revenue terms and a verified payout destination.";!secure->"Set up an authenticator in Security first.";else->"Verified destination · "+route},style=AddisType.description,color=p.textSecondary)
                if(route.isNotBlank()&&secure&&available>0){
                    StudioInput("ETB amount",amount,{amount=it},12,keyboard=androidx.compose.ui.text.input.KeyboardType.Decimal)
                    StudioInput("Authenticator code",otp,{otp=it.filter(Char::isDigit)},6,keyboard=numberKey)
                    val cents=runCatching{amount.toBigDecimal().movePointRight(2).longValueExact()}.getOrDefault(0L)
                    StudioAction("Review request",Icons.Outlined.AccountBalanceWallet,!working&&otp.length==6&&cents in 1L..available){confirm="withdraw"}
                }
            }
            val rows=studioRows(j,"entries")
            Text("Transactions",style=AddisType.subtitle,color=p.textPrimary)
            if(rows.isEmpty())Text("Verified earnings and payout requests will appear here.",color=p.textSecondary)
            val statement=StringBuilder("Date UTC,Reference,Source,State,Gross ETB,Commission ETB,Net ETB\n")
            rows.forEach{row->
                val net=row.optLong("gross")-row.optLong("fee")
                val label=row.optString("source")+" · "+row.optString("state")
                StudioPanel{
                    Text(row.optString("title"),style=AddisType.action,color=p.textPrimary)
                    Text(label+"  ·  "+studioMoney(net),color=p.textPrimary)
                    Text(row.optString("date")+" UTC · Commission "+studioMoney(row.optLong("fee")),style=AddisType.caption,color=p.textSecondary)
                }
                statement.appendLine(listOf(row.optString("date"),row.optString("ref"),row.optString("source"),row.optString("state"),row.optLong("gross")/100.0,row.optLong("fee")/100.0,net/100.0).joinToString(","))
            }
            if(rows.isNotEmpty())StudioAction("Export latest "+rows.size+" entries",Icons.Outlined.Share,true){export=statement.toString();save.launch("AddisReel-statement.csv")}
        }
        else->{
            StudioHeading("Creative assistant","Generate editable suggestions from your notes. You decide what to use.")
            StudioChips(listOf("Titles","Synopsis","Social post","Subtitles","Thumbnail","Trailer","Release time"),task){task=it}
            StudioChips(listOf("English","Amharic","Afaan Oromo"),language){language=it}
            if(projects.isNotEmpty()){
                Text("Start with a production",style=AddisType.action,color=p.textPrimary)
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    projects.forEach{film->OutlinedButton(onClick={prompt=(film.optString("title")+"\n"+film.optString("synopsis")).take(3000)}){Text(film.optString("title").take(32))}}
                }
            }
            StudioInput(if(task=="Subtitles")"Paste timed WebVTT cues" else "Story, audience or scene notes",prompt,{prompt=it},3000,false)
            Text("Only the text above, task and language go to Cloudflare Workers AI. Avoid private information. Nothing publishes automatically.",style=AddisType.caption,color=p.textMuted)
            StudioAction("Generate draft",Icons.Outlined.Edit,!working&&prompt.trim().length>=8){send("generate",JSONObject().put("task",task).put("language",language).put("text",prompt.trim()))}
            if(draft.isNotBlank()){
                StudioInput("Review and edit",draft,{draft=it},8000,false)
                StudioAction("Save on this device",Icons.Outlined.FactCheck,true){prefs.edit().putString("desk_draft",draft).apply();notice="Draft saved privately"}
                OutlinedButton(onClick={export=draft;save.launch(if(draft.trimStart().startsWith("WEBVTT"))"subtitles.vtt" else "AddisReel-draft.txt")}){Text("Export draft")}
            }
        }
    }
    if(notice.isNotEmpty())Text(notice,style=AddisType.caption,color=p.textSecondary)
    if(confirm.isNotEmpty()){
        val withdraw=confirm=="withdraw"
        AlertDialog(onDismissRequest={confirm=""},title={Text(if(withdraw)"Request "+amount+" ETB?" else "End other sessions?")},text={Text(if(withdraw)"Reserve funds for manual review to "+j.optString("route")+". No money moves until verified settlement." else "The current app session stays active.")},confirmButton={TextButton(onClick={
            val action=confirm;confirm=""
            val body=JSONObject().put("code",otp)
            if(withdraw)body.put("amount",amount.toBigDecimal().movePointRight(2).longValueExact()).put("id",requestId).put("route",j.optString("route"))
            send(action,body)
        }){Text("Confirm")}},dismissButton={TextButton(onClick={confirm=""}){Text("Cancel")}})
    }
}
