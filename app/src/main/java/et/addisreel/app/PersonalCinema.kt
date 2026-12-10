package et.addisreel.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable internal fun PersonalCinemaHeader(name:String,insights:PersonalCinemaPolicy.Insights,onName:(String)->Unit,onSaved:()->Unit,onCompleted:()->Unit,onContinue:()->Unit,onHistory:()->Unit,accountConnected:Boolean=false){
    var editing by remember{mutableStateOf(false)}
    // One quiet identity panel instead of a dashboard of oversized metric tiles.
    Column(Modifier.fillMaxWidth().background(
        Brush.linearGradient(listOf(AddisColors.surface,AddisColors.background,AddisColors.surface)),RoundedCornerShape(18.dp))
        .border(1.dp,AddisColors.border.copy(alpha=.20f),RoundedCornerShape(18.dp)).padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Box(Modifier.size(50.dp).background(AddisColors.background,CircleShape),contentAlignment=Alignment.Center){
                if(name.isBlank())Icon(Icons.Default.Person,null,tint=AddisColors.textSecondary,modifier=Modifier.size(24.dp))
                else Text(name.take(1).uppercase(),style=AddisType.headline,color=AddisColors.textPrimary)
            }
            Column(Modifier.weight(1f)){
                Text(name.ifBlank{"Your cinema"},style=AddisScript.style(name,AddisType.subtitle),color=AddisColors.textPrimary,maxLines=2,overflow=TextOverflow.Ellipsis)
                Text(if(accountConnected)"Connected library · Local display name" else "Personal collection · On this device",style=AddisType.caption,color=AddisColors.textSecondary)
            }
            SignatureIconButton(onClick={editing=true},haptic=true){Icon(Icons.Default.Edit,"Edit local profile name",tint=AddisColors.textSecondary)}
        }
        insights.favoriteGenre?.let{Text("Favorite genre · "+it,style=AddisType.caption,color=AddisColors.textSecondary)}
        Text("${insights.completedEpisodes} episodes completed",style=AddisType.caption,color=AddisColors.textSecondary)
        HorizontalDivider(color=AddisColors.border.copy(alpha=.45f))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
            SignatureLibraryMetric(insights.saved,"Saved",Modifier.weight(1f),onSaved)
            SignatureLibraryMetric(insights.inProgress,"In progress",Modifier.weight(1f),onContinue)
            SignatureLibraryMetric(insights.completedSeries,"Finished",Modifier.weight(1f),onCompleted)
        }
        TextButton(onClick=onHistory,modifier=Modifier.align(Alignment.End)){Text("Viewing activity")}
    }
    if(editing){
        var draft by remember(name){mutableStateOf(name)}
        AlertDialog(onDismissRequest={editing=false},title={Text("Personal cinema")},text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedTextField(value=draft,onValueChange={draft=it.take(32)},label={Text("Display name")},singleLine=true,modifier=Modifier.fillMaxWidth())
                Text("Stored only on this device. This is not an online viewer account or public comment name.",style=AddisType.caption,color=AddisColors.textSecondary)
            }
        },confirmButton={TextButton(onClick={onName(PersonalCinemaPolicy.validName(draft));editing=false}){Text("Save")}},dismissButton={TextButton(onClick={editing=false}){Text("Cancel")}})
    }
}
@Composable private fun SignatureLibraryMetric(value:Int,label:String,modifier:Modifier,onClick:()->Unit){
    Surface(onClick=onClick,modifier=modifier.heightIn(min=54.dp),shape=RoundedCornerShape(10.dp),color=androidx.compose.ui.graphics.Color.Transparent){
        Column(Modifier.padding(vertical=5.dp,horizontal=2.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)){
            Text(value.toString(),style=AddisType.headline,color=AddisColors.textPrimary)
            Text(label,style=AddisType.caption,color=AddisColors.textSecondary,maxLines=2,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
