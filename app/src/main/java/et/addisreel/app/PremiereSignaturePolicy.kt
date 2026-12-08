package et.addisreel.app

/** A server-time anchor immune to ordinary device wall-clock changes. */
internal object PremiereSignaturePolicy {
    fun estimatedNow(serverUtc:Long,receivedElapsed:Long,currentElapsed:Long):Long =
        serverUtc+(currentElapsed-receivedElapsed).coerceAtLeast(0L)
    fun upcoming(target:Long,now:Long):Boolean = target>now
    fun remainingSeconds(target:Long,now:Long):Long =
        if(target<=now)0 else ((target-now)/1000L)+if((target-now)%1000L!=0L)1 else 0
    fun countdown(target:Long,now:Long):List<Long>{
        val s=remainingSeconds(target,now)
        return listOf(s/86400,s%86400/3600,s%3600/60,s%60)
    }
    fun validReminder(target:Long,now:Long,confirmed:Boolean):Boolean = confirmed&&upcoming(target,now)
    fun shouldRefreshAtRelease(target:Long,now:Long,alreadyRequested:Boolean):Boolean = target<=now&&!alreadyRequested
}
