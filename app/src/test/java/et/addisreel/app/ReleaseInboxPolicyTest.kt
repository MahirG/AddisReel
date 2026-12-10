package et.addisreel.app
import org.junit.Assert.*
import org.junit.Test
class ReleaseInboxPolicyTest {
    @Test fun baselineDoesNotCreateFakeNotifications(){
        assertTrue(ReleaseInboxPolicy.changes(null,mapOf("a" to 2)).isEmpty())
    }
    @Test fun detectsNewAndIncreasedCountsOnly(){
        val entries=ReleaseInboxPolicy.changes(mapOf("a" to 1,"b" to 3),mapOf("a" to 2,"b" to 2,"c" to 1))
        assertEquals(listOf("episodes","new"),entries.map{it.kind})
        assertEquals(listOf("a","c"),entries.map{it.id})
    }
    @Test fun withdrawnTitlesRemovedAndDuplicatesSuppressed(){
        val a=ReleaseInboxPolicy.Entry("a",2,"episodes")
        val b=ReleaseInboxPolicy.Entry("b",1,"new")
        assertEquals(listOf(a),ReleaseInboxPolicy.merge(listOf(a,b),listOf(a),mapOf("a" to 2)))
    }
}
