package et.addisreel.app

/** Cache only public metadata briefly; never cache access decisions or retry denied access. */
internal object EffortlessCinemaPolicy {
    const val METADATA_TTL_MS=45_000L
    const val RETRY_DELAY_MS=650L
    fun freshMetadata(now:Long,fetched:Long?):Boolean =
        fetched!=null && fetched>=0 && now>=fetched && now-fetched<METADATA_TTL_MS
    fun retryableStatus(status:Int):Boolean = status in setOf(500,502,503,504)
}
