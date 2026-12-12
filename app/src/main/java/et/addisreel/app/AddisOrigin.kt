package et.addisreel.app

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.launch
import java.util.Locale

private val OriginRed=Color(0xFFFF343B)
private val OriginBase=Color(0xFF101318)
private val OriginEase=CubicBezierEasing(.16f,1f,.30f,1f)

private data class OriginCopy(val titles:List<String>,val descriptions:List<String>,val tagline:String,val skip:String,val next:String,val back:String,val guest:String)
private val originEnglish=OriginCopy(
    listOf("Stories without limits","Every episode, an emotion","Discover your next story","Your cinema. Your control.","Welcome to AddisReel"),
    listOf("Short movies. Big emotions. A world of stories.","Immerse yourself in unforgettable episodic storytelling.","Explore genres and find recommendations inspired by your viewing.","Adjust brightness and volume, save stories and pick up where you left off.","Your next favorite story is waiting. Explore available movies as a guest."),
    "Every story. A new world.","Skip","Next","Back","Continue as guest")
private val originAmharic=OriginCopy(
    listOf("ድንበር የሌላቸው ታሪኮች","እያንዳንዱ ክፍል፣ አዲስ ስሜት","ቀጣዩን ታሪክ ያግኙ","ሲኒማዎ፣ በእጅዎ","እንኳን ወደ AddisReel በደህና መጡ"),
    listOf("አጫጭር ፊልሞች። ታላቅ ስሜት።","የማይረሱ ተከታታይ ታሪኮችን ይመልከቱ።","የሚወዷቸውን የፊልም ዘውጎች ያግኙ።","ብርሃንና ድምፅ ያስተካክሉ፣ ፊልሞችን ያስቀምጡ።","የሚገኙትን ፊልሞች እንደ እንግዳ ያስሱ።"),
    "እያንዳንዱ ታሪክ። አዲስ ዓለም።","ዝለል","ቀጣይ","ተመለስ","እንደ እንግዳ ቀጥል")

