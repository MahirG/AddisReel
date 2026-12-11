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
    @Test fun requiresFullNameAndValidUsername(){
        assertTrue(IdentityRegistrationPolicy.validRegistration("ማሂር","አማን","mahi123","viewer@example.com",""))
        assertFalse(IdentityRegistrationPolicy.validRegistration("Mahi","","mahi123","viewer@example.com",""))
        assertFalse(IdentityRegistrationPolicy.validRegistration("","Aman","mahi123","viewer@example.com",""))
        assertFalse(IdentityRegistrationPolicy.validRegistration("Mahi","Aman","","viewer@example.com",""))
        assertEquals("mahi123",IdentityRegistrationPolicy.cleanUsername("Mahi @123!"))
        assertEquals("abcdefghij",IdentityRegistrationPolicy.cleanUsername("ABCDEFGHIJK"))
        assertFalse(IdentityRegistrationPolicy.validUsername("mahi_123"))
        assertFalse(IdentityRegistrationPolicy.validUsername("mahi1234567"))
        assertFalse(IdentityRegistrationPolicy.validUsername("ማሂር"))
        assertTrue(IdentityRegistrationPolicy.validUsername("mahi123456"))
    }
    @Test fun passwordsAndEmails(){
        assertFalse(IdentityRegistrationPolicy.validEmail("missing@domain"))
        assertFalse(IdentityRegistrationPolicy.validPassword("1234567","1234567"))
        assertTrue(IdentityRegistrationPolicy.validPassword("eight123","eight123"))
        assertTrue(IdentityRegistrationPolicy.validPassword("long unique phrase","long unique phrase"))
        assertFalse(IdentityRegistrationPolicy.validPassword("long unique phrase","other unique phrase"))
    }
}
