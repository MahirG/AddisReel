package et.addisreel.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

internal object CinemaNotifications {
    private const val CHANNEL="addisreel_release_v1"
    fun prefs(c:Context)=c.getSharedPreferences("addisreel_notification_preferences",Context.MODE_PRIVATE)
    fun permitted(c:Context):Boolean{
        val manager=c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return (Build.VERSION.SDK_INT<33||c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)&&manager.areNotificationsEnabled()
    }
    fun channel(c:Context){
        if(Build.VERSION.SDK_INT>=26){
            val manager=c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(NotificationChannel(CHANNEL,"Movie releases",NotificationManager.IMPORTANCE_DEFAULT).apply{
                description="New stories and episodes discovered during catalog refresh"
                lockscreenVisibility=Notification.VISIBILITY_PRIVATE
            })
        }
    }
    fun onCatalogRefresh(c:Context,previous:List<ReleaseInboxPolicy.Entry>,current:List<ReleaseInboxPolicy.Entry>,titles:Map<String,String>,savedIds:Set<String>,watchingIds:Set<String> = emptySet()){
        val p=prefs(c)
        if(!p.getBoolean("enabled",false)||!permitted(c))return
        val fresh=CinemaNotificationPolicy.fresh(previous,current,savedIds,p.getBoolean("saved_only",false),p.getBoolean("new_stories",true),p.getBoolean("new_episodes",true),watchingIds)
        if(fresh.isEmpty())return
        // One summary notification per actual catalog refresh; no repeat on reopening an existing inbox.
        channel(c)
        val manager=c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val generic=p.getBoolean("hide_details",true)||c.getSharedPreferences("viewer_app_lock",Context.MODE_PRIVATE).getBoolean("enabled",false)
        val destination=Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending=PendingIntent.getActivity(c,940,destination,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val message=if(generic)"New release activity. Open AddisReel to explore."
            else if(fresh.size==1){val entry=fresh.first();val title=titles[entry.id].orEmpty();if(title.isBlank())"New release activity." else if(entry.kind=="new")"New story: "+title else "New episodes: "+title}
            else "${fresh.size} stories have release updates."
        @Suppress("DEPRECATION")
        fun builder():Notification.Builder=if(Build.VERSION.SDK_INT>=26)Notification.Builder(c,CHANNEL) else Notification.Builder(c)
        val publicVersion=builder().setSmallIcon(R.drawable.ic_addisreel_mark).setContentTitle("AddisReel").setContentText("New release activity").build()
        val notification=builder().setSmallIcon(R.drawable.ic_addisreel_mark).setContentTitle("AddisReel • Cinema updates").setContentText(message)
            .setContentIntent(pending).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(publicVersion)
            .setCategory(Notification.CATEGORY_RECOMMENDATION).build()
        runCatching{manager.notify(940,notification)}
    }
    fun cancel(c:Context){(c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(940)}
}

@Composable internal fun CinemaNotificationSettings(){
    val context=LocalContext.current
    val prefs=remember(context){CinemaNotifications.prefs(context)}
    var enabled by remember{mutableStateOf(prefs.getBoolean("enabled",false))}
    var savedOnly by remember{mutableStateOf(prefs.getBoolean("saved_only",false))}
    var stories by remember{mutableStateOf(prefs.getBoolean("new_stories",true))}
    var episodes by remember{mutableStateOf(prefs.getBoolean("new_episodes",true))}
    var privacy by remember{mutableStateOf(prefs.getBoolean("hide_details",true))}
    var allowed by remember{mutableStateOf(CinemaNotifications.permitted(context))}
    val owner=androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(owner){
        val observer=androidx.lifecycle.LifecycleEventObserver{_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_RESUME)allowed=CinemaNotifications.permitted(context)}
        owner.lifecycle.addObserver(observer)
        onDispose{owner.lifecycle.removeObserver(observer)}
    }
    fun save(key:String,value:Boolean){prefs.edit().putBoolean(key,value).apply()}
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        allowed=CinemaNotifications.permitted(context)
        enabled=granted&&allowed;save("enabled",enabled)
    }
    Surface(color=AddisColors.surface,shape=androidx.compose.foundation.shape.RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text("Notification preferences",style=AddisType.subtitle,color=AddisColors.textPrimary)
            NotificationToggle("Android release alerts",enabled){
                if(!it){enabled=false;save("enabled",false);CinemaNotifications.cancel(context)}
                else{
                    CinemaNotifications.channel(context)
                    if(Build.VERSION.SDK_INT>=33&&context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)request.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else {allowed=CinemaNotifications.permitted(context);enabled=allowed;save("enabled",enabled)}
                }
            }
            if(!allowed)TextButton(onClick={
                val intent=if(Build.VERSION.SDK_INT>=26)Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,context.packageName)
                    else Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+context.packageName))
                runCatching{context.startActivity(intent)}
            }){Text("Open Android notification settings")}
            HorizontalDivider()
            NotificationToggle("New movies",stories){stories=it;save("new_stories",it)}
            NotificationToggle("New episodes",episodes){episodes=it;save("new_episodes",it)}
            NotificationToggle("Saved stories only",savedOnly){savedOnly=it;save("saved_only",it)}
            HorizontalDivider()
            NotificationToggle("Hide movie names",privacy){privacy=it;save("hide_details",it);if(it)CinemaNotifications.cancel(context)}
            Text("Release alerts are generated when AddisReel refreshes its catalog online. Lock-screen previews remain private. Premiere reminders use your calendar.",style=AddisType.caption,color=AddisColors.textSecondary)
            TextButton(onClick={
                CinemaNotifications.channel(context)
                val intent=if(Build.VERSION.SDK_INT>=26)Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,context.packageName).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,"addisreel_release_v1")
                    else Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+context.packageName))
                runCatching{context.startActivity(intent)}
            }){Text("Sound and vibration settings")}
        }
    }
}
@Composable private fun NotificationToggle(title:String,value:Boolean,onChange:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically){
        Text(title,style=AddisType.action,color=AddisColors.textPrimary,modifier=Modifier.weight(1f))
        Switch(checked=value,onCheckedChange=onChange,colors=originSwitchColors())
    }
}
