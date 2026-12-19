package et.addisreel.app

import android.os.Bundle
import android.content.Intent
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import org.json.JSONArray
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.ui.PlayerView

// One bounded on-device cache shared by players; never create a SimpleCache per episode.
private object StreamCache {
    @Volatile private var instance: SimpleCache? = null
    // Storage is an optimization, not a playback requirement. Disable further
    // initialization attempts for this process if the local cache is unusable.
    @Volatile private var unavailable = false
    fun getOrNull(context: Context): SimpleCache? =
        instance ?: synchronized(this) {
            instance ?: if (unavailable) null else try {
                SimpleCache(
                    java.io.File(context.applicationContext.cacheDir, "stream_segments"),
                    LeastRecentlyUsedCacheEvictor((if ((context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice != false) 32L else 80L) * 1024L * 1024L),
                    StandaloneDatabaseProvider(context.applicationContext)
                ).also { instance = it }
            } catch (e: Exception) {
                unavailable = true
                android.util.Log.w("AddisReel", "Media cache unavailable; using direct streaming", e)
                null
            }
        }
}
// Decode posters close to their display resolution rather than allocating full-resolution bitmaps.
// Coil reuses its memory/disk caches across the Home, History and drama detail surfaces.
private fun posterVariant(url: String?, widthPx: Int): String? {
    if (url == null) return null
    val variantWidth = when {
        widthPx <= 320 -> 320
        widthPx <= 640 -> 640
        else -> 960
    }
    return if (url.startsWith(CATALOG_API + "/v1/posters/")) "$url?w=$variantWidth" else url
}

@Composable
internal fun posterModel(url: String?, widthPx: Int = NetworkBudgetPolicy.posterWidthForTile(142), heightPx: Int = 480, samplePalette: Boolean = false): ImageRequest {
    val context = LocalContext.current
    val reducedMotion = AddisMotion.isReduced()
    val constrained=remember(context){(context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice}
    return remember(context, url, widthPx, heightPx, reducedMotion, samplePalette, constrained) {
        ImageRequest.Builder(context)
            .data(posterVariant(url, widthPx))
            .size(widthPx, heightPx)
            .precision(Precision.INEXACT)
            .allowHardware(!samplePalette)
            .crossfade(HyperFluidPolicy.posterFadeMs(constrained,reducedMotion))
            .build()
    }
}

private val MovieTitleTitanium: Color
    @Composable get() = if(AddisColors.background.luminance()>.5f) Color(0xFF303742) else Color(0xFFE5E8EF)
private val Gold: Color
    @Composable get() = AddisColors.accent
private data class Drama(val title:String, val genre:String, val episodes:Int, val description:String, val url:String? = null, val id:String = "", val posterUrl:String? = null,
    val free:Int?=null, val trend:Long=0, val likes:Long=0, val released:String="", val original:Boolean=false)
private const val CATALOG_API = "https://addisreel-catalog.eddieaman475.workers.dev"
private val noSelection = Drama("", "", 1, "")

private fun catalogResponse(path: String): JSONObject {
    val connection = (URL(CATALOG_API + path).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 6000
        readTimeout = 6000
        setRequestProperty("Accept", "application/json")
    }
    try {
        if (connection.responseCode !in 200..299) {
            throw IllegalStateException("Catalog HTTP " + connection.responseCode)
        }
        return JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
    } finally {
        connection.disconnect()
    }
}
private fun fetchPublishedChapters(id:String):List<SignatureEpisode>{
    require(id.matches(Regex("[a-z0-9][a-z0-9-]{0,63}")))
    val data=catalogResponse("/v1/series/"+id+"/episodes")
    require(data.getString("seriesId")==id)
    val items=data.getJSONArray("episodes")
    return SignaturePolicy.chapters((0 until minOf(items.length(),10000)).mapNotNull { i ->
        val row=items.optJSONObject(i)?:return@mapNotNull null
        SignatureEpisode(row.optInt("number",0),if(row.isNull("title")) "" else row.optString("title").trim().take(160),
            row.optInt("duration_seconds",0))
    })
}
private const val CATALOG_CACHE_KEY = "published_catalog_v1"
private const val CATALOG_CACHE_AT_KEY = "published_catalog_at_v1"
private const val CATALOG_CACHE_ETAG_KEY = "published_catalog_etag_v1"
private data class CatalogResult(val titles: List<Drama>?, val etag: String?, val unchanged: Boolean)

private fun parsePublicTitles(array: JSONArray): List<Drama> {
    val seen = HashSet<String>()
    return buildList {
        for (i in 0 until minOf(array.length(), CatalogCachePolicy.MAX_SERIES)) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("id", "")
            val title = item.optString("title", "")
            val genre = item.optString("genre", "")
            val description = item.optString("description", "")
            val count = item.optInt("episodes", 0)
            if (!CatalogCachePolicy.validPublicSeries(id, title, genre, description, count) ||
                !seen.add(id)) continue
            add(Drama(
                title = title, genre = genre, episodes = count, description = description,
                free=item.optInt("free_episodes",item.optInt("freeEpisodes",-1)).takeIf{it>=0}?.coerceAtMost(count),
                trend=item.optLong("weekly_likes",0L), likes=item.optLong("likes",0L),
                released=item.optString("published_at",""), original=item.optBoolean("is_ethiopian_original",false),
                id = id, posterUrl = CATALOG_API + "/v1/posters/" + id
            ))
        }
    }
}

private fun importLegacyPositions(legacy:SharedPreferences,destination:SharedPreferences,library:SharedPreferences,cached:List<Drama>){
    if(legacy.getBoolean("signature_positions_scoped",false))return
    val entries=legacy.all
    val recent=library.getString("viewing_history","").orEmpty().split("|").toSet()
    val copy=destination.edit()
    cached.filter{it.title in recent}.forEach{drama->
        val chapter=library.getInt("episode_"+drama.title,0)
        if(chapter in 1..10000){
            val suffix=drama.id+"_episode_"+chapter
            listOf("position_","duration_").forEach{prefix->
                val key=prefix+suffix
                val value=entries[key] as? Long
                if(value!=null && value>0L && !destination.contains(key))copy.putLong(key,value)
            }
        }
    }
    if(copy.commit())legacy.edit().putBoolean("signature_positions_scoped",true).apply()
}

private fun cachedPublicTitles(prefs: SharedPreferences): List<Drama> {
    val encoded = prefs.getString(CATALOG_CACHE_KEY, null)
    if (!CatalogCachePolicy.isFresh(
            System.currentTimeMillis(), prefs.getLong(CATALOG_CACHE_AT_KEY, 0L), encoded
        )) return emptyList()
    return runCatching { parsePublicTitles(JSONArray(encoded!!)) }.getOrDefault(emptyList())
}

private fun rememberPublicTitles(prefs: SharedPreferences, titles: List<Drama>, etag: String?) {
    val array = JSONArray()
    for (item in titles.take(CatalogCachePolicy.MAX_SERIES)) {
        array.put(JSONObject()
            .put("id", item.id).put("title", item.title)
            .put("genre", item.genre).put("description", item.description)
            .put("episodes", item.episodes).put("free_episodes",item.free?:-1)
            .put("weekly_likes",item.trend).put("likes",item.likes)
            .put("published_at",item.released).put("is_ethiopian_original",item.original))
    }
    val raw = array.toString()
    if (raw.length > CatalogCachePolicy.MAX_PAYLOAD_CHARS) return
    prefs.edit()
        .putString(CATALOG_CACHE_KEY, raw)
        .putLong(CATALOG_CACHE_AT_KEY, System.currentTimeMillis())
        .putString(CATALOG_CACHE_ETAG_KEY, etag.takeIf { CatalogCachePolicy.validEtag(it) })
        .apply()
}

private fun clearCachedPublicTitles(prefs: SharedPreferences) {
    prefs.edit()
        .remove(CATALOG_CACHE_KEY).remove(CATALOG_CACHE_AT_KEY)
        .remove(CATALOG_CACHE_ETAG_KEY).apply()
}

/** A 304 never contains a body; use it only when a validated local snapshot exists. */
private fun fetchPublishedCatalog(knownEtag: String?): CatalogResult {
    val connection = (URL(CATALOG_API + "/v1/catalog").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 6000
        readTimeout = 6000
        setRequestProperty("Accept", "application/json")
        if (CatalogCachePolicy.validEtag(knownEtag))
            setRequestProperty("If-None-Match", knownEtag)
    }
    try {
        val code = connection.responseCode
        if (code == HttpURLConnection.HTTP_NOT_MODIFIED)
            return CatalogResult(null, knownEtag, unchanged = true)
        if (code != HttpURLConnection.HTTP_OK)
            throw IllegalStateException("Catalog HTTP " + code)
        val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            val buffer = CharArray(8192)
            val payload = StringBuilder()
            while (true) {
                val n = reader.read(buffer)
                if (n < 0) break
                if (payload.length + n > CatalogCachePolicy.MAX_PAYLOAD_CHARS)
                    throw IllegalStateException("Catalog exceeds safe cache size")
                payload.append(buffer, 0, n)
            }
            payload.toString()
        }
        val series=JSONObject(text).getJSONArray("series")
        val titles=parsePublicTitles(series)
        check(DiscoveryLayout.validSnapshot(series.length(),titles.size))
        val newEtag = connection.getHeaderField("ETag")
        return CatalogResult(titles, newEtag.takeIf { CatalogCachePolicy.validEtag(it) }, unchanged = false)
    } finally {
        connection.disconnect()
    }
}
private data class EpisodeAccessResult(val url:String?=null,val locked:Boolean=false,val protectedMedia:Boolean=false,val failure:String="Unable to connect. Please retry.",val retryable:Boolean=false)
private fun fetchEpisodeAccess(context:Context,id:String,episode:Int):EpisodeAccessResult {
    require(id.matches(Regex("[a-z0-9][a-z0-9-]{0,63}")) && episode>0)
    val connection=(URL(CATALOG_API+"/v1/play/"+id+"/"+episode).openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects=false; connectTimeout=6000; readTimeout=6000
        setRequestProperty("Accept","application/json")
        runCatching { CinemaSocialApi.playbackAuthorization(context) }.getOrNull()?.let { setRequestProperty("Authorization",it) }
    }
    try {
        val status=connection.responseCode
        val source=if(status in 200..299)connection.inputStream else connection.errorStream
        val json=source?.bufferedReader(Charsets.UTF_8)?.use{JSONObject(it.readText())} ?: return EpisodeAccessResult()
        if(status==401||status==403) return EpisodeAccessResult(locked=json.optString("code") in setOf("VIEWER_REQUIRED","UNLOCK_REQUIRED"))
        if(status !in 200..299)return EpisodeAccessResult(failure=when(status){404->if(json.optString("error").contains("not ready",true))"This episode is still being prepared." else "This episode is not currently available.";429->"Too many requests. Please retry shortly.";in 500..599->"The streaming service is temporarily unavailable.";else->"Playback could not be authorized."},retryable=EffortlessCinemaPolicy.retryableStatus(status))
        val url=json.optString("playbackUrl").takeIf{PlaybackPolicy.acceptsPlaybackUrl(it)}
        return EpisodeAccessResult(url=url,protectedMedia=json.optBoolean("protectedMedia",false))
    } finally { connection.disconnect() }
}

