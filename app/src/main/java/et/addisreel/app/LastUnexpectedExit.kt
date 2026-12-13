package et.addisreel.app

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.os.Build
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Read only our own system exit summary on demand. No trace, user data or network requests. */
@Composable internal fun LastUnexpectedExit() {
    if (Build.VERSION.SDK_INT < 30) return
    val app = LocalContext.current.applicationContext
    val result by produceState<String?>(null,app) {
        value = withContext(Dispatchers.IO) {
            try {
                val manager = app.getSystemService(ActivityManager::class.java)
                val exit = manager?.getHistoricalProcessExitReasons(app.packageName,0,24)?.firstOrNull {
                    it.processName == app.packageName && it.reason in setOf(
                        ApplicationExitInfo.REASON_LOW_MEMORY,ApplicationExitInfo.REASON_CRASH,
                        ApplicationExitInfo.REASON_CRASH_NATIVE,ApplicationExitInfo.REASON_ANR)
                } ?: return@withContext null
                val reason = when(exit.reason) {
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "Low memory"
                    ApplicationExitInfo.REASON_ANR -> "App stopped responding"
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
                    else -> "App crash"
                }
                reason+" · "+DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(Date(exit.timestamp))
            } catch (_: RuntimeException) { null }
        }
    }
    result?.let {
        Text("Last unexpected exit recorded by Android",style=AddisType.caption,color=AddisColors.textMuted)
        Text(it,style=AddisType.description,color=AddisColors.textSecondary)
    }
}
