package et.addisreel.app

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.core.content.FileProvider
import android.content.ClipData
import android.net.Uri
import java.io.File
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.platform.LocalView
import android.view.HapticFeedbackConstants
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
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
    // The same installation credential is used for scoped playback grants.
    fun guestAuthorization(context:Context):String = "Bearer "+key(context)
    fun playbackAuthorization(context:Context):String = ViewerAccountApi.authorization(context) ?: guestAuthorization(context)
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
        require(path.startsWith("/v1/social/")||path=="/v1/viewer/profile")
        val connection=URL(origin+path).openConnection() as HttpURLConnection
        try{
            connection.instanceFollowRedirects=false
            connection.connectTimeout=6000;connection.readTimeout=7000
            connection.requestMethod=method
            connection.setRequestProperty("Accept","application/json")
            val session=ViewerAccountApi.authorization(context)
            if(session!=null)connection.setRequestProperty("Authorization",session)
            else if(method!="GET")throw IllegalStateException("Sign in to continue")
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
    var likeBusy by mutableStateOf(false)
    var saveBusy by mutableStateOf(false)
    val busy:Boolean get()=likeBusy||saveBusy
    var commentsOpen by mutableStateOf(false)
    var shareOpen by mutableStateOf(false)
    var outgoing by mutableIntStateOf(0)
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
@Composable internal fun rememberSocialAction(state:CinemaSocialState,series:String,episode:Int,onSave:(Boolean)->Unit,registered:Boolean,onRequireAccount:()->Unit):(String,Boolean)->Unit{
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val latestSave by rememberUpdatedState(onSave)
    val view=LocalView.current
    return {action,active->
        if(!registered)onRequireAccount()
        else if(series.isNotBlank()&&!(if(action=="like")state.likeBusy else state.saveBusy)){
            val previous=state.summary
            if(action=="like")state.likeBusy=true else state.saveBusy=true
            state.revision++
            if(action=="like"&&previous!=null)state.summary=previous.copy(liked=active,likes=(previous.likes+(if(active&&!previous.liked)1 else if(!active&&previous.liked)-1 else 0)).coerceAtLeast(0))
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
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
                }finally{if(action=="like")state.likeBusy=false else state.saveBusy=false}
            }
        }
    }
}
@Composable internal fun CinemaActionRail(state:CinemaSocialState,series:String,episode:Int,title:String,saved:Boolean,onLike:()->Unit,onSave:()->Unit,modifier:Modifier=Modifier,compact:Boolean=false,savePending:Boolean=false,onEpisodes:()->Unit={},remainingEpisodes:Int=0,includeEpisodes:Boolean=true){
    val actions:@Composable (androidx.compose.ui.unit.Dp)->Unit={width->
        val liked=state.summary?.liked==true
        RailAction(if(liked)Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,state.summary?.likes?.let(::shortCount)?:"Like",if(liked)"Unlike episode" else "Like episode",if(liked)Color(0xFFFF3B46) else Color.White,series.isNotBlank()&&!state.likeBusy,onLike,width)
        RailAction(Icons.Filled.ChatBubbleOutline,state.summary?.comments?.let{shortCount(it+state.outgoing)}?:"Chat","Open comments",Color.White,series.isNotBlank(),{state.commentsOpen=true},width)
        RailAction(Icons.Filled.Share,"Share","Share movie",Color.White,series.isNotBlank(),{state.shareOpen=true},width)
        RailAction(if(saved)Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,if(saved)"Saved" else "Save",if(saved)"Remove saved story" else "Save story",if(saved)AddisCinema.accent else Color.White,!savePending,onSave,width)
        if(includeEpisodes)CinemaEpisodesDockAction(onEpisodes,remainingEpisodes,width)
    }
    if(compact)BoxWithConstraints(modifier.fillMaxWidth()){val width=minOf(PrestigePolicy.railWidth.dp,maxWidth/(if(includeEpisodes)5 else 4));Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){actions(width)}}
    else Column(modifier.width(PrestigePolicy.railWidth.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(PrestigePolicy.railGap.dp)){actions(PrestigePolicy.railWidth.dp)}
}
@Composable internal fun CinemaEpisodesDockAction(onEpisodes:()->Unit,remainingEpisodes:Int,width:androidx.compose.ui.unit.Dp=PrestigePolicy.railWidth.dp,compactDock:Boolean=false){
    if(!compactDock){
        RailAction(Icons.Filled.VideoLibrary,"Episodes","Browse episodes; $remainingEpisodes remaining",Color.White,true,onEpisodes,width)
    }else{
        val view=LocalView.current
        Column(Modifier.width(width).fillMaxHeight()
            .semantics(mergeDescendants=true){contentDescription="Browse episodes; $remainingEpisodes remaining"}
            .clickable(role=Role.Button){view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);onEpisodes()},
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
            ThinRailGlyph(Icons.Filled.VideoLibrary,Color.White,Modifier.background(Color.White.copy(alpha=.1f),RoundedCornerShape(11.dp)).padding(8.dp).size(21.dp))
        }
    }
}
internal fun shortCount(n:Long):String=when{
    n<1000->n.toString()
    n<1_000_000->String.format(java.util.Locale.ROOT,"%.1fK",n/1000.0).replace(".0K","K")
    else->String.format(java.util.Locale.ROOT,"%.1fM",n/1_000_000.0).replace(".0M","M")
}
/** Animates only icon content so the native touch target, ripple and semantics stay stable. */
@Composable internal fun SignatureIconButton(
    onClick:()->Unit,
    modifier:Modifier=Modifier,
    enabled:Boolean=true,
    selected:Boolean=false,
    haptic:Boolean=false,
    content:@Composable ()->Unit
){
    val source=remember{MutableInteractionSource()}
    val pressed by source.collectIsPressedAsState()
    val reduced=AddisMotion.isReduced()
    val view=LocalView.current
    val target=when{reduced->1f;pressed&&enabled->.90f;selected->1.07f;else->1f}
    val scale by animateFloatAsState(target,animationSpec=if(reduced)snap() else tween(if(pressed)90 else 160,easing=FastOutSlowInEasing),label="Signature icon feedback")
    IconButton(onClick={if(haptic)view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);onClick()},modifier=modifier,enabled=enabled,interactionSource=source){
        Box(Modifier.graphicsLayer{scaleX=scale;scaleY=scale},contentAlignment=Alignment.Center){content()}
    }
}
@Composable private fun RailAction(icon:androidx.compose.ui.graphics.vector.ImageVector,label:String,description:String,tint:Color,enabled:Boolean,onClick:()->Unit,width:androidx.compose.ui.unit.Dp){
    val active=icon==Icons.Filled.Favorite||icon==Icons.Filled.Bookmark
    val source=remember{MutableInteractionSource()}
    val pressed by source.collectIsPressedAsState()
    val reduced=AddisMotion.isReduced()
    val view=LocalView.current
    val scale by animateFloatAsState(if(!reduced&&pressed&&enabled).90f else 1f,animationSpec=if(reduced)snap() else tween(if(pressed)90 else 160),label="Rail touch")
    Column(Modifier.width(width).heightIn(min=PrestigePolicy.railActionHeight.dp)
        .semantics(mergeDescendants=true){contentDescription=description;selected=active}
        .clickable(interactionSource=source,indication=null,enabled=enabled,role=Role.Button){
            if(icon!=Icons.Filled.Favorite&&icon!=Icons.Filled.FavoriteBorder)view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onClick()
        }.padding(vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
        val pop=remember{androidx.compose.animation.core.Animatable(1f)}
        var wasActive by remember{mutableStateOf(active)}
        LaunchedEffect(active,reduced){
            val rising=active&&!wasActive
            wasActive=active
            if(rising&&!reduced){
                pop.snapTo(.78f)
                pop.animateTo(1.16f,tween(125))
                pop.animateTo(1f,tween(155))
            }else pop.snapTo(1f)
        }
        Box(Modifier.size(34.dp).graphicsLayer{scaleX=scale*pop.value;scaleY=scale*pop.value}
            .background(if(active)tint.copy(alpha=.21f) else Color.Black.copy(alpha=.27f),CircleShape)
            .border(.7.dp,if(active)tint.copy(alpha=.6f) else Color.White.copy(alpha=.16f),CircleShape),contentAlignment=Alignment.Center){
            ThinRailGlyph(icon,if(enabled)tint else tint.copy(alpha=.65f),Modifier.size(23.dp))
        }
        Spacer(Modifier.height(2.dp))
        Text(label,color=Color.White,style=AddisType.caption.copy(fontSize=11.sp,lineHeight=13.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold,shadow=Shadow(Color.Black.copy(alpha=.85f),Offset(0f,1f),3f)),maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}
/** Optically balanced medium-weight outlines with fully filled selected states. */
@Composable private fun ThinRailGlyph(icon:androidx.compose.ui.graphics.vector.ImageVector,tint:Color,modifier:Modifier){
    Canvas(modifier){
        val unit=size.width/24f
        scale(unit,unit,pivot=Offset.Zero){
            val outline=Stroke(width=1.85f,cap=StrokeCap.Round,join=StrokeJoin.Round)
            when(icon){
                Icons.Filled.Favorite,Icons.Filled.FavoriteBorder->{
                    val shape=Path().apply{
                        moveTo(12f,21f);cubicTo(9f,18.4f,2f,13.5f,2f,8.2f)
                        cubicTo(2f,2.5f,8.6f,1.3f,12f,6.1f)
                        cubicTo(15.4f,1.3f,22f,2.5f,22f,8.2f)
                        cubicTo(22f,13.5f,15f,18.4f,12f,21f);close()
                    }
                    if(icon==Icons.Filled.Favorite)drawPath(shape,tint) else drawPath(shape,tint,style=outline)
                }
                Icons.Filled.ChatBubbleOutline->{
                    val shape=Path().apply{
                        moveTo(4f,19f);lineTo(5.2f,15.9f)
                        cubicTo(1f,11f,3.2f,3f,12f,3f)
                        cubicTo(24f,3f,25f,18.5f,12f,19f)
                        lineTo(8.3f,18.5f);lineTo(4f,21f);close()
                    }
                    drawPath(shape,tint,style=outline)
                    for(x in listOf(8f,12f,16f))drawCircle(tint,1.04f,Offset(x,11.2f))
                }
                Icons.Filled.Share->{
                    val arrow=Path().apply{
                        moveTo(2.5f,19.6f)
                        cubicTo(3.5f,11f,7.5f,7.8f,14f,7.6f)
                        lineTo(14f,3.4f);lineTo(22f,11.1f);lineTo(14f,18.5f);lineTo(14f,14.2f)
                        cubicTo(9f,14f,5.4f,15.5f,2.5f,19.6f);close()
                    }
                    drawPath(arrow,tint,style=outline)


                }
                Icons.Filled.VideoLibrary->{
                    val back=Path().apply{moveTo(3f,8f);lineTo(3f,21f);lineTo(17f,21f)}
                    val front=Path().apply{moveTo(7f,3f);lineTo(21f,3f);lineTo(21f,17f);lineTo(7f,17f);close()}
                    val play=Path().apply{moveTo(12f,7f);lineTo(17f,10f);lineTo(12f,13f);close()}
                    drawPath(back,tint,style=outline);drawPath(front,tint,style=outline);drawPath(play,tint)
                }
                else->{
                    val shape=Path().apply{moveTo(6f,3f);lineTo(18f,3f);lineTo(18f,21f);lineTo(12f,17f);lineTo(6f,21f);close()}
                    if(icon==Icons.Filled.Bookmark)drawPath(shape,tint) else drawPath(shape,tint,style=outline)
                }
            }
        }
    }
}
private data class ShareDestination(val label:String,val pkg:String)
private val messagingDestinations=listOf(ShareDestination("WhatsApp","com.whatsapp"),ShareDestination("Telegram","org.telegram.messenger"),ShareDestination("Messenger","com.facebook.orca"),ShareDestination("Messages","com.google.android.apps.messaging"))
private val socialDestinations=listOf(ShareDestination("Facebook","com.facebook.katana"),ShareDestination("Instagram","com.instagram.android"),ShareDestination("TikTok","com.zhiliaoapp.musically"),ShareDestination("X","com.twitter.android"),ShareDestination("Snapchat","com.snapchat.android"))

private fun shareTextIntent(subject:String,link:String,pkg:String?=null)=Intent(Intent.ACTION_SEND).apply{
    type="text/plain";putExtra(Intent.EXTRA_SUBJECT,subject);putExtra(Intent.EXTRA_TEXT,"$subject\nWatch on AddisReel\n$link")
    if(pkg!=null)setPackage(pkg)
}
private suspend fun prepareShareArtwork(context:Context,series:String):Uri=withContext(Dispatchers.IO){
    CinemaSocialApi.path(series,1)
    val conn=URL("https://addisreel-catalog.eddieaman475.workers.dev/v1/posters/"+series).openConnection() as HttpURLConnection
    try{
        conn.instanceFollowRedirects=false;conn.connectTimeout=6000;conn.readTimeout=7000
        require(conn.responseCode==200)
        val mime=conn.contentType.orEmpty().substringBefore(';')
        val ext=when(mime){"image/jpeg"->"jpg";"image/png"->"png";"image/webp"->"webp";else->error("No public poster available")}
        val dir=File(context.cacheDir,"share-previews").apply{mkdirs()}
        dir.listFiles()?.filter{System.currentTimeMillis()-it.lastModified()>86400000L}?.forEach{it.delete()}
        val file=File.createTempFile("poster-","."+ext,dir)
        try{
            conn.inputStream.use{input->file.outputStream().use{out->
                val buf=ByteArray(16384);var total=0
                while(true){val n=input.read(buf);if(n<0)break;total+=n;require(total<=5*1024*1024);out.write(buf,0,n)}
                require(total>0)
            }}
            FileProvider.getUriForFile(context,context.packageName+".updates",file)
        }catch(e:Exception){file.delete();throw e}
    }finally{conn.disconnect()}
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun CinemaShareSheet(state:CinemaSocialState,series:String,episode:Int,title:String,posterUrl:String?=null,description:String=""){
    if(!state.shareOpen||series.isBlank())return
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val episodeLink=remember(series,episode){CinemaSocialApi.watchLink(series,episode)}
    var fullSeries by remember(series,episode){mutableStateOf(false)}
    var preparing by remember{mutableStateOf(false)}
    val link=if(fullSeries)CinemaSocialApi.seriesLink(series) else episodeLink
    val subject=if(fullSeries)title else "$title · Episode $episode"
    val sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)
    val reducedMotion=AddisMotion.isReduced()
    var closing by remember{mutableStateOf(false)}
    fun closeShare(){
        if(closing)return
        closing=true
        if(reducedMotion){state.shareOpen=false;return}
        scope.launch{try{sheetState.hide()}finally{state.shareOpen=false}}
    }
    val pm=context.packageManager
    val available=remember(context){(messagingDestinations+socialDestinations).filter{shareTextIntent("","",it.pkg).resolveActivity(pm)!=null}}
    fun send(pkg:String?=null){
        val intent=shareTextIntent(subject,link,pkg)
        try{context.startActivity(if(pkg==null)Intent.createChooser(intent,"Send to friends") else intent);state.shareOpen=false}
        catch(_:android.content.ActivityNotFoundException){
            try{context.startActivity(Intent.createChooser(shareTextIntent(subject,link),"Share AddisReel"));state.shareOpen=false}
            catch(_:Exception){Toast.makeText(context,"No compatible sharing app",Toast.LENGTH_SHORT).show()}
        }
    }
    MaterialTheme(colorScheme=darkColorScheme(primary=OriginCinemaAccent,onPrimary=Color(0xFF101318),secondaryContainer=OriginActionRed,onSecondaryContainer=Color.White,surface=Color(0xFF201D29),onSurface=AddisCinema.text,onSurfaceVariant=AddisCinema.muted),typography=AddisType.material){
        ModalBottomSheet(onDismissRequest={state.shareOpen=false},containerColor=Color(0xFF171820),contentColor=AddisCinema.text,shape=RoundedCornerShape(topStart=24.dp,topEnd=24.dp),sheetState=sheetState,dragHandle=null){
            BoxWithConstraints(Modifier.fillMaxWidth()){
                val height=cinemaShareSheetHeight(maxHeight.value).dp
                val tiny=height<120.dp
                Column(Modifier.fillMaxWidth().height(height)){
                    if(!tiny)Row(Modifier.fillMaxWidth().padding(start=14.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f)){
                            Text("Share",style=AddisType.subtitle,maxLines=1)
                            Text(title,style=AddisScript.style(title,AddisType.caption),color=AddisCinema.muted,maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                        SignatureIconButton(onClick={closeShare()},modifier=Modifier.size(48.dp)){Icon(Icons.Filled.Close,"Close sharing",tint=AddisCinema.text)}
                    }
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=12.dp).padding(bottom=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        if(tiny)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("Share",style=AddisType.subtitle,modifier=Modifier.weight(1f));SignatureIconButton(onClick={closeShare()}){Icon(Icons.Filled.Close,"Close sharing")}}
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            FilterChip(selected=!fullSeries,onClick={fullSeries=false},label={Text("Episode $episode",maxLines=1)},colors=originChipColors())
                            FilterChip(selected=fullSeries,onClick={fullSeries=true},label={Text("Full series",maxLines=1)},colors=originChipColors())
                        }
                        Text("AddisReel friends",style=AddisType.action)
                        Text("In-app messaging is not available yet.",style=AddisType.caption,color=AddisCinema.muted)
                        Text("External messaging",style=AddisType.action)
                        val messaging=available.filter{it in messagingDestinations}
                        if(messaging.isNotEmpty())ShareDestinationStrip(messaging,::send)
                        else ShareRow(Icons.Filled.ChatBubbleOutline,"Messaging apps","Open Android sharing"){send()}
                        HorizontalDivider(color=Color(0xFF394555))
                        Text("Social media",style=AddisType.action)
                        val socials=available.filter{it in socialDestinations}
                        if(socials.isNotEmpty())ShareDestinationStrip(socials,::send)
                        else Text("No compatible listed social apps installed.",style=AddisType.caption,color=AddisCinema.muted)
                        HorizontalDivider(color=Color(0xFF394555))
                        Text("Movie preview",style=AddisType.action)
                Row(Modifier.fillMaxWidth().background(Color(0xFF232933),RoundedCornerShape(16.dp)).padding(8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                    if(posterUrl!=null)AsyncImage(model=posterModel(posterUrl,160,240),contentDescription=null,contentScale=ContentScale.Crop,modifier=Modifier.size(40.dp,56.dp).clip(RoundedCornerShape(8.dp)))
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                        Text(title,style=AddisScript.style(title,AddisType.action),maxLines=2,overflow=TextOverflow.Ellipsis)
                        Text(if(fullSeries)"Full series" else "Episode $episode",style=AddisType.caption,color=AddisCinema.muted)
                        if(description.isNotBlank())Text(description,style=AddisScript.style(description,AddisType.caption),color=AddisCinema.muted,maxLines=2,overflow=TextOverflow.Ellipsis)
                        Text("Watch on AddisReel",style=AddisType.caption,color=AddisCinema.accent)
                    }
                }
                Text("Quick actions",style=AddisType.action)
                ShareRow(Icons.Filled.ContentCopy,"Copy link","Copy the selected watch link"){
                    val clip=context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clip.setPrimaryClip(ClipData.newPlainText("AddisReel",link));state.shareOpen=false
                    Toast.makeText(context,"Link copied",Toast.LENGTH_SHORT).show()
                }
                if(posterUrl!=null)ShareRow(Icons.Filled.Image,if(preparing)"Preparing artwork…" else "Share preview artwork","Send the public poster and watch link"){
                    if(!preparing){preparing=true;scope.launch{
                        try{
                            val uri=prepareShareArtwork(context,series)
                            val intent=shareTextIntent(subject,link).apply{type=context.contentResolver.getType(uri)?:"image/*";putExtra(Intent.EXTRA_STREAM,uri);clipData=ClipData.newUri(context.contentResolver,"AddisReel poster",uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)}
                            context.startActivity(Intent.createChooser(intent,"Share movie artwork"));state.shareOpen=false
                        }catch(e:CancellationException){throw e}catch(_:Exception){Toast.makeText(context,"Artwork unavailable. Sharing the watch link.",Toast.LENGTH_SHORT).show();send()}finally{preparing=false}
                    }}
                }
                ShareRow(Icons.Filled.MoreHoriz,"More apps","Open Android sharing"){send()}
                    }
                }
            }
        }
    }
}
@Composable private fun ShareDestinationStrip(destinations:List<ShareDestination>,onShare:(String)->Unit){
    val context=LocalContext.current
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val columns=(maxWidth.value/64f).toInt().coerceIn(1,5)
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
            destinations.chunked(columns).forEach{group->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    group.forEach{destination->
                        val icon=remember(destination.pkg){runCatching{context.packageManager.getApplicationIcon(destination.pkg).toBitmap(96,96).asImageBitmap()}.getOrNull()}
                        Column(Modifier.weight(1f).heightIn(min=60.dp).clickable{onShare(destination.pkg)}.padding(vertical=3.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)){
                            if(icon!=null)Image(icon,null,modifier=Modifier.size(30.dp)) else Icon(Icons.Filled.Share,null,modifier=Modifier.size(30.dp),tint=AddisCinema.accent)
                            Text(destination.label,style=AddisType.caption,maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                    }
                    repeat(columns-group.size){Spacer(Modifier.weight(1f))}
                }
            }
        }
    }
}
@Composable private fun ShareRow(icon:androidx.compose.ui.graphics.vector.ImageVector,title:String,subtitle:String,onClick:()->Unit){
    Row(Modifier.fillMaxWidth().clickable(onClick=onClick).heightIn(min=48.dp).padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Box(Modifier.size(36.dp).background(Color(0xFF232933),RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){Icon(icon,null,tint=AddisCinema.accent,modifier=Modifier.size(20.dp))}
        Column(Modifier.weight(1f)){Text(title,style=AddisType.action);Text(subtitle,style=AddisType.caption,color=AddisCinema.muted)}
        Icon(Icons.Filled.ChevronRight,null,tint=AddisCinema.muted)
    }
}
/** A strict cap relative to the modal's measured, inset-aware available height. */
internal fun cinemaCommentSheetHeight(availableHeight:Float):Float=availableHeight.coerceAtLeast(0f)*0.5f
/** Share content stays within 35% of the modal’s available inset-aware height. */
internal fun cinemaShareSheetHeight(availableHeight:Float):Float=availableHeight.coerceAtLeast(0f)*0.35f

private data class SocialComment(val id:String,val parent:String,val author:String,val body:String,val status:String,val own:Boolean,val likes:Int,val liked:Boolean,val createdAt:Long,val avatarId:String,val photoToken:String){
    companion object{fun from(j:JSONObject)=SocialComment(j.getString("id"),j.optString("parent_id","").takeUnless{it=="null"}?:"",j.optString("author"),j.getString("body"),j.getString("status"),j.optInt("own")==1,j.optInt("likes"),j.optInt("liked")==1,j.optLong("created_at",0),j.optString("avatar_id","").take(24),j.optString("photo_token","").takeIf{it.matches(Regex("[a-f0-9-]{36}"))}.orEmpty())}
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun CinemaCommentsSheet(state:CinemaSocialState,series:String,episode:Int,registered:Boolean,onRequireAccount:()->Unit){
    // Keep in-flight work and the last page alive for this episode, even while the modal is closed.
    val postScope=rememberCoroutineScope()
    var optimistic by remember(state,registered){mutableStateOf<List<SocialComment>>(emptyList())}
    var serverRows by remember(state,registered){mutableStateOf<List<SocialComment>>(emptyList())}
    var sort by remember(state,registered){mutableStateOf("new")}
    var refresh by remember(state,registered){mutableIntStateOf(0)}
    var draft by remember(state,registered){mutableStateOf("")}
    var reply by remember(state,registered){mutableStateOf<SocialComment?>(null)}
    var edit by remember(state,registered){mutableStateOf<SocialComment?>(null)}
    var pendingId by remember(state,registered){mutableStateOf(UUID.randomUUID().toString())}
    var expandedThreads by remember(state,registered){mutableStateOf(setOf<String>())}
    val pendingCount=optimistic.count{it.status=="sending"}
    SideEffect{state.outgoing=pendingCount}
    if(!state.commentsOpen||series.isBlank())return
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val base=remember(series,episode){CinemaSocialApi.path(series,episode)}
    val identity=remember(context,registered){if(registered)ViewerAccountApi.emailSession(context) else null}
    val localProfile=remember(context,identity){identity?.let{CinemaProfileStore.preferences(context,it.key)}}
    val localName=remember(localProfile){localProfile?.getString("username","").orEmpty().ifBlank{localProfile?.getString("display_name","").orEmpty()}}
    val localAvatar=remember(localProfile){localProfile?.getString("avatar","").orEmpty()}
    val localPhoto=remember(context,localProfile){localProfile?.let{runCatching{CinemaProfileStore.photo(context,it)}.getOrNull()}}
    val displayName:(SocialComment)->String={c->if(c.own&&localName.isNotBlank())localName else c.author.ifBlank{if(c.own)"You" else "Cinema viewer"}}
    var publicIdentity by remember(identity){mutableStateOf<JSONObject?>(null)}
    var sharingProfile by remember{mutableStateOf(false)}
    var confirmProfile by remember{mutableStateOf(false)}
    val palette=AddisColors.current
    val brand=if(palette.isDark)Color(0xFFFF6670) else Color(0xFFC91D2B)
    val inheritedScheme=MaterialTheme.colorScheme


    val rows=remember(serverRows,optimistic){(optimistic+serverRows).distinctBy{it.id}}

    var next by remember{mutableIntStateOf(-1)}



    var loading by remember{mutableStateOf(serverRows.isEmpty())}
    var sending by remember{mutableStateOf(false)}
    var notice by remember{mutableStateOf("")}

    var report by remember{mutableStateOf<SocialComment?>(null)}
    var delete by remember{mutableStateOf<SocialComment?>(null)}


    val composerFocus=remember{FocusRequester()}
    val keyboard=LocalSoftwareKeyboardController.current
    val view=LocalView.current
    val sendInteraction=remember{MutableInteractionSource()}
    val sendPressed by sendInteraction.collectIsPressedAsState()
    val listState=rememberLazyListState()
    var revealId by remember(state){mutableStateOf<String?>(null)}
    var focusRequest by remember{mutableIntStateOf(0)}
    LaunchedEffect(focusRequest){if(focusRequest>0&&registered){composerFocus.requestFocus();keyboard?.show()}}
    // The conversation overlay never owns playback. Preserve the user's play/pause choice.
    var generation by remember(state){mutableIntStateOf(0)}
    suspend fun load(offset:Int){
        val ticket=++generation
        val requestedSort=sort
        val result=CinemaSocialApi.request(context,base+"/comments?sort=$sort&offset=$offset")
        if(ticket!=generation||sort!=requestedSort)return
        val array=result.getJSONArray("comments")
        val page=(0 until minOf(array.length(),100)).mapNotNull{index->array.optJSONObject(index)?.let{runCatching{SocialComment.from(it)}.getOrNull()}}.filter{it.id.isNotBlank()}.distinctBy{it.id}
        serverRows=if(offset==0)page else (serverRows+page).distinctBy{it.id}
        val confirmedIds=page.map{it.id}.toSet()
        optimistic=optimistic.filterNot{it.id in confirmedIds}
        next=if(result.isNull("next"))-1 else result.optInt("next",-1)
    }
    LaunchedEffect(base,sort,refresh){
        if(refresh>0 && serverRows.isNotEmpty())delay(360)
        loading=serverRows.isEmpty()
        try{load(0);notice=""}
        catch(e:CancellationException){throw e}catch(_:Exception){notice="Comments unavailable. Try again."}
        finally{loading=false}
    }
    LaunchedEffect(base,refresh){
        if(refresh>0)delay(420) else if(state.summary!=null)return@LaunchedEffect
        val rev=state.revision
        try{
            val updated=SocialSummary.from(CinemaSocialApi.request(context,base))
            if(rev==state.revision&&!state.busy&&optimistic.none{it.status=="sending"})state.summary=updated
        }catch(e:CancellationException){throw e}catch(_:Exception){}
    }
    LaunchedEffect(identity){if(registered){try{publicIdentity=CinemaSocialApi.request(context,"/v1/viewer/profile").optJSONObject("profile")}catch(e:CancellationException){throw e}catch(_:Exception){}}}
    fun mutate(path:String,method:String,payload:JSONObject?=null,onSuccess:()->Unit={}){
        if(!registered){state.commentsOpen=false;onRequireAccount();return}
        if(sending)return
        sending=true
        scope.launch{
            try{CinemaSocialApi.request(context,base+path,method,payload);if(method=="DELETE")optimistic=optimistic.filterNot{"/comments/"+it.id==path};onSuccess();refresh++}
            catch(e:CancellationException){throw e}catch(_:Exception){notice="Could not complete this action. Try again."}
            finally{sending=false}
        }
    }
    fun sendOptimistic(comment:SocialComment){
        if(!registered || optimistic.any{it.id==comment.id && it.status!="failed"})return
        if(optimistic.count{it.status=="sending"}>=3){notice="Three comments are sending. Try again shortly.";return}
        state.revision++

        optimistic=listOf(comment.copy(status="sending"))+optimistic.filterNot{it.id==comment.id}
        val payload=JSONObject().put("id",comment.id).put("body",comment.body)
        if(comment.parent.isNotBlank())payload.put("parentId",comment.parent)
        postScope.launch{
            try{
                val result=CinemaSocialApi.request(context,base+"/comments","POST",payload)
                val status=result.optString("status","visible")
                val wasPending=optimistic.any{it.id==comment.id}
                optimistic=optimistic.map{if(it.id==comment.id)it.copy(status=status) else it}
                state.revision++
                if(wasPending&&status=="visible")state.summary=state.summary?.let{it.copy(comments=it.comments+1)}
                refresh++
            }catch(e:CancellationException){throw e}
            catch(_:Exception){
                optimistic=optimistic.map{if(it.id==comment.id)it.copy(status="failed") else it}
                refresh++
            }
        }
    }
    MaterialTheme(colorScheme=inheritedScheme.copy(primary=palette.accent,onPrimary=palette.onAccent,surface=palette.surface,onSurface=palette.textPrimary,onSurfaceVariant=palette.textMuted,secondaryContainer=palette.selected,onSecondaryContainer=palette.textPrimary),typography=AddisType.material){
        val sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)
        val reducedMotion=AddisMotion.isReduced()
        val sendScale by animateFloatAsState(if(sendPressed&&!reducedMotion).90f else 1f,animationSpec=if(reducedMotion)snap() else tween(if(sendPressed)90 else 160,easing=FastOutSlowInEasing),label="Send comment feedback")
        var closing by remember{mutableStateOf(false)}
        var sortMenu by remember{mutableStateOf(false)}
        fun closeSheet(){
            if(closing)return
            closing=true
            keyboard?.hide()
            if(reducedMotion){state.commentsOpen=false;return}
            scope.launch{try{sheetState.hide()}finally{state.commentsOpen=false}}
        }
        ModalBottomSheet(onDismissRequest={state.commentsOpen=false},containerColor=palette.background,contentColor=palette.textPrimary,shape=RoundedCornerShape(topStart=26.dp,topEnd=26.dp),sheetState=sheetState,dragHandle=null,scrimColor=palette.scrim.copy(alpha=.30f)){
            // Material3 handles the modal's IME insets. Use its remaining layout
            // constraints, not a cached display height or a second IME padding.
            BoxWithConstraints(Modifier.fillMaxWidth()){
                val keyboardOpen=WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)>0
                val sheetHeight=if(keyboardOpen)maxHeight*.88f else cinemaCommentSheetHeight(maxHeight.value).dp
                val compact=sheetHeight<260.dp
                val tiny=sheetHeight<160.dp
                Column(Modifier.fillMaxWidth().height(sheetHeight)){
                    if(!tiny)Row(Modifier.fillMaxWidth().padding(top=9.dp,bottom=3.dp),horizontalArrangement=Arrangement.Center){Box(Modifier.width(42.dp).height(4.dp).background(palette.border.copy(alpha=.55f),RoundedCornerShape(50)))}
                    if(!tiny)Row(Modifier.fillMaxWidth().padding(start=18.dp,end=8.dp),verticalAlignment=Alignment.CenterVertically){
                        val count=(state.summary?.comments?:serverRows.count{it.status=="visible"}.toLong())+optimistic.count{it.status=="sending"&&serverRows.none{remote->remote.id==it.id}}.toLong()
                        Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Text("Comments",style=AddisType.subtitle.copy(fontSize=18.sp,letterSpacing=(-.45).sp,fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold),color=palette.textPrimary,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,fill=false))
                            if(count>0)Surface(shape=CircleShape,color=brand.copy(alpha=.12f)){Text(shortCount(count),style=AddisType.metadata,color=brand,modifier=Modifier.padding(horizontal=9.dp,vertical=3.dp))}
                        }
                        Box{
                            TextButton(onClick={sortMenu=true},contentPadding=PaddingValues(horizontal=8.dp)){
                                Text(if(sort=="new")"Newest" else "Top",style=AddisType.caption,color=palette.textSecondary,maxLines=1)
                                Icon(Icons.Filled.ExpandMore,"Sort comments",tint=palette.textMuted,modifier=Modifier.size(17.dp))
                            }
                            DropdownMenu(expanded=sortMenu,onDismissRequest={sortMenu=false}){
                                DropdownMenuItem(text={Text(if(sort=="new")"✓ Newest" else "Newest")},onClick={sortMenu=false;if(sort!="new"){serverRows=emptyList();next=-1;sort="new"}})
                                DropdownMenuItem(text={Text(if(sort=="top")"✓ Top comments" else "Top comments")},onClick={sortMenu=false;if(sort!="top"){serverRows=emptyList();next=-1;sort="top"}})
                                DropdownMenuItem(text={Text("Refresh comments")},enabled=!loading,onClick={sortMenu=false;refresh++})
                                if(registered&&localName.isNotBlank())DropdownMenuItem(text={Text("Share cinema profile")},enabled=!sharingProfile,onClick={sortMenu=false;confirmProfile=true})
                            }
                        }
                        IconButton(onClick={closeSheet()},modifier=Modifier.size(48.dp)){Box(Modifier.size(30.dp).background(palette.surface,CircleShape),contentAlignment=Alignment.Center){Icon(Icons.Filled.Close,"Close comments",tint=palette.textPrimary,modifier=Modifier.size(17.dp))}}
                    }
                    if(!compact&&sheetHeight>=330.dp)Text("EPISODE "+episode,style=AddisType.caption.copy(fontSize=10.sp,letterSpacing=1.6.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold),color=brand,modifier=Modifier.padding(start=18.dp,bottom=9.dp))
                HorizontalDivider(color=palette.border.copy(alpha=.16f))

                    val byParent=remember(rows){rows.groupBy{it.parent}}
                    val ids=remember(rows){rows.map{it.id}.toSet()}
                    val roots=remember(rows){rows.filter{it.parent.isBlank()||it.parent !in ids}}
                LaunchedEffect(revealId,roots,notice){
                    val id=revealId?:return@LaunchedEffect
                    val index=roots.indexOfFirst{it.id==id}
                    if(index>=0){
                        listState.requestScrollToItem(index+if(notice.isBlank())0 else 1)
                        revealId=null
                    }
                }
                    LazyColumn(Modifier.fillMaxWidth().weight(1f),state=listState,contentPadding=PaddingValues(horizontal=16.dp,vertical=8.dp)){
                        if(loading&&rows.isEmpty())items(3,key={"comment-placeholder-"+it}){ 
                            Row(Modifier.fillMaxWidth().padding(vertical=9.dp),horizontalArrangement=Arrangement.spacedBy(11.dp)){
                                Box(Modifier.size(38.dp).background(palette.surface,CircleShape))
                                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                    Box(Modifier.width(100.dp).height(10.dp).background(palette.elevated,RoundedCornerShape(8.dp)))
                                    Box(Modifier.fillMaxWidth(.85f).height(12.dp).background(palette.surface,RoundedCornerShape(8.dp)))
                                    Box(Modifier.fillMaxWidth(.48f).height(10.dp).background(palette.surface,RoundedCornerShape(8.dp)))
                                }
                            }
                        }
                        if(notice.isNotBlank())item(key="comment-notice"){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(notice,Modifier.weight(1f),style=AddisType.caption,color=palette.textMuted);TextButton(onClick={refresh++},enabled=!loading){Text("Retry")}}}
                        if(rows.isEmpty()&&!loading&&notice.isBlank())item{
                            Column(Modifier.fillMaxWidth().padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){
                                Box(Modifier.size(48.dp).background(palette.surface,CircleShape),contentAlignment=Alignment.Center){ThinRailGlyph(Icons.Filled.ChatBubbleOutline,brand,Modifier.size(24.dp))}
                                Text("Start the conversation",style=AddisType.subtitle,color=palette.textPrimary)
                                Text("Which moment stayed with you?",style=AddisType.caption,color=palette.textMuted)
                            }
                        }
                
                        items(roots,key={it.id}){root->
                            val children=remember(rows,root.id){val found=mutableListOf<SocialComment>();val seen=mutableSetOf(root.id);val queue=ArrayDeque<SocialComment>();byParent[root.id].orEmpty().forEach{queue.add(it)};while(queue.isNotEmpty()){val child=queue.removeFirst();if(seen.add(child.id)){found.add(child);byParent[child.id].orEmpty().forEach{queue.add(it)}}};found}
                            Column(Modifier.animateItem(fadeInSpec=if(reducedMotion)snap() else tween(180),placementSpec=if(reducedMotion)snap() else tween(220,easing=FastOutSlowInEasing),fadeOutSpec=if(reducedMotion)snap() else tween(120))){
                                PrestigeCommentRow(root,false,sending,displayName(root),if(root.own)localAvatar else root.avatarId,if(root.own)localPhoto else null,onLike={mutate("/comments/${root.id}/like","PUT",JSONObject().put("active",!root.liked))},onReply={if(!registered){state.commentsOpen=false;onRequireAccount()}else{reply=root;edit=null;draft="";pendingId=UUID.randomUUID().toString();focusRequest++}},onEdit={edit=root;reply=null;draft=root.body;focusRequest++},onDelete={delete=root},onReport={report=root},onRetry={sendOptimistic(root)})
                                if(children.isNotEmpty()){
                                    TextButton(onClick={expandedThreads=if(root.id in expandedThreads)expandedThreads-root.id else expandedThreads+root.id},modifier=Modifier.padding(start=48.dp),contentPadding=PaddingValues(horizontal=4.dp)){
                                        Box(Modifier.width(20.dp).height(1.dp).background(palette.border.copy(alpha=.45f)))
                                        Spacer(Modifier.width(7.dp))
                                        Text(if(root.id in expandedThreads)"Hide replies" else "View ${children.size} ${if(children.size==1)"reply" else "replies"}",style=AddisType.action,color=brand)
                                        Icon(if(root.id in expandedThreads)Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,null,tint=palette.textMuted,modifier=Modifier.size(16.dp))
                                    }
                                    AnimatedVisibility(visible=root.id in expandedThreads,enter=if(reducedMotion)EnterTransition.None else fadeIn(tween(160))+expandVertically(tween(220,easing=FastOutSlowInEasing)),exit=if(reducedMotion)ExitTransition.None else fadeOut(tween(120))+shrinkVertically(tween(180,easing=FastOutSlowInEasing))){
                                    Column{children.forEach{c-> key(c.id){
                                        PrestigeCommentRow(c,true,sending,displayName(c),if(c.own)localAvatar else c.avatarId,if(c.own)localPhoto else null,onLike={mutate("/comments/${c.id}/like","PUT",JSONObject().put("active",!c.liked))},onReply={if(!registered){state.commentsOpen=false;onRequireAccount()}else{reply=c;edit=null;draft="";pendingId=UUID.randomUUID().toString();focusRequest++}},onEdit={edit=c;reply=null;draft=c.body;focusRequest++},onDelete={delete=c},onReport={report=c},onRetry={sendOptimistic(c)})
                                    }}}
                                    }
                                }
                                Spacer(Modifier.height(5.dp))
                            }
                        }
                        if(next>=0)item{TextButton(enabled=!loading,onClick={scope.launch{loading=true;try{load(next)}catch(e:CancellationException){throw e}catch(_:Exception){notice="Could not load more comments."}finally{loading=false}}}){Text("Load more comments")}}
                    }
                    HorizontalDivider(color=palette.border.copy(alpha=.18f))
                    Surface(color=palette.background,shadowElevation=0.dp,modifier=Modifier.fillMaxWidth()){
                        Column(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=if(tiny)2.dp else 8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                            AnimatedVisibility(visible=!tiny&&(reply!=null||edit!=null),enter=if(reducedMotion)EnterTransition.None else fadeIn(tween(160))+expandVertically(tween(220,easing=FastOutSlowInEasing)),exit=if(reducedMotion)ExitTransition.None else fadeOut(tween(120))+shrinkVertically(tween(180,easing=FastOutSlowInEasing))){
                            Row(Modifier.fillMaxWidth().background(palette.surface,RoundedCornerShape(12.dp)).padding(start=12.dp),verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f)){
                                    Text(if(edit!=null)"Editing your comment" else "Replying to "+(reply?.let(displayName).orEmpty()),style=AddisType.metadata,color=palette.accent,maxLines=1,overflow=TextOverflow.Ellipsis)
                                    if(!compact&&!tiny)Text((edit?:reply)?.body.orEmpty(),style=AddisType.caption,color=palette.textMuted,maxLines=1,overflow=TextOverflow.Ellipsis)
                                }
                                IconButton(onClick={reply=null;edit=null;draft="";pendingId=UUID.randomUUID().toString()},modifier=Modifier.size(48.dp)){Icon(Icons.Filled.Close,"Cancel edit or reply",modifier=Modifier.size(18.dp))}
                            }
                            }
                            fun submit(){
                                if(draft.isBlank()||sending||!registered)return
                        if(edit==null && optimistic.count{it.status=="sending"}>=3){
                            notice="Three comments are sending. Try again shortly."
                            return
                        }
                                val editing=edit
                                if(editing==null){
                                    val target=reply
                                    val comment=SocialComment(pendingId,target?.id.orEmpty(),localName.ifBlank{"You"},draft.trim(),"sending",true,0,false,System.currentTimeMillis()/1000,localAvatar,"")
                                    if(target!=null){
                                        val ancestors=mutableSetOf<String>();var node:SocialComment?=target
                                        while(node!=null&&ancestors.add(node.id)){val parent=node.parent;node=rows.firstOrNull{it.id==parent}}
                                        expandedThreads=expandedThreads+ancestors
                                    }
                                    sendOptimistic(comment)
                                    draft="";reply=null;edit=null;pendingId=UUID.randomUUID().toString()
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)

                                    if(target==null){revealId=comment.id;listState.requestScrollToItem(0)}
                                    return
                                }
                                val payload=JSONObject().put("body",draft.trim())
                                // Existing comments are edited only after server confirmation.
                                val target=reply
                                mutate("/comments/${editing.id}","POST",payload){
                                    if(target!=null){
                                        val ancestors=mutableSetOf<String>();var node:SocialComment?=target
                                        while(node!=null&&ancestors.add(node.id)){val parent=node.parent;node=rows.firstOrNull{it.id==parent}}
                                        expandedThreads=expandedThreads+ancestors
                                    }
                                    draft="";reply=null;edit=null;pendingId=UUID.randomUUID().toString()
                                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                    keyboard?.hide()
                                    scope.launch{listState.scrollToItem(0)}
                                }
                            }
                    if(registered&&!compact&&!keyboardOpen&&draft.isEmpty()&&edit==null&&reply==null){
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.SpaceEvenly){
                            listOf("❤️","🔥","😂","😮","🥹","👏","💔").forEach{symbol->
                                TextButton(onClick={
                                    draft=symbol
                                    focusRequest++
                                },modifier=Modifier.size(48.dp),contentPadding=PaddingValues(0.dp)){
                                    Text(symbol,fontSize=22.sp)
                                }
                            }
                        }
                    }
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                if(tiny&&(reply!=null||edit!=null))IconButton(onClick={reply=null;edit=null;draft="";pendingId=UUID.randomUUID().toString()},modifier=Modifier.size(48.dp)){Icon(Icons.Filled.Close,"Cancel edit or reply",modifier=Modifier.size(18.dp))}
                                if(!tiny&&registered)Box(Modifier.size(if(compact)30.dp else 36.dp).clip(CircleShape)){
                                    val sharedAvatar=publicIdentity?.optString("avatar_id").orEmpty()
                                    val sharedToken=publicIdentity?.optString("photo_token").orEmpty()
                                    CinemaAvatar(localAvatar.ifBlank{sharedAvatar},localPhoto,0,localName.ifBlank{publicIdentity?.optString("display_name").orEmpty()},Modifier.matchParentSize())
                                    if(localAvatar.isBlank()&&sharedToken.matches(Regex("[a-f0-9-]{36}")))AsyncImage(model="https://addisreel-catalog.eddieaman475.workers.dev/v1/viewer/profile-photo/"+sharedToken,contentDescription="Your profile picture",contentScale=ContentScale.Crop,modifier=Modifier.matchParentSize())
                                }
                                if(!registered)TextButton(onClick={state.commentsOpen=false;onRequireAccount()},modifier=Modifier.weight(1f)){Text("Sign in to comment")} else BasicTextField(value=draft,onValueChange={if(it.length<=500)draft=it},modifier=Modifier.weight(1f).focusRequester(composerFocus),enabled=!sending,textStyle=AddisScript.style(draft,AddisType.description).copy(color=palette.textPrimary),cursorBrush=SolidColor(palette.accent),maxLines=if(tiny)1 else 3,keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send),keyboardActions=KeyboardActions(onSend={submit()}),decorationBox={inner->
                                    Box(Modifier.fillMaxWidth().heightIn(min=48.dp).background(palette.surface,RoundedCornerShape(23.dp)).border(1.dp,if(draft.isNotBlank())brand.copy(alpha=.42f) else palette.border.copy(alpha=.24f),RoundedCornerShape(23.dp)).padding(horizontal=14.dp,vertical=9.dp),contentAlignment=Alignment.CenterStart){
                                        if(draft.isEmpty())Text(if(edit!=null)"Edit comment…" else if(reply!=null)"Reply to "+reply?.let(displayName).orEmpty()+"…" else "What did you think?",style=AddisType.description,color=palette.textMuted,maxLines=1,overflow=TextOverflow.Ellipsis)
                                        inner()
                                    }
                                })
                                FilledIconButton(enabled=registered&&draft.isNotBlank()&&!sending&&(edit!=null||pendingCount<3),onClick={submit()},interactionSource=sendInteraction,modifier=Modifier.size(48.dp),colors=IconButtonDefaults.filledIconButtonColors(containerColor=Color(0xFFD41442),contentColor=Color.White,disabledContainerColor=palette.surface,disabledContentColor=palette.textMuted)){
                                    Crossfade(targetState=sending,animationSpec=if(reducedMotion)snap() else tween(150),label="Comment send state"){busy->
                                        Box(Modifier.size(24.dp).graphicsLayer{scaleX=sendScale;scaleY=sendScale},contentAlignment=Alignment.Center){
                                            if(busy)CircularProgressIndicator(modifier=Modifier.size(18.dp),color=palette.textMuted,strokeWidth=2.dp) else Icon(if(edit!=null)Icons.Filled.Check else Icons.Filled.ArrowUpward,if(edit!=null)"Save comment" else "Post comment",modifier=Modifier.size(20.dp))
                                        }
                                    }
                                }
                            }
                    if(pendingCount>=3&&!tiny)Text("Sending 3 comments…",style=AddisType.caption,color=palette.textMuted)
                            if(draft.length>=450&&!tiny)Text("${draft.length}/500",style=AddisType.caption,color=palette.textMuted,modifier=Modifier.align(Alignment.End))
                        }
                    }
                }
            }
        }
    }
    if(confirmProfile)AlertDialog(onDismissRequest={confirmProfile=false},title={Text("Share your cinema identity?")},text={Text("Your cinema name and selected avatar or optimized picture will appear publicly on your comments. Your email is not shared.")},confirmButton={TextButton(onClick={confirmProfile=false;sharingProfile=true;scope.launch{try{val payload=withContext(Dispatchers.IO){JSONObject().put("display_name",localName).put("avatar_id",localAvatar.takeUnless{it=="photo"&&localPhoto?.isFile!=true}.orEmpty()).apply{if(localAvatar=="photo"&&localPhoto?.isFile==true){require(localPhoto.length() in 1..131072);put("photo_base64",Base64.encodeToString(localPhoto.readBytes(),Base64.NO_WRAP))}}};publicIdentity=CinemaSocialApi.request(context,"/v1/viewer/profile","PUT",payload).optJSONObject("profile");refresh++}catch(e:CancellationException){throw e}catch(_:Exception){notice="Could not share profile. Try again."}finally{sharingProfile=false}}}){Text("Share profile")}},dismissButton={TextButton(onClick={confirmProfile=false}){Text("Cancel")}})
    report?.let{c->AlertDialog(onDismissRequest={report=null},title={Text("Report comment?")},text={Text("Report this public comment for review. You can continue watching.")},confirmButton={TextButton(onClick={report=null;mutate("/comments/${c.id}/report","POST",JSONObject().put("reason","Inappropriate content"))}){Text("Report")}},dismissButton={TextButton(onClick={report=null}){Text("Cancel")}})}
    delete?.let{c->AlertDialog(onDismissRequest={delete=null},title={Text("Delete your comment?")},confirmButton={TextButton(onClick={delete=null;mutate("/comments/${c.id}","DELETE")}){Text("Delete")}},dismissButton={TextButton(onClick={delete=null}){Text("Cancel")}})}
}

