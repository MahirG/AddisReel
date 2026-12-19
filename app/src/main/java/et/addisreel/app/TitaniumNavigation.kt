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
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Keep the unread indicator on Profile when the inbox has new releases. */
@Composable internal fun TitaniumViewerDock(
    route:Int, visible:Boolean, unread:Boolean=false, onNavigate:(Int)->Unit
){
    val calm=AddisMotion.isReduced()
    val p=AddisColors.current
    val names=listOf("Home","Discover","Premium","Profile")
    val symbols=listOf(Icons.Outlined.Home,Icons.Outlined.Explore,Icons.Outlined.ShoppingBag,Icons.Outlined.Person)
    AnimatedVisibility(visible,
        enter=fadeIn(tween(AddisMotion.duration(LiquidCinemaPolicy.DOCK_MS,calm),easing=TitaniumMotionSpec.easing))+expandVertically(tween(AddisMotion.duration(LiquidCinemaPolicy.DOCK_MS,calm),easing=TitaniumMotionSpec.easing),expandFrom=Alignment.Bottom)+slideInVertically(tween(AddisMotion.duration(LiquidCinemaPolicy.DOCK_MS,calm),easing=TitaniumMotionSpec.easing)){it/5},
        exit=fadeOut(tween(AddisMotion.duration(LiquidCinemaPolicy.DOCK_MS,calm),easing=TitaniumMotionSpec.easing))+shrinkVertically(tween(AddisMotion.duration(LiquidCinemaPolicy.DOCK_MS,calm),easing=TitaniumMotionSpec.easing),shrinkTowards=Alignment.Bottom)+slideOutVertically(tween(AddisMotion.duration(LiquidCinemaPolicy.DOCK_MS,calm),easing=TitaniumMotionSpec.easing)){it/5}){
        Column(Modifier.fillMaxWidth().background(p.background).navigationBarsPadding(),
            horizontalAlignment=Alignment.CenterHorizontally){
            HorizontalDivider(thickness=0.5.dp,color=p.border.copy(alpha=.24f))
            Row(Modifier.widthIn(max=600.dp).fillMaxWidth().heightIn(min=52.dp).selectableGroup(),
                verticalAlignment=Alignment.CenterVertically){
                names.forEachIndexed { index,res ->
                    val name=res
                    val active=route==index
                    val source=remember{MutableInteractionSource()}
                    Box(Modifier.weight(1f).heightIn(min=64.dp)
                        .semantics{contentDescription=name}
                        .selectable(selected=active,interactionSource=source,indication=LocalIndication.current,
                            onClick={onNavigate(index)},role=Role.Tab),
                        contentAlignment=Alignment.Center){
                        val tint=if(active)p.textPrimary else p.textMuted
                        Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)){
                            Box{
                                Icon(symbols[index],null,tint=tint,modifier=Modifier.size(24.dp).then(rememberCinemaPress(source)))
                                if(index==3 && unread) Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(Color(0xFFF5C76B),CircleShape).border(1.dp,p.background,CircleShape))
                            }
                            Text(name,fontFamily=CinemaLatin,fontSize=11.sp,color=tint,maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=if(active)FontWeight.Bold else FontWeight.Normal)
                        }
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

@Composable internal fun TitaniumViewerHeader(
    searching:Boolean,onSearch:()->Unit,onPremium:()->Unit
){
    val p=AddisColors.current
    val brandRed=if(p.isDark)Color(0xFFFF174F) else Color(0xFFC91D2B)
    Row(Modifier.fillMaxWidth().background(p.background)
        .padding(start=12.dp,end=14.dp).heightIn(min=56.dp),
        verticalAlignment=Alignment.CenterVertically){
        val narrow=androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp<300 || androidx.compose.ui.platform.LocalDensity.current.fontScale>1.2f
        Box(Modifier.weight(1f)){
            Row(verticalAlignment=Alignment.CenterVertically){
                TitaniumArrivalMark(Modifier.size(29.dp))
                if(!narrow)Text(buildAnnotatedString{
                    append("Addis")
                    withStyle(SpanStyle(color=brandRed)){append("Reel")}
                },fontFamily=CinemaLatin,letterSpacing=(-.65).sp,fontSize=19.sp,fontWeight=FontWeight.ExtraBold,color=p.textPrimary,maxLines=1)
            }
        }
        IconButton(onClick=onSearch){
            Icon(painterResource(if(searching)R.drawable.header_signature_close else R.drawable.nav_signature_search),
                stringResource(if(searching)R.string.nav_home else R.string.search_dramas),
                tint=p.textPrimary,modifier=Modifier.size(36.dp).background(p.textPrimary.copy(alpha=.08f),CircleShape).padding(8.dp))
        }
        Button(onClick=onPremium,contentPadding=PaddingValues(horizontal=12.dp),colors=ButtonDefaults.buttonColors(containerColor=brandRed,contentColor=Color.White)){
            Icon(Icons.Outlined.Diamond,"Premium membership",Modifier.size(18.dp))
            if(!narrow)Text(" Plus",fontFamily=CinemaLatin,fontSize=12.sp,fontWeight=FontWeight.Bold)
        }
    }
}

@Composable internal fun ProfileInboxButton(unread:Int,open:()->Unit){
    IconButton(onClick=open){
        BadgedBox(badge={
            if(unread>0)Badge(containerColor=Color(0xFFFF174F),contentColor=Color.White){
                Text(if(unread>99)"99+" else unread.toString())
            }
        }){
            Icon(Icons.Outlined.NotificationsNone,"Notifications",tint=AddisColors.textPrimary)
        }
    }
}

@Composable internal fun ProfileActionRow(label:String,icon:ImageVector,action:()->Unit){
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

