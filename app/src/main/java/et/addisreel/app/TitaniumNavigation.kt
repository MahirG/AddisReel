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
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=14.dp,vertical=7.dp),contentAlignment=Alignment.Center){
            val shape=RoundedCornerShape(34.dp)
            Row(Modifier.widthIn(max=600.dp).fillMaxWidth().shadow(10.dp,shape).clip(shape)
                .background(Brush.verticalGradient(listOf(p.surface,p.navigation)))
                .border(1.dp,colors.primary.copy(alpha=.25f),shape)
                .padding(horizontal=5.dp,vertical=5.dp).selectableGroup(),verticalAlignment=Alignment.CenterVertically){
                names.forEachIndexed { index,res ->
                    val name=stringResource(res)
                    val active=route==index
                    val marker by animateDpAsState(if(active)14.dp else 0.dp,tween(AddisMotion.duration(140,calm)),label="dock indicator")
                    Column(Modifier.weight(1f).heightIn(min=58.dp).clip(RoundedCornerShape(23.dp))
                        .semantics{contentDescription=name}
                        .selectable(selected=active,onClick={onNavigate(index)},role=Role.Tab).padding(vertical=3.dp),
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                        Box(Modifier.size(40.dp,32.dp).clip(RoundedCornerShape(16.dp))
                            .background(if(active)colors.primary.copy(alpha=.18f)else Color.Transparent),contentAlignment=Alignment.Center){
                            Icon(icons[index],null,tint=if(active)colors.primary else p.textMuted,modifier=Modifier.size(22.dp))
                        }
                        if(!compact)Text(name,style=AddisScript.style(name,MaterialTheme.typography.labelSmall),
                            color=if(active)colors.primary else p.textMuted,maxLines=1,softWrap=false,overflow=TextOverflow.Ellipsis)
                        Box(Modifier.padding(top=3.dp).size(marker,2.dp).clip(CircleShape).background(colors.primary))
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

@Composable internal fun TitaniumViewerHeader(
    searching:Boolean,onSearch:()->Unit,onPremieres:()->Unit,
    onHome:()->Unit,onLibrary:()->Unit,onStudio:()->Unit,onSettings:()->Unit,onUpdates:()->Unit
){
    var menu by remember{mutableStateOf(false)}
    val identity=LocalViewerIdentity.current
    val p=AddisColors.current
    Row(Modifier.fillMaxWidth().background(p.background.copy(alpha=.97f))
        .padding(horizontal=12.dp,vertical=4.dp).heightIn(min=56.dp),
        verticalAlignment=Alignment.CenterVertically){
        TitaniumArrivalMark(Modifier.size(34.dp))
        Spacer(Modifier.width(7.dp))
        val brandRed=if(p.background.luminance()>.5f)Color(0xFFC91D2B) else Color(0xFFFF343B)
        Text(buildAnnotatedString{
            append("Addis")
            withStyle(SpanStyle(color=brandRed)){append("Reel")}
        },modifier=Modifier.weight(1f),fontSize=17.sp,fontWeight=FontWeight.Bold,
            color=p.textPrimary,maxLines=1,overflow=TextOverflow.Ellipsis)
        AddisIconAction(onClick=onSearch){Icon(if(searching)Icons.Outlined.Close else Icons.Outlined.Search,stringResource(R.string.search_dramas),tint=p.accent)}
        AddisIconAction(onClick=onPremieres){Icon(Icons.Outlined.NotificationsNone,stringResource(R.string.premium_section_premieres),tint=p.accent)}
        Box{
            AddisIconAction(onClick={menu=true}){Icon(Icons.Outlined.Menu,stringResource(R.string.studio_menu),tint=p.accent)}
            DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                if(identity.enabled){
                    DropdownMenuItem(text={Text(if(identity.email==null)"Sign in / Create account" else "My account")},leadingIcon={Icon(Icons.Outlined.Person,null)},onClick={menu=false;identity.open()})
                    HorizontalDivider()
                }
                TitaniumMenuEntry(R.string.nav_home,Icons.Outlined.Home){menu=false;onHome()}
                TitaniumMenuEntry(R.string.nav_library,Icons.Outlined.BookmarkBorder){menu=false;onLibrary()}
                TitaniumMenuEntry(R.string.premium_section_premieres,Icons.Outlined.NotificationsNone){menu=false;onPremieres()}
                HorizontalDivider()
                TitaniumMenuEntry(R.string.app_updates,Icons.Outlined.SystemUpdate){menu=false;onUpdates()}
                TitaniumMenuEntry(R.string.premium_section_settings,Icons.Outlined.Settings){menu=false;onSettings()}
                TitaniumMenuEntry(R.string.studio_title,Icons.Outlined.Movie){menu=false;onStudio()}
            }
        }
    }
}

@Composable private fun TitaniumMenuEntry(res:Int,icon:ImageVector,action:()->Unit){
    DropdownMenuItem(text={Text(stringResource(res))},leadingIcon={Icon(icon,null)},onClick=action)
}
