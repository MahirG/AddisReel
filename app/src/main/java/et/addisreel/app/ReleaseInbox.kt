package et.addisreel.app

import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

internal object ReleaseInboxPolicy {
    data class Entry(val id:String,val count:Int,val kind:String,val read:Boolean=false)
    fun changes(previous:Map<String,Int>?,current:Map<String,Int>):List<Entry> =
        if(previous==null) emptyList() else current.entries.sortedBy{it.key}.mapNotNull{(id,count)->
            val old=previous[id]
            when{count<=0->null;old==null->Entry(id,count,"new");count>old->Entry(id,count,"episodes");else->null}
        }
    fun merge(old:List<Entry>,fresh:List<Entry>,current:Map<String,Int>):List<Entry> =
        (old+fresh).filter{current.containsKey(it.id)&&it.count<=(current[it.id]?:0)}.distinctBy{Triple(it.id,it.count,it.kind)}.sortedBy{it.read}.take(50)
}
internal object ReleaseInbox {
    private const val BASE="release_inbox_baseline"
    private const val ITEMS="release_inbox_items"
    fun read(p:SharedPreferences):List<ReleaseInboxPolicy.Entry> = runCatching{
        val a=JSONArray(p.getString(ITEMS,"[]"))
        (0 until minOf(a.length(),50)).map{val o=a.getJSONObject(it);ReleaseInboxPolicy.Entry(o.getString("id"),o.getInt("count"),o.getString("kind"),o.getBoolean("read"))}
    }.getOrDefault(emptyList())
    private fun encode(items:List<ReleaseInboxPolicy.Entry>)=JSONArray().apply{items.forEach{put(JSONObject().put("id",it.id).put("count",it.count).put("kind",it.kind).put("read",it.read))}}.toString()
    fun observe(p:SharedPreferences,current:Map<String,Int>,enabled:Boolean):List<ReleaseInboxPolicy.Entry>{
        val previous=p.getString(BASE,null)?.let{raw->runCatching{val obj=JSONObject(raw);obj.keys().asSequence().associateWith{obj.getInt(it)}}.getOrNull()}
        val next=ReleaseInboxPolicy.merge(read(p),if(enabled)ReleaseInboxPolicy.changes(previous,current) else emptyList(),current)
        p.edit().putString(BASE,JSONObject(current).toString()).putString(ITEMS,encode(next)).apply()
        return next
    }
    fun markRead(p:SharedPreferences,items:List<ReleaseInboxPolicy.Entry>):List<ReleaseInboxPolicy.Entry>{
        val next=items.map{it.copy(read=true)}
        p.edit().putString(ITEMS,encode(next)).apply();return next
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun ReleaseInboxSheet(inbox:List<ReleaseInboxPolicy.Entry>,enabled:Boolean,status:String,titles:Map<String,String>,savedIds:Set<String>,
    onDismiss:()->Unit,onRefresh:()->Unit,onMarkRead:()->Unit,onToggle:(Boolean)->Unit,onPremieres:()->Unit,onStory:(String)->Unit){
    var onlySaved by remember{mutableStateOf(false)}
    ModalBottomSheet(onDismissRequest=onDismiss,containerColor=AddisColors.background,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            CinemaSheetHeading("Notifications","Release activity",onClose=onDismiss)
            var showPreferences by remember{mutableStateOf(false)}
            TextButton(onClick={showPreferences=!showPreferences}){Icon(Icons.Outlined.Settings,null,modifier=Modifier.size(20.dp));Spacer(Modifier.width(8.dp));Text(if(showPreferences)"Hide preferences" else "Notification preferences")}
            if(showPreferences)CinemaNotificationSettings()
            Column(Modifier.fillMaxWidth().background(originPanelBrush(),RoundedCornerShape(16.dp)).padding(14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text("${inbox.count{!it.read}} unread",style=AddisType.headline,color=AddisColors.textPrimary)
                Text("New stories and episodes from your cinema.",style=AddisType.caption,color=AddisColors.textSecondary)
            }
            Row(verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){Text("Release updates",style=AddisType.subtitle);Text("In-app inbox · refreshed when online",style=AddisType.caption,color=AddisColors.textMuted)}
                Switch(checked=enabled,onCheckedChange=onToggle,colors=originSwitchColors())
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                FilterChip(selected=onlySaved,onClick={onlySaved=!onlySaved},label={Text("Saved stories")},colors=originChipColors())
                TextButton(onClick=onMarkRead,enabled=inbox.any{!it.read}){Text("Mark all read")}
                IconButton(onClick=onRefresh){Icon(Icons.Outlined.Refresh,"Refresh release activity")}
            }
            if(status!="live"&&status!="empty")Text("Release status may be outdated. Connect and refresh.",style=AddisType.caption,color=AddisColors.textMuted)
            val visible=inbox.filter{titles.containsKey(it.id)&&(!onlySaved||it.id in savedIds)}
            if(visible.isEmpty())Column(Modifier.fillMaxWidth().padding(vertical=18.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){
                Icon(Icons.Outlined.NotificationsNone,null,tint=originAccent(),modifier=Modifier.size(36.dp))
                Text("You’re all caught up",style=AddisType.subtitle,color=AddisColors.textPrimary)
                Text(if(onlySaved)"No updates for saved stories." else "New releases appear after a catalog refresh.",style=AddisType.caption,color=AddisColors.textSecondary)
            }
            visible.forEach{entry->
                Surface(onClick={onStory(entry.id)},color=AddisColors.surface,shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth(),border=BorderStroke(1.dp,if(entry.read)AddisColors.border.copy(alpha=.14f) else originAccent().copy(alpha=.32f))){
                    Row(Modifier.padding(12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically){
                        Box(Modifier.size(40.dp).background(originAccent().copy(alpha=.11f),RoundedCornerShape(11.dp)),contentAlignment=Alignment.Center){Icon(Icons.Outlined.Movie,null,tint=originAccent())}
                        Column(Modifier.weight(1f)){
                            Text(titles[entry.id].orEmpty(),style=AddisType.action)
                            Text(if(entry.kind=="new")"New story · ${entry.count} episodes" else "More episodes · ${entry.count} available",style=AddisType.caption,color=AddisColors.textSecondary)
                        }
                        if(!entry.read)Box(Modifier.size(8.dp).background(OriginBrightRed,RoundedCornerShape(8.dp)))
                    }
                }
            }
            HorizontalDivider(color=AddisColors.border.copy(alpha=.2f))
            TextButton(onClick=onPremieres){Text("Upcoming premieres and reminders")}
        }
    }
}
