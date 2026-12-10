package et.addisreel.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable internal fun AccountSignature(ownerAuthorized:Boolean,onOwnerChanged:(Boolean)->Unit,onViewerChanged:()->Unit,onGuest:()->Unit,initialMode:String="signin",onAuthenticated:()->Unit={}){
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    val focus=LocalFocusManager.current
    var firstName by remember{mutableStateOf("")}
    var email by remember{mutableStateOf("")}
    var password by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var mode by remember{mutableStateOf(if(initialMode=="create")"create" else "signin")}
    var challenge by remember{mutableStateOf<String?>(null)}
    var code by remember{mutableStateOf("")}
    var viewerEmail by remember{mutableStateOf<String?>(null)}
    var legacyRecovery by remember{mutableStateOf(false)}
    LaunchedEffect(Unit){
        try{viewerEmail=EmailAccountApi.email(context);if(viewerEmail!=null)onAuthenticated()}catch(e:CancellationException){throw e}catch(_:Exception){}
    }
    fun action(block:suspend ()->Unit){
        if(busy)return
        busy=true;message="";focus.clearFocus()
        scope.launch{try{block()}catch(e:CancellationException){throw e}catch(_:Exception){message="Could not connect. Try again."}finally{busy=false}}
    }
    fun clearChallenge(){challenge=null;code=""}
    val signedIn=ownerAuthorized||viewerEmail!=null
    val red=Color(0xFFFF343B)
    val controlShape=RoundedCornerShape(15.dp)
    val fieldColors=OutlinedTextFieldDefaults.colors(focusedBorderColor=red,focusedLabelColor=Color(0xFFFF9398),cursorColor=red,unfocusedBorderColor=Color(0xFF626575),focusedContainerColor=Color(0xFF171922),unfocusedContainerColor=Color(0xFF171922))
    val primaryColors=ButtonDefaults.buttonColors(containerColor=Color(0xFFC91D2B),contentColor=Color.White,disabledContainerColor=Color(0xFF37343E),disabledContentColor=Color(0xFFB4AFBC))
    Surface(color=Color(0xD9101318),shape=RoundedCornerShape(20.dp),modifier=Modifier.fillMaxWidth(),border=androidx.compose.foundation.BorderStroke(1.dp,Color.White.copy(alpha=.10f))){
        Column(Modifier.padding(horizontal=16.dp,vertical=18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Icon(Icons.Outlined.PersonOutline,null,tint=red,modifier=Modifier.size(26.dp))
                Column(Modifier.weight(1f)){
                    Text(if(signedIn)"Your account" else if(mode=="create")"Create your account" else "Welcome back",style=AddisType.subtitle,color=AddisColors.textPrimary)
                    Text(if(ownerAuthorized)"Authorized Studio account" else viewerEmail?:"Keep your stories and progress with you.",style=AddisType.caption,color=AddisColors.textSecondary)
                }
            }
            if(signedIn){
                OutlinedButton(enabled=!busy,onClick={action{
                    val ok=if(ownerAuthorized)OwnerSession.signOut() else EmailAccountApi.logout(context)
                    if(ok){if(ownerAuthorized)onOwnerChanged(false) else {viewerEmail=null;onViewerChanged()};message="Signed out."}
                    else message="Sign-out could not be confirmed. Retry."
                }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape){Icon(Icons.Outlined.ExitToApp,null,Modifier.size(20.dp));Spacer(Modifier.width(8.dp));Text("Sign out")}
            }else{
                Row(Modifier.fillMaxWidth().clip(controlShape).background(Color(0xFF20222C)).selectableGroup().padding(4.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    listOf("signin" to "Sign in","create" to "Create account").forEach{(key,label)->
                        val selected=mode==key
                        Box(Modifier.weight(1f).heightIn(min=44.dp).clip(RoundedCornerShape(11.dp))
                            .background(if(selected)Color(0xFFC91D2B) else Color.Transparent)
                            .selectable(selected=selected,enabled=!busy,role=Role.Tab,onClick={mode=key;message="";password="";clearChallenge()})
                            .padding(horizontal=5.dp,vertical=9.dp),contentAlignment=Alignment.Center){
                            Text(label,style=AddisType.action,color=if(selected)Color.White else AddisColors.textSecondary,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
                OutlinedTextField(value=email,onValueChange={email=it.take(254);message="";password="";clearChallenge()},label={Text("Email")},singleLine=true,enabled=!busy&&challenge==null,leadingIcon={Icon(Icons.Outlined.Email,null)},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email),modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                if(OwnerSession.isOwnerEmail(email)){
                    if(mode=="create")Text("Use your existing account to sign in.",style=AddisType.caption,color=AddisColors.textSecondary)
                    else{
                        OutlinedTextField(value=password,onValueChange={password=it.take(128)},label={Text("Password")},singleLine=true,enabled=!busy,leadingIcon={Icon(Icons.Outlined.Lock,null)},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                        Button(enabled=!busy&&password.length>=12,onClick={action{
                            try{val ok=OwnerSession.signIn(email,password)&&OwnerSession.authorized();onOwnerChanged(ok);message=if(ok)"Signed in." else "Sign-in failed. Check your credentials.";if(ok)onAuthenticated()}finally{password=""}
                        }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text("Sign in")}
                    }
                }else if(challenge==null){
                    if(mode=="create")OutlinedTextField(value=firstName,onValueChange={firstName=it.take(60)},label={Text("First name (optional)")},singleLine=true,enabled=!busy,leadingIcon={Icon(Icons.Outlined.PersonOutline,null)},modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                    Text("We’ll send a secure one-time code to your email. No password needed.",style=AddisType.caption,color=AddisColors.textSecondary)
                    Button(enabled=!busy&&email.contains("@"),onClick={action{
                        val reply=EmailAccountApi.start(email,mode=="create",firstName)
                        val id=reply.body.optString("challengeId")
                        if(reply.status==202&&id==email.trim().lowercase(java.util.Locale.ROOT)){challenge=id;message="Check your email for an eight-digit code."}
                        else message=when(reply.status){429->"Too many requests. Try again later.";400->"Enter a valid email address.";else->"Email verification is not available yet. Guest viewing remains available."}
                    }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text("Send verification code")}
                }else{
                    OutlinedTextField(value=code,onValueChange={code=it.filter{ch->ch in '0'..'9'}.take(8)},label={Text("8-digit verification code")},singleLine=true,enabled=!busy,leadingIcon={Icon(Icons.Outlined.Lock,null)},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                    Button(enabled=!busy&&code.length==8,onClick={action{
                        val reply=EmailAccountApi.verify(context,challenge!!,code)
                        if(reply.status==200){
                            viewerEmail=EmailAccountApi.email(context)
                            clearChallenge();onViewerChanged()
                            message=if(viewerEmail!=null)"Email verified." else "Could not confirm sign-in. Please try again.";if(viewerEmail!=null)onAuthenticated()
                        }else{code="";message=reply.body.optString("error").ifBlank{"Verification unavailable. Try again."}}
                    }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text("Verify and continue")}
                    TextButton(enabled=!busy,onClick={clearChallenge();message=""}){Text("Change email or request a new code")}
                }
                TextButton(enabled=!busy,onClick={password="";clearChallenge();onGuest()},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Continue as guest",color=AddisColors.textPrimary)}
                HorizontalDivider(color=Color.White.copy(alpha=.10f))
                TextButton(enabled=!busy,onClick={legacyRecovery=!legacyRecovery},modifier=Modifier.align(Alignment.CenterHorizontally)){Text(if(legacyRecovery)"Hide recovery options" else "Recover with backup key",color=AddisColors.textSecondary)}
            }
            if(busy)TitaniumPulse(Modifier.fillMaxWidth().height(20.dp))
            if(message.isNotBlank())Text(message,style=AddisType.caption,color=AddisColors.textSecondary,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
        }
    }
    if(!signedIn&&legacyRecovery)ViewerAccountPanel(onAccountChanged=onViewerChanged)
}
