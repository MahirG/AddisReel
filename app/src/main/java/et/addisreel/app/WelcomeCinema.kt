package et.addisreel.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.*
import kotlinx.coroutines.launch

private val ink=Color(0xff08090e)
private val ruby=Color(0xffcf1237)
private val en=listOf(
    "Stories from home." to "Discover Ethiopian short dramas, one episode at a time.",
    "Find your next story." to "Browse by genre or check the rankings to see which series have the most episodes.",
    "Keep the good ones." to "Tap the bookmark on a story to save it to My List.",
    "Right where you left off." to "Pick up an unfinished episode from Continue watching on Home.",
    "Ready for episode one?" to "Create an account to keep your list and viewing history across devices."
)
private val am=listOf(
    "የእኛ ታሪኮች" to "የኢትዮጵያ አጫጭር ድራማዎችን በየክፍሉ ይከታተሉ።",
    "ቀጣዩን ታሪክ ያግኙ" to "በዓይነት ይፈልጉ ወይም ብዙ ክፍሎች ያሏቸውን ተከታታይ ድራማዎች ይመልከቱ።",
    "የወደዱትን ያስቀምጡ" to "ድራማውን ወደ ዝርዝርዎ ለመጨመር የዕልባት ምልክቱን ይንኩ።",
    "ካቆሙበት ይቀጥሉ" to "በመነሻ ገጹ ላይ መመልከት የጀመሩትን ክፍል ያገኛሉ።",
    "ለመጀመሪያው ክፍል ዝግጁ ነዎት?" to "ዝርዝርዎንና የዕይታ ታሪክዎን በሌሎች መሣሪያዎች ላይ ለማግኘት መለያ ይፍጠሩ።"
)