class MainActivity : ComponentActivity() {
    private lateinit var appLock: ViewerAppLock
    override fun onStop(){
        if(::appLock.isInitialized)appLock.background()
        super.onStop()
    }
    override fun onDestroy(){if(::appLock.isInitialized)appLock.close();super.onDestroy()}
    var infinityPip by mutableStateOf(false)
        private set
    internal var resumeCinema=false
    private var infinityEligible=false
    fun setInfinityEligible(eligible:Boolean){
        val allowed=eligible&&(!::appLock.isInitialized||!appLock.enabled)
        if(infinityEligible==allowed)return
        infinityEligible=allowed
        if(android.os.Build.VERSION.SDK_INT>=26 && packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)){
            runCatching { setPictureInPictureParams(infinityParams()) }
        }
    }
    @androidx.annotation.RequiresApi(26)
    private fun infinityParams():android.app.PictureInPictureParams{
        val builder=android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(9,16))
        if(android.os.Build.VERSION.SDK_INT>=31)builder.setAutoEnterEnabled(infinityEligible).setSeamlessResizeEnabled(true)
        return builder.build()
    }
    override fun onUserLeaveHint(){
        super.onUserLeaveHint()
        if(android.os.Build.VERSION.SDK_INT in 26..30 && infinityEligible &&
            packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)){
            runCatching{enterPictureInPictureMode(infinityParams())}
        }
    }
    override fun onPictureInPictureModeChanged(inPictureInPictureMode:Boolean,newConfig:android.content.res.Configuration){
        super.onPictureInPictureModeChanged(inPictureInPictureMode,newConfig)
        infinityPip=inPictureInPictureMode
    }
    private var incomingWatch by mutableStateOf<Pair<String,Int>?>(null)
    private fun watchTarget(intent:Intent?):Pair<String,Int>?{
        val uri=intent?.data ?: return null
        if(uri.scheme!="addisreel"||uri.host!="watch"||uri.pathSegments.size!=2)return null
        val id=uri.pathSegments[0]
        val episode=uri.pathSegments[1].toIntOrNull()?:return null
        return if(id.matches(Regex("[a-z0-9][a-z0-9-]{0,63}"))&&episode in 1..999999)id to episode else null
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        val launchSplash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // The system starting window is a neutral handoff, not a second branded animation.
        launchSplash.setOnExitAnimationListener { it.remove() }
        incomingWatch=watchTarget(intent)
        appLock=ViewerAppLock(this){setInfinityEligible(false)}
        setContent { AddisReelTheme { ViewerLockGate(appLock) { AddisOriginGate(watch=incomingWatch!=null,recreated=savedInstanceState!=null) { UpdateSignatureGate { val studioRoute=remember { mutableStateOf(false) }; ScopedViewerLibrary { accountKey->AddisReelApp(this@MainActivity,incomingWatch,accountKey,studioRoute){incomingWatch=null} } } } } } }
    }
    override fun onNewIntent(intent:Intent){
        super.onNewIntent(intent)
        setIntent(intent)
        incomingWatch=watchTarget(intent)
    }
}
@Composable
private fun ScopedViewerLibrary(content:@Composable (String?)->Unit){
    val context=LocalContext.current
    fun activeKey():String?=runCatching{
        ViewerAccountApi.emailSession(context)?.key?.takeIf{ViewerAccountApi.authorization(context)=="Bearer ar1."+it}
    }.getOrNull()
    var accountKey by remember{mutableStateOf(activeKey())}
    DisposableEffect(context){
        val vault=context.getSharedPreferences("viewer_account_credentials",Context.MODE_PRIVATE)
        val listener=SharedPreferences.OnSharedPreferenceChangeListener{_,_->accountKey=activeKey()}
        vault.registerOnSharedPreferenceChangeListener(listener)
        accountKey=activeKey()
        onDispose{vault.unregisterOnSharedPreferenceChangeListener(listener)}
    }
    key(accountKey){content(accountKey)}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddisReelApp(activity:MainActivity,watchTarget:Pair<String,Int>?=null,accountKey:String?=null,studioRoute:MutableState<Boolean>,onWatchConsumed:()->Unit={}) {
    val context = LocalContext.current
    val preferences = remember(context,accountKey) {
        val namespace=accountKey?.let{key->java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}}
        context.getSharedPreferences(if(namespace==null)"addisreel_library" else "addisreel_account_library_"+namespace,Context.MODE_PRIVATE)
    }
    val libraryMutex=remember{Mutex()}
    // Profile storage is keyed by the stable account identity, separately from shared player settings.
    val profilePrefs=remember(context,accountKey){CinemaProfileStore.preferences(context,accountKey)}
    val playbackPreferences=profilePrefs
    // Display only validated, public licensed metadata from a bounded device snapshot.
    // Playback still checks the server for the current publication/license state.
    val cachedTitles = remember(preferences) { cachedPublicTitles(preferences) }
    // One-time import limited to the local viewer's previously visited episodes.
    // Never attach a legacy position just because someone starts a new title.
    LaunchedEffect(preferences,playbackPreferences){
        withContext(Dispatchers.IO){
            importLegacyPositions(context.getSharedPreferences("addisreel_playback",Context.MODE_PRIVATE),
                playbackPreferences,preferences,cachedTitles)
        }
    }
    var catalog by remember { mutableStateOf(cachedTitles) }
    var catalogStatus by remember { mutableStateOf(if (cachedTitles.isNotEmpty()) "cached" else "loading") }
    var catalogRefreshRequest by remember { mutableIntStateOf(0) }
    var remoteCatalogAvailable by remember { mutableStateOf(false) }
    var episodeUrl by remember { mutableStateOf<String?>(null) }
    // Never render a stale stream from an older series or episode while a new
    // playback token is being resolved.
    var resolvedStreamKey by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var nextEpisodeUrl by remember { mutableStateOf<String?>(null) }
    var nextEpisodeFetchedAtMs by remember { mutableLongStateOf(0L) }
    val appScope = rememberCoroutineScope()
    // Prefetch only the next playback URL (not the video bytes) to avoid extra mobile data.
    var prefetchedEpisode by remember { mutableStateOf<Triple<String, Int, String>?>(null) }
    // Signed playback URLs may expire. Never reuse a prefetched URL indefinitely.
    var prefetchedAtMs by remember { mutableLongStateOf(0L) }
    var prefetchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    // A cold launch always opens Home. Explicit watch deep links still route through watchTarget.
    // Preserve viewing history and episode positions independently of the selected tab.
    val lastRouteId=remember{preferences.getString("return_series_id","").orEmpty()}
    val lastRouteTab=1
    val lastRouteEpisode=remember{preferences.getInt("return_episode",1)}
    val lastRouteCinema=remember{preferences.getBoolean("return_cinema",false)}
    val cachedRoute=remember{cachedTitles.find{it.id.isNotBlank()&&it.id==lastRouteId}}
    var awaitingRoute by remember{mutableStateOf(lastRouteTab==0&&lastRouteId.isNotBlank()&&cachedRoute==null)}
    var tab by remember { mutableIntStateOf(if(lastRouteTab==0&&cachedRoute==null)1 else lastRouteTab) }
    var showEpisodes by remember { mutableStateOf(false) }
    var showFullDescription by remember { mutableStateOf(false) }
    // Viewers can move between short episodes with a deliberate vertical swipe.
    // Keep the gesture on the player container so it works with real video too.
    var cinemaMode by remember { mutableStateOf(tab==0&&lastRouteCinema) }
    var miniPlayback by remember { mutableStateOf(false) }
    var miniReady by remember { mutableStateOf(false) }
    val pipMode=activity.infinityPip
    val playbackActive=tab==0||miniPlayback
    val fullPlayer=tab==0||pipMode
    SideEffect { activity.resumeCinema=playbackActive||pipMode }
    fun minimizeCinema(){miniPlayback=miniReady;cinemaMode=false;tab=1}
    fun closeMini(){miniPlayback=false;miniReady=false}
    fun expandMini(){tab=0;cinemaMode=true;miniPlayback=false}
    // Default to the original frame so subtitles and credits are never cropped.
    var fillVideo by remember {
        mutableStateOf(preferences.getBoolean("cinema_fill_video", false))
    }
    var subtitlesEnabled by remember {
        mutableStateOf(preferences.getBoolean("cinema_subtitles", true))
    }
    var videoQuality by remember {
        mutableStateOf(preferences.getString("cinema_quality", "Auto") ?: "Auto")
    }
    var playbackSpeed by remember { mutableStateOf(preferences.getFloat("cinema_playback_speed", 1f).coerceIn(0.75f, 1.5f)) }
    var autoNextEnabled by remember { mutableStateOf(preferences.getBoolean("cinema_auto_next", true)) }
    var discoverQuery by remember { mutableStateOf("") }
    var homeSearchExpanded by remember { mutableStateOf(false) }
    var discoverBrowse by remember { mutableStateOf(false) }
    var categoryOpen by remember { mutableStateOf(false) }
    var dockVisible by remember { mutableStateOf(true) }
    val accountLifecycle=LocalLifecycleOwner.current
    var accountForeground by remember(accountLifecycle){mutableStateOf(accountLifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))}
    DisposableEffect(accountLifecycle){
        val observer=LifecycleEventObserver{_,_->accountForeground=accountLifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)}
        accountLifecycle.lifecycle.addObserver(observer)
        onDispose{accountLifecycle.lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(accountForeground,accountKey){
        if(accountForeground){
            delay(CinemaInstantPolicy.SESSION_DEFER_MS)
            while(true){
                val hasSession=withContext(Dispatchers.IO){ViewerAccountApi.emailSession(context)!=null&&!ViewerAccountApi.signOutPending(context)}
                if(!hasSession)break
                try{EmailAccountApi.renew(context)}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){}
                delay(CinemaInstantPolicy.SESSION_INTERVAL_MS)
            }
        }
    }
    var ownerAuthorized by remember { mutableStateOf(false) }
    var showOwnerAccess by remember { mutableStateOf(false) }
    LaunchedEffect(accountForeground,ownerAuthorized){
        if(accountForeground){
            delay(CinemaInstantPolicy.SESSION_DEFER_MS)
            do {
                val confirmed=try{OwnerSession.authorized()}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){false}
                if(confirmed!=ownerAuthorized){ownerAuthorized=confirmed;break}
                if(!confirmed)break
                delay(CinemaInstantPolicy.OWNER_INTERVAL_MS)
            }while(true)
        }
    }
    var premiumSection by remember { mutableIntStateOf(0) }
    var premiumRequest by remember { mutableIntStateOf(0) }
    var settingsDestination by remember { mutableStateOf("home") }
    var showCreatorGateway by studioRoute
    var showProfile by remember { mutableStateOf(false) }
    var showAccountSignature by remember { mutableStateOf(false) }
    var identityPrompt by remember { mutableStateOf(false) }
    var accountMode by remember { mutableStateOf("signin") }
    fun requireAccount(){identityPrompt=true}
    var showNotifications by remember { mutableStateOf(false) }
    fun openSettings(destination:String){if(destination=="account"){accountMode="signin";showAccountSignature=true;return};settingsDestination=destination;premiumSection=2;premiumRequest++;cinemaMode=false;tab=3;dockVisible=true}
    fun navigatePremium(section:Int) { settingsDestination="home";premiumSection=if(section==1&&!ownerAuthorized)2 else section; premiumRequest++; cinemaMode=false; tab=3; dockVisible=true }
    var discoverMood by remember { mutableStateOf("All") }
    var personalizedDiscovery by remember { mutableStateOf(preferences.getBoolean("personalized_discovery",true)) }
    var preferredGenres by remember { mutableStateOf(preferences.getStringSet("cinema_preferred_genres",emptySet())?.toSet().orEmpty()) }
    var sleepDeadline by remember { mutableLongStateOf(0L) }
    fun setSleepTimer(minutes:Int){sleepDeadline=CinemaCompletionPolicy.deadline(android.os.SystemClock.elapsedRealtime(),minutes)}
    LaunchedEffect(playbackActive){if(!playbackActive)sleepDeadline=0L}
    fun clearDiscovery(){homeSearchExpanded=false;discoverBrowse=false;categoryOpen=false;discoverQuery="";discoverMood="All"}
    LaunchedEffect(tab,homeSearchExpanded,discoverBrowse){dockVisible=true}
    val keyboardVisible=WindowInsets.ime.getBottom(LocalDensity.current)>0
    val keepDock=LocalDensity.current.fontScale>=1.5f || AddisMotion.isReduced()
    val dockScroll=rememberTitaniumScrollObserver((tab==1 || tab==2)&&!homeSearchExpanded&&!keepDock){dockVisible=it}
    var discoverGenre by remember { mutableStateOf("All") }
    var discoverSort by remember { mutableStateOf("Featured") }
    var discoverOnlySaved by remember { mutableStateOf(false) }
    var discoverOnlyUnwatched by remember { mutableStateOf(false) }
    val selectedTab=when{
        tab==3 && premiumSection==0 && settingsDestination=="home"->"Upcoming"
        tab!=1->""
        categoryOpen||discoverGenre!="All"||discoverMood!="All"->"Category"
        discoverSort=="Most episodes"->"Rankings"
        discoverSort=="For You"->"For You"
        else->"Home"
    }
    fun selectDiscoveryTab(label:String){
        if(label=="Upcoming"){navigatePremium(0);return}
        tab=1;cinemaMode=false;dockVisible=true
        homeSearchExpanded=false;discoverBrowse=false;discoverQuery="";discoverGenre="All";discoverMood="All"
        discoverOnlySaved=false;discoverOnlyUnwatched=false;categoryOpen=label=="Category"
        discoverSort=when(label){"For You"->"For You";"Rankings"->"Most episodes";else->"Featured"}
    }
    var libraryFilter by remember { mutableStateOf("Saved") }
    var profileUsername by remember(profilePrefs){mutableStateOf(profilePrefs.getString("username","").orEmpty())}
    var personalName by remember(profilePrefs){mutableStateOf(profileUsername.ifBlank{profilePrefs.getString("display_name",preferences.getString("personal_cinema_name","")).orEmpty()})}
    var avatarChoice by remember(profilePrefs){mutableStateOf(profilePrefs.getString("avatar","").orEmpty())}
    var avatarRevision by remember(profilePrefs){mutableIntStateOf(0)}
    val profilePhoto=remember(context,profilePrefs){CinemaProfileStore.photo(context,profilePrefs)}
    DisposableEffect(profilePrefs){
        val listener=SharedPreferences.OnSharedPreferenceChangeListener{_,key->
            if(key=="username"||key=="display_name"){profileUsername=profilePrefs.getString("username","").orEmpty();personalName=profileUsername.ifBlank{profilePrefs.getString("display_name",preferences.getString("personal_cinema_name","")).orEmpty()}}
            if(key=="avatar"){avatarChoice=profilePrefs.getString("avatar","").orEmpty();avatarRevision++}
        }
        profilePrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose{profilePrefs.unregisterOnSharedPreferenceChangeListener(listener)}
    }
    var inbox by remember(preferences){mutableStateOf(ReleaseInbox.read(preferences))}
    var releaseAlerts by remember(preferences){mutableStateOf(preferences.getBoolean("release_inbox_enabled",true))}
    fun updateReleaseAlerts(enabled:Boolean){releaseAlerts=enabled;preferences.edit().putBoolean("release_inbox_enabled",enabled).apply()}
    fun navigateLibrary(filter:String){libraryFilter=filter;tab=2;cinemaMode=false;dockVisible=true}
    var confirmClearHistory by remember { mutableStateOf(false) }
    var libraryCompletionRevision by remember { mutableIntStateOf(0) }
    var detailDrama by remember { mutableStateOf<Drama?>(null) }
    var publishedEpisodeMap by remember { mutableStateOf<Map<String,List<Int>>>(emptyMap()) }
    var detailRequest by remember{mutableIntStateOf(0)}
    var detailFailure by remember{mutableStateOf<String?>(null)}
    val chapterCache=remember{mutableStateMapOf<String,Map<Int,SignatureEpisode>>()}
    val episodeListFetchedAt=remember{mutableMapOf<String,Long>()}
    fun refreshCatalog(){episodeListFetchedAt.clear();catalogRefreshRequest++}
    // Retry once on a validated network transition, never loop on a service error.
    val networkService=remember(context){context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager}
    var connected by remember { mutableStateOf(networkService.getNetworkCapabilities(networkService.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)==true) }
    DisposableEffect(networkService){
        val callback=object:ConnectivityManager.NetworkCallback(){
            override fun onCapabilitiesChanged(network:Network,capabilities:NetworkCapabilities){
                connected=capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
            override fun onLost(network:Network){connected=false}
        }
        val subscribed=runCatching{networkService.registerDefaultNetworkCallback(callback)}.isSuccess
        onDispose{if(subscribed)runCatching{networkService.unregisterNetworkCallback(callback)}}
    }
    LaunchedEffect(connected,accountForeground){
        if(connected && accountForeground && catalogStatus in setOf("offline","unavailable")){
            catalogStatus="loading"
            refreshCatalog()
        }
    }
    val libraryState=rememberLazyListState()
    val profileState=rememberLazyListState()
    var libraryQuery by remember{mutableStateOf("")}
    LaunchedEffect(libraryFilter,libraryQuery){libraryState.requestScrollToItem(0)}
    val mainState=rememberLazyListState()
    val resultsState=rememberLazyListState()
    val homeListState=if(discoverBrowse||homeSearchExpanded||selectedTab!="Home"||discoverQuery.isNotBlank())resultsState else mainState
    LaunchedEffect(discoverSort,discoverGenre,categoryOpen,discoverQuery,discoverMood,discoverOnlySaved,discoverOnlyUnwatched,discoverBrowse,homeSearchExpanded){resultsState.requestScrollToItem(0)}
    fun numbersFor(drama:Drama):List<Int> = publishedEpisodeMap[drama.id] ?: EpisodeNumbers(drama.episodes)
    var recentlyWatched by remember { mutableStateOf(preferences.getString("recently_watched", "") ?: "") }
    // Keep a small, ordered local viewing history without requiring an account.
    var viewingHistory by remember {
        mutableStateOf(
            (preferences.getString("viewing_history", "") ?: "")
                .split("|").filter { it.isNotBlank() }.distinct().take(12)
        )
    }
    fun recordViewing(title: String) {
        viewingHistory = (listOf(title) + viewingHistory.filterNot { it == title }).take(12)
        preferences.edit().putString("viewing_history", viewingHistory.joinToString("|")).apply()
    }
    fun savedResumeEpisode(drama: Drama): Int = PlaybackPolicy.publishedResumeEpisode(
        preferences.getInt("episode_" + drama.title, 1),
        publishedEpisodeMap[drama.id] ?: if (drama.id.isBlank()) EpisodeNumbers(drama.episodes) else emptyList(),
        preferences.getStringSet("watched_" + drama.title, emptySet())?.toSet().orEmpty()
    )
    var selected by remember { mutableStateOf(cachedRoute ?: catalog.find { it.title == recentlyWatched } ?: catalog.firstOrNull() ?: noSelection) }
    var episode by remember { mutableIntStateOf(if(tab==0&&cachedRoute!=null)lastRouteEpisode.coerceIn(1,10000) else savedResumeEpisode(selected)) }
    LaunchedEffect(tab,selected.id,episode,cinemaMode,awaitingRoute){
        if(!awaitingRoute){
            preferences.edit().putInt("return_tab",tab).putBoolean("return_cinema",cinemaMode)
                .putString("return_series_id",selected.id).putInt("return_episode",episode).apply()
        }
    }
    // A rejected signed URL gets one automatic credential refresh per episode,
    // never an unlimited refresh loop against an unavailable or forbidden asset.
    var tokenRefreshAttempts by remember(selected.id, episode) { mutableIntStateOf(0) }
    // Browsing a title or tapping a chapter is not proof of watching it.
    // Mark history and last-reached episode only when the player actually runs.
    fun syncProgress(title:String,chapter:Int,completed:Boolean){
        val key=accountKey?:return
        val id=catalog.find{it.title==title}?.id?.takeIf{it.isNotBlank()}?:return
        appScope.launch{
            try{libraryMutex.withLock{ViewerLibraryApi.progress(key,id,chapter,completed)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){}
        }
    }
    fun markPlaybackStarted(title: String, chapter: Int) {
        syncProgress(title,chapter,false)
        recentlyWatched = title
        recordViewing(title)
        preferences.edit()
            .putString("recently_watched", title)
            .putInt("episode_" + title, chapter)
            .apply()
        libraryCompletionRevision += 1
    }
    var implicitResume by remember{mutableStateOf(false)}
    var studioSource by remember{mutableStateOf("Player")}
    fun selectDrama(drama: Drama) {
        studioSource=when(tab){1->if(discoverBrowse||homeSearchExpanded)"Discover" else "Home";2->"Library";0->"Next episode";else->"Player"}
        implicitResume=true
        miniPlayback=false
        awaitingRoute=false
        selected = drama
        showEpisodes = false
        showFullDescription = false
        cinemaMode = true
        episode = savedResumeEpisode(drama)
    }
    fun selectEpisode(next: Int) {
        if(next in numbersFor(selected)){implicitResume=false;episode=next}
    }
    fun nextPublishedEpisode():Int?=numbersFor(selected).firstOrNull{it>episode}
    fun previousPublishedEpisode():Int?=numbersFor(selected).lastOrNull{it<episode}
    LaunchedEffect(selected.id,selected.episodes,detailDrama?.id,detailDrama?.episodes,playbackActive,catalogRefreshRequest,detailRequest){
        detailFailure=null
        val ids=listOfNotNull(selected.id.takeIf{playbackActive&&it.isNotBlank()},detailDrama?.id?.takeIf{it.isNotBlank()}).distinct()
        kotlinx.coroutines.coroutineScope{
            for(id in ids)launch{
                if(EffortlessCinemaPolicy.freshMetadata(android.os.SystemClock.elapsedRealtime(),episodeListFetchedAt[id]))return@launch
                try{
                    val chapters=withContext(Dispatchers.IO){fetchPublishedChapters(id)}
                    val numbers=chapters.map{it.number}
                    chapterCache[id]=chapters.associateBy{it.number}
                    publishedEpisodeMap=publishedEpisodeMap+(id to numbers)
                    if(numbers.isNotEmpty())episodeListFetchedAt[id]=android.os.SystemClock.elapsedRealtime()
                    else episodeListFetchedAt.remove(id)
                    // Correct an initial count-based guess only after the published numbers arrive.
                    if(playbackActive && id==selected.id && numbers.isNotEmpty() && episode !in numbers && implicitResume){
                        episode=savedResumeEpisode(selected)
                    }
                }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){
                    if(detailDrama?.id==id)detailFailure=id
                }
            }
        }
    }
    LaunchedEffect(watchTarget,catalog,remoteCatalogAvailable){
        if(watchTarget!=null&&remoteCatalogAvailable){
            val drama=catalog.find{it.id==watchTarget.first}
            if(drama!=null&&watchTarget.second in 1..10000){selectDrama(drama);implicitResume=false;episode=watchTarget.second;tab=0}
            else android.widget.Toast.makeText(context,"This episode is unavailable.",android.widget.Toast.LENGTH_SHORT).show()
            onWatchConsumed()
        }
    }
    LaunchedEffect(catalogRefreshRequest) {
        // Re-read cache on each retry so a 304 never uses an expired snapshot.
        val localTitles = withContext(Dispatchers.IO) { cachedPublicTitles(preferences) }
        val knownEtag = if (localTitles.isNotEmpty())
            preferences.getString(CATALOG_CACHE_ETAG_KEY, null)?.takeIf { CatalogCachePolicy.validEtag(it) }
        else null
        val response = try {
            withContext(Dispatchers.IO) { fetchPublishedCatalog(knownEtag) }
        }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){null}
        if (response == null) {
            remoteCatalogAvailable=false
            catalogStatus = if (catalog.isNotEmpty()) "offline" else "unavailable"
        } else {
            val published = if (response.unchanged) localTitles else response.titles.orEmpty()
            if(!response.unchanged){
                val oldCounts=catalog.associate{it.id to it.episodes}
                val newCounts=published.associate{it.id to it.episodes}
                episodeListFetchedAt.keys.retainAll(newCounts.filter{(id,count)->oldCounts[id]==count}.keys)
                publishedEpisodeMap=publishedEpisodeMap.filterKeys{it in episodeListFetchedAt}
                chapterCache.keys.toList().filterNot{it in episodeListFetchedAt}.forEach{chapterCache.remove(it)}
            }
            val previousInbox=inbox
            inbox=ReleaseInbox.observe(preferences,published.associate{it.id to it.episodes},releaseAlerts)
            CinemaNotifications.onCatalogRefresh(context,previousInbox,inbox,published.associate{it.id to it.title},published.filter{it.title in preferences.getStringSet("saved_titles",emptySet()).orEmpty()}.map{it.id}.toSet(),published.filter{personalizedDiscovery&&it.title in viewingHistory}.map{it.id}.toSet())
            if (published.isNotEmpty()) {
                catalog = published
                detailDrama=detailDrama?.let { prior -> published.find { it.id==prior.id } }
                if(miniPlayback && published.none { it.id==selected.id }) closeMini()
                remoteCatalogAvailable = true
                catalogStatus = "live"
                val requested=if(awaitingRoute&&tab==1&&watchTarget==null)published.find{it.id==lastRouteId} else null
                val restored = requested ?: published.find { it.id == selected.id && it.id.isNotBlank() }
                    ?: published.find { it.title == recentlyWatched }
                    ?: published.first()
                val same=selected.id.isNotBlank()&&selected.id==restored.id
                if(requested!=null){tab=0;cinemaMode=lastRouteCinema}
                else if(tab==0&&!same){tab=1;cinemaMode=false}
                selected = restored
                episode = if(requested!=null)lastRouteEpisode.coerceIn(1,10000)
                    else if(same)episode.coerceIn(1,10000) else savedResumeEpisode(restored)
                awaitingRoute=false
                withContext(Dispatchers.IO) {
                    rememberPublicTitles(preferences, published, response.etag)
                }
            } else {
                // A successful empty response revokes the old catalog snapshot.
                catalog = emptyList()
                detailDrama=null
                closeMini()

                remoteCatalogAvailable = false
                catalogStatus = "empty"
                awaitingRoute=false
                if(tab==0){tab=1;cinemaMode=false}
                selected = noSelection
                episode = 1
                withContext(Dispatchers.IO) { clearCachedPublicTitles(preferences) }
            }
        }
    }
    // Warm only the first few visible posters, and only on unmetered connectivity.
    // The request cache is shared with AsyncImage; cancelling Home cancels pending work.
    LaunchedEffect(catalog, tab, homeSearchExpanded,accountForeground) {
        if (accountForeground && tab == 1 && !homeSearchExpanded && catalog.isNotEmpty()) {
            delay(CinemaInstantPolicy.POSTER_DEFER_MS) // Prioritize visible artwork before warming below-the-fold tiles.
            val network = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val active = network.activeNetwork
            val capabilities = active?.let { network.getNetworkCapabilities(it) }
            val validated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            if (NetworkBudgetPolicy.shouldWarmPosters(
                    homeVisible = tab == 1, searchExpanded = homeSearchExpanded,
                    validatedNetwork = validated, metered = network.isActiveNetworkMetered
                )) {
                val constrained=(context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice
                if(constrained)return@LaunchedEffect
                val warmups = catalog.drop(1).take(HyperFluidPolicy.posterWarmCount(constrained)).mapNotNull { it.posterUrl }.map { poster ->
                    context.imageLoader.enqueue(
                        ImageRequest.Builder(context).data(posterVariant(poster, 320)).size(320, 480)
                            .precision(Precision.INEXACT).allowHardware(false).build()
                    )
                }
                try { awaitCancellation() } finally { warmups.forEach { it.dispose() } }
            }
        }
    }
    var streamRefresh by remember(selected.id,episode) { mutableIntStateOf(0) }
    var streamLoading by remember { mutableStateOf(false) }
    var streamFailure by remember(selected.id,episode){mutableStateOf("Connecting to the streaming service…")}
    val accessNeeded=remember(accountKey){mutableStateMapOf<String,Int>()}
    var lockedEpisode by remember(selected.id,episode) { mutableStateOf(false) }
    var protectedMedia by remember(selected.id,episode) { mutableStateOf(false) }
    // Launch playback requests only while the Watch surface is actually shown.
    // Opening the app, searching, viewing details, or entering Library costs
    // zero /v1/play requests. Episode links remain short lived and uncached.
    LaunchedEffect(selected.id, episode, streamRefresh, playbackActive) {
        if (!NetworkBudgetPolicy.shouldResolveEpisode(playbackActive, selected.id)) {
            episodeUrl = null
            resolvedStreamKey = null
            nextEpisodeUrl = null
            streamLoading = false
            return@LaunchedEffect
        }
        episodeUrl = null
        resolvedStreamKey = null
        nextEpisodeUrl = null
        nextEpisodeFetchedAtMs = 0L
        streamLoading = true
        lockedEpisode=false
        protectedMedia=false
        val seriesId = selected.id
        val currentEpisode = episode
        val warm = prefetchedEpisode
        val resolved = if (
            EpisodeTransitionPolicy.reusableLink(seriesId,currentEpisode,warm?.first,warm?.second,android.os.SystemClock.elapsedRealtime(),prefetchedAtMs,streamRefresh!=0)
        ) {
            prefetchedEpisode = null
            EpisodeAccessResult(url=warm!!.third)
        } else {
            suspend fun resolve():EpisodeAccessResult=try{withContext(Dispatchers.IO){fetchEpisodeAccess(context,seriesId,currentEpisode)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:java.io.IOException){EpisodeAccessResult(retryable=true)}catch(_:Exception){EpisodeAccessResult()}
            val first=resolve()
            if(first.retryable&&!first.locked){delay(EffortlessCinemaPolicy.RETRY_DELAY_MS);resolve()}else first
        }
        // LaunchedEffect cancellation discards responses when changing titles
        // or tabs; a previous video's source must never flash on this surface.
        streamFailure=resolved.failure
        lockedEpisode=resolved.locked
        if(resolved.locked)accessNeeded[seriesId]=currentEpisode
        else if(resolved.url!=null && accessNeeded[seriesId]==currentEpisode)accessNeeded.remove(seriesId)
        protectedMedia=resolved.protectedMedia
        if (resolved.url != null) {
            episodeUrl = resolved.url
            resolvedStreamKey = seriesId to currentEpisode
        }
        streamLoading = false
        // Do not eagerly resolve the next episode here. The actual player asks
        // for it only near the final 35 seconds, conserving requests and
        // avoiding tokens that expire before viewers finish a long episode.
    }
    // Cancel resolution on route or episode changes; do not retain in-flight jobs from an older story.
    DisposableEffect(selected.id,episode,playbackActive){
        onDispose{prefetchJob?.cancel();prefetchJob=null}
    }
    var nextPrefetchAttemptAt by remember(selected.id,episode){mutableLongStateOf(-1L)}
    fun prepareNextEpisode() {
        val seriesId=selected.id
        val currentEpisode=episode
        val existing=prefetchedEpisode
        if(!playbackActive||seriesId.isBlank()||prefetchJob?.isActive==true)return
        val nextNumber=nextPublishedEpisode()?:return
        if(EpisodeTransitionPolicy.reusableLink(seriesId,nextNumber,existing?.first,existing?.second,android.os.SystemClock.elapsedRealtime(),prefetchedAtMs,false))return
        val attemptAt=android.os.SystemClock.elapsedRealtime()
        if(nextPrefetchAttemptAt>=0L&&attemptAt-nextPrefetchAttemptAt<15_000L)return
        nextPrefetchAttemptAt=attemptAt
        prefetchJob=appScope.launch{
            try{
                val refreshed=withContext(Dispatchers.IO){fetchEpisodeAccess(context,seriesId,nextNumber).let{if(it.protectedMedia)null else it.url}}
                if(refreshed!=null&&selected.id==seriesId&&episode==currentEpisode&&playbackActive){
                    nextEpisodeUrl=refreshed
                    nextEpisodeFetchedAtMs=android.os.SystemClock.elapsedRealtime()
                    prefetchedEpisode=Triple(seriesId,nextNumber,refreshed)
                    prefetchedAtMs=nextEpisodeFetchedAtMs
                }
            }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){}
        }
    }
    var saved by remember { mutableStateOf(preferences.getStringSet("saved_titles", emptySet())?.toSet() ?: emptySet()) }
    LaunchedEffect(tab,showProfile,catalog,viewingHistory,saved,accountForeground,catalogRefreshRequest){
        if(accountForeground&&(tab==2||tab==4||showProfile)){
            val relevant=catalog.filter{it.id.isNotBlank()&&(it.title in saved||it.title in viewingHistory||preferences.getStringSet("watched_"+it.title,emptySet()).orEmpty().isNotEmpty())}.take(16)
            for(drama in relevant){
                if(EffortlessCinemaPolicy.freshMetadata(android.os.SystemClock.elapsedRealtime(),episodeListFetchedAt[drama.id]))continue
                try{
                    val chapters=withContext(Dispatchers.IO){fetchPublishedChapters(drama.id)}
                    val numbers=chapters.map{it.number}
                    chapterCache[drama.id]=chapters.associateBy{it.number}
                    publishedEpisodeMap=publishedEpisodeMap+(drama.id to numbers)
                    if(numbers.isNotEmpty())episodeListFetchedAt[drama.id]=android.os.SystemClock.elapsedRealtime()
                }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){}
            }
        }
    }

    val libraryNotices=remember{SnackbarHostState()}
    LaunchedEffect(tab){if(tab!=2)libraryNotices.currentSnackbarData?.dismiss()}
    val feedbackView=androidx.compose.ui.platform.LocalView.current
    var pendingSaved by remember { mutableStateOf(setOf<String>()) }
    fun setSavedLocal(title:String,active:Boolean) {
        saved=if(active)saved+title else saved-title
        preferences.edit().putStringSet("saved_titles",saved).apply()
    }
    fun requestSaved(drama:Drama,active:Boolean,chapter:Int=1){
        if(accountKey==null){requireAccount();return}
        if(drama.title in pendingSaved)return
        if(drama.id.isBlank()){setSavedLocal(drama.title,active);return}
        pendingSaved=pendingSaved+drama.title
        appScope.launch{
            try{
                val confirmed=libraryMutex.withLock{ViewerLibraryApi.save(accountKey,drama.id,active)}
                setSavedLocal(drama.title,confirmed)
                preferences.edit().putBoolean("social_saved_migrated_"+drama.id,true).apply()
                feedbackView.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                if(tab==2 && !confirmed && detailDrama==null){
                    libraryNotices.currentSnackbarData?.dismiss()
                    appScope.launch{
                        val action=libraryNotices.showSnackbar("Removed from Saved","Undo",duration=SnackbarDuration.Short)
                        if(action==SnackbarResult.ActionPerformed && drama.title !in saved && catalog.any{it.id==drama.id})
                            requestSaved(drama,true,chapter)
                    }
                }else android.widget.Toast.makeText(context,if(confirmed)"Saved to your library" else "Removed from library",android.widget.Toast.LENGTH_SHORT).show()
            }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){
                android.widget.Toast.makeText(context,"Save not confirmed. Try again.",android.widget.Toast.LENGTH_SHORT).show()
            }finally{pendingSaved=pendingSaved-drama.title}
        }
    }
    fun toggleSaved(title:String){
        if(accountKey==null){requireAccount();return}
        val drama=catalog.find{it.title==title}
        if(drama==null)setSavedLocal(title,title !in saved)
        else requestSaved(drama,title !in saved,if(drama.id==selected.id)episode else 1)
    }
    // Keep old guest bookmarks local; account ownership is never inferred from a device.
    var lastLibrarySync by remember(accountKey){mutableLongStateOf(-1L)}
    val catalogIdentity=remember(catalog){catalog.map{it.id to it.episodes}}
    LaunchedEffect(accountKey,catalogIdentity,remoteCatalogAvailable,accountForeground,tab){
        if(accountKey!=null&&accountForeground&&remoteCatalogAvailable){
            val now=android.os.SystemClock.elapsedRealtime()
            if(!CinemaInstantPolicy.syncDue(now,lastLibrarySync))return@LaunchedEffect
            delay(CinemaInstantPolicy.LIBRARY_DEFER_MS)
            try{
                libraryMutex.withLock{
                    if(!CinemaInstantPolicy.syncDue(android.os.SystemClock.elapsedRealtime(),lastLibrarySync))return@withLock
                    val snapshot=ViewerLibraryApi.snapshot(accountKey)
                    val titles=catalog.filter{it.id.isNotBlank()}.associateBy{it.id}
                    saved=snapshot.saved.mapNotNull{titles[it]?.title}.toSet()
                    viewingHistory=snapshot.history.mapNotNull{titles[it.series]?.title}.distinct().take(12)
                    recentlyWatched=viewingHistory.firstOrNull().orEmpty()
                    val edit=preferences.edit().putStringSet("saved_titles",saved).putString("viewing_history",viewingHistory.joinToString("|")).putString("recently_watched",recentlyWatched)
                    snapshot.history.forEach{entry->titles[entry.series]?.let{edit.putInt("episode_"+it.title,entry.episode)}}
                    val completed=snapshot.completed.groupBy{it.series}
                    titles.values.forEach{drama->edit.putStringSet("watched_"+drama.title,completed[drama.id].orEmpty().map{it.episode.toString()}.toSet())}
                    edit.apply()
                    libraryCompletionRevision++
                    lastLibrarySync=android.os.SystemClock.elapsedRealtime()
                }
            }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){}
        }
    }
    val immersive=tab==0&&cinemaMode&&!pipMode&&accountForeground&&!showEpisodes&&detailDrama==null&&!showAccountSignature&&!showNotifications&&!showProfile&&!identityPrompt
    DisposableEffect(activity,immersive){
        val window=activity.window
        val controller=androidx.core.view.WindowCompat.getInsetsController(window,window.decorView)
        val bars=androidx.core.view.WindowInsetsCompat.Type.systemBars()
        val originalBehavior=controller.systemBarsBehavior
        if(immersive){controller.systemBarsBehavior=androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE;controller.hide(bars)}
        onDispose{if(immersive){controller.show(bars);controller.systemBarsBehavior=originalBehavior}}
    }
    // Predictable Android Back: exit fullscreen first, then return to Home instead
    // of closing the app and losing the user's place in the current episode.
    BackHandler(enabled = tab == 0 && !showEpisodes && detailDrama == null && !pipMode) { minimizeCinema() }
    BackHandler(
        enabled = tab!=0 && !pipMode && !cinemaMode && !showEpisodes && detailDrama == null && !confirmClearHistory &&
            (tab != 1 || homeSearchExpanded || discoverBrowse || selectedTab!="Home")
    ) {
        if (tab == 1) {
            homeSearchExpanded = false
            discoverBrowse = false
            categoryOpen = false
            discoverQuery = ""
            discoverGenre = "All"
            discoverMood = "All"
            discoverSort = "Featured"
            discoverOnlySaved = false
            discoverOnlyUnwatched = false
        } else {
            tab = 1
        }
    }
    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text("Clear viewing history?") },
            text = { Text(if(accountKey==null)"This removes the recently watched list on this device. Saved dramas and completed episode records will remain." else "This clears recent history across your account. Saved dramas and completed episodes remain.") },
            confirmButton = {
                AddisTextButton(onClick = {
                    appScope.launch{
                        try{
                            libraryMutex.withLock{
                                if(accountKey!=null)ViewerLibraryApi.clearHistory(accountKey)
                                viewingHistory=emptyList();recentlyWatched=""
                                preferences.edit().remove("viewing_history").remove("recently_watched").apply()
                            }
                        }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){android.widget.Toast.makeText(context,"History could not be cleared. Try again.",android.widget.Toast.LENGTH_SHORT).show()}
                        finally{confirmClearHistory=false}
                    }
                }) { Text("Clear history") }
            },
            dismissButton = { AddisTextButton(onClick = { confirmClearHistory = false }) { Text("Keep history") } }
        )
    }
    Box { // All screens and dialogs now inherit the single root AddisReelTheme.
        if(showCreatorGateway){
            CreatorGateway(onClose={showCreatorGateway=false},onOwnerSignedIn={ownerAuthorized=true;showCreatorGateway=false;context.startActivity(Intent(context,CreatorStudioActivity::class.java))})
        }
        if(identityPrompt){
            ModalBottomSheet(onDismissRequest={identityPrompt=false},containerColor=AddisColors.background,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
                Column(Modifier.fillMaxWidth().padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)){
                    OriginRibbon(Modifier.size(60.dp),1f)
                    Text("Your cinema. Your world.",style=AddisType.headline)
                    Text("Create a free account to save stories and join the conversation.",style=AddisType.description,color=AddisColors.textSecondary,textAlign=TextAlign.Center)
                    PaymentPrimaryButton("Create free account",{identityPrompt=false;accountMode="create";showAccountSignature=true})
                    OutlinedButton(onClick={identityPrompt=false;accountMode="signin";showAccountSignature=true},modifier=Modifier.fillMaxWidth()){Text("Sign in")}
                    TextButton(onClick={identityPrompt=false}){Text("Maybe later")}
                }
            }
        }
        if(showOwnerAccess){
            OwnerAccessDialog(onClose={showOwnerAccess=false},onAuthorized={
                ownerAuthorized=true;showOwnerAccess=false
                context.startActivity(Intent(context,CreatorStudioActivity::class.java).putExtra(CreatorStudioActivity.EXTRA_INITIAL_ROUTE,"/admin/creators"))
            })
        }
        if(showAccountSignature){
            androidx.compose.ui.window.Dialog(onDismissRequest={showAccountSignature=false},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false,securePolicy=androidx.compose.ui.window.SecureFlagPolicy.SecureOn)){
                OriginAccountScreen(ownerAuthorized=ownerAuthorized,onOwnerChanged={ownerAuthorized=it},onViewerChanged={},onGuest={showAccountSignature=false},onBack={showAccountSignature=false},initialMode=accountMode,onAuthenticated={showAccountSignature=false})
            }
        }
        if(showProfile){
            val profileStories=catalog.filter{it.id.isNotBlank()}.distinctBy{it.id}.map{drama->
                PersonalCinemaPolicy.Story(drama.id,drama.title,drama.genre,drama.episodes,preferences.getStringSet("watched_"+drama.title,emptySet())?.toSet().orEmpty(),drama.title in saved,drama.title in viewingHistory,publishedEpisodeMap[drama.id])
            }
            ModalBottomSheet(onDismissRequest={showProfile=false},containerColor=AddisColors.background,
                sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    CinemaSheetHeading("My profile","Your personal cinema",onClose={showProfile=false})
                    PersonalCinemaHeader(personalName,PersonalCinemaPolicy.insights(profileStories),
                        onName={name->if(profileUsername.isBlank()){personalName=name;profilePrefs.edit().putString("display_name",name).apply()}},avatar=avatarChoice,photo=profilePhoto,photoRevision=avatarRevision,nameLocked=profileUsername.isNotBlank(),onAvatar={choice->avatarChoice=choice;avatarRevision++;profilePrefs.edit().putString("avatar",choice).apply()},
                        onSaved={showProfile=false;navigateLibrary("Saved")},onCompleted={showProfile=false;navigateLibrary("Completed")},
                        onContinue={showProfile=false;navigateLibrary("Continue")},onHistory={showProfile=false;navigateLibrary("History")},accountConnected=accountKey!=null)
                    PaymentPrimaryButton(if(accountKey!=null)"Manage account" else "Sign in or secure your account",{showProfile=false;openSettings("account")})
                    AddisTextButton(onClick={showProfile=false;openSettings("privacy")}){Text("Privacy and security")}
                }
            }
        }
        if(showNotifications){
            ReleaseInboxSheet(inbox=inbox,enabled=releaseAlerts,status=catalogStatus,
                titles=catalog.filter{it.id.isNotBlank()}.associate{it.id to it.title},
                savedIds=catalog.filter{it.title in saved}.map{it.id}.toSet(),
                onDismiss={showNotifications=false},onRefresh={refreshCatalog()},
                onMarkRead={inbox=ReleaseInbox.markRead(preferences,inbox)},
                onToggle={updateReleaseAlerts(it)},
                onPremieres={showNotifications=false;navigatePremium(0)},
                onStory={id->catalog.find{it.id==id}?.let{showNotifications=false;detailDrama=it}})
        }
        detailDrama?.let { drama ->
            val watched=preferences.getStringSet("watched_" + drama.title, emptySet())?.toSet().orEmpty()
            val actual=publishedEpisodeMap[drama.id] ?: if(drama.id.isBlank()) EpisodeNumbers(drama.episodes) else emptyList()
            val watchedCount=actual.count{it.toString() in watched}
            val finished=actual.isNotEmpty() && watchedCount==actual.size
            val resume=PlaybackPolicy.publishedResumeEpisode(preferences.getInt("episode_"+drama.title,1),actual,watched)
            val first=actual.firstOrNull()
            val crimson=originAccent()
            val hasLock=accessNeeded[drama.id]==(if(finished)first else resume)
            val chapters=chapterCache[drama.id].orEmpty()
            ModalBottomSheet(onDismissRequest={detailDrama=null},containerColor=AddisColors.background,
                shape=RoundedCornerShape(topStart=24.dp,topEnd=24.dp),
                sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
                dragHandle={BottomSheetDefaults.DragHandle(color=AddisColors.textMuted.copy(alpha=.6f))}) {
                LazyColumn(contentPadding=PaddingValues(start=16.dp,end=16.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    item {
                        SignatureDetailArt(drama.title,drama.genre,drama.posterUrl,actual.size.takeIf{it>0}?:drama.episodes){detailDrama=null}
                    }
                    item {
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
                            Button(onClick={selectDrama(drama);selectEpisode(if(finished)first?:resume else resume);detailDrama=null;tab=0},
                                enabled=first!=null,modifier=Modifier.weight(1f).heightIn(min=48.dp),shape=RoundedCornerShape(10.dp),
                                colors=ButtonDefaults.buttonColors(containerColor=OriginActionRed,contentColor=Color.White),
                                contentPadding=PaddingValues(horizontal=12.dp,vertical=10.dp)){
                                Icon(if(hasLock)Icons.Default.Lock else if(finished)Icons.Default.Replay else Icons.Default.PlayArrow,null,modifier=Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if(first==null)"View episodes" else SignaturePolicy.spotlight(
                                    resume.takeIf{watchedCount>0||resume!=first||drama.title in viewingHistory},finished,hasLock),
                                    style=AddisType.action)
                            }
                            OutlinedIconButton(enabled=drama.title !in pendingSaved,onClick={toggleSaved(drama.title)},modifier=Modifier.size(48.dp),shape=RoundedCornerShape(10.dp)){
                                Icon(if(drama.title in saved)Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    if(drama.title in saved)"Remove from saved" else "Save series",tint=AddisColors.textPrimary,modifier=Modifier.size(21.dp))
                            }
                            OutlinedIconButton(onClick={
                                val share=Intent(Intent.ACTION_SEND).apply{type="text/plain";putExtra(Intent.EXTRA_TEXT,"Discover ${drama.title} on AddisReel — ${drama.genre}, ${drama.episodes} short episodes.")}
                                context.startActivity(Intent.createChooser(share,"Share this drama"))
                            },modifier=Modifier.size(48.dp),shape=RoundedCornerShape(10.dp)){
                                Icon(Icons.Default.Share,"Share drama",tint=AddisColors.textPrimary,modifier=Modifier.size(21.dp))
                            }
                        }
                    }
                    if(accountKey!=null&&actual.isNotEmpty())item {
                        val chapter=if(resume in actual)resume else actual.first()
                        key(drama.id,chapter){StudioAudienceCard(drama.id,chapter)}
                    }
                    if(drama.description.isNotBlank()) item {
                        var expanded by androidx.compose.runtime.saveable.rememberSaveable(drama.id){mutableStateOf(false)}
                        Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                            Text("Synopsis",style=AddisType.action,color=AddisColors.textPrimary)
                            Text(drama.description,style=AddisScript.style(drama.description,AddisType.description),color=AddisColors.textSecondary,
                                maxLines=if(expanded)Int.MAX_VALUE else 3,overflow=TextOverflow.Ellipsis,modifier=Modifier.clickable{expanded=!expanded})
                            if(drama.description.length>120) Text(if(expanded)"Show less" else "Read more",style=AddisType.action,
                                color=AddisColors.textPrimary,modifier=Modifier.clickable{expanded=!expanded}.padding(vertical=5.dp))
                        }
                    }
                    item {
                        HorizontalDivider(color=AddisColors.border.copy(alpha=.20f))
                        Spacer(Modifier.height(14.dp))
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Text("Episodes",style=AddisType.subtitle,color=AddisColors.textPrimary,modifier=Modifier.weight(1f))
                            Text(if(finished)"Completed" else if(actual.isEmpty())"" else "$watchedCount / ${actual.size} watched",
                                color=AddisColors.textMuted,style=AddisType.caption)
                        }
                        if(actual.isNotEmpty()&&watchedCount>0){
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(progress={watchedCount.toFloat()/actual.size},modifier=Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(50)),
                                color=crimson,trackColor=AddisColors.border.copy(alpha=.25f))
                        }
                    }
                    if(detailFailure==drama.id || actual.isEmpty()) item {
                        val loading=detailFailure!=drama.id && drama.id !in publishedEpisodeMap
                        if(loading)LinearProgressIndicator(Modifier.fillMaxWidth(),color=crimson)
                        else Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Text(if(detailFailure==drama.id)"Couldn’t refresh episodes." else "No episodes available.",
                                modifier=Modifier.weight(1f),style=AddisType.description)
                            TextButton(onClick={episodeListFetchedAt.remove(drama.id);detailRequest++}){Text("Retry")}
                        }
                    }
                    items(actual,key={it}) { number ->
                        SignatureChapter(chapters[number]?:SignatureEpisode(number,"",0),
                            number.toString() in watched,!finished&&number==resume,accessNeeded[drama.id]==number){
                            selectDrama(drama)
                            selectEpisode(number)
                            detailDrama=null
                            tab=0
                        }
                    }
                }
            }
        }
        if (showEpisodes) {
            ModalBottomSheet(
                onDismissRequest = { showEpisodes = false },
                containerColor = AddisColors.surface,
                shape=RoundedCornerShape(topStart=28.dp,topEnd=28.dp),
                sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
                dragHandle = { BottomSheetDefaults.DragHandle(color = Gold) }
            ) {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal=16.dp)){
                val columns=if(maxWidth>=520.dp)6 else if(LocalDensity.current.fontScale>=1.5f||maxWidth<280.dp)3 else 4
                val published=publishedEpisodeMap[selected.id].orEmpty()
                val episodeRows=remember(published,columns){published.chunked(columns)}
                val episodeListState=rememberLazyListState()
                LaunchedEffect(published,columns,episode){
                    if(published.isNotEmpty())episodeListState.scrollToItem(ImmersionPolicy.episodeRow(published,episode,columns))
                }
                Column(Modifier.fillMaxWidth().heightIn(max=maxHeight)) {
                    CinemaSheetHeading("Episodes",selected.title,onClose={showEpisodes=false})
                    if(published.isEmpty())TextButton(onClick={episodeListFetchedAt.remove(selected.id);detailRequest++}){Text("Reload episodes")}
                    else Text(PlaybackPolicy.episodeCountLabel(published.size),color=AddisColors.textSecondary,style=AddisType.caption)
                    // Only completed episodes count as watched; jumping ahead is not completion.
                    val watchedEpisodes = preferences.getStringSet("watched_" + selected.title, emptySet())?.toSet().orEmpty()
                    val watchedCount = watchedEpisodes.count { number -> number.toIntOrNull()?.let { it in numbersFor(selected) } == true }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Watched $watchedCount · Playing EP $episode", color = AddisColors.textSecondary, fontSize = AddisTypeSize.caption)
                        Spacer(Modifier.weight(1f))
                        Text("${PlaybackPolicy.completedPercent(watchedCount, numbersFor(selected).size)}%", color = Gold, fontSize = AddisTypeSize.caption)
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { (watchedCount.toFloat() / numbersFor(selected).size.coerceAtLeast(1)).coerceIn(0f,1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = OriginBrightRed,
                        trackColor = AddisColors.border
                    )
                    Spacer(Modifier.height(14.dp))
                    LazyColumn(
                        state=episodeListState,
                        modifier = Modifier.fillMaxWidth().weight(1f,fill=false),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(episodeRows,key={it.first()}) { numbers ->
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                numbers.forEach{number->
                                    val active=number==episode
                                    val needsAccess=accessNeeded[selected.id]==number
                                    val watched=number.toString() in watchedEpisodes
                                    val episodeKey=selected.id.ifBlank{selected.title}+"_episode_"+number
                                    val playbackPrefs=playbackPreferences
                                    val resumeFraction=CinemaCompletionPolicy.episodeProgress(watched,playbackPrefs.getLong("position_"+episodeKey,0L),playbackPrefs.getLong("duration_"+episodeKey,0L))
                                    Surface(onClick={selectEpisode(number);showEpisodes=false},modifier=Modifier.weight(1f).heightIn(min=64.dp),shape=RoundedCornerShape(14.dp),color=if(active)originAccent().copy(alpha=.15f) else AddisColors.surface,border=BorderStroke(1.dp,if(active)originAccent() else AddisColors.border.copy(alpha=.18f))){
                                        Column(Modifier.padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)){
                                            Icon(if(needsAccess)Icons.Default.Lock else if(active)Icons.Default.PlayCircle else if(watched)Icons.Default.CheckCircle else Icons.Default.Movie,if(needsAccess)"Locked" else if(active)"Now playing" else if(watched)"Watched" else "Unwatched",tint=if(active)originAccent() else if(watched)AddisColors.success else AddisColors.textSecondary,modifier=Modifier.size(18.dp))
                                            Text("$number",style=MaterialTheme.typography.titleMedium,color=AddisColors.textPrimary)
                                            Text(if(needsAccess)"Locked" else if(active)"Now playing" else if(watched)"Watched" else if(resumeFraction>0f)"Resume" else "Episode",style=AddisType.caption,color=AddisColors.textSecondary,maxLines=1)
                                            LinearProgressIndicator(progress={resumeFraction},modifier=Modifier.fillMaxWidth().height(2.dp),color=OriginBrightRed,trackColor=AddisColors.border)
                                        }
                                    }
                                }
                                repeat(columns-numbers.size){Spacer(Modifier.weight(1f))}
                            }
                        }
                    }
                }
                }
            }
        }
        Scaffold(containerColor=AddisColors.background,snackbarHost={if(tab==2)SnackbarHost(libraryNotices)},topBar={
            if (!pipMode && !(tab==0 && cinemaMode)) {
                Column(Modifier.fillMaxWidth().statusBarsPadding()) {
                    TitaniumViewerHeader(
                        searching=tab==1 && homeSearchExpanded,
                        onSearch={
                            if(tab==1 && homeSearchExpanded){clearDiscovery();discoverGenre="All";discoverSort="Featured";discoverOnlySaved=false;discoverOnlyUnwatched=false}
                            else{tab=1;cinemaMode=false;homeSearchExpanded=true}
                        },
                        onPremium={navigatePremium(0)}
                    )
                    // Shared Origin Titanium content navigation, independent of the search UI.
                    androidx.compose.animation.AnimatedVisibility(visible=tab==1&&(discoverBrowse||selectedTab!="Home")&&!keyboardVisible&&!homeSearchExpanded&&(dockVisible||keepDock)){
                        Row(Modifier.fillMaxWidth().background(AddisColors.background).horizontalScroll(rememberScrollState())
                            .padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),
                            verticalAlignment=Alignment.CenterVertically){
                            listOf("Home","For You","Rankings","Category","Upcoming").forEach{label->
                                EditorialDiscoveryTab(label,selectedTab==label){selectDiscoveryTab(label)}
                            }
                        }
                    }
                }
            }
        }, bottomBar={
            if (!pipMode && !(tab==0 && cinemaMode)) TitaniumViewerDock(
                unread=inbox.any{!it.read},
                route=when(tab){0->2;1->if(homeSearchExpanded||discoverBrowse||selectedTab!="Home")1 else 0;3->if(premiumSection==0)2 else 3;else->3},
                visible=(dockVisible||keepDock||tab==0||tab==3||tab==4)&&!keyboardVisible,
                onNavigate={route->
                    cinemaMode=false;dockVisible=true
                    when(route){
                        0->{tab=1;clearDiscovery();discoverGenre="All";discoverSort="Featured";discoverOnlySaved=false;discoverOnlyUnwatched=false}
                        1->{tab=1;clearDiscovery();discoverBrowse=true;discoverGenre="All";discoverSort="Featured";discoverOnlySaved=false;discoverOnlyUnwatched=false}
                        2->navigatePremium(0)
                        3->{tab=4;showProfile=false}
                    }
                }
            )
        }) { padding ->
            // Keep tablet UI centered and readable rather than stretching cards,
            // captions and player controls edge-to-edge across huge widths.
            val ambientBase = AddisColors.background
            val ambientMiddle = lerp(ambientBase, AddisColors.accent, if (AddisColors.current.isDark) .015f else .02f)
            val ambient = remember(ambientBase,ambientMiddle) { Brush.verticalGradient(listOf(ambientBase,ambientMiddle,ambientBase)) }
            Box(Modifier.fillMaxSize().padding(padding).background(if(tab==0) Brush.verticalGradient(listOf(AddisCinema.playerBackground,AddisCinema.playerBackground)) else ambient), contentAlignment = Alignment.TopCenter) {
                val motionRoute = if(tab==1 && (homeSearchExpanded||discoverBrowse)) 5 else tab
                val pageMotion = rememberTitaniumPageMotion(motionRoute,tab!=0)
                Column(Modifier.widthIn(max = 840.dp).fillMaxWidth().fillMaxHeight()) {
                    if(!fullPlayer)Column(Modifier.weight(1f).fillMaxWidth().then(pageMotion)) {
                    when(tab) {
                    0 -> Unit
                    1 -> {
                        if(catalog.isEmpty()){
                            CatalogSurface(catalogStatus){catalogStatus="loading";refreshCatalog()}
                        }else{
                        if(!remoteCatalogAvailable)Row(Modifier.fillMaxWidth().background(AddisColors.surface).padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically){
                            Text(if(catalogStatus=="offline")"Showing the last available catalog" else "Checking for new episodes…",style=AddisType.caption,color=AddisColors.textSecondary,modifier=Modifier.weight(1f).padding(vertical=10.dp))
                            if(catalogStatus=="offline")TextButton(onClick={catalogStatus="loading";refreshCatalog()}){Text("Retry",color=originAccent())}
                        }

                        val genres = remember(catalog) { listOf("All") + catalog.map { it.genre }.distinct() }
                        val moods=remember(catalog){CinemaIntelligence.availableMoods(catalog.map{it.genre to it.description})}
                        LaunchedEffect(genres,moods) { if (discoverGenre !in genres) discoverGenre = "All";if(discoverMood!="All"&&discoverMood !in moods)discoverMood="All" }
                        val catalogByTitle=remember(catalog){catalog.distinctBy{it.title}.associateBy{it.title}}
                        val historyIndices=remember(viewingHistory){viewingHistory.withIndex().associate{it.value to it.index}}
                        val matches = remember(catalog,discoverOnlySaved,discoverOnlyUnwatched,saved,libraryCompletionRevision,publishedEpisodeMap,discoverGenre,discoverMood,discoverQuery){catalog.filter { drama ->
                            (!discoverOnlySaved || drama.title in saved) &&
                                (!discoverOnlyUnwatched || !PlaybackPolicy.isFullyWatched(preferences.getStringSet("watched_" + drama.title, emptySet())?.toSet().orEmpty(),numbersFor(drama))) &&
                                (discoverGenre == "All" || drama.genre == discoverGenre) &&
                                CinemaIntelligence.matchesMood(discoverMood,drama.genre,drama.description) &&
                                CinemaIntelligence.matches(discoverQuery,drama.title,drama.genre,drama.description)
                        }}
                        val favoriteGenres = remember(catalogByTitle,viewingHistory,saved,preferredGenres,personalizedDiscovery){
                            if(!personalizedDiscovery)emptyMap() else CinemaIntelligence.genreAffinity(viewingHistory.mapNotNull{catalogByTitle[it]?.genre},saved.sorted().mapNotNull{catalogByTitle[it]?.genre},preferredGenres)
                        }
                        // Recommendations use only local history, completion and bookmarks.
                        // No personal viewing data is transmitted to the catalog API.
                        val recommendationOrder = remember(catalog, viewingHistory, saved, libraryCompletionRevision,personalizedDiscovery,preferredGenres,publishedEpisodeMap) {
                            if(!personalizedDiscovery)catalog.map{it.id.ifBlank{it.title}}.withIndex().associate{it.value to it.index} else DiscoveryRanker.recommend(
                                catalog.map { drama ->
                                    DiscoveryRanker.Signal(
                                        key = drama.id.ifBlank { drama.title },
                                        genre = drama.genre,
                                        saved = drama.title in saved,
                                        completed = PlaybackPolicy.isFullyWatched(
                                            preferences.getStringSet("watched_" + drama.title, emptySet())?.toSet().orEmpty(),
                                            numbersFor(drama)
                                        ),
                                        historyIndex = historyIndices[drama.title] ?: -1
                                    )
                                }, favoriteGenres
                            ).withIndex().associate { it.value to it.index }
                        }
                        val personalized = remember(catalog,recommendationOrder){catalog.sortedBy { drama ->
                            recommendationOrder[drama.id.ifBlank { drama.title }] ?: Int.MAX_VALUE
                        }}
                        val featuredTitles = remember(personalized){personalized.take(10)}
                        val filtered = remember(matches,discoverSort,recommendationOrder,historyIndices,discoverQuery){when (discoverSort) {
                            "A–Z" -> matches.sortedBy { it.title }
                            "Most episodes" -> matches.sortedByDescending { it.episodes }
                            "For You" -> matches.sortedBy { drama ->
                                recommendationOrder[drama.id.ifBlank { drama.title }] ?: Int.MAX_VALUE
                            }
                            "Recently watched" -> matches.sortedWith(compareBy { drama ->
                                historyIndices[drama.title] ?: Int.MAX_VALUE
                            })
                            else -> if(discoverQuery.isNotBlank())matches.sortedByDescending{CinemaIntelligence.score(discoverQuery,it.title,it.genre,it.description)} else matches
                        }}
                        // Never show a blank Continue Watching row when every visited story is finished.
                        // The revision invalidates this list immediately after playback reaches the end.
                        val unfinishedHistory = remember(viewingHistory,catalogByTitle,libraryCompletionRevision,publishedEpisodeMap){viewingHistory
                            .mapNotNull { title -> catalogByTitle[title] }
                            .distinctBy { it.id.ifBlank { it.title } }
                            .filter { drama ->
                                !PlaybackPolicy.isFullyWatched(
                                    preferences.getStringSet("watched_" + drama.title, emptySet())?.toSet().orEmpty(),
                                    numbersFor(drama)
                                )
                            }
                            .take(12)}
                        Column(Modifier.fillMaxSize()) {
                            // Editorial navigation: text tabs, not stacked outlined chips.
                            var filterMenu by remember { mutableStateOf(false) }
                            if(discoverBrowse || homeSearchExpanded || discoverQuery.isNotBlank()) {
                            Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                Row(Modifier.weight(1f).heightIn(min=48.dp).background(AddisColors.surface,RoundedCornerShape(15.dp)).border(1.dp,if(discoverQuery.isNotBlank())originAccent().copy(alpha=.65f) else AddisColors.border.copy(alpha=.24f),RoundedCornerShape(15.dp)).padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    Icon(Icons.Default.Search,null,tint=AddisColors.textSecondary,modifier=Modifier.size(19.dp))
                                    androidx.compose.foundation.text.BasicTextField(value=discoverQuery,onValueChange={discoverQuery=it.take(120);if(it.isNotBlank())homeSearchExpanded=true},singleLine=true,modifier=Modifier.weight(1f),textStyle=AddisType.description.copy(color=AddisColors.textPrimary),cursorBrush=androidx.compose.ui.graphics.SolidColor(OriginBrightRed),decorationBox={inner->
                                        Box{if(discoverQuery.isEmpty())Text("Find your next story",style=AddisType.description,color=AddisColors.textSecondary,maxLines=1,overflow=TextOverflow.Ellipsis);inner()}
                                    })
                                    if(discoverQuery.isNotEmpty())IconButton(onClick={discoverQuery=""},modifier=Modifier.size(48.dp)){Icon(Icons.Default.Clear,"Clear search",modifier=Modifier.size(18.dp))}
                                }
                                Box{
                                    IconButton(onClick={filterMenu=true},modifier=Modifier.size(48.dp)){Icon(Icons.Default.Sort,"Sort and filters",tint=if(discoverOnlySaved||discoverOnlyUnwatched||discoverMood!="All")Gold else AddisColors.textSecondary)}
                                    DropdownMenu(expanded=filterMenu,onDismissRequest={filterMenu=false}){
                                        Text("Sort by",style=AddisType.caption,color=AddisColors.textSecondary,modifier=Modifier.padding(horizontal=16.dp,vertical=8.dp))
                                        listOf("Featured","For You","A–Z","Most episodes","Recently watched").forEach{sort->
                                            DropdownMenuItem(text={Text((if(discoverSort==sort)"✓  " else "")+sort)},onClick={discoverSort=sort;categoryOpen=false;homeSearchExpanded=true;filterMenu=false})
                                        }
                                        HorizontalDivider()
                                        DropdownMenuItem(text={Text((if(discoverOnlySaved)"✓  " else "")+"Saved only")},onClick={discoverOnlySaved=!discoverOnlySaved;homeSearchExpanded=true;filterMenu=false})
                                        DropdownMenuItem(text={Text((if(discoverOnlyUnwatched)"✓  " else "")+"Not completed")},onClick={discoverOnlyUnwatched=!discoverOnlyUnwatched;homeSearchExpanded=true;filterMenu=false})
                                        if(moods.isNotEmpty()){HorizontalDivider();Text("Mood",style=AddisType.caption,modifier=Modifier.padding(horizontal=16.dp,vertical=8.dp));(listOf("All")+moods).forEach{mood->DropdownMenuItem(text={Text((if(discoverMood==mood)"✓  " else "")+mood)},onClick={discoverMood=mood;discoverGenre="All";homeSearchExpanded=true;filterMenu=false})}}
                                        HorizontalDivider()
                                        DropdownMenuItem(text={Text("Reset filters")},onClick={discoverGenre="All";discoverMood="All";discoverOnlySaved=false;discoverOnlyUnwatched=false;discoverSort="Featured";categoryOpen=false;filterMenu=false})
                                    }
                                }
                            }
                            }
                            if(selectedTab=="For You"&&personalizedDiscovery&&!keyboardVisible){
                                Text("Tune your recommendations",style=AddisType.caption,color=AddisColors.textSecondary,modifier=Modifier.padding(horizontal=14.dp))
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                    genres.filter{it!="All"&&it.isNotBlank()}.forEach{genre->
                                        FilterChip(selected=genre in preferredGenres,onClick={
                                            preferredGenres=if(genre in preferredGenres)preferredGenres-genre else preferredGenres+genre
                                            preferences.edit().putStringSet("cinema_preferred_genres",preferredGenres).apply()
                                        },label={Text(genre,maxLines=1)})
                                    }
                                    if(preferredGenres.isNotEmpty())TextButton(onClick={preferredGenres=emptySet();preferences.edit().remove("cinema_preferred_genres").apply()}){Text("Reset")}
                                }
                            }
                            if(categoryOpen||discoverGenre!="All")Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(20.dp)){
                                genres.forEach{genre->EditorialDiscoveryTab(genre,discoverGenre==genre){discoverGenre=genre;discoverMood="All";homeSearchExpanded=false}}
                            }
                            // Search results live in the scrolling grid, leaving room for the keyboard.

                            if(selectedTab=="Rankings")Text("Ranked by episode count",style=AddisType.caption,color=AddisColors.textSecondary,modifier=Modifier.padding(horizontal=12.dp,vertical=2.dp))
                            val gridColumns=if(LocalDensity.current.fontScale>=1.3f||androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp<340)2 else if(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp>=600)4 else 2
                            val editorial=DiscoveryLayout.isHome(selectedTab,discoverSort,discoverBrowse,homeSearchExpanded,discoverQuery,discoverOnlySaved,discoverOnlyUnwatched)
                            val shelves=remember(catalog,personalized,personalizedDiscovery){
                                linkedMapOf(
                                    "Trending Now" to catalog.filter{it.trend>0}.sortedByDescending{it.trend},
                                    "New Releases" to catalog.filter{it.released.isNotBlank()}.sortedByDescending{it.released},
                                    "Most Popular" to catalog.filter{it.likes>0}.sortedByDescending{it.likes},
                                    "Ethiopian Originals" to catalog.filter{it.original},
                                    (if(personalizedDiscovery)"Recommended For You" else "Explore the catalog") to personalized,
                                    "Free to Watch" to catalog.filter{it.free==it.episodes},
                                    "Romance" to catalog.filter{it.genre.contains("roman",true)},
                                    "Thriller & Suspense" to catalog.filter{it.genre.contains("thrill",true)||it.genre.contains("suspense",true)},
                                    "Comedy" to catalog.filter{it.genre.contains("comedy",true)}
                                ).filterValues{it.isNotEmpty()}
                            }
                            var shelf by remember{mutableStateOf("")}
                            if(editorial && shelf in shelves){
                                ModalBottomSheet(onDismissRequest={shelf=""},containerColor=AddisColors.background){
                                    LazyColumn(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                                        item{AddisSectionTitle(shelf)}
                                        items(shelves.getValue(shelf).chunked(gridColumns)){row->
                                            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                                row.forEach{film->SignaturePosterTile(film,null,Modifier.weight(1f),compact=true,bookmarked=film.title in saved){shelf="";detailDrama=film}}
                                                repeat(gridColumns-row.size){Spacer(Modifier.weight(1f))}
                                            }
                                        }
                                    }
                                }
                            }
                            val ranks=remember(filtered,discoverSort){if(discoverSort=="Most episodes")filtered.mapIndexed{i,d->d.id to i+1}.toMap() else emptyMap()}
                            val discoveryRows=remember(filtered,gridColumns,editorial){if(editorial) emptyList() else filtered.chunked(gridColumns)}
                            val revealedHomeItems=remember{mutableSetOf<String>()}
                            val revealHome=!homeSearchExpanded&&accountForeground
                            val finishedIds=remember(viewingHistory,catalogByTitle,libraryCompletionRevision,publishedEpisodeMap){
                                viewingHistory.mapNotNull{catalogByTitle[it]}.filter{drama->
                                    PlaybackPolicy.isFullyWatched(preferences.getStringSet("watched_"+drama.title,emptySet()).orEmpty(),numbersFor(drama))
                                }.map{it.id}.toSet()
                            }
                            val resumeByTitle=remember(viewingHistory,catalogByTitle,finishedIds,publishedEpisodeMap,libraryCompletionRevision){
                                viewingHistory.mapNotNull{title->catalogByTitle[title]?.takeUnless{it.id in finishedIds}?.let{title to savedResumeEpisode(it)}}.toMap()
                            }
                            LazyColumn(
                                state=homeListState,
                                modifier = Modifier.weight(1f).nestedScroll(dockScroll),
                                contentPadding = PaddingValues(horizontal=12.dp,vertical=8.dp),
                                verticalArrangement = Arrangement.spacedBy(20.dp)
                            ) {
                                if(editorial && featuredTitles.isNotEmpty()){
                                    item(key="featured-hero",contentType="featured") {
                                    key(featuredTitles.map { it.id }) {
                                        ImmersiveDiscoverHero(featuredTitles,saved,pendingSaved,resumes=resumeByTitle,finished=finishedIds,locks=accessNeeded,autoRotate=shelf.isEmpty()&&mainState.firstVisibleItemIndex==0&&!mainState.isScrollInProgress&&!showCreatorGateway&&!miniPlayback&&detailDrama==null&&!showNotifications&&!showProfile&&!showAccountSignature,
                                            onWatch={drama->selectDrama(drama);if(drama.id in finishedIds)selectEpisode(publishedEpisodeMap[drama.id]?.firstOrNull()?:1);tab=0},
                                            onDetails={detailDrama=it},
                                            onSave={drama->requestSaved(drama,drama.title !in saved,savedResumeEpisode(drama))})
                                    }
                                    }
                                }

                                if(discoverQuery.isNotBlank()||discoverOnlySaved||discoverOnlyUnwatched||discoverMood!="All")item { Text("${filtered.size} titles"+if(discoverMood!="All")" · $discoverMood" else "",style=AddisType.caption,color=AddisColors.textSecondary) }
                                if (filtered.isEmpty()) {
                                    item {
                                        Column(Modifier.fillMaxWidth().padding(AddisSpacing.section), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(Icons.Default.SearchOff, contentDescription = null, tint = Gold, modifier = Modifier.size(44.dp))
                                            Spacer(Modifier.height(12.dp))
                                            Text("No stories found", fontWeight = AddisTypeWeight.strong, fontSize = AddisTypeSize.title, lineHeight = AddisLineHeight.headline)
                                            Text("Try a different title, genre, or filter.", color = AddisColors.textSecondary, fontSize = AddisTypeSize.bodySmall, lineHeight = AddisLineHeight.description, textAlign = TextAlign.Center)
                                            AddisTextButton(onClick = { discoverQuery = ""; discoverGenre = "All"; discoverMood="All"; discoverOnlySaved = false; discoverOnlyUnwatched = false; discoverSort = "Featured"; categoryOpen=false; homeSearchExpanded=false }) { Text("Clear filters") }
                                        }
                                    }
                                }
                                if(editorial && unfinishedHistory.isNotEmpty()){
                                    item(key="continue-watching") {
                                        Column(rememberLiquidReveal(homeListState,"continue-watching",revealedHomeItems,revealHome),verticalArrangement = Arrangement.spacedBy(AddisSpacing.small)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Text("Continue watching",modifier=Modifier.weight(1f), fontSize = AddisTypeSize.headingSmall, fontWeight = AddisTypeWeight.strong, lineHeight = AddisLineHeight.headline)
                                                AddisTextButton(onClick = { tab = 2; libraryFilter = "Continue" }) { Text("See all") }
                                            }
                                            BoxWithConstraints(Modifier.fillMaxWidth()){
                                            val width=if(unfinishedHistory.size>1)(maxWidth*.86f).coerceAtMost(360.dp) else maxWidth
                                            LazyRow(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                            items(unfinishedHistory.take(3),key={it.id}){drama->
                                                Box(Modifier.width(width)){
                                                val resume=savedResumeEpisode(drama)
                                                val mediaKey=(drama.id.ifBlank{drama.title})+"_episode_"+resume
                                                val position=playbackPreferences.getLong("position_"+mediaKey,0L)
                                                val duration=playbackPreferences.getLong("duration_"+mediaKey,0L)
                                                val watched=preferences.getStringSet("watched_"+drama.title,emptySet())?.toSet().orEmpty()
                                                ImmersiveResumeCard(drama,resume,position,duration,PlaybackPolicy.publishedProgress(watched,numbersFor(drama),resume,position,duration)){
                                                    selectDrama(drama);tab=0
                                                }
                                                }
                                            }
                                            }
                                            }
                                        }
                                    }
                                }
                                if(editorial)shelves.forEach{(label,films)->
                                    item(key="shelf-"+label){
                                        Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
                                            Row(verticalAlignment=Alignment.CenterVertically){
                                                AddisSectionTitle(label,Modifier.weight(1f))
                                                TextButton(onClick={shelf=label}){Text("View all  ›",color=AddisColors.textSecondary)}
                                            }
                                            LazyRow(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                                items(films.take(12),key={it.id}){film->
                                                    SignaturePosterTile(film,resumeByTitle[film.title],Modifier.width(126.dp),compact=true,bookmarked=film.title in saved){detailDrama=film}
                                                }
                                            }
                                        }
                                    }
                                }
                                if(editorial && featuredTitles.isNotEmpty()){
                                    item(key="premiere-link"){
                                        val source=remember{MutableInteractionSource()}
                                        Surface(onClick={navigatePremium(0)},interactionSource=source,shape=RoundedCornerShape(AddisRadius.card),color=AddisColors.surface,modifier=Modifier.fillMaxWidth().then(rememberLiquidReveal(homeListState,"premiere-link",revealedHomeItems,revealHome)).then(rememberCinemaPress(source))){
                                            Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                                Icon(Icons.Default.Movie,null,tint=Color(0xffff4563),modifier=Modifier.size(42.dp).background(Color(0x21ff3759),RoundedCornerShape(14.dp)).padding(9.dp))
                                                Column(Modifier.weight(1f)){Text("Coming soon",style=MaterialTheme.typography.titleLarge);Text("Premiere calendar",style=MaterialTheme.typography.bodySmall,color=AddisColors.textSecondary)}
                                                Icon(Icons.Default.ChevronRight,null,tint=AddisColors.textSecondary)
                                            }
                                        }
                                    }
                                }

                                if(!homeSearchExpanded&&discoverQuery.isBlank()&&discoveryRows.isNotEmpty()){
                                    item(key="all-stories-heading"){Box(rememberLiquidReveal(homeListState,"all-stories-heading",revealedHomeItems,revealHome)){AddisSectionTitle(when(selectedTab){"For You"->"Recommended stories";"Rankings"->"Ranked stories";"Category"->if(discoverGenre=="All")"All categories" else discoverGenre;else->"All stories"})}}
                                }
                                items(discoveryRows, key={ row -> "poster:"+row.joinToString("|") { it.id.ifBlank { it.title } } },contentType={"poster-row"}) { row ->
                                    val rowKey="poster:"+row.joinToString("|"){it.id.ifBlank{it.title}}
                                    Row(Modifier.fillMaxWidth().then(rememberLiquidReveal(homeListState,rowKey,revealedHomeItems,revealHome)), horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                        row.forEach { drama ->
                                            SignaturePosterTile(drama, resumeByTitle[drama.title], Modifier.weight(1f),compact=true,rank=ranks[drama.id],bookmarked=drama.title in saved) { detailDrama=drama }
                                        }
                                        repeat(gridColumns-row.size){Spacer(Modifier.weight(1f))}
                                    }
                                }

                            }
                        }
                        }
                    }
                    2 -> {
                        val personalStories=remember(catalog,saved,viewingHistory,libraryCompletionRevision,publishedEpisodeMap){
                            catalog.filter{it.id.isNotBlank()}.distinctBy{it.id}.map{drama->
                                PersonalCinemaPolicy.Story(drama.id,drama.title,drama.genre,drama.episodes,preferences.getStringSet("watched_"+drama.title,emptySet())?.toSet().orEmpty(),drama.title in saved,drama.title in viewingHistory,publishedEpisodeMap[drama.id])
                            }
                        }
                        val insights=remember(personalStories){PersonalCinemaPolicy.insights(personalStories)}
                        val storyById=remember(personalStories){personalStories.associateBy{it.key}}
                        val libraryCollection=remember(catalog,storyById,viewingHistory,saved,libraryFilter){when(libraryFilter){
                            "History"->viewingHistory.mapNotNull{title->catalog.find{it.id.isNotBlank()&&it.title==title}}
                            "Completed"->catalog.filter{drama->storyById[drama.id]?.let{PlaybackPolicy.isFullyWatched(it.completed,it.published?: EpisodeNumbers(it.episodes))}==true}
                            "Continue"->catalog.filter{drama->storyById[drama.id]?.let{(it.recent||it.completed.any{n->(n.toIntOrNull()?:0) in (it.published?: EpisodeNumbers(it.episodes))})&&!PlaybackPolicy.isFullyWatched(it.completed,it.published?: EpisodeNumbers(it.episodes))}==true}.sortedBy{viewingHistory.indexOf(it.title).let{index->if(index<0)Int.MAX_VALUE else index}}
                            else->catalog.filter{it.title in saved&&it.id.isNotBlank()}
                        }.distinctBy{it.id}}
                        val libraryTitles=remember(libraryCollection,libraryQuery){if(libraryQuery.isBlank())libraryCollection else libraryCollection.filter{CinemaIntelligence.matches(libraryQuery,it.title,it.genre,it.description)}}
                        LazyColumn(Modifier.fillMaxSize().nestedScroll(dockScroll),state=libraryState,contentPadding=PaddingValues(horizontal=16.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                            item(key="personal-heading"){
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                    Column(Modifier.weight(1f)){
                                        Text("My Library",style=AddisType.headline,color=AddisColors.textPrimary)
                                        Text(if(accountKey==null)"On this device" else "Saved stories and viewing progress",style=AddisType.caption,color=AddisColors.textSecondary)
                                    }
                                    SignatureIconButton(onClick={tab=4;dockVisible=true}){Icon(Icons.Default.Person,"My profile",tint=AddisColors.textPrimary)}
                                }
                            }
                            if(libraryQuery.isEmpty())item(key="personal-summary"){
                                PersonalCinemaHeader(personalName,insights,onName={name->if(profileUsername.isBlank()){personalName=name;profilePrefs.edit().putString("display_name",name).apply()}},avatar=avatarChoice,photo=profilePhoto,photoRevision=avatarRevision,nameLocked=profileUsername.isNotBlank(),onAvatar={choice->avatarChoice=choice;avatarRevision++;profilePrefs.edit().putString("avatar",choice).apply()},onSaved={libraryFilter="Saved";libraryQuery=""},onCompleted={libraryFilter="Completed";libraryQuery=""},onContinue={libraryFilter="Continue";libraryQuery=""},onHistory={libraryFilter="History";libraryQuery=""},accountConnected=accountKey!=null,compact=true)
                            }
                            item(key="personal-filters"){
                                LibrarySignatureTabs(libraryFilter){filter->libraryFilter=filter;libraryQuery=""}
                            }
                            if(libraryCollection.isNotEmpty()||libraryQuery.isNotBlank())item(key="library-search"){
                                OutlinedTextField(value=libraryQuery,onValueChange={libraryQuery=it.take(120)},modifier=Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Search your library",style=AddisType.caption)},leadingIcon={Icon(Icons.Default.Search,null,modifier=Modifier.size(20.dp))},trailingIcon={if(libraryQuery.isNotBlank())SignatureIconButton(onClick={libraryQuery=""}){Icon(Icons.Default.Close,"Clear library search")}},shape=RoundedCornerShape(15.dp),textStyle=AddisType.description,colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Color(0xFFFF343B),unfocusedBorderColor=AddisColors.border.copy(alpha=.48f)))
                            }
                            if(libraryFilter=="History"&&viewingHistory.isNotEmpty())item(key="history-clear"){
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
                                    AddisTextButton(onClick={confirmClearHistory=true}){Icon(Icons.Default.DeleteSweep,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp));Text("Clear viewing history")}
                                }
                            }
                            if(libraryTitles.isEmpty())item(key="library-empty"){
                                Column(Modifier.fillMaxWidth().padding(vertical=24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){
                                    Icon(when(libraryFilter){"History"->Icons.Default.History;"Completed"->Icons.Default.CheckCircle;"Continue"->Icons.Default.PlayCircle;else->Icons.Default.BookmarkBorder},null,tint=Gold,modifier=Modifier.size(44.dp))
                                    Text(if(libraryQuery.isNotBlank())"No matching stories" else when(libraryFilter){"History"->"No recent stories";"Completed"->"No completed series yet";"Continue"->"Nothing in progress";else->"Your collection starts here"},style=AddisType.subtitle,textAlign=TextAlign.Center)
                                    Text(if(libraryQuery.isNotBlank())"Try another title or genre." else when(libraryFilter){"History"->"Stories you start watching appear here.";"Completed"->"Finished stories are kept here.";"Continue"->"Start a story and return to the same episode.";else->"Bookmark the stories you love."},style=AddisType.description,color=AddisColors.textSecondary,textAlign=TextAlign.Center)
                                    if(libraryQuery.isNotBlank())AddisTextButton(onClick={libraryQuery=""}){Text("Clear search")} else AddisButton(onClick={tab=1;clearDiscovery()}){Text("Discover stories")}
                                }
                            }else{
                                item(key="collection-count"){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                    Text(if(libraryQuery.isNotBlank())"Search results" else when(libraryFilter){"Continue"->"Continue watching";"History"->"Recently watched";"Completed"->"Finished stories";else->"Saved stories"},style=AddisType.subtitle,color=AddisColors.textPrimary,modifier=Modifier.weight(1f))
                                    Text("${libraryTitles.size} ${if(libraryTitles.size==1)"story" else "stories"}",style=AddisType.caption,color=AddisColors.textSecondary)
                                }}
                                items(libraryTitles,key={"personal-"+it.id}){drama->
                                    val watched=storyById[drama.id]?.completed.orEmpty()
                                    val complete=PlaybackPolicy.isFullyWatched(watched,numbersFor(drama))
                                    val resume=savedResumeEpisode(drama)
                                    val started=drama.title in viewingHistory||watched.isNotEmpty()
                                    val mediaKey=drama.id+"_episode_"+resume
                                    val position=playbackPreferences.getLong("position_"+mediaKey,0L)
                                    val duration=playbackPreferences.getLong("duration_"+mediaKey,0L)
                                    val progress=PlaybackPolicy.publishedProgress(watched,numbersFor(drama),resume,position,duration)
                                    LibrarySignatureCard(drama,resume,started,complete,position,duration,progress,publishedEpisodeMap[drama.id]?.size?:drama.episodes,
                                        saved=drama.title in saved,pending=drama.title in pendingSaved,
                                        onWatch={selectDrama(drama);if(complete)publishedEpisodeMap[drama.id]?.firstOrNull()?.let{selectEpisode(it)};tab=0},
                                        onDetails={detailDrama=drama},
                                        onSave={requestSaved(drama,drama.title !in saved,resume)})

                                }
                            }
                            item(key="personal-privacy"){
                                Column(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                    HorizontalDivider(color=AddisColors.border)
                                    Text("Your preferences",style=AddisType.subtitle)
                                    Row(verticalAlignment=Alignment.CenterVertically){
                                        Column(Modifier.weight(1f)){
                                            Text("Personalized discovery",style=AddisType.action)
                                            Text("Uses viewing history on this device.",style=AddisType.caption,color=AddisColors.textSecondary)
                                        }
                                        Switch(checked=personalizedDiscovery,onCheckedChange={personalizedDiscovery=it;preferences.edit().putBoolean("personalized_discovery",it).apply()},colors=originSwitchColors())
                                    }
                                    TextButton(onClick={openSettings("privacy")}){Text("Privacy & viewing preferences")}
                                }
                            }
                        }
                    }
                    4 -> {
                        val profileStories=catalog.filter{it.id.isNotBlank()}.distinctBy{it.id}.map{drama->
                            PersonalCinemaPolicy.Story(drama.id,drama.title,drama.genre,drama.episodes,preferences.getStringSet("watched_"+drama.title,emptySet())?.toSet().orEmpty(),drama.title in saved,drama.title in viewingHistory,publishedEpisodeMap[drama.id])
                        }
                        LazyColumn(Modifier.fillMaxSize(),state=profileState,contentPadding=PaddingValues(horizontal=16.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                            item {
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                    AddisSectionTitle("My profile",Modifier.weight(1f))
                                    ProfileInboxButton(inbox.count{!it.read}){showNotifications=true}
                                }
                            }
                            item {
                                PersonalCinemaHeader(personalName,PersonalCinemaPolicy.insights(profileStories),
                                    onName={name->if(profileUsername.isBlank()){personalName=name;profilePrefs.edit().putString("display_name",name).apply()}},avatar=avatarChoice,photo=profilePhoto,photoRevision=avatarRevision,nameLocked=profileUsername.isNotBlank(),onAvatar={choice->avatarChoice=choice;avatarRevision++;profilePrefs.edit().putString("avatar",choice).apply()},
                                    onSaved={navigateLibrary("Saved")},onCompleted={navigateLibrary("Completed")},
                                    onContinue={navigateLibrary("Continue")},onHistory={navigateLibrary("History")},accountConnected=accountKey!=null)
                            }
                            item { PaymentPrimaryButton(if(accountKey!=null)"Manage account" else "Sign in or create account",{openSettings("account")}) }
                            item {
                                Surface(onClick={showCreatorGateway=true},modifier=Modifier.fillMaxWidth(),
                                    shape=RoundedCornerShape(AddisRadius.card),color=AddisColors.selected){
                                    Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                        OriginRibbon(Modifier.size(36.dp),1f)
                                        Column(Modifier.weight(1f)){
                                            Text("Creator Studio",style=AddisType.subtitle,color=AddisColors.textPrimary)
                                            Text("Apply, check your status or manage productions",style=AddisType.caption,color=AddisColors.textSecondary)
                                        }
                                        Icon(Icons.Default.ChevronRight,null,tint=originAccent())
                                    }
                                }
                            }
                            item {
                                Column {
                                    if(ownerAuthorized){
                                        ProfileActionRow("Studio dashboard",Icons.Default.Movie){navigatePremium(1)}
                                    }
                                    ProfileActionRow(if(ownerAuthorized)"Creator applications" else "Administrator sign in",Icons.Default.AdminPanelSettings){
                                        if(ownerAuthorized) context.startActivity(Intent(context,CreatorStudioActivity::class.java)
                                            .putExtra(CreatorStudioActivity.EXTRA_INITIAL_ROUTE,"/admin/creators"))
                                        else showOwnerAccess=true
                                    }
                                    HorizontalDivider(color=AddisColors.border.copy(alpha=.25f))
                                }
                            }
                            item {
                                Column{
                                    ProfileActionRow("Premium & premieres",Icons.Default.Diamond){navigatePremium(0)}
                                    ProfileActionRow("Purchase history",Icons.Default.Receipt){openSettings("receipts")}
                                    HorizontalDivider(color=AddisColors.border.copy(alpha=.25f))
                                }
                            }
                            item {
                                Column{
                                    ProfileActionRow("Settings & preferences",Icons.Default.Settings){openSettings("home")}
                                    ProfileActionRow("Privacy & security",Icons.Default.Lock){openSettings("privacy")}
                                    if(accountKey!=null)CreatorSamplingSetting(profilePrefs)
                                    ProfileActionRow("Appearance",Icons.Default.Palette){openSettings("appearance")}
                                    ProfileActionRow("Check for updates",Icons.Default.SystemUpdate){openSettings("update")}
                                    ProfileActionRow("About AddisReel",Icons.Default.Info){openSettings("about")}
                                    val installed=remember(context){runCatching{context.packageManager.getPackageInfo(context.packageName,0).versionName}.getOrNull().orEmpty()}
                                    Text("AddisReel  ·  "+installed,Modifier.align(Alignment.CenterHorizontally).padding(vertical=16.dp),style=AddisType.caption,color=AddisColors.textMuted)
                                }
                            }
                        }
                    }
                    else -> {
                        // Build 26: dedicated, independently scrollable premium experience.
                        // Preserves access to update installation and secure Creator Studio.
                        PremiumExperience(onExplore = { tab = 1; clearDiscovery() }, initialSection=premiumSection, navigationRequest=premiumRequest,
                            autoplay=autoNextEnabled,onAutoplay={autoNextEnabled=it;preferences.edit().putBoolean("cinema_auto_next",it).apply()},
                            quality=videoQuality,onQuality={videoQuality=it;preferences.edit().putString("cinema_quality",it).apply()},
                            subtitles=subtitlesEnabled,onSubtitles={subtitlesEnabled=it;preferences.edit().putBoolean("cinema_subtitles",it).apply()},ownerAuthorized=ownerAuthorized,onOwnerChanged={ownerAuthorized=it},settingsDestination=settingsDestination,personalized=personalizedDiscovery,onPersonalized={personalizedDiscovery=it;preferences.edit().putBoolean("personalized_discovery",it).apply()},onClearHistory={confirmClearHistory=true},onOpenAccount={openSettings("account")},onBecomeCreator={showCreatorGateway=true})
                    }
                }
            }
                    // This player stays in the same composition slot while the catalog route changes.
                    if(playbackActive){
                        Box(
                            (if(fullPlayer)Modifier.weight(1f) else Modifier.height(112.dp)).fillMaxWidth()
                                .background(AddisCinema.playerBackground)
                                
                        ) {
                            val videoUrl = if (selected.id.isNotBlank()) {
                                episodeUrl.takeIf { resolvedStreamKey == (selected.id to episode) }
                            } else selected.url
                            var cinemaSignatureConsumed by remember(selected.id,selected.title,episode) { mutableStateOf(false) }
                            if (videoUrl != null) {
                                Video(playbackPreferences,videoUrl, (selected.id.ifBlank { selected.title }) + "_episode_" + episode, episodeNumber=episode, signatureConsumed=cinemaSignatureConsumed, onSignatureConsumed={cinemaSignatureConsumed=true}, protectedMedia=protectedMedia, posterUrl=selected.posterUrl, fillVideo = fillVideo, subtitlesEnabled = subtitlesEnabled, quality = videoQuality, playbackSpeed = playbackSpeed, nextEpisodeUrl = nextEpisodeUrl, nextEpisodeFetchedAtMs = nextEpisodeFetchedAtMs, hasNextEpisode = nextPublishedEpisode()!=null, autoPlayNext = autoNextEnabled, onAutoNextToggle = {
                                    autoNextEnabled = !autoNextEnabled
                                    preferences.edit().putBoolean("cinema_auto_next", autoNextEnabled).apply()
                                }, onPlaybackUrlExpired = { status ->
                                    if (selected.id.isNotBlank() && PlaybackPolicy.canRefreshRejectedLink(status, tokenRefreshAttempts)) {
                                        tokenRefreshAttempts += 1
                                        streamRefresh += 1
                                    }
                                }, onPrepareNext = { prepareNextEpisode() }, onPlaybackStarted = {
                                    markPlaybackStarted(selected.title, episode)
                                }, onWatchedToEnd = {
                                    // A very short episode may finish before the 3-second
                                    // history threshold; completion still counts as viewing.
                                    markPlaybackStarted(selected.title, episode)
                                    syncProgress(selected.title,episode,true)
                                    val key = "watched_" + selected.title
                                    val updated = preferences.getStringSet(key, emptySet())?.toSet().orEmpty() + episode.toString()
                                    preferences.edit().putStringSet(key, updated).apply()
                                    libraryCompletionRevision += 1
                                }, onEpisodeCompleted = {
                                    nextPublishedEpisode()?.let{selectEpisode(it)}
                                }, onExitCinema = { cinemaMode = false; tab = 1; closeMini() }, cinemaMode = cinemaMode, externalOverlayOpen=showCreatorGateway||showEpisodes||detailDrama!=null||showNotifications||showAccountSignature||showProfile||identityPrompt, activity=activity, miniMode=!fullPlayer, pipMode=pipMode, miniTitle=selected.title, sleepDeadline=sleepDeadline,onSleepExpired={sleepDeadline=0L}, onMiniReady={miniReady=it}, onExpandMini={expandMini()}, onCloseMini={closeMini()}, onControls = { activePlayer, isLoading, ended, countdown, replay, overlayChanged, subtitleInset ->
                                    if(accountKey!=null&&selected.id.isNotBlank()&&profilePrefs.getBoolean("creator_samples_v1",false))
                                        StudioPlaybackSamples(activePlayer,selected.id,episode,studioSource,profilePrefs)
                                    val nextStory=remember(catalog,selected.id,selected.genre,episode,ended,libraryCompletionRevision,personalizedDiscovery,remoteCatalogAvailable){
                                        if(!ended||nextPublishedEpisode()!=null||!remoteCatalogAvailable)null else {
                                            val candidates=catalog.filter{it.id.isNotBlank()&&it.id!=selected.id&&it.episodes>0}
                                            val chosen=PrestigePolicy.finaleRecommendation(selected.id,selected.genre,candidates.map{
                                                PrestigePolicy.FinaleCandidate(it.id,it.genre,PlaybackPolicy.isFullyWatched(preferences.getStringSet("watched_"+it.title,emptySet())?.toSet().orEmpty(),it.episodes))
                                            },personalizedDiscovery)
                                            candidates.firstOrNull{it.id==chosen}
                                        }
                                    }
                                    TitaniumPlayerControls(
                                        player=activePlayer,registered=accountKey!=null,onRequireAccount={requireAccount()}, sleepDeadline=sleepDeadline,onSleepTimer={setSleepTimer(it)}, episode=episode, episodes=numbersFor(selected).size, cinema=cinemaMode, publishedNumbers=numbersFor(selected),
                                        title=selected.title, genre=selected.genre, description=selected.description,seriesId=selected.id,posterUrl=selected.posterUrl,saved=selected.title in saved,loading=isLoading,ended=ended,nextCountdown=countdown,onReplay=replay,onOverlayChanged=overlayChanged,onSubtitleInset=subtitleInset,savePending=selected.title in pendingSaved,
                                        onSave={active->requestSaved(selected,active,episode)}, onDetails={detailDrama=selected},
                                        finaleTitle=nextStory?.title,finaleGenre=nextStory?.genre,finalePoster=nextStory?.posterUrl,
                                        onFinaleNext={nextStory?.let{selectDrama(it);tab=0}},
                                        onFinaleDiscover={cinemaMode=false;tab=1;dockVisible=true;closeMini()},
                                        onReplaySeries={
                                            val first=numbersFor(selected).firstOrNull()?:episode
                                            if(episode==first)replay() else {
                                                val firstKey=(selected.id.ifBlank{selected.title})+"_episode_"+first
                                                playbackPreferences.edit().remove("position_"+firstKey).remove("duration_"+firstKey).apply()
                                                selectEpisode(first)
                                            }
                                        },
                                        quality=videoQuality, speed=playbackSpeed, subtitles=subtitlesEnabled, fill=fillVideo, autoNext=autoNextEnabled,
                                        onCinema={if(cinemaMode)minimizeCinema() else cinemaMode=true}, onPrevious={previousPublishedEpisode()?.let{selectEpisode(it)}},
                                        onNext={nextPublishedEpisode()?.let{selectEpisode(it)}}, onEpisodes={showEpisodes=true},
                                        onQuality={mode->videoQuality=mode;preferences.edit().putString("cinema_quality",mode).apply()},
                                        onSpeed={speed->playbackSpeed=speed;preferences.edit().putFloat("cinema_playback_speed",speed).apply()},
                                        onSubtitles={subtitlesEnabled=!subtitlesEnabled;preferences.edit().putBoolean("cinema_subtitles",subtitlesEnabled).apply()},
                                        onFill={fillVideo=!fillVideo;preferences.edit().putBoolean("cinema_fill_video",fillVideo).apply()},
                                        onAutoNext={autoNextEnabled=!autoNextEnabled;preferences.edit().putBoolean("cinema_auto_next",autoNextEnabled).apply()}
                                    )
                                })
                            } else {
                                if (selected.posterUrl != null) {
                                    AsyncImage(model=posterModel(selected.posterUrl, 640,960),contentDescription=null,contentScale=ContentScale.Crop,modifier=Modifier.matchParentSize())
                                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha=.76f)))
                                }
                                Column(
                                    Modifier.align(Alignment.Center).fillMaxWidth()
                                        .padding(vertical = AddisSpacing.large),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (selected.id.isNotBlank() && streamLoading) {
                                        TitaniumMovieLoading()
                                    } else if(lockedEpisode) {
                                        EpisodeUnlockPanel(seriesId=selected.id,title=selected.title,episode=episode,onRetry={prefetchedEpisode=null;streamRefresh+=1},onAccount={openSettings("account")},onBack={val previous=previousPublishedEpisode();if(previous!=null)selectEpisode(previous)else{cinemaMode=false;tab=1}})
                                    } else {
                                        Icon(Icons.Default.Movie, null, Modifier.size(44.dp), tint=AddisCinema.accent)
                                        Spacer(Modifier.height(12.dp))
                                        Text(if (selected.id.isBlank()) "Ethiopian stories. Coming soon." else "Episode stream unavailable", color = Color.LightGray)
                                        Text(if (selected.id.isBlank()) "Licensed episodes will play here" else streamFailure, fontSize = AddisTypeSize.caption, color = Color.Gray)
                                    }
                                    if (selected.id.isNotBlank() && !streamLoading && !lockedEpisode) {
                                        Spacer(Modifier.height(12.dp))
                                        AddisButton(onClick = {
                                            // Force a fresh playback URL; never reuse a failed prefetched token.
                                            prefetchedEpisode = null
                                            streamRefresh += 1
                                        }) {
                                            Icon(Icons.Default.Refresh, contentDescription = null)
                                            Spacer(Modifier.width(6.dp))
                                            Text("Retry episode")
                                        }
                                    }
                                    Spacer(Modifier.height(16.dp))
                                    TextButton(onClick={showEpisodes=true}){Text("Browse episodes",color=Color.LightGray)}
                                }
                            }
                            if (videoUrl == null && !pipMode && fullPlayer) AddisIconAction(onClick = { if(cinemaMode){cinemaMode=false;tab=1}else cinemaMode=true }, modifier = Modifier.align(Alignment.TopEnd).padding(AddisSpacing.compact).background(Color(0x990C0C10), RoundedCornerShape(50))) {
                                Icon(if (cinemaMode) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, contentDescription = if (cinemaMode) "Exit cinema mode" else "Cinema mode", tint = AddisCinema.accent)
                            }
                        }
                    }
                }
            }
        }
    }
}
@Composable private fun CatalogSurface(status:String,retry:()->Unit){
    val loading=status=="loading"||status=="cached"
    if(loading){SignatureLoading();return}
    val empty=status=="empty"
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.BottomCenter){
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.addis_dusk),null,contentScale=ContentScale.Crop,alignment=Alignment.TopCenter,modifier=Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent,AddisColors.background.copy(alpha=.82f),AddisColors.background))))
        Column(Modifier.widthIn(max=420.dp).verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(14.dp)){
            if(loading)CircularProgressIndicator(Modifier.size(34.dp),color=originAccent(),strokeWidth=3.dp)
            else Icon(if(empty)Icons.Default.Movie else Icons.Default.CloudOff,null,tint=originAccent(),modifier=Modifier.size(40.dp))
            Text(when{loading->"Loading stories…";empty->"No releases yet";else->"Couldn’t load stories"},
                style=AddisType.subtitle,color=AddisColors.textPrimary,textAlign=TextAlign.Center)
            if(!loading){
                Text(if(empty)"New stories will appear here when they’re published." else "Check your connection and try again.",
                    style=AddisType.description,color=AddisColors.textSecondary,textAlign=TextAlign.Center)
                Button(onClick=retry,colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFBE1731),contentColor=Color.White),modifier=Modifier.heightIn(min=48.dp)){
                    Text(if(empty)"Refresh" else "Try again")
                }
            }
        }
    }
}
@Composable private fun Header(title: String) { AddisScreenTitle(title) }
@Composable private fun EditorialDiscoveryTab(label:String,selected:Boolean,onClick:()->Unit){
    val source=remember{MutableInteractionSource()}
    Box(Modifier.heightIn(min=48.dp).clip(RoundedCornerShape(50)).clickable(interactionSource=source,indication=androidx.compose.foundation.LocalIndication.current,onClick=onClick).then(rememberCinemaPress(source)),contentAlignment=Alignment.Center){
        Text(label,style=AddisType.action,color=if(selected)AddisColors.background else AddisColors.textSecondary,
            fontWeight=if(selected)FontWeight.Bold else FontWeight.Medium,maxLines=1,
            modifier=Modifier.background(if(selected)AddisColors.textPrimary else Color.Transparent,RoundedCornerShape(50)).padding(horizontal=14.dp,vertical=8.dp))
    }
}

