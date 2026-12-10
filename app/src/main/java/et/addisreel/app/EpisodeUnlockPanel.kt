package et.addisreel.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException

@Composable internal fun EpisodeUnlockPanel(seriesId:String,title:String,episode:Int,onRetry:()->Unit,onAccount:()->Unit,onBack:()->Unit){
    val context=LocalContext.current
    var result by remember(seriesId,episode){mutableStateOf<QuoteResult?>(null)}
    var refresh by remember(seriesId,episode){mutableIntStateOf(0)}
    LaunchedEffect(seriesId,episode,refresh){
        result=null
        result=try{RevenueQuoteApi.quote(context,seriesId,episode)}
        catch(e:CancellationException){throw e}
        catch(_:Exception){QuoteResult.Unavailable}
    }
    val quote=(result as? QuoteResult.Ready)?.quote
    val unlocked=quote?.locked==false
    Surface(modifier=Modifier.fillMaxWidth().padding(20.dp),shape=RoundedCornerShape(22.dp),color=Color(0xFF191E26),contentColor=Color(0xFFE5E8EF)){
        Column(Modifier.verticalScroll(rememberScrollState()).background(Brush.verticalGradient(listOf(Color(0xFF302132),Color(0xFF191E26),Color(0xFF191E26)))).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Icon(Icons.Default.Lock,contentDescription=null,tint=Color(0xFFFF6269))
                Text("EPISODE "+episode,style=MaterialTheme.typography.labelMedium,color=Color(0xFFFF858A))
            }
            Text(title,style=MaterialTheme.typography.titleMedium)
            Text(if(unlocked)"Ready to watch" else "Unlock to continue",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.SemiBold)
            when(result){
                null->TitaniumPulse(Modifier.fillMaxWidth().height(20.dp))
                QuoteResult.AccountRequired->{
                    Text("Secure your viewer account to check pricing and keep future purchases safe.",style=MaterialTheme.typography.bodyMedium)
                    PaymentPrimaryButton("Viewer account",onAccount)
                }
                QuoteResult.Disabled->Text("Premium purchases are not available yet.",style=MaterialTheme.typography.bodyMedium)
                QuoteResult.Unavailable->{
                    Text("Could not retrieve episode pricing. No payment has been made.",style=MaterialTheme.typography.bodyMedium)
                    TextButton(onClick={refresh++}){Text("Refresh pricing")}
                }
                is QuoteResult.Ready->{
                    if(unlocked)Text("You already have access. Check access again to continue.")
                    else{
                        quote?.balance?.let{
                            Surface(color=Color(0xFF222832),shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth()){
                                Column(Modifier.padding(14.dp)){
                                    Text("Your coin balance",style=MaterialTheme.typography.labelMedium,color=Color(0xFFB1BAC9))
                                    Text(it.toString()+" coins",style=MaterialTheme.typography.headlineSmall)
                                    quote.coins?.let{price->Text(if(it<price)"More coins required" else "Balance covers this price",style=MaterialTheme.typography.bodySmall)}
                                }
                            }
                        }
                        listOf("Coin price" to (quote?.coins?.let{"$it coins"}?:"Not priced"),"Series pass" to "Unavailable","Watch a rewarded ad" to "Unavailable").forEach{(label,detail)->
                            Surface(color=Color(0xFF222832),shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth()){
                                Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                                    Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                                    Text(detail,style=MaterialTheme.typography.labelSmall,color=Color(0xFFB1BAC9))
                                }
                            }
                        }
                    }
                }
            }
            PaymentPrimaryButton("Check access again",onRetry)
            TextButton(onClick=onBack,modifier=Modifier.fillMaxWidth()){Text("Go back",color=Color(0xFFE5E8EF))}
            if(!unlocked)Text("Purchases, top-ups and ad rewards are not active yet.",style=MaterialTheme.typography.labelSmall,color=Color(0xFFB1BAC9))
        }
    }
}
