package et.addisreel.app

internal object CinemaBatchPolicy {
    fun seekDelta(xFraction:Float):Long=when{
        !xFraction.isFinite()->0L
        xFraction in 0f..0.32f->-10_000L
        xFraction in 0.68f..1f->10_000L
        else->0L
    }
    fun shouldMinimize(deltaY:Float,threshold:Float):Boolean=threshold>0f&&deltaY>threshold
    fun startupBufferMs(metered:Boolean):Int=if(metered)1200 else 850
    fun stableUpgradeMs(metered:Boolean,recovering:Boolean):Long=if(recovering)15_000L else if(metered)12_000L else 8_000L
    fun captionFraction(size:String):Float=when(size){"Small"->.042f;"Large"->.072f;else->.0533f}
    fun captionBackground(mode:String):Int=when(mode){"Clear"->0;"Solid"->0xFF000000.toInt();else->0x99000000.toInt()}
    // Streaming authorization alone never grants download rights.
    fun mayDownload(explicitOfflineGrant:Boolean,protectedMedia:Boolean,grantValid:Boolean):Boolean=
        explicitOfflineGrant&&!protectedMedia&&grantValid
}
