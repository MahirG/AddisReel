package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class OriginPolicyTest {
    @Test fun introRunsOnceAndRespectsReducedMotion(){
        assertTrue(OriginPolicy.shouldIntroduce(false,false))
        assertFalse(OriginPolicy.shouldIntroduce(true,false))
        assertFalse(OriginPolicy.shouldIntroduce(false,true))
        assertFalse(OriginPolicy.shouldIntroduce(false,false,recreated=true))
        assertEquals(3200,OriginPolicy.introDuration(false))
        assertEquals(280,OriginPolicy.introDuration(true))
    }
    @Test fun returningIntroRespectsThreeMinuteAbsence(){
        assertFalse(OriginPolicy.shouldRevealOnReturn(0L,false))
        assertFalse(OriginPolicy.shouldRevealOnReturn(179_999L,false))
        assertTrue(OriginPolicy.shouldRevealOnReturn(180_000L,false))
        assertTrue(OriginPolicy.shouldRevealOnReturn(360_000L,false))
        assertTrue(OriginPolicy.shouldRevealOnReturn(null,false))
        assertFalse(OriginPolicy.shouldRevealOnReturn(-100L,false))
        assertFalse(OriginPolicy.shouldRevealOnReturn(180_000L,true))
        assertFalse(OriginPolicy.shouldRevealOnReturn(null,true))
    }
    @Test fun onboardingResumesAndClampsChapter(){
        assertTrue(OriginPolicy.needsOnboarding(false))
        assertFalse(OriginPolicy.needsOnboarding(true))
        assertEquals(3,OriginPolicy.chapter(3))
        assertEquals(0,OriginPolicy.chapter(-9))
        assertEquals(4,OriginPolicy.next(4))
        assertEquals(0,OriginPolicy.previous(0))
    }
    @Test fun motionPhasesNeverOvershoot(){
        assertEquals(0f,OriginPolicy.progress(10f,600f,1500f),0f)
        assertEquals(.5f,OriginPolicy.progress(1050f,600f,1500f),0f)
        assertEquals(1f,OriginPolicy.progress(3200f,600f,1500f),0f)
    }
}
