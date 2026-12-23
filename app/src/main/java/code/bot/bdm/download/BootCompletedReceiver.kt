package code.bot.bdm.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        val coordinator = DownloadCoordinator.getInstance(context)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                coordinator.recoverPendingDownloads(fromBackground = true)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

