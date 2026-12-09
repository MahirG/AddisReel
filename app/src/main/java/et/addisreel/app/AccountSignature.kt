package et.addisreel.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable internal fun AccountSignature(ownerAuthorized:Boolean,onOwnerChanged:(Boolean)->Unit){
    val scope=rememberCoroutineScope()
    val focus=LocalFocusManager.current
    var email by remember{mutableStateOf("")}
    var password by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var mode by remember{mutableStateOf("signin")}
    Surface(color=AddisColors.surface,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Icon(Icons.Outlined.PersonOutline,null,tint=AddisColors.accent,modifier=Modifier.size(32.dp))
                Column(Modifier.weight(1f)){
                    Text(if(ownerAuthorized)"Signed in" else "Your AddisReel account",style=MaterialTheme.typography.titleMedium,color=AddisColors.textPrimary)
                    Text(if(ownerAuthorized)"yenedeen@gmail.com" else "Keep your cinema with you",style=AddisType.caption,color=AddisColors.textSecondary)
                }
            }
            if(ownerAuthorized){
                OutlinedButton(enabled=!busy,onClick={
                    busy=true;message=""
                    scope.launch{
                        try{if(OwnerSession.signOut()){onOwnerChanged(false);message="Signed out."}else message="Sign-out could not be confirmed. Retry."}
                        catch(e:CancellationException){throw e}catch(_:Exception){message="Could not connect. Retry."}finally{busy=false}
                    }
                },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Icon(Icons.Outlined.ExitToApp,null,Modifier.size(20.dp));Spacer(Modifier.width(8.dp));Text("Sign out")}
            }else{
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    FilterChip(selected=mode=="signin",onClick={mode="signin";message="";password=""},label={Text("Sign in")})
                    FilterChip(selected=mode=="create",onClick={mode="create";message="";password=""},label={Text("Create account")})
                }
                if(mode=="signin"){
                    OutlinedTextField(value=email,onValueChange={email=it.take(254);message=""},label={Text("Email")},singleLine=true,enabled=!busy,leadingIcon={Icon(Icons.Outlined.Email,null)},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email),modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(value=password,onValueChange={password=it.take(128)},label={Text("Password")},singleLine=true,enabled=!busy,leadingIcon={Icon(Icons.Outlined.Lock,null)},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth())
                    Button(enabled=!busy&&email.isNotBlank()&&password.isNotBlank(),onClick={
                        focus.clearFocus()
                        if(!OwnerSession.isOwnerEmail(email)){password="";message="Email sign-in for viewers is not available yet. Guest viewing is available.";return@Button}
                        busy=true;message=""
                        scope.launch{
                            try{val ok=OwnerSession.signIn(email,password)&&OwnerSession.authorized();onOwnerChanged(ok);message=if(ok)"Signed in." else "Sign-in failed. Check your credentials."}
                            catch(e:CancellationException){throw e}catch(_:Exception){message="Could not connect. Retry."}
                            finally{password="";busy=false}
                        }
                    },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Sign in")}
                }else{
                    Text("Email registration and verification are not available yet. You can continue watching as a guest.",style=AddisType.caption,color=AddisColors.textSecondary)
                }
                TextButton(enabled=!busy,onClick={password="";email="";message="You can browse and watch without an account.";focus.clearFocus()},modifier=Modifier.fillMaxWidth()){Text("Continue as guest")}
            }
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(message.isNotBlank())Text(message,style=AddisType.caption,color=AddisColors.textSecondary)
        }
    }
}
