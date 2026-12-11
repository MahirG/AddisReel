package et.addisreel.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Independent owner login, never infers privileges from viewer email or local state. */
@Composable internal fun OwnerAccessDialog(onClose:()->Unit,onAuthorized:()->Unit){
    val p=AddisColors.current
    val scope=rememberCoroutineScope()
    var email by remember{mutableStateOf("")}
    var password by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    Dialog(onDismissRequest={if(!busy)onClose()},properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false,securePolicy=SecureFlagPolicy.SecureOn)){
        Surface(Modifier.fillMaxWidth().safeDrawingPadding().imePadding().padding(horizontal=20.dp),shape=RoundedCornerShape(24.dp),color=p.background){
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Icon(Icons.Outlined.AdminPanelSettings,null,tint=p.accent,modifier=Modifier.size(32.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Owner access",style=AddisType.headline,color=p.textPrimary,modifier=Modifier.weight(1f))
                    IconButton(onClick=onClose,enabled=!busy){Icon(Icons.Outlined.Close,"Close",tint=p.textPrimary)}
                }
                Text("Sign in with your existing administrator credentials to review creator applications.",style=AddisType.description,color=p.textSecondary)
                OutlinedTextField(email,{email=it.take(254);error=""},label={Text("Administrator email")},singleLine=true,enabled=!busy,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email),modifier=Modifier.fillMaxWidth())
                OutlinedTextField(password,{password=it.take(128);error=""},label={Text("Administrator password")},singleLine=true,enabled=!busy,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth())
                if(error.isNotBlank())Text(error,style=AddisType.caption,color=p.error)
                Button(enabled=!busy&&email.contains("@")&&password.length>=12,onClick={
                    busy=true;error="";val secret=password;password=""
                    scope.launch{
                        try{
                            if(OwnerSession.signIn(email,secret)&&OwnerSession.authorized())onAuthorized()
                            else error="Sign-in failed. Check your administrator credentials."
                        }catch(e:CancellationException){throw e}catch(_:Exception){error="Unable to connect. Try again."}finally{busy=false}
                    }
                },modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),shape=RoundedCornerShape(14.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFC91D2B),contentColor=Color.White)){
                    if(busy)CircularProgressIndicator(Modifier.size(20.dp),color=Color.White,strokeWidth=2.dp)else Text("Sign in to administration")
                }
                Text("Restricted to authorized staff. Viewer accounts cannot access administrator tools.",style=AddisType.caption,color=p.textMuted)
            }
        }
    }
}
