package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class HyperStreamAdaptivePolicyTest {
    @Test fun startupOnlyAcceleratesOnStrongEstimates(){
        assertEquals(650,HyperStreamPolicy.startupBufferMs(false,4_000_000))
        assertEquals(900,HyperStreamPolicy.startupBufferMs(true,4_000_000))
        assertEquals(1200,HyperStreamPolicy.startupBufferMs(true,500_000))
        assertEquals(850,HyperStreamPolicy.startupBufferMs(false,0))
    }
    @Test fun hysteresisAndExplicitQualityArePreserved(){
        assertTrue(HyperStreamPolicy.weakNetwork(800_000,false))
        assertTrue(HyperStreamPolicy.weakNetwork(1_200_000,true))
        assertFalse(HyperStreamPolicy.weakNetwork(1_200_000,false))
        assertFalse(HyperStreamPolicy.weakNetwork(1_800_000,true))
        assertFalse(HyperStreamPolicy.weakNetwork(0,true))
        assertEquals(650_000,HyperStreamPolicy.bitrateLimit("Auto",true,false,false,true))
        assertEquals(350_000,HyperStreamPolicy.bitrateLimit("Auto",true,false,true,true))
        assertEquals(Int.MAX_VALUE,HyperStreamPolicy.bitrateLimit("High",true,false,false,true))
    }
    @Test fun backgroundPreparationIsConservative(){
        assertEquals(16*1024*1024,HyperStreamPolicy.bufferBytes(false,true))
        assertEquals(48*1024*1024,HyperStreamPolicy.bufferBytes(false,false))
        assertFalse(HyperStreamPolicy.allowPrefetch("Auto",false,false))
        assertFalse(HyperStreamPolicy.allowPrefetch("Auto",true,true))
        assertFalse(HyperStreamPolicy.allowPrefetch("Data saver",true,false))
        assertTrue(HyperStreamPolicy.allowPrefetch("Auto",true,false))
        assertEquals(20_000L,HyperStreamPolicy.stallLimitMs(false,false))
        assertEquals(25_000L,HyperStreamPolicy.stallLimitMs(false,true))
    }
}
