package et.addisreel.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal object ViewerIdentityPolicy {
    fun validEmail(input:String):Boolean=input.length in 3..254 && android.util.Patterns.EMAIL_ADDRESS.matcher(input).matches()
    fun validCode(input:String):Boolean=input.length==6&&input.all{it in '0'..'9'}
    fun codeInput(input:String)=input.filter{it in '0'..'9'}.take(6)
}
internal data class ViewerSession(val email:String,val accessToken:String,val refreshToken:String)
internal class ViewerAuthFailure(val status:Int):Exception("Viewer authentication failed")

/** Stores only encrypted refresh credentials; the access token stays in memory. */
internal class ViewerCredentialStore(context:Context){
    private val prefs=context.applicationContext.getSharedPreferences("addisreel_viewer_auth_v1",Context.MODE_PRIVATE)
    private val alias="addisreel.viewer.refresh.v1"
    private fun key():SecretKey{
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(alias,null) as? SecretKey)?.let{return it}
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun save(token:String){
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply{init(Cipher.ENCRYPT_MODE,key())}
        val ciphertext=cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        check(prefs.edit().putString("refresh",Base64.encodeToString(cipher.iv,Base64.NO_WRAP)+":"+Base64.encodeToString(ciphertext,Base64.NO_WRAP)).commit())
    }
    fun load():String?{
        val encoded=prefs.getString("refresh",null)?:return null
        return runCatching{
            val parts=encoded.split(":");require(parts.size==2)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply{
                init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)))
            }
            cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)).toString(Charsets.UTF_8)
        }.getOrElse{clear();null}
    }
    fun clear(){prefs.edit().remove("refresh").commit()}
}

internal object ViewerIdentityClient {
    val configured:Boolean get()=BuildConfig.VIEWER_AUTH_URL.isNotBlank()&&BuildConfig.VIEWER_AUTH_KEY.isNotBlank()
    private suspend fun request(path:String,body:JSONObject?=null,access:String?=null):JSONObject=withContext(Dispatchers.IO){
        check(configured)
        val connection=(URL(BuildConfig.VIEWER_AUTH_URL+"/auth/v1/"+path).openConnection() as HttpURLConnection).apply{
            requestMethod=if(body==null)"GET" else "POST"
            instanceFollowRedirects=false
            connectTimeout=10000;readTimeout=10000
            setRequestProperty("apikey",BuildConfig.VIEWER_AUTH_KEY)
            setRequestProperty("Accept","application/json")
            if(access!=null)setRequestProperty("Authorization","Bearer "+access)
        }
        try{
            if(body!=null){
                connection.doOutput=true
                connection.setRequestProperty("Content-Type","application/json")
                connection.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}
            }
            val status=connection.responseCode
            if(status !in 200..299)throw ViewerAuthFailure(status)
            val raw=connection.inputStream.bufferedReader(Charsets.UTF_8).use{reader->
                val buffer=CharArray(4096);val result=StringBuilder()
                while(true){val n=reader.read(buffer);if(n<0)break;check(result.length+n<=131072);result.append(buffer,0,n)}
                result.toString()
            }
            if(raw.isBlank())JSONObject() else JSONObject(raw)
        }finally{connection.disconnect()}
    }
    suspend fun send(email:String,create:Boolean){
        require(ViewerIdentityPolicy.validEmail(email))
        request("otp",JSONObject().put("email",email).put("create_user",create))
    }
    suspend fun verify(email:String,code:String):ViewerSession {
        require(ViewerIdentityPolicy.validEmail(email)&&ViewerIdentityPolicy.validCode(code))
        return verifiedSession(request("verify",JSONObject().put("email",email).put("token",code).put("type","email")))
    }
    suspend fun refresh(token:String):ViewerSession =
        verifiedSession(request("token?grant_type=refresh_token",JSONObject().put("refresh_token",token)))
    private suspend fun verifiedSession(result:JSONObject):ViewerSession {
        val access=result.getString("access_token");val refresh=result.getString("refresh_token")
        require(access.isNotBlank()&&refresh.isNotBlank())
        val user=request("user",access=access)
        val email=user.getString("email")
        require(user.optString("id").isNotBlank()&&user.optString("email_confirmed_at").let{it.isNotBlank()&&it!="null"})
        return ViewerSession(email,access,refresh)
    }
    suspend fun signOut(session:ViewerSession){
        request("logout?scope=local",JSONObject(),session.accessToken)
    }
}
