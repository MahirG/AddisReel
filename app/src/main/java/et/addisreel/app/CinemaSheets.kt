package et.addisreel.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Shared editorial sheet heading with a stable accessible close action. */
@Composable internal fun CinemaSheetHeading(title:String,subtitle:String,onClose:()->Unit){
    Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Box(Modifier.size(3.dp,28.dp).background(OriginBrightRed,RoundedCornerShape(3.dp)))
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
            Text(title,style=AddisScript.style(title,AddisType.title),maxLines=2,overflow=TextOverflow.Ellipsis)
            if(subtitle.isNotBlank())Text(subtitle,style=AddisType.caption,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
        }
        IconButton(onClick=onClose,modifier=Modifier.size(48.dp)){Icon(Icons.Filled.Close,"Close sheet")}
    }
}

/** Shared native preference controls. No horizontal scrolling or fixed text heights. */
@Composable internal fun CinemaPreferenceGroup(title:String,content:@Composable ColumnScope.()->Unit){
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(7.dp)){
        Text(title,style=AddisType.metadata,color=Color(0xFFFF9398),modifier=Modifier.padding(start=4.dp))
        Surface(color=Color(0xFF202129),shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
        }
    }
}
@Composable internal fun CinemaPreferenceLabel(title:String,detail:String?=null){
    Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
        Text(title,style=AddisType.action,color=AddisCinema.text)
        if(detail!=null)Text(detail,style=AddisType.caption,color=AddisCinema.muted)
    }
}
@Composable internal fun CinemaPreferenceChoices(options:List<String>,selected:String,columns:Int,onSelect:(String)->Unit){
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val fontScale=LocalDensity.current.fontScale
        val count=if(maxWidth<260.dp||fontScale>1.25f)minOf(columns,2) else columns
        Column(Modifier.fillMaxWidth().selectableGroup(),verticalArrangement=Arrangement.spacedBy(5.dp)){
            options.chunked(count.coerceAtLeast(1)).forEach{group->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    group.forEach{label->
                        val active=selected==label
                        val reduced=AddisMotion.isReduced()
                        val color=animateColorAsState(if(active)Color(0xFFC91D2B) else Color(0xFF2B2C36),animationSpec=if(reduced)snap() else tween(140),label="preference selection").value
                        Box(Modifier.weight(1f).heightIn(min=48.dp).clip(RoundedCornerShape(11.dp)).background(color).selectable(active,onClick={onSelect(label)},role=Role.RadioButton).padding(horizontal=5.dp,vertical=10.dp),contentAlignment=Alignment.Center){
                            Text(label,style=AddisScript.style(label,AddisType.action),color=if(active)Color.White else AddisCinema.text,textAlign=TextAlign.Center)
                        }
                    }
                    repeat(count-group.size){Spacer(Modifier.weight(1f))}
                }
            }
        }
    }
}
@Composable internal fun CinemaPreferenceToggle(title:String,checked:Boolean,onChecked:(Boolean)->Unit,detail:String?=null){
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
            Text(title,style=AddisType.action,color=AddisCinema.text)
            if(detail!=null)Text(detail,style=AddisType.caption,color=AddisCinema.muted)
        }
        Switch(checked=checked,onCheckedChange=onChecked,colors=SwitchDefaults.colors(checkedThumbColor=Color.White,checkedTrackColor=Color(0xFFC91D2B),uncheckedTrackColor=Color(0xFF30313B),uncheckedBorderColor=Color(0xFF555866)))
    }
}
