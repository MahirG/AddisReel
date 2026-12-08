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
