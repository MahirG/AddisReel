package et.addisreel.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Sakina's CelestialDock geometry adapted to the five real viewer routes. */
@Composable internal fun TitaniumViewerDock(
    route:Int, visible:Boolean, onNavigate:(Int)->Unit
){
    val calm=AddisMotion.isReduced()
    val colors=MaterialTheme.colorScheme
    val p=AddisColors.current
    val compact=LocalConfiguration.current.screenWidthDp<400 && LocalDensity.current.fontScale>=1.5f
    val names=listOf(R.string.nav_home,R.string.nav_discover,R.string.nav_watch,R.string.nav_library,R.string.nav_premium)
    val icons=listOf(Icons.Outlined.Home,Icons.Outlined.Search,Icons.Outlined.PlayCircleOutline,Icons.Outlined.BookmarkBorder,Icons.Outlined.Diamond)
    AnimatedVisibility(visible,
        enter=fadeIn(tween(AddisMotion.duration(LiquidCinemaPolicy.DOCK_MS,calm),easing=TitaniumMotionSpec.easing))+expandVertically(tween(AddisMotion.duration(LiquidCinemaPolicy.DOCK_MS,calm),easing=TitaniumMotionSpec.easing),expandFrom=Alignment.Bottom)+slideInVertically(tween(AddisMotion.duration(LiquidCinemaPolicy.DOCK_MS,calm),easing=TitaniumMotionSpec.easing)){it/5},
        exit=fadeOut(tween(AddisMotion.duration(LiquidCinemaPolicy.DOCK_MS,calm),easing=TitaniumMotionSpec.easing))+shrinkVertically(tween(AddisMotion.duration(LiquidCinemaPolicy.DOCK_MS,calm),easing=TitaniumMotionSpec.easing),shrinkTowards=Alignment.Bottom)+slideOutVertically(tween(AddisMotion.duration(LiquidCinemaPolicy.DOCK_MS,calm),easing=TitaniumMotionSpec.easing)){it/5}){
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=10.dp,vertical=5.dp),contentAlignment=Alignment.Center){
            val shape=RoundedCornerShape(22.dp)
            val brand=if(p.isDark)Color(0xFFFF343B)else Color(0xFFC91D2B)
            Row(Modifier.widthIn(max=600.dp).fillMaxWidth().clip(shape)
                .background(p.navigation).border(1.dp,p.border.copy(alpha=.20f),shape)
                .padding(horizontal=4.dp,vertical=3.dp).selectableGroup(),verticalAlignment=Alignment.CenterVertically){
                names.forEachIndexed { index,res ->
                    val name=stringResource(res)
                    val active=route==index
                    val source=remember{MutableInteractionSource()}
                    val marker by animateDpAsState(if(active)16.dp else 0.dp,tween(AddisMotion.duration(140,calm),easing=TitaniumMotionSpec.easing),label="dock indicator")
                    Column(Modifier.weight(1f).heightIn(min=52.dp).clip(RoundedCornerShape(14.dp))
                        .semantics{contentDescription=name}
                        .selectable(selected=active,interactionSource=source,indication=LocalIndication.current,onClick={onNavigate(index)},role=Role.Tab).then(rememberCinemaPress(source)).padding(vertical=3.dp),
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                        Icon(icons[index],null,tint=if(active)brand else p.textMuted,modifier=Modifier.size(23.dp))
                        Spacer(Modifier.height(2.dp))
                        if(!compact)Text(name,style=AddisScript.style(name,MaterialTheme.typography.labelSmall),
                            color=if(active)p.textPrimary else p.textMuted,maxLines=1,softWrap=false,overflow=TextOverflow.Ellipsis)
                        Box(Modifier.padding(top=3.dp).size(marker,2.dp).clip(CircleShape).background(brand))
                    }
                }
            }
        }
    }
    if(!visible)Spacer(Modifier.navigationBarsPadding())
}

