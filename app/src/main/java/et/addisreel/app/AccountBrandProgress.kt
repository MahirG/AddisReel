package et.addisreel.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Existing transparent vector mark, no new raster asset or network dependency. */
@Composable internal fun AccountBrandProgress(label:String){
    val reduced=AddisMotion.isReduced()
    Dialog(onDismissRequest={},properties=DialogProperties(dismissOnBackPress=false,dismissOnClickOutside=false,securePolicy=androidx.compose.ui.window.SecureFlagPolicy.SecureOn)){
        Surface(shape=RoundedCornerShape(24.dp),color=Color(0xFF171922),modifier=Modifier.fillMaxWidth()){
            Column(Modifier.padding(26.dp).semantics{liveRegion=LiveRegionMode.Polite},horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(14.dp)){
                Box(Modifier.size(88.dp),contentAlignment=Alignment.Center){
                    if(reduced)Canvas(Modifier.matchParentSize()){drawCircle(Color(0xFF71303B),radius=size.minDimension/2-3.dp.toPx(),style=Stroke(3.dp.toPx()))}
                    else CircularProgressIndicator(modifier=Modifier.matchParentSize(),color=Color(0xFFFF343B),trackColor=Color(0xFF37232D),strokeWidth=3.dp)
                    OriginRibbon(Modifier.size(54.dp),1f)
                }
                Text(label,style=AddisType.subtitle,color=Color.White)
                Text("Please keep this screen open.",style=AddisType.caption,color=Color(0xFFD6D5DE))
            }
        }
    }
}
