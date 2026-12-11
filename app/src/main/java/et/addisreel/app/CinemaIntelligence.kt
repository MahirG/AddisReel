package et.addisreel.app

import java.text.Normalizer
import java.util.Locale

/** Local discovery, with no viewing-history upload and no fabricated popularity. */
internal object CinemaIntelligence {
    data class Mood(val title:String,val keywords:List<String>)
    val moods=listOf(
        Mood("Romance",listOf("romance","romantic","love","ፍቅር")),
        Mood("Revenge",listOf("revenge","vengeance","በቀል")),
        Mood("Betrayal",listOf("betrayal","betrayed","deception","ክህደት","ውሸት")),
        Mood("Mystery",listOf("mystery","secret","thriller","ሚስጥር","ምስጢር")),
        Mood("Family",listOf("family","families","parent","ቤተሰብ"))
    )
    // Ethiopian orthographic search variants only; preserve original display text.
    private val equivalentGroups=listOf("ሀሐኀ","ሁሑኁ","ሂሒኂ","ሃሓኃ","ሄሔኄ","ህሕኅ","ሆሖኆ","ሰሠ","ሱሡ","ሲሢ","ሳሣ","ሴሤ","ስሥ","ሶሦ","ጸፀ","ጹፁ","ጺፂ","ጻፃ","ጼፄ","ጽፅ","ጾፆ","አዐ","ኡዑ","ኢዒ","ኣዓ","ኤዔ","እዕ","ኦዖ")
    private val equivalents=equivalentGroups.flatMap{g->g.map{it to g.first()}}.toMap()
    fun normalize(value:String):String=Normalizer.normalize(value,Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        .map{equivalents[it]?:it}.joinToString("").replace(Regex("[^\\p{L}\\p{N}]+")," ").trim()
    private val genreAliases=listOf(listOf("romance","romantic","love","ፍቅር"),listOf("family","ቤተሰብ"),listOf("comedy","ኮሜዲ","ቀልድ"),listOf("drama","ድራማ"),listOf("action","አክሽን"),listOf("mystery","secret","ሚስጥር","ምስጢር"),listOf("revenge","በቀል"),listOf("betrayal","ክህደት")).map{group->group.map(::normalize).toSet()}
    private fun containsToken(haystack:String,token:String):Boolean = haystack.contains(token)||genreAliases.any{group->token in group&&group.any{alias->if(alias.any{it.code in 0x1200..0x137F})haystack.contains(alias) else alias in haystack.split(" ")}}
    fun matches(query:String,vararg fields:String):Boolean {
        val tokens=normalize(query).split(" ").filter{it.isNotBlank()}
        val haystack=fields.joinToString(" "){normalize(it)}
        return tokens.all{containsToken(haystack,it)}
    }
    fun score(query:String,title:String,genre:String,description:String):Int {
        val q=normalize(query);if(q.isBlank())return 0
        val t=normalize(title)
        return when{t==q->100;t.startsWith(q)->80;t.contains(q)->60;matches(q,title)->45;matches(q,genre)->30;matches(q,description)->10;matches(q,title,genre,description)->5;else->0}
    }
    /** Recency and saved titles add bounded local signals; never use demographics. */
    fun genreAffinity(historyGenres:List<String>,savedGenres:List<String>,preferred:Set<String>):Map<String,Int> {
        val scores=mutableMapOf<String,Int>()
        fun add(genre:String,points:Int){if(genre.isNotBlank())scores[genre]=((scores[genre]?:0)+points).coerceAtMost(6)}
        historyGenres.take(12).forEachIndexed{index,genre->add(genre,if(index<3)2 else 1)}
        savedGenres.distinct().take(20).forEach{add(it,1)}
        preferred.forEach{add(it,3)}
        return scores
    }
    fun matchesMood(mood:String,genre:String,description:String):Boolean {
        val definition=moods.find{it.title==mood}?:return mood=="All"
        val text=normalize("$genre $description")
        val tokens=text.split(" ").toSet()
        return definition.keywords.any{keyword->val k=normalize(keyword);if(k.any{it.code in 0x1200..0x137F})text.contains(k) else k in tokens}
    }
    fun availableMoods(metadata:List<Pair<String,String>>):List<String> =
        moods.filter{m->metadata.any{matchesMood(m.title,it.first,it.second)}}.map{it.title}
    fun reason(genre:String,saved:Boolean,completed:Boolean,affinity:Map<String,Int>,personalized:Boolean):String = when{
        !personalized->"From the catalog"
        saved&&!completed->"From your saved stories"
        (affinity[genre]?:0)>0&&!completed->"More of the genres you watch"
        !completed->"Discover something different"
        else->"Watch again"
    }
}
