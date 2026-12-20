package dev.wumbo.sdm.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import dev.wumbo.sdm.capture.SdmAccessibilityService
import dev.wumbo.sdm.service.DownloadService
import dev.wumbo.sdm.ui.components.SdmFloatingCard
import dev.wumbo.sdm.ui.theme.SdmTheme
import dev.wumbo.sdm.ui.theme.SystemThemeTracker

class MainActivity : ComponentActivity() {
    private var launchedOverlayOnCreate = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SystemThemeTracker.sync(resources.configuration)

        val hasOverlay = Settings.canDrawOverlays(this) || SdmAccessibilityService.isRunning
        val needsNotifPromptOnce = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !getSharedPreferences("sdm_prefs", Context.MODE_PRIVATE).getBoolean("asked_notif_v1", false)

        if (hasOverlay && !needsNotifPromptOnce) {
            launchedOverlayOnCreate = true
            DownloadService.showOverlay(this)
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
            return
        }

        setContent {
            SdmTheme {
                val permLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    if (Settings.canDrawOverlays(this@MainActivity) || SdmAccessibilityService.isRunning) {
                        launchedOverlayOnCreate = true
                        DownloadService.showOverlay(this@MainActivity)
                        finish()
                        @Suppress("DEPRECATION")
                        overridePendingTransition(0, 0)
                    }
                }

                LaunchedEffect(Unit) {
                    val needed = mutableListOf<String>()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        getSharedPreferences("sdm_prefs", Context.MODE_PRIVATE)
                            .edit().putBoolean("asked_notif_v1", true).apply()
                        needed += Manifest.permission.POST_NOTIFICATIONS
                    }
                    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                        ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                    ) {
                        needed += Manifest.permission.WRITE_EXTERNAL_STORAGE
                    }
                    if (needed.isNotEmpty()) permLauncher.launch(needed.toTypedArray())
                }

                if (hasOverlay) {
                    Box(modifier = Modifier.fillMaxSize())
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.28f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { finish() },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { /* consume clicks inside card */ }
                        ) {
                            SdmFloatingCard(
                                showOverlayControls = false
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        SystemThemeTracker.sync(resources.configuration)
        if (!launchedOverlayOnCreate && (Settings.canDrawOverlays(this) || SdmAccessibilityService.isRunning)) {
            val waitingNotif = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                !getSharedPreferences("sdm_prefs", Context.MODE_PRIVATE).getBoolean("asked_notif_v1", false)
            if (!waitingNotif) {
                launchedOverlayOnCreate = true
                DownloadService.showOverlay(this)
                finish()
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        SystemThemeTracker.sync(newConfig)
    }
}
