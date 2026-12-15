package dev.wumbo.sdm.engine

import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import dev.wumbo.sdm.data.DnsMode
import dev.wumbo.sdm.data.DownloadState
import dev.wumbo.sdm.data.DownloadStore
import dev.wumbo.sdm.data.DownloadTask
import dev.wumbo.sdm.data.SdmPrefs
import dev.wumbo.sdm.data.SegmentSnapshot
import dev.wumbo.sdm.data.SegmentState
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Socket
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.SocketFactory
import kotlin.concurrent.thread

/**
 * Minis Hyper-IDM Engine v2:
 * - True 4..32 parallel HTTP Range connections (down to 128 KB/segment so even 10 MB files run full 32T)
 * - Aggressive Dynamic Work-Stealing: finished workers immediately bisect the largest remaining segment
 * - Proactive Slow-Segment Rescue (3.5s grace / 2.5s stall / <25% avg speed auto-recycle)
 * - Single shared thread-safe FileChannel (pwrite) + 512 KB write-coalescing + 512 KB SO_RCVBUF TCP_NODELAY
 * - Built-in DoH DNS (Cloudflare / Google / AdGuard) + automatic expired CDN URL refresh on resume
 * - Persistent checkpoints in filesDir/work/ surviving app updates & restarts
 * - Automatic handoff to native C++ aria2-next for Magnet & .torrent downloads
 */
object IdmEngine {
    private const val MIN_SPLIT_BYTES = 64L * 1024L
    private const val MIN_INITIAL_SEG_BYTES = 128L * 1024L
    private const val DEFAULT_UA = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

    private val highThroughputSocketFactory = object : SocketFactory() {
        private val delegate = getDefault()
        private fun tune(s: Socket): Socket = s.apply {
            runCatching {
                tcpNoDelay = true
                receiveBufferSize = 1024 * 1024
            }
        }
        override fun createSocket(): Socket = tune(delegate.createSocket())
        override fun createSocket(host: String?, port: Int): Socket = tune(delegate.createSocket(host, port))
        override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
            tune(delegate.createSocket(host, port, localHost, localPort))
        override fun createSocket(host: InetAddress?, port: Int): Socket = tune(delegate.createSocket(host, port))
        override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
            tune(delegate.createSocket(address, port, localAddress, localPort))
    }

