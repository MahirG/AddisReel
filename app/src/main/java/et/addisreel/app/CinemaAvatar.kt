package et.addisreel.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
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

private data class CinemaAvatarSpec(val id:String,val label:String,val icon:ImageVector,val colors:List<Color>)
private val avatarSpecs=listOf(
    CinemaAvatarSpec("cinema","Movie star",Icons.Default.Movie,listOf(Color(0xFFE93648),Color(0xFF4C153D))),
    CinemaAvatarSpec("family","Family",Icons.Default.Groups,listOf(Color(0xFFF4A261),Color(0xFF8A3A50))),
    CinemaAvatarSpec("pet","Animal lover",Icons.Default.Pets,listOf(Color(0xFF58B5AA),Color(0xFF1E5A63))),
    CinemaAvatarSpec("solo","Solo traveler",Icons.Default.Person,listOf(Color(0xFF7386C9),Color(0xFF302A65))),
    CinemaAvatarSpec("strong","Bodybuilder",Icons.Default.FitnessCenter,listOf(Color(0xFFDC7946),Color(0xFF66312A))),
    CinemaAvatarSpec("cute","Cute",Icons.Default.Favorite,listOf(Color(0xFFF18EB8),Color(0xFF9B4275))),
    CinemaAvatarSpec("hero","Action hero",Icons.Default.Bolt,listOf(Color(0xFFF2C14E),Color(0xFF9C521E))),
    CinemaAvatarSpec("romance","Romantic",Icons.Default.LocalFlorist,listOf(Color(0xFFD95A83),Color(0xFF781D51))),
    CinemaAvatarSpec("music","Music lover",Icons.Default.Headphones,listOf(Color(0xFF8C67E8),Color(0xFF34245E))),
    CinemaAvatarSpec("mystery","Mystery",Icons.Default.AutoAwesome,listOf(Color(0xFF536680),Color(0xFF172136)))
)
@Composable internal fun CinemaAvatar(choice:String,photo:File?,revision:Int,name:String,modifier:Modifier=Modifier){
    val spec=avatarSpecs.firstOrNull{it.id==choice}
    val context=LocalContext.current
    Box(modifier.clip(CircleShape).background(Brush.linearGradient(spec?.colors?:listOf(Color(0xFF63303C),Color(0xFF301D29)))),contentAlignment=Alignment.Center){
        if(choice=="photo"&&photo?.isFile==true){
            AsyncImage(model=remember(photo,revision){ImageRequest.Builder(context).data(photo).memoryCacheKey(photo.name+"-"+revision+"-"+photo.lastModified()).diskCachePolicy(coil.request.CachePolicy.DISABLED).build()},contentDescription="Your profile picture",contentScale=ContentScale.Crop,modifier=Modifier.matchParentSize())
        }else if(spec!=null)Icon(spec.icon,spec.label,tint=Color.White,modifier=Modifier.fillMaxSize(.55f))
        else if(name.isNotBlank())Text(name.take(1).uppercase(),style=AddisType.headline,color=Color.White)
        else Icon(Icons.Default.Person,"Default profile picture",tint=Color.White)
    }
}
@Composable internal fun CinemaAvatarPicker(selected:String,photo:File?,onChoose:(String)->Unit,onDismiss:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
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
            Text("Make Your Cinema yours.",style=AddisType.caption)
            avatarSpecs.chunked(2).forEach{group->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    group.forEach{spec->
                        Surface(onClick={onChoose(spec.id);onDismiss()},enabled=!busy,modifier=Modifier.weight(1f),shape=RoundedCornerShape(12.dp),color=AddisColors.surface,border=androidx.compose.foundation.BorderStroke(1.dp,if(selected==spec.id)OriginBrightRed else AddisColors.border.copy(alpha=.3f))){
                            Column(Modifier.padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)){
                                CinemaAvatar(spec.id,null,0,"",Modifier.size(52.dp))
                                Text(spec.label,style=AddisType.caption,maxLines=1)
                            }
                        }
                    }
                }
            }
            if(photo!=null)Button(enabled=!busy,onClick={picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))},modifier=Modifier.fillMaxWidth()){Text(if(busy)"Optimizing picture…" else "Choose my own photo")}
            Text("Custom photos are resized and compressed on this device.",style=AddisType.caption)
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error,style=AddisType.caption)
        }
    },confirmButton={TextButton(enabled=!busy,onClick=onDismiss){Text("Done")}},dismissButton={TextButton(enabled=!busy,onClick={onChoose("");onDismiss()}){Text("Default")}})
}