/** The intro is a local, bounded animation. It neither signs users in nor waits on a network. */
@Composable internal fun AddisOriginGate(recreated:Boolean=false,content:@Composable ()->Unit){
    val context=LocalContext.current
    val prefs=remember(context){context.getSharedPreferences("addisreel_origin_v1",0)}
    val reduced=AddisMotion.isReduced()
    val alreadyOnboarded=remember{prefs.getBoolean("onboarding_complete",false)}
    var complete by remember{mutableStateOf(alreadyOnboarded)}
    var accountMode by remember{mutableStateOf<String?>(null)}
    var ownerAuthorized by remember{mutableStateOf(false)}
    var introducing by remember{mutableStateOf(!complete&&OriginPolicy.shouldIntroduce(prefs.getBoolean("intro_seen",false),reduced,recreated))}
    var chapter by remember{mutableIntStateOf(OriginPolicy.chapter(prefs.getInt("chapter",0)))}
    var language by remember{mutableStateOf(prefs.getString("language",if(Locale.getDefault().language=="am")"am" else "en")?:"en")}
    val copy=if(language=="am")originAmharic else originEnglish
    fun finishIntro(){prefs.edit().putBoolean("intro_seen",true).apply();introducing=false}
    fun enterGuest(){prefs.edit().putBoolean("intro_seen",true).putBoolean("onboarding_complete",true).remove("chapter").apply();introducing=false;complete=true}
    LaunchedEffect(recreated){if(recreated&&!alreadyOnboarded)prefs.edit().putBoolean("intro_seen",true).apply()}
    if(complete){ReturningOriginGate(alreadyOnboarded&&!recreated,copy.tagline,content);return}

    // Immersive presentation only during the introduction and onboarding.
    val activity=context as? Activity
    DisposableEffect(activity,accountMode){
        val window=activity?.window
        val controller=window?.let{WindowCompat.getInsetsController(it,it.decorView)}
        val oldBehavior=controller?.systemBarsBehavior
        controller?.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if(accountMode==null)controller?.hide(WindowInsetsCompat.Type.systemBars()) else controller?.show(WindowInsetsCompat.Type.systemBars())
        onDispose{
            controller?.show(WindowInsetsCompat.Type.systemBars())
            if(oldBehavior!=null)controller?.systemBarsBehavior=oldBehavior
        }
    }
    val elapsed=remember{Animatable(if(introducing)0f else OriginPolicy.INTRO_MS.toFloat())}
    LaunchedEffect(introducing,reduced){
        if(introducing){
            elapsed.animateTo(OriginPolicy.INTRO_MS.toFloat(),tween(OriginPolicy.introDuration(reduced),easing=LinearEasing))
            finishIntro()
        }
    }
    val time=elapsed.value
    val progress=OriginEase.transform(OriginPolicy.progress(time,0f,1500f))
    val reveal=OriginEase.transform(OriginPolicy.progress(time,600f,1500f))
    val wordA=OriginEase.transform(OriginPolicy.progress(time,1500f,2100f))
    val wordB=OriginEase.transform(OriginPolicy.progress(time,1650f,2300f))
    val line=OriginEase.transform(OriginPolicy.progress(time,2250f,2900f))
    val introAlpha=1f-OriginEase.transform(OriginPolicy.progress(time,3150f,3500f))
    BoxWithConstraints(Modifier.fillMaxSize().background(OriginBase)){
        OriginAtmosphere(progress,if(introducing)time/3500f else .75f)
        if(accountMode!=null){
            BackHandler{accountMode=null}
            key(accountMode){OriginAccountScreen(ownerAuthorized=ownerAuthorized,onOwnerChanged={ownerAuthorized=it},
                onViewerChanged={},onGuest={enterGuest()},initialMode=accountMode?:"signin",onAuthenticated={enterGuest()},onBack={accountMode=null})}
        }else if(introducing){
            BackHandler{finishIntro()}
            Column(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal=24.dp).graphicsLayer{
                alpha=introAlpha;scaleX=1.10f-.10f*progress;scaleY=scaleX
            },horizontalAlignment=Alignment.CenterHorizontally){
                OriginRibbon(Modifier.size(120.dp),reveal)
                Spacer(Modifier.height(12.dp))
                OriginWordmark(wordA,wordB)
                Spacer(Modifier.height(2.dp))
                Text(copy.tagline,color=Color.White.copy(alpha=.78f),fontSize=13.sp,lineHeight=16.sp,textAlign=TextAlign.Center,
                    modifier=Modifier.graphicsLayer{alpha=line;translationY=(1f-line)*12.dp.toPx()})
            }
            Text("O R I G I N",color=Color.White.copy(alpha=.48f),fontSize=10.sp,letterSpacing=2.sp,
                modifier=Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom=28.dp).graphicsLayer{alpha=line})
            TextButton(onClick={finishIntro()},modifier=Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(12.dp)){
                Text(copy.skip,color=Color.White)
            }
        }else{
            val pager=rememberPagerState(initialPage=chapter){OriginPolicy.CHAPTERS}
            val scope=rememberCoroutineScope()
            LaunchedEffect(pager.settledPage){
                chapter=pager.settledPage
                prefs.edit().putInt("chapter",chapter).apply()
            }
            BackHandler{
                if(pager.currentPage>0)scope.launch{if(reduced)pager.scrollToPage(pager.currentPage-1) else pager.animateScrollToPage(pager.currentPage-1)}
                else enterGuest()
            }
            val calm=if(reduced)1f else 0f
            val appear=remember{Animatable(calm)}
            LaunchedEffect(reduced){appear.animateTo(1f,tween(if(reduced)0 else 380,easing=OriginEase))}
            Column(Modifier.fillMaxSize().safeDrawingPadding().graphicsLayer{alpha=appear.value}.padding(horizontal=22.dp,vertical=12.dp)){
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically){
                    OriginRibbon(Modifier.size(34.dp),1f)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick={language=if(language=="am")"en" else "am";prefs.edit().putString("language",language).apply()}){
                        Text(if(language=="am")"EN" else "አማ",color=Color.White)
                    }
                    TextButton(onClick={enterGuest()}){Text(copy.guest,color=Color.White)}
                }
                HorizontalPager(state=pager,modifier=Modifier.weight(1f).fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){page->
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=8.dp,vertical=12.dp),
                        horizontalAlignment=Alignment.CenterHorizontally){
                        OriginChapterArt(page,Modifier.fillMaxWidth().heightIn(max=210.dp).aspectRatio(1.5f))
                        Spacer(Modifier.height(18.dp))
                        Text("0"+(page+1)+" / 05",color=OriginCinemaAccent,fontSize=12.sp,letterSpacing=2.sp,fontWeight=FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        Text(copy.titles[page],color=Color.White,fontSize=30.sp,lineHeight=36.sp,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        Text(copy.descriptions[page],color=Color(0xFFD2CCD7),fontSize=15.sp,lineHeight=22.sp,textAlign=TextAlign.Center)
                    }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center){
                    repeat(OriginPolicy.CHAPTERS){index->
                        val width by animateFloatAsState(if(pager.currentPage==index)24f else 6f,animationSpec=if(reduced)snap() else tween(220),label="Origin chapter")
                        Box(Modifier.padding(horizontal=3.dp).width(width.dp).height(4.dp).background(if(index==pager.currentPage)OriginRed else Color.White.copy(alpha=.27f),RoundedCornerShape(4.dp)))
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    if(pager.currentPage>0)OutlinedIconButton(onClick={scope.launch{if(reduced)pager.scrollToPage(OriginPolicy.previous(pager.currentPage)) else pager.animateScrollToPage(OriginPolicy.previous(pager.currentPage))}},modifier=Modifier.size(48.dp)){
                        Icon(Icons.Outlined.ArrowBack,copy.back,tint=Color.White)
                    }
                    Button(onClick={
                        if(pager.currentPage==OriginPolicy.CHAPTERS-1)accountMode="create"
                        else scope.launch{if(reduced)pager.scrollToPage(OriginPolicy.next(pager.currentPage)) else pager.animateScrollToPage(OriginPolicy.next(pager.currentPage))}
                    },modifier=Modifier.weight(1f).heightIn(min=48.dp),shape=RoundedCornerShape(15.dp),
                        colors=ButtonDefaults.buttonColors(containerColor=OriginActionRed,contentColor=Color.White)){
                        Text(if(pager.currentPage==OriginPolicy.CHAPTERS-1)if(language=="am")"አካውንት ይፍጠሩ" else "Create account" else copy.next,fontWeight=FontWeight.SemiBold)
                        Spacer(Modifier.width(8.dp));Icon(Icons.Outlined.ArrowForward,null,modifier=Modifier.size(18.dp))
                    }
                }
                if(pager.currentPage==0){
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                        TextButton(onClick={accountMode="create"},modifier=Modifier.weight(1f)){
                            Text(if(language=="am")"አካውንት ይፍጠሩ" else "Create account",color=Color.White,textAlign=TextAlign.Center)
                        }
                        TextButton(onClick={accountMode="signin"},modifier=Modifier.weight(1f)){
                            Text(if(language=="am")"ይግቡ" else "Sign in",color=Color.White)
                        }
                    }
                }else if(pager.currentPage==OriginPolicy.CHAPTERS-1){
                    OutlinedButton(onClick={accountMode="signin"},modifier=Modifier.fillMaxWidth().padding(top=8.dp).heightIn(min=48.dp),shape=RoundedCornerShape(15.dp)){
                        Text(if(language=="am")"ይግቡ" else "Sign in",color=Color.White)
                    }

                }
            }
        }
    }
}

