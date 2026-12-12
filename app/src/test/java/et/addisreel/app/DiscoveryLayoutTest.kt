package et.addisreel.app

import org.junit.Assert.*
import org.junit.Test

class DiscoveryLayoutTest {
    @Test fun editorialIsExclusiveToHome(){
        fun show(tab:String="Home",sort:String="Featured",browse:Boolean=false,search:Boolean=false,
                 query:String="",saved:Boolean=false,unfinished:Boolean=false)=
            DiscoveryLayout.isHome(tab,sort,browse,search,query,saved,unfinished)
        assertTrue(show())
        listOf("Category","Rankings","For You").forEach{assertFalse(show(it))}
        assertFalse(show(sort="A–Z"))
        assertFalse(show(query="አብረን"))
        assertFalse(show(browse=true))
        assertFalse(show(search=true))
        assertFalse(show(saved=true))
        assertFalse(show(unfinished=true))
    }
    @Test fun distinguishWithdrawnAndInvalid(){
        assertTrue(DiscoveryLayout.validSnapshot(0,0))
        assertFalse(DiscoveryLayout.validSnapshot(2,0))
        assertTrue(DiscoveryLayout.validSnapshot(2,1))
    }
    @Test fun episodeLabels(){
        assertEquals("1 episode",DiscoveryLayout.episodeCount(1))
        assertEquals("12 episodes",DiscoveryLayout.episodeCount(12))
    }
}
