package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class CinemaAvatarPolicyTest {
    @Test fun choicesAreUniqueAndBounded(){assertEquals(10,CinemaAvatarPolicy.ids.distinct().size);assertTrue(CinemaAvatarPolicy.validSelection("photo"));assertFalse(CinemaAvatarPolicy.validSelection("../photo"))}
    @Test fun imageDimensionsPreserveAspectWithoutUpscaling(){
        assertEquals(384 to 288,CinemaAvatarPolicy.dimensions(4000,3000,384))
        assertEquals(100 to 80,CinemaAvatarPolicy.dimensions(100,80,384))
        assertEquals(288 to 384,CinemaAvatarPolicy.dimensions(3000,4000,384))
        assertEquals(8,CinemaAvatarPolicy.sampledSize(4000,3000))
    }
}
