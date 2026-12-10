package et.addisreel.app

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Optional local viewer privacy gate. Android verifies device credentials;
 * AddisReel never collects or stores a fingerprint, pattern or PIN.
 */
internal class ViewerAppLock(private val activity:ComponentActivity,private val onEnabled:()->Unit){
    private val prefs=activity.getSharedPreferences("viewer_app_lock",Context.MODE_PRIVATE)
    private val keyguard=activity.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    var enabled by mutableStateOf(prefs.getBoolean("enabled",false))
        private set
    var locked by mutableStateOf(enabled)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
        private set
    private var requested:String?=null
    private var cancellation:CancellationSignal?=null
    private val credential=activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()){result->
        if(requested!=null)finish(result.resultCode==Activity.RESULT_OK)
    }
    init{applyPrivacy()}
    private fun applyPrivacy(){
        if(enabled)activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    private fun finish(success:Boolean){
        val action=requested?:return
        requested=null;busy=false;cancellation=null
        if(!success){message="Authentication cancelled or unsuccessful.";return}
        when(action){
            "enable"->{
                if(!prefs.edit().putBoolean("enabled",true).commit()){message="Could not save app lock.";return}
                enabled=true;locked=false;applyPrivacy();onEnabled();message="App lock enabled."
            }
            "disable"->{
                if(!prefs.edit().putBoolean("enabled",false).commit()){message="Could not change app lock.";return}
                enabled=false;locked=false;applyPrivacy();message="App lock disabled."
            }
            "unlock"->{locked=false;message=""}
        }
    }
    fun background(){
        if(enabled&&!busy){locked=true;message=""}
    }
    fun lockNow(){if(enabled&&!busy){locked=true;message=""}}
    fun request(action:String){
        if(busy||action !in setOf("enable","disable","unlock"))return
        if(action=="enable"&&enabled||action=="disable"&&!enabled||action=="unlock"&&!locked)return
        if(!keyguard.isDeviceSecure){
            message="Set a secure PIN, pattern or password in Android settings first."
            return
        }
        requested=action;busy=true;message=""
        if(Build.VERSION.SDK_INT>=30){
            showBiometric()
        }else{
            @Suppress("DEPRECATION")
            val intent=keyguard.createConfirmDeviceCredentialIntent("AddisReel app lock","Confirm your device screen lock")
            if(intent==null){finish(false);return}
            try{credential.launch(intent)}catch(_:Exception){finish(false)}
        }
    }
    @androidx.annotation.RequiresApi(30)
    private fun showBiometric(){
        try{
            val signal=CancellationSignal();cancellation=signal
            val prompt=android.hardware.biometrics.BiometricPrompt.Builder(activity)
                .setTitle("AddisReel app lock")
                .setSubtitle("Confirm your identity")
                .setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG or android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build()
            prompt.authenticate(signal,activity.mainExecutor,object:android.hardware.biometrics.BiometricPrompt.AuthenticationCallback(){
                override fun onAuthenticationSucceeded(result:android.hardware.biometrics.BiometricPrompt.AuthenticationResult){finish(true)}
                override fun onAuthenticationError(errorCode:Int,errString:CharSequence){finish(false)}
            })
        }catch(_:Exception){finish(false)}
    }
    fun close(){requested=null;busy=false;cancellation?.cancel();cancellation=null}
}
private val LocalViewerLock=compositionLocalOf<ViewerAppLock?>{null}

@Composable internal fun ViewerLockGate(lock:ViewerAppLock,content:@Composable ()->Unit){
    CompositionLocalProvider(LocalViewerLock provides lock){
        if(lock.locked){
            BackHandler{}
            Box(Modifier.fillMaxSize().background(AddisColors.background).safeDrawingPadding().padding(24.dp),contentAlignment=Alignment.Center){
                Column(Modifier.widthIn(max=400.dp).fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(14.dp)){
                    OriginRibbon(Modifier.size(88.dp),1f)
                    Text("AddisReel is locked",style=AddisType.headline,color=AddisColors.textPrimary,textAlign=TextAlign.Center)
                    Text("Unlock using your device fingerprint, PIN, pattern or password.",style=AddisType.description,color=AddisColors.textSecondary,textAlign=TextAlign.Center)
                    Button(onClick={lock.request("unlock")},enabled=!lock.busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),colors=ButtonDefaults.buttonColors(containerColor=OriginActionRed)){Text(if(lock.busy)"Authenticating…" else "Unlock AddisReel")}
                    if(lock.message.isNotBlank())Text(lock.message,style=AddisType.caption,color=AddisColors.textSecondary,textAlign=TextAlign.Center)
                }
            }
        }else content()
    }
}
@Composable internal fun ViewerLockSettings(){
    val lock=LocalViewerLock.current?:return
    Surface(color=AddisColors.surface,shape=androidx.compose.foundation.shape.RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("App lock",style=AddisType.subtitle,color=AddisColors.textPrimary)
            Row(verticalAlignment=Alignment.CenterVertically){
                Text("Require device authentication",style=AddisType.action,modifier=Modifier.weight(1f))
                Switch(checked=lock.enabled,enabled=!lock.busy,onCheckedChange={lock.request(if(it)"enable" else "disable")},colors=originSwitchColors())
            }
            Text("Locks when leaving AddisReel. Uses Android screen-lock credentials. External PiP is disabled while app lock is on.",style=AddisType.caption,color=AddisColors.textSecondary)
            if(lock.enabled)OutlinedButton(onClick={lock.lockNow()},enabled=!lock.busy,modifier=Modifier.fillMaxWidth()){Text("Lock now")}
            if(lock.message.isNotBlank())Text(lock.message,style=AddisType.caption,color=AddisColors.textSecondary)
        }
    }
}
