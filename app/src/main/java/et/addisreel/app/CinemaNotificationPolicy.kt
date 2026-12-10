package et.addisreel.app

internal object CinemaNotificationPolicy {
    fun fresh(previous:List<ReleaseInboxPolicy.Entry>,current:List<ReleaseInboxPolicy.Entry>,savedIds:Set<String>,savedOnly:Boolean,newStories:Boolean,newEpisodes:Boolean):List<ReleaseInboxPolicy.Entry>{
        val known=previous.map{Triple(it.id,it.count,it.kind)}.toSet()
        return current.filter{!it.read&&Triple(it.id,it.count,it.kind) !in known&&(!savedOnly||it.id in savedIds)&&when(it.kind){"new"->newStories;"episodes"->newEpisodes;else->false}}
            .distinctBy{Triple(it.id,it.count,it.kind)}.take(5)
    }
}
