package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class BrowsingStabilityTest {
    @Test fun denseEpisodeFallbackMatchesCatalog() {
        assertEquals(listOf(1,2,3),EpisodeNumbers(3))
        assertTrue(EpisodeNumbers(0).isEmpty())
        val ids=EpisodeNumbers(10000)
        assertEquals(9999,ids.indexOf(10000))
        assertFalse(10001 in ids)
        assertEquals(2,ids.completed(setOf("1","2","02","0","-1","10001","bad")))
        assertEquals(.25f,PlaybackPolicy.publishedProgress(setOf("1"),EpisodeNumbers(6),2,5,10),.001f)
    }
    @Test fun libraryRetainsGapsAndCountsOnlyPublishedEpisodes(){
        val a=PersonalCinemaPolicy.Story("a","A","Drama",10000,setOf("1","2","3"),false,true)
        val b=a.copy(key="b",published=listOf(1,3,3))
        val result=PersonalCinemaPolicy.insights(listOf(a,b))
        assertEquals(5,result.completedEpisodes)
        assertEquals(1,result.completedSeries)
        assertEquals(1,result.inProgress)
    }
}
