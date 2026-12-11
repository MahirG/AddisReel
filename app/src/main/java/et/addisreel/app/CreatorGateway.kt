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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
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
@Composable internal fun CreatorGateway(onClose:()->Unit,onSignIn:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val palette=AddisColors.current
    val session=remember{runCatching{ViewerAccountApi.emailSession(context)}.getOrNull()}
    var step by remember{mutableIntStateOf(0)}
    var status by remember{mutableStateOf(if(session==null)"guest" else "loading")}
    var name by remember{mutableStateOf("")}
    var display by remember{mutableStateOf("")}
    var phone by remember{mutableStateOf("+251")}
    var city by remember{mutableStateOf("")}
    var kind by remember{mutableStateOf("filmmaker")}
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
    if(studioOpen){CreatorPlatinum(onClose={studioOpen=false;refresh++});return}
    LaunchedEffect(session,refresh){
        if(session!=null){
            status="loading";notice=""
            try{val result=creatorStatus(context);status=result.optString("status","unavailable");approved=result.optBoolean("verified")}
            catch(e:CancellationException){throw e}catch(_:Exception){status="unavailable";notice="Unable to check your creator status. Please try again."}
        }
    }
    Dialog(onDismissRequest={if(!busy)onClose()},properties=DialogProperties(usePlatformDefaultWidth=false,securePolicy=SecureFlagPolicy.SecureOn)){
        Surface(Modifier.fillMaxSize(),color=palette.background){
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal=22.dp)){
                Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick={if(!busy){if(status=="not_applied"&&step>0)step-- else onClose()}}){Icon(Icons.Outlined.ArrowBack,"Back")}
                    Text("Creator Studio",style=AddisType.subtitle,modifier=Modifier.weight(1f),color=palette.textPrimary)
                    IconButton(onClick={if(!busy)onClose()}){Icon(Icons.Outlined.Close,"Close")}
                }
                if(status=="not_applied"){
                    LinearProgressIndicator(progress=(step+1)/4f,modifier=Modifier.fillMaxWidth().height(3.dp),color=androidx.compose.ui.graphics.Color(0xFFC91D2B),trackColor=palette.surface)
                    Text("STEP "+(step+1)+" OF 4",style=AddisType.metadata,color=palette.textMuted,modifier=Modifier.padding(top=12.dp))
                }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    when(status){
                        "guest"->{Text("Your stories belong on screen.",style=AddisType.headline);Text("Sign in or create your free AddisReel account before applying to become a creator.",color=palette.textSecondary);Button(onClick=onSignIn,modifier=Modifier.fillMaxWidth()){Text("Sign in / create account")}}
                        "loading"->{CircularProgressIndicator();Text("Checking creator access…",color=palette.textMuted)}
                        "unavailable"->{Text("Creator service unavailable",style=AddisType.headline);Button(onClick={refresh++}){Text("Try again")}}
                        "not_applied"->when(step){
                            0->{OriginRibbon(Modifier.size(70.dp),1f);Text("Create. Inspire. Premiere.",style=AddisType.headline);Text("Join AddisReel as an independent filmmaker or production studio. Your identity and production authority must be reviewed before publishing.",color=palette.textSecondary);Text("Private application · Verified email · Manual review",style=AddisType.metadata,color=palette.textMuted)}
                            1->{Text("Your creator identity",style=AddisType.headline);Text("Account email: "+session?.email.orEmpty(),style=AddisType.caption,color=palette.textMuted)
                                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(selected=kind=="filmmaker",onClick={kind="filmmaker"},label={Text("Filmmaker")});FilterChip(selected=kind=="studio",onClick={kind="studio"},label={Text("Studio")})}
                                CreatorField("Full legal name (as on ID)",name,{name=it},140)
                                CreatorField("Creator / studio display name",display,{display=it},100)
                                CreatorField("Phone with country code",phone,{phone=it},16,KeyboardType.Phone)
                                CreatorField("City / region",city,{city=it},100)
                                CreatorField("Portfolio HTTPS link (optional)",portfolio,{portfolio=it},500,KeyboardType.Uri)
                            }
                            2->{Text("Identity & authority",style=AddisType.headline);Text("We only request a document reference here. Original identity and production authority must be checked through a private review. Do not enter a full ID number.",color=palette.textSecondary)
                                listOf("national_id" to "National ID / Fayda","passport" to "Passport","other_id" to "Other government ID").forEach{(key,label)->Row(verticalAlignment=Alignment.CenterVertically){RadioButton(selected=docType==key,onClick={docType=key});Text(label)}}
                                CreatorField("Final 4 characters of ID",last4,{last4=it.filter{c->c in 'a'..'z'||c in 'A'..'Z'||c in '0'..'9'}},4)
                                CreatorCheck("I am at least 18 years old.",adult,{adult=it})
                                CreatorCheck("I own or am authorized to represent the production rights for content I submit.",rights,{rights=it})
                                Text("A creator approval does not grant distribution rights. Each title requires its own rights clearance.",style=AddisType.caption,color=palette.textMuted)
                            }
                            else->{Text("Review & submit",style=AddisType.headline);Text(display,style=AddisType.subtitle);Text(name+" · "+city,color=palette.textSecondary);Text("Document ending "+last4,style=AddisType.caption,color=palette.textMuted)
                                CreatorCheck("I consent to private storage and review of these application details.",consent,{consent=it})
                                OutlinedTextField(password,{password=it},label={Text("Current AddisReel password")},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth(),enabled=!busy)
                                Text("Your password is verified by the existing authentication provider and is never stored with your application.",style=AddisType.caption,color=palette.textMuted)
                            }
                        }
                        else->{
                            Text(when(status){"pending"->"Application under review";"needs_info"->"More information required";"rejected"->"Application not approved";"verified"->if(approved)"Creator identity verified" else "Verification incomplete";else->"Review status unavailable"},style=AddisType.headline)
                            Text(when(status){"pending"->"Your application was received. A reviewer must confirm your identity and production authority.";"needs_info"->"A reviewer requires additional information. Do not send sensitive documents through comments.";"rejected"->"Your application has not been approved.";"verified"->"Your identity status has been reviewed. Title-specific rights clearance and creator-scoped publishing access are separate." ;else->"Refresh to check the latest status."},color=palette.textSecondary)
                            if(status=="verified"&&approved)Button(onClick={studioOpen=true},modifier=Modifier.fillMaxWidth()){Icon(Icons.Outlined.Movie,null);Spacer(Modifier.width(8.dp));Text("Open Creator Studio")}
                            OutlinedButton(onClick={refresh++},modifier=Modifier.fillMaxWidth()){Text("Refresh application status")}
                        }
                    }
                    if(notice.isNotBlank())Text(notice,color=palette.error,style=AddisType.description)
                }
                if(status=="not_applied"){
                    val valid=when(step){0->true;1->name.trim().length>=2&&display.trim().length>=2&&Regex("\\+[1-9][0-9]{7,14}").matches(phone.trim())&&city.trim().length>=2&&(portfolio.isBlank()||portfolio.startsWith("https://"));2->last4.length==4&&adult&&rights;else->consent&&password.isNotBlank()}
                    Button(enabled=valid&&!busy,onClick={
                        notice=""
                        if(step<3)step++ else{
                            busy=true
                            val secret=password;password=""
                            val payload=JSONObject().put("kind",kind).put("legalName",name.trim()).put("displayName",display.trim()).put("phone",phone.trim()).put("region",city.trim()).put("portfolioUrl",portfolio.trim()).put("documentType",docType).put("documentLast4",last4).put("adult",adult).put("rights",rights).put("consent",consent)
                            scope.launch{
                                try{
                                    val result=EmailAccountApi.creatorApplication(context,secret,payload)
                                    if(result.status in 200..299){status=result.body.optString("status","pending");approved=result.body.optBoolean("verified");last4="";name="";phone="";city="";portfolio=""}
                                    else notice=result.body.optString("error","Application could not be submitted. Try again.")
                                }catch(e:CancellationException){throw e}catch(_:Exception){notice="Connection interrupted. Refresh status before submitting again."}finally{busy=false}
                            }
                        }
                    },modifier=Modifier.fillMaxWidth().height(52.dp),shape=RoundedCornerShape(16.dp),colors=ButtonDefaults.buttonColors(containerColor=androidx.compose.ui.graphics.Color(0xFFC91D2B),contentColor=androidx.compose.ui.graphics.Color.White)){
                        if(busy)CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp,color=androidx.compose.ui.graphics.Color.White)else Text(if(step==3)"Submit for verification" else if(step==0)"Start creator application" else "Continue")
                    }
                    if(step==3&&!busy)TextButton(onClick={refresh++},modifier=Modifier.fillMaxWidth()){Text("Check existing application")}
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}
@Composable private fun CreatorField(label:String,value:String,onChange:(String)->Unit,max:Int,keyboard:KeyboardType=KeyboardType.Text){
    OutlinedTextField(value,{if(it.length<=max)onChange(it)},label={Text(label)},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=keyboard),modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp))
}
@Composable private fun CreatorCheck(label:String,checked:Boolean,onChange:(Boolean)->Unit){
    Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked,onChange);Text(label,style=AddisType.description,modifier=Modifier.weight(1f))}
}
