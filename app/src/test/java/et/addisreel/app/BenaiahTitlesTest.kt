package et.addisreel.app

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BenaiahTitlesTest {
    @Test fun preservesFallbackForUnsupportedNumerals(){
        assertTrue(BenaiahFile.covers("የመጨረሻው ቃል (The Last Word)"))
        assertTrue(BenaiahFile.covers("አብረን እናርጅ"))
        assertFalse(BenaiahFile.covers("ክፍል ፩"))
        assertFalse(BenaiahFile.covers("ሰላም \u2D80"))
    }
    @Test fun rejectsImpersonatedOrOversizedFonts(){
        for(n in listOf(0,12,192880,192881)){
            assertTrue(runCatching{BenaiahFile.read(ByteArray(n).inputStream())}.isFailure)
        }
        val stream=ByteArrayOutputStream()
        ZipOutputStream(stream).use {
            it.putNextEntry(ZipEntry("header.txt"))
            it.write(ByteArray(65537))
            it.closeEntry()
            it.putNextEntry(ZipEntry("Benaiah.ttf"))
            it.write(ByteArray(192880))
        }
        assertTrue(runCatching{BenaiahFile.read(stream.toByteArray().inputStream())}.isFailure)
    }
}