@Composable internal fun WelcomeCinema(start:Int,language:String,toggle:()->Unit,
    chapter:(Int)->Unit,exit:()->Unit,account:((String)->Unit)?){
    val pager=rememberPagerState(initialPage=start){OriginPolicy.CHAPTERS}
    val scope=rememberCoroutineScope()
    val reduced=AddisMotion.isReduced()
    val local=language=="am"
    val copy=if(local)am else en
    val page=pager.currentPage
    fun go(target:Int){
        if(pager.isScrollInProgress)return
        scope.launch{
            if(reduced)pager.scrollToPage(target)
            else pager.animateScrollToPage(target,animationSpec=tween(390,easing=FastOutSlowInEasing))
        }
    }
    BackHandler{if(page==0)exit() else go(page-1)}
    LaunchedEffect(pager.settledPage){chapter(pager.settledPage)}
    BoxWithConstraints(Modifier.fillMaxSize().background(ink)){
        val tight=maxHeight<640.dp || LocalDensity.current.fontScale>1.26f
        val wide=maxWidth>maxHeight
        val posters=remember { intArrayOf(R.drawable.addis_dusk,R.drawable.welcome_2,
            R.drawable.welcome_3,R.drawable.welcome_4,R.drawable.welcome_5) }
        val veil=if(wide||tight).38f else .04f
        androidx.compose.animation.Crossfade(targetState=page,animationSpec=tween(if(reduced)0 else 280),
            modifier=Modifier.fillMaxWidth().fillMaxHeight(if(wide)1f else .78f),label="Welcome poster"){slide->
            Image(painterResource(posters[slide]),null,contentScale=ContentScale.Crop,
                alignment=Alignment.Center,modifier=Modifier.fillMaxSize().graphicsLayer{
                    if(!reduced){
                        val shift=(pager.currentPage-slide+pager.currentPageOffsetFraction).coerceIn(-1f,1f)
                        scaleX=1.012f+.042f*kotlin.math.abs(shift)
                        scaleY=scaleX
                        translationX=-size.width*.02f*shift
                    }
                })
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to ink.copy(alpha=.92f),.23f to ink.copy(alpha=veil),
            (if(tight).31f else if(account==null).49f else .40f) to ink.copy(alpha=veil),
            (if(tight).45f else if(account==null).65f else .56f) to ink.copy(alpha=.91f),.77f to ink,1f to ink)))
        BoxWithConstraints(Modifier.align(Alignment.Center).widthIn(max=600.dp).fillMaxSize().safeDrawingPadding()){
            val safeHeight=maxHeight
            // The header and footer share all spare space. Oversized type can still scroll.
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min=safeHeight)
                .padding(start=22.dp,end=22.dp,top=10.dp,bottom=if(tight)10.dp else 22.dp),
                verticalArrangement=Arrangement.SpaceBetween){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                OriginRibbon(Modifier.size(32.dp),1f)
                Text("AddisReel",fontWeight=FontWeight.Bold,fontSize=19.sp,color=Color.White,letterSpacing=(-.65).sp,modifier=Modifier.weight(1f))
                TextButton(onClick=toggle,shape=RoundedCornerShape(50),colors=ButtonDefaults.textButtonColors(containerColor=Color.Black.copy(alpha=.36f))){
                    Text(if(local)"English" else "አማርኛ",color=Color.White,fontSize=13.sp)
                }
            }
            Column(Modifier.fillMaxWidth().padding(top=16.dp)){
            HorizontalPager(state=pager,modifier=Modifier.fillMaxWidth(),verticalAlignment=Alignment.Top){i->
                Column(Modifier.fillMaxWidth().padding(end=6.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        repeat(copy.size){n->
                            Box(Modifier.width(if(n==i)32.dp else 12.dp).height(3.dp).background(
                                if(n==i)Color(0xffff3758) else Color.White.copy(alpha=.36f),RoundedCornerShape(8.dp)))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("0"+(i+1)+"  /  05",fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=1.sp,color=Color.White)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(copy[i].first,color=Color.White,fontSize=if(tight)29.sp else 38.sp,
                        lineHeight=if(tight)36.sp else 44.sp,fontWeight=FontWeight.Bold,letterSpacing=if(local)0.sp else (-1.2).sp)
                    Spacer(Modifier.height(9.dp))
                    Text(copy[i].second,color=Color(0xffd4d4df),fontSize=16.sp,lineHeight=23.sp)
                }
            }
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                if(page>0)IconButton(onClick={go(page-1)},modifier=Modifier.size(52.dp).background(Color.White.copy(alpha=.12f),RoundedCornerShape(50))){
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack,if(local)"ተመለስ" else "Back",tint=Color.White)
                }
                Button(onClick={
                    if(page<copy.lastIndex)go(page+1) else if(account!=null)account("create") else exit()
                },modifier=Modifier.weight(1f).heightIn(min=54.dp),shape=RoundedCornerShape(50),
                    colors=ButtonDefaults.buttonColors(containerColor=ruby,contentColor=Color.White)){
                    val label=when{
                        page<copy.lastIndex->if(local)"ቀጣይ" else "Next"
                        account==null->if(local)"ጨርስ" else "Done"
                        else->if(local)"አካውንት ይፍጠሩ" else "Create account"
                    }
                    Text(label,modifier=Modifier.weight(1f),fontSize=16.sp,fontWeight=FontWeight.SemiBold)
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward,null)
                }
            }
            if(account!=null){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                    if(page!=copy.lastIndex)TextButton(onClick={account("create")},modifier=Modifier.weight(1f)){
                        Text(if(local)"አካውንት ይፍጠሩ" else "Create account",color=Color.White)
                    }
                    TextButton(onClick={account("signin")},modifier=Modifier.weight(1f)){Text(if(local)"ይግቡ" else "Sign in",color=Color.White)}
                }
            }
            TextButton(onClick=exit,modifier=Modifier.fillMaxWidth()){
                Text(if(account==null){if(local)"ዝጋ" else "Close tour"} else if(local)"እንደ እንግዳ ቀጥል" else "Continue as guest",color=Color(0xffd0d0dc))
            }
            }
            }
        }
    }
}

@Composable internal fun WelcomeReplay(close:()->Unit){
    var lang by remember{mutableStateOf(if(java.util.Locale.getDefault().language=="am")"am" else "en")}
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
        WelcomeCinema(0,lang,{lang=if(lang=="am")"en" else "am"},{},close,null)
    }
}