/** Shared Origin account surface, independent of Premium navigation and the appearance preference. */
@Composable internal fun OriginAccountScreen(ownerAuthorized:Boolean,onOwnerChanged:(Boolean)->Unit,onViewerChanged:()->Unit,
    onGuest:()->Unit,onBack:()->Unit,initialMode:String="signin",onAuthenticated:()->Unit={}){
    val reduced=AddisMotion.isReduced()
    val reveal=remember{Animatable(if(reduced)1f else 0f)}
    LaunchedEffect(reduced){reveal.animateTo(1f,tween(if(reduced)0 else 300,easing=OriginEase))}
    val p=AddisPalettes.Dark
    CompositionLocalProvider(LocalAddisPalette provides p){
        MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xFFFF9398),onPrimary=OriginBase,
            primaryContainer=Color(0xFFC91D2B),onPrimaryContainer=Color.White,
            background=OriginBase,onBackground=Color.White,surface=p.surface,onSurface=p.textPrimary,
            surfaceVariant=p.elevated,onSurfaceVariant=p.textSecondary,outline=p.border,error=p.error,
            surfaceTint=Color.Transparent),typography=AddisType.material){
            Box(Modifier.fillMaxSize().background(OriginBase)){
                OriginAtmosphere(.70f,.75f)
                BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal=14.dp,vertical=4.dp)){
                    val density=androidx.compose.ui.platform.LocalDensity.current
                    val keyboardOpen=WindowInsets.ime.getBottom(density)>0
                    val tight=keyboardOpen||maxHeight<680.dp||density.fontScale>1.15f
                    Column(Modifier.align(Alignment.TopCenter).widthIn(max=460.dp).fillMaxWidth()
                        .verticalScroll(rememberScrollState()).graphicsLayer{alpha=reveal.value},
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(if(tight)4.dp else 8.dp)){
                        if(!keyboardOpen)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            IconButton(onClick=onBack,modifier=Modifier.size(48.dp)){Icon(Icons.Outlined.ArrowBack,"Back",tint=Color.White)}
                            Spacer(Modifier.weight(1f))
                            OriginRibbon(Modifier.size(if(tight)30.dp else 40.dp),1f)
                            Spacer(Modifier.width(6.dp))
                            Text("AddisReel",fontSize=18.sp,fontWeight=FontWeight.SemiBold,color=Color.White)
                            Spacer(Modifier.weight(1f))
                            Spacer(Modifier.size(48.dp))
                        }
                        AccountSignature(ownerAuthorized,onOwnerChanged,onViewerChanged,onGuest,initialMode,onAuthenticated,tight=tight,keyboardOpen=keyboardOpen)
                    }
                }
            }
        }
    }
}

