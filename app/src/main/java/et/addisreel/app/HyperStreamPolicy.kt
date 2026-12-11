package et.addisreel.app

/** Bounded startup and network guard. Media3 continues selecting adaptive renditions. */
internal object HyperStreamPolicy {
    fun startupBufferMs(metered:Boolean,estimate:Long):Int =
        if(estimate>=3_000_000L)if(metered)900 else 650 else CinemaBatchPolicy.startupBufferMs(metered)
    fun bufferBytes(metered:Boolean,constrained:Boolean):Int =
        if(constrained)minOf(16*1024*1024,PlaybackPolicy.targetBufferBytes(metered)) else PlaybackPolicy.targetBufferBytes(metered)
    // Hysteresis prevents quality oscillation near a single threshold. Unknown is not weak.
    fun weakNetwork(estimate:Long,previous:Boolean):Boolean =
        if(estimate<=0L||estimate==Long.MAX_VALUE)false else if(previous)estimate<1_800_000L else estimate<900_000L
    fun bitrateLimit(quality:String,metered:Boolean,warming:Boolean,recovering:Boolean,weak:Boolean):Int {
        val base=PlaybackPolicy.resilientBitrate(quality,metered,warming,recovering)
        return if(quality=="Auto"&&metered&&weak)minOf(base,650_000) else base
    }
    fun stallLimitMs(rendered:Boolean,metered:Boolean):Long=if(!rendered&&!metered)20_000L else 25_000L
    fun allowPrefetch(quality:String,autoNext:Boolean,weak:Boolean):Boolean =
        autoNext&&!weak&&PlaybackPolicy.allowBytePrefetch(quality)
}
