package et.addisreel.app

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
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
    var target by remember{mutableStateOf("")}
    var confirm by remember{mutableStateOf("")}
    var transfer by remember{mutableStateOf<HyperTransfer?>(null)}
    var uploadJob by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
    var restartTarget by remember{mutableStateOf("")}
    fun load(){if(busy)return;busy=true;message="";scope.launch{try{data=studioRequest(context);command=studioRequest(context,"/command")}catch(e:CancellationException){throw e}catch(e:Exception){data=null;message=e.message?:"Studio unavailable."}finally{busy=false}}}
    fun act(path:String,method:String,payload:JSONObject?=null,uri:Uri?=null,done:()->Unit={}){
        if(busy)return;busy=true;message=""
        scope.launch{try{studioRequest(context,path,method,payload,uri);done();data=studioRequest(context);command=studioRequest(context,"/command")}
            catch(e:CancellationException){throw e}catch(e:Exception){message=e.message?:"Could not complete request."}
            finally{busy=false}}
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null&&target.isNotBlank()&&!busy){
            val episode=target;busy=true;message=""
            uploadJob=scope.launch{
                try{hyperUpload(context,episode,uri){transfer=it};data=studioRequest(context);command=studioRequest(context,"/command");message="Source uploaded. Submit for review when ready."}
                catch(e:CancellationException){message="Upload paused. Select the same file to resume.";throw e}
                catch(e:Exception){message=e.message?:"Upload interrupted. Select the same file to resume."}
                finally{busy=false;uploadJob=null}
            }
        }
    }
    LaunchedEffect(Unit){load()}
    val projects=data?.let{studioRows(it,"projects")}.orEmpty()
    val episodes=data?.let{studioRows(it,"episodes")}.orEmpty()
    val monitored=command?.let{studioRows(it,"episodes")}.orEmpty()
    val activity=command?.let{studioRows(it,"activity")}.orEmpty()
    Dialog(onDismissRequest={if(!busy)onClose()},properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxSize(),color=palette.background){
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal=18.dp)){
                Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick={if(!busy){if(section=="home")onClose() else section="home"}}){Icon(Icons.Outlined.ArrowBack,"Back")}
                    OriginRibbon(Modifier.size(28.dp),1f);Spacer(Modifier.width(8.dp))
                    Text("Premiere Command",style=AddisType.subtitle,modifier=Modifier.weight(1f))
                    Box{IconButton(onClick={more=true},enabled=!busy){Icon(Icons.Outlined.Menu,"Studio menu")};DropdownMenu(expanded=more,onDismissRequest={more=false}){listOf("review" to "Review history","rights" to "Rights & licensing","activity" to "Activity","account" to "Creator account").forEach{(key,label)->DropdownMenuItem(text={Text(label)},onClick={section=key;more=false})};DropdownMenuItem(text={Text("Switch to viewer")},onClick={more=false;onClose()})}}
                    IconButton(onClick={load()},enabled=!busy){Icon(Icons.Outlined.Refresh,"Refresh")}
                }
                if(busy&&transfer==null)LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp),color=red)
                transfer?.let{t->
                    Surface(shape=RoundedCornerShape(16.dp),color=palette.surface,modifier=Modifier.fillMaxWidth()){
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                            Row(verticalAlignment=Alignment.CenterVertically){Icon(Icons.Outlined.CloudUpload,null,tint=red);Spacer(Modifier.width(8.dp));Text(t.label,style=AddisType.action,modifier=Modifier.weight(1f));if(t.total>0)Text("${(100*t.done/t.total).coerceIn(0,100)}%",style=AddisType.metadata)}
                            if(t.total>0)LinearProgressIndicator(progress=(t.done.toFloat()/t.total).coerceIn(0f,1f),modifier=Modifier.fillMaxWidth().height(4.dp),color=red)
                            if(t.total>0)Text(String.format(java.util.Locale.US,"%.1f / %.1f MiB",t.done/1048576.0,t.total/1048576.0),style=AddisType.caption,color=palette.textMuted)
                            if(uploadJob!=null)TextButton(onClick={uploadJob?.cancel()}){Text("Pause")}else TextButton(onClick={transfer=null}){Text("Dismiss")}
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    if(data==null){
                        Text(if(busy)"Opening your workspace…" else "Studio access unavailable",style=AddisType.headline)
                        if(!busy)OutlinedButton(onClick={load()}){Text("Try again")}
                    }else when(section){
                        "home"->{
                            Text("PLATINUM · VERIFIED CREATOR",style=AddisType.metadata,color=palette.textMuted)
                            Text("From your vision to the world’s screen.",style=AddisType.headline)
                            Text(data?.optString("displayName").orEmpty(),style=AddisType.description,color=palette.textSecondary)
                            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                StudioTile("Productions",projects.size.toString(),Icons.Outlined.Movie,Modifier.weight(1f)){section="content"}
                                StudioTile("Submitted",episodes.count{it.optString("status")=="submitted"}.toString(),Icons.Outlined.FactCheck,Modifier.weight(1f)){section="review"}
                            }
                            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                StudioTile("New production","Create draft",Icons.Outlined.AddCircleOutline,Modifier.weight(1f)){title="";genre="";synopsis="";requestId=UUID.randomUUID().toString();section="new"}
                                StudioTile("Rights & review","Publication rules",Icons.Outlined.VerifiedUser,Modifier.weight(1f)){section="rights"}
                            }
                            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                StudioTile("HyperEncode",monitored.count{it.optString("processing_state") in listOf("queued","processing")}.toString()+" active",Icons.Outlined.Memory,Modifier.weight(1f)){section="processing"}
                                StudioTile("Premieres",monitored.count{it.optString("premiere_state")=="scheduled"||it.optString("release_state")=="scheduled"}.toString()+" scheduled",Icons.Outlined.DateRange,Modifier.weight(1f)){section="premieres"}
                            }
                            Text("Private drafts",style=AddisType.subtitle)
                            if(projects.isEmpty())Text("Create your first production to get started.",color=palette.textMuted)
                            projects.take(5).forEach{p->StudioProject(p){project=p.optString("id");section="project"}}
                        }
                        "content"->{Text("My productions",style=AddisType.headline);Button(onClick={title="";genre="";synopsis="";requestId=UUID.randomUUID().toString();section="new"},enabled=!busy){Text("New production")};projects.forEach{p->StudioProject(p){project=p.optString("id");section="project"}}}
                        "new"->{Text("New production",style=AddisType.headline);StudioInput("Production title",title,{title=it},150);StudioInput("Genre",genre,{genre=it},80);StudioInput("Synopsis",synopsis,{synopsis=it},2000,false)
                            Button(onClick={act("/projects","POST",JSONObject().put("id",requestId).put("title",title).put("genre",genre).put("synopsis",synopsis)){project=requestId;section="project"}},enabled=!busy&&title.trim().length>=2&&genre.trim().length>=2&&synopsis.trim().length>=2,modifier=Modifier.fillMaxWidth()){Text("Save private draft")}
                        }
                        "project"->{
                            val selected=projects.firstOrNull{it.optString("id")==project}
                            Text(selected?.optString("title").orEmpty(),style=AddisType.headline)
                            Text(selected?.optString("synopsis").orEmpty(),color=palette.textSecondary)
                            Button(onClick={title="";number="";requestId=UUID.randomUUID().toString();section="episode"},enabled=!busy){Icon(Icons.Outlined.Add,null);Text("Add episode")}
                            episodes.filter{it.optString("project_id")==project}.sortedBy{it.optInt("number")}.forEach{e->
                                Surface(color=palette.surface,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
                                    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                        Text("Episode "+e.optInt("number")+" · "+e.optString("title"),style=AddisType.subtitle)
                                        val sent=e.optString("status")=="submitted"
                                        val uploaded=e.optLong("source_bytes",0)>0
                                        Text(if(sent)"Submitted for review" else if(uploaded)"Source uploaded" else "Private draft",style=AddisType.caption,color=palette.textMuted)
                                        if(!sent&&!uploaded)OutlinedButton(onClick={target=e.optString("id");picker.launch(arrayOf("video/mp4"))},enabled=!busy){Icon(Icons.Outlined.CloudUpload,null);Spacer(Modifier.width(8.dp));Text("Upload / resume MP4")}
                                        if(!sent&&!uploaded)TextButton(onClick={restartTarget=e.optString("id")},enabled=!busy){Text("Reset interrupted upload")}
                                        if(!sent&&uploaded)Button(onClick={confirm=e.optString("id")},enabled=!busy){Text("Submit for review")}
                                    }
                                }
                            }
                            Text("MP4 up to 512 MiB. Reselect the same file to resume confirmed parts. Compression runs after owner rights review.",style=AddisType.caption,color=palette.textMuted)
                        }
                        "episode"->{Text("New episode",style=AddisType.headline);StudioInput("Episode number",number,{number=it.filter(Char::isDigit)},5);StudioInput("Episode title",title,{title=it},150);Button(onClick={act("/projects/"+project+"/episodes","POST",JSONObject().put("id",requestId).put("number",number.toInt()).put("title",title)){section="project"}},enabled=!busy&&(number.toIntOrNull()?:0) in 1..10000&&title.isNotBlank()){Text("Save episode draft")}}
                        "review"->{Text("Review history",style=AddisType.headline);val sent=monitored.filter{it.optString("status")=="submitted"};if(sent.isEmpty())Text("No submissions yet.",color=palette.textMuted);sent.forEach{e->Text("Episode "+e.optInt("number")+" · "+e.optString("title"),style=AddisType.subtitle);Text(e.optString("review_state").replace('_',' '),style=AddisType.caption,color=palette.textMuted);if(!e.isNull("review_note"))Text(e.optString("review_note"));if(e.optString("review_state")=="changes_required")OutlinedButton(onClick={feedbackEpisode=e.optString("id");feedback=""},enabled=!busy){Text("Respond to review")}}}
                        "processing"->{Text("HyperEncode",style=AddisType.headline);Text("Server-confirmed processing stages",color=palette.textMuted);val jobs=monitored.filter{!it.isNull("processing_state")};if(jobs.isEmpty())Text("No processing jobs yet.");jobs.forEach{e->Text(e.optString("title"),style=AddisType.subtitle);val progress=e.optInt("processing_progress").coerceIn(0,100);Text(e.optString("processing_state")+" · "+progress+"%");LinearProgressIndicator(progress=progress/100f,modifier=Modifier.fillMaxWidth(),color=red)}}
                        "premieres"->{Text("Premiere calendar",style=AddisType.headline);Text("Addis Ababa time (EAT). Requests require owner approval.",color=palette.textMuted);val approved=monitored.filter{it.optString("review_state")=="approved"};if(approved.isEmpty())Text("No approved productions yet.");approved.forEach{e->Text(e.optString("title"),style=AddisType.subtitle);if(!e.isNull("requested_at"))Text("Requested: "+studioUtcToLocal(e.optString("requested_at")));if(!e.isNull("release_at"))Text("Episode: "+studioUtcToLocal(e.optString("release_at"))+" · "+e.optString("release_state"));if(!e.isNull("premiere_at"))Text("Premiere: "+studioUtcToLocal(e.optString("premiere_at"))+" · "+e.optString("premiere_state"));OutlinedButton(onClick={requestEpisode=e.optString("id");requestDate=""},enabled=!busy){Text("Request premiere")}}}
                        "activity"->{Text("Activity & notifications",style=AddisType.headline);if(activity.isEmpty())Text("No review activity yet.");activity.forEach{e->Text(e.optString("title")+" · "+e.optString("state").replace('_',' '),style=AddisType.subtitle);Text(e.optString("note"),color=palette.textSecondary);Text(e.optString("created_at")+" UTC",style=AddisType.caption,color=palette.textMuted)}}
                        "account"->{Text("Creator account",style=AddisType.headline);Text(data?.optString("displayName").orEmpty());Text("Verified creator workspace",color=palette.textSecondary);OutlinedButton(onClick=onClose,enabled=!busy){Text("Switch to viewer mode")}}
                        "rights"->{Text("Rights & licensing",style=AddisType.headline);Text("Creator identity verification is not a distribution license. Every production needs title-specific rights clearance, content review and verified media processing before publication.",color=palette.textSecondary);Text("Your private submissions are not publicly playable.",style=AddisType.caption,color=palette.textMuted);monitored.filter{!it.isNull("series_id")}.forEach{e->Text(e.optString("title"),style=AddisType.subtitle);Text(if(e.optInt("rights_valid")==1)"Rights currently valid" else "Rights not currently valid",color=palette.textSecondary)}}
                    }
                    if(message.isNotBlank())Text(message,color=palette.error,style=AddisType.description)
                }
                NavigationBar(containerColor=palette.background){
                    NavigationBarItem(selected=section=="home",onClick={if(!busy)section="home"},icon={Icon(Icons.Outlined.Home,"Studio")},label={Text("Studio")})
                    NavigationBarItem(selected=section in listOf("content","project","episode","new"),onClick={if(!busy&&data!=null)section="content"},icon={Icon(Icons.Outlined.Movie,"Content")},label={Text("Content")})
                    NavigationBarItem(selected=section=="processing",onClick={if(!busy&&data!=null)section="processing"},icon={Icon(Icons.Outlined.Memory,"Processing")},label={Text("Process")})
                    NavigationBarItem(selected=section=="premieres",onClick={if(!busy&&data!=null)section="premieres"},icon={Icon(Icons.Outlined.DateRange,"Premieres")},label={Text("Premiere")})
                    NavigationBarItem(selected=section=="account",onClick={if(!busy&&data!=null)section="account"},icon={Icon(Icons.Outlined.PersonOutline,"Account")},label={Text("Account")})
                }
            }
        }
    }
    if(requestEpisode.isNotBlank())AlertDialog(onDismissRequest={requestEpisode=""},title={Text("Request premiere · EAT")},text={OutlinedTextField(requestDate,{requestDate=it.take(16)},label={Text("YYYY-MM-DD HH:mm")},singleLine=true)},confirmButton={TextButton(onClick={val id=requestEpisode;val utc=studioLocalToUtc(requestDate);if(utc!=null){requestEpisode="";act("/command/"+id+"/premiere","POST",JSONObject().put("releaseAt",utc))}},enabled=studioLocalToUtc(requestDate)!=null){Text("Send request")}},dismissButton={TextButton(onClick={requestEpisode=""}){Text("Cancel")}})
    if(feedbackEpisode.isNotBlank())AlertDialog(onDismissRequest={feedbackEpisode=""},title={Text("Respond to requested changes")},text={Column{Text("Explain corrections. If a new video is required, coordinate a new draft with the reviewer.");OutlinedTextField(feedback,{feedback=it.take(1000)},label={Text("Correction notes")})}},confirmButton={TextButton(onClick={val id=feedbackEpisode;feedbackEpisode="";act("/command/"+id+"/resubmit","POST",JSONObject().put("note",feedback))},enabled=feedback.trim().length>=5){Text("Resubmit for review")}},dismissButton={TextButton(onClick={feedbackEpisode=""}){Text("Cancel")}})
    if(restartTarget.isNotBlank())AlertDialog(onDismissRequest={restartTarget=""},title={Text("Reset upload?")},text={Text("This discards confirmed parts of an interrupted upload. It will not delete a completed episode.")},confirmButton={TextButton(onClick={val id=restartTarget;restartTarget="";act("/episodes/"+id+"/upload?action=abort","DELETE")}){Text("Reset")}},dismissButton={TextButton(onClick={restartTarget=""}){Text("Cancel")}})
    if(confirm.isNotBlank())AlertDialog(onDismissRequest={confirm=""},title={Text("Confirm production rights")},text={Text("I own or am authorized to submit this episode for review. Submission does not publish it or grant distribution rights.")},confirmButton={TextButton(onClick={val id=confirm;confirm="";act("/episodes/"+id+"/submit","POST",JSONObject().put("rightsConfirmed",true))}){Text("Confirm & submit")}},dismissButton={TextButton(onClick={confirm=""}){Text("Cancel")}})
}
@Composable private fun StudioTile(label:String,detail:String,icon:androidx.compose.ui.graphics.vector.ImageVector,modifier:Modifier,onClick:()->Unit){
    Surface(onClick=onClick,modifier=modifier,shape=RoundedCornerShape(18.dp),color=AddisColors.current.surface){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){Icon(icon,null,tint=Color(0xFFC91D2B));Text(label,style=AddisType.action);Text(detail,style=AddisType.caption,color=AddisColors.current.textMuted)}
    }
}
@Composable private fun StudioProject(p:JSONObject,onClick:()->Unit){
    Surface(onClick=onClick,color=AddisColors.current.surface,shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth()){
        Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Outlined.Movie,null,tint=Color(0xFFC91D2B));Spacer(Modifier.width(12.dp));Column(Modifier.weight(1f)){Text(p.optString("title"),style=AddisType.subtitle);Text(p.optString("genre"),style=AddisType.caption,color=AddisColors.current.textMuted)};Icon(Icons.Outlined.ChevronRight,null)}
    }
}
@Composable private fun StudioInput(label:String,value:String,change:(String)->Unit,max:Int,single:Boolean=true){
    OutlinedTextField(value,{if(it.length<=max)change(it)},label={Text(label)},singleLine=single,minLines=if(single)1 else 3,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp))
}
