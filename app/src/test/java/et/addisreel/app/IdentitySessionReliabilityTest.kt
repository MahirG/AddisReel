package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class IdentitySessionReliabilityTest {
    @Test fun transientFailuresPreserveRefreshCredentials(){
        assertFalse(IdentityRegistrationPolicy.terminalRefreshFailure(503,""))
        assertFalse(IdentityRegistrationPolicy.terminalRefreshFailure(429,""))
        assertFalse(IdentityRegistrationPolicy.terminalRefreshFailure(400,"unexpected_failure"))
    }
    @Test fun explicitExpiredOrRevokedSessionsAreTerminal(){
        assertTrue(IdentityRegistrationPolicy.terminalRefreshFailure(400,"refresh_token_not_found"))
        assertTrue(IdentityRegistrationPolicy.terminalRefreshFailure(403,"session_expired"))
        assertTrue(IdentityRegistrationPolicy.terminalRefreshFailure(401,""))
    }
}
