package et.addisreel.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/** Bounded draw-layer motion; no new rendering or network dependencies. */
internal object LiquidCinemaPolicy {
    const val HERO_MS=280
    const val REVEAL_MS=160
    const val DOCK_MS=220
    const val REVEAL_DP=8f
    fun offset(page:Int,index:Int,fraction:Float,reduced:Boolean):Float =
        if(reduced)0f else (page-index+fraction).coerceIn(-1f,1f)
    fun artShift(offset:Float)=offset*.055f
    fun artScale(offset:Float)=1f+abs(offset)*.12f
    fun textShift(offset:Float)=-offset*.016f
    fun cardScale(offset:Float)=1f-abs(offset)*.02f
    fun soloDrag(previous:Float,delta:Float,width:Float):Float = if(width<=0f)0f else (previous-delta/width*1.8f).coerceIn(-.7f,.7f)
    fun accumulate(previous:Float,delta:Float):Float=if(previous*delta<0f)delta else previous+delta
    fun threshold(movement:Float):Float=if(movement>0f)24f else 40f
}

/** One reveal per stable key during a Home visit. Observe viewport only in an effect,
 * not at composition time; no layout changes or invisible touch controls. */
@Composable internal fun rememberLiquidReveal(
    list:LazyListState,key:String,seen:MutableSet<String>,enabled:Boolean
):Modifier {
    val context=androidx.compose.ui.platform.LocalContext.current
    val constrained=remember(context){(context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice}
    val reduced=AddisMotion.isReduced()||constrained
    val progress=remember(key){Animatable(if(key in seen||reduced||!enabled)1f else 0f)}
    LaunchedEffect(list,key,reduced,enabled){
        if(reduced||!enabled||key in seen){progress.snapTo(1f);return@LaunchedEffect}
        snapshotFlow{list.layoutInfo.visibleItemsInfo.any{it.key==key}}.first{it}
        seen.add(key)
        progress.animateTo(1f,tween(LiquidCinemaPolicy.REVEAL_MS,easing=TitaniumMotionSpec.easing))
    }
    return Modifier.graphicsLayer{
        val p=if(reduced||!enabled)1f else progress.value
        alpha=.92f+.08f*p
        translationY=((1f-p)*LiquidCinemaPolicy.REVEAL_DP).dp.toPx()
    }
}
