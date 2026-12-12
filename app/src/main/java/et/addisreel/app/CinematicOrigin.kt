package et.addisreel.app

import android.media.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.*
import kotlin.math.*

private val lens = CubicBezierEasing(.22f,1f,.36f,1f)
private fun Float.phase(a:Float,b:Float)=((this-a)/(b-a)).coerceIn(0f,1f)

@Composable internal fun CinematicOrigin(clock:Animatable<Float,AnimationVector1D>,quiet:Boolean,foreground:Boolean){
    val context=LocalContext.current
    if(!quiet && foreground) LaunchedEffect(context){
        val audio=context.getSystemService(AudioManager::class.java) ?: return@LaunchedEffect
        var track:AudioTrack?=null
        try {
            fun audible()=audio.ringerMode==AudioManager.RINGER_MODE_NORMAL &&
                audio.getStreamVolume(AudioManager.STREAM_MUSIC)>0 && !audio.isMusicActive &&
                audio.mode==AudioManager.MODE_NORMAL
            if(!audible())return@LaunchedEffect
            val samples=withContext(Dispatchers.Default){originChord()}
            delay((380L-clock.value.toLong()).coerceAtLeast(0L))
            if(!audible()||clock.value>650f)return@LaunchedEffect
            val sound=AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(22050)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size*2).build()
            track=sound
            if(sound.write(samples,0,samples.size)==samples.size){
                sound.play()
                delay(2350)
            }
        } catch(e:CancellationException){throw e}
        catch(_:RuntimeException){ /* Audio is optional. */ }
        finally {track?.release()}
    }
    BoxWithConstraints(Modifier.fillMaxSize().zIndex(100f).graphicsLayer{
        alpha=1f-lens.transform(clock.value.phase(if(quiet)1600f else 2650f,3200f))
    }.background(Color.Black).pointerInput(Unit){
        awaitPointerEventScope{while(true)awaitPointerEvent(PointerEventPass.Initial).changes.forEach{it.consume()}}
    }.clearAndSetSemantics{contentDescription="AddisReel"},contentAlignment=Alignment.Center){
        val span=minOf(maxWidth*.52f,maxHeight*.74f,320.dp)
        if(!quiet) Canvas(Modifier.fillMaxSize()){
            val t=clock.value
            val open=lens.transform(t.phase(350f,990f))
            if(open<=0f)return@Canvas
            val ember=Color(0xffe50914)
            val light=open*(1f-.84f*t.phase(1460f,2650f))
            val r=span.toPx()
            drawCircle(Brush.radialGradient(listOf(ember.copy(alpha=.23f*light),Color.Transparent),center,r),r)
            val beam=open*(1f-t.phase(800f,1510f))
            val dx=Offset(r*.86f*open,0f)
            val flare=Brush.horizontalGradient(listOf(Color.Transparent,ember,Color(0xffffd2b1),ember,Color.Transparent),center.x-dx.x,center.x+dx.x)
            for(i in 1..5)drawLine(flare,center-dx,center+dx,i*i*.78.dp.toPx(),alpha=beam/(i*i))
            repeat(20){i->
                val drift=t/3200f
                val x=((i*37%101)/50f-1f)*(.4f+drift)
                val y=((i*71%97)/96f-.5f)*1.22f-drift*.28f
                drawCircle(Color(0xffff8964),(.48f+i%3*.21f).dp.toPx(),center+Offset(x*r,y*r),
                    alpha=.52f*open*(1f-t.phase(1400f,2210f))*(.65f+.35f*sin(i+t*.005f)))
            }
        }
        Column(Modifier.graphicsLayer{
            compositingStrategy=CompositingStrategy.Offscreen
            val t=clock.value
            alpha=if(quiet)t.phase(0f,700f) else t.phase(850f,1320f)
            val base=span.toPx()/size.width.coerceAtLeast(1f)
            val zoom=if(quiet)1f else .94f+.07f*lens.transform(t.phase(850f,1500f))-
                .01f*lens.transform(t.phase(1500f,2100f))+.004f*sin(PI.toFloat()*t.phase(2150f,2650f))+
                .085f*t.phase(2650f,3200f)
            scaleX=base*zoom
            scaleY=scaleX
        }.drawWithContent{
            drawContent()
            if(!quiet){
                val t=clock.value
                val w=size.width
                if(t<1500f){
                    val x=w*(1.5f*lens.transform(t.phase(850f,1500f))-.5f)
                    drawRect(Brush.horizontalGradient(listOf(Color.White,Color.Transparent),x,x+.5f*w),blendMode=BlendMode.DstIn)
                }
                if(t in 1500f..2150f){
                    val x=w*(1.9f*t.phase(1500f,2150f)-.5f)
                    drawRect(Brush.linearGradient(listOf(Color.Transparent,Color.White.copy(alpha=.55f),Color.Transparent),
                        Offset(x,0f),Offset(x+.26f*w,.08f*w)),blendMode=BlendMode.SrcAtop)
                }
            }
        },horizontalAlignment=Alignment.CenterHorizontally){
            OriginRibbon(Modifier.size(120.dp),1f)
            Spacer(Modifier.height(12.dp))
            OriginWordmark(1f,1f)
        }
    }
}

// Two low pulses, a rising fifth and a short, inharmonic glass overtone.
private fun originChord()=ShortArray(50715){i->
    val t=i/22050.0
    fun note(start:Double,hz:Double,decay:Double):Double{
        val u=(t-start).coerceAtLeast(0.0)
        return sin(2*PI*hz*u)*(1-exp(-75*u))*exp(-decay*u)
    }
    val swell=sin(2*PI*(146.83*t+33*t*t))*exp(-18*(t-.64).pow(2))
    val v=.22*note(0.0,73.42,4.0)+.06*swell+.20*note(.72,98.0,2.9)+
        .10*note(.72,196.0,3.4)+.045*note(.79,293.66,3.0)+.024*note(1.12,1181.0,4.5)
    (v*21000*((2.3-t)*8).coerceIn(0.0,1.0)).toInt().toShort()
}
