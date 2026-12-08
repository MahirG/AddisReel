package et.addisreel.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TitaniumMotionSpecTest {
    @Test fun returningLaunchIsShorter() {
        assertTrue(TitaniumMotionSpec.arrivalMs(false,false)<TitaniumMotionSpec.arrivalMs(true,false))
        assertTrue(TitaniumMotionSpec.arrivalMs(true,false)<=600)
    }
    @Test fun reducedMotionHasNoArrivalDelay() {
        assertEquals(0,TitaniumMotionSpec.arrivalMs(true,true))
        assertEquals(0,TitaniumMotionSpec.arrivalMs(false,true))
    }
}
