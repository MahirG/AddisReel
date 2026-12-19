package et.addisreel.app

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

internal val CinemaLatin = FontFamily(
    Font(R.font.jakarta_regular),
    Font(R.font.jakarta_bold,FontWeight.ExtraBold)
)
private val CinemaEthiopic = FontFamily(Font(R.font.benaiah))
internal fun cinemaFamily(value:String) =
    if (value.any { it.code in 0x1200..0x139f || it.code in 0x2d80..0x2ddf }) CinemaEthiopic else CinemaLatin
