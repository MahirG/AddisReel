package et.addisreel.app

/** Pure layout/interaction decisions used by the Cinema Prestige overlay. */
internal object PrestigePolicy {
    const val railWidth=56f
    const val railGap=4f
    const val railActionHeight=56f
    const val edgeInset=16f
    fun railBottom(footerBottom:Float):Float = footerBottom+48f
    // Add one action below the original rail without moving its top or the volume boundary.
    fun extendedRailBottom(footerBottom:Float):Float = (railBottom(footerBottom)-railActionHeight-railGap).coerceAtLeast(0f)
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
    enum class Adjustment { VOLUME, BRIGHTNESS, EPISODE, NONE }
    const val brightnessBottomFraction=.25f
    const val volumeRightStartFraction=.70f
    fun volumeBottom(height:Float,compact:Boolean,footerBottom:Float):Float =
        (height-if(compact)62f+railActionHeight else railBottom(footerBottom)+4*railActionHeight+3*railGap).coerceIn(0f,height.coerceAtLeast(0f))
    // The measured stack includes the actual rail, scaled typography and seek target.
    fun measuredVolumeBottom(height:Float,occupiedBottom:Float):Float =
        (height-occupiedBottom.coerceAtLeast(0f)).coerceIn(0f,height.coerceAtLeast(0f))
    const val watermarkOpacity=.18f
    const val watermarkShadowOpacity=.26f
    const val watermarkHeight=28f
    const val watermarkGap=8f
    const val watermarkWidth=132f
    const val WATERMARK_INTERVAL_MS=30000L
    // Slots: 0/1 top, 2/3 bottom, 4/5 middle; opposite screen sides.
    fun watermarkPairs(lowerFits:Boolean,middleFits:Boolean):List<Pair<Int,Int>> =
        if(!lowerFits)listOf(0 to 1,1 to 0)
        else if(middleFits)listOf(0 to 3,1 to 2,0 to 5,1 to 4,2 to 5,3 to 4)
        else listOf(0 to 3,1 to 2)
    fun nextWatermarkPair(current:Pair<Int,Int>,lowerFits:Boolean,middleFits:Boolean,randomIndex:Int):Pair<Int,Int>{
        val options=watermarkPairs(lowerFits,middleFits).filterNot{it==current}
        return options[Math.floorMod(randomIndex,options.size)]
    }
    fun watermarkBottomInset(footer:Float,occupiedStack:Float,showStory:Boolean):Float =
        if(showStory)maxOf(footer,occupiedStack) else footer
    data class WatermarkPlacement(val top:Float,val bottom:Float,val showLower:Boolean)
    fun watermarkPlacement(height:Float,header:Float,footer:Float):WatermarkPlacement {
        val top=header.coerceAtLeast(0f)+watermarkGap
        val bottom=footer.coerceAtLeast(0f)+watermarkGap
        return WatermarkPlacement(top,bottom,height>=top+bottom+2*watermarkHeight+watermarkGap)
    }
    fun timeLabel(ms:Long):String {
        val seconds=ms.coerceAtLeast(0L)/1000L
        val hours=seconds/3600L
        return if(hours>0)java.lang.String.format(java.util.Locale.ROOT,"%02d:%02d:%02d",hours,(seconds/60)%60,seconds%60)
        else java.lang.String.format(java.util.Locale.ROOT,"%02d:%02d",seconds/60,seconds%60)
    }
    fun episodeMetadata(episode:Int,episodes:Int,genre:String):String {
        val total=episodes.coerceAtLeast(1)
        val current=episode.coerceIn(1,total).toString().padStart(2,'0')
        return "Episode $current/$total"+if(genre.isNotBlank())" · $genre" else ""
    }
    fun adjustment(dx:Float,dy:Float,startX:Float,startY:Float,width:Float,height:Float,volumeBottom:Float):Adjustment {
        if(width<=0f||height<=0f||startX !in 0f..width||startY !in 0f..height)return Adjustment.NONE
        if(kotlin.math.abs(dx)>=kotlin.math.abs(dy))
            return if(startY<=height*brightnessBottomFraction)Adjustment.BRIGHTNESS else Adjustment.NONE
        return if(startX>=width*volumeRightStartFraction&&startY<=volumeBottom)Adjustment.VOLUME else Adjustment.EPISODE
    }
    fun episodeStep(deltaY:Float,threshold:Float,episode:Int,episodes:Int):Int =
        when{deltaY < -threshold && episode<episodes->1;deltaY > threshold && episode>1->-1;else->0}
    fun adjustedLevel(start:Float,delta:Float,span:Float,min:Float=0f):Float =
        (start+delta/span.coerceAtLeast(1f)).coerceIn(min,1f)
    data class FinaleCandidate(val id:String,val genre:String,val completed:Boolean)
    fun finaleRecommendation(currentId:String,genre:String,candidates:List<FinaleCandidate>,personalized:Boolean):String? {
        val eligible=candidates.filter{it.id.isNotBlank()&&it.id!=currentId}
        if(!personalized)return eligible.firstOrNull()?.id
        return eligible.filterNot{it.completed}.let{unseen->
            unseen.firstOrNull{genre.isNotBlank()&&it.genre.equals(genre,ignoreCase=true)}?:unseen.firstOrNull()?:eligible.firstOrNull{genre.isNotBlank()&&it.genre.equals(genre,ignoreCase=true)}?:eligible.firstOrNull()
        }?.id
    }
    fun shouldBurst(liked:Boolean,busy:Boolean,reduced:Boolean,clean:Boolean):Boolean = !liked&&!busy&&!reduced&&!clean
}
