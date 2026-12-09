package et.addisreel.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest

private data class PaymentRail(val name:String,val asset:String?)
private val paymentRails=listOf(
    PaymentRail("Telebirr","telebirr"),
    PaymentRail("CBE Birr","cbebirr"),
    PaymentRail("Chapa","chapa"),
    PaymentRail("SantimPay",null),
    PaymentRail("ArifPay",null)
)

// Only the local artwork is shared with Anso. All containers, spacing,
// typography and colors are AddisReel's own theme. No checkout action yet.
@Composable internal fun TitaniumCheckoutPanel(){
    val context=LocalContext.current
    Surface(color=AddisColors.surface,shape=RoundedCornerShape(AddisRadius.card),modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(AddisSpacing.standard),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Icon(Icons.Default.Lock,null,tint=AddisColors.accent,modifier=Modifier.size(20.dp))
                Text("Payment methods",style=MaterialTheme.typography.titleMedium,color=AddisColors.textPrimary)
            }
            Text("Planned payment options. Checkout is not active yet.",style=AddisType.caption,color=AddisColors.textSecondary)
            paymentRails.forEach{rail->
                Surface(color=AddisColors.elevated,shape=RoundedCornerShape(AddisRadius.medium),modifier=Modifier.fillMaxWidth()){
                    Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        rail.asset?.let{asset->
                            Surface(color=Color.White,shape=RoundedCornerShape(8.dp),modifier=Modifier.size(width=52.dp,height=36.dp)){
                                AsyncImage(model=remember(asset,context){ImageRequest.Builder(context).data("file:///android_asset/payments/"+asset+".svg").decoderFactory(SvgDecoder.Factory()).build()},contentDescription=null,contentScale=ContentScale.Fit,modifier=Modifier.fillMaxSize().padding(5.dp))
                            }
                        }
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                            Text(rail.name,style=MaterialTheme.typography.bodyMedium,color=AddisColors.textPrimary)
                            Text("Not connected",style=AddisType.caption,color=AddisColors.textSecondary)
                        }
                        Icon(Icons.Default.Lock,"Unavailable",tint=AddisColors.textMuted,modifier=Modifier.size(16.dp))
                    }
                }
            }
            HorizontalDivider(color=AddisColors.border)
            Text("No payment will be collected until a provider has been connected and verified.",style=AddisType.caption,color=AddisColors.textSecondary)
        }
    }
}
