package et.addisreel.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ViewerIdentityActions(val enabled:Boolean=false,val email:String?=null,val open:()->Unit={})
internal val LocalViewerIdentity=staticCompositionLocalOf{ViewerIdentityActions()}
private val IdentityRed=Color(0xFFFF343B)
private val IdentityWhite=Color(0xFFF6F4F8)

@Composable internal fun AddisIdentityHost(content:@Composable ()->Unit){
    if(!ViewerIdentityClient.configured){content();return}
    val context=LocalContext.current
    val store=remember(context){ViewerCredentialStore(context)}
    var session by remember{mutableStateOf<ViewerSession?>(null)}
    var restoring by remember{mutableStateOf(true)}
    var opened by remember{mutableStateOf(false)}
    var restoreFailed by remember{mutableStateOf(false)}
    var retry by remember{mutableIntStateOf(0)}
    LaunchedEffect(retry){
        restoring=true;restoreFailed=false
        try{
            val token=withContext(Dispatchers.IO){store.load()}
            if(token!=null){
                val verified=ViewerIdentityClient.refresh(token)
                withContext(Dispatchers.IO){store.save(verified.refreshToken)}
                session=verified
            }
        }catch(e:CancellationException){throw e}
        catch(e:ViewerAuthFailure){
            if(e.status==400||e.status==401||e.status==403){withContext(Dispatchers.IO){store.clear()};session=null}
            else restoreFailed=true
        }catch(e:Exception){restoreFailed=true}
        finally{restoring=false}
    }
    CompositionLocalProvider(LocalViewerIdentity provides ViewerIdentityActions(true,session?.email,{opened=true})){
        content()
        if(opened)ViewerIdentityDialog(session,restoring,restoreFailed,onRetry={retry++},
            onDismiss={opened=false},
            onVerified={verified->
                withContext(Dispatchers.IO){store.save(verified.refreshToken)}
                session=verified;restoreFailed=false;opened=false
            },
            onSignOut={
                val current=session
                if(current!=null){
                    // Refresh before revoking; an earlier access token may have expired.
                    val fresh=ViewerIdentityClient.refresh(current.refreshToken)
                    withContext(Dispatchers.IO){store.save(fresh.refreshToken)}
                    session=fresh
                    ViewerIdentityClient.signOut(fresh)
                }
                withContext(Dispatchers.IO){store.clear()}
                session=null;restoreFailed=false;opened=false
            })
    }
}

