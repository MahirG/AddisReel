package et.addisreel.app

import org.junit.Assert.*
import org.junit.Test

class SignaturePolicyTest {
    @Test fun bilingualPostersKeepTheOriginalAndTranslationTogether(){
        assertEquals("የመጨረሻው ቃል" to "The Last Word",SignaturePolicy.posterTitle("የመጨረሻው ቃል (The Last Word)"))
        listOf("የመጨረሻው ቃል (2026)","(The Last Word)","A film (Part 1)","አብረን እናርጅ","ምሽት ()").forEach{
            assertEquals(it to null,SignaturePolicy.posterTitle(it))
        }
    }

    @Test fun chapterListDoesNotInventUnpublishedNumbers(){
        val original=SignatureEpisode(7,"አብረን እናርጅ",91)
        val rows=listOf(original,original.copy(number=2),original.copy(number=0),
            original.copy(number=10001),original.copy(title="duplicate"))
        val chapters=SignaturePolicy.chapters(rows)
        assertEquals(listOf(2,7),chapters.map{it.number})
        assertEquals(original,chapters.last())
        assertEquals(7,PlaybackPolicy.publishedResumeEpisode(3,chapters.map{it.number},setOf("2")))
        assertEquals("1:31",SignaturePolicy.runtime(91))
        assertNull(SignaturePolicy.runtime(0))
    }

    @Test fun editorialAndWatchActionsRespectViewerState(){
        assertEquals(listOf("e"),SignaturePolicy.recommendedIds(listOf("a","b","e","e",""),setOf("a"),setOf("b")))
        assertEquals("View access",SignaturePolicy.spotlight(7,true,true))
        assertEquals("Watch again",SignaturePolicy.spotlight(2,true,false))
        assertEquals("Resume · Ep 7",SignaturePolicy.spotlight(7,false,false))
        assertEquals("Watch now",SignaturePolicy.spotlight(null,false,false))
    }

    @Test fun cinemaNameSuggestionsDoNotUseEmailOrBreakAmharicRegistration(){
        assertEquals("reel22578",SignaturePolicy.suggestion("ሃና","በቀለ","reel22578"))
        assertEquals("hanabe",SignaturePolicy.suggestion("Hana","Bekele","reel22578"))
        assertEquals(10,SignaturePolicy.suggestion("LongGivenName","Example","reel22578").length)
    }

    @Test fun transportIsNotConfirmation(){
        assertEquals("100% sent · 60% confirmed",SignaturePolicy.transferLabel(60,100,100))
        assertEquals("60% confirmed",SignaturePolicy.transferLabel(60,60,100))
        assertEquals("Checking file",SignaturePolicy.transferLabel(0,0,0))
    }

    @Test fun brandContrastAndOverscan(){
        assertTrue(AddisContrast.normalText(androidx.compose.ui.graphics.Color.White,OriginActionRed))
        for(i in -100..100){
            val t=i/100f
            assertTrue((LiquidCinemaPolicy.artScale(t)-1f)*.5f>=kotlin.math.abs(LiquidCinemaPolicy.artShift(t)))
        }
    }
}
