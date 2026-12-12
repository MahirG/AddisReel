package et.addisreel.app

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.util.AtomicFile
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Only accept the original Benaiah Bold. No arbitrary fonts, paths or extracted ZIP files. */
internal object BenaiahFile {
    private const val SHA = "a7118b786d4a59399cd06691c5e83694c856e59b63a83a988bf8f59f0daf0792"
    private const val LENGTH = 192880
    private val glyphs = listOf(
        0x1200..0x1206,0x1208..0x1246,0x124B..0x124B,0x1260..0x1286,0x128B..0x128B,
        0x1290..0x12AE,0x12B3..0x12B3,0x12B8..0x12BE,0x12C3..0x12C3,0x12C8..0x12CE,
        0x12D0..0x12D6,0x12D8..0x12EE,0x12F0..0x12F7,0x1300..0x130E,0x1313..0x1313,
        0x1320..0x1346,0x1348..0x1357,0x1361..0x1366
    )
    fun covers(title:String):Boolean = title.all { c ->
        val cp=c.code
        if (cp in 0x1200..0x139F || cp in 0x2D80..0x2DDF || cp in 0xAB00..0xAB2F)
            glyphs.any { cp in it } else true
    }
    private fun bounded(input:InputStream,limit:Int):ByteArray {
        val result=ByteArrayOutputStream()
        val chunk=ByteArray(8192)
        while(true){
            val n=input.read(chunk)
            if(n<0)break
            require(n>0 && result.size()+n<=limit)
            result.write(chunk,0,n)
        }
        return result.toByteArray()
    }
    private fun verified(bytes:ByteArray):Boolean = bytes.size==LENGTH &&
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            (it.toInt() and 255).toString(16).padStart(2,'0')
        }==SHA

    fun read(input:InputStream):ByteArray {
        val source=input.buffered()
        source.mark(4)
        val zipped=source.read()==0x50 && source.read()==0x4B
        source.reset()
        if(!zipped) return bounded(source,LENGTH).also{require(verified(it))}
        // The app bundle puts the font first. Skip only small text files / directory records.
        ZipInputStream(source).use { zip ->
            repeat(10) {
                val entry=zip.nextEntry ?: error("Missing font")
                if(entry.name.endsWith(".ttf",true)){
                    val bytes=bounded(zip,LENGTH)
                    if(verified(bytes))return bytes
                }else bounded(zip,65536)
            }
        }
        error("Unexpected archive")
    }

    private val mutex=Mutex()
    suspend fun update(context:Context,uri:Uri?=null,remove:Boolean=false):FontFamily? =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val file=File(context.noBackupFilesDir,"title-benaiah-v1.ttf")
                val saved=AtomicFile(file)
                if(remove){
                    saved.delete()
                    check(!file.exists())
                    return@withLock null
                }
                if(uri!=null){
                    val bytes=checkNotNull(context.contentResolver.openInputStream(uri)).use { read(it) }
                    val stream=saved.startWrite()
                    try {
                        stream.write(bytes)
                        saved.finishWrite(stream)
                    } catch(e:Exception){
                        saved.failWrite(stream)
                        throw e
                    }
                }else{
                    if(!file.isFile)return@withLock null
                    saved.openRead().use { read(it) }
                }
                FontFamily(Typeface.createFromFile(file))
            }
        }
}

internal class TitleFaceState {
    var family by mutableStateOf<FontFamily?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    suspend fun apply(context:Context,uri:Uri?=null,remove:Boolean=false){
        if(loading)return
        loading=true
        error=null
        try{
            family=BenaiahFile.update(context.applicationContext,uri,remove)
        } catch(e:CancellationException){throw e}
        catch(_:Exception){
            error=if(remove)"Couldn’t reset the title font. Try again."
                else "Choose the original Benaiah Bold TTF or ZIP. This file could not be verified."
        } finally{loading=false}
    }
}

internal val LocalTitleFace=compositionLocalOf { TitleFaceState() }

@Composable internal fun BenaiahPicker(){
    val state=LocalTitleFace.current
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){ uri ->
        if(uri!=null)scope.launch { state.apply(context,uri) }
    }
    val active=state.family!=null
    Surface(shape=RoundedCornerShape(16.dp),color=AddisColors.surface,modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text("Amharic titles",style=AddisType.subtitle,color=AddisColors.textPrimary)
            Text("አዲስ ሪል",style=AddisScript.titleStyle("አዲስ ሪል",AddisType.display),color=AddisColors.textPrimary)
            Text(if(active)"Benaiah Bold · Abraham Fikadu" else "System font · Choose your Benaiah ZIP or TTF to use it on this device.",
                style=AddisType.description,color=AddisColors.textSecondary,
                modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
            state.error?.let { Text(it,style=AddisType.caption,color=AddisColors.current.error,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite}) }
            if(state.loading)LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
            else if(active)OutlinedButton(onClick={scope.launch{state.apply(context,remove=true)}},
                modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Use system font")}
            else Button(onClick={picker.launch(arrayOf("*/*"))},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),
                colors=ButtonDefaults.buttonColors(containerColor=OriginActionRed,contentColor=androidx.compose.ui.graphics.Color.White)){
                Text("Choose Benaiah file")
            }
        }
    }
}
