package et.addisreel.app

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object EmailAccountApi {
    private const val origin="https://addisreel-catalog.eddieaman475.workers.dev"
    data class Reply(val status:Int,val body:JSONObject)
    private fun request(path:String,data:JSONObject?=null,auth:String?=null):Reply{
        val conn=URL(origin+"/v1/viewer/email/"+path).openConnection() as HttpURLConnection
        try{
            conn.instanceFollowRedirects=false;conn.connectTimeout=8000;conn.readTimeout=10000
            conn.setRequestProperty("Accept","application/json")
            auth?.let{conn.setRequestProperty("Authorization",it)}
            if(data!=null){
                conn.requestMethod="POST";conn.doOutput=true;conn.setRequestProperty("Content-Type","application/json")
                conn.outputStream.use{it.write(data.toString().toByteArray(Charsets.UTF_8))}
            }
            val status=conn.responseCode
            val stream=if(status in 200..299)conn.inputStream else conn.errorStream
            val raw=stream?.bufferedReader()?.use{reader->
                val output=StringBuilder();val buffer=CharArray(1024)
                while(true){val n=reader.read(buffer);if(n<0)break;if(output.length+n>8192)error("Invalid response");output.append(buffer,0,n)}
                output.toString()
            }.orEmpty()
            return Reply(status,if(raw.isNotBlank())JSONObject(raw) else JSONObject())
        }finally{conn.disconnect()}
    }
    suspend fun email(c:Context):String?=withContext(Dispatchers.IO){
        val token=ViewerAccountApi.authorization(c)?:return@withContext null
        val r=request("me",auth=token)
        if(r.status==200&&r.body.optBoolean("authenticated"))r.body.optString("email").takeIf{it.isNotBlank()} else null
    }
    suspend fun start(email:String):Reply=withContext(Dispatchers.IO){request("start",JSONObject().put("email",email.trim()))}
    suspend fun verify(c:Context,challenge:String,code:String):Reply=withContext(Dispatchers.IO){
        if(ViewerAccountApi.pending(c)!=null)return@withContext Reply(409,JSONObject().put("error","Finish pending account recovery first."))
        val key=ViewerAccountApi.emailSessionCandidate()
        val r=request("verify",JSONObject().put("challengeId",challenge).put("code",code).put("sessionKey",key))
        if(r.status==200&&!ViewerAccountApi.installEmailSession(c,key))return@withContext Reply(503,JSONObject())
        r
    }
}