@Composable private fun ViewerIdentityDialog(session:ViewerSession?,restoring:Boolean,restoreFailed:Boolean,onRetry:()->Unit,
    onDismiss:()->Unit,onVerified:suspend(ViewerSession)->Unit,onSignOut:suspend()->Unit){
    val scope=rememberCoroutineScope()
    var create by remember{mutableStateOf(false)}
    var email by remember{mutableStateOf("")}
    var code by remember{mutableStateOf("")}
    var sent by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var cooldown by remember{mutableIntStateOf(0)}
    var error by remember{mutableStateOf<String?>(null)}
    LaunchedEffect(cooldown){if(cooldown>0){delay(1000);cooldown--}}
    fun launchRequest(action:suspend()->Unit){
        if(busy)return
        busy=true;error=null
        scope.launch{
            try{action()}
            catch(e:CancellationException){throw e}
            catch(e:ViewerAuthFailure){
                error=when(e.status){429->"Too many requests. Please try again later.";400,401,403->"Unable to verify. Check your email or code and try again.";else->"Service unavailable. Please try again."}
            }
            catch(e:Exception){error="Unable to connect or securely save your session. Please try again."}
            finally{busy=false}
        }
    }
    Dialog(onDismissRequest={if(!busy)onDismiss()},properties=DialogProperties(usePlatformDefaultWidth=false,dismissOnBackPress=!busy,dismissOnClickOutside=false)){
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF321321),Color(0xFF101318),Color(0xFF1C1938))))){
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(14.dp)){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
                    TextButton(onClick=onDismiss,enabled=!busy){Text("Close",color=IdentityWhite)}
                }
                Image(painterResource(R.drawable.ic_addisreel_mark),null,modifier=Modifier.size(86.dp))
                Text("AddisReel",fontSize=28.sp,fontWeight=FontWeight.Bold,color=IdentityWhite)
                Text("Every story. A new world.",color=Color(0xFFC5BDCD),style=AddisType.description)
                Spacer(Modifier.height(14.dp))
                when{
                    restoring->{CircularProgressIndicator(color=IdentityRed);Text("Checking your session",color=IdentityWhite)}
                    restoreFailed->{
                        Text("Could not restore your account",color=IdentityWhite,style=AddisType.subtitle)
                        Text("Your viewing collection is still available on this device.",color=Color(0xFFC5BDCD),textAlign=TextAlign.Center)
                        Button(onClick=onRetry){Text("Retry")}
                    }
                    session!=null->{
                        Text("Your account",style=AddisType.headline,color=IdentityWhite)
                        Text(session.email,color=IdentityWhite,textAlign=TextAlign.Center)
                        Text("Verified viewer account. Your library remains stored on this device.",color=Color(0xFFC5BDCD),textAlign=TextAlign.Center)
                        IdentityButton("Sign out",!busy){launchRequest{onSignOut()}}
                    }
                    else->{
                        Text(if(sent)"Check your email" else if(create)"Create your account" else "Welcome back",
                            style=AddisType.headline,color=IdentityWhite,textAlign=TextAlign.Center)
                        Text(if(sent)"Enter the six-digit code sent to "+email else "Secure access with a one-time email code.",
                            color=Color(0xFFC5BDCD),textAlign=TextAlign.Center)
                        if(sent){
                            IdentityField(code,{code=ViewerIdentityPolicy.codeInput(it)},"Verification code",KeyboardType.Number,!busy)
                            IdentityButton("Verify & continue",!busy&&ViewerIdentityPolicy.validCode(code)){
                                launchRequest{onVerified(ViewerIdentityClient.verify(email,code))}
                            }
                            TextButton(enabled=!busy&&cooldown==0,onClick={launchRequest{ViewerIdentityClient.send(email,create);cooldown=60}}){
                                Text(if(cooldown>0)"Resend in ${cooldown}s" else "Resend code",color=IdentityWhite)
                            }
                            TextButton(enabled=!busy,onClick={sent=false;code="";error=null}){Text("Change email",color=IdentityWhite)}
                        }else{
                            IdentityField(email,{email=it.take(254)},"Email address",KeyboardType.Email,!busy)
                            IdentityButton(if(create)"Create account" else "Send sign-in code",!busy&&ViewerIdentityPolicy.validEmail(email.trim())){
                                launchRequest{email=email.trim();ViewerIdentityClient.send(email,create);sent=true;cooldown=60}
                            }
                            TextButton(enabled=!busy,onClick={create=!create;error=null}){
                                Text(if(create)"Already have an account? Sign in" else "New to AddisReel? Create account",color=IdentityWhite)
                            }
                        }
                    }
                }
                if(busy)LinearProgressIndicator(modifier=Modifier.fillMaxWidth().height(2.dp),color=IdentityRed,trackColor=Color.White.copy(alpha=.15f))
                error?.let{Text(it,color=Color(0xFFFFB9BF),style=AddisType.caption,textAlign=TextAlign.Center)}
                TextButton(enabled=!busy,onClick=onDismiss){Text(if(session==null)"Continue as guest" else "Return to cinema",color=IdentityWhite)}
            }
        }
    }
}

@Composable private fun IdentityField(value:String,onChange:(String)->Unit,label:String,type:KeyboardType,enabled:Boolean){
    OutlinedTextField(value=value,onValueChange=onChange,label={Text(label)},singleLine=true,enabled=enabled,
        modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(15.dp),keyboardOptions=KeyboardOptions(keyboardType=type,imeAction=ImeAction.Done),
        colors=OutlinedTextFieldDefaults.colors(focusedTextColor=IdentityWhite,unfocusedTextColor=IdentityWhite,
            focusedBorderColor=IdentityRed,unfocusedBorderColor=Color(0xFF777280),focusedLabelColor=IdentityWhite,
            unfocusedLabelColor=Color(0xFFC5BDCD),cursorColor=IdentityRed))
}
@Composable private fun IdentityButton(label:String,enabled:Boolean,onClick:()->Unit){
    Button(onClick=onClick,enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=50.dp),shape=RoundedCornerShape(15.dp),
        colors=ButtonDefaults.buttonColors(containerColor=IdentityRed,contentColor=Color(0xFF101318),
            disabledContainerColor=Color(0xFF42353E),disabledContentColor=Color(0xFFBDB4BF))){Text(label,fontWeight=FontWeight.SemiBold)}
}
