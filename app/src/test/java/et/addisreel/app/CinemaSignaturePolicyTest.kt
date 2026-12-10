package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test

class CinemaSignaturePolicyTest {
    @Test fun onlyEpisodeOneFromStart(){
        assertTrue(CinemaSignaturePolicy.shouldPlay(1,0,false))
        assertFalse(CinemaSignaturePolicy.shouldPlay(2,0,false))
        assertFalse(CinemaSignaturePolicy.shouldPlay(10,0,false))
        assertFalse(CinemaSignaturePolicy.shouldPlay(1,1,false))
        assertFalse(CinemaSignaturePolicy.shouldPlay(1,45000,false))
        assertFalse(CinemaSignaturePolicy.shouldPlay(1,0,true))
        assertFalse(CinemaSignaturePolicy.shouldPlay(0,0,false))
        assertEquals(3000L,CinemaSignaturePolicy.DURATION_MS)
    }
}
