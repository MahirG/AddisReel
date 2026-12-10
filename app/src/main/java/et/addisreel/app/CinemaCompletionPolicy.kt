package et.addisreel.app

internal object CinemaCompletionPolicy {
    fun deadline(now:Long,minutes:Int):Long =
        if(minutes in listOf(15,30,60,90))now.coerceAtLeast(0L)+minutes*60_000L else 0L
    fun episodeProgress(completed:Boolean,position:Long,duration:Long):Float =
        if(completed)1f else if(duration<=0L||position<=0L)0f else (position.toDouble()/duration).coerceIn(0.0,.99).toFloat()
    fun affinities(history:Map<String,Int>,preferred:Set<String>):Map<String,Int> =
        (history.keys+preferred).associateWith{genre->((history[genre]?:0).coerceIn(0,6)+if(genre in preferred)3 else 0).coerceAtMost(6)}
}
