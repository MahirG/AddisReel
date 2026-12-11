package et.addisreel.app

import android.content.Context
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private enum class UpdatePhase{IDLE,CHECKING,CURRENT,AVAILABLE,DOWNLOADING,VERIFYING,READY,PERMISSION,INSTALLER,ERROR,WELCOME}

private class SignatureUpdater(val context:Context,private val scope:CoroutineScope){
    private val pkg=context.packageManager.getPackageInfo(context.packageName,0)
    val installed=pkg.versionName?:"0.0.0"
    val code=if(Build.VERSION.SDK_INT>=28)pkg.longVersionCode.toInt() else pkg.versionCode
    private val prefs=context.getSharedPreferences("addisreel_update_signature",0)
    var phase by mutableStateOf(UpdatePhase.IDLE);private set
    var visible by mutableStateOf(false);private set
    var release by mutableStateOf<UpdateRelease?>(null);private set
    var transfer by mutableStateOf(UpdateTransfer(0,null));private set
    var welcomeNotes by mutableStateOf("");private set
    private var file:File?=null
    private var failedDownload=false
    private var launched=false
    private var sequence=0
    val busy get()=phase in setOf(UpdatePhase.CHECKING,UpdatePhase.DOWNLOADING,UpdatePhase.VERIFYING)
    fun start(){
        if(launched)return
        launched=true
        val previous=prefs.getInt("seen_build",0)
        val pending=prefs.getInt("pending_build",0)
        if((previous>0&&code>previous)||pending==code||(previous==0&&pkg.lastUpdateTime>pkg.firstInstallTime)){
            welcomeNotes=if(pending==code)prefs.getString("pending_notes","").orEmpty() else ""
            phase=UpdatePhase.WELCOME;visible=true
            prefs.edit().putInt("seen_build",code).remove("pending_build").remove("pending_notes").apply()
        }else{
            prefs.edit().putInt("seen_build",code).apply()
            if(phase==UpdatePhase.IDLE)check(false)
        }
    }
    fun check(manual:Boolean){
        if(busy){if(manual)visible=true;return}
        if(manual&&phase in setOf(UpdatePhase.AVAILABLE,UpdatePhase.READY,UpdatePhase.PERMISSION,UpdatePhase.INSTALLER)){visible=true;return}
        visible=manual;phase=UpdatePhase.CHECKING;failedDownload=false
        release=null;file=null
        val epoch=++sequence
        scope.launch{
            try{
                val found=withContext(Dispatchers.IO){AppUpdater.check(installed,code)}
                if(epoch!=sequence)return@launch
                release=found;phase=if(found==null)UpdatePhase.CURRENT else UpdatePhase.AVAILABLE
                if(found!=null)visible=true
            }catch(e:CancellationException){throw e}
            catch(_:Exception){phase=UpdatePhase.ERROR;visible=manual}
        }
    }
    fun show(){if(phase==UpdatePhase.IDLE||phase==UpdatePhase.CURRENT||phase==UpdatePhase.WELCOME)check(true) else visible=true}
    fun dismiss(){visible=false;if(phase==UpdatePhase.WELCOME)check(false)}
    fun download(){
        val target=release?:return
        if(busy)return
        val epoch=++sequence
        phase=UpdatePhase.DOWNLOADING;visible=true;transfer=UpdateTransfer(0,null);failedDownload=true
        scope.launch{
            try{
                val result=withContext(Dispatchers.IO){
                    val cancellation=currentCoroutineContext()
                    AppUpdater.download(context.applicationContext,target,{progress->
                        scope.launch{
                            if(epoch==sequence&&phase in setOf(UpdatePhase.DOWNLOADING,UpdatePhase.VERIFYING)){
                                transfer=progress;phase=if(progress.verifying)UpdatePhase.VERIFYING else UpdatePhase.DOWNLOADING
                            }
                        }
                    },{cancellation.ensureActive()})
                }
                if(epoch!=sequence)return@launch
                file=result;phase=UpdatePhase.READY;failedDownload=false
            }catch(e:CancellationException){throw e}
            catch(_:Exception){phase=UpdatePhase.ERROR}
        }
    }
    fun retry(){if(failedDownload&&release!=null)download() else check(true)}
    fun install(){
        val target=release?:return
        val apk=file
        if(apk==null||!apk.exists()){download();return}
        try{
            prefs.edit().putInt("pending_build",target.versionCode).putString("pending_notes",target.notes).commit()
            phase=if(AppUpdater.install(context,apk))UpdatePhase.INSTALLER else UpdatePhase.PERMISSION
        }catch(_:Exception){phase=UpdatePhase.ERROR;failedDownload=true}
    }
}
private val LocalSignatureUpdater=compositionLocalOf<SignatureUpdater?>{null}
private val SignatureRed=Color(0xFFFF343B)

