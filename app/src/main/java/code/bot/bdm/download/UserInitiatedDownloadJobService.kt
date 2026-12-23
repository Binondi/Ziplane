package code.bot.bdm.download

import android.app.job.JobParameters
import android.app.job.JobService
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class UserInitiatedDownloadJobService : JobService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        val notificationHelper = DownloadNotificationHelper(this)
        notificationHelper.ensureChannel()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            setNotification(
                params,
                DownloadNotificationHelper.SUMMARY_NOTIFICATION_ID,
                notificationHelper.buildSummaryNotification(),
                JOB_END_NOTIFICATION_POLICY_DETACH,
            )
        }

        val coordinator = DownloadCoordinator.getInstance(this)
        coordinator.setOnIdleCallback {
            coordinator.setOnIdleCallback(null)
            jobFinished(params, false)
        }

        scope.launch {
            coordinator.processQueueFromWorker()
            if (!coordinator.hasActiveDownloads()) {
                coordinator.setOnIdleCallback(null)
                jobFinished(params, false)
            }
        }

        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        val coordinator = DownloadCoordinator.getInstance(this)
        coordinator.setOnIdleCallback(null)
        scope.launch {
            coordinator.stopAllActiveForSystemConstraint()
        }
        return true
    }

    override fun onDestroy() {
        DownloadCoordinator.getInstance(this).setOnIdleCallback(null)
        scope.cancel()
        super.onDestroy()
    }
}

