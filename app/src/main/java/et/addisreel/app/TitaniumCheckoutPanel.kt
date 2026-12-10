package et.addisreel.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Brush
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

/** Payment state stays read-only until the provider is verified server-side. */
@Composable internal fun PaymentBrand():Color=if(AddisColors.current.isDark)Color(0xFFFF9398) else Color(0xFFC91D2B)

@Composable internal fun PaymentOriginBanner(title:String,subtitle:String,icon:androidx.compose.ui.graphics.vector.ImageVector,content:@Composable ColumnScope.()->Unit={}){
    val shape=RoundedCornerShape(20.dp)
    Card(shape=shape,modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color(0xFF211B29))){
        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF351D2C),Color(0xFF251D35),Color(0xFF172A3A)))).padding(16.dp),
            verticalArrangement=Arrangement.spacedBy(9.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                OriginRibbon(Modifier.size(30.dp),1f)
                Text("ADDISREEL",style=AddisType.metadata,color=Color(0xFFF6F2EA),modifier=Modifier.weight(1f))
                Icon(icon,null,tint=Color(0xFFFF9398),modifier=Modifier.size(23.dp))
            }
            Text(title,style=AddisType.headline,color=Color.White)
            Text(subtitle,style=AddisType.caption,color=Color(0xFFD6E2F4))
            content()
        }
    }
}
@Composable internal fun PaymentPrimaryButton(label:String,onClick:()->Unit,enabled:Boolean=true,modifier:Modifier=Modifier.fillMaxWidth()){
    Button(onClick=onClick,enabled=enabled,modifier=modifier.heightIn(min=48.dp),shape=RoundedCornerShape(14.dp),
        colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFC91D2B),contentColor=Color.White)){
        Text(label,style=AddisType.action)
    }
}
@Composable internal fun TitaniumCheckoutPanel(onWallet:()->Unit={},onReceipts:()->Unit={}){
    val context=LocalContext.current
    val red=PaymentBrand()
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)){
        PaymentOriginBanner("Payments","Secure checkout · Ethiopian birr (ETB)",Icons.Default.Lock){
            Row(Modifier.background(Color.White.copy(alpha=.08f),RoundedCornerShape(10.dp)).padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Icon(Icons.Default.Info,null,tint=Color(0xFFFF9398),modifier=Modifier.size(19.dp))
                Text("Checkout is not active yet. No payment can be collected.",style=AddisType.caption,color=Color.White,modifier=Modifier.weight(1f))
            }
        }
        Text("Payment methods",style=AddisType.subtitle,color=AddisColors.textPrimary)
        Text("Planned providers",style=AddisType.caption,color=AddisColors.textSecondary)
        paymentRails.forEach{rail->
            Surface(color=AddisColors.surface,shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth(),border=BorderStroke(1.dp,AddisColors.border.copy(alpha=.15f))){
                Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    if(rail.asset!=null){
                        Surface(color=Color.White,shape=RoundedCornerShape(9.dp),modifier=Modifier.size(width=56.dp,height=38.dp)){
                            AsyncImage(model=remember(rail.asset,context){ImageRequest.Builder(context).data("file:///android_asset/payments/"+rail.asset+".svg").decoderFactory(SvgDecoder.Factory()).build()},contentDescription=null,contentScale=ContentScale.Fit,modifier=Modifier.fillMaxSize().padding(5.dp))
                        }
                    }else Box(Modifier.size(width=56.dp,height=38.dp).background(AddisColors.elevated,RoundedCornerShape(9.dp)),contentAlignment=Alignment.Center){
                        Icon(Icons.Default.CreditCard,null,tint=red,modifier=Modifier.size(22.dp))
                    }
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                        Text(rail.name,style=AddisType.action,color=AddisColors.textPrimary)
                        Text("Not connected",style=AddisType.caption,color=AddisColors.textSecondary)
                    }
                    Icon(Icons.Default.Lock,"Unavailable",tint=AddisColors.textMuted,modifier=Modifier.size(17.dp))
                }
            }
        }
        HorizontalDivider(color=AddisColors.border.copy(alpha=.24f))
        Text("Your purchases",style=AddisType.subtitle,color=AddisColors.textPrimary)
        listOf(Triple("My wallet",Icons.Default.AccountBalanceWallet,onWallet),Triple("Purchase history",Icons.Default.Receipt,onReceipts)).forEach{(label,icon,action)->
            Surface(onClick=action,color=AddisColors.surface,shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){
                Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    Icon(icon,null,tint=red,modifier=Modifier.size(21.dp))
                    Text(label,style=AddisType.action,modifier=Modifier.weight(1f))
                    Icon(Icons.Default.ChevronRight,null,tint=AddisColors.textMuted)
                }
            }
        }
        Text("Never share a PIN or verification code with AddisReel. Payment options will be enabled only after provider verification.",style=AddisType.caption,color=AddisColors.textSecondary)
    }
}
