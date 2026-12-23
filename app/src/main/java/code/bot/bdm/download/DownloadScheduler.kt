package code.bot.bdm.download

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import code.bot.bdm.core.download.QueueSettings
object DownloadScheduler {
    const val JOB_ID_ACTIVE_TRANSFER = 41001
    const val JOB_ID_DEFERRED_SCHEDULE = 41002
    private const val TAG = "DownloadScheduler"

    fun startDownloads(
        context: Context,
        settings: QueueSettings,
        estimatedDownloadBytes: Long? = null,
        fromBackground: Boolean = false,
    ) {
        val appContext = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            scheduleUserInitiatedJob(appContext, settings, estimatedDownloadBytes, fromBackground)
        } else {
            startLegacyForegroundService(appContext, fromBackground)
        }
    }

    fun scheduleDeferredRun(
        context: Context,
        runAtEpochMs: Long,
        settings: QueueSettings,
    ) {
        val appContext = context.applicationContext
        val delayMs = (runAtEpochMs - System.currentTimeMillis()).coerceAtLeast(1_000L)
        val networkType = if (settings.wifiOnly) {
            JobInfo.NETWORK_TYPE_UNMETERED
        } else {
            JobInfo.NETWORK_TYPE_ANY
        }

        val jobInfo = JobInfo.Builder(
            JOB_ID_DEFERRED_SCHEDULE,
            ComponentName(appContext, UserInitiatedDownloadJobService::class.java),
        )
            .setRequiredNetworkType(networkType)
            .setMinimumLatency(delayMs)
            .setPersisted(true)
            .build()

        val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        val result = scheduler.schedule(jobInfo)
        if (result != JobScheduler.RESULT_SUCCESS) {
            
        }
    }


//    fun cancelScheduledJobs(context: Context) {
//        val scheduler = context.applicationContext
//            .getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
//        scheduler.cancel(JOB_ID_ACTIVE_TRANSFER)
//        scheduler.cancel(JOB_ID_DEFERRED_SCHEDULE)
//    }

    private fun scheduleUserInitiatedJob(
        context: Context,
        settings: QueueSettings,
        estimatedDownloadBytes: Long?,
        fromBackground: Boolean,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return

        val networkType = if (settings.wifiOnly) {
            JobInfo.NETWORK_TYPE_UNMETERED
        } else {
            JobInfo.NETWORK_TYPE_ANY
        }

        val builder = JobInfo.Builder(
            JOB_ID_ACTIVE_TRANSFER,
            ComponentName(context, UserInitiatedDownloadJobService::class.java),
        )
            .setRequiredNetworkType(networkType)

        if (!fromBackground) {
            builder.setUserInitiated(true)
        } else {
            builder.setPersisted(true)
        }

        if (estimatedDownloadBytes != null && estimatedDownloadBytes > 0L) {
            builder.setEstimatedNetworkBytes(estimatedDownloadBytes, JobInfo.NETWORK_BYTES_UNKNOWN.toLong())
        }

        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        val result = try {
            scheduler.schedule(builder.build())
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Unable to schedule download job: ${e.message}")
            JobScheduler.RESULT_FAILURE
        }
        if (result != JobScheduler.RESULT_SUCCESS) {
            Log.w(TAG, "Download job scheduling returned failure")
        }
    }

    private fun startLegacyForegroundService(context: Context, fromBackground: Boolean) {
        try {
            val intent = LegacyDownloadForegroundService.createStartIntent(context)
            ContextCompat.startForegroundService(context, intent)
        } catch (e: RuntimeException) {
            if (fromBackground) {
                Log.w(TAG, "Foreground service start blocked from background, deferring via JobScheduler")
                scheduleDeferredRun(context, System.currentTimeMillis() + 5_000L, QueueSettings())
            } else {
                Log.e(TAG, "Failed to start legacy download foreground service", e)
            }
        }
    }
}