    private val dohBootstrapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    private val customDns = object : Dns {
        private fun preferIpv4(list: List<InetAddress>): List<InetAddress> =
            list.sortedBy { if (it is Inet4Address) 0 else 1 }

        override fun lookup(hostname: String): List<InetAddress> {
            val mode = SdmPrefs.settings.value.dnsMode
            if (mode == DnsMode.SYSTEM) return preferIpv4(Dns.SYSTEM.lookup(hostname))
            val dohUrl = when (mode) {
                DnsMode.CLOUDFLARE -> "https://1.1.1.1/dns-query?name=$hostname&type=A"
                DnsMode.GOOGLE -> "https://dns.google/resolve?name=$hostname&type=A"
                DnsMode.ADGUARD -> "https://dns.adguard-dns.com/resolve?name=$hostname&type=A"
                DnsMode.SYSTEM -> return preferIpv4(Dns.SYSTEM.lookup(hostname))
            }
            val resolved = runCatching {
                val req = Request.Builder()
                    .url(dohUrl)
                    .header("Accept", "application/dns-json")
                    .build()
                dohBootstrapClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList<InetAddress>()
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    val ans = obj.optJSONArray("Answer") ?: return@use emptyList<InetAddress>()
                    val out = ArrayList<InetAddress>()
                    for (i in 0 until ans.length()) {
                        val item = ans.getJSONObject(i)
                        if (item.optInt("type") == 1) {
                            val ip = item.optString("data")
                            if (ip.isNotBlank()) out += InetAddress.getByName(ip)
                        }
                    }
                    out
                }
            }.getOrDefault(emptyList())
            return resolved.ifEmpty { preferIpv4(Dns.SYSTEM.lookup(hostname)) }
        }
    }

    private val client: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 128
            maxRequestsPerHost = 64
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .dns(customDns)
            .socketFactory(highThroughputSocketFactory)
            // Force HTTP/1.1 so each segment opens a dedicated TCP socket (true IDM-style parallel bandwidth saturation)
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectionPool(ConnectionPool(64, 3, TimeUnit.MINUTES))
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    /**
     * Creates an isolated per-task OkHttpClient with its own Dispatcher and ConnectionPool
     * so running 2..10+ concurrent downloads NEVER starve each other's sockets or throttle finishing tasks.
     */
    internal fun newTaskClient(): OkHttpClient {
        val perTaskDispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 64
        }
        return client.newBuilder()
            .dispatcher(perTaskDispatcher)
            .connectionPool(ConnectionPool(40, 2, TimeUnit.MINUTES))
            .build()
    }

    private class Segment(
        val id: Int,
        val start: Long,
        @Volatile var current: Long,
        @Volatile var end: Long,
        @Volatile var state: SegmentState = SegmentState.WAITING,
        @Volatile var lastProgressMs: Long = System.currentTimeMillis(),
        @Volatile var startedMs: Long = System.currentTimeMillis(),
        val segSampler: SpeedSampler = SpeedSampler(1500L),
        @Volatile var rescueRequested: Boolean = false,
        @Volatile var received: Long = current,
        @Volatile var activeCall: Call? = null
    ) {
        val remaining: Long get() = (end - current + 1L).coerceAtLeast(0L)
        val isDone: Boolean get() = current > end
    }

    private class ActiveRun(
        val cancelFlag: AtomicBoolean = AtomicBoolean(false),
        var pool: ExecutorService? = null
    )

    private val activeRuns = ConcurrentHashMap<Long, ActiveRun>()

    private fun workDir(ctx: Context, id: Long): File {
        val persistent = File(ctx.filesDir, "work/sdm_$id")
        val legacy = File(ctx.cacheDir, "sdm_$id")
        if (!persistent.exists() && legacy.exists()) {
            runCatching {
                persistent.parentFile?.mkdirs()
                legacy.renameTo(persistent)
            }
        }
        return persistent
    }
    private fun metaFile(dir: File): File = File(dir, "state.meta")
    private fun partFile(dir: File): File = File(dir, "part.tmp")

    fun pause(taskId: Long) {
        Aria2Engine.pause(taskId)
        HlsEngine.pause(taskId)
        activeRuns.remove(taskId)?.let { run ->
            run.cancelFlag.set(true)
            runCatching { run.pool?.shutdownNow() }
        }
        DownloadStore.updateTask(taskId) {
            if (it.state == DownloadState.RUNNING || it.state == DownloadState.CONNECTING || it.state == DownloadState.QUEUED) {
                it.copy(state = DownloadState.PAUSED, speedBytesPerSec = 0.0, activeConnections = 0)
            } else it
        }
    }

    fun refreshDownloadUrl(ctx: Context, taskId: Long, newUrl: String) {
        val clean = newUrl.trim()
        if (clean.isBlank()) return
        pause(taskId)
        val dir = workDir(ctx, taskId)
        val mf = metaFile(dir)
        if (mf.exists()) {
            runCatching {
                val o = JSONObject(mf.readText())
                o.put("url", clean)
                val tmp = File(dir, "state.meta.tmp")
                tmp.writeText(o.toString())
                tmp.renameTo(mf)
            }
        }
        DownloadStore.updateTask(taskId) {
            it.copy(url = clean, finalUrl = clean, error = "", needsCookie = false)
        }
    }

    fun computeChecksum(ctx: Context, savedUri: String, algorithm: String = "SHA-256"): String? {
        if (savedUri.isBlank()) return null
        return runCatching {
            val md = MessageDigest.getInstance(algorithm)
            val buf = ByteArray(128 * 1024)
            ctx.contentResolver.openInputStream(Uri.parse(savedUri))?.use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    if (n > 0) md.update(buf, 0, n)
                }
            } ?: return null
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    fun cancelAndDiscard(ctx: Context, taskId: Long) {
        Aria2Engine.cancelAndDiscard(ctx, taskId)
        HlsEngine.cancelAndDiscard(ctx, taskId)
        pause(taskId)
        thread {
            runCatching {
                val dir = workDir(ctx, taskId)
                loadMeta(dir)?.partPath?.takeIf { it.isNotBlank() }?.let { p ->
                    runCatching { File(p).delete() }
                }
                dir.deleteRecursively()
            }
        }
        DownloadStore.removeTask(taskId)
    }

    private fun isOnWifi(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    fun start(
        ctx: Context,
        taskId: Long,
        onComplete: (DownloadTask) -> Unit = {}
    ) {
        val task = DownloadStore.getTask(taskId) ?: return
        val lowerUrl = task.url.lowercase()
        val isTorrentOrMagnet = lowerUrl.startsWith("magnet:") || lowerUrl.contains(".torrent")
        // Route Magnet/Torrent -> native aria2-next; .m3u8 -> HlsEngine; HTTP/HTTPS -> Hyper-IDM Engine v3
        if (isTorrentOrMagnet && Aria2Engine.isAvailable(ctx) && Aria2Engine.start(ctx, taskId, onComplete)) {
            return
        }
        if (HlsEngine.isHlsUrl(task.url) && HlsEngine.start(ctx, taskId, onComplete)) {
            return
        }
        if (activeRuns.containsKey(taskId)) return
        val run = ActiveRun()
        activeRuns[taskId] = run

        DownloadStore.updateTask(taskId, persist = false) {
            it.copy(state = DownloadState.CONNECTING, error = "", needsCookie = false)
        }

        thread(name = "sdm-master-$taskId") {
            try {
                executeDownload(ctx.applicationContext, task, run, onComplete)
            } catch (e: Throwable) {
                if (!run.cancelFlag.get()) {
                    DownloadStore.updateTask(taskId) {
                        it.copy(
                            state = DownloadState.FAILED,
                            speedBytesPerSec = 0.0,
                            activeConnections = 0,
                            error = e.message ?: "Gagal mengunduh"
                        )
                    }
                }
            } finally {
                activeRuns.remove(taskId)
                runCatching { run.pool?.shutdownNow() }
            }
        }
    }

    private fun executeDownload(
        ctx: Context,
        initialTask: DownloadTask,
        run: ActiveRun,
        onComplete: (DownloadTask) -> Unit
    ) {
        val dir = workDir(ctx, initialTask.id).apply { mkdirs() }
        val taskClient = newTaskClient()
        val settings = SdmPrefs.settings.value
        if (settings.wifiOnly && !isOnWifi(ctx)) {
            DownloadStore.updateTask(initialTask.id) {
                it.copy(
                    state = DownloadState.PAUSED,
                    speedBytesPerSec = 0.0,
                    activeConnections = 0,
                    error = "Waiting for Wi-Fi (Wi-Fi Only enabled)"
                )
            }
            return
        }
        val wantThreads = settings.threads.coerceIn(4, 32)
        val autoRescue = settings.autoRescue

        val savedMeta = loadMeta(dir)
        val probe = if (savedMeta == null) {
            probeUrl(initialTask)
        } else {
            ProbeResult(
                finalUrl = savedMeta.url,
                totalBytes = savedMeta.totalBytes,
                supportsRange = true,
                suggestedFileName = initialTask.fileName,
                mimeType = initialTask.mimeType,
                isHtmlError = false,
                httpCode = 200
            )
        }

        if (run.cancelFlag.get()) return

        if (probe.isHtmlError) {
            DownloadStore.updateTask(initialTask.id) {
                it.copy(
                    state = DownloadState.FAILED,
                    needsCookie = true,
                    error = "Server mengirim halaman HTML (HTTP ${probe.httpCode}). Coba ambil cookie browser.",
                    speedBytesPerSec = 0.0,
                    activeConnections = 0
                )
            }
            return
        }

        if (probe.httpCode >= 400) {
            DownloadStore.updateTask(initialTask.id) {
                it.copy(
                    state = DownloadState.FAILED,
                    needsCookie = probe.httpCode == 401 || probe.httpCode == 403,
                    error = "HTTP Error ${probe.httpCode}",
                    speedBytesPerSec = 0.0,
                    activeConnections = 0
                )
            }
            return
        }

        val resolvedName = probe.suggestedFileName.ifBlank { initialTask.fileName }
        val resolvedMime = probe.mimeType.ifBlank { initialTask.mimeType }
        val total = probe.totalBytes
        val supportsRange = probe.supportsRange && total > 0L

        DownloadStore.updateTask(initialTask.id, persist = true) {
            it.copy(
                finalUrl = probe.finalUrl,
                fileName = resolvedName,
                mimeType = resolvedMime,
                totalBytes = total,
                supportsRange = supportsRange,
                state = DownloadState.RUNNING
            )
        }

        val tmpFile = resolveWorkFile(dir, savedMeta?.partPath, initialTask.id, resolvedName, resolvedMime)
        if (!supportsRange) {
            downloadSingleStream(ctx, taskClient, initialTask, probe.finalUrl, resolvedName, resolvedMime, total, tmpFile, run, onComplete)
            return
        }

        // Prepare pre-allocated file + segments
        RandomAccessFile(tmpFile, "rw").use { raf ->
            if (raf.length() != total) raf.setLength(total)
        }

        val segments = CopyOnWriteArrayList<Segment>()
        if (savedMeta != null) {
            segments.addAll(savedMeta.segments)
        } else {
            val segCount = calculateSegmentCount(total, wantThreads)
            val chunk = total / segCount
            var offset = 0L
            for (i in 0 until segCount) {
                val end = if (i == segCount - 1) total - 1L else (offset + chunk - 1L)
                segments += Segment(i, offset, offset, end, SegmentState.WAITING)
                offset = end + 1L
            }
            saveMeta(dir, probe.finalUrl, total, segments, tmpFile.absolutePath)
        }

        val sampler = SpeedSampler(1000L)
        val nextSegId = AtomicInteger(segments.maxOf { it.id } + 1)
        val activeConns = AtomicInteger(0)
        val pool = Executors.newCachedThreadPool()
        run.pool = pool

        val totalDownloaded = AtomicLong(segments.sumOf { (it.current - it.start).coerceAtLeast(0L) })
        val fatalError = AtomicBoolean(false)
        val errorMsg = AtomicReferenceCompat("")

        // Launch telemetry & rescue loop
        val monitorDone = AtomicBoolean(false)
        val monitorThread = thread(name = "sdm-telemetry-${initialTask.id}") {
            var lastMetaSave = System.currentTimeMillis()
            var lastUiPush = 0L
            while (!monitorDone.get() && !run.cancelFlag.get()) {
                val now = System.currentTimeMillis()
                val dl = segments.sumOf { (it.received.coerceAtLeast(it.current) - it.start).coerceAtLeast(0L) }
                totalDownloaded.set(dl)
                val speed = sampler.speedBytesPerSec(now)
                val remaining = (total - dl).coerceAtLeast(0L)
                val eta = if (speed > 100.0) (remaining / speed).toLong() else -1L
                val conns = activeConns.get()

                val snap = segments.map {
                    val liveCur = it.received.coerceAtLeast(it.current).coerceAtMost(it.end + 1L)
                    SegmentSnapshot(it.id, it.start, liveCur, it.end, it.state)
                }
                DownloadStore.updateTelemetry(
                    id = initialTask.id,
                    downloadedBytes = dl,
                    totalBytes = total,
                    speedBytesPerSec = speed,
                    etaSeconds = eta,
                    activeConnections = conns,
                    segments = snap
                )

                if (now - lastUiPush >= 400L) {
                    lastUiPush = now
                    val shouldPersist = (now - lastMetaSave >= 1500L)
                    DownloadStore.updateTask(initialTask.id, persist = shouldPersist) {
                        it.copy(
                            downloadedBytes = dl,
                            speedBytesPerSec = speed,
                            etaSeconds = eta,
                            activeConnections = conns,
                            segments = snap
                        )
                    }
                }

                if (now - lastMetaSave >= 1200L) {
                    lastMetaSave = now
                    saveMeta(dir, probe.finalUrl, total, segments, tmpFile.absolutePath)
                    // Hyper-IDM v4 Zero-Brake Endgame & Instant Force-Cancel Slow-Segment Rescue:
                    // Immediately cancels stalled/throttled sockets (call.cancel()) instead of waiting 15s readTimeout!
                    val activeLeft = segments.count { !it.isDone }
                    val inEndgame = (total > 0L && remaining < total * 0.15) || activeLeft <= 3
                    val graceMs = if (inEndgame) 1_800L else 3_200L
                    val stallMs = if (inEndgame) 1_600L else 2_600L
                    val slowRatio = if (inEndgame) 0.38 else 0.22
                    if (autoRescue && conns >= 1 && speed > 50_000.0) {
                        val avgSegSpeed = speed / conns.toDouble().coerceAtLeast(1.0)
                        for (s in segments) {
                            if (!s.isDone && s.state == SegmentState.ACTIVE && s.remaining > 64L * 1024L && (now - s.startedMs > graceMs)) {
                                val segSpd = s.segSampler.speedBytesPerSec(now)
                                val isStalled = now - s.lastProgressMs > stallMs
                                val isSeverelyThrottled = conns > 1 && segSpd < avgSegSpeed * slowRatio && (now - s.startedMs > graceMs + 1500L)
                                if (isStalled || isSeverelyThrottled) {
                                    s.rescueRequested = true
                                    runCatching { s.activeCall?.cancel() }
                                }
                            }
                        }
                    }
                }

                Thread.sleep(30L)
            }
        }

        // Single shared thread-safe FileChannel (POSIX pwrite) for all 4..32 workers
        RandomAccessFile(tmpFile, "rw").use { sharedRaf ->
            val sharedChannel = sharedRaf.channel

            // Launch initial segment workers
            val pendingWorkers = AtomicInteger(0)
            val allDoneLatch = CountDownLatch(1)

            fun launchWorker(seg: Segment) {
                if (seg.isDone || run.cancelFlag.get() || fatalError.get()) return
                pendingWorkers.incrementAndGet()
                pool.execute {
                    runCatching { Thread.currentThread().priority = (Thread.NORM_PRIORITY + 1).coerceAtMost(Thread.MAX_PRIORITY) }
                    activeConns.incrementAndGet()
                    var completedNormally = false
                    try {
                        downloadSegmentLoop(
                            taskClient = taskClient,
                            task = initialTask,
                            url = probe.finalUrl,
                            seg = seg,
                            channel = sharedChannel,
                            sampler = sampler,
                            run = run,
                            autoRescue = autoRescue
                        )
                        completedNormally = seg.isDone
                    } catch (e: Throwable) {
                        if (!run.cancelFlag.get() && !seg.isDone) {
                            fatalError.set(true)
                            errorMsg.set(e.message ?: "Segment error")
                        }
                    } finally {
                        activeConns.decrementAndGet()
                        if (completedNormally) {
                            seg.state = SegmentState.DONE
                            // Dynamic Work-Stealing: immediately bisect the largest remaining active segment!
                            if (!run.cancelFlag.get() && !fatalError.get()) {
                                stealWork(segments, nextSegId)?.let { stolen ->
                                    launchWorker(stolen)
                                }
                            }
                        }
                        if (pendingWorkers.decrementAndGet() <= 0) {
                            allDoneLatch.countDown()
                        }
                    }
                }
            }

            val initialToRun = segments.filter { !it.isDone }
            if (initialToRun.isEmpty()) {
                allDoneLatch.countDown()
            } else {
                // Smooth Anti-Burst Ramp: launch first 4 sockets immediately (0ms),
                // then stagger remaining sockets by 45ms so MediaFire/Pixeldrain/Gofile token-bucket
                // burst limiters don't throttle connections 5..32!
                initialToRun.forEachIndexed { idx, s ->
                    if (run.cancelFlag.get() || fatalError.get()) return@forEachIndexed
                    launchWorker(s)
                    if (idx >= 3 && idx < initialToRun.lastIndex) {
                        runCatching { Thread.sleep(45L) }
                    }
                }
            }

            allDoneLatch.await()
        }
        monitorDone.set(true)
        runCatching { monitorThread.join(500) }
        saveMeta(dir, probe.finalUrl, total, segments, tmpFile.absolutePath)

        if (run.cancelFlag.get()) return

        val allSegmentsDone = segments.all { it.isDone }
        if (!allSegmentsDone || fatalError.get()) {
            DownloadStore.updateTask(initialTask.id) {
                it.copy(
                    state = DownloadState.FAILED,
                    speedBytesPerSec = 0.0,
                    activeConnections = 0,
                    error = errorMsg.get().ifBlank { "Beberapa segmen gagal diunduh" }
                )
            }
            return
        }

        // Export to /sdcard/Download/SDM/
        val savedUri = exportToDownloads(ctx, tmpFile, resolvedName, resolvedMime)
        runCatching { dir.deleteRecursively() }

        val completedSnap = segments.map {
            SegmentSnapshot(it.id, it.start, it.end + 1L, it.end, SegmentState.DONE)
        }
        DownloadStore.updateTelemetry(initialTask.id, total, total, 0.0, 0L, 0, completedSnap)
        var finishedTask: DownloadTask? = null
        DownloadStore.updateTask(initialTask.id) {
            val updated = it.copy(
                downloadedBytes = total,
                totalBytes = total,
                speedBytesPerSec = 0.0,
                etaSeconds = 0L,
                activeConnections = 0,
                savedUri = savedUri,
                state = DownloadState.COMPLETED,
                completedAt = System.currentTimeMillis(),
                segments = completedSnap
            )
            finishedTask = updated
            updated
        }
        finishedTask?.let(onComplete)
    }

    private fun stealWork(segments: CopyOnWriteArrayList<Segment>, nextSegId: AtomicInteger): Segment? {
        synchronized(segments) {
            val target = segments
                .filter { !it.isDone && it.remaining >= MIN_SPLIT_BYTES * 2L }
                .maxByOrNull { it.remaining } ?: return null
            val mid = target.current + (target.remaining / 2L)
            if (mid <= target.current || mid >= target.end) return null
            val oldEnd = target.end
            target.end = mid
            val newSeg = Segment(
                id = nextSegId.getAndIncrement(),
                start = mid + 1L,
                current = mid + 1L,
                end = oldEnd,
                state = SegmentState.WAITING
            )
            segments.add(newSeg)
            return newSeg
        }
    }

    private fun downloadSegmentLoop(
        taskClient: OkHttpClient,
        task: DownloadTask,
        url: String,
        seg: Segment,
        channel: FileChannel,
        sampler: SpeedSampler,
        run: ActiveRun,
        autoRescue: Boolean
    ) {
        var currentUrl = url
        var retries = 0
        var rescueCount = 0
        val maxRetries = 10
        val buf = ByteArray(64 * 1024)
        // 512 KB coalesced write buffer cuts eMMC random-write contention by 4x on large 1GB+ files
        val writeBuf = ByteArray(512 * 1024)
        while (!seg.isDone && !run.cancelFlag.get()) {
            seg.received = seg.current
            seg.startedMs = System.currentTimeMillis()
            seg.state = if (retries > 0 || rescueCount > 0) SegmentState.RESCUING else SegmentState.ACTIVE
            val rangeEnd = seg.end
            val req = buildRequest(currentUrl, task)
                .header("Range", "bytes=${seg.current}-$rangeEnd")
                .header("Accept-Encoding", "identity")
                .header("Connection", "keep-alive")
                .build()

            val call = taskClient.newCall(req)
            seg.activeCall = call
            try {
                call.execute().use { resp ->
                    if (resp.code == 403 || resp.code == 410) {
                        // Refresh expired CDN redirect URL automatically from permanent task.url
                        val refreshed = runCatching { probeUrl(task).finalUrl }.getOrNull()
                        if (!refreshed.isNullOrBlank() && refreshed != currentUrl) {
                            currentUrl = refreshed
                            throw IllegalStateException("CDN URL refreshed")
                        }
                    }
                    if (resp.code == 429 || resp.code == 503) {
                        // Host rate-limit (MediaFire/Pixeldrain/Gofile): back off smoothly without killing download
                        seg.state = SegmentState.RESCUING
                        val waitMs = (900L + (retries * 600L)).coerceAtMost(4000L)
                        Thread.sleep(waitMs)
                        retries = (retries + 1).coerceAtMost(maxRetries - 1)
                        return@use
                    }
                    if (!resp.isSuccessful && resp.code != 206) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    val body = resp.body ?: throw IllegalStateException("Empty body")
                    val stream = body.byteStream()
                    var writePos = 0
                    seg.rescueRequested = false

                    var filePos = seg.current
                    fun flushWriteBuf() {
                        if (writePos > 0) {
                            val bb = ByteBuffer.wrap(writeBuf, 0, writePos)
                            while (bb.hasRemaining()) {
                                channel.write(bb, filePos)
                                filePos = seg.current + bb.position()
                            }
                            seg.current = filePos
                            writePos = 0
                        }
                    }
                    try {
                        var lastReadCheck = System.currentTimeMillis()
                        while (!seg.isDone && !run.cancelFlag.get()) {
                            if (autoRescue && seg.rescueRequested) {
                                flushWriteBuf()
                                throw IllegalStateException("Relative slow-segment rescue")
                            }
                            val maxAllowed = (seg.end - (filePos + writePos.toLong()) + 1L).coerceAtMost(buf.size.toLong()).toInt()
                            if (maxAllowed <= 0) break
                            val n = stream.read(buf, 0, maxAllowed)
                            if (n == -1) break
                            if (n > 0) {
                                if (writePos + n > writeBuf.size) {
                                    flushWriteBuf()
                                }
                                System.arraycopy(buf, 0, writeBuf, writePos, n)
                                writePos += n
                                // Update live received counter immediately so UI & progress bar track 10+ MB/s with zero buffer lag
                                seg.received = (filePos + writePos.toLong()).coerceAtMost(seg.end + 1L)
                                if (writePos >= writeBuf.size) {
                                    flushWriteBuf()
                                }
                                val now = System.currentTimeMillis()
                                seg.lastProgressMs = now
                                seg.state = SegmentState.ACTIVE
                                sampler.record(n.toLong(), now)
                                seg.segSampler.record(n.toLong(), now)
                                retries = 0
                                lastReadCheck = now
                                // Lightweight optional Speed Limiter (0% overhead when Unlimited / 0)
                                val limitKbps = SdmPrefs.settings.value.speedLimitKbps
                                if (limitKbps > 0) {
                                    val limitBps = limitKbps.toDouble() * 1024.0
                                    if (sampler.speedBytesPerSec(now) > limitBps) {
                                        Thread.sleep(35L)
                                    }
                                }
                            } else if (autoRescue && System.currentTimeMillis() - lastReadCheck > 2600L) {
                                flushWriteBuf()
                                throw IllegalStateException("Slow segment stall")
                            }
                        }
                    } finally {
                        flushWriteBuf()
                    }
                }
            } catch (e: Throwable) {
                if (run.cancelFlag.get() || seg.isDone) return
                val wasProactiveRescue = seg.rescueRequested
                seg.rescueRequested = false
                if (wasProactiveRescue && rescueCount < 16) {
                    // Instant warm reconnect without burning fatal retry budget
                    rescueCount++
                    seg.state = SegmentState.RESCUING
                    Thread.sleep(150L)
                } else {
                    retries++
                    if (retries > maxRetries) throw e
                    seg.state = SegmentState.RESCUING
                    Thread.sleep((250L * retries).coerceAtMost(2000L))
                }
            } finally {
                seg.activeCall = null
            }
        }
    }

    private fun downloadSingleStream(
        ctx: Context,
        taskClient: OkHttpClient,
        task: DownloadTask,
        url: String,
        fileName: String,
        mimeType: String,
        knownTotal: Long,
        tmpFile: File,
        run: ActiveRun,
        onComplete: (DownloadTask) -> Unit
    ) {
        val sampler = SpeedSampler(1000L)
        val req = buildRequest(url, task).build()
        taskClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            val body = resp.body ?: throw IllegalStateException("Empty body")
            val total = if (knownTotal > 0L) knownTotal else body.contentLength()
            val stream = body.byteStream()
            val buf = ByteArray(32 * 1024)
            var downloaded = 0L
            var lastUiPush = 0L

            tmpFile.outputStream().use { out ->
                while (!run.cancelFlag.get()) {
                    val n = stream.read(buf)
                    if (n == -1) break
                    if (n > 0) {
                        out.write(buf, 0, n)
                        downloaded += n.toLong()
                        sampler.record(n.toLong())

                        val now = System.currentTimeMillis()
                        val speed = sampler.speedBytesPerSec(now)
                        val eta = if (total > 0L && speed > 100.0) ((total - downloaded) / speed).toLong() else -1L
                        val seg = listOf(
                            SegmentSnapshot(
                                0, 0L, downloaded, (total.takeIf { it > 0L } ?: (downloaded + 1L)) - 1L,
                                SegmentState.ACTIVE
                            )
                        )
                        DownloadStore.updateTelemetry(task.id, downloaded, total, speed, eta, 1, seg)
                        if (now - lastUiPush >= 350L) {
                            lastUiPush = now
                            DownloadStore.updateTask(task.id, persist = false) {
                                it.copy(
                                    downloadedBytes = downloaded,
                                    totalBytes = total,
                                    speedBytesPerSec = speed,
                                    etaSeconds = eta,
                                    activeConnections = 1,
                                    segments = seg
                                )
                            }
                        }
                    }
                }
            }

            if (run.cancelFlag.get()) return
            val savedUri = exportToDownloads(ctx, tmpFile, fileName, mimeType)
            runCatching { workDir(ctx, task.id).deleteRecursively() }

            val finalTotal = downloaded.coerceAtLeast(total)
            var finishedTask: DownloadTask? = null
            DownloadStore.updateTask(task.id) {
                val updated = it.copy(
                    downloadedBytes = finalTotal,
                    totalBytes = finalTotal,
                    speedBytesPerSec = 0.0,
                    etaSeconds = 0L,
                    activeConnections = 0,
                    savedUri = savedUri,
                    state = DownloadState.COMPLETED,
                    completedAt = System.currentTimeMillis()
                )
                finishedTask = updated
                updated
            }
            finishedTask?.let(onComplete)
        }
    }

    internal data class ProbeResult(
        val finalUrl: String,
        val totalBytes: Long,
        val supportsRange: Boolean,
        val suggestedFileName: String,
        val mimeType: String,
        val isHtmlError: Boolean,
        val httpCode: Int
    )

    internal fun normalizeDirectUrl(url: String): String {
        val pdPage = Regex("https?://(?:www\\.)?pixeldrain\\.com/u/([A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE).find(url)
        if (pdPage != null) {
            return "https://pixeldrain.com/api/file/${pdPage.groupValues[1]}?download"
        }
        val pdApi = Regex("https?://(?:www\\.)?pixeldrain\\.com/api/file/([A-Za-z0-9_-]+)(?!\\?download)", RegexOption.IGNORE_CASE).find(url)
        if (pdApi != null && !url.contains("download", ignoreCase = true)) {
            val sep = if (url.contains('?')) '&' else '?'
            return "${url}${sep}download"
        }
        return url
    }

    internal fun probeUrl(task: DownloadTask): ProbeResult {
        val effectiveUrl = normalizeDirectUrl(task.url)
        // Try GET Range: bytes=0-0 directly as many servers disallow HEAD or omit Accept-Ranges on HEAD
        val req = buildRequest(effectiveUrl, task)
            .header("Range", "bytes=0-0")
            .build()
        client.newCall(req).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            val code = resp.code
            val ct = resp.header("Content-Type").orEmpty().lowercase()
            val cd = resp.header("Content-Disposition").orEmpty()
            val acceptRanges = resp.header("Accept-Ranges").orEmpty().lowercase()
            val contentRange = resp.header("Content-Range").orEmpty()

            val total = parseTotalFromHeaders(contentRange, resp.header("Content-Length"), code)
            val supportsRange = code == 206 || acceptRanges.contains("bytes")
            val fileName = extractFileName(cd, finalUrl, ct, task.fileName)
            val mime = ct.substringBefore(';').trim().ifBlank { guessMimeFromName(fileName) }

            val isHtml = ct.contains("text/html") && !fileName.endsWith(".html", true) && !fileName.endsWith(".htm", true)
            return ProbeResult(finalUrl, total, supportsRange, fileName, mime, isHtml, code)
        }
    }

    private fun parseTotalFromHeaders(contentRange: String, contentLength: String?, code: Int): Long {
        // Content-Range: bytes 0-0/123456
        val slash = contentRange.lastIndexOf('/')
        if (slash != -1) {
            val totalStr = contentRange.substring(slash + 1).trim()
            totalStr.toLongOrNull()?.let { if (it > 0L) return it }
        }
        if (code == 200) {
            contentLength?.trim()?.toLongOrNull()?.let { if (it > 0L) return it }
        }
        return -1L
    }

    private fun extractFileName(cd: String, url: String, contentType: String, fallback: String): String {
        // filename*=UTF-8''...
        Regex("filename\\*=(?:UTF-8''|utf-8'')([^;\\r\\n]+)").find(cd)?.groupValues?.get(1)?.let { encoded ->
            runCatching { URLDecoder.decode(encoded.trim('"', ' '), "UTF-8") }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return sanitizeName(it) }
        }
        Regex("filename=\"?([^\";\\r\\n]+)\"?").find(cd)?.groupValues?.get(1)?.let { raw ->
            if (raw.isNotBlank()) return sanitizeName(raw.trim())
        }
        val pathSeg = runCatching { Uri.parse(url).lastPathSegment }.getOrNull().orEmpty()
        if (pathSeg.isNotBlank() && pathSeg.contains('.')) {
            return sanitizeName(pathSeg)
        }
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(contentType.substringBefore(';').trim())
        if (!ext.isNullOrBlank() && !fallback.contains('.')) {
            return sanitizeName("$fallback.$ext")
        }
        return sanitizeName(fallback)
    }

    private fun sanitizeName(name: String): String {
        return name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "download_${System.currentTimeMillis()}" }
    }

    private fun guessMimeFromName(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun buildRequest(url: String, task: DownloadTask): Request.Builder {
        val ua = task.userAgent.ifBlank { DEFAULT_UA }
        val lower = url.lowercase()
        val autoReferer = when {
            task.referer.isNotBlank() -> task.referer
            lower.contains("mediafire.com") -> "https://www.mediafire.com/"
            lower.contains("pixeldrain.com") -> "https://pixeldrain.com/"
            lower.contains("gofile.io") -> "https://gofile.io/"
            else -> ""
        }
        return Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .header("Accept", "*/*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .apply {
                if (task.cookie.isNotBlank()) header("Cookie", task.cookie)
                if (autoReferer.isNotBlank()) header("Referer", autoReferer)
            }
    }

    private fun calculateSegmentCount(totalBytes: Long, wantThreads: Int): Int {
        // Honor user's exact configured thread count (4..32T) down to 128 KB/segment so even 10 MB files run full 32T
        val maxBySize = (totalBytes / MIN_INITIAL_SEG_BYTES).toInt().coerceAtLeast(1)
        return wantThreads.coerceAtMost(maxBySize).coerceIn(1, 32)
    }

    internal fun isHtmlFile(file: File): Boolean {
        if (!file.exists() || file.length() < 12L) return false
        return runCatching {
            val head = ByteArray(256)
            val n = FileInputStream(file).use { it.read(head) }
            if (n <= 0) return false
            val s = String(head, 0, n).trimStart().lowercase()
            s.startsWith("<!doctype html") || s.startsWith("<html") || s.startsWith("<head")
        }.getOrDefault(false)
    }

    private fun categorySubfolder(fileName: String, mimeType: String): String {
        val n = fileName.lowercase()
        val m = mimeType.lowercase()
        return when {
            n.endsWith(".mp4") || n.endsWith(".mkv") || n.endsWith(".webm") || n.endsWith(".mov") || n.endsWith(".ts") || m.startsWith("video/") -> "Videos"
            n.endsWith(".apk") || n.endsWith(".apks") || n.endsWith(".xapk") -> "APK"
            n.endsWith(".zip") || n.endsWith(".rar") || n.endsWith(".7z") || n.endsWith(".tar.gz") || n.endsWith(".xz") -> "Archives"
            n.endsWith(".mp3") || n.endsWith(".m4a") || n.endsWith(".flac") || n.endsWith(".wav") || m.startsWith("audio/") -> "Audio"
            n.endsWith(".pdf") || n.endsWith(".doc") || n.endsWith(".docx") || n.endsWith(".txt") || n.endsWith(".epub") -> "Documents"
            else -> "Other"
        }
    }

    private fun resolveWorkFile(dir: File, savedPartPath: String?, taskId: Long, fileName: String, mimeType: String): File {
        if (!savedPartPath.isNullOrBlank()) {
            val existing = File(savedPartPath)
            if (existing.parentFile?.exists() == true || existing.parentFile?.mkdirs() == true) {
                return existing
            }
        }
        // Zero-Copy Direct Finish on Android <= 9: write .minis.part directly in target Downloads folder
        // so finishing a 1.5 GB file is an instant 0.01s rename() instead of copying 1.5 GB!
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            runCatching {
                val sub = if (SdmPrefs.settings.value.autoCategorize) {
                    "Minis/${categorySubfolder(fileName, mimeType)}"
                } else {
                    "Minis"
                }
                @Suppress("DEPRECATION")
                val dlDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), sub)
                if (dlDir.exists() || dlDir.mkdirs()) {
                    val directPart = File(dlDir, ".minis_${taskId}_${sanitizeName(fileName)}.part")
                    if (directPart.exists() || directPart.createNewFile()) {
                        return directPart
                    }
                }
            }
        }
        return partFile(dir)
    }

    internal fun exportToDownloads(ctx: Context, src: File, fileName: String, mimeType: String): String {
        val sub = if (SdmPrefs.settings.value.autoCategorize) {
            "Minis/${categorySubfolder(fileName, mimeType)}"
        } else {
            "Minis"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$sub")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = ctx.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Failed to create file in Downloads")
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(src).use { input ->
                    input.copyTo(out, 512 * 1024)
                }
            } ?: throw IllegalStateException("Failed to write to Downloads")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri.toString()
        } else {
            @Suppress("DEPRECATION")
            val dlDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), sub).apply { mkdirs() }
            var dest = File(dlDir, fileName)
            var idx = 1
            val base = fileName.substringBeforeLast('.', fileName)
            val ext = fileName.substringAfterLast('.', "")
            while (dest.exists()) {
                val candidate = if (ext.isNotEmpty() && base != fileName) "${base}_($idx).$ext" else "${fileName}_($idx)"
                dest = File(dlDir, candidate)
                idx++
            }
            // Instant Zero-Copy rename when src is already in the target Downloads folder
            if (src.parentFile?.absolutePath == dlDir.absolutePath && src.renameTo(dest)) {
                return FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", dest).toString()
            }
            // Fallback: Fast 512 KB buffered copy + remove temp part
            FileInputStream(src).use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output, 512 * 1024)
                }
            }
            runCatching { src.delete() }
            return FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", dest).toString()
        }
    }

    private data class SavedMeta(
        val url: String,
        val totalBytes: Long,
        val segments: MutableList<Segment>,
        val partPath: String = ""
    )

    private fun saveMeta(dir: File, finalUrl: String, total: Long, segments: List<Segment>, partPath: String = "") {
        runCatching {
            val arr = JSONArray()
            synchronized(segments) {
                for (s in segments) {
                    arr.put(JSONObject().put("id", s.id).put("s", s.start).put("c", s.current).put("e", s.end))
                }
            }
            val obj = JSONObject()
                .put("url", finalUrl)
                .put("total", total)
                .put("partPath", partPath)
                .put("segs", arr)
            val tmp = File(dir, "state.meta.tmp")
            tmp.writeText(obj.toString())
            tmp.renameTo(metaFile(dir))
        }
    }

    private fun loadMeta(dir: File): SavedMeta? {
        val f = metaFile(dir)
        if (!f.exists()) return null
        return runCatching {
            val o = JSONObject(f.readText())
            val url = o.getString("url")
            val total = o.getLong("total")
            val partPath = o.optString("partPath", "")
            val arr = o.getJSONArray("segs")
            val list = mutableListOf<Segment>()
            for (i in 0 until arr.length()) {
                val j = arr.getJSONObject(i)
                val c = j.getLong("c")
                val e = j.getLong("e")
                list += Segment(
                    id = j.getInt("id"),
                    start = j.getLong("s"),
                    current = c,
                    end = e,
                    state = if (c > e) SegmentState.DONE else SegmentState.WAITING
                )
            }
            if (total <= 0L || list.isEmpty()) null else SavedMeta(url, total, list, partPath)
        }.getOrNull()
    }

    private class AtomicReferenceCompat<T>(@Volatile private var value: T) {
        fun get(): T = value
        fun set(v: T) { value = v }
    }
}