private fun commentAge(seconds:Long):String{
    if(seconds<=0)return ""
    val age=(System.currentTimeMillis()/1000-seconds).coerceAtLeast(0)
    return when{age<60->"Just now";age<3600->"${age/60}m";age<86400->"${age/3600}h";else->"${age/86400}d"}
}
@Composable private fun PrestigeCommentRow(c:SocialComment,nested:Boolean,busy:Boolean,authorName:String,avatarChoice:String,photo:File?,onLike:()->Unit,onReply:()->Unit,onEdit:()->Unit,onDelete:()->Unit,onReport:()->Unit,onRetry:()->Unit){
    val palette=AddisColors.current
    var menu by remember(c.id){mutableStateOf(false)}
    Row(Modifier.fillMaxWidth().padding(start=if(nested)32.dp else 0.dp,top=8.dp,bottom=4.dp),verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Box(Modifier.size(if(nested)30.dp else 38.dp).clip(CircleShape)){
            CinemaAvatar(avatarChoice,photo,0,authorName,Modifier.matchParentSize())
            if(c.photoToken.isNotBlank()&&(photo?.isFile!=true||avatarChoice!="photo"))AsyncImage(model="https://addisreel-catalog.eddieaman475.workers.dev/v1/viewer/profile-photo/"+c.photoToken,contentDescription="Profile picture",contentScale=ContentScale.Crop,modifier=Modifier.matchParentSize())
        }
        Column(Modifier.weight(1f)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                Text(authorName,style=AddisScript.style(authorName,AddisType.action).copy(fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold,fontSize=14.sp),color=palette.textPrimary,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,fill=false))
                val age=commentAge(c.createdAt)
                if(age.isNotBlank())Text(age,style=AddisType.caption,color=palette.textMuted,maxLines=1)
                if(c.own&&authorName!="You")Text("You",modifier=Modifier.background(palette.accent.copy(alpha=.12f),RoundedCornerShape(6.dp)).padding(horizontal=5.dp,vertical=2.dp),style=AddisType.caption,color=palette.textPrimary,maxLines=1)
            }
            when(c.status){
                "pending"->Text("Awaiting review",style=AddisType.caption,color=palette.textMuted)
                "sending"->{
                    var slow by remember(c.id){mutableStateOf(false)}
                    LaunchedEffect(c.id){delay(550);slow=true}
                    if(slow)Text("Sending…",style=AddisType.caption,color=palette.textMuted)
                }
                "failed"->Row(verticalAlignment=Alignment.CenterVertically){Text("Not sent",style=AddisType.caption,color=palette.error);TextButton(onClick=onRetry,enabled=!busy){Text("Retry")}}
            }
            if(c.parent.isNotBlank()&&!nested)Text("Reply · earlier comment",style=AddisType.caption,color=palette.textMuted)
            Text(c.body,modifier=Modifier.padding(top=5.dp),style=AddisScript.style(c.body,AddisType.description).copy(fontSize=15.sp,lineHeight=22.sp),color=palette.textPrimary)
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(2.dp)){
                if(c.status=="visible")TextButton(onClick=onReply,enabled=!busy,contentPadding=PaddingValues(horizontal=0.dp)){Text("Reply",style=AddisType.caption.copy(fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold),color=palette.textMuted)}
                if(c.status!="sending"&&c.status!="failed")Box{
                    IconButton(onClick={menu=true},modifier=Modifier.size(48.dp)){Icon(Icons.Filled.MoreHoriz,"Comment options",tint=palette.textMuted,modifier=Modifier.size(20.dp))}
                    DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                        if(c.own){
                            DropdownMenuItem(text={Text("Edit")},onClick={menu=false;onEdit()})
                            DropdownMenuItem(text={Text("Delete")},onClick={menu=false;onDelete()})
                        }else if(c.status=="visible")DropdownMenuItem(text={Text("Report")},onClick={menu=false;onReport()})
                    }
                }
            }
        }
        if(c.status=="visible")Column(horizontalAlignment=Alignment.CenterHorizontally){
            SignatureIconButton(onClick=onLike,enabled=!busy,selected=c.liked,haptic=true,modifier=Modifier.size(48.dp)){Icon(if(c.liked)Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,if(c.liked)"Unlike comment" else "Like comment",tint=if(c.liked)if(palette.isDark)Color(0xFFFF667E) else Color(0xFFC91D2B) else palette.textMuted,modifier=Modifier.size(22.dp))}
            if(c.likes>0)Text(shortCount(c.likes.toLong()),style=AddisType.caption,color=palette.textMuted,modifier=Modifier.padding(bottom=3.dp))
        }
    }
}
