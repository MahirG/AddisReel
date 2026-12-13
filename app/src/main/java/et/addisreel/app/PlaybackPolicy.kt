package et.addisreel.app

/**
 * Small, pure playback decisions shared by Compose and the media preloader.
 * Keeping these decisions Android-independent makes regression testing fast.
 */
internal object PlaybackPolicy {
    const val STABLE_RECOVERY_MS = 15_000L
    fun canAutoRetry(attempts:Int):Boolean = attempts in 0..2
    fun retryDelayMs(attempts:Int):Long = when(attempts){0->1_000L;1->3_000L;else->8_000L}
    fun retryableHttpStatus(status:Int?):Boolean = status==null || status==408 || status==425 || status==429 || (status!=null && status in 500..599)
    fun allowBytePrefetch(quality:String):Boolean = quality!="Data saver"
    private const val MEDIA_ORIGIN = "https://addisreel-catalog.eddieaman475.workers.dev/v1/media/"

    fun acceptsPlaybackUrl(url: String): Boolean {
        if (!url.startsWith(MEDIA_ORIGIN)) return false
        val resource = url.substringBefore('?')
        return resource.endsWith(".mp4", ignoreCase = true) || resource.endsWith(".m3u8", ignoreCase = true)
    }

    fun canPrimeMp4(url: String): Boolean =
        acceptsPlaybackUrl(url) && url.substringBefore('?').endsWith(".mp4", ignoreCase = true)

    /** Prefetch only an authenticated VOD master playlist, never arbitrary media paths. */
    fun canWarmHlsManifest(url: String): Boolean =
        acceptsPlaybackUrl(url) &&
            url.substringBefore('?').endsWith("/master.m3u8", ignoreCase = true)

    fun freshPlaybackLink(nowMs: Long, fetchedAtMs: Long, maxAgeMs: Long): Boolean =
        fetchedAtMs >= 0L && nowMs >= fetchedAtMs &&
            nowMs - fetchedAtMs <= maxAgeMs

    /** Honor explicit video quality while protecting metered mobile data. */
    fun maxVideoBitrate(quality: String, metered: Boolean): Int = when (quality) {
        "Data saver" -> 650_000
        "High" -> Int.MAX_VALUE
        else -> Int.MAX_VALUE
    }

    /** Startup and stall fallback never requires rebuilding or seeking the player. */
    fun resilientBitrate(quality: String, metered: Boolean, warming: Boolean, recovering: Boolean): Int =
        when {
            recovering -> minOf(maxVideoBitrate(quality, metered), 350_000)
            warming && metered -> minOf(maxVideoBitrate(quality, metered), 650_000)
            warming -> minOf(maxVideoBitrate(quality, metered), 1_600_000)
            else -> maxVideoBitrate(quality, metered)
        }

    // Bound compressed media allocation, not the decoder or whole-process heap.
    fun targetBufferBytes(metered: Boolean): Int = (if (metered) 24 else 48) * 1024 * 1024

    fun episodeCountLabel(count:Int):String = when {count<=0->"Episodes unavailable";count==1->"1 episode";else->"$count episodes"}
    fun completedPercent(watchedCount: Int, episodeCount: Int): Int =
        if (episodeCount <= 0) 0
        else ((watchedCount.coerceIn(0, episodeCount).toLong() * 100L) / episodeCount).toInt()

    /** A series is complete only when every actual episode is marked watched. */
    fun isFullyWatched(watchedEpisodes: Set<String>, episodeCount: Int): Boolean =
        episodeCount > 0 && (1..episodeCount).all { it.toString() in watchedEpisodes }

    fun isFullyWatched(watchedEpisodes:Set<String>,published:List<Int>):Boolean =
        published.isNotEmpty() && published.all{it.toString() in watchedEpisodes}
    fun publishedProgress(watched:Set<String>,published:List<Int>,resume:Int,position:Long,duration:Long):Float {
        val ids=if(published is EpisodeNumbers) published else published.filter{it>0}.distinct()
        if(ids.isEmpty())return 0f
        val completed=if(ids is EpisodeNumbers) ids.completed(watched) else ids.count{it.toString() in watched}
        val partial=if(resume in ids && resume.toString() !in watched && position>0 && duration>0)
            (position.toDouble()/duration).coerceIn(0.0,.99) else 0.0
        return ((completed+partial)/ids.size).toFloat().coerceIn(0f,1f)
    }
    /** Combine finished episodes with a saved in-episode resume point without double counting. */
    fun seriesProgress(
        watchedEpisodes: Set<String>,
        episodeCount: Int,
        resumeEpisode: Int,
        positionMs: Long,
        durationMs: Long
    ): Float {
        if (episodeCount <= 0) return 0f
        val watchedCount = (1..episodeCount).count { it.toString() in watchedEpisodes }
        val canCountResume = resumeEpisode in 1..episodeCount &&
            resumeEpisode.toString() !in watchedEpisodes && positionMs > 0L && durationMs > 0L
        val partial = if (canCountResume) (positionMs.toDouble() / durationMs).coerceIn(0.0, 0.99) else 0.0
        return ((watchedCount + partial) / episodeCount).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Continue from the saved episode if unfinished; otherwise skip finished episodes.
     * When a series is fully completed, Watch Again starts from episode 1.
     */
    fun resumeEpisode(savedEpisode: Int, episodeCount: Int, watchedEpisodes: Set<String>): Int {
        if (episodeCount <= 0) return 1
        val saved = savedEpisode.coerceIn(1, episodeCount)
        if (saved.toString() !in watchedEpisodes) return saved
        for (offset in 1 until episodeCount) {
            val next = ((saved - 1 + offset) % episodeCount) + 1
            if (next.toString() !in watchedEpisodes) return next
        }
        return 1
    }

    /**
     * Do not restore to a point past the duration of a re-encoded film or into
     * its final few frames. Rewinding the last 5 seconds lets completion events
     * fire normally after an interrupted nearly-finished episode.
     */
    fun publishedResumeEpisode(savedEpisode: Int, published: List<Int>, watched: Set<String>): Int {
        val actual = published.filter { it > 0 }.distinct().sorted()
        if (actual.isEmpty()) return savedEpisode.coerceAtLeast(1)
        if (savedEpisode in actual && savedEpisode.toString() !in watched) return savedEpisode
        return actual.firstOrNull { it >= savedEpisode && it.toString() !in watched }
            ?: actual.firstOrNull { it.toString() !in watched } ?: actual.first()
    }

    fun safeResumePositionMs(savedMs: Long, durationMs: Long): Long {
        if (savedMs <= 0L) return 0L
        if (durationMs <= 0L) return savedMs
        return savedMs.coerceAtMost((durationMs - 5_000L).coerceAtLeast(0L))
    }

    /** Watching requires actual playback, not just tapping a series or episode. */
    fun shouldRecordWatch(isPlaying: Boolean, positionMs: Long): Boolean =
        isPlaying && positionMs >= 3_000L

    fun canRefreshRejectedLink(httpCode: Int?, attempts: Int): Boolean =
        (httpCode == 401 || httpCode == 403) && attempts < 1
}
