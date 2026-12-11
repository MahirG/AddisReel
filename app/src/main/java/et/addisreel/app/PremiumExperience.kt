package et.addisreel.app

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.os.SystemClock
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max

internal data class PremiumPremiere(
    val id: String,
    val title: String,
    val genre: String,
    val utc: Long,
    val readyEpisodes: Int,
    val description:String=""
)

internal object PremiereClock {
    fun parseUtc(value: String): Long? {
        if(!Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z$").matches(value)) return null
        return runCatching {
            val format=SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'",Locale.US).apply {
                timeZone=TimeZone.getTimeZone("UTC"); isLenient=false
            }
            val valueDate=format.parse(value)?:return null
            if(format.format(valueDate)==value) valueDate.time else null
        }.getOrNull()
    }
    // Worker serverNow is Date.toISOString(), which includes milliseconds.
    fun parseServerUtc(value:String):Long?{
        parseUtc(value)?.let{return it}
        if(!Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z$").matches(value))return null
        val base=parseUtc(value.substring(0,19)+"Z")?:return null
        return base+value.substring(20,23).toLong()
    }
    fun remaining(target: Long, now: Long): String {
        if(target<=now)return "00:00:00"
        val secs=max(0L,(target-now+999L)/1000L)
        val days=secs/86400L
        val hours=secs%86400L/3600L
        val minutes=secs%3600L/60L
        val seconds=secs%60L
        return (if(days>0L) days.toString()+"d  " else "")+
            String.format(Locale.US,"%02d:%02d:%02d",hours,minutes,seconds)
    }
}

private const val PREMIERE_API="https://addisreel-catalog.eddieaman475.workers.dev/v1/premieres"
private const val SAVED_PREFS="addisreel_premiere_bookmarks"

private data class PremiereSnapshot(val events:List<PremiumPremiere>,val serverUtc:Long,val receivedElapsed:Long)

private fun fetchPremieres():PremiereSnapshot{
    val connection=URL(PREMIERE_API).openConnection() as HttpURLConnection
    connection.connectTimeout=7000
    connection.readTimeout=7000
    connection.requestMethod="GET"
    connection.setRequestProperty("Accept","application/json")
    connection.setRequestProperty("Cache-Control","no-cache")
    try {
        check(connection.responseCode==200)
        val response=JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        val received=SystemClock.elapsedRealtime()
        val server=PremiereClock.parseServerUtc(response.getString("serverNow"))?:error("Invalid server time")
        val data=response.getJSONArray("premieres")
        val events=buildList {
            for(i in 0 until minOf(data.length(),24)){
                val item=data.optJSONObject(i)?:continue
                val id=item.optString("id")
                val title=item.optString("title")
                val date=PremiereClock.parseUtc(item.optString("premiereAtUtc"))?:continue
                if(!Regex("^[a-z0-9][a-z0-9-]{0,63}$").matches(id) || title.isBlank())continue
                add(PremiumPremiere(id,title.take(150),item.optString("genre").take(80),
                    date,item.optInt("readyEpisodes",0).coerceAtLeast(0),item.optString("description").take(600)))
            }
        }
        return PremiereSnapshot(events.filter{it.utc>server}.distinctBy{it.id}.sortedBy{it.utc},server,received)
    }finally{connection.disconnect()}
}

private fun displayTime(utc:Long,addis:Boolean=false):String{
    return SimpleDateFormat("EEE, d MMM · h:mm a",Locale.getDefault()).apply {
        if(addis) timeZone=TimeZone.getTimeZone("Africa/Addis_Ababa")
    }.format(Date(utc))
}

private fun openStaff(context:Context,route:String){
    context.startActivity(Intent(context,CreatorStudioActivity::class.java)
        .putExtra(CreatorStudioActivity.EXTRA_INITIAL_ROUTE,route))
}

@Composable
internal fun PremiumExperience(onExplore:()->Unit,initialSection:Int=0,navigationRequest:Int=0,autoplay:Boolean,onAutoplay:(Boolean)->Unit,quality:String,onQuality:(String)->Unit,subtitles:Boolean,onSubtitles:(Boolean)->Unit,ownerAuthorized:Boolean,onOwnerChanged:(Boolean)->Unit,settingsDestination:String="home",personalized:Boolean=true,onPersonalized:(Boolean)->Unit={},onClearHistory:()->Unit={},onOpenAccount:()->Unit,onBecomeCreator:()->Unit={}){
    var section by remember { mutableIntStateOf(initialSection.coerceIn(0,2)) }
    LaunchedEffect(navigationRequest,initialSection,ownerAuthorized){section=if(initialSection==1&&!ownerAuthorized)2 else initialSection.coerceIn(0,2)}
    Column(
        modifier=Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal=AddisSpacing.standard,vertical=AddisSpacing.standard),
        verticalArrangement=Arrangement.spacedBy(if(section==2)10.dp else 16.dp)
    ){
        PremiumSignatureNavigation(section,ownerAuthorized){section=it}
        if(section==0) PremiumHero(onExplore=onExplore)
        when(section){
            0->{PremiumMembership();PremiumPremieres()}
            1->if(ownerAuthorized)PremiumStudio() else SettingsSignature(autoplay,onAutoplay,quality,onQuality,subtitles,onSubtitles,ownerAuthorized,onOwnerChanged,settingsDestination,navigationRequest,personalized,onPersonalized,onClearHistory,onOpenAccount,onBecomeCreator)
            else->{
                SettingsSignature(autoplay,onAutoplay,quality,onQuality,subtitles,onSubtitles,ownerAuthorized,onOwnerChanged,settingsDestination,navigationRequest,personalized,onPersonalized,onClearHistory,onOpenAccount,onBecomeCreator)
            }
        }
        if(section!=2)Text(stringResource(R.string.premium_footer_note),style=MaterialTheme.typography.labelSmall,
            color=AddisColors.textMuted,modifier=Modifier.padding(bottom=18.dp))
    }
}

