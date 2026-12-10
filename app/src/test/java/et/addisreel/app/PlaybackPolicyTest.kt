package et.addisreel.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPolicyTest {
    @Test fun bitrateSelectionHonorsDataSaverAndMeteredNetwork() {
        assertEquals(650_000, PlaybackPolicy.maxVideoBitrate("Data saver", true))
        assertEquals(650_000, PlaybackPolicy.maxVideoBitrate("Data saver", false))
        assertEquals(Int.MAX_VALUE, PlaybackPolicy.maxVideoBitrate("Auto", true))
        assertEquals(Int.MAX_VALUE, PlaybackPolicy.maxVideoBitrate("Auto", false))
        assertEquals(Int.MAX_VALUE, PlaybackPolicy.maxVideoBitrate("High", true))
    }

    @Test fun weakNetworkDownshiftOverridesHighUntilStable() {
        assertEquals(650_000, PlaybackPolicy.resilientBitrate("High", true, true, false))
        assertEquals(350_000, PlaybackPolicy.resilientBitrate("High", true, false, true))
        assertEquals(Int.MAX_VALUE, PlaybackPolicy.resilientBitrate("High", true, false, false))
        assertEquals(350_000, PlaybackPolicy.resilientBitrate("Auto", false, false, true))
    }

    @Test fun hyperStreamStartsConservativelyAndLimitsBufferAllocation() {
        assertEquals(1_600_000, PlaybackPolicy.resilientBitrate("Auto", false, true, false))
        assertEquals(650_000, PlaybackPolicy.resilientBitrate("Data saver", false, true, false))
        assertEquals(Int.MAX_VALUE, PlaybackPolicy.resilientBitrate("Auto", false, false, false))
        assertEquals(24 * 1024 * 1024, PlaybackPolicy.targetBufferBytes(true))
        assertEquals(48 * 1024 * 1024, PlaybackPolicy.targetBufferBytes(false))
    }

    @Test fun prebufferOnlyTrustedMp4Media() {
        assertTrue(PlaybackPolicy.canPrimeMp4("https://addisreel-catalog.eddieaman475.workers.dev/v1/media/show/1/source.mp4"))
        assertTrue(PlaybackPolicy.canPrimeMp4("https://addisreel-catalog.eddieaman475.workers.dev/v1/media/show/1/source.mp4?token=short"))
        assertFalse(PlaybackPolicy.canPrimeMp4("https://addisreel-catalog.eddieaman475.workers.dev/v1/media/show/1/master.m3u8"))
        assertFalse(PlaybackPolicy.canPrimeMp4("https://other.example/v1/media/show/1/source.mp4"))
        assertFalse(PlaybackPolicy.canPrimeMp4("http://addisreel-catalog.eddieaman475.workers.dev/v1/media/show/1/source.mp4"))
    }

    @Test fun hlsPrefetchOnlyAcceptsTrustedMasterPlaylists() {
        assertTrue(PlaybackPolicy.canWarmHlsManifest(
            "https://addisreel-catalog.eddieaman475.workers.dev/v1/media/show/2/master.m3u8"
        ))
        assertTrue(PlaybackPolicy.canWarmHlsManifest(
            "https://addisreel-catalog.eddieaman475.workers.dev/v1/media/show/2/master.m3u8?auth=short"
        ))
        assertFalse(PlaybackPolicy.canWarmHlsManifest(
            "https://addisreel-catalog.eddieaman475.workers.dev/v1/media/show/2/v480/index.m3u8"
        ))
        assertFalse(PlaybackPolicy.canWarmHlsManifest(
            "https://other.example/v1/media/show/2/master.m3u8"
        ))
        assertFalse(PlaybackPolicy.canWarmHlsManifest(
            "https://addisreel-catalog.eddieaman475.workers.dev/v1/media/show/2/source.mp4"
        ))
    }

    @Test fun supportsHttpsMp4AndHlsQueryLinks() {
        assertTrue(PlaybackPolicy.acceptsPlaybackUrl("https://addisreel-catalog.eddieaman475.workers.dev/v1/media/show/1/source.mp4?auth=abc"))
        assertTrue(PlaybackPolicy.acceptsPlaybackUrl("https://addisreel-catalog.eddieaman475.workers.dev/v1/media/show/2/master.m3u8?auth=abc"))
        assertFalse(PlaybackPolicy.acceptsPlaybackUrl("https://other.example/v1/media/show/2/master.m3u8"))
        assertFalse(PlaybackPolicy.acceptsPlaybackUrl("https://addisreel-catalog.eddieaman475.workers.dev/v1/media/show/2/bad.exe"))
    }

    @Test fun refreshPrefetchedLinksAtExpiryBoundary() {
        assertTrue(PlaybackPolicy.freshPlaybackLink(90_000, 30_000, 60_000))
        assertFalse(PlaybackPolicy.freshPlaybackLink(90_001, 30_000, 60_000))
        assertFalse(PlaybackPolicy.freshPlaybackLink(10_000, 12_000, 60_000))
        assertTrue(PlaybackPolicy.freshPlaybackLink(30_000, 30_000, 60_000))
    }

    @Test fun completionPercentCountsOnlyWatchedEpisodes() {
        assertEquals(0, PlaybackPolicy.completedPercent(0, 12))
        assertEquals(25, PlaybackPolicy.completedPercent(3, 12))
        assertEquals(100, PlaybackPolicy.completedPercent(12, 12))
        assertEquals(100, PlaybackPolicy.completedPercent(15, 12))
        assertEquals(0, PlaybackPolicy.completedPercent(-1, 12))
        assertEquals(0, PlaybackPolicy.completedPercent(3, 0))
    }

    @Test fun safeResumeRewindsNearEndAndRejectsInvalidSavedPositions() {
        assertEquals(65_000L, PlaybackPolicy.safeResumePositionMs(65_000L, 120_000L))
        assertEquals(115_000L, PlaybackPolicy.safeResumePositionMs(119_500L, 120_000L))
        assertEquals(115_000L, PlaybackPolicy.safeResumePositionMs(500_000L, 120_000L))
        assertEquals(0L, PlaybackPolicy.safeResumePositionMs(-500L, 120_000L))
        assertEquals(0L, PlaybackPolicy.safeResumePositionMs(5_000L, 4_000L))
        assertEquals(15_000L, PlaybackPolicy.safeResumePositionMs(15_000L, -1L))
        assertEquals(0L, PlaybackPolicy.safeResumePositionMs(0L, 0L))
    }

    @Test fun historyRequiresRealPlaybackPastMinimumThreshold() {
        assertFalse(PlaybackPolicy.shouldRecordWatch(false, 100_000L))
        assertFalse(PlaybackPolicy.shouldRecordWatch(true, 2_999L))
        assertTrue(PlaybackPolicy.shouldRecordWatch(true, 3_000L))
        assertTrue(PlaybackPolicy.shouldRecordWatch(true, 65_000L))
        assertFalse(PlaybackPolicy.shouldRecordWatch(false, 0L))
    }

    @Test fun onlyOneAuthRefreshForRejectedPlaybackUrl() {
        assertTrue(PlaybackPolicy.canRefreshRejectedLink(401, 0))
        assertTrue(PlaybackPolicy.canRefreshRejectedLink(403, 0))
        assertFalse(PlaybackPolicy.canRefreshRejectedLink(403, 1))
        assertFalse(PlaybackPolicy.canRefreshRejectedLink(404, 0))
        assertFalse(PlaybackPolicy.canRefreshRejectedLink(null, 0))
    }
    @Test fun completeHistoryRequiresEveryEpisode() {
        assertTrue(PlaybackPolicy.isFullyWatched(setOf("1","2"),2))
        assertFalse(PlaybackPolicy.isFullyWatched(setOf("1","3"),2))
        assertFalse(PlaybackPolicy.isFullyWatched(setOf("1","2"),3))
        assertFalse(PlaybackPolicy.isFullyWatched(setOf("1"),0))
        assertTrue(PlaybackPolicy.isFullyWatched(setOf("1","2","99"),2))
    }

    @Test fun continueWatchingSkipsFinishedEpisodesAndPreservesActiveResume() {
        assertEquals(2, PlaybackPolicy.resumeEpisode(1, 6, setOf("1")))
        assertEquals(4, PlaybackPolicy.resumeEpisode(4, 6, setOf("1", "2")))
        assertEquals(1, PlaybackPolicy.resumeEpisode(4, 6, setOf("4", "5", "6")))
        assertEquals(3, PlaybackPolicy.resumeEpisode(7, 3, setOf("1", "2")))
        assertEquals(1, PlaybackPolicy.resumeEpisode(3, 3, setOf("1", "2", "3")))
        assertEquals(1, PlaybackPolicy.resumeEpisode(0, 0, emptySet()))
        assertEquals(1, PlaybackPolicy.resumeEpisode(-5, 4, emptySet()))
    }

    @Test fun publishedResumePreservesNonConsecutiveEpisodeNumbers() {
        assertEquals(9, PlaybackPolicy.publishedResumeEpisode(9, listOf(2,5,9), setOf("2","5")))
        assertEquals(9, PlaybackPolicy.publishedResumeEpisode(5, listOf(2,5,9), setOf("5")))
        assertEquals(2, PlaybackPolicy.publishedResumeEpisode(9, listOf(2,5,9), setOf("2","5","9")))
        assertEquals(9, PlaybackPolicy.publishedResumeEpisode(9, emptyList(), emptySet()))
    }

    @Test fun progressIncludesPartialEpisodeWithoutCountingItTwice() {
        assertEquals(0.25f, PlaybackPolicy.seriesProgress(setOf("1"),4,2,0L,120_000L),0.001f)
        assertEquals(0.375f, PlaybackPolicy.seriesProgress(setOf("1"),4,2,60_000L,120_000L),0.001f)
        assertEquals(0.25f, PlaybackPolicy.seriesProgress(setOf("1"),4,1,60_000L,120_000L),0.001f)
        assertEquals(1f, PlaybackPolicy.seriesProgress(setOf("1","2"),2,2,60_000L,120_000L),0.001f)
        assertEquals(0f, PlaybackPolicy.seriesProgress(emptySet(),0,1,60_000L,120_000L),0.001f)
        assertEquals(0f, PlaybackPolicy.seriesProgress(emptySet(),2,1,60_000L,-1L),0.001f)
    }

}
