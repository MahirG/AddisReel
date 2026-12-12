package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class LiquidCinemaPolicyTest {
    @Test fun parallaxIsBoundedAndReducedMotionIsStill(){
        assertEquals(0f,LiquidCinemaPolicy.offset(3,0,.5f,true),.001f)
        assertEquals(1f,LiquidCinemaPolicy.offset(3,0,.5f,false),.001f)
        assertEquals(-1f,LiquidCinemaPolicy.offset(0,3,-.5f,false),.001f)
        assertEquals(1f,LiquidCinemaPolicy.artScale(0f),.001f)
        assertEquals(0f,LiquidCinemaPolicy.artShift(0f),.001f)
        assertEquals(.055f,LiquidCinemaPolicy.artShift(1f),.001f)
        assertEquals(1.12f,LiquidCinemaPolicy.artScale(1f),.001f)
        assertTrue((LiquidCinemaPolicy.artScale(1f)-1f)/2f>=kotlin.math.abs(LiquidCinemaPolicy.artShift(1f)))
        assertEquals(-.016f,LiquidCinemaPolicy.textShift(1f),.001f)
        assertEquals(.98f,LiquidCinemaPolicy.cardScale(1f),.001f)
    }
    @Test fun soloDragIsResponsiveAndBounded(){
        assertEquals(0f,LiquidCinemaPolicy.soloDrag(0f,20f,0f),.001f)
        assertEquals(-.36f,LiquidCinemaPolicy.soloDrag(0f,60f,300f),.001f)
        assertEquals(-.7f,LiquidCinemaPolicy.soloDrag(0f,500f,300f),.001f)
        assertEquals(.7f,LiquidCinemaPolicy.soloDrag(0f,-500f,300f),.001f)
        assertEquals(0f,LiquidCinemaPolicy.soloDrag(-.36f,-60f,300f),.001f)
    }
    @Test fun directionReversalRestoresNavigationQuickly(){
        assertEquals(-15f,LiquidCinemaPolicy.accumulate(-10f,-5f),.001f)
        assertEquals(5f,LiquidCinemaPolicy.accumulate(-15f,5f),.001f)
        assertTrue(LiquidCinemaPolicy.threshold(1f)<LiquidCinemaPolicy.threshold(-1f))
        assertEquals(220,LiquidCinemaPolicy.DOCK_MS)
    }
}
