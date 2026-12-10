package et.addisreel.app
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal val OriginActionRed=Color(0xFFC91D2B)
internal val OriginBrightRed=Color(0xFFFF343B)
internal val OriginCinemaAccent=Color(0xFFFF9398)
@Composable internal fun originAccent():Color=if(AddisColors.current.isDark)OriginCinemaAccent else OriginActionRed
@Composable internal fun originPanelBrush():Brush {
    val p=AddisColors.current
    return Brush.linearGradient(if(p.isDark)listOf(Color(0xFF2B232D),Color(0xFF22232D),Color(0xFF1B2631)) else listOf(Color(0xFFF9E9EC),p.surface,p.elevated))
}
@Composable internal fun OriginSectionHeading(title:String,subtitle:String){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Box(Modifier.size(5.dp,32.dp).background(originAccent(),RoundedCornerShape(4.dp)))
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
            Text(title,style=AddisType.headline,color=AddisColors.textPrimary)
            Text(subtitle,style=AddisType.caption,color=AddisColors.textSecondary)
        }
    }
}
@Composable internal fun originSwitchColors()=SwitchDefaults.colors(checkedThumbColor=Color.White,checkedTrackColor=OriginActionRed,uncheckedTrackColor=AddisColors.elevated)
@Composable internal fun originChipColors()=FilterChipDefaults.filterChipColors(selectedContainerColor=OriginActionRed,selectedLabelColor=Color.White,selectedLeadingIconColor=Color.White)
