package code.bot.bdm.download

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class LegacyDownloadForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notificationHelper = DownloadNotificationHelper(this)
        notificationHelper.ensureChannel()
        val notification = notificationHelper.buildSummaryNotification()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                DownloadNotificationHelper.SUMMARY_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(
                DownloadNotificationHelper.SUMMARY_NOTIFICATION_ID,
                notification,
            )
        }

        val coordinator = DownloadCoordinator.getInstance(this)
        coordinator.setOnIdleCallback {
            coordinator.setOnIdleCallback(null)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }

        scope.launch {
            coordinator.processQueueFromWorker()
            if (!coordinator.hasActiveDownloads()) {
                coordinator.setOnIdleCallback(null)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        DownloadCoordinator.getInstance(this).setOnIdleCallback(null)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun createStartIntent(context: Context): Intent =
            Intent(context, LegacyDownloadForegroundService::class.java)
    }
}

