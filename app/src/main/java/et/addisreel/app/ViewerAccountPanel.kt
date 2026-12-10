package et.addisreel.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable internal fun ViewerAccountPanel(onAccountChanged:()->Unit={}){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var status by remember{mutableIntStateOf(0)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var pending by remember{mutableStateOf<ViewerAccountApi.Pending?>(null)}
    var recoveryDialog by remember{mutableStateOf(false)}
    var previous by remember{mutableStateOf("")}
    var backedUp by remember{mutableStateOf(false)}
    suspend fun refresh(){status=ViewerAccountApi.status(context)}
    fun action(block:suspend ()->Unit){
        if(busy)return
        busy=true;message=""
        scope.launch{try{block()}catch(e:CancellationException){throw e}catch(_:Exception){message="Could not confirm the account. Your pending credentials are preserved; try again."}finally{busy=false}}
    }
    LaunchedEffect(Unit){
        try{refresh();pending=withContext(Dispatchers.IO){ViewerAccountApi.pending(context)}}catch(e:CancellationException){throw e}catch(_:Exception){status=-1}
    }
    Surface(color=AddisColors.surface,shape=MaterialTheme.shapes.large,modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Icon(Icons.Default.Lock,null,tint=AddisColors.textPrimary)
                Text("Viewer account",style=MaterialTheme.typography.titleMedium,color=AddisColors.textPrimary)
            }
            Text(when(status){200->"Account secured";401->"Keep access to future purchases when changing phones.";503,404->"Account recovery is not available yet. Guest viewing remains available.";0->"Checking availability…";else->"Account service unavailable."},color=AddisColors.textSecondary,style=MaterialTheme.typography.bodyMedium)
            if(status==401&&pending==null){
                Button(enabled=!busy,onClick={action{pending=withContext(Dispatchers.IO){ViewerAccountApi.prepare(context,null)};backedUp=false;recoveryDialog=true}},modifier=Modifier.fillMaxWidth()){Text("Secure my account")}
                OutlinedButton(enabled=!busy,onClick={previous="";recoveryDialog=true},modifier=Modifier.fillMaxWidth()){Text("Recover an account")}
            }
            if(pending!=null&&status!=503&&status!=404){
                OutlinedButton(enabled=!busy,onClick={backedUp=false;recoveryDialog=true},modifier=Modifier.fillMaxWidth()){Text("Continue pending account setup")}
            }
            if(status==200&&pending==null)OutlinedButton(enabled=!busy,onClick={action{val code=ViewerAccountApi.logout(context);if(code in 200..299)onAccountChanged();message=if(code in 200..299)"Signed out. Keep your backup key safe." else "Sign-out could not be confirmed.";refresh()}},modifier=Modifier.fillMaxWidth()){Text("Sign out")}
            if(status!=200&&pending==null)TextButton(enabled=!busy,onClick={action{refresh()}},modifier=Modifier.fillMaxWidth()){Text("Check availability")}
            if(busy)TitaniumPulse(Modifier.fillMaxWidth().height(20.dp))
            if(message.isNotBlank())Text(message,color=AddisColors.textSecondary,style=MaterialTheme.typography.bodySmall)
        }
    }
    val p=pending
    if(recoveryDialog||p!=null&&backedUp){
        AlertDialog(onDismissRequest={if(!busy){recoveryDialog=false;backedUp=false;previous=""}},
            properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
            title={Text(if(p==null)"Recover your account" else "Save your backup key")},
            text={
                Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    if(p==null){
                        Text("Enter the 64-character backup key from your previous device. Recovery replaces the previous key and session.")
                        OutlinedTextField(value=previous,onValueChange={previous=it.trim().lowercase().take(64)},label={Text("Backup key")},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),singleLine=true)
                    }else{
                        Text("Write this new key down and keep it somewhere private. Never share it. Without it, recovery may be impossible.")
                        Text(p.recovery.chunked(8).joinToString("\n"),style=MaterialTheme.typography.bodyLarge)
                        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=backedUp,onCheckedChange={backedUp=it});Text("I saved my complete backup key")}
                        if(busy)TitaniumPulse(Modifier.fillMaxWidth().height(20.dp))
                    }
                }
            },
            confirmButton={
                TextButton(enabled=!busy&&(if(p==null)previous.matches(Regex("[a-f0-9]{64}")) else backedUp),onClick={
                    if(p==null){action{pending=withContext(Dispatchers.IO){ViewerAccountApi.prepare(context,previous)};previous="";backedUp=false}}
                    else action{val code=ViewerAccountApi.confirm(context,p);if(code==200){onAccountChanged();pending=null;recoveryDialog=false;backedUp=false;message="Account secured."}else message="Account not confirmed. Keep your backup key and retry.";refresh()}
                }){Text(if(p==null)"Continue" else "Confirm")}
            },dismissButton={TextButton(enabled=!busy,onClick={recoveryDialog=false;backedUp=false;previous=""}){Text("Close")}})
    }
}
