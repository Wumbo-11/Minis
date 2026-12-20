package dev.wumbo.sdm.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import java.util.Calendar
import androidx.core.app.NotificationCompat
import dev.wumbo.sdm.R
import dev.wumbo.sdm.SdmApp
import dev.wumbo.sdm.capture.MediaExtractor
import dev.wumbo.sdm.data.DownloadState
import dev.wumbo.sdm.data.DownloadStore
import dev.wumbo.sdm.data.DownloadTask
import dev.wumbo.sdm.data.Formatters
import dev.wumbo.sdm.data.SdmPrefs
import dev.wumbo.sdm.engine.IdmEngine
import dev.wumbo.sdm.overlay.FloatingOverlayManager
import dev.wumbo.sdm.ui.MainActivity
import dev.wumbo.sdm.ui.theme.SystemThemeTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var overlayManager: FloatingOverlayManager
    private var tickerJob: Job? = null
    private var schedulerJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile
    private var lastStartId: Int = -1

    override fun onCreate() {
        super.onCreate()
        SystemThemeTracker.sync(resources.configuration)
        overlayManager = FloatingOverlayManager(this)
        startForegroundSafe(buildNotification(emptyList()))
        registerAutoReconnect()
        startSchedulerAndBatteryGuard()

        scope.launch {
            DownloadStore.overlayVisible.collect { visible ->
                if (visible) overlayManager.show() else overlayManager.hide()
            }
        }

        // Periodic notification update + race-free auto-stop when idle & overlay hidden
        tickerJob = scope.launch {
            combine(DownloadStore.tasks, DownloadStore.overlayVisible) { tasks, overlay ->
                tasks to overlay
            }.collect { (tasks, overlay) ->
                val running = tasks.filter {
                    it.state == DownloadState.RUNNING ||
                        it.state == DownloadState.CONNECTING ||
                        it.state == DownloadState.QUEUED
                }
                val nm = getSystemService(NotificationManager::class.java)
                nm.notify(NOTIF_ID, buildNotification(running))
                if (running.isEmpty() && !overlay) {
                    delay(1200)
                    val stillRunning = DownloadStore.tasks.value.any {
                        it.state == DownloadState.RUNNING ||
                            it.state == DownloadState.CONNECTING ||
                            it.state == DownloadState.QUEUED
                    }
                    if (!stillRunning && !DownloadStore.overlayVisible.value && lastStartId != -1) {
                        stopSelfResult(lastStartId)
                    }
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        SystemThemeTracker.sync(newConfig)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        pauseAll()
        stopSelfResult(startId)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        // Always satisfy startForegroundService() contract on every onStartCommand
        val activeNow = DownloadStore.tasks.value.filter {
            it.state == DownloadState.RUNNING ||
                it.state == DownloadState.CONNECTING ||
                it.state == DownloadState.QUEUED
        }
        startForegroundSafe(buildNotification(activeNow))

        when (intent?.action) {
            ACTION_ENQUEUE -> {
                val url = intent.getStringExtra(EXTRA_URL).orEmpty()
                val cookie = intent.getStringExtra(EXTRA_COOKIE).orEmpty()
                val referer = intent.getStringExtra(EXTRA_REFERER).orEmpty()
                val ua = intent.getStringExtra(EXTRA_UA).orEmpty()
                val customName = intent.getStringExtra(EXTRA_FILENAME).orEmpty().trim()
                val showFloating = intent.getBooleanExtra(EXTRA_SHOW_FLOATING, true)
                if (url.isNotBlank()) {
                    val guessedName = customName.ifBlank {
                        Uri.parse(url).lastPathSegment?.takeIf { it.isNotBlank() } ?: "download"
                    }
                    val task = DownloadStore.createTask(url, guessedName, cookie, referer, ua)
                    if (showFloating) {
                        DownloadStore.showOverlay(task.id, minimized = false)
                    }
                    startOrQueue(task.id)
                }
            }
            ACTION_EXTRACT_AND_ENQUEUE -> {
                val pageUrl = intent.getStringExtra(EXTRA_URL).orEmpty()
                DownloadStore.showOverlay(null, minimized = false)
                if (pageUrl.isNotBlank()) {
                    scope.launch(Dispatchers.IO) {
                        val resolved = MediaExtractor.resolveToRadar(pageUrl)
                        if (resolved.size == 1) {
                            val item = resolved.first()
                            launch(Dispatchers.Main.immediate) {
                                val name = Uri.parse(item.url).lastPathSegment?.takeIf { it.isNotBlank() } ?: item.title
                                val task = DownloadStore.createTask(item.url, name, item.cookie, item.referer, item.userAgent)
                                DownloadStore.showOverlay(task.id, minimized = false)
                                startOrQueue(task.id)
                            }
                        }
                    }
                }
            }
            ACTION_PAUSE -> {
                val id = intent.getLongExtra(EXTRA_TASK_ID, -1L)
                if (id != -1L) {
                    IdmEngine.pause(id)
                    pumpQueue()
                }
            }
            ACTION_RESUME -> {
                val id = intent.getLongExtra(EXTRA_TASK_ID, -1L)
                if (id != -1L) {
                    startOrQueue(id, forceImmediate = true)
                }
            }
            ACTION_CANCEL -> {
                val id = intent.getLongExtra(EXTRA_TASK_ID, -1L)
                if (id != -1L) {
                    IdmEngine.cancelAndDiscard(this, id)
                    pumpQueue()
                }
            }
            ACTION_SHOW_OVERLAY -> {
                val id = intent.getLongExtra(EXTRA_TASK_ID, -1L).takeIf { it != -1L }
                DownloadStore.showOverlay(id, minimized = false)
            }
            ACTION_UPDATE_COOKIE -> {
                val id = intent.getLongExtra(EXTRA_TASK_ID, -1L)
                val cookie = intent.getStringExtra(EXTRA_COOKIE).orEmpty()
                val ua = intent.getStringExtra(EXTRA_UA).orEmpty()
                if (id != -1L) {
                    DownloadStore.updateTask(id) {
                        it.copy(cookie = cookie, userAgent = ua, needsCookie = false, error = "")
                    }
                    IdmEngine.start(this, id) { done -> notifyCompleted(done) }
                }
            }
        }
        return START_STICKY
    }

    private fun startForegroundSafe(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun buildNotification(running: List<DownloadTask>): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val showOverlayIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DownloadService::class.java).setAction(ACTION_SHOW_OVERLAY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val title = when {
            running.isEmpty() -> "Minis Ready"
            running.size == 1 -> running.first().fileName
            else -> "${running.size} active downloads"
        }
        val text = if (running.isEmpty()) {
            "Tap to open Minis"
        } else {
            val totalSpeed = running.sumOf { it.speedBytesPerSec }
            val first = running.first()
            val pct = (first.progressFraction * 100f).toInt()
            "${Formatters.formatSpeedExact(totalSpeed)} • $pct%"
        }

        return NotificationCompat.Builder(this, SdmApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_sdm_tile)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(running.isNotEmpty())
            .addAction(R.drawable.ic_sdm_tile, "Show Floating", showOverlayIntent)
            .build()
    }

    private fun notifyCompleted(task: DownloadTask) {
        val nm = getSystemService(NotificationManager::class.java)
        val openIntent = PendingIntent.getActivity(
            this,
            task.id.toInt(),
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, SdmApp.CHANNEL_COMPLETED)
            .setSmallIcon(R.drawable.ic_sdm_tile)
            .setContentTitle("Download Completed")
            .setContentText("${task.fileName} (${Formatters.formatBytesExact(task.totalBytes)})")
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        nm.notify(task.id.toInt(), n)
    }

    private fun isInsideScheduleWindow(): Boolean {
        val s = SdmPrefs.settings.value
        if (!s.scheduleEnabled) return true
        val curHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val start = s.scheduleStartHour.coerceIn(0, 23)
        val end = (start + 6) % 24
        return if (start < end) curHour in start until end else (curHour >= start || curHour < end)
    }

    private fun isLowBatteryNotCharging(): Boolean {
        if (!SdmPrefs.settings.value.pauseOnLowBattery) return false
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        if (charging || level < 0) return false
        val pct = (level * 100) / scale
        return pct <= 15
    }

    private fun startSchedulerAndBatteryGuard() {
        schedulerJob = scope.launch {
            while (true) {
                delay(45_000L)
                if (isLowBatteryNotCharging()) {
                    val running = DownloadStore.tasks.value.filter {
                        it.state == DownloadState.RUNNING || it.state == DownloadState.CONNECTING
                    }
                    for (t in running) {
                        IdmEngine.pause(t.id)
                        DownloadStore.updateTask(t.id) { it.copy(error = "Paused: Low battery (<15%)") }
                    }
                } else if (isInsideScheduleWindow()) {
                    pumpQueue()
                }
            }
        }
    }

    private fun startOrQueue(taskId: Long, forceImmediate: Boolean = false) {
        if (!forceImmediate && (!isInsideScheduleWindow() || isLowBatteryNotCharging())) {
            val msg = if (isLowBatteryNotCharging()) "Queued: Low battery (<15%)" else {
                val h = SdmPrefs.settings.value.scheduleStartHour
                "Scheduled for %02d:00".format(h)
            }
            DownloadStore.updateTask(taskId) { it.copy(state = DownloadState.QUEUED, error = msg) }
            return
        }
        val cap = SdmPrefs.settings.value.maxConcurrent
        val activeCount = DownloadStore.tasks.value.count {
            it.state == DownloadState.RUNNING || it.state == DownloadState.CONNECTING
        }
        // cap == 0 means Unlimited: all downloads run in parallel immediately!
        if (forceImmediate || cap <= 0 || activeCount < cap) {
            IdmEngine.start(this, taskId) { done ->
                notifyCompleted(done)
                pumpQueue()
            }
        } else {
            DownloadStore.updateTask(taskId) { it.copy(state = DownloadState.QUEUED, error = "") }
        }
    }

    private fun pumpQueue() {
        if (!isInsideScheduleWindow() || isLowBatteryNotCharging()) return
        val cap = SdmPrefs.settings.value.maxConcurrent
        val tasks = DownloadStore.tasks.value
        val activeCount = tasks.count {
            it.state == DownloadState.RUNNING || it.state == DownloadState.CONNECTING
        }
        val slots = if (cap <= 0) Int.MAX_VALUE else (cap - activeCount).coerceAtLeast(0)
        if (slots <= 0) return
        val queued = tasks.filter { it.state == DownloadState.QUEUED }.take(slots)
        for (t in queued) {
            IdmEngine.start(this, t.id) { done ->
                notifyCompleted(done)
                pumpQueue()
            }
        }
    }

    private fun registerAutoReconnect() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scope.launch {
                    val recoverable = DownloadStore.tasks.value.filter {
                        it.state == DownloadState.FAILED && !it.needsCookie
                    }
                    for (t in recoverable) {
                        startOrQueue(t.id)
                    }
                    pumpQueue()
                }
            }
        }
        runCatching {
            cm.registerNetworkCallback(NetworkRequest.Builder().build(), cb)
            networkCallback = cb
        }
    }

    override fun onDestroy() {
        networkCallback?.let { cb ->
            runCatching { (getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        overlayManager.hide()
        schedulerJob?.cancel()
        tickerJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIF_ID = 1001
        const val ACTION_ENQUEUE = "dev.wumbo.sdm.ENQUEUE"
        const val ACTION_PAUSE = "dev.wumbo.sdm.PAUSE"
        const val ACTION_RESUME = "dev.wumbo.sdm.RESUME"
        const val ACTION_CANCEL = "dev.wumbo.sdm.CANCEL"
        const val ACTION_SHOW_OVERLAY = "dev.wumbo.sdm.SHOW_OVERLAY"
        const val ACTION_UPDATE_COOKIE = "dev.wumbo.sdm.UPDATE_COOKIE"
        const val ACTION_EXTRACT_AND_ENQUEUE = "dev.wumbo.sdm.EXTRACT_AND_ENQUEUE"

        const val EXTRA_URL = "url"
        const val EXTRA_COOKIE = "cookie"
        const val EXTRA_REFERER = "referer"
        const val EXTRA_UA = "ua"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_SHOW_FLOATING = "show_floating"
        const val EXTRA_FILENAME = "filename"

        fun enqueue(
            ctx: Context,
            url: String,
            cookie: String = "",
            referer: String = "",
            ua: String = "",
            showFloating: Boolean = true,
            fileName: String = ""
        ) {
            val i = Intent(ctx, DownloadService::class.java).apply {
                action = ACTION_ENQUEUE
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_COOKIE, cookie)
                putExtra(EXTRA_REFERER, referer)
                putExtra(EXTRA_UA, ua)
                putExtra(EXTRA_SHOW_FLOATING, showFloating)
                if (fileName.isNotBlank()) putExtra(EXTRA_FILENAME, fileName)
            }
            startServiceCompat(ctx, i)
        }

        fun pause(ctx: Context, taskId: Long) {
            IdmEngine.pause(taskId)
        }

        fun resume(ctx: Context, taskId: Long) {
            startServiceCompat(ctx, Intent(ctx, DownloadService::class.java).apply {
                action = ACTION_RESUME
                putExtra(EXTRA_TASK_ID, taskId)
            })
        }

        fun cancel(ctx: Context, taskId: Long) {
            IdmEngine.cancelAndDiscard(ctx, taskId)
        }

        fun pauseAll() {
            val active = DownloadStore.tasks.value.filter {
                it.state == DownloadState.RUNNING || it.state == DownloadState.CONNECTING || it.state == DownloadState.QUEUED
            }
            for (t in active) IdmEngine.pause(t.id)
        }

        fun resumeAll(ctx: Context) {
            val paused = DownloadStore.tasks.value.filter { it.state == DownloadState.PAUSED }
            for (t in paused) resume(ctx, t.id)
        }

        fun retryFailed(ctx: Context) {
            val failed = DownloadStore.tasks.value.filter { it.state == DownloadState.FAILED }
            for (t in failed) resume(ctx, t.id)
        }

        fun refreshUrlAndResume(ctx: Context, taskId: Long, newUrl: String) {
            IdmEngine.refreshDownloadUrl(ctx, taskId, newUrl)
            resume(ctx, taskId)
        }

        fun showOverlay(ctx: Context, taskId: Long? = null) {
            startServiceCompat(ctx, Intent(ctx, DownloadService::class.java).apply {
                action = ACTION_SHOW_OVERLAY
                if (taskId != null) putExtra(EXTRA_TASK_ID, taskId)
            })
        }

        fun extractAndMaybeEnqueue(ctx: Context, pageUrl: String) {
            startServiceCompat(ctx, Intent(ctx, DownloadService::class.java).apply {
                action = ACTION_EXTRACT_AND_ENQUEUE
                putExtra(EXTRA_URL, pageUrl)
            })
        }

        fun updateCookieAndRetry(ctx: Context, taskId: Long, cookie: String, ua: String) {
            startServiceCompat(ctx, Intent(ctx, DownloadService::class.java).apply {
                action = ACTION_UPDATE_COOKIE
                putExtra(EXTRA_TASK_ID, taskId)
                putExtra(EXTRA_COOKIE, cookie)
                putExtra(EXTRA_UA, ua)
            })
        }

        private fun startServiceCompat(ctx: Context, intent: Intent) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { ctx.startForegroundService(intent) }
                    .onFailure { runCatching { ctx.startService(intent) } }
            } else {
                runCatching { ctx.startService(intent) }
            }
        }
    }
}