/** Compact poster-led collection row; all actions use existing playback and bookmark flows. */
@Composable private fun LibrarySignatureCard(drama:Drama,resume:Int,started:Boolean,complete:Boolean,position:Long,duration:Long,progress:Float,publishedCount:Int,
    saved:Boolean,pending:Boolean,onWatch:()->Unit,onDetails:()->Unit,onSave:()->Unit){
    val red=Color(0xFFFF343B)
    Surface(shape=RoundedCornerShape(16.dp),color=AddisColors.surface,modifier=Modifier.fillMaxWidth(),border=BorderStroke(1.dp,AddisColors.border.copy(alpha=.15f))){
        Row(Modifier.padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Box(Modifier.width(82.dp).aspectRatio(2f/3f).clip(RoundedCornerShape(10.dp)).background(AddisColors.posterPlaceholder).clickable(onClick=onDetails),contentAlignment=Alignment.Center){
                if(drama.posterUrl!=null)AsyncImage(model=posterModel(drama.posterUrl,320,480),contentDescription=drama.title,contentScale=ContentScale.Crop,modifier=Modifier.matchParentSize())
                else Icon(Icons.Default.Movie,null,tint=AddisColors.textSecondary)
                if(complete)Box(Modifier.align(Alignment.BottomEnd).padding(5.dp).background(Color(0xCC101318),RoundedCornerShape(12.dp)).padding(4.dp)){
                    Icon(Icons.Default.CheckCircle,"Completed",tint=Color.White,modifier=Modifier.size(16.dp))
                }
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Text(drama.title,fontFamily=cinemaFamily(drama.title),style=AddisScript.titleStyle(drama.title,AddisType.subtitle),color=MovieTitleTitanium,maxLines=2,overflow=TextOverflow.Ellipsis)
                Text(listOf(drama.genre,PlaybackPolicy.episodeCountLabel(publishedCount)).filter{it.isNotBlank()}.joinToString(" · "),style=AddisType.caption,color=AddisColors.textSecondary,maxLines=2,overflow=TextOverflow.Ellipsis)
                if(started){
                    val remaining=ImmersiveDiscoverPolicy.remaining(position,duration)
                    Text(if(complete)"Completed" else "Episode $resume"+if(remaining!=null && remaining>0)" · "+PrestigePolicy.timeLabel(remaining)+" left" else "",
                        style=AddisType.caption,color=AddisColors.textSecondary,maxLines=2)
                    LinearProgressIndicator(progress={if(complete)1f else progress.coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(4.dp)),color=red,trackColor=AddisColors.border)
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    Button(onClick=onWatch,modifier=Modifier.weight(1f).heightIn(min=44.dp),shape=RoundedCornerShape(12.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFC91D2B),contentColor=Color.White),contentPadding=PaddingValues(horizontal=8.dp,vertical=8.dp)){
                        Icon(if(complete)Icons.Default.Replay else Icons.Default.PlayArrow,null,tint=Color.White,modifier=Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if(complete)"Replay" else if(started)"Resume" else "Watch",color=Color.White,style=AddisType.action,maxLines=2)
                    }
                    Spacer(Modifier.width(4.dp))
                    SignatureIconButton(onClick=onSave,enabled=!pending){
                        Icon(if(saved)Icons.Default.Bookmark else Icons.Default.BookmarkBorder,if(saved)"Remove from saved" else "Save story",tint=AddisColors.textSecondary,modifier=Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

/** Immersive Glass: real published posters, restrained crimson branding and functional actions. */
@Composable private fun ImmersiveDiscoverHero(titles:List<Drama>,saved:Set<String>,pending:Set<String>,resumes:Map<String,Int>,finished:Set<String>,locks:Map<String,Int>,autoRotate:Boolean,onWatch:(Drama)->Unit,onDetails:(Drama)->Unit,onSave:(Drama)->Unit){
    val count=titles.size
    if(count==0)return
    val start=if(count==1)0 else 10000*count
    val pager=androidx.compose.foundation.pager.rememberPagerState(initialPage=start,pageCount={if(count==1)1 else start*2})
    val scope=rememberCoroutineScope()
    val exploring=rememberExploration()
    val reduced=AddisMotion.isReduced()||exploring
    val owner=LocalLifecycleOwner.current
    var foreground by remember(owner){mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))}
    DisposableEffect(owner){
        val observer=LifecycleEventObserver{_,_->foreground=owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)}
        owner.lifecycle.addObserver(observer)
        onDispose{owner.lifecycle.removeObserver(observer)}
    }
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    val presses=remember{MutableInteractionSource()}
    val held by presses.collectIsPressedAsState()
    val current=pager.currentPage
    val index=current%count
    val drama=titles[index]
    val bg=AddisColors.background
    val ink=AddisColors.current.textPrimary
    val muted=AddisColors.textSecondary
    suspend fun move(step:Int){
        val target=(pager.currentPage+step).coerceIn(0,pager.pageCount-1)
        if(reduced)pager.scrollToPage(target)
        else pager.animateScrollToPage(target,animationSpec=tween(450,easing=FastOutSlowInEasing))
    }
    // Only user/lifecycle events cancel the timer. The pager changes its own
    // currentPage and isScrollInProgress during every animated transition.
    LaunchedEffect(pager,dragged,held,foreground,reduced,autoRotate,count){
        if(count<=1 || dragged || held || !foreground || reduced || !autoRotate)return@LaunchedEffect
        while(true){
            snapshotFlow{pager.isScrollInProgress}.first{!it}
            delay(4200)
            if(!pager.isScrollInProgress)move(1)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().clipToBounds()){
        val availableHeight=androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
        val w=maxWidth.coerceAtMost((availableHeight*.5f).coerceIn(285.dp,530.dp))
        val card=w*.405f
        val gutter=((maxWidth-card)/2).coerceAtLeast(0.dp)
        val short=androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp<760
        val stage=w*(if(short) .69f else .81f)
        androidx.compose.animation.Crossfade(targetState=drama.posterUrl,animationSpec=tween(if(reduced)0 else 340),label="Backdrop"){url->
            Box(Modifier.fillMaxWidth().height(stage+180.dp)){
                AsyncImage(model=posterModel(url,480,720),contentDescription=null,contentScale=ContentScale.Crop,
                    modifier=Modifier.matchParentSize().graphicsLayer{alpha=.32f;scaleX=1.16f;scaleY=1.16f})
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(bg,bg.copy(alpha=.22f),bg.copy(alpha=.68f),bg))))
                Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to bg,.18f to Color.Transparent,.82f to Color.Transparent,1f to bg)))
            }
        }
        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
            Box(Modifier.fillMaxWidth().height(stage).clipToBounds(),contentAlignment=Alignment.Center){
                // Follow absolute pages across the loop boundary. A wrapping
                // layer fades out on its old side before entering on the other.
                val radius=minOf(4,(count+1)/2)
                val edge=minOf(4f,(count+1)*.5f)
                for(slot in -radius..radius){
                    val absolute=current+slot
                    if(count==1 && slot!=0)continue
                    val film=titles[Math.floorMod(absolute,count)]
                    key(absolute){
                        Box(Modifier.width(card).height(card*1.35f).zIndex(5f-kotlin.math.abs(slot))
                            .graphicsLayer{
                                val x=(absolute-pager.currentPage)-pager.currentPageOffsetFraction
                                val d=kotlin.math.abs(x)
                                // Open up the fan as the two leading posters pass.
                                val sweep=if(reduced)0f else (1f-kotlin.math.abs(1f-2f*d)).coerceIn(0f,1f)
                                translationX=size.width*(x*.38f+kotlin.math.sign(x)*.17f*sweep)
                                translationY=size.height*(.04f*d+.013f*d*d+.035f*sweep)
                                rotationZ=x*7.5f+x*8f*sweep
                                rotationY=-x*5f
                                cameraDistance=16f*density
                                scaleX=1f-.1f*d
                                scaleY=scaleX
                                alpha=(1f-.125f*d)*(edge-d).coerceIn(0f,1f)
                                shape=RoundedCornerShape(14.dp)
                                shadowElevation=12.dp.toPx()
                                clip=true
                            }.background(Color(0xFF271D28)),contentAlignment=Alignment.Center){
                            Text(film.title,Modifier.padding(10.dp),color=Color.White,style=AddisType.subtitle,fontFamily=cinemaFamily(film.title),maxLines=3)
                            AsyncImage(model=posterModel(film.posterUrl,480,720),contentDescription=null,
                                contentScale=ContentScale.Crop,modifier=Modifier.matchParentSize())
                        }
                    }
                }
                // A poster-width swipe advances one film. Adjacent pages
                // remain tappable and the parent list still owns vertical drags.
                androidx.compose.foundation.pager.HorizontalPager(
                    state=pager,modifier=Modifier.matchParentSize(),
                    contentPadding=PaddingValues(horizontal=gutter),
                    flingBehavior=androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
                        state=pager, snapAnimationSpec=tween(if(reduced)0 else 240,easing=FastOutSlowInEasing)
                    )
                ){page->
                    val step=(page-current).coerceIn(-1,1)
                    Box(Modifier.fillMaxSize().semantics{
                        contentDescription=if(step==0)"Movie details" else titles[page%count].title
                    }.clickable(presses,null){
                        if(page==pager.currentPage)onDetails(titles[page%count])
                        else scope.launch{move(if(page<pager.currentPage)-1 else 1)}
                    })
                }
            }
            if(count>1)Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                for(step in listOf(-1,1)){
                    IconButton(onClick={scope.launch{move(step)}},interactionSource=presses,modifier=Modifier.size(48.dp).padding(3.dp)
                        .background(ink.copy(alpha=.075f),RoundedCornerShape(50))){
                        Icon(if(step<0)Icons.Default.ChevronLeft else Icons.Default.ChevronRight,if(step<0)"Previous title" else "Next title",tint=ink)
                    }
                    if(step<0)repeat(count){i->
                        val length by animateDpAsState(if(i==index)19.dp else 5.dp,tween(if(reduced)0 else 190),label="Page")
                        Box(Modifier.width(length).height(5.dp).background(if(i==index)ink else ink.copy(alpha=.24f),RoundedCornerShape(50)))
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=if(short)6.dp else 12.dp),verticalArrangement=Arrangement.spacedBy(if(short)6.dp else 9.dp)){
                Text("NOW STREAMING  ·",color=muted,fontFamily=CinemaLatin,fontWeight=FontWeight.Bold,fontSize=11.sp,letterSpacing=2.sp)
                Column(Modifier.clickable{onDetails(drama)}){
                    Text(drama.title,style=AddisType.headline,fontFamily=cinemaFamily(drama.title),color=ink,fontSize=if(short)26.sp else 30.sp,lineHeight=if(short)32.sp else 37.sp,fontWeight=FontWeight.ExtraBold,maxLines=2,overflow=TextOverflow.Ellipsis)
                    if(drama.description.isNotBlank()){
                        Spacer(Modifier.height(8.dp))
                        Text(drama.description,style=AddisType.description,fontFamily=cinemaFamily(drama.description),color=muted,fontSize=15.sp,lineHeight=21.sp,maxLines=if(short)2 else 3,overflow=TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(2.dp))
                val resume=resumes[drama.title]
                val locked=locks[drama.id]==(resume?:1)
                val bookmarked=drama.title in saved
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    Button(onClick={if(locked)onDetails(drama) else onWatch(drama)},interactionSource=presses,
                        modifier=Modifier.widthIn(min=108.dp).heightIn(min=48.dp),contentPadding=PaddingValues(horizontal=15.dp),
                        colors=ButtonDefaults.buttonColors(containerColor=ink,contentColor=bg)){
                        Icon(if(locked)Icons.Default.Lock else Icons.Default.PlayArrow,null)
                        Text(when{locked->"Access";drama.id in finished->"Replay";resume!=null->"Resume";else->"Play"},fontFamily=CinemaLatin,fontWeight=FontWeight.Bold)
                    }
                    OutlinedIconButton(onClick={onSave(drama)},enabled=drama.title !in pending,interactionSource=presses,
                        modifier=Modifier.size(48.dp),border=BorderStroke(1.dp,ink.copy(alpha=.4f))){
                        Icon(if(bookmarked)Icons.Default.Bookmark else Icons.Default.BookmarkBorder,if(bookmarked)"Remove from watchlist" else "Save to watchlist",tint=if(bookmarked)Color(0xFFFF174F) else ink)
                    }
                    Text(DiscoveryLayout.episodeCount(drama.episodes)+(drama.free?.let{" · $it free"}?:""),Modifier.weight(1f),color=muted,style=AddisType.caption,fontFamily=CinemaLatin)
                }
            }
        }
    }
}

