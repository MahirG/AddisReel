package et.addisreel.app

internal object ImmersiveDiscoverPolicy {
    const val SLIDE_INTERVAL_MS=3000L
    fun canRotate(count:Int,foreground:Boolean,reduced:Boolean,interacting:Boolean)=count>1&&foreground&&!reduced&&!interacting
    fun nextSlide(current:Int,count:Int):Int=if(count<=1)0 else (current.coerceIn(0,count-1)+1)%count
    fun featuredIds(ids:List<String>):List<String> = ids.filter{it.isNotBlank()}.distinct().take(5)
    fun remaining(position:Long,duration:Long):Long? =
        if(duration<=0L)null else duration-position.coerceIn(0L,duration)
}
