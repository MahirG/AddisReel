package et.addisreel.app

/** Conservative next-episode preparation. Never spend video bandwidth during a stall. */
internal object EpisodeTransitionPolicy {
    const val LINK_AGE_MS=45_000L
    const val LINK_WINDOW_MS=35_000L
    const val WARM_WINDOW_MS=25_000L
    const val METERED_MANIFEST_BYTES=64*1024
    const val UNMETERED_TOTAL_BYTES=512*1024
    fun shouldResolve(playing:Boolean,online:Boolean,foreground:Boolean,remaining:Long,bufferAhead:Long,hasNext:Boolean):Boolean =
        playing&&online&&foreground&&hasNext&&remaining in 1L..LINK_WINDOW_MS&&bufferAhead>=minOf(remaining,3_000L)
    fun shouldWarm(playing:Boolean,online:Boolean,foreground:Boolean,remaining:Long,bufferAhead:Long,hasNext:Boolean,metered:Boolean,manifest:Boolean):Boolean =
        playing&&online&&foreground&&hasNext&&remaining in 1L..WARM_WINDOW_MS&&bufferAhead>=minOf(remaining,if(metered)10_000L else 8_000L)&&(!metered||manifest)
    fun reusableLink(series:String,episode:Int,prefetchedSeries:String?,prefetchedEpisode:Int?,now:Long,fetched:Long,forceRefresh:Boolean):Boolean =
        !forceRefresh&&series.isNotBlank()&&series==prefetchedSeries&&episode==prefetchedEpisode&&PlaybackPolicy.freshPlaybackLink(now,fetched,LINK_AGE_MS)
    fun shouldHoldPoster(renderedFrame:Boolean,ended:Boolean,error:Boolean):Boolean = !renderedFrame&&!ended&&!error
    fun validChildManifest(path:String):Boolean =
        path.length in 1..180 && path.endsWith(".m3u8")&&path.matches(Regex("[A-Za-z0-9_./-]+"))&&path.split("/").none{it.isBlank()||it=="."||it==".."}
}
