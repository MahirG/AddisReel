package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class EcosystemEpisodeTest {
    @Test fun sparseEpisodeNumbersDetermineCompletion(){
        assertTrue(PlaybackPolicy.isFullyWatched(setOf("1","3"),listOf(1,3)))
        assertFalse(PlaybackPolicy.isFullyWatched(setOf("1","2"),listOf(1,3)))
        assertEquals(.75f,PlaybackPolicy.publishedProgress(setOf("1"),listOf(1,3),3,50,100),.001f)
    }
    @Test fun profileUsesPublishedIds(){
        val result=PersonalCinemaPolicy.insights(listOf(PersonalCinemaPolicy.Story("a","Story","Drama",2,setOf("1","3"),true,true,listOf(1,3))))
        assertEquals(1,result.completedSeries);assertEquals(2,result.completedEpisodes)
    }
}
