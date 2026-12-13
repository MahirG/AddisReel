package et.addisreel.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private val CreatorCrimson=Color(0xFFC91D2B)
private val creatorSteps=listOf("Welcome","Creator type","Identity","Verification","Review")
private suspend fun creatorStatus(context:android.content.Context):JSONObject=withContext(Dispatchers.IO){
    if(!EmailAccountApi.renew(context))throw IllegalStateException("Sign in again")
    val auth=ViewerAccountApi.authorization(context)?:throw IllegalStateException("Sign in again")
    val conn=URL("https://addisreel-catalog.eddieaman475.workers.dev/v1/viewer/creator").openConnection() as HttpURLConnection
    try{
        conn.instanceFollowRedirects=false;conn.connectTimeout=8000;conn.readTimeout=10000
        conn.setRequestProperty("Authorization",auth);conn.setRequestProperty("Accept","application/json")
        if(conn.responseCode!=200)throw IllegalStateException("Creator service unavailable")
        JSONObject(conn.inputStream.bufferedReader().use{it.readText()})
    }finally{conn.disconnect()}
}

@Composable internal fun CreatorGateway(onClose:()->Unit,onOwnerSignedIn:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val palette=AddisColors.current
    val focus=LocalFocusManager.current
    val reduced=AddisMotion.isReduced()
    var loginRevision by remember{mutableIntStateOf(0)}
    val session=remember(loginRevision){runCatching{ViewerAccountApi.emailSession(context)}.getOrNull()}
    var step by remember{mutableIntStateOf(0)}
    var status by remember{mutableStateOf(if(session==null)"guest" else "loading")}
    var name by remember{mutableStateOf("")}
    var display by remember{mutableStateOf("")}
    var phone by remember{mutableStateOf("+251")}
    var city by remember{mutableStateOf("")}
    var kind by remember{mutableStateOf("")}
    var docType by remember{mutableStateOf("national_id")}
    var last4 by remember{mutableStateOf("")}
    var portfolio by remember{mutableStateOf("")}
    var adult by remember{mutableStateOf(false)}
    var rights by remember{mutableStateOf(false)}
    var consent by remember{mutableStateOf(false)}
    var password by remember{mutableStateOf("")}
    var notice by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var refresh by remember{mutableIntStateOf(0)}
    var approved by remember{mutableStateOf(false)}
    var studioOpen by remember{mutableStateOf(false)}
    var confirmExit by remember{mutableStateOf(false)}
    val phoneValid=Regex("\\+[1-9][0-9]{7,14}").matches(phone.trim())
    val portfolioValid=portfolio.isBlank()||runCatching{val u=java.net.URI(portfolio.trim());u.scheme=="https"&&!u.host.isNullOrBlank()&&u.userInfo==null}.getOrDefault(false)
    val identityValid=name.trim().length>=2&&display.trim().length>=2&&phoneValid&&city.trim().length>=2&&portfolioValid
    val rightsValid=last4.length==4&&adult&&rights
    val valid=when(step){0->true;1->kind in listOf("filmmaker","studio");2->identityValid;3->rightsValid;else->identityValid&&rightsValid&&kind in listOf("filmmaker","studio")&&consent&&password.isNotBlank()}
    fun back(){if(busy)return;focus.clearFocus();notice="";if(status=="not_applied"&&step>0){password="";step--}else onClose()}
    fun close(){if(busy)return;if(status=="not_applied"&&(step>0||name.isNotBlank()))confirmExit=true else onClose()}
    if(studioOpen){CreatorPlatinum(onClose=onClose);return}
    if(session==null){
        Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false,securePolicy=SecureFlagPolicy.SecureOff,decorFitsSystemWindows=false)){
            val typing=WindowInsets.ime.getBottom(LocalDensity.current)>0
            Surface(Modifier.fillMaxSize(),color=palette.background){
                Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState())){
                    if(!typing)StudioBanner("Creator Studio","ADDISREEL   /   FILMMAKERS",0,onClose)
                    AccountSignature(false,{if(it)onOwnerSignedIn()},{loginRevision++},onClose,
                        onAuthenticated={loginRevision++},keyboardOpen=typing,studio=true)
                }
            }
        }
        return
    }
    val owner=androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(owner){
        val watcher=androidx.lifecycle.LifecycleEventObserver{_,event->
            if(event==androidx.lifecycle.Lifecycle.Event.ON_RESUME && status in listOf("pending","needs_info","rejected") && !busy)refresh++
        }
        owner.lifecycle.addObserver(watcher)
        onDispose{owner.lifecycle.removeObserver(watcher)}
    }
    LaunchedEffect(session,refresh){
        if(session!=null){
            status="loading";notice=""
            try{val result=creatorStatus(context);status=result.optString("status","unavailable");approved=result.optBoolean("verified");studioOpen=status=="verified"&&approved}
            catch(e:CancellationException){throw e}catch(_:Exception){status="unavailable";notice="Unable to check your creator status. Please try again."}
        }
    }
    Dialog(onDismissRequest={back()},properties=DialogProperties(usePlatformDefaultWidth=false,securePolicy=SecureFlagPolicy.SecureOff,decorFitsSystemWindows=false)){
        Surface(Modifier.fillMaxSize(),color=palette.background){
            // Own the dialog's system/IME insets instead of letting the window hide its action rail.
            val keyboardOpen=WindowInsets.ime.getBottom(LocalDensity.current)>0
            Column(Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal=14.dp)){
                Row(Modifier.fillMaxWidth().heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick={back()},enabled=!busy){Icon(Icons.Outlined.ArrowBack,"Back",tint=palette.textPrimary)}
                    Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
                        Text("ADDISREEL STUDIO",style=AddisType.metadata,color=palette.textPrimary)
                        Text("Creator access",style=AddisType.caption,color=palette.textMuted)
                    }
                    IconButton(onClick={close()},enabled=!busy){Icon(Icons.Outlined.Close,"Close",tint=palette.textPrimary)}
                }
                if(status=="not_applied"){
                    Row(Modifier.fillMaxWidth().padding(top=8.dp),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                        creatorSteps.forEachIndexed{i,_->Box(Modifier.weight(1f).height(3.dp).background(if(i<=step)CreatorCrimson else palette.border.copy(alpha=.22f),CircleShape))}
                    }
                    Row(Modifier.fillMaxWidth().padding(top=8.dp),verticalAlignment=Alignment.CenterVertically){
                        Text(creatorSteps[step],style=AddisType.action,color=palette.textPrimary)
                        Spacer(Modifier.weight(1f))
                        Text("0${step+1} / 05",style=AddisType.metadata,color=palette.textMuted)
                    }
                }
                Crossfade(targetState=if(status=="not_applied")"step-$step" else status,modifier=Modifier.weight(1f).fillMaxWidth(),animationSpec=tween(AddisMotion.duration(180,reduced)),label="creator-step"){screen->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top=18.dp,bottom=16.dp),verticalArrangement=Arrangement.spacedBy(13.dp)){
                        when(screen){
                            "loading"->{Spacer(Modifier.height(32.dp));Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){Box(Modifier.size(82.dp),contentAlignment=Alignment.Center){CircularProgressIndicator(Modifier.fillMaxSize(),color=CreatorCrimson,strokeWidth=2.dp);OriginRibbon(Modifier.size(48.dp),1f)}};CreatorHeading("Opening Creator Studio","Checking your secure account…")}
                            "unavailable"->{CreatorStatusArt(Icons.Outlined.CloudOff,palette.warning);CreatorHeading("Connection interrupted","We couldn't check your creator status. Your application remains private.")}
                            "step-0"->{StudioBanner("Become a creator","01   /   CREATOR ACCESS",1);Text("Apply once. After admin approval you can upload films and episodes from this account.",style=AddisType.description,color=palette.textSecondary)
                                CreatorBenefit(Icons.Outlined.Movie,"Manage productions","Create and organize your episodes")
                                CreatorBenefit(Icons.Outlined.CloudUpload,"Upload with confidence","Track private uploads and encoding")
                                CreatorBenefit(Icons.Outlined.DateRange,"Plan your premiere","Request a release after approval")
                                CreatorNotice(Icons.Outlined.VerifiedUser,"Verified creators only","Identity and production authority are reviewed before workspace access.")
                            }
                            "step-1"->{CreatorHeading("How do you create?","Choose the account type that represents your work.")
                                CreatorChoice(Icons.Outlined.Movie,"Independent filmmaker","Create and submit your original stories.",kind=="filmmaker",!busy){kind="filmmaker"}
                                CreatorChoice(Icons.Outlined.Business,"Production studio","Represent a professional production organization.",kind=="studio",!busy){kind="studio"}
                                CreatorNotice(Icons.Outlined.Info,"A professional workspace","Both account types receive the same review and secure publishing tools.")
                            }
                            "step-2"->{CreatorHeading("Your creator identity","Use the legal details that match your identity document.")
                                CreatorNotice(Icons.Outlined.VerifiedUser,"Verified account",session?.email.orEmpty())
                                CreatorField("Full legal name",name,{name=it},140,Icons.Outlined.Person,error=name.isNotEmpty()&&name.trim().length<2)
                                CreatorField("Creator / studio name",display,{display=it},100,Icons.Outlined.Movie,error=display.isNotEmpty()&&display.trim().length<2)
                                CreatorField("Phone with country code",phone,{phone=it},16,Icons.Outlined.Phone,KeyboardType.Phone,error=phone.length>4&&!phoneValid)
                                CreatorField("City / region",city,{city=it},100,Icons.Outlined.LocationOn,error=city.isNotEmpty()&&city.trim().length<2)
                                CreatorField("Portfolio URL (optional)",portfolio,{portfolio=it},500,Icons.Outlined.Link,KeyboardType.Uri,error=!portfolioValid)
                                Text("Portfolio links must use HTTPS.",style=AddisType.caption,color=palette.textMuted)
                            }
                            "step-3"->{CreatorHeading("Verify & protect","Choose your identity document and confirm your eligibility.")
                                CreatorChoice(Icons.Outlined.Badge,"National ID / Fayda","Government identity reference",docType=="national_id",!busy){docType="national_id"}
                                CreatorChoice(Icons.Outlined.Book,"Passport","International travel document",docType=="passport",!busy){docType="passport"}
                                CreatorChoice(Icons.Outlined.CreditCard,"Other government ID","Official identity document",docType=="other_id",!busy){docType="other_id"}
                                CreatorField("Final four ID characters",last4,{last4=it.filter{c->c in 'a'..'z'||c in 'A'..'Z'||c in '0'..'9'}},4,Icons.Outlined.Lock,masked=true)
                                Text("Do not enter your full ID number. Original documents are checked privately by a reviewer.",style=AddisType.caption,color=palette.textMuted)
                                CreatorCheck("I am at least 18 years old.",adult,{adult=it},!busy)
                                CreatorCheck("I own or am authorized to represent the production rights of my submissions.",rights,{rights=it},!busy)
                                CreatorNotice(Icons.Outlined.Shield,"Rights are title-specific","Identity approval does not grant distribution rights or permission to publish.")
                            }
                            "step-4"->{CreatorHeading("Review your application","Confirm your details before sending them for verification.")
                                Surface(color=palette.surface,shape=RoundedCornerShape(20.dp),border=BorderStroke(1.dp,palette.border.copy(alpha=.2f))){
                                    Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                                        Row(verticalAlignment=Alignment.CenterVertically){Text("Creator details",style=AddisType.subtitle,color=palette.textPrimary,modifier=Modifier.weight(1f));TextButton(onClick={password="";step=2},enabled=!busy){Text("Edit")}}
                                        CreatorSummary("Account type",if(kind=="studio")"Production studio" else "Independent filmmaker")
                                        CreatorSummary("Legal name",name);CreatorSummary("Creator name",display);CreatorSummary("Email",session?.email.orEmpty());CreatorSummary("Phone",phone);CreatorSummary("Region",city)
                                        if(portfolio.isNotBlank())CreatorSummary("Portfolio",portfolio)
                                        HorizontalDivider(color=palette.border.copy(alpha=.2f))
                                        Row(verticalAlignment=Alignment.CenterVertically){CreatorSummary("Identity reference",when(docType){"national_id"->"National ID / Fayda";"passport"->"Passport";else->"Government ID"}+" · •••• "+last4,Modifier.weight(1f));TextButton(onClick={password="";step=3},enabled=!busy){Text("Edit")}}
                                    }
                                }
                                CreatorCheck("I consent to private storage and review of my application information.",consent,{consent=it},!busy)
                                CreatorField("Current AddisReel password",password,{password=it},256,Icons.Outlined.Lock,KeyboardType.Password,masked=true,enabled=!busy)
                                Text("Your password is verified by the authentication provider and is not stored with the application.",style=AddisType.caption,color=palette.textMuted)
                            }
                            else->{
                                val verified=screen=="verified"&&approved
                                CreatorStatusArt(when(screen){"pending"->Icons.Outlined.HourglassEmpty;"needs_info"->Icons.Outlined.Info;"rejected"->Icons.Outlined.Cancel;else->Icons.Outlined.VerifiedUser},if(verified)palette.success else if(screen=="rejected")palette.error else palette.warning)
                                CreatorHeading(when(screen){"pending"->"Application received.";"needs_info"->"More information required";"rejected"->"Application not approved";"verified"->if(verified)"You're verified." else "Verification incomplete";else->"Review status unavailable"},when(screen){"pending"->"Your identity and production authority are awaiting a private review.";"needs_info"->"A reviewer requires additional details. Do not send identity documents through public comments.";"rejected"->"Your application was not approved. Contact support for clarification.";"verified"->"Creator verification and title-specific publication rights are separate.";else->"Refresh to check the latest status."})
                                if(screen=="pending"){
                                    CreatorBenefit(Icons.Outlined.CheckCircle,"Application submitted","Received successfully")
                                    CreatorBenefit(Icons.Outlined.HourglassEmpty,"Identity review","Awaiting a reviewer")
                                    CreatorBenefit(Icons.Outlined.Lock,"Studio access","Unlocks after verification")
                                }
                            }
                        }
                        if(notice.isNotBlank())CreatorNotice(Icons.Outlined.Info,"Please check",notice)
                    }
                }
                HorizontalDivider(color=palette.border.copy(alpha=.18f))
                // Reserve the action rail outside the scrolling form; lift it well above
                // system navigation and the viewer dock, with less extra space while typing.
                Column(Modifier.fillMaxWidth().padding(top=10.dp,bottom=if(keyboardOpen)8.dp else 8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    when(status){
                        "not_applied"->{
                            CreatorPrimary(if(step==0)"Start application" else if(step==4)"Submit for verification" else "Continue",valid&&!busy,busy){
                                focus.clearFocus();notice=""
                                if(step<4)step++ else{
                                    busy=true;val secret=password;password=""
                                    val payload=JSONObject().put("kind",kind).put("legalName",name.trim()).put("displayName",display.trim()).put("phone",phone.trim()).put("region",city.trim()).put("portfolioUrl",portfolio.trim()).put("documentType",docType).put("documentLast4",last4).put("adult",adult).put("rights",rights).put("consent",consent)
                                    scope.launch{
                                        try{
                                            val result=EmailAccountApi.creatorApplication(context,secret,payload)
                                            if(result.status in 200..299){status=result.body.optString("status","pending");approved=result.body.optBoolean("verified");last4="";name="";display="";phone="";city="";portfolio=""}
                                            else notice=result.body.optString("error","Application could not be submitted. Try again.")
                                        }catch(e:CancellationException){throw e}catch(_:Exception){notice="Connection interrupted. Refresh status before submitting again."}finally{busy=false}
                                    }
                                }
                            }
                            TextButton(onClick={if(step==0)close() else if(step==4){password="";refresh++}else back()},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=40.dp)){Text(if(step==0)"Maybe later" else if(step==4)"Check existing application" else "Back",color=palette.textSecondary)}
                        }
                        "loading"->Text("Securing your session",style=AddisType.caption,color=palette.textMuted,modifier=Modifier.fillMaxWidth(),textAlign=TextAlign.Center)
                        else->{CreatorPrimary(if(status=="verified"&&approved)"Open Creator Studio" else "Refresh status",!busy,false){if(status=="verified"&&approved)studioOpen=true else refresh++}
                            if(status=="verified"&&approved)TextButton(onClick={refresh++},modifier=Modifier.fillMaxWidth()){Text("Refresh application status",color=palette.textSecondary)}}
                    }
                }
            }
        }
        if(confirmExit)AlertDialog(onDismissRequest={confirmExit=false},title={Text("Leave your application?")},text={Text("Unsubmitted information is not saved. You can start again later.")},confirmButton={TextButton(onClick={confirmExit=false;password="";onClose()}){Text("Leave")}},dismissButton={TextButton(onClick={confirmExit=false}){Text("Continue application")}})
    }
}
@Composable private fun CreatorHeading(title:String,subtitle:String){
    val p=AddisColors.current
    Column(verticalArrangement=Arrangement.spacedBy(5.dp)){
        Text(title,style=AddisType.headline,color=p.textPrimary)
        Text(subtitle,style=AddisType.description,color=p.textSecondary)
    }
}
@Composable private fun CreatorHero(){
    Box(Modifier.fillMaxWidth().height(160.dp).background(Brush.linearGradient(listOf(Color(0xFF15171C),Color(0xFF231A21),Color(0xFF501925))),RoundedCornerShape(24.dp)),contentAlignment=Alignment.Center){
        Canvas(Modifier.matchParentSize()){
            val w=size.width;val h=size.height
            for(i in 1..4)drawCircle(Color.White.copy(alpha=.05f),radius=w*(.18f+i*.09f),center=androidx.compose.ui.geometry.Offset(w*.78f,h*.5f),style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
        Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){
            OriginRibbon(Modifier.size(70.dp),1f)
            Text("CREATOR STUDIO",style=AddisType.metadata,color=Color(0xFFF6F2EA))
        }
    }
}
@Composable private fun CreatorGlyph(icon:ImageVector,tint:Color=CreatorCrimson){
    val p=AddisColors.current
    val visible=if(tint==CreatorCrimson&&p.isDark)Color(0xFFFF8790)else tint
    Box(Modifier.size(42.dp).background(visible.copy(alpha=.11f),RoundedCornerShape(13.dp)),contentAlignment=Alignment.Center){Icon(icon,null,tint=visible,modifier=Modifier.size(23.dp))}
}
@Composable private fun CreatorBenefit(icon:ImageVector,title:String,detail:String){
    val p=AddisColors.current
    Row(Modifier.fillMaxWidth().padding(vertical=3.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        CreatorGlyph(icon)
        Column(Modifier.weight(1f)){Text(title,style=AddisType.action,color=p.textPrimary);Text(detail,style=AddisType.caption,color=p.textMuted)}
    }
}
@Composable private fun CreatorNotice(icon:ImageVector,title:String,detail:String){
    val p=AddisColors.current
    Surface(shape=RoundedCornerShape(16.dp),color=p.surface,border=BorderStroke(1.dp,p.border.copy(alpha=.18f))){
        Row(Modifier.fillMaxWidth().padding(12.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.Top){
            Icon(icon,null,tint=p.info,modifier=Modifier.size(21.dp))
            Column(Modifier.weight(1f)){Text(title,style=AddisType.action,color=p.textPrimary);Text(detail,style=AddisType.caption,color=p.textSecondary)}
        }
    }
}
@Composable private fun CreatorChoice(icon:ImageVector,title:String,detail:String,selected:Boolean,enabled:Boolean,onClick:()->Unit){
    val p=AddisColors.current
    val highlight=if(p.isDark)Color(0xFFFF8790)else CreatorCrimson
    Surface(shape=RoundedCornerShape(18.dp),color=if(selected)p.elevated else p.surface,border=BorderStroke(if(selected)1.5.dp else 1.dp,if(selected)highlight else p.border.copy(alpha=.18f))){
        Row(Modifier.fillMaxWidth().selectable(selected=selected,enabled=enabled,role=Role.RadioButton,onClick=onClick).padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            CreatorGlyph(icon)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){Text(title,style=AddisType.action,color=p.textPrimary);Text(detail,style=AddisType.caption,color=p.textMuted)}
            RadioButton(selected,onClick=null,enabled=enabled,colors=RadioButtonDefaults.colors(selectedColor=highlight,unselectedColor=p.textMuted))
        }
    }
}
@Composable private fun CreatorField(label:String,value:String,onChange:(String)->Unit,max:Int,icon:ImageVector,keyboard:KeyboardType=KeyboardType.Text,error:Boolean=false,masked:Boolean=false,enabled:Boolean=true){
    val p=AddisColors.current
    val highlight=if(p.isDark)Color(0xFFFF8790)else CreatorCrimson
    OutlinedTextField(value,{if(it.length<=max)onChange(it)},label={Text(label)},leadingIcon={Icon(icon,null,modifier=Modifier.size(20.dp),tint=p.textMuted)},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=keyboard),visualTransformation=if(masked)PasswordVisualTransformation()else androidx.compose.ui.text.input.VisualTransformation.None,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp),isError=error,enabled=enabled,textStyle=AddisType.description,colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=highlight,focusedLabelColor=highlight,unfocusedBorderColor=p.border.copy(alpha=.46f),focusedContainerColor=p.surface,unfocusedContainerColor=p.surface,focusedTextColor=p.textPrimary,unfocusedTextColor=p.textPrimary))
}
@Composable private fun CreatorCheck(label:String,checked:Boolean,onChange:(Boolean)->Unit,enabled:Boolean){
    val p=AddisColors.current
    val highlight=if(p.isDark)Color(0xFFFF8790)else CreatorCrimson
    Surface(shape=RoundedCornerShape(15.dp),color=p.surface,border=BorderStroke(1.dp,if(checked)highlight else p.border.copy(alpha=.18f))){
        Row(Modifier.fillMaxWidth().toggleable(value=checked,enabled=enabled,role=Role.Checkbox,onValueChange=onChange).padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){Checkbox(checked,onCheckedChange=null,enabled=enabled,colors=CheckboxDefaults.colors(checkedColor=highlight));Text(label,style=AddisType.description,color=p.textPrimary,modifier=Modifier.weight(1f))}
    }
}
@Composable private fun CreatorSummary(label:String,value:String,modifier:Modifier=Modifier){
    val p=AddisColors.current
    Column(modifier,verticalArrangement=Arrangement.spacedBy(2.dp)){Text(label,style=AddisType.caption,color=p.textMuted);Text(value,style=AddisType.description,color=p.textPrimary)}
}
@Composable private fun CreatorStatusArt(icon:ImageVector,tint:Color){
    Box(Modifier.fillMaxWidth().padding(vertical=12.dp),contentAlignment=Alignment.Center){Box(Modifier.size(86.dp).background(tint.copy(alpha=.12f),CircleShape),contentAlignment=Alignment.Center){Icon(icon,null,tint=tint,modifier=Modifier.size(42.dp))}}
}
@Composable private fun CreatorPrimary(label:String,enabled:Boolean,busy:Boolean,onClick:()->Unit){
    Button(onClick=onClick,enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),shape=RoundedCornerShape(15.dp),colors=ButtonDefaults.buttonColors(containerColor=CreatorCrimson,contentColor=Color.White)){
        if(busy){CircularProgressIndicator(Modifier.size(19.dp),strokeWidth=2.dp,color=Color.White);Spacer(Modifier.width(10.dp));Text("Submitting…",style=AddisType.action)}
        else{Text(label,style=AddisType.action);Spacer(Modifier.width(8.dp));Icon(Icons.Outlined.ArrowForward,null,modifier=Modifier.size(18.dp))}
    }
}
