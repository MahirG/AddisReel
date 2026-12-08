package et.addisreel.app

internal object ImmersiveDiscoverPolicy {
    fun featuredIds(ids:List<String>):List<String> = ids.filter{it.isNotBlank()}.distinct().take(5)
    fun remaining(position:Long,duration:Long):Long? =
        if(duration<=0L)null else duration-position.coerceIn(0L,duration)
}