@Composable
private fun PremiumBrand():Color=if(AddisColors.current.isDark)Color(0xFFFF343B) else Color(0xFFC91D2B)

@Composable
private fun PremiumSignatureNavigation(section:Int,ownerAuthorized:Boolean,onSelect:(Int)->Unit){
    val p=AddisColors.current
    val red=PremiumBrand()
    val tabs=buildList {
        add(0 to "Premium")
        if(ownerAuthorized)add(1 to stringResource(R.string.premium_section_studio))
        add(2 to stringResource(R.string.premium_section_settings))
    }
    Row(Modifier.fillMaxWidth().selectableGroup().background(p.surface,RoundedCornerShape(15.dp)).padding(4.dp),
        horizontalArrangement=Arrangement.spacedBy(4.dp)){
        tabs.forEach{(id,label)->
            val active=section==id
            Column(Modifier.weight(1f).heightIn(min=48.dp).clip(RoundedCornerShape(11.dp))
                .background(if(active)red.copy(alpha=.13f) else Color.Transparent)
                .selectable(selected=active,role=Role.Tab,onClick={onSelect(id)}).padding(horizontal=3.dp,vertical=7.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                Text(label,style=AddisType.caption,color=if(active)p.textPrimary else p.textSecondary,textAlign=TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.size(20.dp,2.dp).background(if(active)red else Color.Transparent,RoundedCornerShape(2.dp)))
            }
        }
    }
}

@Composable
private fun PremiumHero(onExplore:()->Unit){
    val compact=LocalConfiguration.current.screenWidthDp<340 || LocalDensity.current.fontScale>=1.4f
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
        Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
            Text("Premium",style=AddisType.headline,color=AddisColors.textPrimary)
            Text("Premieres, membership and more.",style=AddisType.caption,color=AddisColors.textSecondary)
        }
        val shape=RoundedCornerShape(20.dp)
        Card(shape=shape,colors=CardDefaults.cardColors(containerColor=Color(0xFF211B29)),modifier=Modifier.fillMaxWidth()){
            Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF351D2C),Color(0xFF251D35),Color(0xFF172A3A))))
                .border(1.dp,Color(0xFFFF343B).copy(alpha=.17f),shape).padding(if(compact)14.dp else 18.dp),
                verticalArrangement=Arrangement.spacedBy(10.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    OriginRibbon(Modifier.size(32.dp),1f)
                    Text("ADDISREEL",style=AddisType.metadata,color=Color(0xFFF6F2EA),letterSpacing=1.5.sp,modifier=Modifier.weight(1f))
                    Icon(Icons.Default.Diamond,null,Modifier.size(23.dp),tint=Color(0xFFFF9398))
                }
                Text("Your next cinema night.",style=if(compact)AddisType.subtitle else AddisType.headline,color=Color.White)
                Text("Discover stories and plan your next premiere.",style=AddisType.caption,color=Color(0xFFD6E2F4))
                Button(onClick=onExplore,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(14.dp),
                    colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFC91D2B),contentColor=Color.White)){
                    Icon(Icons.Default.PlayArrow,null,Modifier.size(19.dp));Spacer(Modifier.width(6.dp));Text(stringResource(R.string.premium_browse),style=AddisType.action)
                }
            }
        }
    }
}

