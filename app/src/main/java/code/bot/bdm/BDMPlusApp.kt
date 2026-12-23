package code.bot.bdm

import android.app.Application
import code.bot.bdm.download.DownloadCoordinator
import com.google.android.material.color.DynamicColors

class BDMPlusApp : Application() {
    override fun onCreate() {
        super.onCreate()
        DynamicColors.applyToActivitiesIfAvailable(this)
        DownloadCoordinator.getInstance(this).startMonitoring()
    }
}
