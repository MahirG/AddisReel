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

@Composable internal fun PersonalCinemaHeader(name:String,insights:PersonalCinemaPolicy.Insights,onName:(String)->Unit,onSaved:()->Unit,onCompleted:()->Unit,onContinue:()->Unit,onHistory:()->Unit){
    var editing by remember{mutableStateOf(false)}
    val compact=LocalDensity.current.fontScale>=1.5f
    Card(shape=RoundedCornerShape(AddisRadius.sheet),modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=AddisColors.surface)){
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(AddisColors.accent.copy(alpha=.10f),AddisColors.elevated,AddisColors.surface))).padding(18.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Box(Modifier.size(52.dp).background(AddisColors.background,CircleShape).border(1.dp,AddisColors.accent.copy(alpha=.35f),CircleShape),contentAlignment=Alignment.Center){
                    if(name.isBlank())Icon(Icons.Default.Person,null,tint=AddisColors.accent,modifier=Modifier.size(28.dp))
                    else Text(name.take(1).uppercase(),style=AddisType.headline,color=AddisColors.accent)
                }
                Column(Modifier.weight(1f)){
                    Text(name.ifBlank{"Your cinema"},style=AddisScript.style(name,AddisType.headline),color=AddisColors.textPrimary,maxLines=2,overflow=TextOverflow.Ellipsis)
                    Text("Personal viewing space · This device",style=AddisType.caption,color=AddisColors.textSecondary)
                }
                SignatureIconButton(onClick={editing=true},haptic=true){Icon(Icons.Default.Edit,"Edit local profile name",tint=AddisColors.accent)}
            }
            HorizontalDivider(color=AddisColors.border.copy(alpha=.4f))
            if(compact){
                PersonalMetric(insights.saved,"Saved stories",Icons.Default.BookmarkBorder,onSaved)
                PersonalMetric(insights.inProgress,"In progress",Icons.Default.PlayCircle,onContinue)
                PersonalMetric(insights.completedSeries,"Finished series",Icons.Default.CheckCircle,onCompleted)
                PersonalMetric(insights.completedEpisodes,"Episodes completed",Icons.Default.History,onHistory)
            }else{
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Box(Modifier.weight(1f)){PersonalMetric(insights.saved,"Saved",Icons.Default.BookmarkBorder,onSaved)}
                    Box(Modifier.weight(1f)){PersonalMetric(insights.inProgress,"In progress",Icons.Default.PlayCircle,onContinue)}
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Box(Modifier.weight(1f)){PersonalMetric(insights.completedSeries,"Finished series",Icons.Default.CheckCircle,onCompleted)}
                    Box(Modifier.weight(1f)){PersonalMetric(insights.completedEpisodes,"Episodes completed",Icons.Default.History,onHistory)}
                }
            }
            insights.favoriteGenre?.let{genre->
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Icon(Icons.Default.Movie,null,tint=AddisColors.accent,modifier=Modifier.size(18.dp))
                    Column(Modifier.weight(1f)){
                        Text("Most completed genre",style=AddisType.caption,color=AddisColors.textSecondary)
                        Text(genre,style=AddisScript.style(genre,AddisType.action),color=AddisColors.textPrimary)
                    }
                }
            }
            Text("Counts reflect available stories and local episode-completion records.",style=AddisType.caption,color=AddisColors.textMuted)
        }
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
@Composable private fun PersonalMetric(value:Int,label:String,icon:androidx.compose.ui.graphics.vector.ImageVector,onClick:()->Unit){
    Surface(onClick=onClick,modifier=Modifier.fillMaxWidth().heightIn(min=78.dp),shape=RoundedCornerShape(AddisRadius.large),color=AddisColors.background){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(value.toString(),style=AddisType.statistics,color=AddisColors.accent,modifier=Modifier.weight(1f));Icon(icon,null,tint=AddisColors.accent,modifier=Modifier.size(18.dp))}
            Text(label,style=AddisType.caption,color=AddisColors.textSecondary)
        }
    }
}
