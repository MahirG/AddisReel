package et.addisreel.app

internal object CinemaNotificationPolicy {
    fun fresh(previous:List<ReleaseInboxPolicy.Entry>,current:List<ReleaseInboxPolicy.Entry>,savedIds:Set<String>,savedOnly:Boolean,newStories:Boolean,newEpisodes:Boolean,watchingIds:Set<String> = emptySet()):List<ReleaseInboxPolicy.Entry>{
        val known=previous.map{Triple(it.id,it.count,it.kind)}.toSet()
        return current.filter{!it.read&&Triple(it.id,it.count,it.kind) !in known&&(!savedOnly||it.id in savedIds)&&when(it.kind){"new"->newStories;"episodes"->newEpisodes;else->false}}
            .distinctBy{Triple(it.id,it.count,it.kind)}.sortedByDescending{(if(it.kind=="episodes"&&it.id in watchingIds)4 else 0)+(if(it.id in savedIds)2 else 0)}.take(5)
    }
}
