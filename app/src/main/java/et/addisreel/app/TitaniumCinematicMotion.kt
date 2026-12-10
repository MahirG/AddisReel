package et.addisreel.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import kotlin.math.cos
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Sakina's spatial easing; use a single content tree, not overlapping player trees. */
internal object TitaniumMotionSpec {
    val easing = CubicBezierEasing(.22f,.8f,.25f,1f)
    const val pageMs=260
    const val pressMs=110
    const val releaseMs=220
    const val pressedScale=.98f
    const val pageStartAlpha=.94f
    const val pageOffsetDp=4f
    fun pressScale(pressed:Boolean,reduced:Boolean):Float=if(pressed&&!reduced)pressedScale else 1f
    const val firstArrivalMs=520
    const val repeatArrivalMs=240
    fun arrivalMs(first:Boolean, reduced:Boolean):Int=if(reduced)0 else if(first)firstArrivalMs else repeatArrivalMs
}

/** Reveal only the official mark in its existing header space. Never cover usable content,
 * block touches, delay networking, or restart an existing player. */
@Composable internal fun TitaniumArrivalMark(modifier:Modifier=Modifier) {
    val context=LocalContext.current
    val prefs=remember(context){context.getSharedPreferences("addisreel_appearance",0)}
    val reduced=AddisMotion.isReduced()
    val first=remember{!prefs.getBoolean("titanium_arrived",false)}
    val played=remember{mutableStateOf(false)}
    val reveal=remember{Animatable(if(reduced)1f else .68f)}
    LaunchedEffect(Unit){
        if(!played.value){
            played.value=true
            val duration=TitaniumMotionSpec.arrivalMs(first,reduced)
            if(duration>0){
                reveal.snapTo(.68f)
                reveal.animateTo(1f,tween(duration,easing=TitaniumMotionSpec.easing))
            }
            prefs.edit().putBoolean("titanium_arrived",true).apply()
        }
    }
    Box(modifier,contentAlignment=Alignment.Center){
        Image(painterResource(R.drawable.ic_addisreel_mark),contentDescription=null,
            modifier=Modifier.fillMaxSize().graphicsLayer{
                alpha=reveal.value;scaleX=.86f+.14f*reveal.value;scaleY=scaleX
            }.clip(RoundedCornerShape(10.dp)))
    }
}

/** Lightweight reveal on non-video routes. No AnimatedContent duplication of player trees. */
@Composable internal fun rememberTitaniumPageMotion(route:Int,enabled:Boolean):Modifier {
    val reduced=AddisMotion.isReduced()
    val alpha=remember{Animatable(1f)}
    val offset=remember{Animatable(0f)}
    var previous by remember{mutableIntStateOf(route)}
    LaunchedEffect(route,enabled,reduced){
        val old=previous;previous=route
        if(!enabled||reduced||old==route){alpha.snapTo(1f);offset.snapTo(0f);return@LaunchedEffect}
        alpha.snapTo(TitaniumMotionSpec.pageStartAlpha);offset.snapTo(if(route>old)TitaniumMotionSpec.pageOffsetDp else -TitaniumMotionSpec.pageOffsetDp)
        coroutineScope{
            launch{alpha.animateTo(1f,tween(TitaniumMotionSpec.pageMs,easing=TitaniumMotionSpec.easing))}
            launch{offset.animateTo(0f,tween(TitaniumMotionSpec.pageMs,easing=TitaniumMotionSpec.easing))}
        }
    }
    return Modifier.graphicsLayer{
        this.alpha=if(enabled&&!reduced)alpha.value else 1f
        translationX=if(enabled&&!reduced)offset.value.dp.toPx() else 0f
    }
}

/** Draw-layer touch feedback: preserve layout dimensions. */
@Composable internal fun rememberCinemaPress(source:MutableInteractionSource):Modifier{
    val pressed by source.collectIsPressedAsState()
    val reduced=AddisMotion.isReduced()
    val scale by animateFloatAsState(TitaniumMotionSpec.pressScale(pressed,reduced),
        animationSpec=tween(AddisMotion.duration(if(pressed)TitaniumMotionSpec.pressMs else TitaniumMotionSpec.releaseMs,reduced),easing=TitaniumMotionSpec.easing),label="Cinema touch")
    return Modifier.graphicsLayer{scaleX=scale;scaleY=scale}
}

/** Titanium Pulse: three brand-toned dots, one draw-phase clock, no fake progress. */
private val PulseColors=listOf(Color(0xFFFF343B),Color(0xFFAC7CDA),Color(0xFFD6E2F4))

@Composable internal fun TitaniumPulse(modifier:Modifier=Modifier,width:Dp=34.dp){
    val reduced=AddisMotion.isReduced()
    val phase=if(!reduced){
        val clock=rememberInfiniteTransition(label="Titanium Pulse")
        clock.animateFloat(initialValue=0f,targetValue=1f,
            animationSpec=infiniteRepeatable(tween(1400,easing=LinearEasing)),label="Pulse cycle")
    }else null
    Box(modifier.semantics{progressBarRangeInfo=ProgressBarRangeInfo.Indeterminate},contentAlignment=Alignment.Center){
        Canvas(Modifier.size(width=width,height=width*.46f)){
            val base=size.width*.09f
            for(i in 0..2){
                val t=((phase?.value?:0f)-i*.115f+1f)%1f
                val crest=if(reduced)0.5f else ((1f-cos(2f*Math.PI.toFloat()*t))/2f)
                val radius=base*(.80f+.38f*crest)
                drawCircle(color=PulseColors[i],radius=radius,
                    center=Offset(size.width*(.20f+i*.30f),size.height*.5f),
                    alpha=if(reduced)1f else .58f+.42f*crest)
            }
        }
    }
}

/** Compatibility entry point for existing movie/network loading surfaces. */
@Suppress("UNUSED_PARAMETER")
@Composable internal fun TitaniumLoading(color:Color,size:Dp=28.dp){
    TitaniumPulse(width=size)
}

/** Quiet, readable loading affordance over moving footage; no technical network copy. */
@Composable internal fun TitaniumMovieLoading(modifier:Modifier=Modifier){
    Box(modifier.size(width=70.dp,height=42.dp).background(Color(0xB8101318),RoundedCornerShape(14.dp))
        .clearAndSetSemantics { contentDescription="Loading episode" },contentAlignment=Alignment.Center){
        TitaniumPulse(width=40.dp)
    }
}
