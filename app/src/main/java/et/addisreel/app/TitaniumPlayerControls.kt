package et.addisreel.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import java.util.Locale

private fun timeLabel(ms:Long):String {
    val s=ms.coerceAtLeast(0)/1000
    return String.format(Locale.ROOT,"%02d:%02d",s/60,s%60)
}

/** One Compose control surface. PlayerView's own controls are permanently disabled. */
@Composable internal fun TitaniumPlayerControls(
    player:ExoPlayer, episode:Int, episodes:Int, cinema:Boolean,
    title:String, genre:String, description:String, seriesId:String, saved:Boolean, onSave:(Boolean)->Unit,onDetails:()->Unit,
    loading:Boolean,
    quality:String, speed:Float, subtitles:Boolean, fill:Boolean, autoNext:Boolean,
    onCinema:()->Unit, onPrevious:()->Unit,onNext:()->Unit,onEpisodes:()->Unit,
    onQuality:(String)->Unit,onSpeed:(Float)->Unit,onSubtitles:()->Unit,
    onFill:()->Unit,onAutoNext:()->Unit, modifier:Modifier=Modifier
){
    var visible by remember(player){mutableStateOf(true)}
    var interaction by remember(player){mutableIntStateOf(0)}
    var position by remember(player){mutableLongStateOf(0)}
    var duration by remember(player){mutableLongStateOf(0)}
    var playing by remember(player){mutableStateOf(player.isPlaying)}
    var buffered by remember(player){mutableLongStateOf(0)}
    var shortEdge by remember(player){mutableIntStateOf(0)}
    var dragging by remember(player){mutableStateOf(false)}
    var dragPosition by remember(player){mutableFloatStateOf(0f)}
    var settings by remember(player){mutableStateOf(false)}
    val silver=Color(0xFFD6E2F4)
    val social=rememberCinemaSocial(seriesId,episode,loading)
    val socialAction=rememberSocialAction(social,seriesId,episode,onSave)
    val effectiveSaved=saved||social.summary?.saved==true
    LaunchedEffect(social.summary?.saved){if(social.summary?.saved==true&&!saved)onSave(true)}
    val latestLike by rememberUpdatedState({ if(social.summary?.liked!=true) socialAction("like",true) })
    var clean by remember(player){mutableStateOf(false)}
    var expanded by remember(player){mutableStateOf(false)}
    val latestTap by rememberUpdatedState({visible=!visible;interaction++})
    fun interact(){visible=true;interaction++}
    LaunchedEffect(player){
        while(true){
            position=player.currentPosition.coerceAtLeast(0)
            duration=player.duration.coerceAtLeast(0)
            buffered=player.bufferedPosition.coerceAtLeast(0)
            playing=player.isPlaying
            shortEdge=player.videoFormat?.let { minOf(it.width,it.height).coerceAtLeast(0) } ?: 0
            delay(250)
        }
    }
    LaunchedEffect(visible,interaction,playing,dragging,settings){
        if(visible&&playing&&!dragging&&!settings){delay(3000);visible=false}
    }
    BoxWithConstraints(modifier.fillMaxSize()){
        val compact=maxHeight<560.dp
        Box(Modifier.matchParentSize().pointerInput(player){detectTapGestures(onTap={latestTap()},onDoubleTap={latestLike()})})
        Column(Modifier.fillMaxSize()){
            if(visible){
                Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick={interact();onCinema()},modifier=Modifier.background(Color(0x99101318),RoundedCornerShape(18.dp))){
                        Icon(if(cinema)Icons.Filled.ArrowBack else Icons.Filled.Fullscreen,if(cinema)"Back to discover" else "Cinema mode",tint=silver)
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick={clean=!clean;interact()},modifier=Modifier.background(Color(0x99101318),RoundedCornerShape(18.dp))){
                        Icon(if(clean)Icons.Filled.Visibility else Icons.Filled.VisibilityOff,if(clean)"Show story information" else "Distraction-free viewing",tint=silver)
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){
                if(visible&&!loading){
                    Row(Modifier.background(Color(0x99101318),RoundedCornerShape(32.dp)).padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically){
                        IconButton(onClick={interact();player.seekTo((player.currentPosition-10_000).coerceAtLeast(0))}){Icon(Icons.Filled.Replay10,"Back 10 seconds",tint=silver)}
                        IconButton(onClick={interact();if(player.playWhenReady)player.pause() else player.play()},modifier=Modifier.size(56.dp)){Icon(if(playing)Icons.Filled.Pause else Icons.Filled.PlayArrow,if(playing)"Pause" else "Play",tint=Color.White,modifier=Modifier.size(34.dp))}
                        IconButton(onClick={interact();player.seekTo((player.currentPosition+10_000).coerceAtMost(duration))},enabled=duration>0){Icon(Icons.Filled.Forward10,"Forward 10 seconds",tint=silver)}
                    }
                }
            }
            if(!clean||visible){
                Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent,Color(0xD9101318),Color(0xF0101318)))).padding(horizontal=12.dp,vertical=4.dp)){
                    if(!clean){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Column(Modifier.weight(1f).padding(bottom=6.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                                Text(title,color=Color.White,style=AddisScript.style(title,if(compact)AddisType.subtitle else AddisType.title),maxLines=2,overflow=TextOverflow.Ellipsis)
                                Text("$genre · Episode $episode / $episodes",color=silver,style=MaterialTheme.typography.labelSmall)
                                if(!compact&&description.isNotBlank())Text(description,color=Color.White,style=MaterialTheme.typography.bodySmall,maxLines=if(expanded)4 else 2,overflow=TextOverflow.Ellipsis,modifier=Modifier.clickable{expanded=!expanded})
                                Row(verticalAlignment=Alignment.CenterVertically){
                                    TextButton(onClick={settings=false;onEpisodes()}){Icon(Icons.Filled.VideoLibrary,null,tint=silver,modifier=Modifier.size(18.dp));Spacer(Modifier.width(4.dp));Text("Episodes",color=silver)}
                                    IconButton(onClick={settings=false;onDetails()}){Icon(Icons.Filled.Info,"Story details",tint=silver)}
                                }
                            }
                            if(!compact)CinemaActionRail(social,seriesId,episode,title,effectiveSaved,onLike={socialAction("like",social.summary?.liked!=true)},onSave={if(seriesId.isBlank())onSave(!saved) else socialAction("save",!effectiveSaved)})
                        }
                        if(compact)CinemaActionRail(social,seriesId,episode,title,effectiveSaved,onLike={socialAction("like",social.summary?.liked!=true)},onSave={if(seriesId.isBlank())onSave(!saved) else socialAction("save",!effectiveSaved)},compact=true)
                    }
                    if(visible&&!loading){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Text(timeLabel(if(dragging)dragPosition.toLong() else position),color=Color.White,style=MaterialTheme.typography.labelSmall)
                            Box(Modifier.weight(1f).padding(horizontal=4.dp)){
                                LinearProgressIndicator(progress={if(duration>0)(buffered.toFloat()/duration).coerceIn(0f,1f) else 0f},modifier=Modifier.align(Alignment.Center).fillMaxWidth().height(2.dp),color=silver.copy(alpha=.4f),trackColor=Color.White.copy(alpha=.15f))
                                Slider(value=if(dragging)dragPosition.coerceIn(0f,duration.coerceAtLeast(1).toFloat()) else position.toFloat().coerceIn(0f,duration.coerceAtLeast(1).toFloat()),onValueChange={dragging=true;dragPosition=it;interact()},onValueChangeFinished={if(dragging)player.seekTo(dragPosition.toLong());dragging=false;interact()},valueRange=0f..duration.coerceAtLeast(1).toFloat(),enabled=duration>0,colors=SliderDefaults.colors(thumbColor=silver,activeTrackColor=silver,inactiveTrackColor=Color.Transparent))
                            }
                            Text("-"+timeLabel((duration-position).coerceAtLeast(0)),color=Color.White,style=MaterialTheme.typography.labelSmall)
                        }
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                            IconButton(onClick={interact();onPrevious()},enabled=episode>1){Icon(Icons.Filled.SkipPrevious,"Previous episode",tint=silver)}
                            Text("EP $episode / $episodes",color=Color.White,style=MaterialTheme.typography.labelMedium)
                            IconButton(onClick={interact();onNext()},enabled=episode<episodes){Icon(Icons.Filled.SkipNext,"Next episode",tint=silver)}
                            Box{
                                IconButton(onClick={interact();settings=true}){Icon(Icons.Filled.Settings,"Playback settings",tint=silver)}
                                                        DropdownMenu(expanded=settings,onDismissRequest={settings=false;interact()}){
                            Text(if(shortEdge>0) "Quality · ${shortEdge}p" else "Quality",modifier=Modifier.padding(12.dp),style=MaterialTheme.typography.labelMedium)
                            listOf("Auto","Data saver","High").forEach{mode->DropdownMenuItem(text={Text(if(quality==mode)"✓ $mode" else mode)},onClick={onQuality(mode);settings=false;interact()})}
                            HorizontalDivider()
                            listOf(.75f,1f,1.25f,1.5f).forEach{rate->DropdownMenuItem(text={Text(if(speed==rate)"✓ ${rate}×" else "${rate}×")},onClick={onSpeed(rate);settings=false;interact()})}
                            DropdownMenuItem(text={Text(if(subtitles)"Subtitles on" else "Subtitles off")},onClick={onSubtitles();settings=false;interact()})
                            DropdownMenuItem(text={Text(if(fill)"Fit entire video" else "Fill screen")},onClick={onFill();settings=false;interact()})
                            DropdownMenuItem(text={Text(if(autoNext)"Autoplay on" else "Autoplay off")},onClick={onAutoNext();settings=false;interact()})
                                }
                            }
                        }
                    }else if(!clean){
                        Box(Modifier.fillMaxWidth().height(2.dp).background(Color.White.copy(alpha=.15f))){
                            Box(Modifier.fillMaxHeight().fillMaxWidth(if(duration>0)(buffered.toFloat()/duration).coerceIn(0f,1f) else 0f).background(silver.copy(alpha=.35f)))
                            Box(Modifier.fillMaxHeight().fillMaxWidth(if(duration>0)(position.toFloat()/duration).coerceIn(0f,1f) else 0f).background(silver))
                        }
                    }
                }
            }
        }
    }
    CinemaCommentsSheet(social,player,seriesId,episode)
}
