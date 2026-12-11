package et.addisreel.app

/** Bounded image and motion budgets, independent of playback entitlement. */
internal object HyperFluidPolicy {
    const val MAX_PALETTES=96
    fun tileWidth(screenDp:Int,density:Float,compact:Boolean,constrained:Boolean):Int {
        if(constrained)return 320
        val columns=if(screenDp>=600)4 else 2
        val dp=if(compact)((screenDp-28-(columns-1)*8)/columns).coerceAtLeast(1) else 144
        return if(dp*density<=360f)320 else 640
    }
    fun posterFadeMs(constrained:Boolean,reduced:Boolean):Int=if(constrained||reduced)0 else 120
    fun posterWarmCount(constrained:Boolean):Int=if(constrained)0 else 2
}
