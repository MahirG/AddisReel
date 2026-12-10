package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class CinemaCompletionPolicyTest {
    @Test fun timers(){assertEquals(0L,CinemaCompletionPolicy.deadline(1000L,0));assertEquals(901000L,CinemaCompletionPolicy.deadline(1000L,15));assertEquals(0L,CinemaCompletionPolicy.deadline(1000L,-1))}
    @Test fun completionIsNotInferred(){assertEquals(.99f,CinemaCompletionPolicy.episodeProgress(false,100,100),.001f);assertEquals(1f,CinemaCompletionPolicy.episodeProgress(true,0,0),.001f);assertEquals(0f,CinemaCompletionPolicy.episodeProgress(false,100,0),.001f)}
    @Test fun explicitInterestsAreBounded(){assertEquals(mapOf("Drama" to 6,"Romance" to 3),CinemaCompletionPolicy.affinities(mapOf("Drama" to Int.MAX_VALUE),setOf("Drama","Romance")));assertEquals(emptyMap<String,Int>(),CinemaCompletionPolicy.affinities(emptyMap(),emptySet()))}
}
