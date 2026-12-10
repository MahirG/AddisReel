package et.addisreel.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TitaniumMotionSpecTest {
    @Test fun returningLaunchIsShorter() {
        assertTrue(TitaniumMotionSpec.arrivalMs(false,false)<TitaniumMotionSpec.arrivalMs(true,false))
        assertTrue(TitaniumMotionSpec.arrivalMs(true,false)<=600)
    }
    @Test fun cinemaTouchIsRestrainedAndAccessible() {
        assertEquals(1f,TitaniumMotionSpec.pressScale(true,true),.001f)
        assertEquals(1f,TitaniumMotionSpec.pressScale(false,false),.001f)
        assertEquals(.98f,TitaniumMotionSpec.pressScale(true,false),.001f)
        assertTrue(TitaniumMotionSpec.pressMs<TitaniumMotionSpec.releaseMs)
        assertTrue(TitaniumMotionSpec.pageStartAlpha>=.90f)
        assertTrue(TitaniumMotionSpec.pageOffsetDp<=6f)
    }
    @Test fun reducedMotionHasNoArrivalDelay() {
        assertEquals(0,TitaniumMotionSpec.arrivalMs(true,true))
        assertEquals(0,TitaniumMotionSpec.arrivalMs(false,true))
    }
}
