package et.addisreel.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PremiumPlayerPolicyTest {
    @Test fun seeksStayWithinEpisode() {
        assertEquals(0L, PremiumPlayerPolicy.seekTarget(3000, 90000, -10000))
        assertEquals(90000L, PremiumPlayerPolicy.seekTarget(85000, 90000, 10000))
        assertEquals(40000L, PremiumPlayerPolicy.seekTarget(30000, 90000, 10000))
    }

    @Test fun handlesUnknownDurationAndOverflow() {
        assertEquals(20000L, PremiumPlayerPolicy.seekTarget(10000, -1, 10000))
        assertEquals(Long.MAX_VALUE, PremiumPlayerPolicy.seekTarget(Long.MAX_VALUE - 1, -1, 10000))
    }

    @Test fun progressIsBounded() {
        assertEquals(0f, PremiumPlayerPolicy.fraction(100, -1), .001f)
        assertEquals(0f, PremiumPlayerPolicy.fraction(-100, 1000), .001f)
        assertEquals(.5f, PremiumPlayerPolicy.fraction(500, 1000), .001f)
        assertEquals(1f, PremiumPlayerPolicy.fraction(1200, 1000), .001f)
    }
}