@Composable
private fun PremiumHeading(title:String,subtitle:String){
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
        Text(title,style=MaterialTheme.typography.titleLarge,color=AddisColors.textPrimary)
        Text(subtitle,style=MaterialTheme.typography.bodySmall,color=AddisColors.textSecondary)
    }
}

/** Open an editable calendar event. Saving and alerts are controlled by the user's calendar. */
private fun addPremiereCalendarEvent(context:Context,event:PremiumPremiere){
    val intent=Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI).apply{
        putExtra(CalendarContract.Events.TITLE,"AddisReel premiere · "+event.title)
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,event.utc)
        putExtra(CalendarContract.EXTRA_EVENT_END_TIME,event.utc+30*60*1000L)
        putExtra(CalendarContract.Events.DESCRIPTION,"Scheduled AddisReel premiere. Check the official premiere calendar for changes and availability. https://addisreel-catalog.eddieaman475.workers.dev/premieres")
    }
    try{context.startActivity(intent)}
    catch(_:Exception){Toast.makeText(context,"No compatible calendar app found.",Toast.LENGTH_SHORT).show()}
}

@Composable
private fun PremiumPremieres(){
    val context=LocalContext.current
    val prefs=remember(context){context.getSharedPreferences(SAVED_PREFS,Context.MODE_PRIVATE)}
    var saved by remember { mutableStateOf(prefs.getStringSet("saved",emptySet())?.toSet().orEmpty()) }
    var snapshot by remember { mutableStateOf<PremiereSnapshot?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var savedOnly by remember { mutableStateOf(false) }
    var boundaryRequested by remember { mutableStateOf(setOf<String>()) }
    val clock=remember { mutableLongStateOf(0L) }
    val confirmed=snapshot!=null&&!failed&&!loading
    val events=snapshot?.events.orEmpty()
    val visible=remember(events,savedOnly,saved){if(savedOnly)events.filter{it.id in saved} else events}
    val nextEventId=remember(events){events.firstOrNull()?.id}
    LaunchedEffect(refresh){
        loading=true;failed=false
        try{
            val next=withContext(Dispatchers.IO){fetchPremieres()}
            snapshot=next
            clock.longValue=PremiereSignaturePolicy.estimatedNow(next.serverUtc,next.receivedElapsed,SystemClock.elapsedRealtime())
        }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}
        finally{loading=false}
    }
    LaunchedEffect(snapshot){
        val current=snapshot?:return@LaunchedEffect
        while(true){
            val now=PremiereSignaturePolicy.estimatedNow(current.serverUtc,current.receivedElapsed,SystemClock.elapsedRealtime())
            clock.longValue=now
            val due=current.events.filter{PremiereSignaturePolicy.shouldRefreshAtRelease(it.utc,now,"${it.id}:${it.utc}" in boundaryRequested)}
            if(due.isNotEmpty()){
                boundaryRequested=boundaryRequested+due.map{"${it.id}:${it.utc}"}
                refresh++
            }
            if(current.events.none{it.utc>now})break
            delay(1000L)
        }
    }
    val red=PremiumBrand()
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text("Premiere calendar",style=AddisType.subtitle,color=AddisColors.textPrimary)
                Text("Official first releases · your next cinema night",style=AddisType.caption,color=AddisColors.textSecondary)
            }
            SignatureIconButton(onClick={refresh++},enabled=!loading){Icon(Icons.Default.Refresh,"Refresh premieres",tint=red)}
        }
        Row(Modifier.fillMaxWidth().selectableGroup().background(AddisColors.surface,RoundedCornerShape(13.dp)).padding(4.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
            listOf(false to "Upcoming",true to "Saved").forEach{(savedTab,label)->
                val active=savedOnly==savedTab
                Box(Modifier.weight(1f).heightIn(min=48.dp).clip(RoundedCornerShape(10.dp))
                    .background(if(active)red.copy(alpha=.14f) else Color.Transparent)
                    .selectable(selected=active,role=Role.Tab,onClick={savedOnly=savedTab}).padding(8.dp),contentAlignment=Alignment.Center){
                    Text(label,style=AddisType.action,color=if(active)AddisColors.textPrimary else AddisColors.textSecondary)
                }
            }
        }
        if(loading)TitaniumPulse(Modifier.fillMaxWidth().height(20.dp))
        if(failed){
            PremiumInfo("Schedule unavailable","The last loaded schedule may be outdated. Refresh before adding a reminder.",Icons.Default.ErrorOutline)
        }
        if(visible.isEmpty()&&!loading&&!failed){
            PremiumInfo(if(savedOnly)"No upcoming saved premieres" else "The next premiere is coming",if(savedOnly)"Save an announced premiere to find it here." else "New releases appear once their rights, episodes and schedule are confirmed.",Icons.Default.CalendarMonth)
        }
        visible.forEach{event->
            key(event.id,event.utc){
            val isSaved=event.id in saved
            val upcoming by remember(event.utc,clock){derivedStateOf{PremiereSignaturePolicy.upcoming(event.utc,clock.longValue)}}
            val featured=event.id==nextEventId&&!savedOnly
            val shape=RoundedCornerShape(18.dp)
            Card(shape=shape,modifier=Modifier.fillMaxWidth().then(if(featured)Modifier.border(1.dp,red.copy(alpha=.30f),shape) else Modifier),colors=CardDefaults.cardColors(containerColor=AddisColors.surface)){
                Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(if(featured)listOf(red.copy(alpha=.10f),AddisColors.elevated,AddisColors.surface) else listOf(AddisColors.elevated,AddisColors.surface))).padding(if(featured)16.dp else 14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Icon(Icons.Default.MovieFilter,null,tint=AddisColors.accent,modifier=Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if(!confirmed)"SCHEDULE · CHECK FOR UPDATES" else if(featured&&upcoming)"NEXT PREMIERE" else "SCHEDULED PREMIERE",style=AddisType.metadata,color=AddisColors.accent,modifier=Modifier.weight(1f))
                        SignatureIconButton(selected=isSaved,haptic=true,onClick={saved=if(isSaved)saved-event.id else saved+event.id;prefs.edit().putStringSet("saved",saved).apply()}){
                            Icon(if(isSaved)Icons.Default.Bookmark else Icons.Default.BookmarkBorder,if(isSaved)"Remove saved premiere" else "Save premiere",tint=AddisColors.accent)
                        }
                    }
                    Text(event.title,style=AddisScript.titleStyle(event.title,if(featured)AddisType.display else AddisType.headline),color=AddisColors.textPrimary,maxLines=3,overflow=TextOverflow.Ellipsis)
                    if(event.genre.isNotBlank())Text(event.genre,style=AddisType.metadata,color=AddisColors.textSecondary)
                    if(event.description.isNotBlank())Text(event.description,style=AddisScript.style(event.description,AddisType.description),color=AddisColors.textSecondary,maxLines=4,overflow=TextOverflow.Ellipsis)
                    HorizontalDivider(color=AddisColors.border.copy(alpha=.45f))
                    if(!confirmed)Text("Schedule awaiting confirmation",style=AddisType.caption,color=AddisColors.textSecondary)
                    else if(upcoming){
                        Text("Premieres in",style=AddisType.caption,color=AddisColors.textSecondary)
                        PremiereCountdown(event.utc,clock,featured)
                    }else Text("Scheduled time reached · check Explore for availability",style=AddisType.action,color=AddisColors.accent)
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Icon(Icons.Default.CalendarMonth,null,tint=AddisColors.accent,modifier=Modifier.size(19.dp))
                        Column(Modifier.weight(1f)){
                            Text(remember(event.utc){displayTime(event.utc)},style=AddisType.action,color=AddisColors.textPrimary)
                            Text("Addis Ababa · "+remember(event.utc){displayTime(event.utc,true)},style=AddisType.caption,color=AddisColors.textSecondary)
                        }
                    }
                    Text(PlaybackPolicy.episodeCountLabel(event.readyEpisodes)+" prepared for premiere",style=AddisType.caption,color=AddisColors.textSecondary)
                    Button(onClick={
                        val anchor=snapshot
                        if(anchor!=null&&PremiereSignaturePolicy.validReminder(event.utc,PremiereSignaturePolicy.estimatedNow(anchor.serverUtc,anchor.receivedElapsed,SystemClock.elapsedRealtime()),confirmed))addPremiereCalendarEvent(context,event)
                        else{refresh++;Toast.makeText(context,"Refreshing the premiere schedule.",Toast.LENGTH_SHORT).show()}
                    },enabled=confirmed&&upcoming,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(14.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFC91D2B),contentColor=Color.White)){
                        Icon(Icons.Default.NotificationsNone,null,Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp));Text("Add calendar reminder")
                    }
                    Text("Save the event and choose its alert in your calendar. Schedule changes are not synced automatically.",style=AddisType.caption,color=AddisColors.textMuted)
                }
            }
            }
        }
    }
}

