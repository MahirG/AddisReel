package et.addisreel.app

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.UUID

internal object CinemaSocialApi {
    private const val origin="https://addisreel-catalog.eddieaman475.workers.dev"
    // An installation credential, encrypted at rest with a non-exportable Android Keystore key.
    @Synchronized private fun key(context:Context):String {
        val prefs=context.getSharedPreferences("viewer_social_identity",Context.MODE_PRIVATE)
        val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        val alias="addisreel_social_installation_v1"
        val existing=store.getKey(alias,null) as? SecretKey
        val secret=existing?:KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
        val sealed=prefs.getString("sealed_key",null)
        if(sealed!=null){
            val parts=sealed.split(":")
            check(parts.size==2){"Viewer identity unavailable"}
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,secret,GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)))
            val value=String(cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),Charsets.UTF_8)
            check(value.matches(Regex("[a-f0-9]{64}")))
            return value
        }
        val value=prefs.getString("key",null)?.takeIf{it.matches(Regex("[a-f0-9]{64}"))}
            ?:ByteArray(32).also{SecureRandom().nextBytes(it)}.joinToString(""){"%02x".format(it.toInt() and 255)}
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,secret)
        val encrypted=Base64.encodeToString(cipher.iv,Base64.NO_WRAP)+":"+Base64.encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)),Base64.NO_WRAP)
        check(prefs.edit().putString("sealed_key",encrypted).remove("key").commit()){"Viewer identity unavailable"}
        return value
    }
    fun path(series:String,episode:Int):String {
        require(series.matches(Regex("[a-z0-9][a-z0-9-]{0,63}"))&&episode in 1..999999)
        return "/v1/social/$series/$episode"
    }
    fun watchLink(series:String,episode:Int):String {
        path(series,episode)
        return "$origin/watch/$series/$episode"
    }
    fun seriesLink(series:String):String {path(series,1);return "$origin/watch/$series"}
    suspend fun request(context:Context,path:String,method:String="GET",payload:JSONObject?=null):JSONObject=withContext(Dispatchers.IO){
        require(path.startsWith("/v1/social/"))
        val connection=URL(origin+path).openConnection() as HttpURLConnection
        try{
            connection.instanceFollowRedirects=false
            connection.connectTimeout=6000;connection.readTimeout=7000
            connection.requestMethod=method
            connection.setRequestProperty("Accept","application/json")
            connection.setRequestProperty("Authorization","Bearer "+key(context))
            if(payload!=null){connection.doOutput=true;connection.setRequestProperty("Content-Type","application/json");connection.outputStream.use{it.write(payload.toString().toByteArray(Charsets.UTF_8))}}
            val code=connection.responseCode
            if(code !in 200..299)throw IllegalStateException(if(code==429)"Please try again shortly." else "Could not complete this action.")
            val result=connection.inputStream.bufferedReader(Charsets.UTF_8).use{it.readText()}
            JSONObject(result)
        }finally{connection.disconnect()}
    }
}
internal data class SocialSummary(val likes:Long,val comments:Long,val liked:Boolean,val saved:Boolean){
    companion object{fun from(j:JSONObject)=SocialSummary(j.getLong("likes"),j.getLong("comments"),j.getBoolean("liked"),j.getBoolean("saved"))}
}
internal class CinemaSocialState {
    var summary by mutableStateOf<SocialSummary?>(null)
    var busy by mutableStateOf(false)
    var commentsOpen by mutableStateOf(false)
    var revision by mutableIntStateOf(0)
}
@Composable internal fun rememberCinemaSocial(series:String,episode:Int,loading:Boolean):CinemaSocialState{
    val context=LocalContext.current
    val state=remember(series,episode){CinemaSocialState()}
    LaunchedEffect(series,episode,loading){
        if(series.isNotBlank()&&!loading){
            while(true){
                if(!state.busy&&!state.commentsOpen){
                    val revision=state.revision
                    try{
                        val confirmed=SocialSummary.from(CinemaSocialApi.request(context,CinemaSocialApi.path(series,episode)))
                        if(!state.busy&&revision==state.revision)state.summary=confirmed
                    }catch(e:CancellationException){throw e}catch(_:Exception){}
                }
                delay(30_000)
            }
        }
    }
    return state
}
@Composable internal fun rememberSocialAction(state:CinemaSocialState,series:String,episode:Int,onSave:(Boolean)->Unit):(String,Boolean)->Unit{
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val latestSave by rememberUpdatedState(onSave)
    val haptics=LocalHapticFeedback.current
    return {action,active->
        if(series.isNotBlank()&&!state.busy){
            val previous=state.summary
            state.busy=true
            state.revision++
            if(action=="like"&&previous!=null)state.summary=previous.copy(liked=active,likes=(previous.likes+(if(active&&!previous.liked)1 else if(!active&&previous.liked)-1 else 0)).coerceAtLeast(0))
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            scope.launch{
                try{
                    val confirmed=SocialSummary.from(CinemaSocialApi.request(context,CinemaSocialApi.path(series,episode)+"/"+action,"PUT",JSONObject().put("active",active)))
                    state.summary=confirmed
                    if(action=="save")latestSave(confirmed.saved)
                }catch(e:CancellationException){throw e}catch(_:Exception){
                    state.summary=previous
                    val reconciled=try{SocialSummary.from(CinemaSocialApi.request(context,CinemaSocialApi.path(series,episode)))}catch(e:CancellationException){throw e}catch(_:Exception){null}
                    if(reconciled!=null){state.summary=reconciled;if(action=="save")latestSave(reconciled.saved)}
                    if(reconciled==null||(if(action=="like")reconciled.liked else reconciled.saved)!=active)Toast.makeText(context,"Action not confirmed. Try again.",Toast.LENGTH_SHORT).show()
                }finally{state.busy=false}
            }
        }
    }
}
@Composable internal fun CinemaActionRail(state:CinemaSocialState,series:String,episode:Int,title:String,saved:Boolean,onLike:()->Unit,onSave:()->Unit,modifier:Modifier=Modifier,compact:Boolean=false){
    val context=LocalContext.current
    val accent=Color(0xFFD6E2F4)
    var shareOpen by remember(series,episode){mutableStateOf(false)}
    fun share(link:String,subject:String){
        val intent=Intent(Intent.ACTION_SEND).apply{type="text/plain";putExtra(Intent.EXTRA_SUBJECT,subject);putExtra(Intent.EXTRA_TEXT,"$subject\n$link")}
        context.startActivity(Intent.createChooser(intent,"Share AddisReel"))
    }
    val actions:@Composable ()->Unit={
        val liked=state.summary?.liked==true
        RailAction(if(liked)Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,state.summary?.likes?.toString()?:"Like",if(liked)"Unlike episode" else "Like episode",if(liked)Color(0xFFFF667E) else Color.White,series.isNotBlank()&&!state.busy,onLike)
        RailAction(Icons.Filled.ChatBubbleOutline,state.summary?.comments?.toString()?:"Comment","Open comments",Color.White,series.isNotBlank(),{state.commentsOpen=true})
        RailAction(Icons.Filled.Share,"Share","Share movie",Color.White,series.isNotBlank(),{shareOpen=true})
        RailAction(if(saved)Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,"Save",if(saved)"Remove saved story" else "Save story",if(saved)accent else Color.White,!state.busy,onSave)
    }
    if(compact)Row(modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){actions()}
    else Column(modifier.width(64.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)){actions()}
    if(shareOpen)AlertDialog(onDismissRequest={shareOpen=false},title={Text("Share story")},text={Column{
        TextButton(onClick={shareOpen=false;share(CinemaSocialApi.watchLink(series,episode),"$title · Episode $episode")}){Text("Share this episode")}
        TextButton(onClick={shareOpen=false;share(CinemaSocialApi.seriesLink(series),title)}){Text("Share the series")}
        TextButton(onClick={shareOpen=false;val clip=context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager;clip.setPrimaryClip(android.content.ClipData.newPlainText("AddisReel episode",CinemaSocialApi.watchLink(series,episode)));Toast.makeText(context,"Episode link copied",Toast.LENGTH_SHORT).show()}){Text("Copy episode link")}
    }},confirmButton={TextButton(onClick={shareOpen=false}){Text("Close")}})
}
@Composable private fun RailAction(icon:androidx.compose.ui.graphics.vector.ImageVector,label:String,description:String,tint:Color,enabled:Boolean,onClick:()->Unit){
    Column(horizontalAlignment=Alignment.CenterHorizontally){
        val selected=icon==Icons.Filled.Favorite||icon==Icons.Filled.Bookmark
        val scale by animateFloatAsState(if(selected&&!AddisMotion.isReduced())1.10f else 1f,animationSpec=spring(),label="reaction scale")
        IconButton(onClick=onClick,enabled=enabled,modifier=Modifier.size(48.dp)){
            Icon(icon,description,tint=if(enabled)tint else tint.copy(alpha=.5f),modifier=Modifier.size(27.dp).graphicsLayer{scaleX=scale;scaleY=scale})
        }
        Text(label,color=Color.White,style=MaterialTheme.typography.labelSmall,maxLines=1)
    }
}
private data class SocialComment(val id:String,val parent:String,val author:String,val body:String,val status:String,val own:Boolean,val likes:Int,val liked:Boolean){
    companion object{fun from(j:JSONObject)=SocialComment(j.getString("id"),j.optString("parent_id","").takeUnless{it=="null"}?:"",j.optString("author"),j.getString("body"),j.getString("status"),j.optInt("own")==1,j.optInt("likes"),j.optInt("liked")==1)}
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun CinemaCommentsSheet(state:CinemaSocialState,player:ExoPlayer,series:String,episode:Int){
    if(!state.commentsOpen||series.isBlank())return
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val base=remember(series,episode){CinemaSocialApi.path(series,episode)}
    var rows by remember{mutableStateOf<List<SocialComment>>(emptyList())}
    var sort by remember{mutableStateOf("new")}
    var next by remember{mutableIntStateOf(-1)}
    var draft by remember{mutableStateOf("")}
    var reply by remember{mutableStateOf<SocialComment?>(null)}
    var edit by remember{mutableStateOf<SocialComment?>(null)}
    var loading by remember{mutableStateOf(true)}
    var sending by remember{mutableStateOf(false)}
    var notice by remember{mutableStateOf("")}
    var refresh by remember{mutableIntStateOf(0)}
    var report by remember{mutableStateOf<SocialComment?>(null)}
    var delete by remember{mutableStateOf<SocialComment?>(null)}
    var pendingId by remember{mutableStateOf(UUID.randomUUID().toString())}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player){
        val wasPlaying=player.playWhenReady
        player.pause()
        onDispose{if(wasPlaying&&lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))runCatching{if(player.playbackState!=androidx.media3.common.Player.STATE_ENDED)player.play()}}
    }
    suspend fun load(offset:Int){
        val result=CinemaSocialApi.request(context,base+"/comments?sort=$sort&offset=$offset")
        val array=result.getJSONArray("comments")
        val page=List(array.length()){SocialComment.from(array.getJSONObject(it))}
        rows=if(offset==0)page else (rows+page).distinctBy{it.id}
        next=if(result.isNull("next"))-1 else result.optInt("next",-1)
    }
    LaunchedEffect(sort,refresh){
        loading=true
        try{load(0);state.summary=SocialSummary.from(CinemaSocialApi.request(context,base));notice=""}
        catch(e:CancellationException){throw e}catch(_:Exception){notice="Comments unavailable. Try again."}
        finally{loading=false}
    }
    fun mutate(path:String,method:String,payload:JSONObject?=null,onSuccess:()->Unit={}){
        if(sending)return
        sending=true
        scope.launch{
            try{CinemaSocialApi.request(context,base+path,method,payload);onSuccess();refresh++}
            catch(e:CancellationException){throw e}catch(_:Exception){notice="Could not complete this action. Try again."}
            finally{sending=false}
        }
    }
    ModalBottomSheet(onDismissRequest={state.commentsOpen=false},containerColor=Color(0xFF1A1F27),contentColor=Color(0xFFF6F2EA),sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=false)){
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal=16.dp).padding(bottom=12.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Text("Comments",style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
                FilterChip(selected=sort=="new",onClick={sort="new"},label={Text("Newest")})
                Spacer(Modifier.width(6.dp))
                FilterChip(selected=sort=="top",onClick={sort="top"},label={Text("Top")})
            }
            if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(notice.isNotBlank())Text(notice,color=Color(0xFFD6E2F4),style=MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.fillMaxWidth().heightIn(min=100.dp,max=280.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                if(rows.isEmpty()&&!loading)item{Text("Start the conversation.",modifier=Modifier.padding(vertical=16.dp))}
                items(rows,key={it.id}){c->
                    Column(Modifier.fillMaxWidth().padding(start=if(c.parent.isNotBlank())16.dp else 0.dp).background(Color(0xFF232933),RoundedCornerShape(14.dp)).padding(10.dp)){
                        Text(c.author+(if(c.status=="pending")" · Awaiting review" else ""),style=MaterialTheme.typography.labelMedium,color=Color(0xFFD6E2F4))
                        if(c.parent.isNotBlank())Text("Reply",style=MaterialTheme.typography.labelSmall)
                        Text(c.body,style=MaterialTheme.typography.bodyMedium)
                        Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically){
                            if(c.status=="visible"){
                                TextButton(onClick={mutate("/comments/${c.id}/like","PUT",JSONObject().put("active",!c.liked))},enabled=!sending){Text((if(c.liked)"♥ " else "♡ ")+c.likes)}
                                TextButton(onClick={reply=c;edit=null;draft="";pendingId=UUID.randomUUID().toString()}){Text("Reply")}
                            }
                            if(c.own){
                                TextButton(onClick={edit=c;reply=null;draft=c.body}){Text("Edit")}
                                TextButton(onClick={delete=c}){Text("Delete")}
                            }else if(c.status=="visible")TextButton(onClick={report=c}){Text("Report")}
                        }
                    }
                }
                if(next>=0)item{TextButton(enabled=!loading,onClick={scope.launch{loading=true;try{load(next)}catch(e:CancellationException){throw e}catch(_:Exception){notice="Could not load more comments."}finally{loading=false}}}){Text("Load more")}}
            }
            if(reply!=null||edit!=null)Row(verticalAlignment=Alignment.CenterVertically){Text(if(edit!=null)"Editing comment" else "Reply to "+reply?.author,modifier=Modifier.weight(1f));TextButton(onClick={reply=null;edit=null;draft="";pendingId=UUID.randomUUID().toString()}){Text("Cancel")}}
            Row(verticalAlignment=Alignment.CenterVertically){
                OutlinedTextField(value=draft,onValueChange={if(it.length<=500)draft=it},modifier=Modifier.weight(1f),placeholder={Text("Add a comment…")},maxLines=3,enabled=!sending)
                IconButton(enabled=draft.isNotBlank()&&!sending,onClick={
                    val editing=edit
                    val payload=JSONObject().put("body",draft.trim())
                    if(editing==null){payload.put("id",pendingId);reply?.let{payload.put("parentId",it.id)}}
                    mutate(if(editing==null)"/comments" else "/comments/${editing.id}","POST",payload){draft="";reply=null;edit=null;pendingId=UUID.randomUUID().toString()}
                }){Icon(Icons.Filled.Send,"Send comment")}
            }
            Text("Comments are reviewed before appearing publicly.",style=MaterialTheme.typography.labelSmall,color=Color(0xFFB6C3D5))
        }
    }
    report?.let{c->AlertDialog(onDismissRequest={report=null},title={Text("Report comment?")},text={Text("Send this comment to Studio for moderation.")},confirmButton={TextButton(onClick={report=null;mutate("/comments/${c.id}/report","POST",JSONObject().put("reason","Inappropriate content"))}){Text("Report")}},dismissButton={TextButton(onClick={report=null}){Text("Cancel")}})}
    delete?.let{c->AlertDialog(onDismissRequest={delete=null},title={Text("Delete your comment?")},confirmButton={TextButton(onClick={delete=null;mutate("/comments/${c.id}","DELETE")}){Text("Delete")}},dismissButton={TextButton(onClick={delete=null}){Text("Cancel")}})}
}
