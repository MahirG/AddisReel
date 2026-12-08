package et.addisreel.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
    title:String, genre:String, saved:Boolean, onSave:()->Unit,onDetails:()->Unit,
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
    Box(modifier.fillMaxSize()){
        Box(Modifier.matchParentSize().clickable {visible=!visible;interaction++})
        if(visible){
            Box(Modifier.align(Alignment.TopStart).padding(8.dp).background(Color(0xB8101318),RoundedCornerShape(18.dp))){
                IconButton(onClick={interact();onCinema()}){
                    Icon(if(cinema) Icons.Default.ArrowBack else Icons.Default.Fullscreen,if(cinema)"Back to discover" else "Cinema mode",tint=silver)
                }
            }
            Row(Modifier.align(Alignment.Center).background(Color(0xA0101318),RoundedCornerShape(32.dp)).padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically){
                IconButton(onClick={interact();player.seekTo((player.currentPosition-10_000).coerceAtLeast(0))}){Icon(Icons.Default.Replay10,"Back 10 seconds",tint=silver)}
                IconButton(onClick={interact();if(player.playWhenReady)player.pause() else player.play()},modifier=Modifier.size(64.dp)){
                    Icon(if(playing)Icons.Default.Pause else Icons.Default.PlayArrow,if(playing)"Pause" else "Play",tint=Color.White,modifier=Modifier.size(38.dp))
                }
                IconButton(onClick={interact();player.seekTo((player.currentPosition+10_000).coerceAtMost(duration))},enabled=duration>0){Icon(Icons.Default.Forward10,"Forward 10 seconds",tint=silver)}
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent,Color(0xF0101318)))).padding(horizontal=14.dp,vertical=8.dp)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text(title,color=Color.White,style=AddisScript.style(title,AddisType.title),maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text("$genre · Episode $episode of $episodes",color=silver,style=MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick={interact();onSave()}){Icon(if(saved)Icons.Default.Bookmark else Icons.Default.BookmarkBorder,if(saved)"Remove saved story" else "Save story",tint=silver)}
                    IconButton(onClick={interact();onDetails()}){Icon(Icons.Default.Info,"Story details",tint=silver)}
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text(timeLabel(if(dragging)dragPosition.toLong() else position),color=Color.White,style=MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)){
                        LinearProgressIndicator(progress={if(duration>0)(buffered.toFloat()/duration).coerceIn(0f,1f) else 0f},modifier=Modifier.align(Alignment.Center).fillMaxWidth().height(3.dp),color=silver.copy(alpha=.4f),trackColor=Color.White.copy(alpha=.15f))
                        Slider(value=if(dragging)dragPosition.coerceIn(0f,duration.coerceAtLeast(1).toFloat()) else position.toFloat().coerceIn(0f,duration.coerceAtLeast(1).toFloat()),onValueChange={dragging=true;dragPosition=it;interact()},onValueChangeFinished={if(dragging)player.seekTo(dragPosition.toLong());dragging=false;interact()},valueRange=0f..duration.coerceAtLeast(1).toFloat(),enabled=duration>0,colors=SliderDefaults.colors(thumbColor=silver,activeTrackColor=silver,inactiveTrackColor=Color.Transparent))
                    }
                    Spacer(Modifier.width(8.dp));Text(timeLabel(duration),color=Color.White,style=MaterialTheme.typography.labelSmall)
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                    IconButton(onClick={interact();onPrevious()},enabled=episode>1){Icon(Icons.Default.SkipPrevious,"Previous episode",tint=if(episode>1)silver else Color.Gray)}
                    Text("EP $episode / $episodes",color=Color.White,style=MaterialTheme.typography.labelMedium)
                    IconButton(onClick={interact();onNext()},enabled=episode<episodes){Icon(Icons.Default.SkipNext,"Next episode",tint=if(episode<episodes)silver else Color.Gray)}
                    IconButton(onClick={interact();onEpisodes()}){Icon(Icons.Default.VideoLibrary,"Episodes",tint=silver)}
                    Box{
                        IconButton(onClick={interact();settings=true}){Icon(Icons.Default.Settings,"Playback settings",tint=silver)}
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
            }
        }
    }
}
