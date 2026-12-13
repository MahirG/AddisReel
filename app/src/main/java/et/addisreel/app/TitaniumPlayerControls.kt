package et.addisreel.app

import androidx.activity.compose.BackHandler
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import coil.compose.AsyncImage
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import java.util.Locale

private fun cinemaActivity(context:Context):Activity?{
    var current=context
    while(current is ContextWrapper){
        if(current is Activity)return current
        val next=current.baseContext
        if(next===current)return null
        current=next
    }
    return current as? Activity
}
private fun cinemaBrightness(activity:Activity?,context:Context):Float{
    val override=activity?.window?.attributes?.screenBrightness?:-1f
    return if(override>=0f)override.coerceIn(.03f,1f) else runCatching{
        (Settings.System.getInt(context.contentResolver,Settings.System.SCREEN_BRIGHTNESS,128)/255f).coerceIn(.03f,1f)
    }.getOrDefault(.5f)
}

/** Keep the original mark legible without covering the cast or subtitles. */
@Composable private fun CinemaBrandSignature(modifier:Modifier,animate:Boolean,compact:Boolean){
    val reduced=AddisMotion.isReduced()
    val light=remember{Animatable(0f)}
    LaunchedEffect(animate,reduced){
        light.snapTo(0f)
        if(animate&&!reduced)while(true){
            light.animateTo(1f,tween(530,easing=FastOutSlowInEasing))
            light.animateTo(0f,tween(820,easing=FastOutSlowInEasing))
            delay(11650)
        }
    }
    Box(modifier.clearAndSetSemantics{}.graphicsLayer{
        alpha=.84f+.16f*light.value
        scaleX=1f+.065f*light.value;scaleY=scaleX
    }.size(if(compact)30.dp else 37.dp),contentAlignment=Alignment.Center){
        Canvas(Modifier.matchParentSize()){
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFF153A).copy(alpha=.32f*light.value),Color.Transparent)))
        }
        OriginRibbon(Modifier.fillMaxSize(),1f)
    }
}

/** Borderless cinematic ending. The final video frame remains behind a soft scrim. */
@Composable private fun SignatureFinale(
    title:String,poster:String?,episode:Int,episodes:Int,nextNumber:Int?,autoNext:Boolean,countdown:Int,
    nextTitle:String?,nextGenre:String?,nextPoster:String?,onReplay:()->Unit,onReplaySeries:()->Unit,
    onNext:()->Unit,onAutoNext:()->Unit,onWatchNext:()->Unit,onDiscover:()->Unit
){
    val finalEpisode=nextNumber==null
    val silver=AddisCinema.accent
    if(finalEpisode){
        PremiereFinale(title,nextTitle,nextGenre,nextPoster,onReplaySeries,onWatchNext,onDiscover)
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha=.45f),Color(0xDB101318),Color(0xF5101318))))){
        val compact=maxHeight<520.dp
        val usable=(maxHeight-76.dp).coerceAtLeast(0.dp)
        Column(Modifier.align(Alignment.Center).widthIn(max=440.dp).fillMaxWidth().padding(top=56.dp,bottom=20.dp,start=24.dp,end=24.dp)
            .verticalScroll(rememberScrollState()).heightIn(min=usable),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
            Text("ADDISREEL",style=AddisType.metadata,color=silver)
            Spacer(Modifier.height(if(compact)6.dp else 22.dp))
            Icon(if(finalEpisode)Icons.Default.Replay else Icons.Default.PlayArrow,null,tint=Color.White,modifier=Modifier.size(if(compact)32.dp else 46.dp))
            Spacer(Modifier.height(8.dp))
            Text(if(finalEpisode)"What a journey." else "The story continues.",style=AddisType.headline,color=Color.White,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
            Text(title,style=AddisScript.titleStyle(title,AddisType.subtitle),color=AddisCinema.muted,maxLines=2,overflow=TextOverflow.Ellipsis,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
            Text(if(finalEpisode)"You've completed the series" else "Episode $episode complete",style=AddisType.caption,color=AddisCinema.muted)
            Spacer(Modifier.height(if(compact)4.dp else 12.dp))
            TextButton(onClick=if(finalEpisode)onReplaySeries else onReplay,modifier=Modifier.heightIn(min=48.dp)){
                Icon(Icons.Default.Replay,null,tint=silver,modifier=Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text(if(finalEpisode)"Replay series" else "Replay episode",color=silver)
            }
            Spacer(Modifier.height(if(compact)4.dp else 18.dp))
            HorizontalDivider(color=Color.White.copy(alpha=.16f))
            Spacer(Modifier.height(if(compact)6.dp else 16.dp))
            Text(if(finalEpisode)"YOUR NEXT STORY" else "UP NEXT",style=AddisType.metadata,color=silver,modifier=Modifier.align(Alignment.Start))
            Spacer(Modifier.height(10.dp))
            if(!finalEpisode||nextTitle!=null){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    val image=if(finalEpisode)nextPoster else poster
                    Box(Modifier.size(width=if(compact)44.dp else 60.dp,height=if(compact)62.dp else 84.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha=.09f)),contentAlignment=Alignment.Center){
                        if(image!=null)AsyncImage(model=posterModel(image,160,240),contentDescription=null,contentScale=ContentScale.Crop,modifier=Modifier.matchParentSize())
                        else Icon(Icons.Default.VideoLibrary,null,tint=silver)
                    }
                    Column(Modifier.weight(1f)){
                        val story=if(finalEpisode)nextTitle.orEmpty() else title
                        Text(story,style=AddisScript.titleStyle(story,AddisType.subtitle),color=Color.White,maxLines=2,overflow=TextOverflow.Ellipsis)
                        Text(if(finalEpisode)nextGenre.orEmpty() else "Episode "+nextNumber,style=AddisType.caption,color=AddisCinema.muted,maxLines=1,overflow=TextOverflow.Ellipsis)
                        FilledTonalButton(onClick=if(finalEpisode)onWatchNext else onNext,colors=ButtonDefaults.filledTonalButtonColors(containerColor=OriginActionRed,contentColor=Color.White)){
                            Icon(Icons.Default.PlayArrow,null,modifier=Modifier.size(18.dp));Spacer(Modifier.width(4.dp));Text(if(finalEpisode)"Watch next" else "Next episode")
                        }
                    }
                }
            }
            if(!finalEpisode){
                if(autoNext){
                    Text("Next episode in ${countdown.coerceAtLeast(0)}",style=AddisType.caption,color=AddisCinema.muted)
                    LinearProgressIndicator(progress={(3-countdown).coerceIn(0,3)/3f},modifier=Modifier.fillMaxWidth().height(2.dp),color=silver,trackColor=Color.White.copy(alpha=.15f))
                }
                TextButton(onClick=onAutoNext){Text(if(autoNext)"Pause autoplay" else "Enable autoplay",color=silver)}
            }else{
                TextButton(onClick=onDiscover,modifier=Modifier.heightIn(min=48.dp)){Text("Discover stories",color=silver);Spacer(Modifier.width(6.dp));Icon(Icons.Default.ChevronRight,null,tint=silver,modifier=Modifier.size(18.dp))}
            }
        }
    }
}

