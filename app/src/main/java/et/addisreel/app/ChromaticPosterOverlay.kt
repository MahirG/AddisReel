package et.addisreel.app

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Weak keys do not retain decoded bitmaps after Coil evicts them. */
private val paletteCache=java.util.WeakHashMap<Bitmap,Pair<Int,Int>>()

/** No second download or full-size bitmap allocation. Software poster decode is opt-in. */
internal fun posterPalette(drawable:Drawable):Pair<Int,Int> {
    val bitmap=(drawable as? BitmapDrawable)?.bitmap ?: return PosterGradientPolicy.fallback
    if(bitmap.isRecycled || (android.os.Build.VERSION.SDK_INT >= 26 && bitmap.config==Bitmap.Config.HARDWARE) || bitmap.width<1 || bitmap.height<1)return PosterGradientPolicy.fallback
    synchronized(paletteCache){paletteCache[bitmap]?.let{return it}}
    val result=runCatching {
        val pixels=IntArray(144){i->
            val x=((i%12+.5f)*bitmap.width/12f).toInt().coerceIn(0,bitmap.width-1)
            val y=((i/12+.5f)*bitmap.height/12f).toInt().coerceIn(0,bitmap.height-1)
            bitmap.getPixel(x,y)
        }
        PosterGradientPolicy.fromPixels(pixels)
    }.getOrDefault(PosterGradientPolicy.fallback)
    synchronized(paletteCache){if(paletteCache.size>=HyperFluidPolicy.MAX_PALETTES)paletteCache.clear();paletteCache[bitmap]=result}
    return result
}

@Composable
internal fun ChromaticPosterOverlay(palette:Pair<Int,Int>,modifier:Modifier=Modifier,hero:Boolean) {
    val primary=Color(palette.first)
    val secondary=Color(palette.second)
    Box(modifier.drawWithCache{
        val horizontal=Brush.horizontalGradient(
            0f to primary.copy(alpha=if(hero).20f else .25f),
            .50f to Color.Transparent,
            1f to secondary.copy(alpha=if(hero).14f else .25f)
        )
        val vertical=Brush.verticalGradient(
            0f to Color.Transparent,
            .38f to Color.Transparent,
            .70f to primary.copy(alpha=if(hero).66f else .50f),
            1f to secondary.copy(alpha=.98f)
        )
        onDrawBehind{drawRect(horizontal);drawRect(vertical)}
    })
}
