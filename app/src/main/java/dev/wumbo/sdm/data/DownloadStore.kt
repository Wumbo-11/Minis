package dev.wumbo.sdm.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

object DownloadStore {
    private lateinit var appCtx: Context
    private val nextId = AtomicLong(System.currentTimeMillis())

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    private val _overlayVisible = MutableStateFlow(false)
    val overlayVisible: StateFlow<Boolean> = _overlayVisible.asStateFlow()

    private val _overlayMinimized = MutableStateFlow(false)
    val overlayMinimized: StateFlow<Boolean> = _overlayMinimized.asStateFlow()

    private val _selectedOverlayTaskId = MutableStateFlow<Long?>(null)
    val selectedOverlayTaskId: StateFlow<Long?> = _selectedOverlayTaskId.asStateFlow()

    private val _selectedTabIndex = MutableStateFlow(1)
    val selectedTabIndex: StateFlow<Int> = _selectedTabIndex.asStateFlow()

    fun selectTab(index: Int) {
        _selectedTabIndex.value = index.coerceIn(0, 3)
    }

    // High-frequency live telemetry read at 60-120fps by UI without touching disk
    class LiveTelemetry(
        @Volatile var downloadedBytes: Long = 0L,
        @Volatile var totalBytes: Long = -1L,
        @Volatile var speedBytesPerSec: Double = 0.0,
        @Volatile var etaSeconds: Long = -1L,
        @Volatile var activeConnections: Int = 0,
        @Volatile var segments: List<SegmentSnapshot> = emptyList()
    )

    private val liveMap = ConcurrentHashMap<Long, LiveTelemetry>()

    fun telemetry(id: Long): LiveTelemetry? = liveMap[id]

    fun updateTelemetry(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Double,
        etaSeconds: Long,
        activeConnections: Int,
        segments: List<SegmentSnapshot>
    ) {
        val t = liveMap.getOrPut(id) { LiveTelemetry() }
        t.downloadedBytes = downloadedBytes
        t.totalBytes = totalBytes
        t.speedBytesPerSec = speedBytesPerSec
        t.etaSeconds = etaSeconds
        t.activeConnections = activeConnections
        t.segments = segments
    }

    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "minis-store-io").apply { isDaemon = true }
    }
    private val saveQueued = AtomicBoolean(false)

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        ioExecutor.execute { loadFromDisk() }
    }

    fun showOverlay(taskId: Long? = null, minimized: Boolean = false) {
        if (taskId != null) {
            _selectedOverlayTaskId.value = taskId
            _selectedTabIndex.value = 1
        }
        _overlayMinimized.value = minimized
        _overlayVisible.value = true
    }

    fun hideOverlay() {
        _overlayVisible.value = false
    }

    fun setOverlayMinimized(minimized: Boolean) {
        _overlayMinimized.value = minimized
    }

    fun selectOverlayTask(id: Long) {
        _selectedOverlayTaskId.value = id
    }

    fun createTask(
        url: String,
        fileName: String,
        cookie: String = "",
        referer: String = "",
        userAgent: String = ""
    ): DownloadTask {
        val id = nextId.incrementAndGet()
        val task = DownloadTask(
            id = id,
            url = url,
            fileName = fileName,
            cookie = cookie,
            referer = referer,
            userAgent = userAgent,
            state = DownloadState.QUEUED
        )
        _tasks.update { listOf(task) + it }
        saveToDisk()
        return task
    }

    fun updateTask(id: Long, persist: Boolean = true, transform: (DownloadTask) -> DownloadTask) {
        _tasks.update { list ->
            list.map { if (it.id == id) transform(it) else it }
        }
        if (persist) saveToDisk()
    }

    fun getTask(id: Long): DownloadTask? = _tasks.value.firstOrNull { it.id == id }

    fun removeTask(id: Long) {
        liveMap.remove(id)
        _tasks.update { it.filterNot { t -> t.id == id } }
        saveToDisk()
    }

    private fun storeFile(): File = File(appCtx.filesDir, "downloads.json")

    private fun saveToDisk() {
        if (!::appCtx.isInitialized) return
        if (!saveQueued.compareAndSet(false, true)) return
        ioExecutor.execute {
            saveQueued.set(false)
            writeTasksToDisk(_tasks.value)
        }
    }

    @Synchronized
    private fun writeTasksToDisk(snapshot: List<DownloadTask>) {
        if (!::appCtx.isInitialized) return
        runCatching {
            val arr = JSONArray()
            for (t in snapshot) {
                val persistedState = if (
                    t.state == DownloadState.RUNNING ||
                    t.state == DownloadState.CONNECTING ||
                    t.state == DownloadState.QUEUED
                ) {
                    DownloadState.PAUSED
                } else {
                    t.state
                }
                arr.put(
                    JSONObject()
                        .put("id", t.id)
                        .put("url", t.url)
                        .put("finalUrl", t.finalUrl)
                        .put("fileName", t.fileName)
                        .put("mimeType", t.mimeType)
                        .put("savedUri", t.savedUri)
                        .put("totalBytes", t.totalBytes)
                        .put("downloadedBytes", t.downloadedBytes)
                        .put("supportsRange", t.supportsRange)
                        .put("state", persistedState.name)
                        .put("error", t.error)
                        .put("needsCookie", t.needsCookie)
                        .put("cookie", t.cookie)
                        .put("referer", t.referer)
                        .put("userAgent", t.userAgent)
                        .put("createdAt", t.createdAt)
                        .put("completedAt", t.completedAt)
                )
            }
            val tmp = File(appCtx.filesDir, "downloads.json.tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(storeFile())
        }
    }

    private fun loadFromDisk() {
        val f = storeFile()
        if (!f.exists()) return
        runCatching {
            val arr = JSONArray(f.readText())
            val list = mutableListOf<DownloadTask>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val rawState = runCatching {
                    DownloadState.valueOf(o.getString("state"))
                }.getOrDefault(DownloadState.PAUSED)
                val state = if (
                    rawState == DownloadState.RUNNING ||
                    rawState == DownloadState.CONNECTING ||
                    rawState == DownloadState.QUEUED
                ) {
                    DownloadState.PAUSED
                } else {
                    rawState
                }
                list += DownloadTask(
                    id = o.getLong("id"),
                    url = o.getString("url"),
                    finalUrl = o.optString("finalUrl", o.getString("url")),
                    fileName = o.getString("fileName"),
                    mimeType = o.optString("mimeType", "application/octet-stream"),
                    savedUri = o.optString("savedUri", ""),
                    totalBytes = o.optLong("totalBytes", -1L),
                    downloadedBytes = o.optLong("downloadedBytes", 0L),
                    supportsRange = o.optBoolean("supportsRange", false),
                    state = state,
                    error = o.optString("error", ""),
                    needsCookie = o.optBoolean("needsCookie", false),
                    cookie = o.optString("cookie", ""),
                    referer = o.optString("referer", ""),
                    userAgent = o.optString("userAgent", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    completedAt = o.optLong("completedAt", 0L)
                )
            }
            _tasks.update { current ->
                if (current.isEmpty()) {
                    list
                } else {
                    val existingIds = current.mapTo(HashSet()) { it.id }
                    current + list.filterNot { it.id in existingIds }
                }
            }
        }
    }
}
