package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class CinemaBatchPolicyTest {
    @Test fun doubleTapZones(){assertEquals(-10000L,CinemaBatchPolicy.seekDelta(.15f));assertEquals(0L,CinemaBatchPolicy.seekDelta(.5f));assertEquals(10000L,CinemaBatchPolicy.seekDelta(.85f));assertEquals(0L,CinemaBatchPolicy.seekDelta(Float.NaN))}
    @Test fun minimizeThreshold(){assertFalse(CinemaBatchPolicy.shouldMinimize(-200f,110f));assertFalse(CinemaBatchPolicy.shouldMinimize(90f,110f));assertTrue(CinemaBatchPolicy.shouldMinimize(130f,110f))}
    @Test fun adaptiveStartup(){assertTrue(CinemaBatchPolicy.startupBufferMs(true)>CinemaBatchPolicy.startupBufferMs(false));assertTrue(CinemaBatchPolicy.stableUpgradeMs(false,true)>CinemaBatchPolicy.stableUpgradeMs(false,false))}
    @Test fun captionOptions(){assertTrue(CinemaBatchPolicy.captionFraction("Small")<CinemaBatchPolicy.captionFraction("Large"));assertEquals(0,CinemaBatchPolicy.captionBackground("Clear"))}
    @Test fun offlineFailsClosed(){assertFalse(CinemaBatchPolicy.mayDownload(false,false,true));assertFalse(CinemaBatchPolicy.mayDownload(true,true,true));assertFalse(CinemaBatchPolicy.mayDownload(true,false,false));assertTrue(CinemaBatchPolicy.mayDownload(true,false,true))}
}
