package et.addisreel.app

internal data class SignatureEpisode(val number:Int,val title:String,val seconds:Int)

internal object SignaturePolicy {
    /** Give a trailing translation its own line, preserving years and ordinary parentheses. */
    fun posterTitle(value:String):Pair<String,String?> {
        val start=value.lastIndexOf('(')
        if(start<=0 || !value.endsWith(')')) return value to null
        val original=value.substring(0,start).trimEnd()
        val translation=value.substring(start+1,value.lastIndex).trim()
        if(!AddisScript.hasEthiopic(original) || AddisScript.hasEthiopic(translation) ||
            translation.none{it in 'a'..'z'||it in 'A'..'Z'}) return value to null
        return original to translation
    }

    fun chapters(rows:List<SignatureEpisode>)=rows.filter{it.number in 1..10000}
        .distinctBy{it.number}.sortedBy{it.number}

    fun runtime(seconds:Int):String?=if(seconds<=0)null
        else "${seconds/60}:${(seconds%60).toString().padStart(2,'0')}"

    fun spotlight(resume:Int?,finished:Boolean,locked:Boolean)=when {
        locked -> "View access"
        finished -> "Watch again"
        resume!=null -> "Resume · Ep $resume"
        else -> "Watch now"
    }

    fun suggestion(first:String,last:String,alternative:String):String {
        val given=IdentityRegistrationPolicy.cleanUsername(first)
        val surname=IdentityRegistrationPolicy.cleanUsername(last)
        return if(given.isBlank()&&surname.isBlank())alternative
            else (given+surname.take(2)).take(IdentityRegistrationPolicy.MAX_USERNAME)
    }

    fun recommendedIds(ids:List<String>,featured:Set<String>,recent:Set<String>)=
        ids.asSequence().filter{it.isNotBlank() && it !in featured && it !in recent}
            .distinct().take(8).toList()

    fun transferLabel(confirmed:Long,sent:Long,total:Long):String {
        if(total<=0L)return "Checking file"
        fun percent(n:Long)=(100.0*n.coerceIn(0L,total)/total).toInt()
        val acknowledged=percent(confirmed)
        val transmitted=percent(maxOf(sent,confirmed))
        return if(transmitted>acknowledged)"$transmitted% sent · $acknowledged% confirmed"
            else "$acknowledged% confirmed"
    }
}
