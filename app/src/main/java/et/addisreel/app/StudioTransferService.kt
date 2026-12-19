package et.addisreel.app

import android.app.*
import android.content.*
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

internal data class StudioTransferState(val account:String="",val running:Boolean=false,val progress:HyperTransfer?=null,val note:String="",val revision:Long=0)
internal object StudioTransfers {
    const val QUEUE="private_upload_queue_v14"
    val state=MutableStateFlow(StudioTransferState())
    fun start(c:Context,account:String,queue:JSONArray?=null):Boolean {
        if(state.value.running || account.isBlank() || ViewerAccountApi.emailSession(c)?.key!=account)return false
        val prefs=CinemaProfileStore.preferences(c,account)
        if(queue!=null){
            if(prefs.contains(QUEUE))return false
            prefs.edit().putString(QUEUE,queue.toString()).apply()
        }
        state.value=StudioTransferState(account,true,HyperTransfer("Starting upload",0,0))
        return runCatching{
            androidx.core.content.ContextCompat.startForegroundService(c,Intent(c,StudioTransferService::class.java).putExtra("account",account))
            true
        }.getOrElse{state.value=StudioTransferState(account,note="Open Studio to retry.");false}
    }
    fun pause(c:Context){c.startService(Intent(c,StudioTransferService::class.java).setAction("pause"))}
}

class StudioTransferService:Service(){
    private val scope=CoroutineScope(Dispatchers.IO+SupervisorJob())
    private var job:Job?=null
    private val channel="studio_upload"
    private val notice=14501
    override fun onBind(intent:Intent?)=null
    private fun notification(label:String,pct:Int):Notification{
        val pause=PendingIntent.getService(this,1,Intent(this,StudioTransferService::class.java).setAction("pause"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this,channel).setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("AddisReel Studio").setContentText(label).setOngoing(true).setOnlyAlertOnce(true)
            .setProgress(100,pct,pct<0).addAction(0,"Pause",pause).build()
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        if(intent?.action=="pause"){if(job!=null)job?.cancel() else stopSelf();return START_NOT_STICKY}
        val account=intent?.getStringExtra("account").orEmpty()
        if(account.isBlank()||job!=null)return START_NOT_STICKY
        val nm=getSystemService(NotificationManager::class.java)
        if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(NotificationChannel(channel,"Creator uploads",NotificationManager.IMPORTANCE_LOW))
        startForeground(notice,notification("Preparing uploads",-1))
        job=scope.launch{
            val c=applicationContext
            var note="Upload paused. Resume in Studio."
            try{
                val prefs=CinemaProfileStore.preferences(c,account)
                val q=JSONArray(prefs.getString(StudioTransfers.QUEUE,"[]")?:"[]")
                val count=q.length()
                while(q.length()>0){
                    ensureActive()
                    check(ViewerAccountApi.emailSession(c)?.key==account)
                    val item=q.getJSONObject(0)
                    val id=item.getString("id")
                    if(item.has("project")){
                        studioRequest(c,"/projects/"+item.getString("project")+"/episodes","POST",
                            JSONObject().put("id",id).put("number",item.getInt("number")).put("title",item.getString("title")),expectedAccount=account)
                    }
                    val uri=Uri.parse(item.getString("uri"))
                    var start=0L
                    var initial=0L
                    var last=0L
                    hyperUpload(c,id,uri,account){t->
                        val now=SystemClock.elapsedRealtime()
                        if(t.total>0 && start==0L){start=now;initial=t.sent}
                        val rate=(t.sent-initial)*1000L/(now-start).coerceAtLeast(1L)
                        val speed=if(start>0&&now-start>1000&&rate>0&&t.sent<t.total)
                            " · %.1f MiB/s · %ds left".format(rate/1048576.0,(t.total-t.sent)/rate) else ""
                        val label="${count-q.length()+1}/$count · "+t.label+speed
                        StudioTransfers.state.value=StudioTransferState(account,true,t.copy(label=label))
                        if(now-last>800){
                            last=now
                            nm.notify(notice,notification(label,if(t.total>0)(t.sent*100/t.total).toInt() else -1))
                        }
                    }
                    q.remove(0)
                    val editor=prefs.edit()
                    if(q.length()==0)editor.remove(StudioTransfers.QUEUE) else editor.putString(StudioTransfers.QUEUE,q.toString())
                    check(editor.commit())
                }
                note="Upload complete. Review each episode before submission."
            }catch(_:CancellationException){}catch(_:SecurityException){note="File access expired. Clear the queue and reselect the original MP4."}
            catch(e:IllegalArgumentException){note=e.message?.take(110)?:"Check your source."}
            catch(_:Exception){note="Transfer interrupted. Check your connection and sign-in, then resume."}
            finally{
                withContext(NonCancellable+Dispatchers.Main){
                    StudioTransfers.state.value=StudioTransferState(account,note=note,revision=SystemClock.elapsedRealtime())
                    job=null
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }
    override fun onDestroy(){scope.cancel();super.onDestroy()}
}
