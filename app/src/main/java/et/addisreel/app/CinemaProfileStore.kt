package et.addisreel.app

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Color
import android.graphics.Canvas
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.AtomicFile
import java.io.File
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Device-private per-account profile. No original image is retained or uploaded. */
internal object CinemaProfileStore {
    private fun digest(value:String)=MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun forEmail(c:Context,email:String?)=c.getSharedPreferences("cinema_profile_"+(email?.trim()?.lowercase(java.util.Locale.ROOT)?.let(::digest)?:"guest"),Context.MODE_PRIVATE)
    fun preferences(c:Context,key:String?):SharedPreferences{
        val session=if(key!=null)ViewerAccountApi.emailSession(c)?.takeIf{it.key==key} else null
        return forEmail(c,session?.email)
    }
    fun saveUsername(c:Context,email:String,value:String){
        if(IdentityRegistrationPolicy.validUsername(value))forEmail(c,email).edit().putString("username",value).apply()
    }
    fun captureProviderUsername(c:Context,email:String,user:JSONObject?){
        if(user?.optString("email")?.equals(email,true)==true)saveUsername(c,email,user.optJSONObject("user_metadata")?.optString("username").orEmpty())
    }
    fun photo(c:Context,p:SharedPreferences):File{
        val name=p.getString("photo_id",null)?:java.util.UUID.randomUUID().toString().also{p.edit().putString("photo_id",it).apply()}
        require(name.matches(Regex("[0-9a-f-]{36}")))
        return File(File(c.filesDir,"cinema_profiles").apply{mkdirs()},name+".jpg")
    }
    suspend fun importPhoto(c:Context,uri:Uri,file:File):Int=withContext(Dispatchers.IO){
        val resolver=c.contentResolver
        var original:Bitmap?=null
        var scaled:Bitmap?=null
        try{
            original=if(Build.VERSION.SDK_INT>=28){
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,uri)){decoder,info,_->
                    val (w,h)=CinemaAvatarPolicy.dimensions(info.size.width,info.size.height,CinemaAvatarPolicy.MAX_EDGE)
                    decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.setTargetSize(w,h)
                }
            }else{
                val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                resolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,bounds)}
                require(bounds.outWidth>0&&bounds.outHeight>0){"Unsupported image"}
                val options=BitmapFactory.Options().apply{inSampleSize=CinemaAvatarPolicy.sampledSize(bounds.outWidth,bounds.outHeight)}
                val decoded=resolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,options)}?:error("Unable to read picture")
                val orientation=runCatching{resolver.openInputStream(uri)?.use{ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL)}}.getOrNull()
                val matrix=Matrix().apply{when(orientation){2->setScale(-1f,1f);3->setRotate(180f);4->setScale(1f,-1f);5->{setRotate(90f);postScale(-1f,1f)};6->setRotate(90f);7->{setRotate(-90f);postScale(-1f,1f)};8->setRotate(-90f)}}
                if(matrix.isIdentity)decoded else Bitmap.createBitmap(decoded,0,0,decoded.width,decoded.height,matrix,true).also{if(it!==decoded)decoded.recycle()}
            }
            val src=checkNotNull(original)
            var edge=CinemaAvatarPolicy.MAX_EDGE
            var bytes=ByteArray(0)
            while(edge>=128){
                val(w,h)=CinemaAvatarPolicy.dimensions(src.width,src.height,edge)
                scaled?.recycle()
                scaled=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
                Canvas(scaled!!).apply{drawColor(Color.rgb(20,21,27));drawBitmap(src,null,android.graphics.Rect(0,0,w,h),android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))}
                for(quality in listOf(88,80,72,64)){
                    val buffer=ByteArrayOutputStream()
                    check(scaled!!.compress(Bitmap.CompressFormat.JPEG,quality,buffer))
                    bytes=buffer.toByteArray()
                    if(bytes.size<=CinemaAvatarPolicy.TARGET_BYTES)break
                }
                if(bytes.size<=CinemaAvatarPolicy.TARGET_BYTES)break
                edge=(edge*.75).toInt()
            }
            require(bytes.isNotEmpty()&&bytes.size<=CinemaAvatarPolicy.MAX_BYTES){"Could not optimize image"}
            val atomic=AtomicFile(file)
            val stream=atomic.startWrite()
            try{stream.write(bytes);atomic.finishWrite(stream)}catch(e:Exception){atomic.failWrite(stream);throw e}
            bytes.size
        }finally{scaled?.recycle();original?.recycle()}
    }
}
