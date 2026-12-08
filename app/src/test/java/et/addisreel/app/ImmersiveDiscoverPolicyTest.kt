package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class ImmersiveDiscoverPolicyTest {
    @Test fun carouselRotatesEveryThreeSecondsAndWraps(){
        assertEquals(3000L,ImmersiveDiscoverPolicy.SLIDE_INTERVAL_MS)
        assertEquals(1,ImmersiveDiscoverPolicy.nextSlide(0,3))
        assertEquals(0,ImmersiveDiscoverPolicy.nextSlide(2,3))
        assertEquals(0,ImmersiveDiscoverPolicy.nextSlide(0,1))
        assertTrue(ImmersiveDiscoverPolicy.canRotate(2,true,false,false))
        assertFalse(ImmersiveDiscoverPolicy.canRotate(1,true,false,false))
        assertFalse(ImmersiveDiscoverPolicy.canRotate(2,false,false,false))
        assertFalse(ImmersiveDiscoverPolicy.canRotate(2,true,true,false))
        assertFalse(ImmersiveDiscoverPolicy.canRotate(2,true,false,true))
    }
    @Test fun featuredNeverPromotesPreviewOrDuplicateIds(){
        assertEquals(listOf("a","b","c","d","e"),ImmersiveDiscoverPolicy.featuredIds(listOf("","a","a","b","c","d","e","f")))
        assertTrue(ImmersiveDiscoverPolicy.featuredIds(listOf(""," ")).isEmpty())
    }
    @Test fun remainingTimeNeverExceedsDurationOrGoesNegative(){
        assertEquals(7000L,ImmersiveDiscoverPolicy.remaining(2000,9000))
        assertEquals(0L,ImmersiveDiscoverPolicy.remaining(12000,9000))
        assertEquals(9000L,ImmersiveDiscoverPolicy.remaining(-10,9000))
        assertNull(ImmersiveDiscoverPolicy.remaining(20,0))
    }
}
