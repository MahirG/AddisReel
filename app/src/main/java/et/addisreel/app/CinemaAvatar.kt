package et.addisreel.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import java.io.File

private data class CinemaAvatarSpec(val id:String,val label:String,val index:Int)
private val avatarSpecs=listOf(
    CinemaAvatarSpec("cinema","Movie lover",0),
    CinemaAvatarSpec("family","Family",1),
    CinemaAvatarSpec("pet","Gamer",2),
    CinemaAvatarSpec("solo","Traveler",3),
    CinemaAvatarSpec("strong","Bodybuilder",4),
    CinemaAvatarSpec("cute","Cute",5),
    CinemaAvatarSpec("hero","Action hero",6),
    CinemaAvatarSpec("romance","Romantic",7),
    CinemaAvatarSpec("music","Music lover",8),
    CinemaAvatarSpec("mystery","Mystery",9)
)
// Two 320x64 lossily compressed, offline strips. Existing saved IDs remain stable.
@Composable private fun HabeshaPortrait(spec:CinemaAvatarSpec,modifier:Modifier){
    val context=LocalContext.current
    val row=spec.index/5
    val sheet=remember(context,row){
        BitmapFactory.decodeResource(context.resources,if(row==0)R.drawable.habesha_row0 else R.drawable.habesha_row1,
            BitmapFactory.Options().apply{inScaled=false}).asImageBitmap()
    }
    val painter=remember(sheet,spec.index){
        BitmapPainter(sheet,srcOffset=IntOffset((spec.index%5)*64,0),srcSize=IntSize(64,64))
    }
    Image(painter,contentDescription=spec.label,contentScale=ContentScale.Crop,modifier=modifier)
}
@Composable internal fun CinemaAvatar(choice:String,photo:File?,revision:Int,name:String,modifier:Modifier=Modifier){
    val spec=avatarSpecs.firstOrNull{it.id==choice}
    val context=LocalContext.current
    Box(modifier.clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF63303C),Color(0xFF301D29)))),contentAlignment=Alignment.Center){
        if(choice=="photo"&&photo?.isFile==true){
            AsyncImage(model=remember(photo,revision){ImageRequest.Builder(context).data(photo).memoryCacheKey(photo.name+"-"+revision+"-"+photo.lastModified()).diskCachePolicy(coil.request.CachePolicy.DISABLED).build()},contentDescription="Your profile picture",contentScale=ContentScale.Crop,modifier=Modifier.matchParentSize())
        }else if(spec!=null)HabeshaPortrait(spec,Modifier.matchParentSize())
        else if(name.isNotBlank())Text(name.take(1).uppercase(),style=AddisType.headline,color=Color.White)
        else Icon(Icons.Default.Person,"Default profile picture",tint=Color.White)
    }
}
@Composable internal fun CinemaAvatarPicker(selected:String,photo:File?,onChoose:(String)->Unit,onDismiss:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    var draft by remember(selected){mutableStateOf(selected)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()){uri->
        if(uri!=null&&photo!=null&&!busy){
            busy=true;error=""
            scope.launch{
                try{CinemaProfileStore.importPhoto(context,uri,photo);onChoose("photo");onDismiss()}
                catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(_:Exception){error="Could not optimize this picture. Try a different image."}
                finally{busy=false}
            }
        }
    }
    AlertDialog(onDismissRequest={if(!busy)onDismiss()},title={Text("Choose your avatar")},text={
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)){
                CinemaAvatar(draft,photo,0,"",Modifier.size(80.dp))
                Text("Make Your Cinema yours.",style=AddisType.caption)
            }
            val columns=if(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp<360||androidx.compose.ui.platform.LocalDensity.current.fontScale>1.3f)2 else 3
            avatarSpecs.chunked(columns).forEach{group->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    group.forEach{spec->
                        Surface(onClick={draft=spec.id},enabled=!busy,modifier=Modifier.weight(1f),shape=RoundedCornerShape(12.dp),color=AddisColors.surface,border=androidx.compose.foundation.BorderStroke(1.dp,if(draft==spec.id)OriginBrightRed else AddisColors.border.copy(alpha=.3f))){
                            Column(Modifier.padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)){
                                CinemaAvatar(spec.id,null,0,"",Modifier.size(58.dp))
                                Text(spec.label,style=AddisType.caption,maxLines=2,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                    repeat(columns-group.size){Spacer(Modifier.weight(1f))}
                }
            }
            if(photo!=null)Button(enabled=!busy,onClick={picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))},modifier=Modifier.fillMaxWidth()){Text(if(busy)"Optimizing picture…" else "Choose my own photo")}
            Text("Custom photos are resized and compressed on this device.",style=AddisType.caption)
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error,style=AddisType.caption)
        }
    },confirmButton={TextButton(enabled=!busy,onClick={onChoose(draft);onDismiss()}){Text("Save avatar")}},dismissButton={TextButton(enabled=!busy,onClick={onChoose("");onDismiss()}){Text("Default")}})
}
