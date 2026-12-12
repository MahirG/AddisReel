package et.addisreel.app

import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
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

@Composable internal fun PersonalCinemaHeader(name:String,insights:PersonalCinemaPolicy.Insights,onName:(String)->Unit,onSaved:()->Unit,onCompleted:()->Unit,onContinue:()->Unit,onHistory:()->Unit,accountConnected:Boolean=false,compact:Boolean=false,avatar:String="",photo:java.io.File?=null,photoRevision:Int=0,nameLocked:Boolean=false,onAvatar:(String)->Unit={}){
    var editing by remember{mutableStateOf(false)}
    var choosingAvatar by remember{mutableStateOf(false)}
    val p=AddisColors.current
    val red=if(p.isDark)Color(0xFFFF343B) else Color(0xFFC91D2B)
    val gradient=originPanelBrush()
    Column(Modifier.fillMaxWidth().background(
        gradient,RoundedCornerShape(18.dp))
        .border(1.dp,red.copy(alpha=.14f),RoundedCornerShape(18.dp)).padding(if(compact)12.dp else 16.dp),verticalArrangement=Arrangement.spacedBy(if(compact)6.dp else 12.dp)){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Surface(onClick={choosingAvatar=true},shape=CircleShape,color=Color.Transparent){
                CinemaAvatar(avatar,photo,photoRevision,name,Modifier.size(if(compact)48.dp else 68.dp))
            }
            Column(Modifier.weight(1f)){
                Text(name.ifBlank{"Your cinema"},style=AddisScript.titleStyle(name,if(compact)AddisType.subtitle else AddisType.headline),color=AddisColors.textPrimary,maxLines=2,overflow=TextOverflow.Ellipsis)
                Text(if(nameLocked)"Cinema name" else if(accountConnected)"Connected library" else "Guest · On this device",style=AddisType.caption,color=AddisColors.textSecondary)
            }
            SignatureIconButton(onClick={if(nameLocked)choosingAvatar=true else editing=true},haptic=true){Icon(if(nameLocked)Icons.Default.PhotoCamera else Icons.Default.Edit,if(nameLocked)"Change profile picture" else "Edit profile",tint=AddisColors.textPrimary)}
        }
        if(!compact){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Column(Modifier.weight(1f).background(p.surface.copy(alpha=.38f),RoundedCornerShape(12.dp)).padding(10.dp)){
                    Text("${insights.completedEpisodes}",style=AddisType.headline,color=originAccent())
                    Text("Episodes completed",style=AddisType.caption,color=p.textSecondary)
                }
                Column(Modifier.weight(1f).background(p.surface.copy(alpha=.38f),RoundedCornerShape(12.dp)).padding(10.dp)){
                    Text(insights.favoriteGenre?:"—",style=AddisType.subtitle,color=p.textPrimary,maxLines=2,overflow=TextOverflow.Ellipsis)
                    Text("Favorite genre",style=AddisType.caption,color=p.textSecondary)
                }
            }
        }
        HorizontalDivider(color=AddisColors.border.copy(alpha=.25f))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
            SignatureLibraryMetric(insights.saved,"Saved",Modifier.weight(1f),onSaved)
            SignatureLibraryMetric(insights.inProgress,"In progress",Modifier.weight(1f),onContinue)
            SignatureLibraryMetric(insights.completedSeries,"Finished",Modifier.weight(1f),onCompleted)
        }
        if(!compact)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick={if(nameLocked)choosingAvatar=true else editing=true},modifier=Modifier.weight(1f)){
                Text(if(nameLocked)"Edit picture" else "Edit profile",color=originAccent())
            }
            TextButton(onClick=onHistory,modifier=Modifier.weight(1f)){Text("Viewing history",color=p.textPrimary)}
        }
    }
    if(choosingAvatar)CinemaAvatarPicker(avatar,photo,onAvatar,{choosingAvatar=false})
    if(editing){
        var draft by remember(name){mutableStateOf(name)}
        AlertDialog(onDismissRequest={editing=false},title={Text("Edit profile")},text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedTextField(value=draft,onValueChange={draft=it.take(32)},label={Text("Display name")},singleLine=true,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(15.dp),colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=OriginBrightRed))
                TextButton(onClick={editing=false;choosingAvatar=true}){Text("Choose profile picture")}
                Text("Stored only on this device. This is not an online viewer account or public comment name.",style=AddisType.caption,color=AddisColors.textSecondary)
            }
        },confirmButton={TextButton(onClick={onName(PersonalCinemaPolicy.validName(draft));editing=false}){Text("Save")}},dismissButton={TextButton(onClick={editing=false}){Text("Cancel")}})
    }
}
@Composable private fun SignatureLibraryMetric(value:Int,label:String,modifier:Modifier,onClick:()->Unit){
    Surface(onClick=onClick,modifier=modifier.heightIn(min=54.dp),shape=RoundedCornerShape(10.dp),color=androidx.compose.ui.graphics.Color.Transparent){
        Column(Modifier.padding(vertical=5.dp,horizontal=2.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)){
            Text(value.toString(),style=AddisType.subtitle,color=AddisColors.textPrimary)
            Text(label,style=AddisType.caption,color=AddisColors.textSecondary,maxLines=2,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

/** All four library filters fit normal phones; larger type uses a two-by-two layout. */
@Composable internal fun LibrarySignatureTabs(selected:String,onSelect:(String)->Unit){
    val p=AddisColors.current
    val red=if(p.isDark)Color(0xFFFF343B) else Color(0xFFC91D2B)
    val tabs=listOf("Saved" to "Saved","Continue" to "Continue","History" to "History","Completed" to "Finished")
    val large=LocalDensity.current.fontScale>=1.2f || androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp<340
    Column(Modifier.fillMaxWidth().selectableGroup().background(p.surface,RoundedCornerShape(14.dp)).padding(4.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
        tabs.chunked(if(large)2 else 4).forEach{group->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)){
                group.forEach{(key,label)->
                    val active=selected==key
                    Column(Modifier.weight(1f).heightIn(min=48.dp).clip(RoundedCornerShape(10.dp))
                        .background(if(active)red.copy(alpha=.14f) else Color.Transparent)
                        .selectable(selected=active,role=Role.Tab,onClick={onSelect(key)}).padding(horizontal=2.dp,vertical=6.dp),
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                        Text(label,style=AddisType.caption,color=if(active)p.textPrimary else p.textSecondary,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.size(18.dp,2.dp).background(if(active)red else Color.Transparent,RoundedCornerShape(2.dp)))
                    }
                }
            }
        }
    }
}
