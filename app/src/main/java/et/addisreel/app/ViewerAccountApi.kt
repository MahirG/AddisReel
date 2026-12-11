package et.addisreel.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object ViewerAccountApi {
    private const val origin="https://addisreel-catalog.eddieaman475.workers.dev"
    private const val alias="addisreel_viewer_account_v1"
    private val format=Regex("[a-f0-9]{64}")
    internal data class Pending(val mode:String,val recovery:String,val session:String,val previous:String?)
    private fun prefs(c:Context)=c.getSharedPreferences("viewer_account_credentials",Context.MODE_PRIVATE)
    private fun secret():SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        return store.getKey(alias,null) as? SecretKey ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    private fun seal(value:String):String {
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,secret())
        return Base64.encodeToString(cipher.iv,Base64.NO_WRAP)+":"+Base64.encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)),Base64.NO_WRAP)
    }
    private fun unseal(value:String):String {
        val parts=value.split(":");require(parts.size==2)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,secret(),GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)))
        return String(cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),Charsets.UTF_8)
    }
    private fun randomKey()=ByteArray(32).also{SecureRandom().nextBytes(it)}.joinToString(""){"%02x".format(it.toInt() and 255)}
    @Synchronized fun authorization(c:Context):String?=prefs(c).getString("session",null)?.let{unseal(it)}?.takeIf{format.matches(it)}?.let{"Bearer ar1."+it}
    @Synchronized fun pending(c:Context):Pending?=prefs(c).getString("pending",null)?.let{
        val j=JSONObject(unseal(it))
        Pending(j.getString("mode"),j.getString("recovery"),j.getString("session"),j.optString("previous").takeIf{it.isNotEmpty()})
    }
    // Retire the obsolete UI without deleting encrypted recovery material or revoking a server account.
    // Keep a legacy session snapshot before a later email login replaces the active session.
    @Synchronized internal fun retireLegacySetup(c:Context){
        val p=prefs(c)
        val pending=p.getString("pending",null)
        val legacySession=if(p.getString("email_session",null)==null)p.getString("session",null) else null
        val editor=p.edit()
        var changed=false
        if(pending!=null){
            val archived=p.getStringSet("retired_legacy_pending",emptySet()).orEmpty().toSet()+pending
            editor.putStringSet("retired_legacy_pending",archived).remove("pending")
            changed=true
        }
        if(legacySession!=null&&!p.getStringSet("retired_legacy_sessions",emptySet()).orEmpty().contains(legacySession)){
            editor.putStringSet("retired_legacy_sessions",p.getStringSet("retired_legacy_sessions",emptySet()).orEmpty().toSet()+legacySession)
            changed=true
        }
        if(changed)check(editor.commit())
    }
    @Synchronized fun prepare(c:Context,previous:String?):Pending {
        pending(c)?.let{return it}
        require(previous==null||format.matches(previous))
        val p=Pending(if(previous==null)"enroll" else "recover",randomKey(),randomKey(),previous)
        val data=JSONObject().put("mode",p.mode).put("recovery",p.recovery).put("session",p.session).put("previous",previous?:"")
        check(prefs(c).edit().putString("pending",seal(data.toString())).commit())
        return p
    }
    @Synchronized private fun promote(c:Context,p:Pending) {
        check(pending(c)==p)
        check(prefs(c).edit().putString("session",seal(p.session)).remove("pending").commit())
    }
    private fun request(path:String,method:String="GET",auth:String?=null,data:JSONObject?=null):Int {
        val conn=URL(origin+path).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects=false
            conn.connectTimeout=8000;conn.readTimeout=10000;conn.requestMethod=method
            conn.setRequestProperty("Accept","application/json")
            auth?.let{conn.setRequestProperty("Authorization",it)}
            if(data!=null){conn.doOutput=true;conn.setRequestProperty("Content-Type","application/json");conn.outputStream.use{it.write(data.toString().toByteArray(Charsets.UTF_8))}}
            return conn.responseCode
        }finally{conn.disconnect()}
    }
    internal data class EmailSession(val refresh:String,val key:String,val email:String,val expiresAt:Long)
    @Synchronized internal fun emailSession(c:Context):EmailSession?=prefs(c).getString("email_session",null)?.let{
        val j=JSONObject(unseal(it))
        EmailSession(j.getString("refresh"),j.getString("key"),j.getString("email"),j.getLong("expiresAt"))
    }
    @Synchronized internal fun saveEmailSession(c:Context,p:EmailSession){
        require(p.refresh.isNotBlank()&&format.matches(p.key))
        check(prefs(c).edit().putString("email_session",seal(JSONObject().put("refresh",p.refresh).put("key",p.key).put("email",p.email).put("expiresAt",p.expiresAt).toString())).commit())
    }
    @Synchronized internal fun clearEmailSession(c:Context){
        check(prefs(c).edit().remove("email_session").remove("session").remove("signout_pending").commit())
    }
    @Synchronized internal fun signOutPending(c:Context):Boolean=prefs(c).getBoolean("signout_pending",false)
    @Synchronized internal fun markSignOutPending(c:Context){check(prefs(c).edit().putBoolean("signout_pending",true).commit())}
    internal fun emailSessionCandidate():String=randomKey()
    suspend fun installEmailSession(c:Context,key:String):Boolean=withContext(Dispatchers.IO){
        require(format.matches(key))
        if(request("/v1/viewer/account",auth="Bearer ar1."+key)!=200)return@withContext false
        synchronized(this@ViewerAccountApi){
            if(pending(c)!=null)return@synchronized false
            prefs(c).edit().putString("session",seal(key)).commit()
        }
    }
    suspend fun status(c:Context):Int=withContext(Dispatchers.IO){request("/v1/viewer/account",auth=authorization(c))}
    suspend fun confirm(c:Context,p:Pending):Int=withContext(Dispatchers.IO){
        check(pending(c)==p)
        val newAuth="Bearer ar1."+p.session
        // Lost HTTP response after successful rotation: confirm the persisted candidate first.
        val existing=request("/v1/viewer/account",auth=newAuth)
        if(existing==200){promote(c,p);return@withContext 200}
        if(existing!=401)return@withContext existing
        val data=JSONObject().put("recoveryKey",p.recovery).put("sessionKey",p.session)
        p.previous?.let{data.put("previousRecoveryKey",it)}
        val code=request("/v1/viewer/"+p.mode,"POST",if(p.mode=="enroll")CinemaSocialApi.guestAuthorization(c) else null,data)
        if(code in 200..299&&request("/v1/viewer/account",auth=newAuth)==200){promote(c,p);200}else if(code in 200..299)503 else code
    }
    suspend fun logout(c:Context):Int=withContext(Dispatchers.IO){
        check(pending(c)==null)
        val auth=authorization(c)
        val code=if(auth==null)200 else request("/v1/viewer/logout","POST",auth)
        // Clear both credentials in one commit before observers switch the account UI.
        if(code in 200..299)synchronized(this@ViewerAccountApi){check(prefs(c).edit().remove("session").remove("email_session").remove("signout_pending").commit())}
        code
    }
}
