package et.addisreel.app

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class PurchaseReceipt(val id:String,val kind:String,val provider:String,val amountMinor:Long,val paidAt:Long,val coins:Long?,val seriesId:String?,val durationSeconds:Long?)
internal data class ReceiptPage(val receipts:List<PurchaseReceipt>,val next:String?)
internal sealed interface PurchaseHistoryResult {
    data class Ready(val page:ReceiptPage):PurchaseHistoryResult
    data object AccountRequired:PurchaseHistoryResult
    data object Disabled:PurchaseHistoryResult
    data object Unavailable:PurchaseHistoryResult
}
internal object PurchaseHistoryApi {
    private const val origin="https://addisreel-catalog.eddieaman475.workers.dev"
    suspend fun page(context:Context,cursor:String?=null):PurchaseHistoryResult=withContext(Dispatchers.IO){
        val auth=ViewerAccountApi.authorization(context)?:return@withContext PurchaseHistoryResult.AccountRequired
        val suffix=cursor?.let{"?cursor="+URLEncoder.encode(it,"UTF-8")}?: ""
        val conn=URL(origin+"/v1/viewer/purchases"+suffix).openConnection() as HttpURLConnection
        try{
            conn.instanceFollowRedirects=false
            conn.connectTimeout=6000;conn.readTimeout=8000
            conn.setRequestProperty("Authorization",auth)
            conn.setRequestProperty("Accept","application/json")
            when(conn.responseCode){
                401->PurchaseHistoryResult.AccountRequired
                503,404->PurchaseHistoryResult.Disabled
                200->{
                    val json=JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).use{it.readText()})
                    val items=json.getJSONArray("receipts");require(items.length()<=20)
                    val receipts=(0 until items.length()).map{i->
                        val row=items.getJSONObject(i)
                        require(row.getString("currency")=="ETB")
                        val kind=row.getString("kind");require(kind=="coins"||kind=="pass")
                        PurchaseReceipt(row.getString("id"),kind,row.getString("provider"),row.getLong("amount_minor").also{require(it in 1L..100000000L)},row.getLong("paid_at"),
                            if(row.isNull("coins"))null else row.getLong("coins"),
                            if(row.isNull("series_id"))null else row.getString("series_id"),
                            if(row.isNull("duration_seconds"))null else row.getLong("duration_seconds"))
                    }
                    PurchaseHistoryResult.Ready(ReceiptPage(receipts,if(json.isNull("next"))null else json.getString("next")))
                }
                else->PurchaseHistoryResult.Unavailable
            }
        }finally{conn.disconnect()}
    }
}