/** Poster-first series ending. The recommendation is the actual catalog choice, not a simulated title. */
@Composable private fun PremiereFinale(title:String,nextTitle:String?,nextGenre:String?,nextPoster:String?,
    onReplay:()->Unit,onWatchNext:()->Unit,onDiscover:()->Unit){
    val red=Color(0xFFFF343B)
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
        Color.Black.copy(alpha=.28f),Color(0x99101318),Color(0xF5101318))))){
        val compact=maxHeight<520.dp
        val usable=(maxHeight-64.dp).coerceAtLeast(0.dp)
        val posterHeight=(maxHeight*.43f).coerceIn(170.dp,460.dp)
        Column(Modifier.align(Alignment.TopCenter).widthIn(max=560.dp).fillMaxWidth()
            .padding(top=56.dp,bottom=8.dp,start=16.dp,end=16.dp)
            .verticalScroll(rememberScrollState()).heightIn(min=usable),
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.SpaceBetween){
            Column(Modifier.fillMaxWidth().padding(top=if(compact)4.dp else 22.dp,bottom=8.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    Image(painterResource(R.drawable.ic_addisreel_mark),null,modifier=Modifier.size(24.dp),colorFilter=ColorFilter.tint(Color.White))
                    Text("AddisReel",color=Color.White,fontWeight=FontWeight.Bold,fontSize=15.sp)
                }
                Icon(Icons.Default.Replay,null,tint=Color.White,modifier=Modifier.size(if(compact)24.dp else 38.dp))
                Text("What a journey.",style=AddisType.headline,color=Color.White,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                Text(title,style=AddisScript.titleStyle(title,AddisType.subtitle),color=red,maxLines=2,overflow=TextOverflow.Ellipsis,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                Text("You've completed the series",style=AddisType.caption,color=AddisCinema.muted)
                OutlinedButton(onClick=onReplay,modifier=Modifier.heightIn(min=48.dp),
                    colors=ButtonDefaults.outlinedButtonColors(contentColor=Color.White),
                    border=androidx.compose.foundation.BorderStroke(1.dp,Color.White.copy(alpha=.35f))){
                    Icon(Icons.Default.Replay,null,modifier=Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text("Replay series")
                }
            }
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
                if(!nextTitle.isNullOrBlank()){
                    Text("YOUR NEXT STORY",style=AddisType.metadata,color=Color.White.copy(alpha=.85f),modifier=Modifier.padding(horizontal=4.dp))
                    Box(Modifier.fillMaxWidth().heightIn(min=posterHeight).clip(RoundedCornerShape(22.dp)).background(Color(0xFF1B1A20))){
                        if(nextPoster!=null)AsyncImage(model=posterModel(nextPoster,640,960),contentDescription=null,contentScale=ContentScale.Crop,alignment=Alignment.TopCenter,modifier=Modifier.matchParentSize())
                        else Icon(Icons.Default.Movie,null,tint=Color.White.copy(alpha=.5f),modifier=Modifier.align(Alignment.Center).size(44.dp))
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent,Color(0x33101318),Color(0xE8101318)))))
                        Column(Modifier.fillMaxWidth().heightIn(min=posterHeight).padding(16.dp),
                            verticalArrangement=Arrangement.Bottom,horizontalAlignment=Alignment.Start){
                            Text(nextTitle,style=AddisScript.titleStyle(nextTitle,AddisType.headline),color=red,maxLines=2,overflow=TextOverflow.Ellipsis)
                            if(!nextGenre.isNullOrBlank())Text(nextGenre,style=AddisType.caption,color=Color.White.copy(alpha=.85f),maxLines=1,overflow=TextOverflow.Ellipsis)
                            Spacer(Modifier.height(10.dp))
                            Button(onClick=onWatchNext,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),
                                shape=RoundedCornerShape(24.dp),colors=ButtonDefaults.buttonColors(containerColor=OriginActionRed,contentColor=Color.White)){
                                Icon(Icons.Default.PlayArrow,null,modifier=Modifier.size(20.dp));Spacer(Modifier.width(6.dp));Text("Watch next",fontWeight=FontWeight.SemiBold)
                            }
                        }
                    }
                }
                TextButton(onClick=onDiscover,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){
                    Text("Discover stories",color=AddisCinema.accent);Spacer(Modifier.width(6.dp));Icon(Icons.Default.ChevronRight,null,tint=AddisCinema.accent,modifier=Modifier.size(18.dp))
                }
            }
        }
    }
}

private fun timeLabel(ms:Long):String {
    return PrestigePolicy.timeLabel(ms)
}

