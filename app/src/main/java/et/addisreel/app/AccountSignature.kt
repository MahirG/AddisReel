@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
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
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.autofill.AutofillNode
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAutofill
import androidx.compose.ui.platform.LocalAutofillTree
import androidx.compose.ui.composed
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable internal fun AccountSignature(ownerAuthorized:Boolean,onOwnerChanged:(Boolean)->Unit,onViewerChanged:()->Unit,onGuest:()->Unit,initialMode:String="signin",onAuthenticated:()->Unit={},tight:Boolean=false,keyboardOpen:Boolean=false,studio:Boolean=false){
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    val focus=LocalFocusManager.current
    var mode by androidx.compose.runtime.saveable.rememberSaveable{mutableStateOf(if(initialMode=="create")"create" else "signin")}
    var firstName by androidx.compose.runtime.saveable.rememberSaveable{mutableStateOf("")}
    var lastName by androidx.compose.runtime.saveable.rememberSaveable{mutableStateOf("")}
    var username by androidx.compose.runtime.saveable.rememberSaveable{mutableStateOf("")}
    var customName by androidx.compose.runtime.saveable.rememberSaveable{mutableStateOf(false)}
    val suggestionSeed=androidx.compose.runtime.saveable.rememberSaveable{"reel"+kotlin.random.Random.nextInt(10000,100000)}
    LaunchedEffect(firstName,lastName,mode){
        if(mode=="create"&&!customName&&firstName.isNotBlank()){
            username=SignaturePolicy.suggestion(firstName,lastName,suggestionSeed)
        }
    }
    var phone by remember{mutableStateOf("")}
    var optionalDetails by remember{mutableStateOf(false)}
    var privacyDetails by remember{mutableStateOf(false)}
    var acknowledged by remember{mutableStateOf(false)}
    var marketing by remember{mutableStateOf(false)}
    var verified by remember{mutableStateOf<EmailAccountApi.VerifiedCode?>(null)}
    var email by androidx.compose.runtime.saveable.rememberSaveable{mutableStateOf("")}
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
    val controlShape=RoundedCornerShape(12.dp)
    val fieldColors=OutlinedTextFieldDefaults.colors(focusedBorderColor=red,focusedLabelColor=Color(0xFFFF9398),cursorColor=red,unfocusedBorderColor=Color(0xFF626575),focusedContainerColor=Color(0xFF171922),unfocusedContainerColor=Color(0xFF171922))
    val primaryColors=ButtonDefaults.buttonColors(containerColor=Color(0xFFC91D2B),contentColor=Color.White,disabledContainerColor=Color(0xFF37343E),disabledContentColor=Color(0xFFB4AFBC))
    if(optionalDetails)AlertDialog(onDismissRequest={optionalDetails=false},title={Text("Optional phone number")},text={Column(verticalArrangement=Arrangement.spacedBy(6.dp)){OutlinedTextField(value=phone,onValueChange={phone=it.take(24)},label={Text("Phone number")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Phone),isError=phone.isNotBlank()&&IdentityRegistrationPolicy.normalizedPhone(phone)==null,modifier=Modifier.fillMaxWidth());Text("Not used for sign-in.",style=AddisType.caption)}},confirmButton={TextButton(enabled=IdentityRegistrationPolicy.normalizedPhone(phone)!=null,onClick={optionalDetails=false}){Text("Done")}},dismissButton={TextButton(onClick={phone="";optionalDetails=false}){Text("Skip")}})
    if(privacyDetails)AlertDialog(onDismissRequest={privacyDetails=false},title={Text("Account privacy")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){Text("Your email verifies your account. Your name, username and optional contact number are saved in your profile. Viewing history and saved stories may sync when connected. Phone numbers are not verified or used for login.",style=AddisType.description);Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=marketing,onCheckedChange={marketing=it});Text("News and offers (optional)",style=AddisType.caption)}}},confirmButton={TextButton(onClick={privacyDetails=false;acknowledged=true}){Text("I understand")}},dismissButton={TextButton(onClick={privacyDetails=false}){Text("Close")}})
    if(busy||checking)AccountBrandProgress(if(checking)"Checking your account…" else busyLabel)
    Surface(color=AddisColors.background.copy(alpha=.90f),shape=RoundedCornerShape(AddisRadius.card),modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(horizontal=if(tight)10.dp else 14.dp,vertical=if(tight)6.dp else 12.dp),verticalArrangement=Arrangement.spacedBy(if(tight)4.dp else 8.dp)){
            if(!keyboardOpen){
                val heading=when {
                    signedIn -> "Your account"
                    verified!=null -> "Set your password"
                    challenge!=null -> "Check your email"
                    recovery -> "Recover your account"
                    mode=="create" -> "Create your account"
                    studio -> "Sign in to Studio"
                else -> "Welcome back"
                }
                Text(heading,style=if(tight)AddisType.subtitle else AddisType.headline,color=AddisColors.textPrimary)
                if(!tight&&challenge==null)Text(when {
                    ownerAuthorized -> "Studio account"
                    signedIn -> viewerEmail.orEmpty()
                    recovery -> "We’ll send a code to your account email."
                    mode=="create" -> "Your cinema name appears on comments."
                    studio -> "Use your AddisReel account to apply or open your workspace."
                else -> "Sign in to sync your library and progress."
                },style=AddisType.caption,color=AddisColors.textSecondary)
            }
            if(signedIn){
                Button(enabled=!busy&&!checking&&!pendingSignOut,onClick=onAuthenticated,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text("Continue")}
                OutlinedButton(enabled=!busy&&!checking,onClick={action("Signing you out…"){
                    val ok=if(ownerAuthorized)OwnerSession.signOut() else EmailAccountApi.logout(context)
                    if(ok){pendingSignOut=false;if(ownerAuthorized)onOwnerChanged(false) else {viewerEmail=null;onViewerChanged()};message="Signed out."}
                    else{pendingSignOut=EmailAccountApi.accessState(context)=="signout";messageError=true;message="Sign-out could not be confirmed. Retry to finish securely."}
                }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape){Icon(Icons.Outlined.ExitToApp,null,Modifier.size(20.dp));Spacer(Modifier.width(8.dp));Text("Sign out")}
            }else{
                if(!keyboardOpen&&challenge==null)Row(Modifier.fillMaxWidth().clip(controlShape).background(Color(0xFF20222C)).selectableGroup().padding(2.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    listOf("signin" to "Sign in","create" to "Create account").forEach{(key,label)->
                        val selected=mode==key
                        Box(Modifier.weight(1f).heightIn(min=48.dp).clip(RoundedCornerShape(11.dp))
                            .background(if(selected)Color(0xFF393941) else Color.Transparent)
                            .selectable(selected=selected,enabled=!busy&&!checking,role=Role.Tab,onClick={mode=key;message="";messageError=false;password="";confirmation="";recovery=false;clearChallenge()})
                            .padding(horizontal=5.dp,vertical=5.dp),contentAlignment=Alignment.Center){
                            Text(label,style=AddisType.action,color=if(selected)Color.White else AddisColors.textSecondary,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
                if(mode=="create"){
                    val step=if(challenge==null)1 else if(verified==null)2 else 3
                    if(!keyboardOpen)Text("$step of 3  ·  "+when(step){1->"Profile";2->"Email verification";else->"Password"},style=AddisType.caption,color=Color(0xFFFF9398),fontWeight=FontWeight.SemiBold)
                    if(!keyboardOpen)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                        repeat(3){index->Box(Modifier.weight(1f).height(3.dp).background(if(index<step)red else Color(0xFF393941),RoundedCornerShape(3.dp)))}
                    }
                    if(challenge==null){
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            CompactAccountField(firstName,{firstName=it.take(60)},"First name",Modifier.weight(1f),!busy)
                            CompactAccountField(lastName,{lastName=it.take(60)},"Last name",Modifier.weight(1f),!busy)
                        }
                        CompactAccountField(username,{customName=true;username=IdentityRegistrationPolicy.cleanUsername(it)},"Cinema name · ${username.length}/10",Modifier.fillMaxWidth(),!busy,KeyboardOptions(keyboardType=KeyboardType.Ascii,autoCorrectEnabled=false))
                        if(!keyboardOpen&&!tight)Text("Use up to 10 English letters or digits.",style=AddisType.caption,color=AddisColors.textSecondary)
                        if(!keyboardOpen)TextButton(enabled=!busy,onClick={optionalDetails=true},contentPadding=PaddingValues(horizontal=4.dp,vertical=0.dp)){Text(if(phone.isBlank())"Add phone (optional)" else "Edit phone (optional)",style=AddisType.caption)}
                    }
                }
                if(challenge==null){
                CompactAccountField(email,{email=it.take(254);message="";clearChallenge()},"Email",Modifier.fillMaxWidth().accountFill(AutofillType.EmailAddress,!busy){email=it.take(254);message="";clearChallenge()},!busy,KeyboardOptions(keyboardType=KeyboardType.Email))
                }else if(!keyboardOpen)Text(email.trim(),style=AddisType.caption,color=AddisColors.textSecondary,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if(OwnerSession.isOwnerEmail(email)){
                    if(mode=="create")Text("Use your existing account to sign in.",style=AddisType.caption,color=AddisColors.textSecondary)
                    else{
                        OutlinedTextField(value=password,onValueChange={password=it.take(128)},label={Text("Password")},singleLine=true,enabled=!busy,leadingIcon={Icon(Icons.Outlined.Lock,null)},trailingIcon={IconButton(onClick={showPassword=!showPassword}){Icon(if(showPassword)Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,if(showPassword)"Hide password" else "Show password")}},visualTransformation=if(showPassword)VisualTransformation.None else PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth().accountFill(AutofillType.Password,!busy){password=it.take(128)},shape=controlShape,colors=fieldColors)
                        Button(enabled=!busy&&!checking&&password.length>=12,onClick={action{
                            try{val ok=OwnerSession.signIn(email,password)&&OwnerSession.authorized();onOwnerChanged(ok);message=if(ok)"Signed in." else "Sign-in failed. Check your credentials.";if(ok)onAuthenticated()}finally{password=""}
                        }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text("Sign in")}
                    }
                }else if(challenge==null){
                    if(mode=="signin"&&!recovery){
                        OutlinedTextField(value=password,onValueChange={password=it.take(128)},label={Text("Password")},singleLine=true,enabled=!busy,leadingIcon={Icon(Icons.Outlined.Lock,null)},trailingIcon={IconButton(onClick={showPassword=!showPassword}){Icon(if(showPassword)Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,if(showPassword)"Hide password" else "Show password")}},visualTransformation=if(showPassword)androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth().accountFill(AutofillType.Password,!busy){password=it.take(128)},shape=controlShape,colors=fieldColors)
                        Button(enabled=!busy&&!checking&&IdentityRegistrationPolicy.validEmail(email)&&password.isNotBlank(),onClick={action("Signing you in…"){
                            val reply=EmailAccountApi.passwordSignIn(context,email,password)
                            if(reply.status==200){password="";onViewerChanged();onAuthenticated()}
                            else{messageError=true;restoreSession=reply.body.optString("code")=="session_pending";message=reply.body.optString("error").ifBlank{"Sign-in unavailable. Try again."}}
                        }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text("Sign in")}
                        TextButton(onClick={recovery=true;password="";message=""},enabled=!busy){Text("Forgot password?")}
                    }else{

                        if(email.isNotBlank()&&!IdentityRegistrationPolicy.validEmail(email)&&!keyboardOpen)
                            Text("Enter a complete email address.",style=AddisType.caption,color=AddisColors.error)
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
                        
                        OutlinedTextField(value=code,onValueChange={val cleaned=IdentityRegistrationPolicy.normalizeOtp(it);code=cleaned;messageError=it.isNotBlank()&&cleaned.isEmpty();message=if(messageError)"Paste only the code from the latest email." else ""},label={Text("Email verification code")},singleLine=true,enabled=!busy,isError=messageError,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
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
                        if(!keyboardOpen)Text("Email verified",style=AddisType.caption,color=Color(0xFFA5E0B5))
                        OutlinedTextField(value=password,onValueChange={password=it.take(128)},label={Text("New password (8+ characters)")},singleLine=true,enabled=!busy,trailingIcon={IconButton(onClick={showPassword=!showPassword}){Icon(if(showPassword)Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,if(showPassword)"Hide password" else "Show password")}},visualTransformation=if(showPassword)androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                        LinearProgressIndicator(progress={ (password.length/IdentityRegistrationPolicy.MIN_PASSWORD.toFloat()).coerceIn(0f,1f) },modifier=Modifier.fillMaxWidth().height(3.dp),color=if(password.length>=IdentityRegistrationPolicy.MIN_PASSWORD)Color(0xFFA5E0B5) else red)
                        if(!keyboardOpen)Text("At least ${IdentityRegistrationPolicy.MIN_PASSWORD} characters",style=AddisType.caption,color=AddisColors.textSecondary)
                        OutlinedTextField(value=confirmation,onValueChange={confirmation=it.take(128)},label={Text("Confirm password")},singleLine=true,enabled=!busy,isError=confirmation.isNotEmpty()&&password!=confirmation,visualTransformation=if(showPassword)androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth(),shape=controlShape,colors=fieldColors)
                        if(mode=="create"){
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Checkbox(checked=acknowledged,onCheckedChange={if(it)privacyDetails=true else acknowledged=false},enabled=!busy)
                                TextButton(enabled=!busy,onClick={focus.clearFocus();privacyDetails=true},modifier=Modifier.weight(1f),contentPadding=PaddingValues(0.dp)){Text("Account privacy · "+if(acknowledged)"Accepted" else "Read and accept",style=AddisType.caption)}
                            }
                        }
                        Button(enabled=!busy&&!restoreSession&&IdentityRegistrationPolicy.validPassword(password,confirmation)&&(mode!="create"||acknowledged),onClick={action(if(mode=="create")"Creating your account…" else "Saving your password…"){
                            val profile=if(mode=="create")org.json.JSONObject().put("first_name",IdentityRegistrationPolicy.cleanName(firstName)).put("last_name",IdentityRegistrationPolicy.cleanName(lastName)).put("full_name",IdentityRegistrationPolicy.cleanName(firstName)+" "+IdentityRegistrationPolicy.cleanName(lastName)).put("username",username).put("contact_phone_unverified",IdentityRegistrationPolicy.normalizedPhone(phone).orEmpty()).put("marketing_opt_in",marketing).put("account_notice_version","2026-12-11") else null
                            val reply=EmailAccountApi.finishVerifiedPassword(context,verified!!,password,profile)
                            if(reply.status==200){password="";confirmation="";clearChallenge();onViewerChanged();onAuthenticated()}
                            else{messageError=true;restoreSession=reply.body.optString("code")=="session_pending";if(reply.body.optString("code")=="verify_again")retryVerification();message=reply.body.optString("error").ifBlank{"Account setup unavailable. Try again."}}
                        }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text(if(mode=="create")"Create account" else "Set new password")}
                    }
                    if(message.isNotBlank()&&(messageError||!keyboardOpen))Surface(shape=RoundedCornerShape(10.dp),color=if(messageError)Color(0xFF3A2027) else Color(0xFF252933),modifier=Modifier.fillMaxWidth()){
                        Text(message,style=AddisType.caption,color=if(messageError)Color(0xFFFFB2B6) else Color(0xFFF0F1F4),modifier=Modifier.padding(6.dp).semantics{liveRegion=LiveRegionMode.Polite})
                    }
                    if(!keyboardOpen)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                        if(verified!=null&&!restoreSession)TextButton(enabled=!busy,onClick={retryVerification();message="Request a new code to verify again.";messageError=false}){Text("Verify again",style=AddisType.caption)}
                        TextButton(enabled=!busy,onClick={clearChallenge();password="";confirmation="";message=""}){Text("Change email",style=AddisType.caption)}
                    }
                }
                if(restoreSession)Button(enabled=!busy&&!checking,onClick={action("Restoring your session…"){
                    if(EmailAccountApi.renew(context)){restoreSession=false;onViewerChanged();onAuthenticated()}else{messageError=true;val state=EmailAccountApi.accessState(context);if(state=="guest"){restoreSession=false;mode="signin";clearChallenge();password="";confirmation="";message="Your session expired. Sign in with your password."}else message="Could not restore session. Check your connection and try again."}
                }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=controlShape,colors=primaryColors){Text("Restore sign-in")}
                if(!keyboardOpen&&challenge==null)TextButton(enabled=!busy,onClick={password="";clearChallenge();onGuest()},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(studio)"Back to AddisReel" else "Continue as guest",color=AddisColors.textPrimary)}
            }
            if(message.isNotBlank()&&challenge==null)Text(message,style=AddisType.caption,color=if(messageError)Color(0xFFFF9CA2) else AddisColors.textSecondary,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
        }
    }
}

/** Dense, persistent labels and a 48dp touch target without Material's floating-label overhead. */
@Composable private fun CompactAccountField(value:String,onChange:(String)->Unit,label:String,modifier:Modifier,enabled:Boolean,keyboardOptions:KeyboardOptions=KeyboardOptions.Default){
    var focused by remember{mutableStateOf(false)}
    val shape=RoundedCornerShape(12.dp)
    BasicTextField(value=value,onValueChange=onChange,enabled=enabled,singleLine=true,keyboardOptions=keyboardOptions,
        textStyle=AddisType.action.copy(fontSize=14.sp,lineHeight=18.sp,color=AddisColors.textPrimary),cursorBrush=SolidColor(Color(0xFFFF343B)),
        modifier=modifier.onFocusChanged{focused=it.isFocused}.semantics{contentDescription=label},
        decorationBox={inner->
            Column(Modifier.fillMaxWidth().heightIn(min=48.dp).background(Color(0xFF171922),shape).border(1.dp,if(focused)OriginBrightRed else AddisColors.border,shape).padding(horizontal=10.dp,vertical=5.dp),verticalArrangement=Arrangement.Center){
                Text(label,fontSize=11.sp,lineHeight=14.sp,color=if(focused)OriginCinemaAccent else AddisColors.textSecondary)
                Box(Modifier.fillMaxWidth()){inner()}
            }
        })
}


// Compose 1.7 autofill uses nodes. Keep values in memory and unregister off-screen fields.
private fun Modifier.accountFill(type:AutofillType,enabled:Boolean,fill:(String)->Unit):Modifier=composed {
    val service=LocalAutofill.current
    val tree=LocalAutofillTree.current
    val latest by rememberUpdatedState(fill)
    val allowed by rememberUpdatedState(enabled)
    val node=remember(type){AutofillNode(autofillTypes=listOf(type),onFill={if(allowed)latest(it)})}
    DisposableEffect(tree,node){
        tree+=node
        onDispose{tree.children.remove(node.id)}
    }
    this.onGloballyPositioned{node.boundingBox=it.boundsInWindow()}.onFocusChanged{
        if(it.isFocused && enabled && node.boundingBox!=null)service?.requestAutofillForNode(node)
        else service?.cancelAutofillForNode(node)
    }
}
