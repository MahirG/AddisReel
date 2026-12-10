package et.addisreel.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private suspend fun fetchWallet(auth:String,cursor:String?):Pair<Int,JSONObject?> = withContext(Dispatchers.IO){
    val url="https://addisreel-catalog.eddieaman475.workers.dev/v1/viewer/wallet"+(cursor?.let{"?cursor="+java.net.URLEncoder.encode(it,"UTF-8")} ?: "")
    val c=URL(url).openConnection() as HttpURLConnection
    try{
        c.instanceFollowRedirects=false;c.connectTimeout=8000;c.readTimeout=10000
        c.setRequestProperty("Authorization",auth)
        c.setRequestProperty("Accept","application/json")
        val status=c.responseCode
        if(status!=200)return@withContext status to null
        val data=c.inputStream.bufferedReader().use{reader->
            val out=StringBuilder();val buffer=CharArray(4096)
            while(true){val n=reader.read(buffer);if(n<0)break;check(out.length+n<=524288);out.append(buffer,0,n)}
            JSONObject(out.toString())
        }
        status to data
    }finally{c.disconnect()}
}

@Composable internal fun WalletSignature(onAccount:()->Unit,onReceipts:()->Unit){
    val context=LocalContext.current
    var snapshot by remember{mutableStateOf<JSONObject?>(null)}
    var transactions by remember{mutableStateOf<List<JSONObject>>(emptyList())}
    var next by remember{mutableStateOf<String?>(null)}
    var requested by remember{mutableStateOf<String?>(null)}
    var refresh by remember{mutableIntStateOf(0)}
    var status by remember{mutableIntStateOf(0)}
    var loading by remember{mutableStateOf(true)}
    LaunchedEffect(refresh){
        loading=true
        try{
            if(ViewerAccountApi.emailSession(context)!=null)EmailAccountApi.renew(context)
            val auth=ViewerAccountApi.authorization(context)
            if(auth==null){status=401;snapshot=null;transactions=emptyList();next=null;return@LaunchedEffect}
            val (code,data)=fetchWallet(auth,requested)
            status=code
            if(data!=null&&ViewerAccountApi.authorization(context)==auth){
                snapshot=data
                val rows=data.getJSONArray("transactions")
                val page=(0 until rows.length()).map{rows.getJSONObject(it)}
                transactions=(if(requested==null)page else transactions+page).distinctBy{it.getString("event_id")}
                next=if(data.isNull("next"))null else data.getString("next")
            }else if(code==401){snapshot=null;transactions=emptyList();next=null}
        }catch(e:CancellationException){throw e}catch(_:Exception){status=503}
        finally{loading=false}
    }
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
        Surface(color=AddisColors.surface,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
            Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Icon(Icons.Outlined.AccountBalanceWallet,null,tint=AddisColors.accent)
                    Text("Available coins",style=MaterialTheme.typography.titleMedium,color=AddisColors.textPrimary)
                }
                Text(snapshot?.optLong("balance")?.toString()?:"—",style=MaterialTheme.typography.headlineLarge,color=AddisColors.textPrimary)
                Text("Top-ups and new purchases are not available yet.",style=AddisType.caption,color=AddisColors.textSecondary)
                if(loading)TitaniumPulse(Modifier.fillMaxWidth().height(20.dp))
                if(!loading&&status==401)TextButton(onClick=onAccount){Text("Sign in to view your wallet")}
                if(!loading&&status!=200&&status!=401)Text("Wallet unavailable. No balance has been assumed.",style=AddisType.caption,color=AddisColors.textSecondary)
                OutlinedButton(enabled=!loading,onClick={requested=null;refresh++},modifier=Modifier.fillMaxWidth()){Text("Refresh")}
            }
        }
        Text("Coin activity",style=MaterialTheme.typography.titleMedium)
        if(status==200&&transactions.isEmpty())Text("No coin activity yet.",style=AddisType.caption)
        transactions.forEach{row->
            Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
                val delta=row.optLong("delta")
                Column(Modifier.weight(1f)){
                    Text(if(delta>0)"Coin credit" else "Episode unlock",style=MaterialTheme.typography.bodyMedium)
                    if(delta<0)Text(row.optString("series_id")+" · Episode "+row.optInt("episode_number"),style=AddisType.caption)
                }
                Text((if(delta>0)"+" else "")+delta.toString(),color=AddisColors.textPrimary)
            }
            HorizontalDivider(color=AddisColors.border)
        }
        if(next!=null)TextButton(enabled=!loading,onClick={requested=next;refresh++}){Text("More activity")}
        snapshot?.let{data->
            Text("Restored access",style=MaterialTheme.typography.titleMedium)
            val grants=data.getJSONArray("entitlements")
            if(grants.length()==0)Text("No active purchased access.",style=AddisType.caption)
            for(i in 0 until grants.length()){
                val g=grants.getJSONObject(i)
                Text(g.optString("series_id")+" · "+if(g.optString("kind")=="pass")"Series pass" else "Episode "+g.optInt("episode_number"),style=MaterialTheme.typography.bodyMedium)
            }
            if(data.optBoolean("entitlementsTruncated"))Text("Showing the latest 200 access records.",style=AddisType.caption)
        }
        OutlinedButton(onClick=onReceipts,modifier=Modifier.fillMaxWidth()){Text("Purchase history")}
    }
}
