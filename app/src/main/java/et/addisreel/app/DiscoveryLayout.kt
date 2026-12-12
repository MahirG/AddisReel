package et.addisreel.app

internal object DiscoveryLayout {
    fun isHome(tab:String, sort:String, browsing:Boolean, searching:Boolean, query:String, savedOnly:Boolean, unfinishedOnly:Boolean) =
        tab=="Home" && sort=="Featured" && !browsing && !searching && query.isBlank() && !savedOnly && !unfinishedOnly

    fun episodeCount(n:Int) = if(n==1) "1 episode" else "$n episodes"

    // Only an explicitly empty array can revoke the entire cached catalog.
    fun validSnapshot(received:Int, accepted:Int) = received==0 || accepted>0
}