@Composable private fun ImmersiveResumeCard(drama:Drama,episode:Int,position:Long,duration:Long,progress:Float,onClick:()->Unit){
    val remaining=ImmersiveDiscoverPolicy.remaining(position,duration)
    val source=remember{MutableInteractionSource()}
    Surface(onClick=onClick,interactionSource=source,modifier=Modifier.fillMaxWidth().then(rememberCinemaPress(source)),shape=RoundedCornerShape(16.dp),
        color=AddisColors.surface.copy(alpha=.68f),border=BorderStroke(1.dp,AddisColors.border.copy(alpha=.18f))){
        Row(Modifier.padding(9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Box(Modifier.size(width=78.dp,height=68.dp).clip(RoundedCornerShape(10.dp)).background(AddisColors.posterPlaceholder),contentAlignment=Alignment.Center){
                if(drama.posterUrl!=null)AsyncImage(model=posterModel(drama.posterUrl,320,480),contentDescription=null,contentScale=ContentScale.Crop,modifier=Modifier.matchParentSize())
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha=.22f)))
                Icon(Icons.Default.PlayArrow,null,tint=Color.White,modifier=Modifier.size(30.dp))
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){
                Text(drama.title,fontFamily=cinemaFamily(drama.title),style=AddisScript.titleStyle(drama.title,AddisType.subtitle),color=MovieTitleTitanium,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text("Episode $episode"+if(remaining!=null && remaining>0)" · "+PrestigePolicy.timeLabel(remaining)+" left" else "",style=AddisType.caption,color=AddisColors.textSecondary,maxLines=1,overflow=TextOverflow.Ellipsis)
                LinearProgressIndicator(progress={progress.coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth().height(3.dp),color=Color(0xFFFF343B),trackColor=AddisColors.border)
            }
            Icon(Icons.Default.ChevronRight,"Resume playback",tint=AddisColors.textSecondary,modifier=Modifier.size(20.dp))
        }
    }
}

