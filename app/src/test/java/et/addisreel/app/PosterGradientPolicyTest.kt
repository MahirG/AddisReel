package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class PosterGradientPolicyTest {
    @Test fun emptyAndMonochromeUseCinemaFallback(){
        assertEquals(PosterGradientPolicy.fallback,PosterGradientPolicy.fromPixels(intArrayOf()))
        assertEquals(PosterGradientPolicy.fallback,PosterGradientPolicy.fromPixels(intArrayOf(0xFFFFFFFF.toInt(),0xFF444444.toInt(),0)))
    }
    @Test fun colorsAdaptAndAreOpaque(){
        val red=PosterGradientPolicy.fromPixels(IntArray(144){0xFFE02040.toInt()})
        val blue=PosterGradientPolicy.fromPixels(IntArray(144){0xFF2060E0.toInt()})
        assertNotEquals(red,blue)
        assertEquals(255,red.first ushr 24)
        assertEquals(255,blue.second ushr 24)
        assertEquals(red,PosterGradientPolicy.fromPixels(IntArray(144){0xFFE02040.toInt()}))
    }
}
