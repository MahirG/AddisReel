package et.addisreel.app
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import org.json.JSONObject
import java.net.URL
import java.net.HttpURLConnection
import java.security.MessageDigest

internal data class HyperTransfer(val label:String,val done:Long,val total:Long,val sent:Long=done)
private const val CHUNK=8*1024*1024
private const val MAX_HYPER=512L*1024*1024
private fun hex(b:ByteArray)=b.joinToString(""){"%02x".format(it.toInt() and 255)}
private suspend fun hyperRequest(c:Context,account:String,id:String,action:String,method:String,json:JSONObject?=null,part:ByteArray?=null,sha:String?=null,report:(suspend (Int)->Unit)?=null):JSONObject{
    if(!EmailAccountApi.renew(c))throw IllegalStateException("Sign in again to resume.")
    val auth=ViewerAccountApi.authorization(c)?:throw IllegalStateException("Sign in again.")
    check(ViewerAccountApi.emailSession(c)?.key==account){"Account changed."}
    val conn=URL("https://addisreel-catalog.eddieaman475.workers.dev/v1/creator/studio/episodes/"+id+"/upload?action="+action).openConnection() as HttpURLConnection
    try{
        conn.instanceFollowRedirects=false;conn.connectTimeout=15000;conn.readTimeout=120000;conn.requestMethod=method
        conn.setRequestProperty("Authorization",auth);conn.setRequestProperty("Accept","application/json")
        val data=part?:json?.toString()?.toByteArray(Charsets.UTF_8)
        if(data!=null){conn.doOutput=true;conn.setFixedLengthStreamingMode(data.size);conn.setRequestProperty("Content-Type",if(part!=null)"application/octet-stream" else "application/json");sha?.let{conn.setRequestProperty("X-Upload-SHA256",it)}
            conn.outputStream.use{out->
                if(report==null)out.write(data)
                else {
                    var offset=0
                    var last=0L
                    while(offset<data.size){
                        currentCoroutineContext().ensureActive()
                        val block=minOf(65536,data.size-offset)
                        out.write(data,offset,block)
                        offset+=block
                        val now=android.os.SystemClock.elapsedRealtime()
                        if(now-last>=150L||offset==data.size){report(offset);last=now}
                    }
                }
            }
        }
        val status=conn.responseCode
        val raw=(if(status in 200..299)conn.inputStream else conn.errorStream)?.bufferedReader()?.use{it.readText()}.orEmpty()
        val result=runCatching{JSONObject(raw)}.getOrDefault(JSONObject())
        if(status !in 200..299)throw IllegalStateException(result.optString("error","Transfer interrupted. Resume with the same file."))
        return result
    }finally{conn.disconnect()}
}
internal suspend fun hyperUpload(c:Context,id:String,uri:Uri,account:String,onProgress:(HyperTransfer)->Unit)=withContext(Dispatchers.IO){
    suspend fun progress(label:String,done:Long,total:Long)=withContext(Dispatchers.Main){onProgress(HyperTransfer(label,done,total))}
    progress("Checking source",0,0)
    val md=MessageDigest.getInstance("SHA-256")
    val hashes=mutableListOf<String>()
    var total=0L
    c.contentResolver.openInputStream(uri)?.use{input->
        val buffer=ByteArray(CHUNK)
        while(true){
            currentCoroutineContext().ensureActive()
            var n=0
            while(n<buffer.size){val r=input.read(buffer,n,buffer.size-n);if(r<0)break;if(r==0)continue;n+=r}
            if(n==0)break
            total+=n;require(total<=MAX_HYPER){"Choose an MP4 of up to 512 MiB."}
            if(hashes.isEmpty())require(n>=12&&String(buffer,4,4,Charsets.US_ASCII)=="ftyp"){"Choose a valid MP4 file."}
            md.update(buffer,0,n)
            val partDigest=MessageDigest.getInstance("SHA-256");partDigest.update(buffer,0,n);hashes.add(hex(partDigest.digest()))
            if(n<buffer.size)break
        }
    }?:throw IllegalArgumentException("Unable to read the selected file.")
    require(total>=12){"Empty or invalid MP4."}
    val fileSha=hex(md.digest())
    val session=hyperRequest(c,account,id,"start","POST",JSONObject().put("size",total).put("fileSha",fileSha))
    if(session.optString("state")=="complete"){
        require(session.optLong("totalBytes")==total && session.optString("fileSha")==fileSha){"A different upload was already completed."}
        progress("Upload complete",total,total)
        return@withContext
    }
    require(session.optInt("partSize")==CHUNK&&session.optLong("totalBytes")==total&&session.optString("fileSha")==fileSha){"Upload session differs from selected file."}
    val confirmed=mutableMapOf<Int,String>()
    val array=session.optJSONArray("parts")
    if(array!=null)for(i in 0 until array.length()){val v=array.getJSONObject(i);confirmed[v.getInt("number")]=v.getString("sha")}
    var done=confirmed.keys.sumOf{n->require(n in 1..hashes.size&&confirmed[n]==hashes[n-1]){"Original file differs from saved upload."};minOf(CHUNK.toLong(),total-(n-1)*CHUNK.toLong())}
    progress("Uploading",done,total)
    c.contentResolver.openInputStream(uri)?.use{input->
        for(i in hashes.indices){
            currentCoroutineContext().ensureActive()
            val size=minOf(CHUNK.toLong(),total-i*CHUNK.toLong()).toInt()
            val part=ByteArray(size);var offset=0
            while(offset<size){val n=input.read(part,offset,size-offset);require(n>=0){"File changed during upload."};offset+=n}
            val sha=hex(MessageDigest.getInstance("SHA-256").digest(part))
            require(sha==hashes[i]){"File changed during upload."}
            if(!confirmed.containsKey(i+1)){
                val receipt=hyperRequest(c,account,id,"part&part="+(i+1),"PUT",part=part,sha=sha){sent->
                    withContext(Dispatchers.Main){
                        onProgress(HyperTransfer("Uploading part ${i+1} of ${hashes.size}",done,total,done+sent))
                    }
                }
                require(receipt.optInt("number")==i+1 && receipt.optInt("bytes")==size){"Part not confirmed. Resume with the same file."}
                done+=size;progress("Uploading",done,total)
            }
        }
        require(input.read()==-1){"File changed during upload."}
    }?:throw IllegalArgumentException("Unable to reopen selected file.")
    progress("Verifying upload",total,total)
    val receipt=hyperRequest(c,account,id,"complete","POST",JSONObject())
    require(receipt.optString("state")=="complete"&&receipt.optLong("totalBytes")==total){"Refresh to check the upload."}
    progress("Upload complete",total,total)
}