/** Existing composition stays mounted underneath the returning-viewer reveal. */
internal val LocalOriginPlaybackBlocked=compositionLocalOf{false}

@Composable private fun ReturningOriginGate(initialReveal:Boolean,tagline:String,content:@Composable ()->Unit){
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val reduced=AddisMotion.isReduced()
    var foreground by remember(lifecycle){mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))}
    val context=LocalContext.current
    val prefs=remember(context){context.getSharedPreferences("addisreel_origin_v1",0)}
    // Persist the background time for an Android process recreation. Use monotonic
    // elapsed time for a normal in-process return so clock edits cannot replay it.
    val storedBackground=remember{prefs.getLong("return_background_wall_ms",0L)}
    var stoppedAtElapsed by remember{mutableStateOf<Long?>(null)}
    var reveal by remember{mutableStateOf(initialReveal&&OriginPolicy.shouldRevealOnReturn(
        storedBackground.takeIf{it>0L}?.let{System.currentTimeMillis()-it},reduced))}
    val elapsed=remember{Animatable(0f)}
    DisposableEffect(lifecycle,reduced){
        val observer=LifecycleEventObserver{_,event->
            when(event){
                Lifecycle.Event.ON_STOP->{
                    stoppedAtElapsed=android.os.SystemClock.elapsedRealtime()
                    prefs.edit().putLong("return_background_wall_ms",System.currentTimeMillis()).apply()
                    foreground=false
                    reveal=false
                }
                Lifecycle.Event.ON_START->{
                    stoppedAtElapsed?.let{stopped->
                        reveal=OriginPolicy.shouldRevealOnReturn(
                            android.os.SystemClock.elapsedRealtime()-stopped,reduced)
                    }
                    stoppedAtElapsed=null
                    foreground=true
                }
                else->Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(reveal,foreground,reduced){
        if(reduced){reveal=false;return@LaunchedEffect}
        if(reveal&&foreground){
            elapsed.snapTo(0f)
            elapsed.animateTo(OriginPolicy.INTRO_MS.toFloat(),tween(CinemaInstantPolicy.RETURN_INTRO_MS,easing=LinearEasing))
            reveal=false
        }
    }
    val blocked=reveal&&!reduced
    Box(Modifier.fillMaxSize()){
        CompositionLocalProvider(LocalOriginPlaybackBlocked provides blocked){
            content()
        }
        if(blocked){
            BackHandler{}
            val time=elapsed.value
            val progress=OriginEase.transform(OriginPolicy.progress(time,0f,1500f))
            val ribbon=OriginEase.transform(OriginPolicy.progress(time,600f,1500f))
            val wordA=OriginEase.transform(OriginPolicy.progress(time,1500f,2100f))
            val wordB=OriginEase.transform(OriginPolicy.progress(time,1650f,2300f))
            val line=OriginEase.transform(OriginPolicy.progress(time,2250f,2900f))
            val introAlpha=1f-OriginEase.transform(OriginPolicy.progress(time,3150f,3500f))
            Box(Modifier.matchParentSize().zIndex(100f).graphicsLayer{alpha=1f-OriginEase.transform(OriginPolicy.progress(time,3350f,3500f))}.background(OriginBase)
                .pointerInput(Unit){awaitPointerEventScope{while(true){awaitPointerEvent(PointerEventPass.Initial).changes.forEach{it.consume()}}}}
                .clearAndSetSemantics{contentDescription="AddisReel opening animation"}){
                OriginAtmosphere(progress,time/3500f)
                Column(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal=24.dp).graphicsLayer{
                    alpha=introAlpha;scaleX=1.10f-.10f*progress;scaleY=scaleX
                },horizontalAlignment=Alignment.CenterHorizontally){
                    OriginRibbon(Modifier.size(120.dp),ribbon)
                    Spacer(Modifier.height(12.dp))
                    OriginWordmark(wordA,wordB)
                    Spacer(Modifier.height(2.dp))
                    Text(tagline,color=Color.White.copy(alpha=.78f),fontSize=13.sp,lineHeight=16.sp,textAlign=TextAlign.Center,modifier=Modifier.graphicsLayer{alpha=line})
                }
            }
        }
    }
}

@Composable private fun OriginAtmosphere(reveal:Float,phase:Float){
    Canvas(Modifier.fillMaxSize()){
        val radius=size.maxDimension
        val a=reveal.coerceIn(0f,1f)
        drawRect(Brush.radialGradient(listOf(Color(0xFF9D1246).copy(alpha=.65f*a),Color.Transparent),center=Offset(size.width*(.25f+.1f*phase),size.height*.29f),radius=radius*.72f))
        drawRect(Brush.radialGradient(listOf(Color(0xFF4D258D).copy(alpha=.68f*a),Color.Transparent),center=Offset(size.width*.82f,size.height*(.65f-.08f*phase)),radius=radius*.65f))
        drawRect(Brush.radialGradient(listOf(Color(0xFF174A91).copy(alpha=.50f*a),Color.Transparent),center=Offset(size.width*.87f,size.height*.08f),radius=radius*.5f))
    }
}

@Composable internal fun OriginRibbon(modifier:Modifier,reveal:Float){
    val upper=remember{PathParser().parsePathString("M35,9 C34,8 33,9 33,11 L36,34 C37,40 40,43 46,46 L63,56 C65,57 65,59 62,61 L55,66 L83,68 C90,69 96,64 96,56 C96,49 92,44 86,40 Z").toPath()}
    val fold=remember{PathParser().parsePathString("M54,66 L66,59 L82,65 L79,71 Z").toPath()}
    val lower=remember{PathParser().parsePathString("M27,41 C25,40 23,42 22,46 L14,68 C12,74 12,82 13,88 C14,98 25,104 35,99 L83,71 L57,67 C52,66 46,71 41,69 C36,68 35,65 34,60 L29,44 C29,42 28,41 27,41 Z").toPath()}
    Canvas(modifier.clearAndSetSemantics{contentDescription="AddisReel"}){
        val q=reveal.coerceIn(0f,1f);val t=1f-q
        scale(size.width/108f,size.height/108f,pivot=Offset.Zero){
            scale(.86f,.86f,pivot=Offset(54f,54f)){
                translate(22f*t,-25f*t){rotate(30f*t,pivot=Offset(54f,54f)){drawPath(upper,OriginRed,alpha=q)}}
                drawPath(fold,Color(0xFFE92531),alpha=q)
                translate(-22f*t,25f*t){rotate(-30f*t,pivot=Offset(54f,54f)){drawPath(lower,OriginRed,alpha=q)}}
            }
        }
    }
}
@Composable internal fun OriginWordmark(a:Float,b:Float){
    Row(verticalAlignment=Alignment.CenterVertically){
        Text("Addis",color=Color.White,fontSize=38.sp,fontWeight=FontWeight.Bold,letterSpacing=(-1.5).sp,
            modifier=Modifier.graphicsLayer{alpha=a;translationY=(1f-a)*12.dp.toPx()})
        Text("Reel",color=OriginRed,fontSize=38.sp,fontWeight=FontWeight.Bold,letterSpacing=(-1.5).sp,
            modifier=Modifier.graphicsLayer{alpha=b;translationY=(1f-b)*12.dp.toPx()})
    }
}

@Composable private fun OriginChapterArt(page:Int,modifier:Modifier){
    Box(modifier,contentAlignment=Alignment.Center){
        Canvas(Modifier.matchParentSize()){
            val radius=size.minDimension*.40f
            drawCircle(Brush.radialGradient(listOf(OriginRed.copy(alpha=.24f),Color.Transparent),radius=radius*1.3f),radius=radius*1.3f)
            repeat(3){i->drawCircle(Color.White.copy(alpha=.13f-i*.025f),radius=radius*(.72f+i*.22f),style=Stroke(1.dp.toPx()))}
        }
        if(page==4)OriginRibbon(Modifier.size(104.dp),1f)
        else Icon(when(page){0->Icons.Outlined.Movie;1->Icons.Outlined.PlayCircleOutline;2->Icons.Outlined.Explore;else->Icons.Outlined.Tune},
            null,tint=Color.White,modifier=Modifier.size(76.dp))
    }
}