@Composable internal fun UpdateSignatureGate(content:@Composable ()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val updater=remember(context,scope){SignatureUpdater(context,scope)}
    val blocked=LocalOriginPlaybackBlocked.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var foreground by remember(lifecycle){mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))}
    DisposableEffect(lifecycle){
        val observer=LifecycleEventObserver{_,_->foreground=lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)}
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(blocked,foreground){if(!blocked&&foreground){delay(CinemaInstantPolicy.UPDATE_DEFER_MS);updater.start()}}
    CompositionLocalProvider(LocalSignatureUpdater provides updater){
        BoxWithConstraints(Modifier.fillMaxSize()){
            content()
            if(updater.visible&&!blocked){
                val cap=maxHeight*.25f
                // Bottom-anchored, rising from the footer; never a top banner.
                Box(Modifier.align(Alignment.BottomCenter).zIndex(20f).fillMaxWidth().navigationBarsPadding().padding(horizontal=10.dp,vertical=4.dp)){
                    CompactUpdateSignature(updater,Modifier.fillMaxWidth().heightIn(max=cap))
                }
            }
        }
    }
}
private fun mb(n:Long)=String.format(Locale.ROOT,"%.1f MB",n/1048576.0)

@Composable private fun CompactUpdateSignature(u:SignatureUpdater,modifier:Modifier){
    val reduced=AddisMotion.isReduced()
    val reveal=remember{Animatable(if(reduced)1f else 0f)}
    LaunchedEffect(reduced){reveal.animateTo(1f,tween(if(reduced)0 else 650))}
    val title=when(u.phase){
        UpdatePhase.CHECKING->"Checking for updates"
        UpdatePhase.CURRENT->"You're up to date"
        UpdatePhase.AVAILABLE->"Version ${u.release?.version.orEmpty()} is ready"
        UpdatePhase.DOWNLOADING->"Downloading update"
        UpdatePhase.VERIFYING->"Verifying secure update"
        UpdatePhase.READY->"Ready to install"
        UpdatePhase.PERMISSION->"Allow installation"
        UpdatePhase.INSTALLER->"Confirm in Android"
        UpdatePhase.WELCOME->"Welcome to ${u.installed}"
        UpdatePhase.ERROR->"Update interrupted"
        else->"AddisReel updates"
    }
    Surface(modifier=modifier,shape=RoundedCornerShape(19.dp),color=Color(0xF2161A22),
        border=BorderStroke(1.dp,Color.White.copy(alpha=.18f)),shadowElevation=8.dp){
        Column(Modifier.background(Brush.linearGradient(listOf(Color(0x263E455B),Color(0x143C1422),Color.Transparent)))
            .verticalScroll(rememberScrollState()).padding(horizontal=12.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                OriginRibbon(Modifier.size(30.dp),reveal.value)
                Column(Modifier.weight(1f)){
                    Text(androidx.compose.ui.text.buildAnnotatedString{append("Addis");pushStyle(androidx.compose.ui.text.SpanStyle(color=SignatureRed));append("Reel");pop()},color=Color.White,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.labelMedium)
                    Text(title,color=Color.White,style=MaterialTheme.typography.titleSmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                }
                IconButton(onClick={u.dismiss()},modifier=Modifier.size(48.dp)){Icon(Icons.Outlined.Close,"Dismiss update panel",tint=Color.White.copy(alpha=.8f))}
            }
            when(u.phase){
                UpdatePhase.CHECKING->TitaniumPulse(Modifier.fillMaxWidth().height(20.dp))
                UpdatePhase.DOWNLOADING,UpdatePhase.VERIFYING->{
                    val p=u.transfer.percent
                    if(u.phase==UpdatePhase.VERIFYING||p==null)TitaniumPulse(Modifier.fillMaxWidth().height(20.dp))
                    else LinearProgressIndicator(progress={p/100f},modifier=Modifier.fillMaxWidth(),color=SignatureRed,trackColor=Color.White.copy(alpha=.12f))
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                        Text(mb(u.transfer.bytes)+(u.transfer.total?.let{" / "+mb(it)}?:""),style=MaterialTheme.typography.labelSmall,color=Color.White.copy(alpha=.8f))
                        Text(if(u.phase==UpdatePhase.VERIFYING)"Security check" else p?.let{"$it%"}?:"Downloading",style=MaterialTheme.typography.labelMedium,color=Color.White)
                    }
                }
                else->{
                    val copy=when(u.phase){
                        UpdatePhase.AVAILABLE->u.release?.notes.orEmpty().ifBlank{"A better cinema experience is ready."}
                        UpdatePhase.READY->"100% · Signature and integrity verified"
                        UpdatePhase.PERMISSION->"Enable installs from AddisReel, then return here."
                        UpdatePhase.INSTALLER->"Use Android's installation confirmation."
                        UpdatePhase.WELCOME->u.welcomeNotes.ifBlank{"You're running the new version. Enjoy your cinema."}
                        UpdatePhase.ERROR->"Check your connection and try again."
                        UpdatePhase.CURRENT->"Installed version ${u.installed}"
                        else->""
                    }
                    if(copy.isNotBlank())Text(copy,color=Color.White.copy(alpha=.8f),style=MaterialTheme.typography.bodySmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        val primary=when(u.phase){
                            UpdatePhase.AVAILABLE->"Update now"
                            UpdatePhase.READY,UpdatePhase.PERMISSION,UpdatePhase.INSTALLER->"Install now"
                            UpdatePhase.ERROR->"Retry"
                            else->"Continue"
                        }
                        Button(onClick={when(u.phase){
                            UpdatePhase.AVAILABLE->u.download()
                            UpdatePhase.READY,UpdatePhase.PERMISSION,UpdatePhase.INSTALLER->u.install()
                            UpdatePhase.ERROR->u.retry()
                            else->u.dismiss()
                        }},modifier=Modifier.weight(1f).heightIn(min=48.dp),shape=RoundedCornerShape(14.dp),
                            colors=ButtonDefaults.buttonColors(containerColor=OriginActionRed,contentColor=Color.White)){Text(primary)}
                        if(u.phase in setOf(UpdatePhase.AVAILABLE,UpdatePhase.READY,UpdatePhase.PERMISSION,UpdatePhase.INSTALLER,UpdatePhase.ERROR)){
                            OutlinedButton(onClick={u.dismiss()},modifier=Modifier.weight(.7f).heightIn(min=48.dp),
                                shape=RoundedCornerShape(14.dp),border=BorderStroke(1.dp,Color.White.copy(alpha=.24f)),
                                colors=ButtonDefaults.outlinedButtonColors(containerColor=Color.White.copy(alpha=.06f),contentColor=Color.White)){Text("Later")}
                        }
                    }
                }
            }
        }
    }
}

@Composable fun InAppUpdatePanel(){
    val u=LocalSignatureUpdater.current
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)){
        PaymentOriginBanner("Update center","Installed version ${u?.installed?:"—"}",androidx.compose.material.icons.Icons.Default.SystemUpdate){
            Text("Secure, signed in-app releases.",color=Color(0xFFD6E2F4),style=AddisType.caption)
        }
        Text("New versions are checked automatically. Android confirms installation after the integrity and signature checks.",style=AddisType.description,color=AddisColors.textSecondary)
        PaymentPrimaryButton(if(u?.busy==true)"View update progress" else "Check for updates",{u?.show()},enabled=u!=null)
    }
}
