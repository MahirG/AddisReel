package et.addisreel.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CinemaCommentSheetHeightTest {
    @Test fun halfHeightAcrossPortraitLandscapeAndKeyboard() {
        for (height in listOf(0f, 80f, 160f, 240f, 360f, 640f, 800f, 1200f)) {
            val sheet = cinemaCommentSheetHeight(height)
            assertEquals(height / 2f, sheet, 0.001f)
            assertTrue(sheet <= height / 2f)
        }
    }

    @Test fun invalidNegativeHeightClampsToZero() {
        assertEquals(0f, cinemaCommentSheetHeight(-10f), 0.001f)
    }
}
