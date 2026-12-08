package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test

class PremiereSignaturePolicyTest {
 @Test fun workerClockAcceptsMillisecondIsoUtc(){
    val base=PremiereClock.parseUtc("2026-12-08T16:00:00Z")!!
    assertEquals(base+123L,PremiereClock.parseServerUtc("2026-12-08T16:00:00.123Z"))
    assertNull(PremiereClock.parseServerUtc("2026-02-31T16:00:00.123Z"))
 }
 @Test fun serverTimeUsesMonotonicElapsedClock(){
    assertEquals(1_005_000L,PremiereSignaturePolicy.estimatedNow(1_000_000,20_000,25_000))
    assertEquals(1_000_000L,PremiereSignaturePolicy.estimatedNow(1_000_000,20_000,10_000))
 }
 @Test fun countdownPreservesDaysAndRoundsUp(){
    assertEquals(listOf(1L,1L,1L,2L),PremiereSignaturePolicy.countdown(90_061_001,0))
    assertEquals(listOf(0L,0L,0L,0L),PremiereSignaturePolicy.countdown(1,2))
 }
 @Test fun remindersRequireFreshConfirmedFutureSchedule(){
    assertTrue(PremiereSignaturePolicy.validReminder(2000,1000,true))
    assertFalse(PremiereSignaturePolicy.validReminder(2000,1000,false))
    assertFalse(PremiereSignaturePolicy.validReminder(1000,1000,true))
 }
 @Test fun releaseBoundaryRefreshesOnce(){
    assertTrue(PremiereSignaturePolicy.shouldRefreshAtRelease(1000,1000,false))
    assertFalse(PremiereSignaturePolicy.shouldRefreshAtRelease(1000,1000,true))
    assertFalse(PremiereSignaturePolicy.shouldRefreshAtRelease(2000,1000,false))
 }
}
