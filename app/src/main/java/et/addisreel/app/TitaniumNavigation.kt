package et.addisreel.app

import androidx.compose.animation.AnimatedVisibility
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
        enter=fadeIn(tween(AddisMotion.duration(220,calm)))+expandVertically(tween(AddisMotion.duration(280,calm)),expandFrom=Alignment.Bottom),
        exit=fadeOut(tween(AddisMotion.duration(140,calm)))+shrinkVertically(tween(AddisMotion.duration(220,calm)),shrinkTowards=Alignment.Bottom)){
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=10.dp,vertical=5.dp),contentAlignment=Alignment.Center){
            val shape=RoundedCornerShape(22.dp)
            val brand=if(p.isDark)Color(0xFFFF343B)else Color(0xFFC91D2B)
            Row(Modifier.widthIn(max=600.dp).fillMaxWidth().clip(shape)
                .background(p.navigation).border(1.dp,p.border.copy(alpha=.20f),shape)
                .padding(horizontal=4.dp,vertical=3.dp).selectableGroup(),verticalAlignment=Alignment.CenterVertically){
                names.forEachIndexed { index,res ->
                    val name=stringResource(res)
                    val active=route==index
                    val marker by animateDpAsState(if(active)16.dp else 0.dp,tween(AddisMotion.duration(140,calm)),label="dock indicator")
                    Column(Modifier.weight(1f).heightIn(min=52.dp).clip(RoundedCornerShape(14.dp))
                        .semantics{contentDescription=name}
                        .selectable(selected=active,onClick={onNavigate(index)},role=Role.Tab).padding(vertical=3.dp),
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
    val threshold=with(LocalDensity.current){40.dp.toPx()}
    return remember(threshold){
        object:NestedScrollConnection{
            private var movement=0f
            override fun onPreScroll(available:Offset,source:NestedScrollSource):Offset{
                if(!allowed || source!=NestedScrollSource.UserInput){movement=0f;return Offset.Zero}
                if(kotlin.math.abs(available.y)<=kotlin.math.abs(available.x))return Offset.Zero
                if(movement*available.y<0)movement=0f
                movement+=available.y
                if(kotlin.math.abs(movement)>=threshold){callback(movement>0);movement=0f}
                return Offset.Zero
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun TitaniumViewerHeader(
    searching:Boolean,onSearch:()->Unit,onPremieres:()->Unit,
    onHome:()->Unit,onLibrary:()->Unit,onStudio:()->Unit,onSettings:()->Unit,onUpdates:()->Unit,ownerAuthorized:Boolean=false
){
    var menu by remember{mutableStateOf(false)}
    val context=LocalContext.current
    val version=remember(context){runCatching{context.packageManager.getPackageInfo(context.packageName,0).versionName}.getOrNull().orEmpty()}
    val p=AddisColors.current
    val brandRed=if(p.isDark)Color(0xFFFF343B) else Color(0xFFC91D2B)
    Row(Modifier.fillMaxWidth().background(p.background)
        .padding(horizontal=12.dp,vertical=2.dp).heightIn(min=52.dp),
        verticalAlignment=Alignment.CenterVertically){
        TitaniumArrivalMark(Modifier.size(30.dp))
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)){
            Text(buildAnnotatedString{
                append("Addis")
                withStyle(SpanStyle(color=brandRed)){append("Reel")}
            },fontSize=19.sp,fontWeight=FontWeight.Bold,color=p.textPrimary,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        IconButton(onClick=onSearch,modifier=Modifier.size(44.dp)){Icon(if(searching)Icons.Outlined.Close else Icons.Outlined.Search,stringResource(R.string.search_dramas),tint=p.textPrimary)}
        IconButton(onClick=onPremieres,modifier=Modifier.size(44.dp)){Icon(Icons.Outlined.NotificationsNone,stringResource(R.string.premium_section_premieres),tint=p.textPrimary)}
        IconButton(onClick={menu=true},modifier=Modifier.size(44.dp)){Icon(Icons.Outlined.Menu,stringResource(R.string.studio_menu),tint=p.textPrimary)}
    }
    if(menu){
        ModalBottomSheet(onDismissRequest={menu=false},containerColor=p.background,
            shape=RoundedCornerShape(topStart=24.dp,topEnd=24.dp),
            sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=18.dp).padding(bottom=24.dp),
                verticalArrangement=Arrangement.spacedBy(5.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    TitaniumArrivalMark(Modifier.size(38.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)){
                        Text("AddisReel",style=MaterialTheme.typography.titleLarge,color=p.textPrimary)
                        Text("Cinema, your way",style=MaterialTheme.typography.bodySmall,color=p.textMuted)
                    }
                    IconButton(onClick={menu=false}){Icon(Icons.Outlined.Close,"Close menu",tint=p.textMuted)}
                }
                Spacer(Modifier.height(8.dp))
                Text("WATCH",style=MaterialTheme.typography.labelSmall,color=brandRed,letterSpacing=1.5.sp)
                EditorialMenuRow(R.string.nav_home,Icons.Outlined.Home){menu=false;onHome()}
                EditorialMenuRow(R.string.nav_library,Icons.Outlined.BookmarkBorder){menu=false;onLibrary()}
                EditorialMenuRow(R.string.premium_section_premieres,Icons.Outlined.NotificationsNone){menu=false;onPremieres()}
                HorizontalDivider(color=p.border.copy(alpha=.22f))
                Text("MANAGE",style=MaterialTheme.typography.labelSmall,color=brandRed,letterSpacing=1.5.sp,modifier=Modifier.padding(top=8.dp))
                if(ownerAuthorized)EditorialMenuRow(R.string.studio_title,Icons.Outlined.Movie){menu=false;onStudio()}
                EditorialMenuRow(R.string.premium_section_settings,Icons.Outlined.Settings){menu=false;onSettings()}
                EditorialMenuRow(R.string.app_updates,Icons.Outlined.SystemUpdate){menu=false;onUpdates()}
                Text("AddisReel "+version,style=MaterialTheme.typography.labelSmall,color=p.textMuted,modifier=Modifier.padding(top=12.dp,bottom=4.dp))
            }
        }
    }
}
@Composable private fun EditorialMenuRow(res:Int,icon:ImageVector,action:()->Unit){
    val p=AddisColors.current
    Surface(onClick=action,shape=RoundedCornerShape(14.dp),color=p.surface.copy(alpha=.72f),modifier=Modifier.fillMaxWidth()){
        Row(Modifier.padding(horizontal=14.dp,vertical=12.dp).heightIn(min=28.dp),verticalAlignment=Alignment.CenterVertically){
            Icon(icon,null,tint=p.textPrimary,modifier=Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Text(stringResource(res),modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,color=p.textPrimary)
            Icon(Icons.Outlined.ChevronRight,null,tint=p.textMuted,modifier=Modifier.size(18.dp))
        }
    }
}
