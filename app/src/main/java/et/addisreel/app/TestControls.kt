package et.addisreel.app
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.media3.exoplayer.ExoPlayer
import org.json.*
import kotlinx.coroutines.delay
private val notes=mutableListOf<JSONObject>()
private var fail=true
private var liked=false
private fun note(id:String,author:String,body:String,own:Int=0)=JSONObject()
    .put("id",id).put("author",author).put("body",body).put("status","visible")
    .put("created_at",System.currentTimeMillis()/1000-100).put("own",own).put("likes",4)
internal suspend fun simulated(path:String,method:String,payload:JSONObject?):JSONObject {
    if(path.endsWith("/comments") && method=="POST"){
        val p=checkNotNull(payload)
        val body=p.getString("body")
        val id=p.getString("id")
        if(body=="RetryMe"&&fail){fail=false;throw java.io.IOException()}
        delay(5500)
        if(notes.none{it.getString("id")==id})notes.add(0,note(id,"You",body,1))
        return JSONObject().put("status","visible")
    }
    if(path.contains("/comments?")){
        delay(170)
        return JSONObject().put("comments",JSONArray(notes+listOf(
            note("test1","Selam","That last look said everything. ❤️"),
            note("test2","Dawit","I had to watch the ending twice."),
            note("test3","Hana","ቀጣዩን ክፍል በጉጉት እጠብቃለሁ።"))))
    }
    if(path.endsWith("/like"))liked=payload?.optBoolean("active")==true
    return JSONObject().put("likes",if(liked)1241 else 1240).put("comments",notes.size+3).put("liked",liked).put("saved",false)
}
@Composable internal fun TestControls(){
    val context=LocalContext.current
    val active=remember{ExoPlayer.Builder(context).build()}
    DisposableEffect(active){onDispose{active.release()}}
    var saved by remember{mutableStateOf(false)}
    Box(Modifier.fillMaxSize()){
        Image(painterResource(R.drawable.addis_dusk),null,contentScale=ContentScale.Crop,modifier=Modifier.fillMaxSize())
        TitaniumPlayerControls(player=active,registered=true,onRequireAccount={},episode=3,episodes=12,cinema=true,
            title="After Sunset",genre="Drama",description="",seriesId="fixture",posterUrl=null,saved=saved,onSave={saved=it},onDetails={},
            loading=false,ended=false,nextCountdown=0,onReplay={},savePending=false,finaleTitle=null,finaleGenre=null,finalePoster=null,
            onFinaleNext={},onFinaleDiscover={},onReplaySeries={},onOverlayChanged={},onSubtitleInset={},quality="Auto",
            speed=1f,subtitles=true,fill=false,autoNext=true,onCinema={},onPrevious={},onNext={},onEpisodes={},onQuality={},onSpeed={},onSubtitles={},onFill={},onAutoNext={},modifier=Modifier.safeDrawingPadding())
    }
}