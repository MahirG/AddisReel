package et.addisreel.app

import org.junit.Assert.*
import org.junit.Test

class CinemaIntelligenceTest {
    @Test fun bilingualSearchHandlesCaseSpacingAndEthiopicVariants(){
        assertTrue(CinemaIntelligence.matches("last coffee","The Last Coffee Ceremony","Drama"))
        assertTrue(CinemaIntelligence.matches("  LAST፡COFFEE ","The Last Coffee Ceremony"))
        assertTrue(CinemaIntelligence.matches("ሚሥጥር","ሚስጥር"))
        assertFalse(CinemaIntelligence.matches("unknown","Romance"))
    }
    @Test fun bilingualGenreAliasesAndMixedQueries(){
        assertTrue(CinemaIntelligence.matches("ፍቅር","Romance"))
        assertTrue(CinemaIntelligence.matches("comedy","ኮሜዲ"))
        assertTrue(CinemaIntelligence.matches("family ሚስጥር","Family","Mystery"))
        assertFalse(CinemaIntelligence.matches("revenge","Comedy"))
        assertTrue(CinemaIntelligence.score("coffee family","Coffee","Family","")>0)
    }
    @Test fun affinityIsRecencyWeightedAndBounded(){
        val scores=CinemaIntelligence.genreAffinity(listOf("Drama","Drama","Family","Mystery"),listOf("Drama","Comedy"),setOf("Drama"))
        assertEquals(6,scores["Drama"])
        assertEquals(2,scores["Family"])
        assertEquals(1,scores["Mystery"])
        assertEquals(1,scores["Comedy"])
    }
    @Test fun exactTitlesRankAboveDescriptionMatches(){
        assertTrue(CinemaIntelligence.score("coffee","Coffee","Drama","")>CinemaIntelligence.score("coffee","Other","Drama","coffee"))
    }
    @Test fun moodsRequireActualMetadata(){
        assertEquals(listOf("Romance","Family"),CinemaIntelligence.availableMoods(listOf("Romance" to "A family story")))
        assertFalse(CinemaIntelligence.matchesMood("Revenge","Drama","A story"))
        assertTrue(CinemaIntelligence.matchesMood("Mystery","ድራማ","የቤተሰብ ሚስጥር"))
    }
    @Test fun privacyChoiceSuppressesPersonalizedReason(){
        assertEquals("From the catalog",CinemaIntelligence.reason("Drama",true,false,mapOf("Drama" to 2),false))
    }
}
