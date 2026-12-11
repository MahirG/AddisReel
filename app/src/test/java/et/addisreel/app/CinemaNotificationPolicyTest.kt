package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class CinemaNotificationPolicyTest {
    private val movie=ReleaseInboxPolicy.Entry("a",1,"new")
    private val episode=ReleaseInboxPolicy.Entry("b",3,"episodes")
    @Test fun watchedEpisodeUpdatesComeFirstWithinAllowedCategories(){
        assertEquals(listOf(episode,movie),CinemaNotificationPolicy.fresh(emptyList(),listOf(movie,episode),emptySet(),false,true,true,setOf("b")))
        assertEquals(listOf(movie),CinemaNotificationPolicy.fresh(emptyList(),listOf(movie,episode),setOf("a"),true,true,true,setOf("b")))
    }
    @Test fun noDuplicate(){assertEquals(listOf(episode),CinemaNotificationPolicy.fresh(listOf(movie),listOf(movie,episode),emptySet(),false,true,true))}
    @Test fun savedOnly(){assertEquals(listOf(movie),CinemaNotificationPolicy.fresh(emptyList(),listOf(movie,episode),setOf("a"),true,true,true))}
    @Test fun categories(){assertEquals(listOf(episode),CinemaNotificationPolicy.fresh(emptyList(),listOf(movie,episode),emptySet(),false,false,true))}
    @Test fun noReadAlerts(){assertTrue(CinemaNotificationPolicy.fresh(emptyList(),listOf(movie.copy(read=true)),emptySet(),false,true,true).isEmpty())}
}