@Composable private fun SignaturePosterTile(drama:Drama, resumeEpisode:Int?, modifier:Modifier, compact:Boolean=false,rank:Int?=null,bookmarked:Boolean=false,onClick:()->Unit) {
    val context=LocalContext.current
    val constrained=remember(context){(context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice}
    val density=LocalDensity.current.density
    val screenWidth=androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val widthPx=HyperFluidPolicy.tileWidth(screenWidth,density,compact,constrained)
    var palette by remember(drama.posterUrl){mutableStateOf(PosterGradientPolicy.fallback)}
    val source=remember{MutableInteractionSource()}
    val pressed by source.collectIsPressedAsState()
    val reduced=AddisMotion.isReduced()
    val pressScale by animateFloatAsState(TitaniumMotionSpec.pressScale(pressed,reduced),animationSpec=if(reduced)snap() else tween(if(pressed)TitaniumMotionSpec.pressMs else TitaniumMotionSpec.releaseMs,easing=TitaniumMotionSpec.easing),label="Poster touch feedback")
    Card(onClick=onClick, interactionSource=source, modifier=modifier.graphicsLayer{scaleX=pressScale;scaleY=pressScale}, shape=RoundedCornerShape(14.dp), colors=CardDefaults.cardColors(containerColor=AddisColors.surface.copy(alpha=.45f))) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f/3f).background(AddisColors.posterPlaceholder), contentAlignment=Alignment.Center) {
            Icon(Icons.Default.Movie, contentDescription=null,tint=Gold,modifier=Modifier.size(36.dp))
            if(drama.posterUrl!=null) AsyncImage(model=posterModel(drama.posterUrl,widthPx,widthPx*3/2,samplePalette=true),contentDescription=null,onSuccess={palette=posterPalette(it.result.drawable)},contentScale=ContentScale.Crop,modifier=Modifier.matchParentSize(),placeholder=ColorPainter(AddisColors.posterPlaceholder))
            ChromaticPosterOverlay(palette,Modifier.matchParentSize(),hero=false)
            if(rank!=null)Text("#$rank",Modifier.align(Alignment.TopStart).padding(7.dp).background(Color(0xFFB31330),RoundedCornerShape(8.dp)).padding(horizontal=9.dp,vertical=5.dp),color=Color.White,style=AddisType.action)
            if(bookmarked)Box(Modifier.align(Alignment.TopEnd).padding(7.dp).background(Color(0xDC09090F),RoundedCornerShape(8.dp)).padding(6.dp)){
                Icon(Icons.Default.Bookmark,"Saved",tint=Color.White,modifier=Modifier.size(17.dp))
            }
        }
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(lerp(Color(0xff0e1016),Color(palette.first),.50f),Color(0xff0e1016)))).padding(if(compact)10.dp else AddisSpacing.small),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(drama.title,fontFamily=cinemaFamily(drama.title),style=AddisScript.titleStyle(drama.title,if(compact)AddisType.description else AddisType.subtitle),fontWeight=FontWeight.SemiBold,color=Color.White,maxLines=2,minLines=if(compact)2 else 1,overflow=TextOverflow.Ellipsis)
            Text(listOf(drama.genre, resumeEpisode?.let{"Ep $it"}?:DiscoveryLayout.episodeCount(drama.episodes)).filter{it.isNotBlank()}.joinToString(" · "),style=AddisType.caption,color=Color(0xFFB8BDC9),maxLines=1,overflow=TextOverflow.Ellipsis)
        }
    }
}

