package et.addisreel.app

internal object CinemaAvatarPolicy {
    val ids=listOf("cinema","family","pet","solo","strong","cute","hero","romance","music","mystery")
    const val MAX_EDGE=384
    const val TARGET_BYTES=80*1024
    const val MAX_BYTES=128*1024
    fun validSelection(id:String)=id.isEmpty()||id=="photo"||id in ids
    fun sampledSize(width:Int,height:Int):Int{
        require(width>0&&height>0)
        var sample=1
        while(maxOf(width,height)/sample>MAX_EDGE*2)sample*=2
        return sample
    }
    fun dimensions(width:Int,height:Int,edge:Int):Pair<Int,Int>{
        require(width>0&&height>0&&edge>0)
        val factor=minOf(1.0,edge.toDouble()/maxOf(width,height))
        return maxOf(1,(width*factor).toInt()) to maxOf(1,(height*factor).toInt())
    }
}
