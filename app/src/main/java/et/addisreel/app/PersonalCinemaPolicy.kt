package et.addisreel.app

/** Counts describe available catalog titles and actual local completion records, not estimated watch time. */
internal object PersonalCinemaPolicy {
    data class Story(val key:String,val title:String,val genre:String,val episodes:Int,val completed:Set<String>,val saved:Boolean,val recent:Boolean,val published:List<Int>?=null)
    data class Insights(val saved:Int,val completedSeries:Int,val completedEpisodes:Int,val inProgress:Int,val favoriteGenre:String?)
    fun insights(stories:List<Story>):Insights{
        val unique=stories.filter{it.key.isNotBlank()&&it.episodes>0}.distinctBy{it.key}
        val counts=unique.associate{it.key to (it.published?.distinct()?.count{n->n.toString() in it.completed} ?: EpisodeNumbers(it.episodes).completed(it.completed))}
        val finished=unique.count{counts[it.key]==(it.published?.distinct()?.size?:it.episodes)}
        val active=unique.count{(it.recent||(counts[it.key]?:0)>0)&&counts[it.key]!=(it.published?.distinct()?.size?:it.episodes)}
        val genres=unique.filter{it.genre.isNotBlank()&&(counts[it.key]?:0)>0}.groupBy{it.genre}
            .mapValues{(_,titles)->titles.sumOf{counts[it.key]?:0}}
        val top=genres.entries.sortedWith(compareByDescending<Map.Entry<String,Int>>{it.value}.thenBy{it.key}).firstOrNull()?.key
        return Insights(unique.count{it.saved},finished,counts.values.sum(),active,top)
    }
    fun validName(input:String):String = input.trim().replace(Regex("\\s+")," ").take(32)
}
