package et.addisreel.app

import android.os.Bundle
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

private val Gold = Color(0xFFFFC857)
private val Dark = Color(0xFF0C0C10)
private val Panel = Color(0xFF19191F)
private val Muted = Color(0xFFAAAAB5)
private data class Drama(val title:String, val genre:String, val episodes:Int, val description:String, val url:String? = null, val id:String = "", val posterUrl:String? = null)
private const val CATALOG_API = "https://addisreel-catalog.eddieaman475.workers.dev"
private val previewCatalog = listOf(
    Drama("Addis Love", "Romance", 12, "A story of love, family and difficult choices in Addis Ababa."),
    Drama("The Last Promise", "Drama", 8, "An Ethiopian family faces a life-changing secret."),
    Drama("Jimma Nights", "Mystery", 10, "A mystery unfolds over one unforgettable night."),
    Drama("Our Tomorrow", "Family", 6, "Two generations discover what truly matters.")
)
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
private fun fetchPublishedCatalog(): List<Drama> {
    val result = catalogResponse("/v1/catalog").getJSONArray("series")
    return buildList {
        for (i in 0 until result.length()) {
            val item = result.getJSONObject(i)
            val id = item.getString("id")
            val episodeCount = item.optInt("episodes", 0)
            if (episodeCount > 0 && id.matches(Regex("[a-z0-9][a-z0-9-]{0,63}"))) {
                add(Drama(
                    title = item.getString("title"),
                    genre = item.getString("genre"),
                    episodes = episodeCount,
                    description = item.optString("description", ""),
                    id = id,
                    posterUrl = CATALOG_API + "/v1/posters/" + id
                ))
            }
        }
    }
}
private fun fetchEpisodeStream(id: String, episode: Int): String? {
    val url = catalogResponse("/v1/play/" + id + "/" + episode).optString("playbackUrl")
    return url.takeIf { it.startsWith(CATALOG_API + "/v1/media/") && (it.endsWith(".m3u8") || it.endsWith(".mp4")) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        setContent { AddisReelApp() }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddisReelApp() {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("addisreel_library", android.content.Context.MODE_PRIVATE) }
    var catalog by remember { mutableStateOf(previewCatalog) }
    var remoteCatalogAvailable by remember { mutableStateOf(false) }
    var episodeUrl by remember { mutableStateOf<String?>(null) }
    var streamFailed by remember { mutableStateOf(false) }
    var streamRetry by remember { mutableIntStateOf(0) }
    var tab by remember { mutableIntStateOf(0) }
    var showEpisodes by remember { mutableStateOf(false) }
    var showFullDescription by remember { mutableStateOf(false) }
    var cinemaMode by remember { mutableStateOf(false) }
    var discoverQuery by remember { mutableStateOf("") }
    var discoverGenre by remember { mutableStateOf("All") }
    var discoverSort by remember { mutableStateOf("Featured") }
    var detailDrama by remember { mutableStateOf<Drama?>(null) }
    var recentlyWatched by remember { mutableStateOf(preferences.getString("recently_watched", "") ?: "") }
    var selected by remember { mutableStateOf(catalog.find { it.title == recentlyWatched } ?: catalog.first()) }
    var episode by remember { mutableIntStateOf(preferences.getInt("episode_" + selected.title, 1).coerceIn(1, selected.episodes)) }
    fun selectDrama(drama: Drama) {
        recentlyWatched = drama.title
        preferences.edit().putString("recently_watched", drama.title).apply()
        selected = drama
        showEpisodes = false
        showFullDescription = false
        cinemaMode = false
        episode = preferences.getInt("episode_" + drama.title, 1).coerceIn(1, drama.episodes)
    }
    fun selectEpisode(next: Int) {
        recentlyWatched = selected.title
        preferences.edit().putString("recently_watched", selected.title).apply()
        episode = next.coerceIn(1, selected.episodes)
        preferences.edit().putInt("episode_" + selected.title, episode).apply()
    }
    LaunchedEffect(Unit) {
        val remote = runCatching { withContext(Dispatchers.IO) { fetchPublishedCatalog() } }.getOrNull()
        if (!remote.isNullOrEmpty()) {
            catalog = remote
            remoteCatalogAvailable = true
            val restored = remote.find { it.title == recentlyWatched } ?: remote.first()
            selected = restored
            episode = preferences.getInt("episode_" + restored.title, 1).coerceIn(1, restored.episodes)
        }
    }
    LaunchedEffect(selected.id, episode, streamRetry) {
        episodeUrl = null
        streamFailed = false
        if (selected.id.isNotBlank()) {
            try {
                episodeUrl = withContext(Dispatchers.IO) { fetchEpisodeStream(selected.id, episode) }
                streamFailed = episodeUrl == null
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                streamFailed = true
            }
        }
    }
    var saved by remember { mutableStateOf(preferences.getStringSet("saved_titles", emptySet())?.toSet() ?: emptySet()) }
    fun toggleSaved(title: String) {
        val updated = if (title in saved) saved - title else saved + title
        saved = updated
        preferences.edit().putStringSet("saved_titles", updated).apply()
    }
    BackHandler(enabled = cinemaMode && tab == 0) { cinemaMode = false }
    MaterialTheme(colorScheme = darkColorScheme(primary=Gold, background=Dark, surface=Color(0xFF18181E))) {
        detailDrama?.let { drama ->
            AlertDialog(
                onDismissRequest = { detailDrama = null },
                icon = { Icon(Icons.Default.Movie, contentDescription = null, tint = Gold) },
                title = { Text(drama.title) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(drama.genre + "  •  " + drama.episodes + " episodes", color = Gold)
                        Text(drama.description)
                        Text(
                            if (drama.id.isBlank()) "Preview title · Streaming begins when licensed content is published." else "Licensed Ethiopian short-drama catalog.",
                            fontSize = 12.sp,
                            color = Color.LightGray
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        selectDrama(drama)
                        detailDrama = null
                        tab = 0
                    }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Text("Open series")
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        toggleSaved(drama.title)
                    }) {
                        Icon(
                            if (drama.title in saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = null
                        )
                        Text(if (drama.title in saved) "Saved" else "Save")
                    }
                }
            )
        }
        if (showEpisodes) {
            ModalBottomSheet(
                onDismissRequest = { showEpisodes = false },
                containerColor = Color(0xFF1D1D24),
                dragHandle = { BottomSheetDefaults.DragHandle(color = Gold) }
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    Text(selected.title, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    Text("${selected.episodes} short episodes · Select an episode", color = Gold, fontSize = 12.sp)
                    Spacer(Modifier.height(14.dp))
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 450.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items((1..selected.episodes).toList()) { number ->
                            val active = number == episode
                            Surface(
                                onClick = { selectEpisode(number); showEpisodes = false },
                                shape = RoundedCornerShape(14.dp),
                                color = if (active) Color(0xFF403526) else Color(0xFF292930),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        if (active) Icons.Default.PlayCircle else Icons.Default.Movie,
                                        contentDescription = null,
                                        tint = if (active) Gold else Color.LightGray
                                    )
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("Episode $number", fontWeight = FontWeight.SemiBold)
                                        if (active) Text("Current episode", fontSize = 11.sp, color = Gold)
                                    }

                                }
                            }
                        }
                    }
                }
            }
        }
        Scaffold(containerColor=Dark, bottomBar={
            if (!cinemaMode || tab != 0) NavigationBar(containerColor=Panel, tonalElevation=0.dp) {
                listOf(Triple("Watch", Icons.Default.PlayCircle,0), Triple("Discover",Icons.Default.Search,1), Triple("Library",Icons.Default.Bookmark,2), Triple("Premium",Icons.Default.Diamond,3)).forEach { (name,icon,index) ->
                    NavigationBarItem(selected=tab==index,onClick={tab=index; cinemaMode=false},icon={Icon(icon,contentDescription=name, modifier=Modifier.size(23.dp))},label={Text(name, fontSize=11.sp, fontWeight=if(tab==index) FontWeight.SemiBold else FontWeight.Normal)},colors=NavigationBarItemDefaults.colors(selectedIconColor=Gold,selectedTextColor=Gold,unselectedIconColor=Muted,unselectedTextColor=Muted,indicatorColor=Color(0xFF333027)))
                }
            }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                when(tab) {
                    0 -> {
                        Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF101016))) {
                            val videoUrl = if (selected.id.isNotBlank()) episodeUrl else selected.url
                            if (videoUrl != null) {
                                Video(videoUrl, selected.title + "_episode_" + episode)
                            } else {
                                if (selected.posterUrl != null) {
                                    PosterArt(selected, Modifier.matchParentSize())
                                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .55f)))
                                }
                                Column(
                                    Modifier.align(Alignment.Center).fillMaxWidth()
                                        .pointerInput(selected.title, episode) {
                                            var dragDistance = 0f
                                            detectVerticalDragGestures(
                                                onDragStart = { dragDistance = 0f },
                                                onVerticalDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragDistance += dragAmount
                                                },
                                                onDragEnd = {
                                                    if (dragDistance < -90f && episode < selected.episodes) selectEpisode(episode + 1)
                                                    if (dragDistance > 90f && episode > 1) selectEpisode(episode - 1)
                                                    dragDistance = 0f
                                                },
                                                onDragCancel = { dragDistance = 0f }
                                            )
                                        }.padding(vertical = 32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (selected.id.isBlank() || streamFailed) {
                                        Icon(Icons.Default.Movie, null, Modifier.size(44.dp), tint=Gold)
                                    } else {
                                        CircularProgressIndicator(color=Gold, modifier=Modifier.size(32.dp), strokeWidth=2.dp)
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    Text(if (selected.id.isBlank()) "Ethiopian stories. Coming soon." else if (streamFailed) "Episode unavailable" else "Preparing your episode", color=Color.White, fontWeight=FontWeight.SemiBold)
                                    Text(if (selected.id.isBlank()) "Licensed episodes will play here" else if (streamFailed) "Check your connection and try again" else "Connecting to the stream",fontSize=12.sp,color=Color.LightGray)
                                    if (streamFailed) TextButton(onClick={streamRetry++}) { Text("Retry") }
                                    Spacer(Modifier.height(16.dp))
                                    Text("Swipe up for next episode · down for previous", fontSize=11.sp, color=Color.Gray)
                                }
                            }
                            if (!cinemaMode) {
                                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(96.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha=.8f), Color.Transparent))))
                                Text("AddisReel", Modifier.align(Alignment.TopStart).padding(start=18.dp, top=20.dp), color=Color.White, fontSize=21.sp, fontWeight=FontWeight.Bold)
                                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.43f).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha=.94f)))))
                            }
                            IconButton(onClick = { cinemaMode = !cinemaMode }, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).background(Color(0x990C0C10), RoundedCornerShape(50))) {
                                Icon(if (cinemaMode) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, contentDescription = if (cinemaMode) "Exit cinema mode" else "Cinema mode", tint = Gold)
                            }
                            if (!cinemaMode) Column(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                FilledTonalIconButton(onClick = { toggleSaved(selected.title) }) {
                                    Icon(if (selected.title in saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, contentDescription = "Save series")
                                }
                                FilledTonalIconButton(onClick = { showEpisodes = true }) {
                                    Icon(Icons.Default.VideoLibrary, contentDescription = "Choose episode")
                                }
                                FilledTonalIconButton(onClick = { detailDrama = selected }) {
                                    Icon(Icons.Default.Info, contentDescription = "Series information")
                                }
                            }
                            if (!cinemaMode) Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start=18.dp, end=72.dp, bottom=12.dp)) {
                                Text("${selected.genre.uppercase()}  ·  EPISODE $episode / ${selected.episodes}", color=Gold, fontWeight=FontWeight.Bold,fontSize=11.sp)
                                Text(selected.title,fontSize=27.sp,fontWeight=FontWeight.Bold, maxLines=2, overflow=TextOverflow.Ellipsis, color=Color.White)
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(progress = { episode.toFloat() / selected.episodes.toFloat() }, modifier = Modifier.fillMaxWidth().height(4.dp), color = Gold, trackColor = Color(0xFF34343B))
                                Text(selected.description, modifier = Modifier.clickable { showFullDescription = !showFullDescription }, maxLines = if (showFullDescription) 4 else 2, overflow = TextOverflow.Ellipsis, color=Color.LightGray)
                                Text(if (showFullDescription) "Show less" else "More about this story", modifier = Modifier.clickable { showFullDescription = !showFullDescription }, fontSize = 11.sp, color = Gold)
                                TextButton(onClick={showEpisodes=true}) { Icon(Icons.Default.List,contentDescription=null); Spacer(Modifier.width(6.dp)); Text("Episodes  •  $episode / ${selected.episodes}") }
                                Row(horizontalArrangement=Arrangement.spacedBy(8.dp), verticalAlignment=Alignment.CenterVertically) {
                                    IconButton(onClick={selectEpisode(episode-1)},enabled=episode>1) { Icon(Icons.Default.SkipPrevious,contentDescription="Previous episode") }
                                    Button(onClick={selectEpisode(episode+1)},enabled=episode<selected.episodes, shape=RoundedCornerShape(12.dp), modifier=Modifier.weight(1f), contentPadding=PaddingValues(horizontal=10.dp)) { Text("Next episode", maxLines=1, fontSize=12.sp); Icon(Icons.Default.SkipNext,null,modifier=Modifier.size(18.dp)) }
                                }
                            }
                        }
                         
                    }
                    1 -> {
                        Header("Discover")
                        if (!remoteCatalogAvailable) Text("Preview titles · Licensed streaming catalog is not yet available", modifier=Modifier.padding(horizontal=16.dp, vertical=4.dp), fontSize=11.sp, color=Gold)
                        val genres = remember(catalog) { listOf("All") + catalog.map { it.genre }.distinct() }
                        LaunchedEffect(genres) { if (discoverGenre !in genres) discoverGenre = "All" }
                        val matches = catalog.filter { drama ->
                            (discoverGenre == "All" || drama.genre == discoverGenre) &&
                                (discoverQuery.isBlank() ||
                                    drama.title.contains(discoverQuery.trim(), ignoreCase = true) ||
                                    drama.genre.contains(discoverQuery.trim(), ignoreCase = true) ||
                                    drama.description.contains(discoverQuery.trim(), ignoreCase = true))
                        }
                        val filtered = when (discoverSort) {
                            "A–Z" -> matches.sortedBy { it.title }
                            "Most episodes" -> matches.sortedByDescending { it.episodes }
                            else -> matches
                        }
                        Column(Modifier.fillMaxSize()) {
                            OutlinedTextField(
                                value = discoverQuery,
                                onValueChange = { discoverQuery = it },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                placeholder = { Text("Search movies, stories, genres", fontSize=13.sp) },
                                shape = RoundedCornerShape(16.dp),
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                singleLine = true,
                                trailingIcon = {
                                    if (discoverQuery.isNotEmpty()) {
                                        IconButton(onClick = { discoverQuery = "" }) {
                                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                                        }
                                    }
                                }
                            )
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                genres.forEach { genre ->
                                    FilterChip(
                                        selected = discoverGenre == genre,
                                        onClick = { discoverGenre = genre },
                                        label = { Text(genre) }
                                    )
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Sort, contentDescription = null, tint = Color.LightGray)
                                listOf("Featured", "A–Z", "Most episodes").forEach { sort ->
                                    FilterChip(
                                        selected = discoverSort == sort,
                                        onClick = { discoverSort = sort },
                                        label = { Text(sort) }
                                    )
                                }
                            }
                            LazyColumn(
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (discoverQuery.isBlank() && discoverGenre == "All") {
                                    item {
                                        FeaturedDrama(catalog.first(), remoteCatalogAvailable) {
                                            selectDrama(catalog.first())
                                            tab = 0
                                        }
                                    }
                                }
                                item { Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween, verticalAlignment=Alignment.CenterVertically) { Text("Explore stories", fontSize=20.sp, fontWeight=FontWeight.Bold); Text("${filtered.size} series", fontSize=12.sp, color=Muted) } }
                                if (filtered.isEmpty()) {
                                    item {
                                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(Icons.Default.SearchOff, contentDescription = null, tint = Gold, modifier = Modifier.size(44.dp))
                                            Spacer(Modifier.height(12.dp))
                                            Text("No dramas found", fontWeight = FontWeight.Bold)
                                            Text("Try another title or genre", color = Color.LightGray)
                                            TextButton(onClick = { discoverQuery = ""; discoverGenre = "All" }) { Text("Clear filters") }
                                        }
                                    }
                                }
                                items(filtered.chunked(2), key={ row -> row.joinToString("|") { it.id.ifBlank { it.title } } }) { row ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                        row.forEach { drama ->
                                            PosterTile(drama, Modifier.weight(1f)) { detailDrama=drama }
                                        }
                                        if (row.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    2 -> {
                        Header("My Library")
                        val collection = remember(catalog, saved) { catalog.filter { it.title in saved } }
                        val recent = catalog.find { it.title == recentlyWatched }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start=18.dp, end=18.dp, bottom=24.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            if (recent != null) {
                                item {
                                    Text("Continue watching", fontSize=20.sp, fontWeight=FontWeight.Bold)
                                }
                                item {
                                    val resumeEpisode = preferences.getInt("episode_" + recent.title, 1).coerceIn(1, recent.episodes)
                                    ResumeDrama(recent, resumeEpisode) { selectDrama(recent); tab=0 }
                                }
                            }
                            item {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween, verticalAlignment=Alignment.CenterVertically) {
                                    Text("My watchlist", fontSize=20.sp, fontWeight=FontWeight.Bold)
                                    Text("${collection.size} saved", fontSize=12.sp, color=Muted)
                                }
                            }
                            if (collection.isEmpty()) {
                                item {
                                    Column(
                                        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(24.dp),
                                        horizontalAlignment=Alignment.CenterHorizontally,
                                        verticalArrangement=Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(Icons.Default.BookmarkBorder, contentDescription=null, modifier=Modifier.size(42.dp), tint=Gold)
                                        Text("Make it your collection", fontSize=19.sp, fontWeight=FontWeight.Bold)
                                        Text("Save a story to find it here whenever you return.", fontSize=13.sp, color=Muted)
                                        Button(onClick={ tab=1 }, shape=RoundedCornerShape(12.dp)) { Text("Discover stories") }
                                    }
                                }
                            } else {
                                items(collection, key={ it.id.ifBlank { it.title } }) { drama ->
                                    val lastEpisode = preferences.getInt("episode_" + drama.title, 1).coerceIn(1, drama.episodes)
                                    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(10.dp), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                        PosterArt(drama, Modifier.size(76.dp, 106.dp).clip(RoundedCornerShape(9.dp)).clickable { selectDrama(drama); tab=0 })
                                        Column(Modifier.weight(1f).clickable { selectDrama(drama); tab=0 }, verticalArrangement=Arrangement.spacedBy(6.dp)) {
                                            Text(drama.title, fontWeight=FontWeight.SemiBold, fontSize=16.sp, maxLines=2, overflow=TextOverflow.Ellipsis)
                                            Text(drama.genre, color=Muted, fontSize=12.sp)
                                            Text("Episode $lastEpisode / ${drama.episodes}", color=Gold, fontSize=11.sp)
                                        }
                                        IconButton(onClick={ toggleSaved(drama.title) }) {
                                            Icon(Icons.Default.BookmarkRemove, contentDescription="Remove ${drama.title} from watchlist", tint=Muted)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        Header("Premium")
                        LazyColumn(
                            modifier=Modifier.fillMaxSize(),
                            contentPadding=PaddingValues(start=18.dp, end=18.dp, bottom=24.dp),
                            verticalArrangement=Arrangement.spacedBy(18.dp)
                        ) {
                            item {
                                Column(
                                    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFF433323), Panel, Dark)), RoundedCornerShape(22.dp)).padding(22.dp),
                                    verticalArrangement=Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(Icons.Default.Diamond, null, Modifier.size(38.dp), tint=Gold)
                                    Text("ADDISREEL PREMIUM", color=Gold, fontSize=11.sp, fontWeight=FontWeight.Bold, letterSpacing=1.6.sp)
                                    Text("More stories.\nMore cinema.", fontSize=32.sp, fontWeight=FontWeight.Bold, color=Color.White, lineHeight=36.sp)
                                    Text("Our premium membership is being prepared. Checkout is not available yet.", color=Color.LightGray, fontSize=14.sp)
                                    Surface(color=Gold.copy(alpha=.12f), shape=RoundedCornerShape(8.dp)) {
                                        Text("COMING SOON", Modifier.padding(horizontal=10.dp, vertical=6.dp), color=Gold, fontWeight=FontWeight.SemiBold, fontSize=11.sp)
                                    }
                                }
                            }
                            item {
                                Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(18.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                    Text("Local payment options", fontWeight=FontWeight.SemiBold, fontSize=17.sp)
                                    Text("Planned: telebirr, Ethiopian banks and local payment gateway.", color=Muted, fontSize=13.sp)
                                    Text("No payment is collected at this time.", color=Muted, fontSize=12.sp)
                                }
                            }
                            item {
                                Text("App updates", fontSize=20.sp, fontWeight=FontWeight.Bold)
                                Spacer(Modifier.height(10.dp))
                                InAppUpdatePanel()
                            }
                        }
                    }
                }
            }
        }
    }
}
@Composable private fun Header(title:String) {
    Column(Modifier.fillMaxWidth().padding(horizontal=18.dp, vertical=12.dp)) {
        Text("ADDISREEL", color=Gold, fontSize=10.sp, fontWeight=FontWeight.Bold, letterSpacing=2.sp)
        Spacer(Modifier.height(3.dp))
        Text(title, fontSize=28.sp, fontWeight=FontWeight.Bold, color=Color.White)
    }
}

