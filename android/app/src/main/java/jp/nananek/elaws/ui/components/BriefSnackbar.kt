package jp.nananek.elaws.ui.components

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Material3 の Short は 4 秒で、操作の確認には長すぎる。1.6 秒で自動的に
 * 消えるスナックバーを表示する。
 */
suspend fun SnackbarHostState.showBrief(
    message: String,
    durationMillis: Long = 1600L,
) {
    coroutineScope {
        val dismissJob = launch {
            delay(durationMillis)
            currentSnackbarData?.dismiss()
        }
        showSnackbar(message, duration = SnackbarDuration.Indefinite)
        dismissJob.cancel()
    }
}
