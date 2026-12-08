package et.addisreel.app

internal object PremiumPlayerPolicy {
    fun seekTarget(position: Long, duration: Long, delta: Long): Long {
        val upper = if (duration > 0) duration else Long.MAX_VALUE
        val start = position.coerceIn(0L, upper)
        return if (delta >= 0) start + delta.coerceAtMost(upper - start)
        else start + delta.coerceAtLeast(-start)
    }

    fun fraction(position: Long, duration: Long): Float {
        if (duration <= 0) return 0f
        return (position.coerceIn(0L, duration).toDouble() / duration.toDouble()).toFloat()
    }
}
