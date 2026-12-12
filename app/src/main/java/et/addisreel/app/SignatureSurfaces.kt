package et.addisreel.app

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

/** Stop automatic paging as soon as touch exploration becomes active. */
@Composable internal fun rememberExploration():Boolean {
    val context=LocalContext.current
    val manager=remember(context){context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager}
    var active by remember(manager){mutableStateOf(manager.isTouchExplorationEnabled)}
    DisposableEffect(manager){
        val listener=AccessibilityManager.TouchExplorationStateChangeListener{active=it}
        manager.addTouchExplorationStateChangeListener(listener)
        onDispose{manager.removeTouchExplorationStateChangeListener(listener)}
    }
    return active
}

@Composable internal fun PosterHeading(title:String,centered:Boolean){
    val (primary,translation)=remember(title){SignaturePolicy.posterTitle(title)}
    val align=if(centered)androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start
    Text(primary,style=AddisScript.titleStyle(primary,AddisType.display),color=Color.White,
        modifier=Modifier.fillMaxWidth(),textAlign=align,maxLines=if(centered)2 else Int.MAX_VALUE,overflow=TextOverflow.Ellipsis)
    if(translation!=null){
        Text(translation,style=AddisType.subtitle,color=Color.White,modifier=Modifier.fillMaxWidth(),
            textAlign=align,maxLines=if(centered)2 else Int.MAX_VALUE,overflow=TextOverflow.Ellipsis)
    }
}

@Composable internal fun SignatureDetailArt(title:String,genre:String,poster:String?,count:Int,onClose:()->Unit){
    var palette by remember(poster){mutableStateOf(PosterGradientPolicy.fallback)}
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(AddisRadius.card)).background(Color(palette.first))){
        val clearArt=(maxWidth*.74f).coerceIn(172.dp,328.dp)
        if(poster!=null)AsyncImage(model=posterModel(poster,720,1080,samplePalette=true),contentDescription=null,
            onSuccess={palette=posterPalette(it.result.drawable)},contentScale=ContentScale.Crop,
            alignment=Alignment.TopCenter,modifier=Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(alpha=.12f),.40f to Color.Transparent,
            .72f to Color(palette.first).copy(alpha=.90f),1f to Color(palette.second))))
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            .38f to Color.Transparent,.74f to Color.Black.copy(alpha=.37f),1f to Color.Black.copy(alpha=.56f))))
        Column(Modifier.fillMaxWidth().padding(start=16.dp,end=16.dp,top=clearArt,bottom=18.dp),
            verticalArrangement=Arrangement.Bottom){
            PosterHeading(title,centered=false)
            Spacer(Modifier.height(6.dp))
            Text(listOf(genre,DiscoveryLayout.episodeCount(count)).filter{it.isNotBlank()}.joinToString("  ·  "),
                style=AddisType.action,color=Color.White.copy(alpha=.86f))
        }
        IconButton(onClick=onClose,modifier=Modifier.align(Alignment.TopEnd).padding(8.dp),
            colors=IconButtonDefaults.iconButtonColors(containerColor=Color.Black.copy(alpha=.56f),contentColor=Color.White)){
            Icon(Icons.Default.Close,"Close story details")
        }
    }
}

@Composable internal fun SignatureChapter(chapter:SignatureEpisode,completed:Boolean,next:Boolean,locked:Boolean,onChoose:()->Unit){
    val p=AddisColors.current
    val id=chapter.number
    val title=chapter.title.takeUnless{it.isBlank() || it.equals("Episode $id",true)}
    val caption=listOfNotNull(when {
        locked -> "Access required"
        completed -> "Watched"
        next -> "Up next"
        else -> null
    },SignaturePolicy.runtime(chapter.seconds)).joinToString("  ·  ")
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(AddisRadius.medium))
        .background(if(next)p.selected else p.surface)
        .clickable(role=Role.Button,onClick=onChoose).padding(horizontal=12.dp,vertical=12.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Text(id.toString().padStart(2,'0'),style=AddisType.subtitle,color=if(next)originAccent() else p.textMuted)
        Column(Modifier.weight(1f)){
            val heading=title?:"Episode $id"
            Text(heading,style=AddisScript.titleStyle(heading,AddisType.action),color=p.textPrimary,maxLines=2,overflow=TextOverflow.Ellipsis)
            if(caption.isNotEmpty())Text(caption,style=AddisType.caption,color=p.textSecondary)
        }
        Icon(when {locked->Icons.Default.Lock;completed->Icons.Default.CheckCircle;else->Icons.Default.PlayCircle},
            if(locked)"Check access for episode $id" else if(completed)"Replay episode $id" else "Play episode $id",
            tint=if(next)originAccent() else p.textSecondary,modifier=Modifier.size(24.dp))
    }
}

@Composable internal fun SignatureLoading(){
    val p=AddisColors.current
    Column(Modifier.fillMaxSize().padding(horizontal=16.dp,vertical=8.dp)
        .semantics{contentDescription="Loading stories";liveRegion=LiveRegionMode.Polite},
        verticalArrangement=Arrangement.spacedBy(16.dp)){
        Box(Modifier.weight(1.7f).fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(p.surface,p.elevated,p.surface))),contentAlignment=Alignment.Center){
            OriginRibbon(Modifier.size(44.dp),1f)
            if(!AddisMotion.isReduced())CircularProgressIndicator(Modifier.size(64.dp),color=originAccent(),strokeWidth=2.dp)
        }
        Box(Modifier.width(144.dp).height(16.dp).background(p.elevated,RoundedCornerShape(6.dp)))
        Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            repeat(3){Box(Modifier.weight(1f).fillMaxHeight().background(p.surface,RoundedCornerShape(12.dp)))}
        }
    }
}
