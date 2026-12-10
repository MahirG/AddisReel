package et.addisreel.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable internal fun PurchaseHistoryPanel(onAccount:()->Unit={}){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var result by remember{mutableStateOf<PurchaseHistoryResult?>(null)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf(false)}
    var detail by remember{mutableStateOf<PurchaseReceipt?>(null)}
    fun fetch(more:Boolean=false){
        if(busy)return
        val old=(result as? PurchaseHistoryResult.Ready)?.page
        val cursor=if(more)old?.next?:return else null
        busy=true;error=false
        if(!more){result=null;detail=null}
        scope.launch{
            try{
                val value=PurchaseHistoryApi.page(context,cursor)
                result=if(more&&old!=null&&value is PurchaseHistoryResult.Ready)
                    PurchaseHistoryResult.Ready(ReceiptPage((old.receipts+value.page.receipts).distinctBy{it.kind+":"+it.id},value.page.next))
                else value
            }catch(e:CancellationException){throw e}
            catch(_:Exception){if(!more)result=PurchaseHistoryResult.Unavailable else error=true}
            finally{busy=false}
        }
    }
    fun money(minor:Long)=String.format(Locale.US,"ETB %,d.%02d",minor/100,minor%100)
    fun date(seconds:Long)=DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(Date(seconds*1000))
    LaunchedEffect(Unit){fetch()}
    PaymentOriginBanner("Your receipts","Verified purchases and settlement records",Icons.Default.Receipt)
    Surface(color=AddisColors.surface,shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(AddisSpacing.standard),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Icon(Icons.Default.Receipt,null,tint=PaymentBrand(),modifier=Modifier.size(20.dp))
                Text("Purchase history",style=MaterialTheme.typography.titleMedium,color=AddisColors.textPrimary,modifier=Modifier.weight(1f))
                TextButton(enabled=!busy,onClick={fetch()}){Text("Refresh")}
            }
            when(val state=result){
                null->TitaniumPulse(Modifier.fillMaxWidth().height(20.dp))
                PurchaseHistoryResult.AccountRequired->{
                    Text("Sign in to see your verified purchases.",style=AddisType.caption,color=AddisColors.textSecondary)
                    PaymentPrimaryButton("Sign in",onAccount)
                }
                PurchaseHistoryResult.Disabled->Text("Purchase history is not available yet.",style=AddisType.caption,color=AddisColors.textSecondary)
                PurchaseHistoryResult.Unavailable->Text("Could not load purchases. Try again.",style=AddisType.caption,color=AddisColors.textSecondary)
                is PurchaseHistoryResult.Ready->{
                    if(state.page.receipts.isEmpty())Text("No verified purchases yet.",style=AddisType.caption,color=AddisColors.textSecondary)
                    state.page.receipts.forEach{receipt->
                        Surface(onClick={detail=receipt},color=AddisColors.elevated,shape=RoundedCornerShape(AddisRadius.medium),modifier=Modifier.fillMaxWidth()){
                            Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                Column(Modifier.weight(1f)){
                                    Text(if(receipt.kind=="coins")"Coin purchase" else "Series pass",color=AddisColors.textPrimary,style=MaterialTheme.typography.bodyMedium)
                                    Text(date(receipt.paidAt),color=AddisColors.textSecondary,style=AddisType.caption)
                                }
                                Column(horizontalAlignment=Alignment.End){
                                    Text(money(receipt.amountMinor),color=AddisColors.textPrimary,style=AddisType.action)
                                    Text("Verified",style=AddisType.caption,color=AddisColors.success)
                                }
                                Icon(Icons.Default.ChevronRight,"Receipt details",tint=AddisColors.textMuted,modifier=Modifier.size(18.dp))
                            }
                        }
                    }
                    if(state.page.next!=null)TextButton(enabled=!busy,onClick={fetch(true)},modifier=Modifier.fillMaxWidth()){Text("Load more")}
                    if(busy)TitaniumPulse(Modifier.fillMaxWidth().height(20.dp))
                    if(error)Text("Could not load more receipts. Retry.",style=AddisType.caption,color=AddisColors.textSecondary)
                }
            }
        }
    }
    detail?.let{receipt->
        AlertDialog(onDismissRequest={detail=null},title={Text("Verified payment receipt")},text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(money(receipt.amountMinor),style=MaterialTheme.typography.headlineSmall)
                Text(if(receipt.kind=="coins")"Coins: "+receipt.coins else "Series pass")
                Text("Provider: "+receipt.provider)
                Text("Paid: "+date(receipt.paidAt))
                Text("Order reference: "+receipt.id,style=MaterialTheme.typography.bodySmall)
                Text("This records a verified settlement, not current access or refund status.",style=MaterialTheme.typography.bodySmall)
            }
        },confirmButton={TextButton(onClick={detail=null}){Text("Close")}})
    }
}
