package et.addisreel.app

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray

internal object ViewerLibraryApi {
    private const val origin="https://addisreel-catalog.eddieaman475.workers.dev/v1/viewer/library"
    data class Entry(val series:String,val episode:Int)
    data class Snapshot(val saved:Set<String>,val history:List<Entry>,val completed:List<Entry>)
    private fun request(key:String,path:String="",method:String="GET",data:JSONObject?=null):JSONObject{
        require(key.matches(Regex("[a-f0-9]{64}")))
        val connection=URL(origin+path).openConnection() as HttpURLConnection
        try{
            connection.instanceFollowRedirects=false
            connection.connectTimeout=8000;connection.readTimeout=10000;connection.requestMethod=method
            connection.setRequestProperty("Authorization","Bearer ar1."+key)
            connection.setRequestProperty("Accept","application/json")
            if(data!=null){
                connection.doOutput=true
                connection.setRequestProperty("Content-Type","application/json")
                connection.outputStream.use{it.write(data.toString().toByteArray(Charsets.UTF_8))}
            }
            check(connection.responseCode in 200..299){"Library request unavailable"}
            val raw=connection.inputStream.bufferedReader().use{reader->
                val out=StringBuilder();val buffer=CharArray(4096)
                while(true){val n=reader.read(buffer);if(n<0)break;check(out.length+n<=1048576);out.append(buffer,0,n)}
                out.toString()
            }
            return JSONObject(raw)
        }finally{connection.disconnect()}
    }
    suspend fun snapshot(key:String):Snapshot=withContext(Dispatchers.IO){
        val data=request(key)
        fun rows(name:String):List<JSONObject>{
            val array=data.getJSONArray(name)
            return (0 until array.length()).map{array.getJSONObject(it)}
        }
        fun entries(name:String)=rows(name).map{Entry(it.getString("series_id"),it.getInt("episode_number"))}
        Snapshot(rows("saved").map{it.getString("series_id")}.toSet(),entries("history"),entries("completed"))
    }
    suspend fun save(key:String,series:String,active:Boolean):Boolean=withContext(Dispatchers.IO){
        request(key,"/save","PUT",JSONObject().put("seriesId",series).put("active",active)).getBoolean("saved")
    }
    suspend fun progress(key:String,series:String,episode:Int,completed:Boolean)=withContext(Dispatchers.IO){
        check(request(key,"/progress","PUT",JSONObject().put("seriesId",series).put("episode",episode).put("completed",completed)).optBoolean("ok"))
    }
    suspend fun clearHistory(key:String)=withContext(Dispatchers.IO){check(request(key,"/history","DELETE").optBoolean("ok"))}
}
