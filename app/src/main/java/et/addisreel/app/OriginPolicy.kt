package et.addisreel.app

/** Local onboarding state only. No account or authentication claims. */
internal object OriginPolicy {
    const val CHAPTERS=5
    const val INTRO_MS=3200
    const val REDUCED_INTRO_MS=280
    const val RETURN_INTRO_THRESHOLD_MS=180_000L
    fun shouldRevealOnReturn(awayMs:Long?, reduced:Boolean):Boolean =
        !reduced && (awayMs==null || awayMs>=RETURN_INTRO_THRESHOLD_MS)
    fun chapter(saved:Int)=saved.coerceIn(0,CHAPTERS-1)
    fun next(current:Int)=chapter(current+1)
    fun previous(current:Int)=chapter(current-1)
    fun shouldIntroduce(seen:Boolean, reduced:Boolean, recreated:Boolean=false)=!seen&&!reduced&&!recreated
    fun needsOnboarding(completed:Boolean)=!completed
    fun introDuration(reduced:Boolean)=if(reduced)REDUCED_INTRO_MS else INTRO_MS
    fun progress(elapsed:Float,start:Float,end:Float):Float =
        ((elapsed-start)/(end-start).coerceAtLeast(1f)).coerceIn(0f,1f)
}
