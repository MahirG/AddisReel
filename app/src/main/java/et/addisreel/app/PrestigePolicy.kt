package et.addisreel.app

/** Pure layout/interaction decisions used by the Cinema Prestige overlay. */
internal object PrestigePolicy {
    const val railWidth=56f
    const val railGap=4f
    const val railActionHeight=56f
    const val edgeInset=16f
    fun railBottom(footerBottom:Float):Float = footerBottom+48f
    data class Geometry(val compact:Boolean,val wideShort:Boolean,val footerBottom:Float,val controlBottom:Float,val subtitleInset:Float)
    fun geometry(width:Float,height:Float,fontScale:Float,showStory:Boolean):Geometry {
        val w=width.coerceAtLeast(1f)
        val h=height.coerceAtLeast(1f)
        val wide=w>=420f&&w>h*1.25f&&h<480f
        val compact=wide||h<520f||w<300f||fontScale>=1.5f
        val footer=if(wide)62f else if(compact)126f else 64f
        val controls=if(!showStory)0f else if(wide)minOf(92f,(h-120f).coerceAtLeast(0f)) else if(compact)minOf(160f,(h-120f).coerceAtLeast(0f)) else 0f
        val inset=if(!showStory).08f else if(compact).22f else .30f
        return Geometry(compact,wide,footer,controls,inset)
    }
    fun shouldAutoAdvance(ended:Boolean,hasNext:Boolean,enabled:Boolean,requested:Boolean,internalOverlay:Boolean,externalOverlay:Boolean,foreground:Boolean):Boolean =
        ended&&hasNext&&enabled&&!requested&&!internalOverlay&&!externalOverlay&&foreground
    fun canTogglePlayback(modal:Boolean,dragging:Boolean,loading:Boolean,ended:Boolean,available:Boolean):Boolean =
        available&&!modal&&!dragging&&!loading&&!ended
    fun acceptDoubleTap(modal:Boolean,dragging:Boolean,loading:Boolean,ended:Boolean,hasSeries:Boolean,busy:Boolean,liked:Boolean):Boolean =
        hasSeries&&!modal&&!dragging&&!loading&&!ended&&!busy&&!liked
    // Lock the dominant swipe axis once touch slop has been crossed.
    enum class Adjustment { VOLUME, BRIGHTNESS }
    fun adjustment(dx:Float,dy:Float):Adjustment =
        if(kotlin.math.abs(dx)>=kotlin.math.abs(dy))Adjustment.VOLUME else Adjustment.BRIGHTNESS
    fun adjustedLevel(start:Float,delta:Float,span:Float,min:Float=0f):Float =
        (start+delta/span.coerceAtLeast(1f)).coerceIn(min,1f)
    fun shouldBurst(liked:Boolean,busy:Boolean,reduced:Boolean,clean:Boolean):Boolean = !liked&&!busy&&!reduced&&!clean
}