/** Independent overlay planes. Only the timeline observes the playback clock. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun TitaniumPlayerControls(
    player:ExoPlayer,registered:Boolean,onRequireAccount:()->Unit, sleepDeadline:Long=0L,onSleepTimer:(Int)->Unit={}, episode:Int, episodes:Int, cinema:Boolean,
    title:String, genre:String, description:String, seriesId:String, posterUrl:String?, saved:Boolean, onSave:(Boolean)->Unit,onDetails:()->Unit,
    loading:Boolean, ended:Boolean, nextCountdown:Int, onReplay:()->Unit, savePending:Boolean,
    finaleTitle:String?,finaleGenre:String?,finalePoster:String?,onFinaleNext:()->Unit,onFinaleDiscover:()->Unit,onReplaySeries:()->Unit,
    onOverlayChanged:(Boolean)->Unit, onSubtitleInset:(Float)->Unit,
    quality:String, speed:Float, subtitles:Boolean, fill:Boolean, autoNext:Boolean,
    onCinema:()->Unit, onPrevious:()->Unit,onNext:()->Unit,onEpisodes:()->Unit,
    onQuality:(String)->Unit,onSpeed:(Float)->Unit,onSubtitles:()->Unit,
    onFill:()->Unit,onAutoNext:()->Unit, modifier:Modifier=Modifier,publishedNumbers:List<Int> = (1..episodes).toList()
){
    val nextNumber=publishedNumbers.firstOrNull{it>episode}
    val previousNumber=publishedNumbers.lastOrNull{it<episode}
    val remaining=publishedNumbers.count{it>episode}
    val ordinal=(publishedNumbers.indexOf(episode)+1).coerceAtLeast(1)
    var visible by remember(player){mutableStateOf(true)}
    var interaction by remember(player){mutableIntStateOf(0)}
    var playing by remember(player){mutableStateOf(player.isPlaying)}
    var wantsPlayback by remember(player){mutableStateOf(player.playWhenReady)}
    var canTogglePlayback by remember(player){mutableStateOf(player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))}
    var resolution by remember(player){mutableIntStateOf(player.videoFormat?.let{minOf(it.width,it.height)}?:0)}
    var dragging by remember(player){mutableStateOf(false)}
    var settings by remember(player){mutableStateOf(false)}
    var touchLocked by remember(player){mutableStateOf(false)}
    var dimLocked by remember(player){mutableStateOf(false)}
    var timerRemaining by remember(sleepDeadline){mutableLongStateOf(0L)}
    LaunchedEffect(sleepDeadline){while(sleepDeadline>0L){timerRemaining=(sleepDeadline-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L);if(timerRemaining==0L)break;delay(1000L)}}
    var burst by remember(player,seriesId,episode){mutableIntStateOf(0)}
    val context=LocalContext.current
    val activity=remember(context){cinemaActivity(context)}
    val audio=remember(context){context.getSystemService(Context.AUDIO_SERVICE) as AudioManager}
    val cinemaPrefs=remember(context){context.getSharedPreferences("addisreel_playback",Context.MODE_PRIVATE)}
    var clean by remember{mutableStateOf(cinemaPrefs.getBoolean("cinema_pure_mode",false))}
    fun setCleanMode(value:Boolean){clean=value;cinemaPrefs.edit().putBoolean("cinema_pure_mode",value).apply()}
    var seekHud by remember(player){mutableStateOf<String?>(null)}
    var seekRevision by remember(player){mutableIntStateOf(0)}
    LaunchedEffect(seekRevision){if(seekRevision>0){delay(850);seekHud=null}}
    var captionLanguage by remember{mutableStateOf(cinemaPrefs.getString("cinema_caption_language","").orEmpty())}
    var captionSize by remember{mutableStateOf(cinemaPrefs.getString("cinema_caption_size","Standard").orEmpty())}
    var captionBackground by remember{mutableStateOf(cinemaPrefs.getString("cinema_caption_background","Soft").orEmpty())}
    var backgroundAudio by remember{mutableStateOf(cinemaPrefs.getBoolean("cinema_background_audio",false))}
    var textTracks by remember(player){mutableStateOf(player.currentTracks.groups.filter{it.type==androidx.media3.common.C.TRACK_TYPE_TEXT}.flatMap{group->(0 until group.length).mapNotNull{group.getTrackFormat(it).language}}.distinct())}
    var adjusting by remember(player){mutableStateOf(false)}
    var levelHud by remember(player){mutableStateOf<PrestigePolicy.Adjustment?>(null)}
    var levelValue by remember(player){mutableFloatStateOf(0f)}
    var levelRevision by remember(player){mutableIntStateOf(0)}
    // Brightness is a window-only override; restore the prior setting on exit.
    DisposableEffect(activity){
        val original=activity?.window?.attributes?.screenBrightness
        onDispose{if(original!=null)activity?.window?.let{window->window.attributes=window.attributes.apply{screenBrightness=original}}}
    }
    LaunchedEffect(adjusting,levelRevision){
        if(!adjusting){delay(1100);levelHud=null}
    }
    val reduced=AddisMotion.isReduced()
    val social=rememberCinemaSocial(seriesId,episode,loading)
    val action=rememberSocialAction(social,seriesId,episode,onSave,registered,onRequireAccount)
    val modalOpen=social.commentsOpen||social.shareOpen||settings
    val overlayOpen=modalOpen||social.busy||savePending
    val silver=AddisCinema.accent
    // Independent motion planes: no player recreation, geometry animation or video relayout.
    val fade=if(reduced)0 else 180
    val enterMs=if(reduced)0 else 240
    val exitMs=if(reduced)0 else 160
    val centerEnter=if(reduced)EnterTransition.None else fadeIn(tween(enterMs))+scaleIn(tween(enterMs,easing=FastOutSlowInEasing),initialScale=.94f)
    val centerExit=if(reduced)ExitTransition.None else fadeOut(tween(exitMs))+scaleOut(tween(exitMs,easing=FastOutSlowInEasing),targetScale=.97f)
    val topEnter=if(reduced)EnterTransition.None else fadeIn(tween(enterMs))+slideInVertically(tween(enterMs,easing=LinearOutSlowInEasing)){ -it/5 }
    val topExit=if(reduced)ExitTransition.None else fadeOut(tween(exitMs))+slideOutVertically(tween(exitMs,easing=FastOutSlowInEasing)){ -it/5 }
    val footerEnter=if(reduced)EnterTransition.None else fadeIn(tween(enterMs))+slideInVertically(tween(enterMs,easing=LinearOutSlowInEasing)){ it/8 }
    val footerExit=if(reduced)ExitTransition.None else fadeOut(tween(exitMs))+slideOutVertically(tween(exitMs,easing=FastOutSlowInEasing)){ it/8 }
    fun interact(){visible=true;interaction++}
    val latestNext by rememberUpdatedState(onNext)
    val latestPrevious by rememberUpdatedState(onPrevious)
    val latestMinimize by rememberUpdatedState(onCinema)
    val currentTap by rememberUpdatedState({
        if(PrestigePolicy.canTogglePlayback(modalOpen,dragging||adjusting,loading,ended,canTogglePlayback)){
            if(player.playWhenReady)player.pause() else player.play()
            interact()
        }
    })
    val currentDoubleTap by rememberUpdatedState<(Float)->Unit>({ fraction ->
        val delta=CinemaBatchPolicy.seekDelta(fraction)
        if(delta!=0L){
            if(!modalOpen&&!dragging&&!adjusting&&!loading&&!ended&&player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)&&player.duration>0){
                player.seekTo(PremiumPlayerPolicy.seekTarget(player.currentPosition,player.duration,delta));seekHud=if(delta<0)"−10 s" else "+10 s";seekRevision++;interact()
            }
        }else if(PrestigePolicy.acceptDoubleTap(modalOpen,dragging||adjusting,loading,ended,seriesId.isNotBlank(),social.likeBusy,social.summary?.liked==true)){
            if(registered)burst++
            action("like",true)
        }
    })
    DisposableEffect(player){
        val listener=object:Player.Listener{
            override fun onEvents(player:Player,events:Player.Events){
                playing=player.isPlaying
                wantsPlayback=player.playWhenReady
                canTogglePlayback=player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)
                textTracks=player.currentTracks.groups.filter{it.type==androidx.media3.common.C.TRACK_TYPE_TEXT}.flatMap{group->(0 until group.length).mapNotNull{group.getTrackFormat(it).language}}.distinct()
            }
            override fun onVideoSizeChanged(videoSize:androidx.media3.common.VideoSize){
                resolution=minOf(videoSize.width,videoSize.height)
            }
        }
        player.addListener(listener)
        onDispose{player.removeListener(listener)}
    }
    LaunchedEffect(visible,interaction,playing,dragging,adjusting,overlayOpen,ended){
        if(visible&&playing&&!dragging&&!adjusting&&!overlayOpen&&!ended){delay(3000);visible=false}
    }
    val latestOverlay by rememberUpdatedState(onOverlayChanged)
    LaunchedEffect(overlayOpen){latestOverlay(overlayOpen)}
    DisposableEffect(player){onDispose{latestOverlay(false)}}
    BackHandler(enabled=touchLocked){touchLocked=false;interact()}
    BackHandler(enabled=!touchLocked&&clean&&!social.commentsOpen&&!social.shareOpen&&!settings){setCleanMode(false);interact()}
    LaunchedEffect(touchLocked){if(touchLocked)onSubtitleInset(.08f)}
    if(touchLocked){
        Box(modifier.fillMaxSize().background(if(dimLocked)Color.Black.copy(alpha=.35f) else Color.Transparent).clickable(indication=null,interactionSource=remember{androidx.compose.foundation.interaction.MutableInteractionSource()}){},
            contentAlignment=Alignment.TopEnd){
            TextButton(onClick={touchLocked=false;interact()},modifier=Modifier.padding(12.dp).background(Color(0xB8101318),RoundedCornerShape(16.dp))){
                Icon(Icons.Default.Lock,null,tint=Color.White);Spacer(Modifier.width(6.dp));Text("Unlock",color=Color.White)
            }
        }
    }else BoxWithConstraints(modifier.fillMaxSize()){
        val showStory=!clean&&!ended
        val geometry=PrestigePolicy.geometry(maxWidth.value,maxHeight.value,LocalDensity.current.fontScale,showStory)
        val wideShort=geometry.wideShort
        val compact=geometry.compact
        val roomForCaptions=maxWidth>=350.dp
        val controlVisible=(visible||ended)&&!loading
        val edge=PrestigePolicy.edgeInset.dp
        val density=LocalDensity.current
        var occupiedBottomPx by remember(maxWidth,maxHeight,density.fontScale){mutableIntStateOf(0)}
        var timelineHeightPx by remember(maxWidth,maxHeight,density.fontScale){mutableIntStateOf(0)}
        var headerHeightPx by remember(maxWidth,maxHeight,density.fontScale){mutableIntStateOf(0)}
        val brandTop=(if(headerHeightPx>0)with(density){headerHeightPx.toDp()} else 56.dp)+2.dp
        val volumeBottom=if(occupiedBottomPx>0)
            PrestigePolicy.measuredVolumeBottom(maxHeight.value,with(density){occupiedBottomPx.toDp().value}).dp
            else PrestigePolicy.volumeBottom(maxHeight.value,compact,geometry.footerBottom).dp
        LaunchedEffect(showStory,compact,subtitles,timelineHeightPx,maxHeight,density){
            val timelineDp=with(density){timelineHeightPx.toDp().value}
            onSubtitleInset(ImmersionPolicy.subtitleInset(showStory,maxHeight.value,timelineDp,geometry.subtitleInset))
        }
        Box(Modifier.matchParentSize().semantics{contentDescription=if(wantsPlayback)"Pause movie" else "Play movie";role=Role.Button;onClick{currentTap();true}}
            .pointerInput(player,seriesId,episode){detectTapGestures(onTap={currentTap()},onDoubleTap={point->currentDoubleTap(point.x/size.width.coerceAtLeast(1))})}
            .pointerInput(player,seriesId,episode,publishedNumbers,modalOpen,loading,ended,activity,audio,volumeBottom,cinema){
                if(modalOpen||loading||ended)return@pointerInput
                try{
                    awaitEachGesture{
                        val down=awaitFirstDown(requireUnconsumed=false)
                        var initial=Offset.Zero
                        val slop=awaitTouchSlopOrCancellation(down.id){change,over->
                            initial=over
                            change.consume()
                        } ?: return@awaitEachGesture
                        val direction=slop.position-down.position
                        // The starting touch position, not the current finger position, owns the gesture.
                        val axis=PrestigePolicy.adjustment(direction.x,direction.y,down.position.x,down.position.y,size.width.toFloat(),size.height.toFloat(),volumeBottom.toPx())
                        if(axis==PrestigePolicy.Adjustment.NONE)return@awaitEachGesture
                        var total=0f
                        val max=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val base=when(axis){
                            PrestigePolicy.Adjustment.VOLUME->audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()/max
                            PrestigePolicy.Adjustment.BRIGHTNESS->cinemaBrightness(activity,context)
                            else->0f
                        }
                        adjusting=true
                        levelHud=null
                        fun update(delta:Offset){
                            when(axis){
                                PrestigePolicy.Adjustment.VOLUME->{
                                    total-=delta.y
                                    val value=(PrestigePolicy.adjustedLevel(base,total,size.height*.50f)*max).roundToInt().coerceIn(0,max)
                                    if(value!=audio.getStreamVolume(AudioManager.STREAM_MUSIC))runCatching{audio.setStreamVolume(AudioManager.STREAM_MUSIC,value,0)}
                                    levelValue=audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()/max
                                    levelHud=axis
                                }
                                PrestigePolicy.Adjustment.BRIGHTNESS->{
                                    total+=delta.x
                                    val value=PrestigePolicy.adjustedLevel(base,total,size.width*.85f,.03f)
                                    activity?.window?.let{window->window.attributes=window.attributes.apply{screenBrightness=value}}
                                    levelValue=value
                                    levelHud=axis
                                }
                                PrestigePolicy.Adjustment.EPISODE->total+=delta.y
                                PrestigePolicy.Adjustment.NONE->Unit
                            }
                        }
                        try{
                            update(initial)
                            val completed=drag(slop.id){change->
                                val delta=change.positionChange()
                                change.consume()
                                update(delta)
                            }
                            if(completed&&axis==PrestigePolicy.Adjustment.EPISODE){
                                val threshold=ImmersionPolicy.swipeThreshold(size.height.toFloat(),density.density)
                                if(ImmersionPolicy.minimizeSwipe(cinema,total,threshold,down.position.x,size.width.toFloat()))latestMinimize()
                                else when(PrestigePolicy.episodeStep(total,threshold,ordinal,publishedNumbers.size)){
                                    1->latestNext()
                                    -1->latestPrevious()
                                }
                            }
                        }finally{adjusting=false;levelRevision++}
                    }
                }finally{adjusting=false;levelHud=null}
            })
        // Keep the center playback cluster centered, independent of editorial height.
        AnimatedVisibility(ended&&!modalOpen,Modifier.matchParentSize(),enter=fadeIn(tween(if(reduced)0 else 380)),exit=fadeOut(tween(fade))){
            SignatureFinale(title,posterUrl,episode,episodes,nextNumber,autoNext,nextCountdown,finaleTitle,finaleGenre,finalePoster,
                onReplay,onReplaySeries,onNext,onAutoNext,onFinaleNext,onFinaleDiscover)
        }
        if(!ended) AnimatedVisibility(controlVisible&&!modalOpen,Modifier.align(Alignment.Center).padding(bottom=geometry.controlBottom.dp),enter=centerEnter,exit=centerExit){
            // Visual only: the common video gesture surface handles both single and double taps.
            // Keeping this glyph non-interactive avoids swallowing a double tap over the center.
            Icon(if(wantsPlayback)Icons.Default.Pause else Icons.Default.PlayArrow,null,tint=Color.White,modifier=Modifier.size(48.dp))

        }
        AnimatedVisibility((visible||ended)&&!modalOpen,Modifier.align(Alignment.TopCenter),enter=topEnter,exit=topExit){
            Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0x66050912),Color.Transparent))).onSizeChanged{headerHeightPx=it.height}.padding(horizontal=edge-8.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                SignatureIconButton(onClick=onCinema,haptic=true,modifier=Modifier.size(48.dp)){Icon(if(cinema)Icons.Default.ArrowBack else Icons.Default.Fullscreen,if(cinema)"Back to discover" else "Cinema mode",tint=Color.White,modifier=Modifier.size(24.dp))}
                Spacer(Modifier.weight(1f))
                if(!compact&&!ended&&roomForCaptions)SignatureIconButton(haptic=true,selected=subtitles,onClick={onSubtitles();interact()}){
                    Icon(if(subtitles)Icons.Default.ClosedCaption else Icons.Default.ClosedCaptionOff,if(subtitles)"Hide subtitles" else "Show subtitles",tint=if(subtitles)Color(0xFFFF647F) else Color.White)
                }
                if(!ended)SignatureIconButton(haptic=true,onClick={setCleanMode(!clean);interact()}){Icon(if(clean)Icons.Default.Visibility else Icons.Default.VisibilityOff,if(clean)"Show story information" else "Pure cinema",tint=Color.White)}
                if(!ended)SignatureIconButton(haptic=true,onClick={touchLocked=true;interact()}){Icon(Icons.Default.LockOpen,"Lock playback controls",tint=Color.White)}
                SignatureIconButton(haptic=true,onClick={settings=true;interact()}){Icon(Icons.Default.Tune,"Playback settings",tint=Color.White)}
            }
        }
        // Target 8% of player height; preserve a 48dp tap target on short displays.
        val dockHeight=(maxHeight*.08f).coerceIn(if(compact)52.dp else 58.dp,78.dp)
        val showDockTime=maxWidth>=320.dp&&density.fontScale<1.3f
        // Flush rectangular cinema footer, with progress directly on its top edge.
        if(showStory&&!modalOpen){
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged{occupiedBottomPx=it.height},
                horizontalAlignment=Alignment.End){
                CinemaActionRail(social,seriesId,episode,title,saved,
                    onLike={if(!registered)onRequireAccount() else if(!social.likeBusy){if(social.summary?.liked!=true)burst++;action("like",social.summary?.liked!=true)}},
                    onSave={onSave(!saved)},modifier=Modifier.padding(end=if(compact)0.dp else 4.dp),compact=compact,savePending=savePending,
                    onEpisodes=onEpisodes,remainingEpisodes=remaining,includeEpisodes=false)
                PrestigeTimeline(player,!modalOpen,Modifier.fillMaxWidth().onSizeChanged{timelineHeightPx=it.height},onDragging={dragging=it;interact()},previewPoster=posterUrl,
                    dockDetails={current,duration->
                        Row(Modifier.fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color(0xB3090A10),Color(0xF205060B))))
                            .height(dockHeight).padding(start=16.dp,end=4.dp),
                            verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f).then(if(!modalOpen)Modifier.clickable(onClick=onDetails) else Modifier)
                                .padding(end=6.dp),verticalArrangement=Arrangement.spacedBy(1.dp)){
                                Text(title,color=Color(0xFFF7F8FA),style=AddisScript.titleStyle(title,AddisType.subtitle).copy(fontSize=16.sp,lineHeight=20.sp,fontWeight=FontWeight.SemiBold),maxLines=1,overflow=TextOverflow.Ellipsis)
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                    Text("EP $episode",color=Color(0xFFFF8498),style=AddisType.caption.copy(fontWeight=FontWeight.Bold,fontSize=11.sp,lineHeight=14.sp),maxLines=1)
                                Text(genre,color=Color(0xFFD4D7E1),style=AddisType.caption.copy(fontSize=11.sp,lineHeight=14.sp),modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                                    if(showDockTime)Text(timeLabel(current)+" / "+timeLabel(duration),color=Color(0xFFE3E5ED),style=AddisType.caption.copy(fontSize=10.sp,lineHeight=13.sp),maxLines=1)
                                }
                            }
                            CinemaEpisodesDockAction(onEpisodes,remaining,compactDock=true)
                        }
                    })
            }
        }else if(!ended&&controlVisible){
            PrestigeTimeline(player,!modalOpen,Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start=edge,end=edge,bottom=4.dp),onDragging={dragging=it;interact()},previewPoster=posterUrl)
        }
        // Stable screen position leaves gesture zones clear.
        if(!clean&&!ended&&!modalOpen&&maxHeight>=brandTop+36.dp&&maxWidth>=160.dp){
            CinemaBrandSignature(Modifier.align(Alignment.TopStart).padding(start=edge,top=brandTop),
                animate=playing&&!loading,compact=compact)
        }
        AnimatedVisibility(levelHud!=null&&!modalOpen,Modifier.align(Alignment.TopCenter).padding(top=70.dp),enter=fadeIn(tween(fade)),exit=fadeOut(tween(fade))){
            val volume=levelHud==PrestigePolicy.Adjustment.VOLUME
            Row(Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xD9101318)).padding(horizontal=14.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
                Icon(if(volume)Icons.Default.VolumeUp else Icons.Default.BrightnessHigh,null,tint=silver,modifier=Modifier.size(20.dp))
                Text(if(volume)"Volume" else "Brightness",color=Color.White,style=AddisType.caption)
                Box(Modifier.width(64.dp).height(3.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha=.18f))){
                    Box(Modifier.fillMaxHeight().fillMaxWidth(levelValue.coerceIn(0f,1f)).background(silver))
                }
                Text("${(levelValue*100).roundToInt()}%",color=Color.White,style=AddisType.caption)
            }
        }
        AnimatedVisibility(seekHud!=null&&!modalOpen,Modifier.align(Alignment.Center).padding(top=100.dp),enter=fadeIn(tween(fade)),exit=fadeOut(tween(fade))){
            Text(seekHud.orEmpty(),color=Color.White,style=AddisType.subtitle,modifier=Modifier.background(Color(0xC9101318),RoundedCornerShape(12.dp)).padding(horizontal=16.dp,vertical=8.dp))
        }
        if(burst>0&&!modalOpen){
            key(seriesId,episode,burst){PrestigeHeartBurst(Modifier.align(Alignment.Center),reduced){burst=0}}
        }
    }
    if(settings){
        MaterialTheme(colorScheme=darkColorScheme(primary=OriginActionRed,onPrimary=Color.White,surface=Color(0xFF14151B),onSurface=AddisCinema.text,onSurfaceVariant=AddisCinema.muted),typography=AddisType.material){
            ModalBottomSheet(onDismissRequest={settings=false;interact()},containerColor=Color(0xFF101116),contentColor=AddisCinema.text,shape=RoundedCornerShape(topStart=24.dp,topEnd=24.dp),sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
                Column(Modifier.fillMaxWidth().fillMaxHeight(.91f).padding(horizontal=16.dp)){
                    CinemaSheetHeading("Playback settings","Episode $episode  ·  "+quality+"  ·  "+speed.toString().removeSuffix(".0")+"×",onClose={settings=false;interact()})
                    HorizontalDivider(color=Color.White.copy(alpha=.08f))
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top=14.dp,bottom=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                        CinemaPreferenceGroup("Picture & speed"){
                            CinemaPreferenceLabel("Streaming quality",if(resolution>0)"Now playing · ${resolution}p" else null)
                            CinemaPreferenceChoices(listOf("Auto","Data saver","High"),quality,3,onQuality)
                            CinemaPreferenceLabel("Playback speed")
                            CinemaPreferenceChoices(listOf("0.75×","1×","1.25×","1.5×"),when(speed){.75f->"0.75×";1f->"1×";1.25f->"1.25×";1.5f->"1.5×";else->""},4){label->onSpeed(label.removeSuffix("×").toFloat())}
                            CinemaPreferenceToggle("Fill screen",fill,{onFill()})
                            CinemaPreferenceToggle("Autoplay next episode",autoNext,{onAutoNext()})
                        }
                        CinemaPreferenceGroup("Subtitles"){
                            CinemaPreferenceToggle("Show subtitles",subtitles,{onSubtitles()})
                            if(subtitles){
                                Text(if(textTracks.isEmpty())"Subtitle languages depend on available movie tracks." else "Available tracks: "+textTracks.joinToString(", "),style=AddisType.caption,color=AddisCinema.muted)
                                CinemaPreferenceLabel("Language preference")
                                val languages=listOf("" to "Auto","am" to "አማርኛ","om" to "Afaan Oromoo","en" to "English")
                                CinemaPreferenceChoices(languages.map{it.second},languages.firstOrNull{it.first==captionLanguage}?.second.orEmpty(),2){label->
                                    captionLanguage=languages.first{it.second==label}.first
                                    cinemaPrefs.edit().putString("cinema_caption_language",captionLanguage).apply()
                                }
                                CinemaPreferenceLabel("Caption size")
                                CinemaPreferenceChoices(listOf("Small","Standard","Large"),captionSize,3){mode->captionSize=mode;cinemaPrefs.edit().putString("cinema_caption_size",mode).apply()}
                                CinemaPreferenceLabel("Caption background")
                                CinemaPreferenceChoices(listOf("Clear","Soft","Solid"),captionBackground,3){mode->captionBackground=mode;cinemaPrefs.edit().putString("cinema_caption_background",mode).apply()}
                            }
                        }
                        CinemaPreferenceGroup("Audio & sleep timer"){
                            CinemaPreferenceToggle("Background audio",backgroundAudio,{backgroundAudio=it;cinemaPrefs.edit().putBoolean("cinema_background_audio",it).apply()},"For eligible movies only. Playback stops when you close the player.")
                            CinemaPreferenceLabel("Sleep timer",if(sleepDeadline>0L)timeLabel(timerRemaining)+" remaining" else "Off")
                            CinemaPreferenceChoices(listOf("Off","15 min","30 min","60 min","90 min"),if(sleepDeadline==0L)"Off" else "",3){label->onSleepTimer(if(label=="Off")0 else label.substringBefore(" ").toInt())}
                            CinemaPreferenceToggle("Dim locked screen",dimLocked,{dimLocked=it})
                            TextButton(onClick={settings=false;touchLocked=true},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Icon(Icons.Default.Lock,null,modifier=Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text("Lock playback controls",color=Color(0xFFFF9398))}
                        }
                        CinemaPreferenceGroup("Episode navigation"){
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                OutlinedButton(onClick={settings=false;onPrevious()},enabled=previousNumber!=null,modifier=Modifier.weight(1f).heightIn(min=48.dp),shape=RoundedCornerShape(12.dp)){Text("Previous",style=AddisType.action)}
                                OutlinedButton(onClick={settings=false;onNext()},enabled=nextNumber!=null,modifier=Modifier.weight(1f).heightIn(min=48.dp),shape=RoundedCornerShape(12.dp)){Text("Next",style=AddisType.action)}
                            }
                        }
                    }
                    HorizontalDivider(color=Color.White.copy(alpha=.08f))
                    TextButton(onClick={settings=false;interact()},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Done",color=AddisCinema.text,style=AddisType.action)}
                }
            }
        }
    }
    CinemaCommentsSheet(social,seriesId,episode,registered,onRequireAccount)
    CinemaShareSheet(social,seriesId,episode,title,posterUrl,description)
}

@Composable private fun PrestigeHeartBurst(modifier:Modifier,reduced:Boolean,onFinished:()->Unit){
    val progress=remember{Animatable(0f)}
    val latestFinished by rememberUpdatedState(onFinished)
    LaunchedEffect(Unit){
        if(reduced)delay(300) else progress.animateTo(1f,tween(620,easing=LinearEasing))
        latestFinished()
    }
    val p=progress.value
    if(!reduced)Canvas(modifier.size(158.dp)){
        val t=progress.value
        val r=size.minDimension*(.22f+.26f*t)
        repeat(10){i->
            val theta=i*.62831853f+.15f
            val unit=Offset(kotlin.math.cos(theta),kotlin.math.sin(theta))
            drawLine(if(i%2==0)Color(0xFFFF4469) else Color.White,center+unit*r,center+unit*(r+8.dp.toPx()*(1f-t)),strokeWidth=2.dp.toPx(),cap=StrokeCap.Round,alpha=(1f-t)*.91f)
        }
    }
    Icon(Icons.Default.Favorite,null,tint=Color(0xFFFF2455),modifier=modifier.size(92.dp).graphicsLayer{
        if(!reduced){
            val pop=if(p<.26f).55f+(.65f*p/.26f) else 1.2f-.2f*((p-.26f)/.74f)
            scaleX=pop;scaleY=pop;rotationZ=-10f*(1f-p);translationY=-size.height*.28f*p
            alpha=when{p<.12f->p/.12f;p>.65f->(1f-p)/.35f;else->1f}
        }
    })
}

@Composable private fun PrestigeTimeline(player:ExoPlayer,expanded:Boolean,modifier:Modifier,onDragging:(Boolean)->Unit,reserveDockSpace:Boolean=false,previewPoster:String?=null,dockDetails:(@Composable (Long,Long)->Unit)?=null){
    var position by remember(player){mutableLongStateOf(player.currentPosition.coerceAtLeast(0))}
    var duration by remember(player){mutableLongStateOf(player.duration.coerceAtLeast(0))}
    var buffered by remember(player){mutableLongStateOf(player.bufferedPosition.coerceAtLeast(0))}
    var dragging by remember(player){mutableStateOf(false)}
    var draft by remember(player){mutableFloatStateOf(0f)}
    LaunchedEffect(player){
        while(true){position=player.currentPosition.coerceAtLeast(0);duration=player.duration.coerceAtLeast(0);buffered=player.bufferedPosition.coerceAtLeast(0);delay(250)}
    }
    val latestDragCallback by rememberUpdatedState(onDragging)
    fun cancelDrag(){if(dragging){dragging=false;latestDragCallback(false)}}
    fun seek(fraction:Float):Boolean{
        if(duration<=0||!player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))return false
        val target=(fraction.coerceIn(0f,1f)*duration.toDouble()).toLong().coerceIn(0,duration)
        player.seekTo(target);position=target;return true
    }
    val latestSeek by rememberUpdatedState<(Float)->Boolean>({seek(it)})
    LaunchedEffect(expanded){if(!expanded)cancelDrag()}
    DisposableEffect(player){onDispose{if(dragging)latestDragCallback(false)}}
    val canSeek=duration>0&&player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
    val fraction=PremiumPlayerPolicy.fraction(position,duration)
    val current=if(dragging)(draft*duration.toDouble()).toLong() else position
    val reduced=AddisMotion.isReduced()
    val shown by animateFloatAsState(if(dragging)draft else fraction,animationSpec=if(reduced||dragging)snap() else tween(180,easing=LinearEasing),label="Cinema progress")
    val silver=AddisCinema.accent
    Column(modifier){
        if(dragging&&expanded){
            Row(Modifier.align(Alignment.CenterHorizontally).background(Color(0xE8101318),RoundedCornerShape(10.dp)).padding(6.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                if(previewPoster!=null)AsyncImage(model=posterModel(previewPoster,160,240),contentDescription="Series artwork",modifier=Modifier.size(width=34.dp,height=50.dp).clip(RoundedCornerShape(5.dp)),contentScale=ContentScale.Crop)
                Column{Text(timeLabel(current),color=Color.White,style=AddisType.subtitle);Text("Seek position",color=AddisCinema.muted,style=AddisType.caption)}
            }
        }
        if(dockDetails==null&&(expanded||reserveDockSpace)){
            val timeAlpha by animateFloatAsState(if(expanded)1f else 0f,animationSpec=if(reduced)snap() else tween(180),label="Timeline timestamps")
            Row(Modifier.fillMaxWidth().graphicsLayer{alpha=timeAlpha}.then(if(expanded)Modifier else Modifier.clearAndSetSemantics{}),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Text(timeLabel(current),color=Color.White,style=AddisType.caption,modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                Text("-"+timeLabel((duration-current).coerceAtLeast(0)),color=Color.White,style=AddisType.caption,
                    modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,textAlign=androidx.compose.ui.text.style.TextAlign.End)
            }
        }
        val interaction=if(expanded&&canSeek)Modifier.semantics{
            contentDescription="Playback progress"
            progressBarRangeInfo=ProgressBarRangeInfo(if(dragging)draft else fraction,0f..1f)
            setProgress{value->latestSeek(value)}
        }.pointerInput(player,canSeek){
            detectTapGestures(onTap={p->latestSeek((p.x/size.width.coerceAtLeast(1)).coerceIn(0f,1f))})
        }.pointerInput(player,canSeek){
            detectHorizontalDragGestures(
                onDragStart={p->dragging=true;draft=(p.x/size.width.coerceAtLeast(1)).coerceIn(0f,1f);latestDragCallback(true)},
                onHorizontalDrag={change,_->change.consume();draft=(change.position.x/size.width.coerceAtLeast(1)).coerceIn(0f,1f)},
                onDragEnd={latestSeek(draft);cancelDrag()},
                onDragCancel={cancelDrag()}
            )
        }else Modifier
        Canvas(Modifier.fillMaxWidth().height(if(dockDetails!=null)24.dp else if(expanded||reserveDockSpace)48.dp else 2.dp).then(interaction)){
            val y=if(dockDetails!=null)size.height-4.dp.toPx() else if(expanded||reserveDockSpace)(size.height-2.dp.toPx()).coerceAtLeast(size.height/2) else size.height/2
            val width=(if(dragging)3.2.dp else 2.dp).toPx()
            val left=width/2;val right=(size.width-width/2).coerceAtLeast(left)
            fun line(f:Float,color:Color){val x=left+(right-left)*f.coerceIn(0f,1f);if(x>left)drawLine(color,Offset(left,y),Offset(x,y),width,StrokeCap.Round)}
            line(1f,Color.White.copy(alpha=.23f))
            if(duration>0)line(PremiumPlayerPolicy.fraction(buffered,duration),Color.White.copy(alpha=.25f))
            line(shown,Color(0xFFFF345C))
            if(duration>0 && (dragging||expanded))drawCircle(Color.White,(if(dragging)4.dp else 2.7.dp).toPx(),Offset(left+(right-left)*shown.coerceIn(0f,1f),y))
        }
        dockDetails?.invoke(current,duration)
    }
}
