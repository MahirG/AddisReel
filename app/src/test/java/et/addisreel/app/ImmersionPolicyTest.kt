package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class ImmersionPolicyTest {
    @Test fun swipesDistinguishMinimizeAndEpisodeNavigation(){
        assertTrue(ImmersionPolicy.minimizeSwipe(true,160f,110f,30f,400f))
        assertFalse(ImmersionPolicy.minimizeSwipe(true,160f,110f,200f,400f))
        assertFalse(ImmersionPolicy.minimizeSwipe(false,160f,110f,30f,400f))
        assertFalse(ImmersionPolicy.minimizeSwipe(true,-160f,110f,30f,400f))
        assertEquals(64f,ImmersionPolicy.swipeThreshold(300f,1f),.01f)
        assertEquals(110f,ImmersionPolicy.swipeThreshold(900f,1f),.01f)
    }
    @Test fun captionsAvoidTimelineAndEpisodeGridUsesPublishedOrder(){
        assertEquals(.08f,ImmersionPolicy.subtitleInset(false,600f,90f,.30f),.001f)
        assertEquals(.17f,ImmersionPolicy.subtitleInset(true,600f,90f,.30f),.001f)
        assertEquals(.30f,ImmersionPolicy.subtitleInset(true,600f,0f,.30f),.001f)
        assertEquals(.35f,ImmersionPolicy.subtitleInset(true,200f,150f,.22f),.001f)
        assertEquals(1,ImmersionPolicy.episodeRow(listOf(1,2,4,7,9),9,3))
        assertEquals(0,ImmersionPolicy.episodeRow(listOf(1,4),9,3))
    }
}
