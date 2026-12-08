package et.addisreel.app

import org.junit.Assert.*
import org.junit.Test

class PersonalCinemaPolicyTest {
    @Test fun countsOnlyValidUniqueEpisodesAndCatalogTitles(){
        val a=PersonalCinemaPolicy.Story("a","A","Drama",3,setOf("1","2","3","4","junk"),true,true)
        val b=PersonalCinemaPolicy.Story("b","B","Mystery",4,setOf("2"),false,true)
        val c=PersonalCinemaPolicy.Story("c","C","Drama",2,emptySet(),true,false)
        val invalid=PersonalCinemaPolicy.Story("","Preview","Drama",1,setOf("1"),true,true)
        val i=PersonalCinemaPolicy.insights(listOf(a,a,b,c,invalid))
        assertEquals(2,i.saved);assertEquals(1,i.completedSeries);assertEquals(4,i.completedEpisodes);assertEquals(1,i.inProgress);assertEquals("Drama",i.favoriteGenre)
    }
    @Test fun aSavedUnwatchedStoryDoesNotInventViewingActivity(){
        val i=PersonalCinemaPolicy.insights(listOf(PersonalCinemaPolicy.Story("a","A","Drama",3,emptySet(),true,false)))
        assertEquals(0,i.inProgress);assertEquals(0,i.completedEpisodes);assertNull(i.favoriteGenre)
    }
    @Test fun profileNameIsBoundedAndNormalized(){
        assertEquals("Mahi Aman",PersonalCinemaPolicy.validName("  Mahi   Aman  "))
        assertEquals(32,PersonalCinemaPolicy.validName("a".repeat(100)).length)
    }
}
