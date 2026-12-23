package code.bot.bdm.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import code.bot.bdm.MainActivity
import code.bot.bdm.R
import code.bot.bdm.core.download.DownloadStatus
import code.bot.bdm.core.download.QueuedDownload

class DownloadNotificationHelper(private val context: Context) {

    fun ensureChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.download_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.download_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun buildSummaryNotification(fileName: String? = null, progressPercent: Int? = null): Notification {
        val contentText = when {
            fileName == null -> context.getString(R.string.download_service_idle_text)
            progressPercent != null -> context.getString(
                R.string.download_notification_progress_percent,
                fileName,
                progressPercent,
            )
            else -> context.getString(R.string.download_notification_progress_indeterminate, fileName)
        }

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ziplane_logo)
            .setContentTitle(context.getString(R.string.download_notification_active_title))
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(mainActivityIntent())
            .apply {
                if (progressPercent != null) {
                    setProgress(100, progressPercent, false)
                } else {
                    setProgress(100, 0, true)
                }
            }
            .build()
    }

    fun buildItemNotification(item: QueuedDownload): Notification {
        val hasTotal = item.totalBytes > 0L
        val percent = if (hasTotal) {
            ((item.downloadedBytes * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
        } else {
            null
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentIntent(mainActivityIntent())
            .setOnlyAlertOnce(true)

        when (item.status) {
            DownloadStatus.RUNNING -> {
                builder
                    .setSmallIcon(R.drawable.ic_ziplane_logo)
                    .setContentTitle(context.getString(R.string.download_notification_active_title))
                    .setContentText(
                        if (percent != null) {
                            context.getString(R.string.download_notification_progress_percent, item.fileName, percent)
                        } else {
                            context.getString(R.string.download_notification_progress_indeterminate, item.fileName)
                        }
                    )
                    .setOngoing(true)
                    .setProgress(100, percent ?: 0, percent == null)
                    .addAction(
                        android.R.drawable.ic_media_pause,
                        context.getString(R.string.download_notification_action_pause),
                        actionPendingIntent(ACTION_PAUSE, item.id),
                    )
                    .addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        context.getString(R.string.download_notification_action_cancel),
                        actionPendingIntent(ACTION_CANCEL, item.id),
                    )
            }
            DownloadStatus.COMPLETED -> {
                builder
                    .setSmallIcon(R.drawable.ic_ziplane_logo)
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText(context.getString(R.string.download_notification_completed, item.fileName))
                    .setProgress(0, 0, false)
                    .setOngoing(false)
                    .setAutoCancel(true)
            }
            DownloadStatus.FAILED -> {
                builder
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText(context.getString(R.string.download_notification_failed, item.fileName))
                    .setProgress(0, 0, false)
                    .setOngoing(false)
                    .setAutoCancel(true)
            }
            DownloadStatus.PAUSED -> {
                builder
                    .setSmallIcon(R.drawable.ic_ziplane_logo)
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText(context.getString(R.string.download_notification_paused, item.fileName))
                    .setProgress(100, percent ?: 0, false)
                    .setOngoing(true)
                    .setAutoCancel(false)
                    .addAction(
                        android.R.drawable.ic_media_play,
                        context.getString(R.string.download_notification_action_resume),
                        actionPendingIntent(ACTION_RESUME, item.id),
                    )
                    .addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        context.getString(R.string.download_notification_action_cancel),
                        actionPendingIntent(ACTION_CANCEL, item.id),
                    )
            }
            DownloadStatus.WAITING_NETWORK -> {
                builder
                    .setSmallIcon(android.R.drawable.stat_notify_sync)
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText(context.getString(R.string.download_notification_waiting_network, item.fileName))
                    .setProgress(0, 0, false)
                    .setOngoing(false)
                    .setAutoCancel(true)
            }
            DownloadStatus.QUEUED, DownloadStatus.SCHEDULED, DownloadStatus.CANCELLED -> {
                builder
                    .setSmallIcon(R.drawable.ic_ziplane_logo)
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText(item.fileName)
                    .setProgress(0, 0, false)
                    .setOngoing(false)
                    .setAutoCancel(true)
            }
        }

        return builder.build()
    }

    fun notifyItem(item: QueuedDownload) {
        if (!canPostNotifications()) return
        ensureChannel()
        val manager = NotificationManagerCompat.from(context)
        try {
            if (item.status == DownloadStatus.CANCELLED) {
                manager.cancel(notificationIdFor(item.id))
            } else {
                manager.notify(notificationIdFor(item.id), buildItemNotification(item))
            }
        } catch (s: SecurityException) {
           //
        }
    }

    fun cancelItemNotification(downloadId: String) {
        NotificationManagerCompat.from(context).cancel(notificationIdFor(downloadId))
    }

    fun cancelSummaryNotification() {
        NotificationManagerCompat.from(context).cancel(SUMMARY_NOTIFICATION_ID)
    }

    fun canPostNotifications(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
    }

    fun notificationIdFor(downloadId: String): Int {
        return ITEM_NOTIFICATION_BASE_ID + (downloadId.hashCode() and 0x7FFF)
    }

    private fun actionPendingIntent(action: String, downloadId: String): PendingIntent {
        val intent = Intent(context, DownloadActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_DOWNLOAD_ID, downloadId)
        }
        val requestCode = (action + downloadId).hashCode()
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun mainActivityIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_ID = "bdm_downloads"
        const val SUMMARY_NOTIFICATION_ID = 1001
        private const val ITEM_NOTIFICATION_BASE_ID = 2000

        const val ACTION_PAUSE = "code.bot.bdm.action.PAUSE_DOWNLOAD"
        const val ACTION_RESUME = "code.bot.bdm.action.RESUME_DOWNLOAD"
        const val ACTION_CANCEL = "code.bot.bdm.action.CANCEL_DOWNLOAD"
        const val EXTRA_DOWNLOAD_ID = "extra_download_id"
    }
}

