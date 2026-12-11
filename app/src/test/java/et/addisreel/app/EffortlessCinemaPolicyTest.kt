package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class EffortlessCinemaPolicyTest {
    @Test fun metadataReuseIsBounded(){
        assertFalse(EffortlessCinemaPolicy.freshMetadata(100,null))
        assertTrue(EffortlessCinemaPolicy.freshMetadata(100,0))
        assertFalse(EffortlessCinemaPolicy.freshMetadata(45_000,0))
        assertFalse(EffortlessCinemaPolicy.freshMetadata(0,100))
    }
    @Test fun retriesOnlyTemporaryServerErrors(){
        for(code in listOf(500,502,503,504))assertTrue(EffortlessCinemaPolicy.retryableStatus(code))
        for(code in listOf(400,401,403,404,409,429,501))assertFalse(EffortlessCinemaPolicy.retryableStatus(code))
    }
}
