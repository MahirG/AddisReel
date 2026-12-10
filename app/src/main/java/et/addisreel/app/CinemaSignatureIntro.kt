package et.addisreel.app

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A local story-opening identity. No network, movie edits, or player timeline changes. */
@Composable internal fun CinemaSignatureIntro(onStarted:()->Unit,onFinished:()->Unit){
    val context=LocalContext.current
    val reduced=AddisMotion.isReduced()
    val progress=remember{Animatable(if(reduced)1f else 0f)}
    val finish by rememberUpdatedState(onFinished)
    val start by rememberUpdatedState(onStarted)
    BackHandler{finish()}
    DisposableEffect(context){
        // Respect Android's media volume. The episode player remains paused.
        val sound=runCatching {
            MediaPlayer.create(context,R.raw.cinema_signature,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),0)
        }.getOrNull()
        runCatching{sound?.start()}
        onDispose{runCatching{sound?.release()}}
    }
    LaunchedEffect(Unit){
        start()
        if(!reduced)launch{progress.animateTo(1f,tween(2700))}
        delay(CinemaSignaturePolicy.DURATION_MS)
        finish()
    }
    val t=progress.value
    val reveal=if(reduced)1f else (t*2.0f).coerceIn(0f,1f)
    val word=if(reduced)1f else ((t-.20f)*2.8f).coerceIn(0f,1f)
    val line=if(reduced)1f else ((t-.42f)*3f).coerceIn(0f,1f)
    Box(Modifier.fillMaxSize().zIndex(100f).background(Color.Black).pointerInput(Unit){
        awaitPointerEventScope{while(true){awaitPointerEvent().changes.forEach{it.consume()}}}
    },contentAlignment=Alignment.Center){
        Box(Modifier.matchParentSize().background(Brush.radialGradient(listOf(
            Color(0xFF441019).copy(alpha=.45f*reveal),Color.Black))))
        Column(horizontalAlignment=Alignment.CenterHorizontally,
            modifier=Modifier.graphicsLayer{alpha=reveal}){
            OriginRibbon(Modifier.size(102.dp),reveal)
            Spacer(Modifier.height(8.dp))
            OriginWordmark(word,word)
            Spacer(Modifier.height(10.dp))
            Text("An AddisReel Presentation",color=Color.White.copy(alpha=.75f*line),fontSize=12.sp,letterSpacing=1.sp)
        }
        TextButton(onClick={finish()},modifier=Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(12.dp)){
            Text("Skip",color=Color.White)
        }
    }
}
