package et.addisreel.app

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.Locale

internal object EmailAccountApi {
    private val sessionMutex=Mutex()
    private const val origin="https://addisreel-catalog.eddieaman475.workers.dev/v1/viewer/supabase/"
    private const val provider="https://plouhhhdmxtpcacgvhhm.supabase.co"
    data class Reply(val status:Int,val body:JSONObject)
    private fun request(url:String,data:JSONObject?=null,auth:String?=null,apiKey:String?=null,session:String?=null,method:String=if(data==null)"GET" else "POST"):Reply{
        require(url.startsWith(origin)||url.startsWith(provider+"/auth/v1/"))
        val conn=URL(url).openConnection() as HttpURLConnection
        try{
            conn.instanceFollowRedirects=false;conn.connectTimeout=8000;conn.readTimeout=10000
            conn.setRequestProperty("Accept","application/json")
            auth?.let{conn.setRequestProperty("Authorization",it)}
            apiKey?.let{conn.setRequestProperty("apikey",it)}
            session?.let{conn.setRequestProperty("X-AddisReel-Session",it)}
            conn.requestMethod=method
            if(data!=null){conn.doOutput=true;conn.setRequestProperty("Content-Type","application/json")
                conn.outputStream.use{it.write(data.toString().toByteArray(Charsets.UTF_8))}
            }
            val status=conn.responseCode
            val stream=if(status in 200..299)conn.inputStream else conn.errorStream
            val raw=stream?.bufferedReader()?.use{reader->
                val output=StringBuilder();val buffer=CharArray(1024)
                while(true){val n=reader.read(buffer);if(n<0)break;if(output.length+n>32768)error("Invalid response");output.append(buffer,0,n)}
                output.toString()
            }.orEmpty()
            return Reply(status,runCatching{JSONObject(raw)}.getOrDefault(JSONObject()))
        }finally{conn.disconnect()}
    }
    private fun config():String?{
        val r=request(origin+"config")
        if(r.status!=200||r.body.optString("url")!=provider)return null
        return r.body.optString("publishableKey").takeIf{it.matches(Regex("sb_publishable_[A-Za-z0-9_-]+"))}
    }
    private fun unavailable()=Reply(503,JSONObject())
    private fun nowSeconds()=System.currentTimeMillis()/1000L
    private suspend fun exchange(c:Context,access:String,p:ViewerAccountApi.EmailSession):Reply{
        val exchanged=request(origin+"exchange",JSONObject(),auth="Bearer "+access,session=p.key)
        if(exchanged.status==200){
            val expiry=exchanged.body.optLong("expiresIn",0)
            val email=exchanged.body.optString("email")
            if(expiry<=0||email!=p.email||!ViewerAccountApi.installEmailSession(c,p.key))return unavailable()
            ViewerAccountApi.saveEmailSession(c,p.copy(expiresAt=nowSeconds()+expiry))
        }
        return exchanged
    }
    suspend fun renew(c:Context):Boolean=withContext(Dispatchers.IO){
        sessionMutex.withLock{
            val p=ViewerAccountApi.emailSession(c)?:return@withLock false
            if(p.expiresAt>nowSeconds()+180&&ViewerAccountApi.authorization(c)=="Bearer ar1."+p.key)return@withLock true
            val apiKey=config()?:return@withLock false
            val r=request(provider+"/auth/v1/token?grant_type=refresh_token",JSONObject().put("refresh_token",p.refresh),apiKey=apiKey)
            if(r.status!=200){
                if(r.status==400||r.status==401||r.status==403)ViewerAccountApi.clearEmailSession(c)
                return@withLock false
            }
            val refresh=r.body.optString("refresh_token")
            val access=r.body.optString("access_token")
            if(refresh.isBlank()||access.isBlank())return@withLock false
            // Persist rotation before network exchange, so an interrupted exchange is retryable.
            val next=p.copy(refresh=refresh,expiresAt=0)
            ViewerAccountApi.saveEmailSession(c,next)
            exchange(c,access,next).status==200
        }
    }
    suspend fun email(c:Context):String?=withContext(Dispatchers.IO){
        renew(c)
        val token=ViewerAccountApi.authorization(c)?:return@withContext null
        val r=request(origin+"me",auth=token)
        if(r.status==200&&r.body.optBoolean("authenticated"))ViewerAccountApi.emailSession(c)?.email?:"Verified viewer" else null
    }
    suspend fun logout(c:Context):Boolean=withContext(Dispatchers.IO){
        sessionMutex.withLock{
            ViewerAccountApi.logout(c) in 200..299
        }
    }
    private suspend fun finishSession(c:Context,address:String,r:Reply):Reply{
        val access=r.body.optString("access_token")
        val refresh=r.body.optString("refresh_token")
        if(access.isBlank()||refresh.isBlank())return unavailable()
        val previous=ViewerAccountApi.emailSession(c)
        val pending=ViewerAccountApi.EmailSession(refresh,previous?.key?.takeIf{previous.email==address}?:ViewerAccountApi.emailSessionCandidate(),address,0)
        ViewerAccountApi.saveEmailSession(c,pending)
        val result=exchange(c,access,pending)
        return if(result.status==200)result else Reply(503,JSONObject().put("error","Identity verified. Restore your session without requesting another code.").put("code","session_pending"))
    }
    suspend fun passwordSignIn(c:Context,email:String,password:String):Reply=withContext(Dispatchers.IO){
        val address=email.trim().lowercase(Locale.ROOT)
        if(OwnerSession.isOwnerEmail(address)||password.isBlank()||!address.contains("@"))return@withContext Reply(400,JSONObject())
        if(ViewerAccountApi.pending(c)!=null)return@withContext Reply(409,JSONObject().put("error","Finish backup-key recovery first."))
        val key=config()?:return@withContext unavailable()
        sessionMutex.withLock{
            val r=request(provider+"/auth/v1/token?grant_type=password",JSONObject().put("email",address).put("password",password),apiKey=key)
            if(r.status==200)finishSession(c,address,r)
            else Reply(r.status,JSONObject().put("error",when{
                r.status==429->"Too many attempts. Try later."
                r.status>=500->"Account service unavailable. Try again."
                else->"Unable to sign in. Check your credentials or use password recovery."
            }))
        }
    }
    suspend fun start(email:String,create:Boolean,firstName:String=""):Reply=withContext(Dispatchers.IO){
        val address=email.trim().lowercase(Locale.ROOT)
        if(OwnerSession.isOwnerEmail(address)||address.length>254||!address.contains("@"))return@withContext Reply(400,JSONObject())
        val apiKey=config()?:return@withContext unavailable()
        val payload=JSONObject().put("email",address).put("create_user",create)
        val name=firstName.trim().filterNot{it.isISOControl()}.take(60)
        if(create&&name.isNotBlank())payload.put("data",JSONObject().put("first_name",name))
        val r=request(provider+"/auth/v1/otp",payload,apiKey=apiKey)
        if(r.status in 200..299)Reply(202,JSONObject().put("challengeId",address))
        else Reply(if(r.status==429)429 else if(r.status in 400..499)400 else 503,JSONObject())
    }
    // Held only in composition memory; never persisted or logged.
    internal class VerifiedCode(val email:String, val access:String, val expiresAt:Long)
    internal class VerificationResult(val verified:VerifiedCode?=null,val message:String="",val recoveryRequired:Boolean=false)
    suspend fun verifyCode(c:Context,challenge:String,code:String):VerificationResult=withContext(Dispatchers.IO){
        if(ViewerAccountApi.pending(c)!=null)return@withContext VerificationResult(message=IdentityRegistrationPolicy.verificationMessage(409,""),recoveryRequired=true)
        if(!IdentityRegistrationPolicy.validOtp(code))return@withContext VerificationResult(message="Enter the complete code from your latest email.")
        val apiKey=config()?:return@withContext VerificationResult(message="Account service unavailable. Try again.")
        val r=request(provider+"/auth/v1/verify",JSONObject().put("email",challenge.trim().lowercase(Locale.ROOT)).put("token",code).put("type","email"),apiKey=apiKey)
        val access=r.body.optString("access_token")
        if(r.status!=200||access.isBlank())return@withContext VerificationResult(message=IdentityRegistrationPolicy.verificationMessage(if(r.status==200)503 else r.status,r.body.optString("error_code")))
        VerificationResult(verified=VerifiedCode(challenge,access,nowSeconds()+r.body.optLong("expires_in",300).coerceIn(30,3600)))
    }
    suspend fun finishVerifiedPassword(c:Context,verified:VerifiedCode,newPassword:String,profile:JSONObject?=null):Reply=withContext(Dispatchers.IO){
        if(ViewerAccountApi.pending(c)!=null)return@withContext Reply(409,JSONObject().put("error","Finish pending account recovery first."))
        if(!IdentityRegistrationPolicy.validPassword(newPassword,newPassword))return@withContext Reply(400,JSONObject().put("error","Choose a password of at least 8 characters."))
        if(verified.expiresAt<=nowSeconds())return@withContext Reply(401,JSONObject().put("error","Verification expired. Change email or request a new code."))
        val apiKey=config()?:return@withContext unavailable()
        sessionMutex.withLock{
            val payload=JSONObject().put("password",newPassword)
            if(profile!=null)payload.put("data",profile)
            val update=request(provider+"/auth/v1/user",payload,auth="Bearer "+verified.access,apiKey=apiKey,method="PUT")
            if(update.status !in 200..299)return@withLock Reply(update.status,JSONObject().put("error","Password could not be set. Check password requirements or request a fresh code."))
            val login=request(provider+"/auth/v1/token?grant_type=password",JSONObject().put("email",verified.email).put("password",newPassword),apiKey=apiKey)
            if(login.status!=200)return@withLock Reply(503,JSONObject().put("error","Password updated. Return to sign in with your new password."))
            finishSession(c,verified.email,login)
        }
    }
}
