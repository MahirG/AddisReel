package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class HyperStreamPlatinumTest {
    @Test fun boundedRecovery(){
        assertTrue(PlaybackPolicy.canAutoRetry(0))
        assertTrue(PlaybackPolicy.canAutoRetry(2))
        assertFalse(PlaybackPolicy.canAutoRetry(3))
        assertFalse(PlaybackPolicy.canAutoRetry(-1))
        assertTrue(PlaybackPolicy.retryDelayMs(2)>PlaybackPolicy.retryDelayMs(1))
        assertEquals(15000L,PlaybackPolicy.STABLE_RECOVERY_MS)
    }
    @Test fun onlyTransientHttpFailuresAreRetried(){
        for(code in listOf(null,408,425,429,500,503))assertTrue(PlaybackPolicy.retryableHttpStatus(code))
        for(code in listOf(400,401,403,404,410,416))assertFalse(PlaybackPolicy.retryableHttpStatus(code))
    }
    @Test fun dataSaverDisablesSpeculativeBytes(){
        assertFalse(PlaybackPolicy.allowBytePrefetch("Data saver"))
        assertTrue(PlaybackPolicy.allowBytePrefetch("Auto"))
        assertTrue(PlaybackPolicy.allowBytePrefetch("High"))
    }
}