@Composable
private fun PremiereCountdown(target:Long,clock:State<Long>,featured:Boolean){
    val now=clock.value
    val reduced=AddisMotion.isReduced()
    val values=PremiereSignaturePolicy.countdown(target,now)
    val labels=listOf("Days","Hours","Min","Sec")
    val compact=LocalDensity.current.fontScale>=1.5f
    if(compact){
        Text(PremiereClock.remaining(target,now),style=AddisType.headline,color=AddisColors.accent)
    }else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        values.forEachIndexed{index,value->
            Column(Modifier.weight(1f).background(AddisColors.background,RoundedCornerShape(AddisRadius.medium)).padding(vertical=9.dp),horizontalAlignment=Alignment.CenterHorizontally){
                if(featured&&!reduced&&index<3)Crossfade(targetState=value,animationSpec=tween(180),label="Premiere countdown digit"){digit->Text(digit.toString().padStart(2,'0'),style=AddisType.statistics,color=AddisColors.textPrimary,maxLines=1)}
                else Text(value.toString().padStart(2,'0'),style=AddisType.statistics,color=AddisColors.textPrimary,maxLines=1)
                Text(labels[index],style=AddisType.caption,color=AddisColors.textMuted,maxLines=1)
            }
        }
    }
}

@Composable
private fun PremiumInfo(title:String,description:String,icon:androidx.compose.ui.graphics.vector.ImageVector){
    Card(shape=RoundedCornerShape(20.dp),
        colors=CardDefaults.cardColors(containerColor=AddisColors.surface),
        modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Icon(icon,null,tint=AddisColors.accent)
            Text(title,style=MaterialTheme.typography.titleMedium,color=AddisColors.textPrimary)
            Text(description,style=MaterialTheme.typography.bodyMedium,color=AddisColors.textSecondary)
        }
    }
}

