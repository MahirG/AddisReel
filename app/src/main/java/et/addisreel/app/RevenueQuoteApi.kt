package et.addisreel.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

internal data class RevenueQuote(val locked:Boolean,val coins:Long?,val balance:Long?)
internal sealed interface QuoteResult {
    data class Ready(val quote:RevenueQuote):QuoteResult
    data object AccountRequired:QuoteResult
    data object Disabled:QuoteResult
    data object Unavailable:QuoteResult
}

internal object RevenueQuoteApi {
    private const val origin="https://addisreel-catalog.eddieaman475.workers.dev"
    suspend fun quote(context:Context,series:String,episode:Int):QuoteResult=withContext(Dispatchers.IO){
        require(series.matches(Regex("[a-z0-9][a-z0-9-]{0,63}"))&&episode in 1..10000)
        val auth=ViewerAccountApi.authorization(context)?:return@withContext QuoteResult.AccountRequired
        val connection=URL(origin+"/v1/viewer/quote/"+series+"/"+episode).openConnection() as HttpURLConnection
        try{
            connection.instanceFollowRedirects=false
            connection.connectTimeout=6000;connection.readTimeout=8000
            connection.setRequestProperty("Authorization",auth)
            connection.setRequestProperty("Accept","application/json")
            when(connection.responseCode){
                401->QuoteResult.AccountRequired
                503->QuoteResult.Disabled
                200->{
                    val body=connection.inputStream.bufferedReader(Charsets.UTF_8).use{it.readText()}
                    val json=JSONObject(body)
                    require(json.getString("seriesId")==series&&json.getInt("episode")==episode)
                    val locked=json.getBoolean("locked")
                    val coins=if(json.isNull("coins"))null else json.getLong("coins").also{require(it in 0L..100000L)}
                    val balance=if(json.isNull("balance"))null else json.getLong("balance").also{require(it>=0L)}
                    QuoteResult.Ready(RevenueQuote(locked,coins,balance))
                }
                else->QuoteResult.Unavailable
            }
        }finally{connection.disconnect()}
    }
}
