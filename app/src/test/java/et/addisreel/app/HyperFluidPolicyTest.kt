package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class HyperFluidPolicyTest {
    @Test fun compactImagesAreBoundedByDisplayAndMemory(){
        assertEquals(320,HyperFluidPolicy.tileWidth(360,2f,true,false))
        assertEquals(640,HyperFluidPolicy.tileWidth(400,3f,true,false))
        assertEquals(320,HyperFluidPolicy.tileWidth(400,3f,true,true))
        assertEquals(320,HyperFluidPolicy.tileWidth(800,2f,true,true))
        assertEquals(640,HyperFluidPolicy.tileWidth(800,4f,true,false))
    }
    @Test fun constrainedDevicesAvoidExtraWork(){
        assertEquals(0,HyperFluidPolicy.posterFadeMs(true,false))
        assertEquals(0,HyperFluidPolicy.posterFadeMs(false,true))
        assertEquals(120,HyperFluidPolicy.posterFadeMs(false,false))
        assertEquals(0,HyperFluidPolicy.posterWarmCount(true))
        assertEquals(2,HyperFluidPolicy.posterWarmCount(false))
    }
}
