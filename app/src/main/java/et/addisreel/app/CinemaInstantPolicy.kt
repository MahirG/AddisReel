package et.addisreel.app

/** Keep nonessential work behind the first usable screen, without caching authorization. */
internal object CinemaInstantPolicy {
    const val RETURN_INTRO_MS=OriginPolicy.INTRO_MS
    const val SESSION_DEFER_MS=1_000L
    const val SESSION_INTERVAL_MS=60_000L
    const val OWNER_INTERVAL_MS=30_000L
    const val UPDATE_DEFER_MS=1_500L
    const val POSTER_DEFER_MS=1_200L
    const val LIBRARY_DEFER_MS=900L
    const val LIBRARY_SYNC_TTL_MS=60_000L
    fun syncDue(now:Long,last:Long):Boolean=last<0L||now<last||now-last>=LIBRARY_SYNC_TTL_MS
    fun hasOwnerCookie(header:String):Boolean=header.split(';').any{
        val part=it.trim()
        part.startsWith("__Host-addisreel_session=")&&part.substringAfter('=').isNotBlank()
    }
}