@Composable private fun DramaRow(drama: Drama, resumeEpisode: Int? = null, onClick: () -> Unit) {
    val posterColors = listOf(Color(0xFF394555),Color(0xFF101318))
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AddisRadius.card),
        colors = CardDefaults.cardColors(containerColor = AddisColors.elevated)
    ) {
        Row(
            Modifier.padding(AddisSpacing.compact),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AddisSpacing.standard)
        ) {
            Box(
                Modifier.size(width = 88.dp, height = 128.dp)
                    .clip(RoundedCornerShape(AddisRadius.medium))
                    .background(Brush.verticalGradient(posterColors))
            ) {
                if (drama.posterUrl != null) {
                    AsyncImage(
                        model = posterModel(drama.posterUrl),
                        contentDescription = "Poster for " + drama.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                } else {
                    Column(
                        Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(38.dp), tint = Gold)
                        Spacer(Modifier.height(8.dp))
                        Text("ADDISREEL", fontSize = AddisTypeSize.micro, color = Gold, fontWeight = AddisTypeWeight.strong)
                        Text("Poster coming soon", fontSize = AddisTypeSize.micro, color = AddisColors.textSecondary)
                    }
                }
                Box(
                    Modifier.fillMaxWidth().height(54.dp)
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD09090E))))
                )
                Text(
                    if (resumeEpisode != null) "CONTINUE · EP $resumeEpisode" else "${drama.episodes} EPISODES",
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 9.dp, bottom = 9.dp),
                    color = Color.White,
                    fontSize = AddisTypeSize.micro,
                    fontWeight = AddisTypeWeight.strong,
                    maxLines = 1
                )
                if (drama.id.isNotBlank()) {
                    Surface(
                        modifier = Modifier.align(Alignment.TopStart).padding(7.dp),
                        color = Color(0xD9232933),
                        shape = RoundedCornerShape(AddisRadius.small)
                    ) {
                        Text(
                            "STREAM",
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            color = AddisCinema.accent,
                            fontSize = AddisTypeSize.micro,
                            fontWeight = AddisTypeWeight.strong
                        )
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(drama.title, style=AddisScript.titleStyle(drama.title,AddisType.title), color=MovieTitleTitanium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(drama.genre.uppercase(), color = Gold, fontSize = AddisTypeSize.micro, fontWeight = AddisTypeWeight.strong)
                Text("${drama.episodes} short episodes", fontSize = AddisTypeSize.caption, color = AddisColors.textSecondary)
                if (resumeEpisode != null) {
                    Text("Continue · Episode $resumeEpisode of ${drama.episodes}", fontSize = AddisTypeSize.micro, color = Gold)
                }
                Text(drama.description, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = AddisTypeSize.caption, color = AddisColors.textSecondary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp), tint = Gold)
                    Spacer(Modifier.width(5.dp))
                    Text(if(resumeEpisode!=null) "Continue watching" else "Watch series", fontSize = AddisTypeSize.micro, color = Gold)
                }
            }
        }
    }
}
@Composable private fun Video(positions:SharedPreferences,url:String, episodeKey:String, episodeNumber:Int, signatureConsumed:Boolean, onSignatureConsumed:()->Unit, protectedMedia:Boolean, posterUrl:String?, fillVideo: Boolean, subtitlesEnabled: Boolean, quality: String, playbackSpeed: Float, nextEpisodeUrl: String?, nextEpisodeFetchedAtMs: Long, hasNextEpisode: Boolean, autoPlayNext: Boolean, onAutoNextToggle: () -> Unit, onPlaybackUrlExpired: (Int) -> Unit, onPrepareNext: () -> Unit, onPlaybackStarted: () -> Unit, onWatchedToEnd: () -> Unit, onEpisodeCompleted: () -> Unit, onExitCinema: () -> Unit, cinemaMode:Boolean, externalOverlayOpen:Boolean, activity:MainActivity, miniMode:Boolean, pipMode:Boolean, miniTitle:String, sleepDeadline:Long,onSleepExpired:()->Unit, onMiniReady:(Boolean)->Unit, onExpandMini:()->Unit, onCloseMini:()->Unit, onControls: @Composable (ExoPlayer, Boolean, Boolean, Int, ()->Unit, (Boolean)->Unit, (Float)->Unit) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestPip by rememberUpdatedState(pipMode)
    val latestMiniReady by rememberUpdatedState(onMiniReady)
    val originBlocked=LocalOriginPlaybackBlocked.current
    val preferences = remember(context) { context.getSharedPreferences("addisreel_playback", android.content.Context.MODE_PRIVATE) }
    // Stable episode identity survives refreshed or signed playback URLs.
    var captionLanguage by remember{mutableStateOf(preferences.getString("cinema_caption_language","").orEmpty())}
    var captionSize by remember{mutableStateOf(preferences.getString("cinema_caption_size","Standard").orEmpty())}
    var captionBackground by remember{mutableStateOf(preferences.getString("cinema_caption_background","Soft").orEmpty())}
    var backgroundAudio by remember{mutableStateOf(preferences.getBoolean("cinema_background_audio",false))}
    DisposableEffect(preferences){
        val listener=SharedPreferences.OnSharedPreferenceChangeListener{_,k->
            when(k){
                "cinema_caption_language"->captionLanguage=preferences.getString(k,"").orEmpty()
                "cinema_caption_size"->captionSize=preferences.getString(k,"Standard").orEmpty()
                "cinema_caption_background"->captionBackground=preferences.getString(k,"Soft").orEmpty()
                "cinema_background_audio"->backgroundAudio=preferences.getBoolean(k,false)
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose{preferences.unregisterOnSharedPreferenceChangeListener(listener)}
    }
    val positionKey = remember(episodeKey) { "position_" + episodeKey }
    var signaturePending by remember(episodeKey) { mutableStateOf(CinemaSignaturePolicy.shouldPlay(episodeNumber,positions.getLong(positionKey,0L),signatureConsumed)) }
    val introBlocked=originBlocked||signaturePending
    val connectivity = remember(context) {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    }
    fun hasInternet(): Boolean {
        val active = connectivity.activeNetwork ?: return false
        return connectivity.getNetworkCapabilities(active)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }
    var isOnline by remember(url, episodeKey) { mutableStateOf(hasInternet()) }
    var isMetered by remember(url, episodeKey) { mutableStateOf(connectivity.isActiveNetworkMetered) }
    DisposableEffect(connectivity, url, episodeKey) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                // Query the active network rather than a stale network that may
                // still deliver callbacks during Wi-Fi/mobile handover.
                isOnline = hasInternet()
                isMetered = connectivity.isActiveNetworkMetered
            }
            override fun onLost(network: Network) {
                isOnline = hasInternet()
                isMetered = connectivity.isActiveNetworkMetered
            }
        }
        connectivity.registerDefaultNetworkCallback(callback)
        onDispose { connectivity.unregisterNetworkCallback(callback) }
    }
    val bandwidthMeter=remember(context){DefaultBandwidthMeter.getSingletonInstance(context.applicationContext)}
    val constrainedDevice=remember(context){(context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice}
    val player = remember(url, episodeKey,protectedMedia) {
        // Prefer adaptive bitrate on weak or metered networks. The HLS master
        // playlist must offer multiple renditions for quality switching to work.
        val metered = connectivity.isActiveNetworkMetered
        val trackSelector = DefaultTrackSelector(context).apply {
            setParameters(buildUponParameters().setMaxVideoBitrate(
                PlaybackPolicy.resilientBitrate(quality, metered, true, false)
            ))
        }
        // Keep enough video buffered for variable mobile networks without excessive data use.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                if (metered) 18_000 else 25_000,
                if (metered) 45_000 else 60_000,
                HyperStreamPolicy.startupBufferMs(metered,bandwidthMeter.bitrateEstimate),
                4_000  // keep recovery runway to avoid repeated stalls
            )
            .setTargetBufferBytes(HyperStreamPolicy.bufferBytes(metered,constrainedDevice))
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        // Cache only media bytes actually requested by the viewer.
        // LRU eviction caps storage at 80 MiB; no whole-episode predownloads.
        val upstream=DefaultHttpDataSource.Factory().setConnectTimeoutMs(8_000).setReadTimeoutMs(15_000).setUserAgent("AddisReel-Android/1.0")
        val mediaFactory:androidx.media3.datasource.DataSource.Factory=if(protectedMedia){
            // Never persist protected bytes in the shared media cache. Scope the
            // credential to our own media origin, including HLS child requests.
            val auth=CinemaSocialApi.playbackAuthorization(context)
            androidx.media3.datasource.ResolvingDataSource.Factory(upstream) { spec ->
                require(spec.uri.toString().startsWith(CATALOG_API+"/v1/media/")){"Untrusted protected media URL"}
                spec.withAdditionalHeaders(mapOf("Authorization" to auth))
            }
        }else StreamCache.getOrNull(context)?.let { cache ->
            CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(upstream).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } ?: upstream
        ExoPlayer.Builder(context.applicationContext)
            .setBandwidthMeter(bandwidthMeter)
            .setMediaSourceFactory(DefaultMediaSourceFactory(mediaFactory))
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .build().apply {
            setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true)
            setHandleAudioBecomingNoisy(true)
            setMediaItem(MediaItem.fromUri(url))
            val savedPosition = PlaybackPolicy.safeResumePositionMs(
                positions.getLong(positionKey, 0L),
                positions.getLong("duration_" + episodeKey, 0L)
            )
            if (savedPosition > 0L) seekTo(savedPosition)
            repeatMode = ExoPlayer.REPEAT_MODE_OFF
            playWhenReady = !introBlocked
            prepare()
        }
    }
    LaunchedEffect(player, playbackSpeed) {
        player.setPlaybackSpeed(playbackSpeed)
    }
    LaunchedEffect(player, subtitlesEnabled,captionLanguage) {
        val selector = player.trackSelector as? DefaultTrackSelector
        selector?.setParameters(
            selector.buildUponParameters().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesEnabled).setPreferredTextLanguage(captionLanguage.takeIf{it.isNotBlank()})
        )
    }
    // React to Wi-Fi/mobile handover without replacing the player or losing
    // the current position. Unmetered connections regain unrestricted ABR.
    var firstFrameRendered by remember(url,episodeKey){mutableStateOf(false)}
    var buffering by remember(url, episodeKey) { mutableStateOf(true) }
    var warming by remember(url, episodeKey) { mutableStateOf(true) }
    var recovering by remember(url, episodeKey) { mutableStateOf(false) }
    var weakMobile by remember(player){mutableStateOf(false)}
    LaunchedEffect(player,isOnline,isMetered,quality){
        weakMobile=false
        if(isOnline&&isMetered&&quality=="Auto"){
            var consecutive=0
            while(true){
                val candidate=HyperStreamPolicy.weakNetwork(bandwidthMeter.bitrateEstimate,weakMobile)
                consecutive=if(candidate!=weakMobile)consecutive+1 else 0
                if(consecutive>=2){weakMobile=candidate;consecutive=0}
                delay(3_000L)
            }
        }
    }
    LaunchedEffect(player, isMetered, quality, warming, recovering,weakMobile) {
        val selector = player.trackSelector as? DefaultTrackSelector
        val bitrateLimit = HyperStreamPolicy.bitrateLimit(quality,isMetered,warming,recovering,weakMobile)
        selector?.setParameters(selector.buildUponParameters().setMaxVideoBitrate(bitrateLimit))
    }
    LaunchedEffect(player, buffering,isMetered) {
        if (buffering) {
            delay(2_500L)
            if (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING) recovering = true
        } else {
            var stableMs = 0L
            while (stableMs < CinemaBatchPolicy.stableUpgradeMs(isMetered,recovering)) {
                delay(1_000L)
                if (player.isPlaying) stableMs += 1_000L else stableMs = 0L
            }
            warming = false
            recovering = false
        }
    }
    // Avoid flashing a loading spinner for brief, normal buffer transitions.
    var showBuffering by remember(url, episodeKey) { mutableStateOf(false) }
    LaunchedEffect(buffering, url, episodeKey) {
        if (buffering) {
            delay(450L)
            showBuffering = true
        } else {
            showBuffering = false
        }
    }
    var playbackError by remember(url, episodeKey) { mutableStateOf(false) }
    var retryCount by remember(url, episodeKey) { mutableIntStateOf(0) }
    var retryPending by remember(url, episodeKey) { mutableStateOf(false) }
    var transientFailure by remember(url, episodeKey) { mutableStateOf(true) }
    var resumeAfterFailure by remember(url, episodeKey) { mutableStateOf(true) }
    // READY alone is not evidence of recovery: a broken stream can repeatedly become READY.
    LaunchedEffect(player, retryCount, buffering, playbackError) {
        if(retryCount>0 && !buffering && !playbackError){
            var stable=0L
            while(stable<PlaybackPolicy.STABLE_RECOVERY_MS){
                delay(1_000L)
                stable=if(player.isPlaying)stable+1_000L else 0L
            }
            retryCount=0
        }
    }
    var credentialRejected by remember(url, episodeKey) { mutableStateOf(false) }
    var failurePositionMs by remember(url, episodeKey) {
        mutableLongStateOf(positions.getLong(positionKey, 0L))
    }
    var inForeground by remember(url, episodeKey) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    var resumeAfterIntro by remember(player){mutableStateOf(introBlocked)}
    val latestSleepExpired by rememberUpdatedState(onSleepExpired)
    LaunchedEffect(player,sleepDeadline){
        if(sleepDeadline>0L){
            delay((sleepDeadline-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            player.pause()
            resumeAfterIntro=false
            latestSleepExpired()
        }
    }
    LaunchedEffect(pipMode){inForeground=pipMode||lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)}
    // Session exists only for opt-in, non-protected playback and is torn down before release.
    val audioAllowed=backgroundAudio&&!protectedMedia&&!introBlocked&&!externalOverlayOpen
    DisposableEffect(player,audioAllowed){
        if(audioAllowed&&lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)){
            CinemaAudioBridge.attach(context.applicationContext,player)
        }
        onDispose{CinemaAudioBridge.detach(context.applicationContext,player)}
    }
    val keepBackgroundAudio=audioAllowed&&CinemaAudioBridge.readyPlayer===player
    val latestBackgroundAudio by rememberUpdatedState(keepBackgroundAudio)
    LaunchedEffect(signaturePending,inForeground){
        if(signaturePending&&!inForeground){onSignatureConsumed();signaturePending=false}
    }
    // A returning reveal is an opaque, input-blocking overlay; retain the player and resume intent.
    LaunchedEffect(player,introBlocked,inForeground,playbackError,keepBackgroundAudio){
        if(introBlocked||(!inForeground&&!keepBackgroundAudio)){
            if(player.playWhenReady&&player.playbackState!=Player.STATE_ENDED)resumeAfterIntro=true
            player.pause()
        }else if(inForeground&&resumeAfterIntro&&!playbackError){
            resumeAfterIntro=false
            if(player.playbackState!=Player.STATE_ENDED)player.play()
        }
    }
    var observedOutage by remember(url, episodeKey) { mutableStateOf(!isOnline) }
    LaunchedEffect(isOnline) {
        if (!isOnline) {
            observedOutage = true
        } else if (observedOutage) {
            // A restored connection deserves a fresh, bounded retry budget.
            retryCount = 0
            observedOutage = false
        }
    }
    // A real video must have played for at least three seconds before it can
    // enter Viewing History. Tapping cards, previews and unavailable streams
    // never influence history or recommendation preferences.
    val latestPlaybackStarted by rememberUpdatedState(onPlaybackStarted)
    var recorded by remember(episodeKey) { mutableStateOf(false) }
    LaunchedEffect(player, episodeKey, inForeground) {
        while (inForeground && !recorded) {
            delay(1_000L)
            if (!recorded && PlaybackPolicy.shouldRecordWatch(
                    player.isPlaying, player.currentPosition
                )) {
                recorded = true
                latestPlaybackStarted()
            }
        }
    }
    // Persist a short-drama resume point even when Android terminates the process
    // without delivering an activity stop or a Compose disposal callback.
    LaunchedEffect(player, positionKey, inForeground,keepBackgroundAudio) {
        while (inForeground||keepBackgroundAudio) {
            delay(5_000L)
            if (player.isPlaying && player.playbackState != Player.STATE_ENDED) {
                val position = player.currentPosition
                val duration = player.duration
                if (position > 0L && (duration <= 0L || position < duration - 1_000L)) {
                    positions.edit().apply {
                        putLong(positionKey, position)
                        if (duration > 0L) putLong("duration_" + episodeKey, duration)
                    }.apply()
                }
            }
        }
    }
    // ExoPlayer can remain in BUFFERING without emitting an error on weak
    // connections. Detect a prolonged stall and use the same bounded retry path.
    LaunchedEffect(buffering, isOnline, inForeground, playbackError, player,credentialRejected) {
        if (buffering && isOnline && inForeground && player.playWhenReady && !playbackError && !credentialRejected) {
            var lastBuffered = player.bufferedPosition
            var idleMs = 0L
            val stallLimit=HyperStreamPolicy.stallLimitMs(firstFrameRendered,isMetered)
            while (idleMs < stallLimit && player.playbackState == Player.STATE_BUFFERING && player.playWhenReady) {
                delay(2_500L)
                val nowBuffered = player.bufferedPosition
                idleMs = if (nowBuffered > lastBuffered + 100L) 0L else idleMs + 2_500L
                lastBuffered = nowBuffered
            }
            if (idleMs >= stallLimit && player.playWhenReady && player.playbackState == Player.STATE_BUFFERING && !playbackError) {
                failurePositionMs = player.currentPosition.coerceAtLeast(0L)
                if (failurePositionMs > 0L) {
                    positions.edit().putLong(positionKey, failurePositionMs).apply()
                }
                transientFailure=true
                resumeAfterFailure=player.playWhenReady||resumeAfterIntro
                playbackError = true
            }
        }
    }
    // A near-end link can expire while the viewer pauses or rewinds. Recheck at
    // bounded intervals, and do not start network work while playback is starved.
    val latestPrepareNext by rememberUpdatedState(onPrepareNext)
    LaunchedEffect(player,hasNextEpisode,episodeKey,isOnline,inForeground,autoPlayNext) {
        if(hasNextEpisode&&isOnline&&inForeground&&autoPlayNext){
            while(true){
                delay(2_500L)
                val remaining=player.duration-player.currentPosition
                if(EpisodeTransitionPolicy.shouldResolve(player.isPlaying,isOnline,inForeground,remaining,player.bufferedPosition-player.currentPosition,hasNextEpisode))latestPrepareNext()
            }
        }
    }
    LaunchedEffect(player,nextEpisodeUrl,nextEpisodeFetchedAtMs,isOnline,isMetered,inForeground,hasNextEpisode,quality,autoPlayNext,weakMobile){
        val upcoming=nextEpisodeUrl
        if(upcoming!=null&&hasNextEpisode&&isOnline&&inForeground&&HyperStreamPolicy.allowPrefetch(quality,autoPlayNext,weakMobile)){
            val manifest=PlaybackPolicy.canWarmHlsManifest(upcoming)
            while(true){
                delay(1_000L)
                if(!PlaybackPolicy.freshPlaybackLink(android.os.SystemClock.elapsedRealtime(),nextEpisodeFetchedAtMs,EpisodeTransitionPolicy.LINK_AGE_MS))break
                val remaining=player.duration-player.currentPosition
                if(EpisodeTransitionPolicy.shouldWarm(player.isPlaying,isOnline,inForeground,remaining,player.bufferedPosition-player.currentPosition,hasNextEpisode,isMetered,manifest)){
                    StreamCache.getOrNull(context)?.let { cache ->
                        try {
                            NextEpisodePreloader.warmNextEpisodeOnUnmeteredNetwork(context,upcoming,cache)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            android.util.Log.w("AddisReel", "Optional next episode prefetch failed", e)
                        }
                    }
                    break
                }
            }
        }
    }
    var playbackEnded by remember(url, episodeKey) { mutableStateOf(false) }
    var socialOverlayOpen by remember(url,episodeKey){mutableStateOf(false)}
    var subtitleBottomInset by remember(url,episodeKey){mutableFloatStateOf(.30f)}
    var nextCountdown by remember(url, episodeKey) { mutableIntStateOf(3) }
    var nextRequested by remember(url, episodeKey) { mutableStateOf(false) }
    var playingIntent by remember(player){mutableStateOf(player.playWhenReady)}
    val pipAllowed=!protectedMedia&&!introBlocked&&!playbackError&&!playbackEnded&&!externalOverlayOpen&&!socialOverlayOpen
    LaunchedEffect(introBlocked,playbackError,playbackEnded){latestMiniReady(!introBlocked&&!playbackError&&!playbackEnded)}
    DisposableEffect(player,pipAllowed){
        fun sync(){
            playingIntent=player.playWhenReady
            activity.setInfinityEligible(pipAllowed&&player.playWhenReady&&player.playbackState!=Player.STATE_ENDED&&player.playbackState!=Player.STATE_IDLE)
        }
        val observer=object:Player.Listener{
            override fun onEvents(player:Player,events:Player.Events){sync()}
        }
        player.addListener(observer);sync()
        onDispose{player.removeListener(observer);activity.setInfinityEligible(false)}
    }
    DisposableEffect(player){onDispose{latestMiniReady(false)}}
    LaunchedEffect(miniMode,pipMode){if(miniMode||pipMode){socialOverlayOpen=false;subtitleBottomInset=.08f}}
    val currentOnEpisodeCompleted by rememberUpdatedState(onEpisodeCompleted)
    val currentOnWatchedToEnd by rememberUpdatedState(onWatchedToEnd)
    val currentOnPlaybackUrlExpired by rememberUpdatedState(onPlaybackUrlExpired)
    LaunchedEffect(playbackEnded, hasNextEpisode, autoPlayNext, episodeKey,socialOverlayOpen,externalOverlayOpen,inForeground,introBlocked) {
        if (PrestigePolicy.shouldAutoAdvance(playbackEnded,hasNextEpisode,autoPlayNext,nextRequested,socialOverlayOpen,externalOverlayOpen,inForeground&&!introBlocked)) {
            nextCountdown = 3
            while (nextCountdown > 0 && !nextRequested) {
                delay(1000L)
                if (!nextRequested) nextCountdown -= 1
            }
            if (!nextRequested) {
                nextRequested = true
                currentOnEpisodeCompleted()
            }
        }
    }
    LaunchedEffect(playbackError, retryCount, isOnline, inForeground, player,introBlocked,transientFailure,resumeAfterFailure) {
        if (playbackError && isOnline && inForeground && !introBlocked && !credentialRejected && transientFailure && resumeAfterFailure && PlaybackPolicy.canAutoRetry(retryCount)) {
            retryPending = true
            // Back off repeated failures; never spin endlessly on a bad stream.
            delay(PlaybackPolicy.retryDelayMs(retryCount))
            if (isOnline && inForeground && !introBlocked) {
                retryCount += 1
                player.seekTo(failurePositionMs)
                player.prepare()
                player.playWhenReady = true
                buffering = true
                playbackError = false
            }
            retryPending = false
        } else {
            retryPending = false
        }
    }
    DisposableEffect(player, lifecycleOwner) {
        var completed = false
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame(){firstFrameRendered=true}
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                playbackEnded = state == Player.STATE_ENDED
                if (state == Player.STATE_READY) {
                    playbackError = false
                    credentialRejected = false
                    // A replayed episode must save its position again if interrupted.
                    if (completed && player.currentPosition < 1000L) completed = false
                }
                if (state == Player.STATE_ENDED && !completed) {
                    completed = true
                    positions.edit().remove(positionKey).remove("duration_" + episodeKey).apply()
                    currentOnWatchedToEnd()
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                // Expired signed MP4/HLS URLs cannot be fixed by repeatedly
                // retrying the same URL: fetch a fresh link once instead.
                val httpStatus = generateSequence(error as Throwable?) { it.cause }
                    .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                    .firstOrNull()?.responseCode
                resumeAfterFailure=player.playWhenReady||resumeAfterIntro
                transientFailure=PlaybackPolicy.retryableHttpStatus(httpStatus) && error.errorCode !in 3000..4999
                if (httpStatus == 401 || httpStatus == 403) {
                    credentialRejected = true
                    currentOnPlaybackUrlExpired(httpStatus)
                }
                failurePositionMs = player.currentPosition.coerceAtLeast(0L)
                if (failurePositionMs > 0L) {
                    positions.edit().putLong(positionKey, failurePositionMs).apply()
                }
                buffering = false
                playbackError = true
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    inForeground = true
                }
                Lifecycle.Event.ON_STOP -> {
                    inForeground = latestPip || (android.os.Build.VERSION.SDK_INT>=26 && activity.isInPictureInPictureMode)
                    if(!inForeground&&!latestBackgroundAudio&&player.playWhenReady&&!completed)resumeAfterIntro=true
                    if (!completed && player.currentPosition > 0L) {
                        positions.edit().putLong(positionKey, player.currentPosition).apply()
                    }
                    if(!inForeground&&!latestBackgroundAudio)player.pause()
                }
                else -> Unit
            }
        }
        player.addListener(listener)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            if (!completed && player.currentPosition > 0L) {
                positions.edit().putLong(positionKey, player.currentPosition).apply()
            }
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            player.removeListener(listener)
            CinemaAudioBridge.detach(context.applicationContext,player)
            player.release()
        }
    }
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
    Box(if(miniMode)Modifier.align(Alignment.CenterStart).fillMaxHeight().width(64.dp) else Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = {
                PlayerView(it).apply {
                    this.player = player
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    resizeMode = if (fillVideo) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                    keepScreenOn = true
                }
            },
            // Compose may reuse the existing Android view when an episode changes.
            // Always bind the currently active player instead of retaining the
            // released player from the previous episode.
            update = { view ->
                if (view.player !== player) view.player = player
                view.resizeMode = if (fillVideo) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                view.subtitleView?.apply{
                    setApplyEmbeddedFontSizes(false)
                    setBottomPaddingFraction(subtitleBottomInset)
                    setFractionalTextSize(CinemaBatchPolicy.captionFraction(captionSize))
                    setStyle(androidx.media3.ui.CaptionStyleCompat(android.graphics.Color.WHITE,CinemaBatchPolicy.captionBackground(captionBackground),android.graphics.Color.TRANSPARENT,androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,android.graphics.Color.BLACK,android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL)))
                }
                view.keepScreenOn = inForeground && !playbackEnded && !playbackError
            },
            modifier = Modifier.fillMaxSize()
        )
        // Hold real series artwork until the new decoder renders a frame. Never
        // display the previous episode as though it were the selected episode.
        val holdPoster=EpisodeTransitionPolicy.shouldHoldPoster(firstFrameRendered,playbackEnded,playbackError)
        val reducedMotion=AddisMotion.isReduced()
        androidx.compose.animation.AnimatedVisibility(visible=holdPoster,enter=androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(if(reducedMotion)0 else 140)),exit=androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(if(reducedMotion)0 else 220)),modifier=Modifier.matchParentSize()){
            Box(Modifier.fillMaxSize().background(AddisCinema.playerBackground)){
                if(posterUrl!=null)AsyncImage(model=posterModel(posterUrl,640,960),contentDescription=null,contentScale=ContentScale.Crop,modifier=Modifier.matchParentSize())
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha=.72f)))
            }
        }
        if (!miniMode && !pipMode && !playbackError && inForeground && !signaturePending) onControls(player,buffering||holdPoster,playbackEnded,nextCountdown,{
            playbackEnded=false;nextRequested=false;nextCountdown=3;player.seekTo(0);player.play()
        },{socialOverlayOpen=it},{subtitleBottomInset=it})
        if (!miniMode && !pipMode && cinemaMode && playbackError) {
            IconButton(onClick=onExitCinema,modifier=Modifier.align(Alignment.TopEnd).padding(8.dp).background(Color(0xB8101318),RoundedCornerShape(18.dp))) {
                Icon(Icons.Default.FullscreenExit,"Exit cinema",tint=AddisCinema.accent)
            }
        }
        if (!miniMode && !pipMode && (showBuffering && buffering || holdPoster) && !playbackError && inForeground) {
            if (isOnline) {
                TitaniumMovieLoading()
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TitaniumMovieLoading()
                    Spacer(Modifier.height(12.dp))
                    Text("Waiting for an internet connection…",color=Color.White,fontSize=AddisTypeSize.label)
                }
            }
        }
        if (!miniMode && !pipMode && playbackError && isOnline && (retryPending || credentialRejected) && inForeground) {
            TitaniumMovieLoading()
        } else if (playbackError && !miniMode && !pipMode) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    when {
                        !isOnline -> "You're offline. Playback will resume when your connection returns." 
                        credentialRejected -> "Your viewing session expired. Refreshing the episode link…"
                        !inForeground -> "Playback paused in the background"
                        retryPending -> "Connection interrupted — reconnecting…"
                        !transientFailure -> "This episode could not be played. Try again or choose another story."
                        !resumeAfterFailure -> "Playback interrupted. Tap Try again when ready."
                        !PlaybackPolicy.canAutoRetry(retryCount) -> "Can't play right now. Check your connection and try again."
                        else -> "Video interrupted. Preparing to reconnect…"
                    },
                    color = Color.White
                )
                Spacer(Modifier.height(8.dp))
                if (retryPending && isOnline) {
                    TitaniumLoading(AddisCinema.accent,24.dp)
                } else if (isOnline && inForeground && !credentialRejected) {
                    AddisButton(onClick = {
                        retryCount = 0
                        transientFailure=true
                        resumeAfterFailure=true
                        failurePositionMs = player.currentPosition.coerceAtLeast(failurePositionMs)
                        player.seekTo(failurePositionMs)
                        player.prepare()
                        player.playWhenReady = true
                        buffering = true
                        playbackError = false
                    }) { Text("Try again") }
                }
            }
        }
        if(signaturePending&&!originBlocked&&inForeground&&!miniMode&&!pipMode){
            CinemaSignatureIntro(onStarted=onSignatureConsumed,onFinished={onSignatureConsumed();signaturePending=false})
        }
    }
    if(miniMode){
        Row(Modifier.fillMaxSize().padding(start=72.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f).clickable(onClick=onExpandMini).padding(vertical=8.dp)){
                Text(miniTitle,style=AddisScript.titleStyle(miniTitle,AddisType.subtitle),color=Color.White,maxLines=2,overflow=TextOverflow.Ellipsis)
                Text("Episode "+episodeNumber,style=AddisType.caption,color=Color.LightGray)
            }
            IconButton(onClick={if(playingIntent)player.pause() else if(playbackEnded){player.seekTo(0);player.play()} else player.play()}){Icon(if(playingIntent)Icons.Default.Pause else Icons.Default.PlayArrow,"Play or pause",tint=Color.White)}
            IconButton(onClick=onExpandMini){Icon(Icons.Default.Fullscreen,"Expand player",tint=Color.White)}
            IconButton(onClick=onCloseMini){Icon(Icons.Default.Close,"Close player",tint=Color.White)}
        }
    }
    }
}
