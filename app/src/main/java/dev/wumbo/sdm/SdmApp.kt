package dev.wumbo.sdm

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.res.Configuration
import android.os.Build
import dev.wumbo.sdm.data.DownloadStore
import dev.wumbo.sdm.data.SdmPrefs
import dev.wumbo.sdm.ui.theme.SystemThemeTracker

class SdmApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SdmPrefs.init(this)
        DownloadStore.init(this)
        SystemThemeTracker.sync(resources.configuration)
        createNotificationChannels()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        SystemThemeTracker.sync(newConfig)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val downloadChannel = NotificationChannel(
                CHANNEL_DOWNLOADS,
                "Active Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows Minis background download progress & quick controls"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            val doneChannel = NotificationChannel(
                CHANNEL_COMPLETED,
                "Completed Downloads",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications when downloads finish"
            }
            nm.createNotificationChannel(downloadChannel)
            nm.createNotificationChannel(doneChannel)
        }
    }

    companion object {
        const val CHANNEL_DOWNLOADS = "sdm_downloads"
        const val CHANNEL_COMPLETED = "sdm_completed"
    }
}