@Composable private fun PosterArt(drama: Drama, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val colors = when(drama.genre) {
        "Romance" -> listOf(Color(0xFF70334E), Color(0xFF24121F))
        "Mystery" -> listOf(Color(0xFF244B5B), Color(0xFF101C29))
        "Family" -> listOf(Color(0xFF6A512E), Color(0xFF241B17))
        else -> listOf(Color(0xFF543E66), Color(0xFF1B1729))
    }
    Box(modifier.background(Brush.verticalGradient(colors)), contentAlignment=Alignment.Center) {
        Icon(Icons.Default.Movie, contentDescription=null, tint=Gold.copy(alpha=.65f), modifier=Modifier.size(36.dp))
        drama.posterUrl?.let { url ->
            val request=remember(context,url) { ImageRequest.Builder(context).data(url).crossfade(120).build() }
            AsyncImage(model=request, contentDescription=null, contentScale=ContentScale.Crop, modifier=Modifier.matchParentSize())
        }
    }
}

@Composable private fun ResumeDrama(drama:Drama, episode:Int, onClick:()->Unit) {
    Card(onClick=onClick, modifier=Modifier.fillMaxWidth(), shape=RoundedCornerShape(16.dp), colors=CardDefaults.cardColors(containerColor=Panel)) {
        Row(Modifier.padding(12.dp), horizontalArrangement=Arrangement.spacedBy(14.dp), verticalAlignment=Alignment.CenterVertically) {
            PosterArt(drama, Modifier.size(92.dp, 130.dp).clip(RoundedCornerShape(10.dp)))
            Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(drama.title, fontSize=19.sp, fontWeight=FontWeight.Bold, maxLines=2, overflow=TextOverflow.Ellipsis)
                Text("Episode $episode of ${drama.episodes}", color=Muted, fontSize=12.sp)
                LinearProgressIndicator(progress={episode.toFloat()/drama.episodes.toFloat()}, modifier=Modifier.fillMaxWidth().height(3.dp), color=Gold, trackColor=Color(0xFF34343B))
                Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.PlayArrow, contentDescription=null, tint=Gold, modifier=Modifier.size(20.dp))
                    Text("Resume watching", color=Gold, fontSize=12.sp, fontWeight=FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable private fun FeaturedDrama(drama:Drama, published:Boolean, onClick:()->Unit) {
    Card(onClick=onClick, modifier=Modifier.fillMaxWidth(), shape=RoundedCornerShape(18.dp), colors=CardDefaults.cardColors(containerColor=Panel)) {
        Box(Modifier.fillMaxWidth().height(250.dp)) {
            PosterArt(drama, Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha=.15f), Color.Transparent, Color.Black.copy(alpha=.96f)))))
            Column(Modifier.align(Alignment.BottomStart).padding(18.dp), verticalArrangement=Arrangement.spacedBy(7.dp)) {
                Text(if(published) "FEATURED STORY" else "CATALOG PREVIEW", fontSize=10.sp, color=Gold, fontWeight=FontWeight.Bold, letterSpacing=1.5.sp)
                Text(drama.title, fontSize=27.sp, color=Color.White, fontWeight=FontWeight.Bold, maxLines=2, overflow=TextOverflow.Ellipsis)
                Text("${drama.genre}  ·  ${drama.episodes} episodes", fontSize=12.sp, color=Color.LightGray)
                Surface(shape=RoundedCornerShape(12.dp), color=Gold, contentColor=Dark) {
                    Row(Modifier.padding(horizontal=12.dp, vertical=8.dp), verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Default.PlayArrow, contentDescription=null, modifier=Modifier.size(18.dp))
                        Text(if(published) "Watch series" else "Open preview", fontWeight=FontWeight.SemiBold, fontSize=12.sp)
                    }
                }
            }
        }
    }
}

