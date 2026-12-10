package et.addisreel.app

internal object CinemaSignaturePolicy {
    const val DURATION_MS = 3000L
    fun shouldPlay(episode: Int, savedPositionMs: Long, alreadyShown: Boolean): Boolean =
        episode == 1 && savedPositionMs == 0L && !alreadyShown
}
