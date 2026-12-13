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

/** The intro is a local, bounded animation. It neither signs users in nor waits on a network. */
@Composable internal fun AddisOriginGate(recreated:Boolean=false,watch:Boolean=false,content:@Composable ()->Unit){
    val context=LocalContext.current
    val prefs=remember(context){context.getSharedPreferences("addisreel_origin_v1",0)}
    val initial=remember{!recreated&&!watch&&(prefs.getBoolean("onboarding_complete",false)||!prefs.getBoolean("intro_seen",false))}
    ReturningOriginGate(initial,watch){OriginDestination(content)}
}
@Composable private fun OriginDestination(content:@Composable ()->Unit){
    val context=LocalContext.current
    val prefs=remember(context){context.getSharedPreferences("addisreel_origin_v1",0)}
    val alreadyOnboarded=remember{prefs.getBoolean("onboarding_complete",false)}
    var complete by remember{mutableStateOf(alreadyOnboarded)}
    var accountMode by remember{mutableStateOf<String?>(null)}
    var ownerAuthorized by remember{mutableStateOf(false)}
    var chapter by remember{mutableIntStateOf(OriginPolicy.chapter(prefs.getInt("chapter",0)))}
    var language by remember{mutableStateOf(prefs.getString("language",if(Locale.getDefault().language=="am")"am" else "en")?:"en")}
    fun enterGuest(){prefs.edit().putBoolean("intro_seen",true).putBoolean("onboarding_complete",true).remove("chapter").apply();complete=true}
    if(complete){content();return}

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
    BoxWithConstraints(Modifier.fillMaxSize().background(OriginBase)){

        if(accountMode!=null){
            BackHandler{accountMode=null}
            key(accountMode){OriginAccountScreen(ownerAuthorized=ownerAuthorized,onOwnerChanged={ownerAuthorized=it},
                onViewerChanged={},onGuest={enterGuest()},initialMode=accountMode?:"signin",onAuthenticated={enterGuest()},onBack={accountMode=null})}
        }else{
            WelcomeCinema(chapter,language,
                toggle={language=if(language=="am")"en" else "am";prefs.edit().putString("language",language).apply()},
                chapter={chapter=it;prefs.edit().putInt("chapter",it).apply()},
                exit={enterGuest()},account={accountMode=it})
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

@Composable private fun ReturningOriginGate(initialReveal:Boolean,watch:Boolean,content:@Composable ()->Unit){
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
        storedBackground.takeIf{it>0L}?.let{System.currentTimeMillis()-it},false))}
    val elapsed=remember(reveal){Animatable(0f)}
    DisposableEffect(lifecycle,watch){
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
                        reveal=(context as? MainActivity)?.resumeCinema!=true&&!watch&&OriginPolicy.shouldRevealOnReturn(
                            android.os.SystemClock.elapsedRealtime()-stopped,false)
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
    LaunchedEffect(reveal,foreground,reduced,watch){
        if(watch){reveal=false;return@LaunchedEffect}
        if(reveal&&foreground){
            prefs.edit().putBoolean("intro_seen",true).apply()
            elapsed.snapTo(0f)
            elapsed.animateTo(OriginPolicy.INTRO_MS.toFloat(),tween(OriginPolicy.introDuration(reduced),easing=LinearEasing))
            reveal=false
        }
    }
    val blocked=reveal&&!watch
    Box(Modifier.fillMaxSize()){
        CompositionLocalProvider(LocalOriginPlaybackBlocked provides blocked){
            content()
        }
        if(blocked){
            BackHandler{reveal=false}
            CinematicOrigin(elapsed,reduced,foreground)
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

