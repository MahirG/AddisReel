package et.addisreel.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * A single in-process session for the existing viewer player. The viewer retains
 * player lifetime; task removal, explicit closure, account changes or disposal
 * terminate audio. No protected episode is attached.
 */
internal object CinemaAudioBridge {
    private var pending:ExoPlayer?=null
    var readyPlayer by mutableStateOf<ExoPlayer?>(null)
        private set
    private var service:CinemaAudioService?=null
    fun attach(context:Context,player:ExoPlayer){
        pending=player
        val running=service
        if(running!=null){running.connect(player);return}
        runCatching{context.startService(Intent(context,CinemaAudioService::class.java))}
            .onFailure{if(pending===player)pending=null}
    }
    fun started(instance:CinemaAudioService){service=instance;pending?.let{instance.connect(it)}}
    fun ready(player:ExoPlayer){if(pending===player)readyPlayer=player}
    fun detach(context:Context,player:ExoPlayer){
        if(pending!==player&&readyPlayer!==player)return
        pending=null;readyPlayer=null
        service?.disconnect()
        context.stopService(Intent(context,CinemaAudioService::class.java))
    }
    fun ended(instance:CinemaAudioService){
        if(service!==instance)return
        service=null;pending=null;readyPlayer=null
    }
}

class CinemaAudioService:MediaSessionService(){
    private var mediaSession:MediaSession?=null
    private var current:ExoPlayer?=null
    override fun onCreate(){super.onCreate();CinemaAudioBridge.started(this)}
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        if(current==null){stopSelf();return START_NOT_STICKY}
        super.onStartCommand(intent,flags,startId)
        return START_NOT_STICKY
    }
    internal fun connect(player:ExoPlayer){
        if(current===player&&mediaSession!=null)return
        disconnect()
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val session=MediaSession.Builder(this,player).setSessionActivity(open).build()
        current=player;mediaSession=session
        addSession(session)
        CinemaAudioBridge.ready(player)
    }
    internal fun disconnect(){
        mediaSession?.let{removeSession(it);it.release()}
        mediaSession=null;current=null
    }
    override fun onGetSession(controllerInfo:MediaSession.ControllerInfo):MediaSession?=mediaSession
    override fun onTaskRemoved(rootIntent:Intent?){current?.pause();disconnect();stopSelf()}
    override fun onDestroy(){disconnect();CinemaAudioBridge.ended(this);super.onDestroy()}
}
