package et.addisreel.app

/** Deterministic, low-cost palette derived from the already decoded poster. */
internal object PosterGradientPolicy {
    val fallback = 0xFF101C35.toInt() to 0xFF36142D.toInt()
    private fun shade(hue: Int): Int {
        val colors = intArrayOf(0xFF3A1421.toInt(),0xFF392619.toInt(),0xFF343019.toInt(),0xFF183326.toInt(),0xFF133431.toInt(),0xFF152A3D.toInt(),0xFF171E40.toInt(),0xFF2B1C40.toInt(),0xFF36142D.toInt(),0xFF3A1528.toInt(),0xFF3A1523.toInt(),0xFF3A1421.toInt())
        return colors[hue.coerceIn(0,11)]
    }
    fun fromPixels(pixels: IntArray): Pair<Int,Int> {
        val weights = IntArray(12)
        for(p in pixels) {
            if ((p ushr 24) < 128) continue
            val r=(p ushr 16) and 255; val g=(p ushr 8) and 255; val b=p and 255
            val hi=maxOf(r,g,b); val lo=minOf(r,g,b); val d=hi-lo
            if(hi<45 || d<28 || (hi>235 && lo>185))continue
            val h=when(hi){r->60f*(g-b)/d;g->120f+60f*(b-r)/d;else->240f+60f*(r-g)/d}
            val bucket=(((h+360f)%360f)/30f).toInt().coerceIn(0,11)
            weights[bucket]+=d
        }
        val first=weights.indices.maxByOrNull{weights[it]} ?: return fallback
        if(weights[first]==0)return fallback
        val second=weights.indices.filter{it!=first}.maxByOrNull{weights[it]} ?: first
        val accent=if(weights[second]>weights[first]/3) shade(second) else shade((first+3)%12)
        return shade(first) to accent
    }
}
