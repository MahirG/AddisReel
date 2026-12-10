package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class OtpVerificationPolicyTest {
    @Test fun normalizesPastedCodes(){
        assertEquals("001234",IdentityRegistrationPolicy.normalizeOtp(" 001 234 "))
        assertEquals("001234",IdentityRegistrationPolicy.normalizeOtp("Code: 001234"))
        assertEquals("001234",IdentityRegistrationPolicy.normalizeOtp("٠٠١٢٣٤"))
        assertEquals("",IdentityRegistrationPolicy.normalizeOtp("123456789012345"))
        assertEquals("",IdentityRegistrationPolicy.normalizeOtp("123456 or 654321"))
        assertTrue(IdentityRegistrationPolicy.validOtp("001234"))
        assertFalse(IdentityRegistrationPolicy.validOtp("12345"))
    }
    @Test fun mapsProviderFailures(){
        assertTrue(IdentityRegistrationPolicy.verificationMessage(403,"otp_expired").contains("expired"))
        assertTrue(IdentityRegistrationPolicy.verificationMessage(429,"").contains("Too many"))
        assertTrue(IdentityRegistrationPolicy.verificationMessage(409,"").contains("backup-key"))
    }
}
