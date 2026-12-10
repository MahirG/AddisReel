package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class LibrarySignatureTest {
    @Test fun episodeCountsUseCorrectGrammar(){
        assertEquals("1 episode",PlaybackPolicy.episodeCountLabel(1))
        assertEquals("2 episodes",PlaybackPolicy.episodeCountLabel(2))
        assertEquals("Episodes unavailable",PlaybackPolicy.episodeCountLabel(0))
    }
    @Test fun episodeNumberIsNotEpisodeCount(){
        assertEquals(2,PlaybackPolicy.publishedResumeEpisode(2,listOf(2),emptySet()))
        assertEquals(1, listOf(2).size)
    }
}
