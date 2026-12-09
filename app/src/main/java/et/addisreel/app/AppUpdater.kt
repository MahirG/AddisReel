package et.addisreel.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import org.json.JSONObject

data class UpdateRelease(val versionCode:Int,val version:String,val notes:String,val apkUrl:String,val sha256:String)
data class UpdateTransfer(val bytes:Long,val total:Long?,val verifying:Boolean=false){
    val percent:Int? get()=if(total!=null&&total>0) ((bytes.coerceAtLeast(0)*100L/total).toInt().coerceIn(0,if(verifying)100 else 99)) else null
}

object AppUpdater {
    private const val HOST="addisreel-updates.eddieaman475.workers.dev"
    private const val RELEASES="https://"+HOST+"/v1/latest"
    private const val LIMIT=150L*1024*1024
    private fun validUrl(value:String):Boolean=runCatching{
        val u=URI(value)
        u.scheme=="https"&&u.host==HOST&&u.port==-1&&u.userInfo==null&&u.fragment==null&&u.path.startsWith("/v1/apk/")&&!u.path.contains("..")
    }.getOrDefault(false)
    fun check(currentVersion:String,currentVersionCode:Int):UpdateRelease? {
        val c=(URL(RELEASES).openConnection() as HttpURLConnection).apply{
            connectTimeout=8000;readTimeout=10000;instanceFollowRedirects=false
            setRequestProperty("Accept","application/json");setRequestProperty("User-Agent","AddisReel-Android")
            setRequestProperty("Cache-Control","no-cache")
        }
        try{
            if(c.responseCode==404)return null
            check(c.responseCode==200){"Release service unavailable"}
            val raw=c.inputStream.bufferedReader().use{reader->
                val out=StringBuilder();val buf=CharArray(1024)
                while(true){val n=reader.read(buf);if(n<0)break;check(out.length+n<=32768);out.append(buf,0,n)}
                out.toString()
            }
            val json=JSONObject(raw);val code=json.getInt("versionCode");val tag=json.getString("version")
            if(code<=currentVersionCode)return null
            val sha=json.getString("sha256").lowercase(java.util.Locale.ROOT);val link=json.getString("apkUrl")
            check(tag.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+"))&&sha.matches(Regex("[a-f0-9]{64}"))&&validUrl(link)){"Invalid release"}
            return UpdateRelease(code,tag,json.optString("notes").take(1000),link,sha)
        }finally{c.disconnect()}
    }
    private fun versionCode(info:PackageInfo):Long=if(Build.VERSION.SDK_INT>=28)info.longVersionCode else info.versionCode.toLong()
    @Suppress("DEPRECATION")
    private fun signers(info:PackageInfo):Set<String>{
        val certs=if(Build.VERSION.SDK_INT>=28)info.signingInfo?.apkContentsSigners else info.signatures
        return certs.orEmpty().map{cert->MessageDigest.getInstance("SHA-256").digest(cert.toByteArray()).joinToString(""){"%02x".format(it)}}.toSet()
    }
    @Suppress("DEPRECATION")
    private fun verify(context:Context,file:File,release:UpdateRelease,cancel:()->Unit){
        check(file.length() in 1024L..LIMIT){"Invalid APK size"}
        val digest=MessageDigest.getInstance("SHA-256")
        file.inputStream().use{input->val bytes=ByteArray(65536);while(true){cancel();val n=input.read(bytes);if(n<0)break;digest.update(bytes,0,n)}}
        check(digest.digest().joinToString(""){"%02x".format(it)}==release.sha256){"APK integrity check failed"}
        val flags=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val installed=context.packageManager.getPackageInfo(context.packageName,flags)
        val archive=context.packageManager.getPackageArchiveInfo(file.absolutePath,flags)?:error("Invalid APK")
        check(archive.packageName==context.packageName&&versionCode(archive)==release.versionCode.toLong()&&versionCode(archive)>versionCode(installed)){"Invalid update package or version"}
        val expected=signers(installed)
        check(expected.isNotEmpty()&&expected==signers(archive)){"APK signing certificate mismatch"}
    }
    @Synchronized
    fun download(context:Context,release:UpdateRelease,progress:(UpdateTransfer)->Unit,cancel:()->Unit={}):File {
        check(validUrl(release.apkUrl)&&release.sha256.matches(Regex("[a-f0-9]{64}")))
        val dir=File(context.cacheDir,"updates").apply{mkdirs()}
        val stem="addisreel-"+release.versionCode+"-"+release.sha256
        val ready=File(dir,stem+".apk")
        val partial=File(dir,stem+".part")
        dir.listFiles()?.filter{it.name.startsWith("addisreel-")&&it!=ready&&it!=partial}?.forEach{it.delete()}
        if(ready.exists()){
            try{progress(UpdateTransfer(ready.length(),ready.length(),true));verify(context,ready,release,cancel);return ready}
            catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){ready.delete()}
        }
        if(partial.length()>=LIMIT)partial.delete()
        var offset=partial.length()
        val c=(URL(release.apkUrl).openConnection() as HttpURLConnection).apply{
            connectTimeout=15000;readTimeout=30000;instanceFollowRedirects=false
            setRequestProperty("Accept-Encoding","identity")
            if(offset>0)setRequestProperty("Range","bytes="+offset+"-")
        }
        try{
            val status=c.responseCode
            val total:Long?
            if(status==206&&offset>0){
                val match=Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matchEntire(c.getHeaderField("Content-Range").orEmpty())?:error("Invalid resume response")
                val (start,end,size)=match.destructured
                val full=size.toLong()
                check(start.toLong()==offset&&end.toLong()==full-1&&full in (offset+1)..LIMIT){"Invalid resume range"}
                total=full
            }else if(status==200){
                offset=0L
                total=c.contentLengthLong.takeIf{it>0}
                check(total==null||total<=LIMIT){"Update is too large"}
            }else if(status==416){partial.delete();error("Restart download")}
            else error("Download unavailable")
            var received=offset
            var last=0L
            progress(UpdateTransfer(received,total))
            c.inputStream.use{input->
                java.io.FileOutputStream(partial,offset>0).use{output->
                    val buf=ByteArray(65536)
                    while(true){
                        cancel();val n=input.read(buf);if(n<0)break
                        received+=n
                        if(received>LIMIT||(total!=null&&received>total)){partial.delete();error("Invalid download length")}
                        output.write(buf,0,n)
                        val now=SystemClock.elapsedRealtime()
                        if(now-last>=150){progress(UpdateTransfer(received,total));last=now}
                    }
                }
            }
            check(total==null||received==total){"Incomplete download"}
            progress(UpdateTransfer(received,total?:received,true))
            // A real APK extension is required for the Android package parser.
            check(partial.renameTo(ready)){"Could not prepare update"}
            try{verify(context,ready,release,cancel)}
            catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){ready.delete();throw e}
            progress(UpdateTransfer(received,received,true))
            return ready
        }finally{c.disconnect()}
    }

    fun install(context:Context,file:File):Boolean{
        if(Build.VERSION.SDK_INT>=26&&!context.packageManager.canRequestPackageInstalls()){
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        val uri=FileProvider.getUriForFile(context,"${context.packageName}.updates",file)
        context.startActivity(Intent(Intent.ACTION_VIEW).apply{
            setDataAndType(uri,"application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        return true
    }
}