@Composable private fun PosterTile(drama:Drama, modifier:Modifier, onClick:()->Unit) {
    Card(onClick=onClick, modifier=modifier, shape=RoundedCornerShape(14.dp), colors=CardDefaults.cardColors(containerColor=Panel)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f/3f)) {
            PosterArt(drama, Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha=.8f)))))
            Text("${drama.episodes} EP", Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Color.Black.copy(alpha=.7f), RoundedCornerShape(6.dp)).padding(horizontal=6.dp, vertical=4.dp), fontSize=10.sp, color=Color.White, fontWeight=FontWeight.SemiBold)
        }
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(drama.title, fontSize=14.sp, fontWeight=FontWeight.SemiBold, maxLines=1, overflow=TextOverflow.Ellipsis)
            Text(drama.genre, color=Muted, fontSize=11.sp, maxLines=1, overflow=TextOverflow.Ellipsis)
        }
    }
}
@Composable private fun DramaRow(drama: Drama, onClick: () -> Unit) {
    val posterColors = when (drama.genre) {
        "Romance" -> listOf(Color(0xFF70334E), Color(0xFF24121F))
        "Mystery" -> listOf(Color(0xFF244B5B), Color(0xFF101C29))
        "Family" -> listOf(Color(0xFF6A512E), Color(0xFF241B17))
        else -> listOf(Color(0xFF543E66), Color(0xFF1B1729))
    }
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1D1D24))
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                Modifier.size(width = 104.dp, height = 144.dp)
                    .background(Brush.verticalGradient(posterColors), RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (drama.posterUrl != null) {
                    AsyncImage(model = drama.posterUrl, contentDescription = "Poster for " + drama.title,
                        contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(38.dp), tint = Gold)
                    Spacer(Modifier.height(8.dp))
                    Text("ADDISREEL", fontSize = 9.sp, color = Gold, fontWeight = FontWeight.Bold)
                    Text("Poster coming soon", fontSize = 8.sp, color = Color.LightGray)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(drama.title, fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(drama.genre.uppercase(), color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("${drama.episodes} short episodes", fontSize = 12.sp, color = Color.LightGray)
                Text(drama.description, maxLines = 3, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = Color.LightGray)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp), tint = Gold)
                    Spacer(Modifier.width(5.dp))
                    Text("View series details", fontSize = 11.sp, color = Gold)
                }
            }
        }
    }
}
@Composable private fun Video(url:String, episodeKey:String) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val preferences = remember(context) { context.getSharedPreferences("addisreel_playback", android.content.Context.MODE_PRIVATE) }
    val positionKey = remember(url, episodeKey) {
        val bytes = java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        "position_" + bytes.joinToString("") { "%02x".format(it) } + "_" + episodeKey
    }
    val player = remember(url, episodeKey) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            val savedPosition = preferences.getLong(positionKey, 0L)
            if (savedPosition > 0L) seekTo(savedPosition)
            repeatMode = ExoPlayer.REPEAT_MODE_OFF
            playWhenReady = true
            prepare()
        }
    }
    var buffering by remember(url, episodeKey) { mutableStateOf(true) }
    var playbackError by remember(url, episodeKey) { mutableStateOf(false) }
    var playbackEnded by remember(url, episodeKey) { mutableStateOf(false) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                playbackEnded = state == Player.STATE_ENDED
                if (state == Player.STATE_ENDED) preferences.edit().remove(positionKey).apply()
            }
            override fun onPlayerError(error: PlaybackException) {
                buffering = false
                playbackError = true
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (player.playbackState != Player.STATE_ENDED && player.currentPosition > 0L) {
                    preferences.edit().putLong(positionKey, player.currentPosition).apply()
                }
                player.pause()
            }
        }
        player.addListener(listener)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            if (player.playbackState != Player.STATE_ENDED && player.currentPosition > 0L) {
                preferences.edit().putLong(positionKey, player.currentPosition).apply()
            }
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            player.removeListener(listener)
            player.release()
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = {
                PlayerView(it).apply {
                    this.player = player
                    useController = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    keepScreenOn = true
                }
            },
            modifier = Modifier.fillMaxSize(),
            update = { view -> if (view.player !== player) view.player = player }
        )
        if (buffering && !playbackError) {
            CircularProgressIndicator(color = Gold)
        }
        if (playbackEnded && !playbackError) {
            Button(onClick = { player.seekTo(0); player.play(); playbackEnded = false }) {
                Icon(Icons.Default.Replay, contentDescription = null)
                Text("Replay episode")
            }
        }
        if (playbackError) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Video couldn't load", color = Color.White)
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    playbackError = false
                    buffering = true
                    player.prepare()
                    player.playWhenReady = true
                }) { Text("Try again") }
            }
        }
    }
}
