package et.addisreel.app

/** Gesture and layout decisions independent of playback access. */
internal object ImmersionPolicy {
    fun swipeThreshold(heightPx:Float,density:Float):Float {
        val d=density.coerceAtLeast(.5f)
        return (heightPx*.14f).coerceIn(64f*d,110f*d)
    }
    fun minimizeSwipe(cinema:Boolean,delta:Float,threshold:Float,startX:Float,width:Float):Boolean =
        cinema&&threshold>0f&&delta>threshold&&width>0f&&startX in 0f..(width*.22f)
    fun subtitleInset(storyVisible:Boolean,heightDp:Float,timelineDp:Float,fallback:Float):Float =
        if(!storyVisible).08f else if(heightDp<=0f||timelineDp<=0f)fallback else ((timelineDp+12f)/heightDp).coerceIn(.08f,.35f)
    fun episodeRow(numbers:List<Int>,episode:Int,columns:Int):Int =
        numbers.indexOf(episode).coerceAtLeast(0)/columns.coerceAtLeast(1)
}
