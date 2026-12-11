package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class CinemaInstantPolicyTest {
    @Test fun returningIntroPreservesOriginalCinematicTiming(){
        assertEquals(3500,OriginPolicy.INTRO_MS)
        assertEquals(OriginPolicy.INTRO_MS,CinemaInstantPolicy.RETURN_INTRO_MS)
    }
    @Test fun repeatedNavigationDoesNotResyncImmediately(){
        assertTrue(CinemaInstantPolicy.syncDue(0,-1))
        assertFalse(CinemaInstantPolicy.syncDue(59_999,0))
        assertTrue(CinemaInstantPolicy.syncDue(60_000,0))
        assertTrue(CinemaInstantPolicy.syncDue(1,10))
    }
    @Test fun onlyActualOwnerCookieTriggersSessionProbe(){
        assertFalse(CinemaInstantPolicy.hasOwnerCookie(""))
        assertFalse(CinemaInstantPolicy.hasOwnerCookie("other=hello"))
        assertFalse(CinemaInstantPolicy.hasOwnerCookie("__Host-addisreel_session="))
        assertTrue(CinemaInstantPolicy.hasOwnerCookie("other=x; __Host-addisreel_session=token"))
    }
}
