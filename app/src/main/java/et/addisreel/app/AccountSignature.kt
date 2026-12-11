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
    var lastName by remember{mutableStateOf("")}
    var username by remember{mutableStateOf("")}
    var phone by remember{mutableStateOf("")}
    var optionalDetails by remember{mutableStateOf(false)}
    var acknowledged by remember{mutableStateOf(false)}
    var marketing by remember{mutableStateOf(false)}
    var verified by remember{mutableStateOf<EmailAccountApi.VerifiedCode?>(null)}
    var email by remember{mutableStateOf("")}
    var password by remember{mutableStateOf("")}
    var confirmation by remember{mutableStateOf("")}
    var showPassword by remember{mutableStateOf(false)}
    var recovery by remember{mutableStateOf(false)}
    var restoreSession by remember{mutableStateOf(false)}
    var resendAt by remember{mutableLongStateOf(0L)}
    var seconds by remember{mutableIntStateOf(0)}
    LaunchedEffect(resendAt){while(resendAt>0L){seconds=((resendAt-android.os.SystemClock.elapsedRealtime()+999L)/1000L).coerceAtLeast(0L).toInt();if(seconds==0)break;kotlinx.coroutines.delay(250L)}}
    var busy by remember{mutableStateOf(false)}
    var busyLabel by remember{mutableStateOf("Checking account…")}
    var messageError by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var mode by remember{mutableStateOf(if(initialMode=="create")"create" else "signin")}
    var challenge by remember{mutableStateOf<String?>(null)}
    var code by remember{mutableStateOf("")}
    var viewerEmail by remember{mutableStateOf<String?>(null)}
    var checking by remember{mutableStateOf(true)}
    var pendingSignOut by remember{mutableStateOf(false)}
    LaunchedEffect(Unit){
        try{
            val state=EmailAccountApi.accessState(context)
            pendingSignOut=state=="signout"
            restoreSession=state=="session"
            viewerEmail=EmailAccountApi.email(context)
            if(restoreSession&&viewerEmail==null){messageError=true;message="Your saved session could not be confirmed. Restore sign-in or use your password."}
            if(viewerEmail!=null)restoreSession=false
            if(pendingSignOut){messageError=true;message="Sign-out was interrupted. Finish signing out before continuing."}
        }catch(e:CancellationException){throw e}catch(_:Exception){messageError=true;message=if(restoreSession)"Your saved session is available. Check your connection and restore sign-in." else "Could not check your account. Try again or sign in."}
        finally{checking=false}
    }
    fun action(label:String="Checking account…",block:suspend ()->Unit){
        if(busy||checking)return
        busy=true;busyLabel=label;message="";messageError=false;focus.clearFocus()
        scope.launch{try{block()}catch(e:CancellationException){throw e}catch(_:Exception){messageError=true;message="Could not connect. Check your internet and try again."}finally{busy=false}}
    }
    fun clearChallenge(){challenge=null;verified=null;code="";resendAt=0L;seconds=0;acknowledged=false;showPassword=false}
    fun retryVerification(){verified=null;code="";password="";confirmation="";showPassword=false;acknowledged=false}
    val signedIn=ownerAuthorized||viewerEmail!=null||pendingSignOut
    val red=Color(0xFFFF343B)
    val controlShape=RoundedCornerShape(15.dp)
    val fieldColors=OutlinedTextFieldDefaults.colors(focusedBorderColor=red,focusedLabelColor=Color(0xFFFF9398),cursorColor=red,unfocusedBorderColor=Color(0xFF626575),focusedContainerColor=Color(0xFF171922),unfocusedContainerColor=Color(0xFF171922))
    val primaryColors=ButtonDefaults.buttonColors(containerColor=Color(0xFFC91D2B),contentColor=Color.White,disabledContainerColor=Color(0xFF37343E),disabledContentColor=Color(0xFFB4AFBC))
    if(busy||checking)AccountBrandProgress(if(checking)"Checking your account…" else busyLabel)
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
                Button(enabled=!busy&&!checking&&!pendingSignOut,onClick=onAuthenticated,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text("Continue")}
                OutlinedButton(enabled=!busy&&!checking,onClick={action("Signing you out…"){
                    val ok=if(ownerAuthorized)OwnerSession.signOut() else EmailAccountApi.logout(context)
                    if(ok){pendingSignOut=false;if(ownerAuthorized)onOwnerChanged(false) else {viewerEmail=null;onViewerChanged()};message="Signed out."}
                    else{pendingSignOut=EmailAccountApi.accessState(context)=="signout";messageError=true;message="Sign-out could not be confirmed. Retry to finish securely."}
                }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape){Icon(Icons.Outlined.ExitToApp,null,Modifier.size(20.dp));Spacer(Modifier.width(8.dp));Text("Sign out")}
            }else{
                Row(Modifier.fillMaxWidth().clip(controlShape).background(Color(0xFF20222C)).selectableGroup().padding(4.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    listOf("signin" to "Sign in","create" to "Create account").forEach{(key,label)->
                        val selected=mode==key
                        Box(Modifier.weight(1f).heightIn(min=44.dp).clip(RoundedCornerShape(11.dp))
                            .background(if(selected)Color(0xFFC91D2B) else Color.Transparent)
                            .selectable(selected=selected,enabled=!busy&&!checking,role=Role.Tab,onClick={mode=key;message="";messageError=false;password="";confirmation="";recovery=false;clearChallenge()})
                            .padding(horizontal=5.dp,vertical=9.dp),contentAlignment=Alignment.Center){
                            Text(label,style=AddisType.action,color=if(selected)Color.White else AddisColors.textSecondary,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
                if(mode=="create"){
                    val step=if(challenge==null)1 else if(verified==null)2 else 3
                    Text("Step $step of 3",style=AddisType.caption,color=Color(0xFFFF9398),fontWeight=FontWeight.SemiBold)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                        repeat(3){index->Box(Modifier.weight(1f).height(3.dp).background(if(index<step)red else Color(0xFF393941),RoundedCornerShape(3.dp)))}
                    }
                    if(challenge==null){
                        Text("Start watching in a few steps.",style=AddisType.subtitle,color=AddisColors.textPrimary)
                        OutlinedTextField(value=firstName,onValueChange={firstName=it.take(60)},label={Text("First name")},singleLine=true,enabled=!busy,modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                        OutlinedTextField(value=lastName,onValueChange={lastName=it.take(60)},label={Text("Last name")},singleLine=true,enabled=!busy,modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                        OutlinedTextField(value=username,onValueChange={username=IdentityRegistrationPolicy.cleanUsername(it)},label={Text("Username")},placeholder={Text("e.g. mahi123")},supportingText={Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Letters and numbers only");Text("${username.length}/10")}},singleLine=true,enabled=!busy,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Ascii,autoCorrectEnabled=false),modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                        TextButton(enabled=!busy,onClick={optionalDetails=!optionalDetails;if(!optionalDetails)phone=""}){Text(if(optionalDetails)"Hide optional phone" else "Add phone number (optional)")}
                    }
                }
                if(challenge==null){
                OutlinedTextField(value=email,onValueChange={email=it.take(254);message="";password="";clearChallenge()},label={Text("Email")},singleLine=true,enabled=!busy&&challenge==null,leadingIcon={Icon(Icons.Outlined.Email,null)},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email),modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                    if(mode=="create"&&optionalDetails)OutlinedTextField(value=phone,onValueChange={phone=it.take(24)},label={Text("Phone number (optional)")},placeholder={Text("+251 9XX XXX XXX")},singleLine=true,enabled=!busy,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Phone),isError=phone.isNotBlank()&&IdentityRegistrationPolicy.normalizedPhone(phone)==null,modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                }else Text("Email: "+email.trim(),style=AddisType.caption,color=AddisColors.textSecondary)
                if(OwnerSession.isOwnerEmail(email)){
                    if(mode=="create")Text("Use your existing account to sign in.",style=AddisType.caption,color=AddisColors.textSecondary)
                    else{
                        OutlinedTextField(value=password,onValueChange={password=it.take(128)},label={Text("Password")},singleLine=true,enabled=!busy,leadingIcon={Icon(Icons.Outlined.Lock,null)},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                        Button(enabled=!busy&&!checking&&password.length>=12,onClick={action{
                            try{val ok=OwnerSession.signIn(email,password)&&OwnerSession.authorized();onOwnerChanged(ok);message=if(ok)"Signed in." else "Sign-in failed. Check your credentials.";if(ok)onAuthenticated()}finally{password=""}
                        }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text("Sign in")}
                    }
                }else if(challenge==null){
                    if(mode=="signin"&&!recovery){
                        OutlinedTextField(value=password,onValueChange={password=it.take(128)},label={Text("Password")},singleLine=true,enabled=!busy,leadingIcon={Icon(Icons.Outlined.Lock,null)},trailingIcon={IconButton(onClick={showPassword=!showPassword}){Icon(if(showPassword)Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,if(showPassword)"Hide password" else "Show password")}},visualTransformation=if(showPassword)androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                        Button(enabled=!busy&&!checking&&IdentityRegistrationPolicy.validEmail(email)&&password.isNotBlank(),onClick={action("Signing you in…"){
                            val reply=EmailAccountApi.passwordSignIn(context,email,password)
                            if(reply.status==200){password="";onViewerChanged();onAuthenticated()}
                            else{messageError=true;restoreSession=reply.body.optString("code")=="session_pending";message=reply.body.optString("error").ifBlank{"Sign-in unavailable. Try again."}}
                        }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text("Sign in")}
                        TextButton(onClick={recovery=true;password="";message=""},enabled=!busy){Text("Forgot or never set a password?")}
                    }else{

                        Text("Verify your email once, then set a password for future sign-ins.",style=AddisType.caption,color=AddisColors.textSecondary)
                        Button(enabled=!busy&&!checking&&seconds==0&&(if(mode=="create")IdentityRegistrationPolicy.validRegistration(firstName,lastName,username,email,phone) else IdentityRegistrationPolicy.validEmail(email)),onClick={action("Sending verification code…"){
                            val reply=EmailAccountApi.start(email,mode=="create",if(mode=="create")firstName else "")
                            val id=reply.body.optString("challengeId")
                            if(reply.status==202&&id==email.trim().lowercase(java.util.Locale.ROOT)){challenge=id;resendAt=android.os.SystemClock.elapsedRealtime()+60_000L;seconds=60;message="Enter the code sent to your email."}
                            else{messageError=true;message=if(reply.status==429)"Too many requests. Try later." else "Could not send a code. Check your email and try again."}
                        }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text("Send verification code")}
                        if(recovery)TextButton(onClick={recovery=false;message=""}){Text("Back to password sign-in")}
                    }
                }else{
                    if(verified==null){
                        Text("Verify your email",style=AddisType.subtitle,color=AddisColors.textPrimary)
                        OutlinedTextField(value=code,onValueChange={val cleaned=IdentityRegistrationPolicy.normalizeOtp(it);code=cleaned;messageError=it.isNotBlank()&&cleaned.isEmpty();message=if(messageError)"Paste only the code from the latest email." else ""},label={Text("Email verification code")},supportingText={Text("Paste the complete code from your latest email.")},singleLine=true,enabled=!busy,isError=messageError,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                        Button(enabled=!busy&&IdentityRegistrationPolicy.validOtp(code),onClick={action("Verifying your email…"){
                            val reply=EmailAccountApi.verifyCode(context,challenge!!,code)
                            if(reply.verified!=null){verified=reply.verified;code="";message="Email verified. Choose your password."}
                            else{messageError=true;message=reply.message}
                        }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text("Verify email")}
                        TextButton(enabled=!busy&&seconds==0,onClick={action("Sending a new code…"){
                            val reply=EmailAccountApi.start(email,mode=="create",if(mode=="create")firstName else "")
                            if(reply.status==202){code="";resendAt=android.os.SystemClock.elapsedRealtime()+60_000L;seconds=60;message="New code sent."}else{messageError=true;message=if(reply.status==429)"Too many requests. Wait before resending." else "Could not resend yet. Try again."}
                        }}){Text(if(seconds>0)"Resend in ${seconds}s" else "Resend code")}
                    }else{
                        Text("Email verified",style=AddisType.caption,color=Color(0xFFA5E0B5))
                        OutlinedTextField(value=password,onValueChange={password=it.take(128)},label={Text("New password (8+ characters)")},singleLine=true,enabled=!busy,trailingIcon={IconButton(onClick={showPassword=!showPassword}){Icon(if(showPassword)Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,if(showPassword)"Hide password" else "Show password")}},visualTransformation=if(showPassword)androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                        LinearProgressIndicator(progress={ (password.length/IdentityRegistrationPolicy.MIN_PASSWORD.toFloat()).coerceIn(0f,1f) },modifier=Modifier.fillMaxWidth().height(3.dp),color=if(password.length>=IdentityRegistrationPolicy.MIN_PASSWORD)Color(0xFFA5E0B5) else red)
                        Text("At least ${IdentityRegistrationPolicy.MIN_PASSWORD} characters",style=AddisType.caption,color=AddisColors.textSecondary)
                        OutlinedTextField(value=confirmation,onValueChange={confirmation=it.take(128)},label={Text("Confirm password")},singleLine=true,enabled=!busy,isError=confirmation.isNotEmpty()&&password!=confirmation,visualTransformation=if(showPassword)androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                        if(mode=="create"){
                            Text("Account privacy",style=AddisType.subtitle,color=AddisColors.textPrimary)
                            Text("Your email verifies your account. Your name, username and optional contact number are saved in your account profile. Viewing history and saved stories may sync when connected. Phone numbers are not verified or used for login.",style=AddisType.caption,color=AddisColors.textSecondary)
                            Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=acknowledged,onCheckedChange={acknowledged=it},enabled=!busy);Text("I understand how my account details are used.",style=AddisType.caption,color=AddisColors.textPrimary)}
                            Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=marketing,onCheckedChange={marketing=it},enabled=!busy);Text("I'd like news and offers (optional).",style=AddisType.caption,color=AddisColors.textPrimary)}
                        }
                        Button(enabled=!busy&&!restoreSession&&IdentityRegistrationPolicy.validPassword(password,confirmation)&&(mode!="create"||acknowledged),onClick={action(if(mode=="create")"Creating your account…" else "Saving your password…"){
                            val profile=if(mode=="create")org.json.JSONObject().put("first_name",IdentityRegistrationPolicy.cleanName(firstName)).put("last_name",IdentityRegistrationPolicy.cleanName(lastName)).put("full_name",IdentityRegistrationPolicy.cleanName(firstName)+" "+IdentityRegistrationPolicy.cleanName(lastName)).put("username",username).put("contact_phone_unverified",IdentityRegistrationPolicy.normalizedPhone(phone).orEmpty()).put("marketing_opt_in",marketing).put("account_notice_version","2026-12-11") else null
                            val reply=EmailAccountApi.finishVerifiedPassword(context,verified!!,password,profile)
                            if(reply.status==200){password="";confirmation="";clearChallenge();onViewerChanged();onAuthenticated()}
                            else{messageError=true;restoreSession=reply.body.optString("code")=="session_pending";if(reply.body.optString("code")=="verify_again")retryVerification();message=reply.body.optString("error").ifBlank{"Account setup unavailable. Try again."}}
                        }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text(if(mode=="create")"Create account" else "Set new password")}
                    }
                    if(message.isNotBlank())Surface(shape=RoundedCornerShape(12.dp),color=if(messageError)Color(0xFF3A2027) else Color(0xFF252933),modifier=Modifier.fillMaxWidth()){
                        Text(message,style=AddisType.caption,color=if(messageError)Color(0xFFFFB2B6) else Color(0xFFF0F1F4),modifier=Modifier.padding(12.dp).semantics{liveRegion=LiveRegionMode.Polite})
                    }
                    if(verified!=null&&!restoreSession)TextButton(enabled=!busy,onClick={retryVerification();message="Request a new code to verify again.";messageError=false}){Text("Verify again")}
                    TextButton(enabled=!busy,onClick={clearChallenge();password="";confirmation="";message=""}){Text("Change email")}
                }
                if(restoreSession)Button(enabled=!busy&&!checking,onClick={action("Restoring your session…"){
                    if(EmailAccountApi.renew(context)){restoreSession=false;onViewerChanged();onAuthenticated()}else{messageError=true;val state=EmailAccountApi.accessState(context);if(state=="guest"){restoreSession=false;mode="signin";clearChallenge();password="";confirmation="";message="Your session expired. Sign in with your password."}else message="Could not restore session. Check your connection and try again."}
                }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text("Restore sign-in")}
                TextButton(enabled=!busy,onClick={password="";clearChallenge();onGuest()},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Continue as guest",color=AddisColors.textPrimary)}
            }
            if(message.isNotBlank()&&challenge==null)Text(message,style=AddisType.caption,color=if(messageError)Color(0xFFFF9CA2) else AddisColors.textSecondary,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
        }
    }
}
