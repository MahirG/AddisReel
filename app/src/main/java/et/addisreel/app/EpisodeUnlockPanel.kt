package et.addisreel.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable internal fun EpisodeUnlockPanel(title:String,episode:Int,onRetry:()->Unit,onBack:()->Unit){
    Surface(modifier=Modifier.fillMaxWidth().padding(20.dp),shape=RoundedCornerShape(22.dp),color=Color(0xFF191E26),contentColor=Color(0xFFE5E8EF)){
        Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Icon(Icons.Default.Lock,contentDescription=null,tint=Color(0xFFFF6269))
                Text("EPISODE "+episode,style=MaterialTheme.typography.labelMedium,color=Color(0xFFFF858A))
            }
            Text(title,style=MaterialTheme.typography.titleMedium)
            Text("Unlock to continue",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.SemiBold)
            Text("Your access is checked securely before playback.",style=MaterialTheme.typography.bodyMedium,color=Color(0xFFB1BAC9))
            listOf("Series pass","Unlock with coins","Watch a rewarded ad").forEach{label->
                Surface(color=Color(0xFF222832),shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth()){
                    Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                        Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                        Text("Unavailable",style=MaterialTheme.typography.labelSmall,color=Color(0xFFB1BAC9))
                    }
                }
            }
            Button(onClick=onRetry,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFE5E8EF),contentColor=Color(0xFF101318))){Text("Check access again")}
            TextButton(onClick=onBack,modifier=Modifier.fillMaxWidth()){Text("Go back",color=Color(0xFFE5E8EF))}
            Text("Purchases and ad rewards are not active yet.",style=MaterialTheme.typography.labelSmall,color=Color(0xFFB1BAC9))
        }
    }
}
