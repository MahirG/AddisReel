package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class IdentityRegistrationPolicyTest {
    @Test fun ethiopianNamesAndOptionalFields(){
        assertTrue(IdentityRegistrationPolicy.validDetails("ማሂር","","","viewer@example.com",""))
        assertFalse(IdentityRegistrationPolicy.validDetails("","","","viewer@example.com",""))
        assertFalse(IdentityRegistrationPolicy.validDetails("123","","","viewer@example.com",""))
        assertEquals("+251912345678",IdentityRegistrationPolicy.normalizedPhone("0912 345 678"))
        assertEquals("+251712345678",IdentityRegistrationPolicy.normalizedPhone("+251 712345678"))
        assertNull(IdentityRegistrationPolicy.normalizedPhone("12345"))
    }
    @Test fun passwordsAndEmails(){
        assertFalse(IdentityRegistrationPolicy.validEmail("missing@domain"))
        assertFalse(IdentityRegistrationPolicy.validPassword("1234567","1234567"))
        assertTrue(IdentityRegistrationPolicy.validPassword("eight123","eight123"))
        assertTrue(IdentityRegistrationPolicy.validPassword("long unique phrase","long unique phrase"))
        assertFalse(IdentityRegistrationPolicy.validPassword("long unique phrase","other unique phrase"))
    }
}