/** Accumulate only deliberate user motion; do not consume scrolling or fling gestures. */
@Composable internal fun rememberTitaniumScrollObserver(enabled:Boolean,onVisibility:(Boolean)->Unit):NestedScrollConnection{
    val callback by rememberUpdatedState(onVisibility)
    val allowed by rememberUpdatedState(enabled)
    val density=LocalDensity.current.density
    return remember(density,enabled){
        object:NestedScrollConnection{
            private var movement=0f
            override fun onPostScroll(consumed:Offset,available:Offset,source:NestedScrollSource):Offset{
                if(!allowed || source!=NestedScrollSource.UserInput){movement=0f;return Offset.Zero}
                if(kotlin.math.abs(consumed.y)<=kotlin.math.abs(consumed.x)){movement=0f;return Offset.Zero}
                movement=LiquidCinemaPolicy.accumulate(movement,consumed.y)
                val threshold=LiquidCinemaPolicy.threshold(movement)*density
                if(kotlin.math.abs(movement)>=threshold){callback(movement>0);movement=0f}
                return Offset.Zero
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun TitaniumViewerHeader(
    searching:Boolean,onSearch:()->Unit,onPremieres:()->Unit,
    onHome:()->Unit,onLibrary:()->Unit,onStudio:()->Unit,onSettings:()->Unit,onUpdates:()->Unit,ownerAuthorized:Boolean=false,
    profileName:String="",accountConnected:Boolean=false,unread:Int=0,onProfile:()->Unit=onLibrary,onCollection:(String)->Unit={onLibrary()},onAccount:()->Unit=onSettings,onAppearance:()->Unit=onSettings,onPrivacy:()->Unit=onSettings,onAbout:()->Unit=onSettings,onPremium:()->Unit=onPremieres,compactMotion:Boolean=false
){
    var menu by remember{mutableStateOf(false)}
    val context=LocalContext.current
    val version=remember(context){runCatching{context.packageManager.getPackageInfo(context.packageName,0).versionName}.getOrNull().orEmpty()}
    val p=AddisColors.current
    val brandRed=if(p.isDark)Color(0xFFFF343B) else Color(0xFFC91D2B)
    val calm=AddisMotion.isReduced()
    val headerPadding by animateDpAsState(if(compactMotion)0.dp else 2.dp,tween(AddisMotion.duration(LiquidCinemaPolicy.DOCK_MS,calm),easing=TitaniumMotionSpec.easing),label="Header padding")
    val headerHeight by animateDpAsState(if(compactMotion)48.dp else 52.dp,tween(AddisMotion.duration(LiquidCinemaPolicy.DOCK_MS,calm),easing=TitaniumMotionSpec.easing),label="Header height")
    Row(Modifier.fillMaxWidth().background(p.background)
        .padding(horizontal=12.dp,vertical=headerPadding).heightIn(min=headerHeight),
        verticalAlignment=Alignment.CenterVertically){
        TitaniumArrivalMark(Modifier.size(30.dp))
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)){
            Text(buildAnnotatedString{
                append("Addis")
                withStyle(SpanStyle(color=brandRed)){append("Reel")}
            },fontSize=19.sp,fontWeight=FontWeight.Bold,color=p.textPrimary,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        AddisIconAction(onClick=onSearch,modifier=Modifier.size(48.dp)){Icon(if(searching)Icons.Outlined.Close else Icons.Outlined.Search,stringResource(R.string.search_dramas),tint=p.textPrimary)}
        AddisIconAction(onClick=onPremieres,modifier=Modifier.size(48.dp)){BadgedBox(badge={if(unread>0)Badge(containerColor=brandRed){Text(if(unread>9)"9+" else unread.toString())}}){Icon(Icons.Outlined.NotificationsNone,"Notifications",tint=p.textPrimary)}}
        AddisIconAction(onClick={menu=true},modifier=Modifier.size(48.dp)){Icon(Icons.Outlined.Menu,stringResource(R.string.studio_menu),tint=p.textPrimary)}
    }
    if(menu){
        ModalBottomSheet(onDismissRequest={menu=false},containerColor=p.background,
            shape=RoundedCornerShape(topStart=24.dp,topEnd=24.dp),
            sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=18.dp).padding(bottom=24.dp),
                verticalArrangement=Arrangement.spacedBy(5.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    OriginRibbon(Modifier.size(34.dp),1f)
                    Spacer(Modifier.width(8.dp))
                    Text("Your AddisReel",style=AddisType.headline,color=p.textPrimary,modifier=Modifier.weight(1f))
                    IconButton(onClick={menu=false}){Icon(Icons.Outlined.Close,"Close menu",tint=p.textMuted)}
                }
                Surface(onClick={menu=false;onProfile()},shape=RoundedCornerShape(16.dp),color=p.surface,modifier=Modifier.fillMaxWidth()){
                    Row(Modifier.background(originPanelBrush()).padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        Box(Modifier.size(48.dp).background(brandRed.copy(alpha=.14f),CircleShape),contentAlignment=Alignment.Center){
                            if(profileName.isBlank())Icon(Icons.Outlined.PersonOutline,null,tint=brandRed)
                            else Text(profileName.take(1).uppercase(),style=AddisType.headline,color=p.textPrimary)
                        }
                        Column(Modifier.weight(1f)){
                            Text(profileName.ifBlank{if(accountConnected)"My profile" else "Guest viewer"},style=AddisType.subtitle,color=p.textPrimary,maxLines=2,overflow=TextOverflow.Ellipsis)
                            Text(if(accountConnected)"Connected account" else "Personal cinema · on device",style=AddisType.caption,color=p.textMuted)
                        }
                        Icon(Icons.Outlined.ChevronRight,null,tint=p.textMuted)
                    }
                }
                MenuGroupLabel("MY CINEMA",brandRed)
                EditorialMenuRow("Home",Icons.Outlined.Home){menu=false;onHome()}
                EditorialMenuRow("Watchlist",Icons.Outlined.BookmarkBorder){menu=false;onCollection("Saved")}
                EditorialMenuRow("Continue watching",Icons.Outlined.PlayCircleOutline){menu=false;onCollection("Continue")}
                EditorialMenuRow("Viewing history",Icons.Outlined.History){menu=false;onCollection("History")}
                EditorialMenuRow("Finished stories",Icons.Outlined.CheckCircle){menu=false;onCollection("Completed")}
                HorizontalDivider(color=p.border.copy(alpha=.18f))
                MenuGroupLabel("EXPERIENCE",brandRed)
                EditorialMenuRow(if(unread>0)"Notifications ($unread)" else "Notifications",Icons.Outlined.NotificationsNone){menu=false;onPremieres()}
                EditorialMenuRow("Premieres & Premium",Icons.Outlined.Diamond){menu=false;onPremium()}
                EditorialMenuRow("Appearance",Icons.Outlined.Palette){menu=false;onAppearance()}
                if(ownerAuthorized)EditorialMenuRow("Creator Studio",Icons.Outlined.Movie){menu=false;onStudio()}
                HorizontalDivider(color=p.border.copy(alpha=.18f))
                MenuGroupLabel("ACCOUNT & INFORMATION",brandRed)
                EditorialMenuRow(if(accountConnected)"Manage account" else "Sign in / create account",Icons.Outlined.PersonOutline){menu=false;onAccount()}
                EditorialMenuRow("Settings",Icons.Outlined.Settings){menu=false;onSettings()}
                EditorialMenuRow("Privacy & security",Icons.Outlined.Lock){menu=false;onPrivacy()}
                EditorialMenuRow("Check for updates",Icons.Outlined.SystemUpdate){menu=false;onUpdates()}
                EditorialMenuRow("About AddisReel",Icons.Outlined.Info){menu=false;onAbout()}
                Column(Modifier.fillMaxWidth().padding(vertical=14.dp),horizontalAlignment=Alignment.CenterHorizontally){
                    Row(verticalAlignment=Alignment.CenterVertically){OriginRibbon(Modifier.size(24.dp),1f);Text(buildAnnotatedString{append("Addis");withStyle(SpanStyle(color=brandRed)){append("Reel")}},style=AddisType.subtitle,color=p.textPrimary)}
                    Text("Every story. A new world.",style=AddisType.caption,color=p.textMuted)
                    Text("Version "+version,style=AddisType.caption,color=p.textMuted)
                }
            }
        }
    }
}
@Composable private fun MenuGroupLabel(label:String,color:Color){Text(label,style=AddisType.metadata,color=color,letterSpacing=1.1.sp,modifier=Modifier.padding(top=12.dp,bottom=2.dp))}
@Composable private fun EditorialMenuRow(label:String,icon:ImageVector,action:()->Unit){
    val p=AddisColors.current
    Surface(onClick=action,shape=RoundedCornerShape(8.dp),color=Color.Transparent,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){
        Row(Modifier.padding(horizontal=8.dp,vertical=8.dp).heightIn(min=32.dp),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.size(32.dp).background(originAccent().copy(alpha=.09f),RoundedCornerShape(9.dp)),contentAlignment=Alignment.Center){Icon(icon,null,tint=originAccent(),modifier=Modifier.size(19.dp))}
            Spacer(Modifier.width(14.dp))
            Text(label,modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,color=p.textPrimary)
            Icon(Icons.Outlined.ChevronRight,null,tint=p.textMuted,modifier=Modifier.size(18.dp))
        }
    }
}