@Composable
private fun PremiumMembership(){
    var expanded by remember{mutableStateOf(false)}
    val red=PremiumBrand()
    Card(shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=AddisColors.surface),modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Box(Modifier.size(42.dp).background(red.copy(alpha=.12f),RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){
                    Icon(Icons.Default.Diamond,null,tint=red,modifier=Modifier.size(23.dp))
                }
                Column(Modifier.weight(1f)){
                    Text(stringResource(R.string.premium_membership_title),style=AddisType.subtitle,color=AddisColors.textPrimary)
                    Text("Coming soon",style=AddisType.caption,color=AddisColors.textSecondary)
                }
            }
            Text("Membership is not on sale yet.",style=AddisType.description,color=AddisColors.textPrimary)
            Text("No charge. Pricing and payment methods will be announced when available.",style=AddisType.caption,color=AddisColors.textSecondary)
            TextButton(onClick={expanded=!expanded},modifier=Modifier.heightIn(min=48.dp),colors=ButtonDefaults.textButtonColors(contentColor=red)){
                Text(if(expanded)"Hide membership details" else "Membership details",style=AddisType.action)
                Spacer(Modifier.width(6.dp))
                Icon(if(expanded)Icons.Default.ExpandLess else Icons.Default.ExpandMore,null,Modifier.size(18.dp))
            }
            if(expanded){
                HorizontalDivider(color=AddisColors.border.copy(alpha=.25f))
                Text(stringResource(R.string.premium_payment_notice),style=AddisType.description,color=AddisColors.textSecondary)
                Text(stringResource(R.string.premium_payment_methods),style=AddisType.caption,color=AddisColors.textMuted)
            }
        }
    }
}

