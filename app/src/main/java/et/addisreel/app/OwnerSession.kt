package et.addisreel.app

import android.webkit.CookieManager
import android.util.Base64
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object OwnerSession {
    private const val origin="https://addisreel-catalog.eddieaman475.workers.dev"
    private const val owner="yenedeen@gmail.com"
    fun isOwnerEmail(email:String)=email.trim().lowercase(java.util.Locale.ROOT)==owner
    private fun request(path:String,data:JSONObject?=null):JSONObject{
        val connection=URL(origin+path).openConnection() as HttpURLConnection
        try{
            connection.instanceFollowRedirects=false
            connection.connectTimeout=8000;connection.readTimeout=10000
            connection.setRequestProperty("Accept","application/json")
            val cookies=CookieManager.getInstance()
            cookies.getCookie(origin)?.let{connection.setRequestProperty("Cookie",it)}
            if(data!=null){
                connection.requestMethod="POST";connection.doOutput=true
                connection.setRequestProperty("Origin",origin)
                connection.setRequestProperty("Content-Type","application/json")
                connection.outputStream.use{it.write(data.toString().toByteArray(Charsets.UTF_8))}
            }
            val status=connection.responseCode
            if(status !in 200..299)return JSONObject()
            connection.headerFields.entries.filter{it.key?.equals("Set-Cookie",true)==true}.flatMap{it.value}.forEach{cookies.setCookie(origin,it)}
            cookies.flush()
            return JSONObject(connection.inputStream.bufferedReader().use{it.readText().take(8192)})
        }finally{connection.disconnect()}
    }
    suspend fun authorized():Boolean=withContext(Dispatchers.IO){
        val cookie=CookieManager.getInstance().getCookie(origin).orEmpty()
        if(!CinemaInstantPolicy.hasOwnerCookie(cookie))return@withContext false
        val response=request("/v1/auth/session")
        response.optBoolean("authenticated")&&response.optString("email")==owner
    }
    suspend fun signIn(email:String,password:String):Boolean=withContext(Dispatchers.IO){
        if(!isOwnerEmail(email)||password.length !in 12..128)return@withContext false
        val salt=request("/v1/auth/salt")
        if(salt.optInt("iterations")!=180000)return@withContext false
        val bytes=Base64.decode(salt.getString("salt"),Base64.URL_SAFE or Base64.NO_WRAP)
        if(bytes.size!=16)return@withContext false
        val spec=PBEKeySpec(password.toCharArray(),bytes,180000,256)
        val proof=try{SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded.joinToString(""){"%02x".format(it.toInt() and 255)}}finally{spec.clearPassword()}
        val result=request("/v1/auth/login",JSONObject().put("email",owner).put("passwordProof",proof))
        result.optBoolean("authenticated")&&result.optString("email")==owner
    }
    suspend fun signOut():Boolean=withContext(Dispatchers.IO){
        val result=request("/v1/auth/logout",JSONObject())
        result.has("authenticated")&&!result.optBoolean("authenticated",true)
    }
}
