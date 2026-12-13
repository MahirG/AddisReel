package et.addisreel.app
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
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
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

private const val STUDIO_MAX=25*1024*1024
private suspend fun studioRequest(c:Context,path:String="",method:String="GET",payload:JSONObject?=null,uri:Uri?=null):JSONObject=withContext(Dispatchers.IO){
    if(!EmailAccountApi.renew(c))throw IllegalStateException("Sign in again.")
    val auth=ViewerAccountApi.authorization(c)?:throw IllegalStateException("Sign in again.")
    val conn=URL("https://addisreel-catalog.eddieaman475.workers.dev/v1/creator/studio"+path).openConnection() as HttpURLConnection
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
    val d=studioDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'","UTC").parse(value)?:error("Invalid date")
    studioDateFormat("dd MMM yyyy · HH:mm","Africa/Addis_Ababa").format(d)+" EAT"
}.getOrDefault(value)
private fun studioRows(j:JSONObject,key:String):List<JSONObject>{val a=j.optJSONArray(key)?:return emptyList();return (0 until a.length()).mapNotNull{a.optJSONObject(it)}}
@Composable internal fun CreatorPlatinum(onClose:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val palette=AddisColors.current
    val red=Color(0xFFC91D2B)
    val focus=LocalFocusManager.current
    var data by remember{mutableStateOf<JSONObject?>(null)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var section by remember{mutableStateOf("home")}
    var command by remember{mutableStateOf<JSONObject?>(null)}
    var more by remember{mutableStateOf(false)}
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
    var transfer by remember{mutableStateOf<HyperTransfer?>(null)}
    var uploadJob by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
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
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null&&target.isNotBlank()&&!busy){
            val episode=target;busy=true;message=""
            uploadJob=scope.launch{
                try{
                    hyperUpload(context,episode,uri){transfer=it}
                    transfer=null
                    uploadJob=null
                    message="Upload complete."
                    reload("Upload complete. Submit for review when ready.")
                }
                catch(e:CancellationException){
                    transfer=null
                    message="Upload paused. Select the same file to resume."
                    throw e
                }
                catch(e:Exception){
                    val phase=transfer?.label
                    transfer=null
                    message=when {
                        phase=="Verifying upload" -> "Confirmation pending. Refresh to check the upload before trying again."
                        e is IllegalArgumentException -> e.message?.take(120)?:"Check the selected MP4."
                        else -> "Upload interrupted. Select the same file to resume from confirmed parts."
                    }
                }
                finally{busy=false;uploadJob=null}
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
    val coverPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null&&!busy&&project.isNotBlank()){
            val id=project;busy=true;message=""
            scope.launch{try{val jpeg=withContext(Dispatchers.IO){studioCoverJpeg(context,uri)};studioRequest(context,"/projects/"+id+"/cover","PUT",JSONObject().put("jpeg",jpeg));previewCover=withContext(Dispatchers.Default){studioDecodeCover(jpeg)};reload("Private cover saved.")}catch(e:CancellationException){throw e}catch(e:Exception){message=e.message?:"Cover upload failed."}finally{busy=false}}
        }
    }
    LaunchedEffect(Unit){load()}
    LaunchedEffect(section,project){
        if(section=="preview"){previewCover=null;coverLoading=true;try{val j=studioRequest(context,"/projects/"+project+"/cover");if(!j.isNull("jpeg"))previewCover=withContext(Dispatchers.Default){studioDecodeCover(j.optString("jpeg"))}}catch(e:CancellationException){throw e}catch(_:Exception){message="Cover unavailable. Refresh or reopen preview."}finally{coverLoading=false}}
        if(section=="analytics"){metrics=null;metricsError=false;try{metrics=studioRequest(context,"/intelligence")}catch(e:CancellationException){throw e}catch(_:Exception){metricsError=true}}
    }
    val projects=data?.let{studioRows(it,"projects")}.orEmpty()
    val episodes=data?.let{studioRows(it,"episodes")}.orEmpty()
    val monitored=command?.let{studioRows(it,"episodes")}.orEmpty()
    val activity=command?.let{studioRows(it,"activity")}.orEmpty()
    fun back(){if(!busy){focus.clearFocus();when(section){"home"->onClose();"new"->section=if(editProject)"project" else "content";"project"->section="content";"episode","preview"->section="project";else->section="home"}}}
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
                    Box{IconButton(onClick={more=true},enabled=!busy){Icon(Icons.Outlined.Menu,"Studio menu")};DropdownMenu(expanded=more,onDismissRequest={more=false}){listOf("review" to "Review history","rights" to "Rights & licensing","activity" to "Activity & notifications","analytics" to "Creator analytics","revenue" to "Revenue","account" to "Creator account").forEach{(key,label)->DropdownMenuItem(text={Text(label)},onClick={section=key;more=false})};DropdownMenuItem(text={Text("Switch to viewer")},onClick={more=false;onClose()})}}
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
                            if(uploadJob!=null){
                                if(t.label!="Verifying upload"&&t.label!="Upload complete")
                                    TextButton(onClick={uploadJob?.cancel()}){Text("Pause upload")}
                            }else TextButton(onClick={transfer=null}){Text("Dismiss")}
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
                    }else if(command==null&&section in listOf("review","activity","processing","premieres","rights","readiness")){
                        if(commandError)StudioAction("Retry",Icons.Outlined.Refresh,!busy){load()} else LinearProgressIndicator(Modifier.fillMaxWidth())
                    }else when(section){
                        "home"->{
                            StudioBanner(data?.optString("displayName").orEmpty().ifBlank{"My studio"},"VERIFIED CREATOR",art,action={if(projects.isEmpty())newProduction() else section="upload"},enabled=!busy)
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
                                projects.take(3).forEach{p->StudioProject(p,!busy){project=p.optString("id");section="project"}}
                            }
                            StudioPanel{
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
                            StudioHeading("My productions","Organize your films and series privately.")
                            StudioAction("New production",Icons.Outlined.Add,!busy){newProduction()}
                            if(projects.isEmpty())StudioEmpty(Icons.Outlined.Movie,"No productions yet","Start a draft and add your first episode.")
                            projects.forEach{p->StudioProject(p,!busy){project=p.optString("id");section="project"}}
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
                                        StudioStatus(if(sent)"submitted" else if(uploaded)"source uploaded" else "private draft")
                                        if(uploaded)Text(String.format(java.util.Locale.US,"Source · %.1f MiB",e.optLong("source_bytes")/1048576.0),style=AddisType.caption,color=palette.textMuted)
                                        if(!sent&&!uploaded){
                                            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                                TextButton(onClick={editEpisode=e.optString("id");title=e.optString("title");number=e.optInt("number").toString();section="episode"},enabled=!busy){Text("Edit draft")}
                                                TextButton(onClick={deletePath="/episodes/"+e.optString("id")},enabled=!busy){Text("Delete",color=palette.error)}
                                            }
                                            StudioAction("Upload / resume MP4",Icons.Outlined.CloudUpload,!busy){chooseVideo(e.optString("id"))}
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
                        "analytics"->{
                            StudioHeading("Creator analytics","Recorded engagement for your linked, published episodes.")
                            if(metricsError)StudioNotice(Icons.Outlined.Info,"Analytics unavailable","Reopen this page to retry.")
                            else if(metrics==null)CircularProgressIndicator(color=red)
                            else{
                                val rows=studioRows(metrics!!,"episodes")
                                if(rows.isEmpty())StudioEmpty(Icons.Outlined.BarChart,"No published linked episodes","Analytics appear after your approved episodes are published.")
                                rows.forEach{e->StudioPanel{
                                    Text(e.optString("title"),style=AddisType.subtitle,color=palette.textPrimary)
                                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){StudioAccountMetric("Likes",e.optInt("likes"),Modifier.weight(1f));StudioAccountMetric("Comments",e.optInt("comments"),Modifier.weight(1f))}
                                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){StudioAccountMetric("Tracked",e.optInt("tracked_viewers"),Modifier.weight(1f));StudioAccountMetric("Completed",e.optInt("completed_viewers"),Modifier.weight(1f))}
                                }}
                            }
                            Text("Tracked means signed-in library progress records, not total views. Watch time and retention telemetry are not configured.",style=AddisType.caption,color=palette.textMuted)
                        }
                        "revenue"->{
                            StudioHeading("Revenue intelligence","Creator revenue and settlement")
                            StudioEmpty(Icons.Outlined.AccountBalanceWallet,"Not configured","Earnings require approved revenue-sharing terms, payment attribution and a verified settlement system.")
                        }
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
                            val approved=monitored.filter{it.optString("review_state")=="approved"}
                            if(approved.isEmpty())StudioEmpty(Icons.Outlined.DateRange,"No approved episodes","Approval is required before requesting a premiere.")
                            approved.forEach{e->StudioPanel{
                                Text(e.optString("title"),style=AddisType.subtitle,color=palette.textPrimary)
                                StudioStatus("approved")
                                if(!e.isNull("requested_at"))StudioNotice(Icons.Outlined.Schedule,"Requested",studioUtcToLocal(e.optString("requested_at")))
                                if(!e.isNull("release_at"))StudioNotice(Icons.Outlined.Movie,"Episode release",studioUtcToLocal(e.optString("release_at"))+" · "+e.optString("release_state"))
                                if(!e.isNull("premiere_at"))StudioNotice(Icons.Outlined.DateRange,"Premiere",studioUtcToLocal(e.optString("premiere_at"))+" · "+e.optString("premiere_state"))
                                StudioAction("Request premiere",Icons.Outlined.DateRange,!busy){requestEpisode=e.optString("id");requestDate=""}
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
    if(requestEpisode.isNotBlank())AlertDialog(onDismissRequest={requestEpisode=""},title={Text("Request premiere · EAT")},text={OutlinedTextField(requestDate,{requestDate=it.take(16)},label={Text("YYYY-MM-DD HH:mm")},singleLine=true)},confirmButton={TextButton(onClick={val id=requestEpisode;val utc=studioLocalToUtc(requestDate);if(utc!=null){requestEpisode="";act("/command/"+id+"/premiere","POST",JSONObject().put("releaseAt",utc))}},enabled=studioLocalToUtc(requestDate)!=null){Text("Send request")}},dismissButton={TextButton(onClick={requestEpisode=""}){Text("Cancel")}})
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
        Triple("processing","Queue",Icons.Outlined.Memory),
        Triple("premieres","Dates",Icons.Outlined.DateRange),
        Triple("account","Profile",Icons.Outlined.PersonOutline)
    )
    val active=when(section){
        "upload","new","project","episode","preview","readiness","review","rights"->"content"
        "activity","revenue","analytics"->"account"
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
                    Box(Modifier.size(width=42.dp,height=30.dp).background(if(selected)selectedColor.copy(alpha=.13f)else Color.Transparent,RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){
                        Icon(icon,contentDescription=if(compact)label else null,tint=if(enabled)tint else p.textMuted,modifier=Modifier.size(24.dp))
                    }
                    if(!compact)Text(label,fontSize=11.sp,letterSpacing=0.sp,style=AddisType.caption,color=if(selected)tint else p.textMuted,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
}
@Composable private fun StudioCreatorAccount(name:String,productions:Int,submissions:Int,approved:Int,busy:Boolean,onNavigate:(String)->Unit,onClose:()->Unit){
    val p=AddisColors.current
    val red=Color(0xFFC91D2B)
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
    val state=raw.replace('_',' ').ifBlank{"unknown"}
    val tone=when(state){"approved","ready","rights valid","source uploaded"->p.success;"rejected","failed","rights not verified"->p.error;"submitted","under review","changes required","queued","processing"->p.warning;else->p.textSecondary}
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
    OutlinedTextField(value,{if(it.length<=max)change(it)},label={Text(label)},leadingIcon={Icon(icon,null,tint=p.textMuted,modifier=Modifier.size(20.dp))},singleLine=single,minLines=if(single)1 else 3,maxLines=if(single)1 else 6,enabled=enabled,textStyle=AddisType.description,keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=keyboard),modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(13.dp),colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=red,focusedLabelColor=red,unfocusedBorderColor=p.border.copy(alpha=.5f),focusedTextColor=p.textPrimary,unfocusedTextColor=p.textPrimary))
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

@Composable internal fun StudioBanner(title:String,eyebrow:String,art:Int,close:(()->Unit)?=null,action:(()->Unit)?=null,enabled:Boolean=true){
    val reduced=AddisMotion.isReduced()
    val reveal=remember(art){androidx.compose.animation.core.Animatable(if(reduced)1f else 0f)}
    LaunchedEffect(art){reveal.animateTo(1f,androidx.compose.animation.core.tween(if(reduced)0 else 440))}
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(if(close==null)22.dp else 0.dp)).background(Color(0xFF15141C))){
        Image(androidx.compose.ui.res.painterResource(studioArt[art]),null,Modifier.matchParentSize().graphicsLayer{
            scaleX=1f+.035f*(1f-reveal.value);scaleY=scaleX
        },alignment=androidx.compose.ui.BiasAlignment(0f,-.55f),contentScale=ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x22000000),Color(0x3312101A),Color(0xFA100D15)))))
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            if(close!=null)IconButton(onClick=close,modifier=Modifier.background(Color.Black.copy(alpha=.42f),CircleShape)){Icon(Icons.Outlined.ArrowBack,"Back",tint=Color.White)}
            Spacer(Modifier.height(if(close!=null)68.dp else 48.dp))
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
                if(action!=null)Icon(Icons.Outlined.Verified,null,tint=Color(0xFF93EDCF),modifier=Modifier.size(17.dp)) else OriginRibbon(Modifier.size(22.dp),1f)
                Text(eyebrow,fontSize=11.sp,letterSpacing=1.4.sp,fontWeight=FontWeight.Bold,color=Color.White)
            }
            Text(title,style=AddisScript.titleStyle(title,AddisType.headline),fontWeight=FontWeight.ExtraBold,fontSize=30.sp,lineHeight=36.sp,letterSpacing=(-.6).sp,color=Color.White)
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