@Composable
private fun PremiumStudio(){
    val context=LocalContext.current
    PremiumHeading(stringResource(R.string.premium_creator_heading),
        stringResource(R.string.premium_creator_description))
    Card(shape=RoundedCornerShape(AddisRadius.sheet),modifier=Modifier.fillMaxWidth(),
        colors=CardDefaults.cardColors(containerColor=AddisColors.surface)){
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(AddisColors.accent.copy(alpha=.12f),AddisColors.elevated,AddisColors.surface))).padding(18.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Icon(Icons.Default.MovieFilter,null,tint=AddisColors.accent,modifier=Modifier.size(26.dp))
                Text("CONTENT STUDIO",style=AddisType.metadata,color=AddisColors.accent)
            }
            Text("Create your next story",style=AddisType.headline,color=AddisColors.textPrimary)
            Text("Choose a video or paste movie details in English or Amharic. Continue an existing series without entering its details again.",style=AddisType.description,color=AddisColors.textSecondary)
            Column(verticalArrangement=Arrangement.spacedBy(7.dp)){
                listOf("Choose the movie or episode","Confirm the details and upload","Review processing and rights before publication").forEachIndexed{index,label->
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                        Box(Modifier.size(24.dp).background(AddisColors.background,RoundedCornerShape(50)),contentAlignment=Alignment.Center){
                            Text((index+1).toString(),style=AddisType.caption,color=AddisColors.accent)
                        }
                        Text(label,style=AddisType.caption,color=AddisColors.textSecondary,modifier=Modifier.weight(1f))
                    }
                }
            }
            Button(onClick={openStaff(context,"/admin")},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(14.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFC91D2B),contentColor=Color.White)){
                Icon(Icons.Default.MovieFilter,null,modifier=Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open Content Studio")
            }
        }
    }
    Text("Production tools",style=AddisType.subtitle,color=AddisColors.textPrimary)
    Text("Manage real creator records, rights declarations and premiere schedules. Revenue and viewing analytics are not yet connected.",style=AddisType.caption,color=AddisColors.textSecondary)
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        val routes=listOf(
            Triple(R.string.studio_section_creators,R.string.premium_tool_creators,"/admin/creators"),
            Triple(R.string.studio_section_rights,R.string.premium_tool_rights,"/admin/rights"),
            Triple(R.string.studio_section_premieres,R.string.premium_tool_premieres,"/admin/premieres")
        )
        routes.forEachIndexed{index,(title,subtitle,path)->
            Surface(onClick={openStaff(context,path)},modifier=Modifier.fillMaxWidth().heightIn(min=68.dp),
                shape=RoundedCornerShape(AddisRadius.large),color=AddisColors.surface){
                Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    Icon(when(index){0->Icons.Default.AdminPanelSettings;1->Icons.Default.Shield;else->Icons.Default.CalendarMonth},
                        contentDescription=null,tint=AddisColors.accent,modifier=Modifier.size(22.dp))
                    Column(Modifier.weight(1f)){
                        Text(stringResource(title),style=AddisType.action,color=AddisColors.textPrimary)
                        Text(stringResource(subtitle),style=AddisType.caption,color=AddisColors.textSecondary)
                    }
                    Icon(Icons.Default.ChevronRight,null,tint=AddisColors.textMuted)
                }
            }
        }
    }
    Text(stringResource(R.string.premium_owner_note),style=MaterialTheme.typography.bodySmall,color=AddisColors.textMuted)
}
