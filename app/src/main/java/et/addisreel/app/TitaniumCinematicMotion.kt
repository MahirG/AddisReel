package et.addisreel.app

import androidx.compose.animation.core.Animatable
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
    const val pageMs=300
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
        alpha.snapTo(.86f);offset.snapTo(if(route>old)7f else -7f)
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

/** Indeterminate by design: never imply actual percentages for network waits. */
@Composable internal fun TitaniumLoading(color:Color,size:Dp=28.dp){
    if(AddisMotion.isReduced()){
        Icon(Icons.Outlined.HourglassEmpty,null,tint=color,modifier=Modifier.size(size).clearAndSetSemantics{})
    }else{
        CircularProgressIndicator(color=color,trackColor=color.copy(alpha=.13f),strokeWidth=2.dp,
            modifier=Modifier.size(size))
    }
}

/** Quiet, readable loading affordance over moving footage; no technical network copy. */
@Composable internal fun TitaniumMovieLoading(modifier:Modifier=Modifier){
    Box(modifier.size(64.dp).background(Color(0xB8101318),RoundedCornerShape(24.dp))
        .clearAndSetSemantics { contentDescription="Loading episode" },contentAlignment=Alignment.Center){
        TitaniumLoading(Color(0xFFD6E2F4),30.dp)
    }
}
