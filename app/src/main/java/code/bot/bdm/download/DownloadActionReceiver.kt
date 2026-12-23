package code.bot.bdm.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
class DownloadActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val downloadId = intent.getStringExtra(DownloadNotificationHelper.EXTRA_DOWNLOAD_ID) ?: return
        val action = intent.action ?: return
        val pendingResult = goAsync()
        val coordinator = DownloadCoordinator.getInstance(context)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    DownloadNotificationHelper.ACTION_PAUSE -> coordinator.pauseDownload(downloadId)
                    DownloadNotificationHelper.ACTION_RESUME -> coordinator.resumeDownload(downloadId)
                    DownloadNotificationHelper.ACTION_CANCEL -> coordinator.cancelDownload(downloadId)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

