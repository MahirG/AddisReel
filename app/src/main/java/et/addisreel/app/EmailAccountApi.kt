package et.addisreel.app

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

internal object EmailAccountApi {
    private const val origin="https://addisreel-catalog.eddieaman475.workers.dev/v1/viewer/supabase/"
    private const val provider="https://plouhhhdmxtpcacgvhhm.supabase.co"
    data class Reply(val status:Int,val body:JSONObject)
    private fun request(url:String,data:JSONObject?=null,auth:String?=null,apiKey:String?=null,session:String?=null):Reply{
        require(url.startsWith(origin)||url.startsWith(provider+"/auth/v1/"))
        val conn=URL(url).openConnection() as HttpURLConnection
        try{
            conn.instanceFollowRedirects=false;conn.connectTimeout=8000;conn.readTimeout=10000
            conn.setRequestProperty("Accept","application/json")
            auth?.let{conn.setRequestProperty("Authorization",it)}
            apiKey?.let{conn.setRequestProperty("apikey",it)}
            session?.let{conn.setRequestProperty("X-AddisReel-Session",it)}
            if(data!=null){
                conn.requestMethod="POST";conn.doOutput=true;conn.setRequestProperty("Content-Type","application/json")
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
    suspend fun email(c:Context):String?=withContext(Dispatchers.IO){
        val token=ViewerAccountApi.authorization(c)?:return@withContext null
        val r=request(origin+"me",auth=token)
        if(r.status==200&&r.body.optBoolean("authenticated"))"Verified viewer" else null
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
    suspend fun verify(c:Context,challenge:String,code:String):Reply=withContext(Dispatchers.IO){
        if(ViewerAccountApi.pending(c)!=null)return@withContext Reply(409,JSONObject().put("error","Finish pending account recovery first."))
        val apiKey=config()?:return@withContext unavailable()
        val r=request(provider+"/auth/v1/verify",JSONObject().put("email",challenge).put("token",code).put("type","email"),apiKey=apiKey)
        if(r.status!=200)return@withContext Reply(r.status,JSONObject().put("error",if(r.status==429)"Too many attempts. Try later." else "Code invalid or expired."))
        val access=r.body.optString("access_token")
        if(access.isBlank())return@withContext unavailable()
        val key=ViewerAccountApi.emailSessionCandidate()
        val exchanged=request(origin+"exchange",JSONObject(),auth="Bearer "+access,session=key)
        if(exchanged.status==200&&!ViewerAccountApi.installEmailSession(c,key))return@withContext unavailable()
        exchanged
    }
}
