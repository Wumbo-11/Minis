package dev.wumbo.sdm.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dev.wumbo.sdm.data.DownloadState
import dev.wumbo.sdm.data.DownloadStore
import dev.wumbo.sdm.data.DownloadTask
import dev.wumbo.sdm.data.SdmPrefs
import dev.wumbo.sdm.data.SegmentSnapshot
import dev.wumbo.sdm.data.SegmentState
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Native C++ aria2-next download engine via local JSON-RPC.
 * - Full multi-connection C++/epoll throughput (-x 16 -s 16 -k 1M)
 * - Persistent .aria2 control files for long-term Pause/Resume (days/months)
 * - Uses original permanent task.url on resume so expired CDN redirects refresh automatically
 * - Streams live bitfield + speed + connections at ~12Hz for 60-120fps MultiSegmentBar rendering
 */
object Aria2Engine {
    private const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

    private val rpcClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(2, TimeUnit.SECONDS)
            .build()
    }

    private class ActiveAria2Run(
        val cancelFlag: AtomicBoolean = AtomicBoolean(false),
        val port: Int,
        val secret: String,
        @Volatile var process: Process? = null,
        @Volatile var gid: String = ""
    )

    private val activeRuns = ConcurrentHashMap<Long, ActiveAria2Run>()

    fun binaryFile(ctx: Context): File? {
        val f = File(ctx.applicationInfo.nativeLibraryDir, "libaria2next.so")
        return if (f.exists() && f.canExecute()) f else null
    }

    fun isAvailable(ctx: Context): Boolean = binaryFile(ctx) != null

    fun isRunning(taskId: Long): Boolean = activeRuns.containsKey(taskId)

    private fun workDir(ctx: Context, id: Long): File {
        val persistent = File(ctx.filesDir, "work/aria2_$id")
        val legacy = File(ctx.cacheDir, "aria2_$id")
        if (!persistent.exists() && legacy.exists()) {
            runCatching {
                persistent.parentFile?.mkdirs()
                legacy.renameTo(persistent)
            }
        }
        return persistent
    }

    private fun isOnWifi(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    fun pause(taskId: Long) {
        activeRuns.remove(taskId)?.let { run ->
            run.cancelFlag.set(true)
            thread(name = "aria2-pause-$taskId") {
                runCatching {
                    if (run.gid.isNotBlank()) {
                        rpcCall(run.port, run.secret, "aria2.forcePause", JSONArray().put(run.gid))
                    }
                    rpcCall(run.port, run.secret, "aria2.shutdown", JSONArray())
                }
                Thread.sleep(250)
                runCatching { run.process?.destroy() }
            }
        }
        DownloadStore.updateTask(taskId) {
            if (it.state == DownloadState.RUNNING || it.state == DownloadState.CONNECTING || it.state == DownloadState.QUEUED) {
                it.copy(state = DownloadState.PAUSED, speedBytesPerSec = 0.0, activeConnections = 0)
            } else it
        }
    }

    fun cancelAndDiscard(ctx: Context, taskId: Long) {
        pause(taskId)
        thread {
            Thread.sleep(300)
            runCatching { workDir(ctx, taskId).deleteRecursively() }
        }
        DownloadStore.removeTask(taskId)
    }

    fun start(
        ctx: Context,
        taskId: Long,
        onComplete: (DownloadTask) -> Unit = {}
    ): Boolean {
        val bin = binaryFile(ctx) ?: return false
        if (activeRuns.containsKey(taskId)) return true
        val task = DownloadStore.getTask(taskId) ?: return false

        val port = runCatching { ServerSocket(0).use { it.localPort } }.getOrElse { 6899 }
        val secret = UUID.randomUUID().toString().replace("-", "").take(16)
        val run = ActiveAria2Run(port = port, secret = secret)
        activeRuns[taskId] = run

        DownloadStore.updateTask(taskId, persist = false) {
            it.copy(state = DownloadState.CONNECTING, error = "", needsCookie = false)
        }

        thread(name = "aria2-master-$taskId") {
            try {
                executeAria2(ctx.applicationContext, bin, task, run, onComplete)
            } catch (e: Throwable) {
                if (!run.cancelFlag.get()) {
                    DownloadStore.updateTask(taskId) {
                        it.copy(
                            state = DownloadState.FAILED,
                            speedBytesPerSec = 0.0,
                            activeConnections = 0,
                            error = e.message ?: "Gagal mengunduh (aria2)"
                        )
                    }
                }
            } finally {
                activeRuns.remove(taskId)
                runCatching { run.process?.destroy() }
            }
        }
        return true
    }

    private fun executeAria2(
        ctx: Context,
        bin: File,
        initialTask: DownloadTask,
        run: ActiveAria2Run,
        onComplete: (DownloadTask) -> Unit
    ) {
        val effectiveUrl = IdmEngine.normalizeDirectUrl(initialTask.url)
        val isMagnet = effectiveUrl.startsWith("magnet:", ignoreCase = true)
        val probe = if (isMagnet) {
            IdmEngine.ProbeResult(
                finalUrl = effectiveUrl,
                totalBytes = -1L,
                supportsRange = true,
                suggestedFileName = initialTask.fileName.ifBlank { "torrent_${initialTask.id}" },
                mimeType = "application/octet-stream",
                isHtmlError = false,
                httpCode = 200
            )
        } else {
            // If OkHttp probe fails due to Android 9 SSL CA/clock mismatch or server rejecting Range: 0-0,
            // fall through directly to aria2 (which has --check-certificate=false)!
            runCatching { IdmEngine.probeUrl(initialTask.copy(url = effectiveUrl)) }.getOrElse {
                IdmEngine.ProbeResult(
                    finalUrl = effectiveUrl,
                    totalBytes = -1L,
                    supportsRange = true,
                    suggestedFileName = initialTask.fileName,
                    mimeType = initialTask.mimeType,
                    isHtmlError = false,
                    httpCode = 200
                )
            }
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

        val dir = workDir(ctx, initialTask.id).apply { mkdirs() }
        // Keep exact same filename if resuming existing .aria2 partial file
        val resolvedName = if (initialTask.downloadedBytes > 0L && initialTask.fileName.isNotBlank()) {
            initialTask.fileName
        } else {
            probe.suggestedFileName.ifBlank { initialTask.fileName }
        }
        val resolvedMime = probe.mimeType.ifBlank { initialTask.mimeType }
        val outFile = File(dir, resolvedName)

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
        val wantSplit = settings.threads.coerceIn(4, 32)
        // Adaptive split cap only for tiny files (< wantSplit MB) so TLS handshakes don't slow small downloads
        val effectiveSplit = if (probe.totalBytes > 0L) {
            minOf(wantSplit, ((probe.totalBytes + 1_048_575L) / 1_048_576L).toInt().coerceAtLeast(1))
        } else {
            wantSplit
        }
        // aria2-next supports up to 32+ connections per server — match split 1:1 to avoid 32T piece thrashing
        val perServer = effectiveSplit.coerceIn(1, 32)
        val adaptiveMinSplit = when {
            probe.totalBytes in 1L..(16L * 1024L * 1024L) -> "1M"
            probe.totalBytes in (16L * 1024L * 1024L + 1L)..(128L * 1024L * 1024L) -> "2M"
            probe.totalBytes > 128L * 1024L * 1024L -> "4M"
            else -> "1M"
        }
        val ua = initialTask.userAgent.ifBlank { DEFAULT_UA }

        DownloadStore.updateTask(initialTask.id, persist = true) {
            it.copy(
                finalUrl = probe.finalUrl,
                fileName = resolvedName,
                mimeType = resolvedMime,
                totalBytes = if (probe.totalBytes > 0L) probe.totalBytes else it.totalBytes,
                supportsRange = probe.supportsRange,
                state = DownloadState.RUNNING
            )
        }

        val cmd = mutableListOf(
            bin.absolutePath,
            "--enable-rpc=true",
            "--rpc-listen-all=false",
            "--rpc-listen-port=${run.port}",
            "--rpc-secret=${run.secret}",
            "--max-connection-per-server=$perServer",
            "--split=$effectiveSplit",
            "--min-split-size=$adaptiveMinSplit",
            "--stream-piece-selector=default",
            "--optimize-concurrent-downloads=true",
            "--disk-cache=32M",
            "--socket-recv-buffer-size=1M",
            "--file-allocation=none",
            "--continue=true",
            "--allow-overwrite=true",
            "--auto-file-renaming=false",
            "--auto-save-interval=2",
            "--check-certificate=false",
            "--content-disposition-default-utf8=true",
            "--enable-http-pipelining=false",
            "--reuse-uri=true",
            "--async-dns=false",
            "--max-tries=0",
            "--retry-wait=2",
            "--connect-timeout=15",
            "--timeout=30",
            "--summary-interval=0",
            "--console-log-level=warn",
            "--user-agent=$ua",
            "--header=Accept: */*"
        )
        if (initialTask.cookie.isNotBlank()) {
            cmd += "--header=Cookie: ${initialTask.cookie}"
        }
        if (initialTask.referer.isNotBlank()) {
            cmd += "--referer=${initialTask.referer}"
        }

        val pb = ProcessBuilder(cmd).redirectErrorStream(true)
        pb.environment()["HOME"] = dir.absolutePath
        pb.environment()["XDG_STATE_HOME"] = dir.absolutePath
        val proc = pb.start()
        run.process = proc

        // Drain stdout in background so process never blocks on pipe buffer
        thread(name = "aria2-log-${initialTask.id}") {
            runCatching { proc.inputStream.bufferedReader().forEachLine { } }
        }

        // Wait for RPC server readiness (up to 3s)
        var rpcReady = false
        for (i in 0 until 30) {
            if (run.cancelFlag.get()) break
            if (rpcCall(run.port, run.secret, "aria2.getVersion", JSONArray()) != null) {
                rpcReady = true
                break
            }
            Thread.sleep(100)
        }
        if (!rpcReady || run.cancelFlag.get()) {
            runCatching { proc.destroy() }
            if (!run.cancelFlag.get()) {
                throw IllegalStateException("Gagal memulai RPC aria2")
            }
            return
        }

        // Enqueue download using original permanent URL (so resumes after days/months refresh redirects)
        val options = JSONObject()
            .put("dir", dir.absolutePath)
            .put("continue", "true")
            .put("max-connection-per-server", perServer.toString())
            .put("split", effectiveSplit.toString())
            .put("min-split-size", adaptiveMinSplit)
            .put("bt-stop-timeout", "120")
            .put("seed-time", "0")
        val hasRealName = !isMagnet && resolvedName.contains('.')
        if (hasRealName) {
            options.put("out", resolvedName)
        }
        val addParams = JSONArray()
            .put(JSONArray().put(effectiveUrl))
            .put(options)
        val addResp = rpcCall(run.port, run.secret, "aria2.addUri", addParams)
        val gid = addResp?.optString("result").orEmpty()
        if (gid.isBlank()) {
            runCatching { proc.destroy() }
            throw IllegalStateException("aria2 gagal menambahkan unduhan")
        }
        run.gid = gid

        var lastUiPush = 0L
        var lastDiskPersist = System.currentTimeMillis()
        var finishedStatus = ""
        var errorMessage = ""

        while (!run.cancelFlag.get()) {
            val statusResp = rpcCall(
                run.port,
                run.secret,
                "aria2.tellStatus",
                JSONArray().put(gid)
            )?.optJSONObject("result")

            if (statusResp != null) {
                val status = statusResp.optString("status")
                val total = statusResp.optString("totalLength").toLongOrNull()?.takeIf { it > 0L } ?: probe.totalBytes
                val completed = statusResp.optString("completedLength").toLongOrNull() ?: 0L
                val speed = statusResp.optString("downloadSpeed").toDoubleOrNull() ?: 0.0
                val conns = statusResp.optString("connections").toIntOrNull() ?: 0
                val pieceLength = statusResp.optString("pieceLength").toLongOrNull()?.takeIf { it > 0L } ?: (1024L * 1024L)
                val bitfield = statusResp.optString("bitfield")
                val eta = if (total > 0L && speed > 100.0) ((total - completed).coerceAtLeast(0L) / speed).toLong() else -1L
                val segs = buildSegmentsFromBitfield(bitfield, pieceLength, total, completed, status == "active", effectiveSplit)

                DownloadStore.updateTelemetry(
                    id = initialTask.id,
                    downloadedBytes = completed,
                    totalBytes = total,
                    speedBytesPerSec = speed,
                    etaSeconds = eta,
                    activeConnections = conns,
                    segments = segs
                )

                val now = System.currentTimeMillis()
                if (now - lastUiPush >= 400L) {
                    lastUiPush = now
                    val shouldPersist = (now - lastDiskPersist >= 3000L)
                    if (shouldPersist) lastDiskPersist = now
                    val livePath = statusResp.optJSONArray("files")?.optJSONObject(0)?.optString("path").orEmpty()
                    val liveName = if (livePath.isNotBlank()) File(livePath).name else ""
                    DownloadStore.updateTask(initialTask.id, persist = shouldPersist) {
                        it.copy(
                            fileName = if (liveName.isNotBlank() && (!it.fileName.contains('.') || it.fileName == "download")) liveName else it.fileName,
                            downloadedBytes = completed,
                            totalBytes = total,
                            speedBytesPerSec = speed,
                            etaSeconds = eta,
                            activeConnections = conns,
                            segments = segs
                        )
                    }
                }

                if (status == "complete" || status == "error" || status == "removed") {
                    finishedStatus = status
                    errorMessage = statusResp.optString("errorMessage")
                    break
                }
            }
            Thread.sleep(80L)
        }

        runCatching {
            rpcCall(run.port, run.secret, "aria2.shutdown", JSONArray())
        }
        Thread.sleep(150)
        runCatching { proc.destroy() }

        if (run.cancelFlag.get()) return

        if (finishedStatus != "complete") {
            val errCode = errorMessage.ifBlank { "Unduhan aria2 gagal ($finishedStatus)" }
            DownloadStore.updateTask(initialTask.id) {
                it.copy(
                    state = DownloadState.FAILED,
                    needsCookie = errCode.contains("403") || errCode.contains("401"),
                    speedBytesPerSec = 0.0,
                    activeConnections = 0,
                    error = errCode
                )
            }
            return
        }

        val downloadedFiles = dir.walkTopDown()
            .filter { it.isFile && !it.name.endsWith(".aria2") && it.length() > 0L }
            .toList()

        if (downloadedFiles.isEmpty()) {
            DownloadStore.updateTask(initialTask.id) {
                it.copy(
                    state = DownloadState.FAILED,
                    speedBytesPerSec = 0.0,
                    activeConnections = 0,
                    error = "File hasil unduhan kosong"
                )
            }
            return
        }

        val primaryOut = if (outFile.exists() && outFile.length() > 0L) outFile else downloadedFiles.maxBy { it.length() }
        if (!isMagnet && IdmEngine.isHtmlFile(primaryOut) && !resolvedName.endsWith(".html", true) && !resolvedName.endsWith(".htm", true)) {
            DownloadStore.updateTask(initialTask.id) {
                it.copy(
                    state = DownloadState.FAILED,
                    needsCookie = true,
                    speedBytesPerSec = 0.0,
                    activeConnections = 0,
                    error = "File berupa halaman HTML. Gunakan Ambil Cookie."
                )
            }
            return
        }

        val finalTotal = downloadedFiles.sumOf { it.length() }
        var savedUri = ""
        for (f in downloadedFiles) {
            val uri = IdmEngine.exportToDownloads(ctx, f, f.name, resolvedMime)
            if (f == primaryOut) savedUri = uri
        }
        if (savedUri.isBlank()) savedUri = IdmEngine.exportToDownloads(ctx, primaryOut, primaryOut.name, resolvedMime)
        runCatching { dir.deleteRecursively() }

        val doneSegs = listOf(SegmentSnapshot(0, 0L, finalTotal, (finalTotal - 1L).coerceAtLeast(0L), SegmentState.DONE))
        DownloadStore.updateTelemetry(initialTask.id, finalTotal, finalTotal, 0.0, 0L, 0, doneSegs)
        var finishedTask: DownloadTask? = null
        DownloadStore.updateTask(initialTask.id) {
            val updated = it.copy(
                fileName = primaryOut.name,
                downloadedBytes = finalTotal,
                totalBytes = finalTotal,
                speedBytesPerSec = 0.0,
                etaSeconds = 0L,
                activeConnections = 0,
                savedUri = savedUri,
                state = DownloadState.COMPLETED,
                completedAt = System.currentTimeMillis(),
                segments = doneSegs
            )
            finishedTask = updated
            updated
        }
        finishedTask?.let(onComplete)
    }

    /**
     * Converts aria2's hex bitfield + exact pieceLength + in-flight completedLength into up to 20 SegmentSnapshots
     * so total filled bar always matches overall download percentage accurately at 60-120fps.
     */
    private fun buildSegmentsFromBitfield(
        bitfield: String,
        pieceLength: Long,
        total: Long,
        completed: Long,
        isActive: Boolean,
        targetBuckets: Int
    ): List<SegmentSnapshot> {
        if (total <= 0L) return emptyList()
        val totalPieces = ((total + pieceLength - 1L) / pieceLength).toInt().coerceAtLeast(1)
        if (bitfield.isBlank()) {
            return listOf(
                SegmentSnapshot(
                    id = 0,
                    start = 0L,
                    current = completed.coerceIn(0L, total),
                    end = (total - 1L).coerceAtLeast(0L),
                    state = if (isActive) SegmentState.ACTIVE else SegmentState.WAITING
                )
            )
        }

        // Decode piece completion bits accurately (ignoring hex padding bits beyond totalPieces)
        val pieceDone = BooleanArray(totalPieces)
        var totalDonePieces = 0
        for (p in 0 until totalPieces) {
            val hexIdx = p / 4
            if (hexIdx < bitfield.length) {
                val nibble = bitfield[hexIdx].digitToIntOrNull(16) ?: 0
                val bitInNibble = 3 - (p % 4)
                val isDone = ((nibble shr bitInNibble) and 1) == 1
                pieceDone[p] = isDone
                if (isDone) totalDonePieces++
            }
        }

        val doneBytesFromBits = (totalDonePieces.toLong() * pieceLength).coerceAtMost(total)
        val inFlightBytes = (completed - doneBytesFromBits).coerceAtLeast(0L)

        // Match visual segment count directly to configured thread count (e.g. 4T -> 4 segments, 8T -> 8, 16T -> 16, 32T -> 32)
        val bucketCount = targetBuckets.coerceIn(1, totalPieces.coerceAtLeast(1)).coerceAtMost(32)
        val list = ArrayList<SegmentSnapshot>(bucketCount)
        val bucketCompleted = LongArray(bucketCount)
        val bucketTotal = LongArray(bucketCount)
        val bucketStarts = LongArray(bucketCount)
        val bucketEnds = LongArray(bucketCount)

        var incompleteBucketCount = 0
        for (i in 0 until bucketCount) {
            val pStart = (i * totalPieces) / bucketCount
            val pEnd = (((i + 1) * totalPieces) / bucketCount).coerceAtLeast(pStart + 1).coerceAtMost(totalPieces)
            val bStart = (pStart.toLong() * pieceLength).coerceAtMost(total)
            val bEnd = if (i == bucketCount - 1) total - 1L else ((pEnd.toLong() * pieceLength) - 1L).coerceAtMost(total - 1L)
            bucketStarts[i] = bStart
            bucketEnds[i] = bEnd
            bucketTotal[i] = (bEnd - bStart + 1L).coerceAtLeast(1L)

            var doneInBucket = 0L
            for (p in pStart until pEnd) {
                if (pieceDone[p]) {
                    val pByteEnd = (((p + 1).toLong() * pieceLength) - 1L).coerceAtMost(total - 1L)
                    doneInBucket += (pByteEnd - (p.toLong() * pieceLength) + 1L).coerceAtLeast(0L)
                }
            }
            bucketCompleted[i] = doneInBucket.coerceAtMost(bucketTotal[i])
            if (bucketCompleted[i] < bucketTotal[i]) incompleteBucketCount++
        }

        // Distribute in-flight bytes evenly across active incomplete buckets so bar matches real %
        var extraLeft = inFlightBytes
        if (extraLeft > 0L && incompleteBucketCount > 0) {
            val share = (extraLeft / incompleteBucketCount).coerceAtLeast(1L)
            for (i in 0 until bucketCount) {
                if (extraLeft <= 0L) break
                val room = (bucketTotal[i] - bucketCompleted[i]).coerceAtLeast(0L)
                if (room > 0L) {
                    val add = share.coerceAtMost(room).coerceAtMost(extraLeft)
                    bucketCompleted[i] += add
                    extraLeft -= add
                }
            }
        }

        for (i in 0 until bucketCount) {
            val bDone = bucketCompleted[i]
            val bTot = bucketTotal[i]
            val cur = bucketStarts[i] + bDone
            val segState = when {
                bDone >= bTot -> SegmentState.DONE
                isActive && bDone > 0L -> SegmentState.ACTIVE
                else -> SegmentState.WAITING
            }
            list += SegmentSnapshot(i, bucketStarts[i], cur, bucketEnds[i], segState)
        }
        return list
    }

    private fun rpcCall(port: Int, secret: String, method: String, params: JSONArray): JSONObject? {
        return runCatching {
            val fullParams = JSONArray().apply {
                put("token:$secret")
                for (i in 0 until params.length()) put(params.get(i))
            }
            val payload = JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", "sdm")
                .put("method", method)
                .put("params", fullParams)
            val req = Request.Builder()
                .url("http://127.0.0.1:$port/jsonrpc")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            rpcClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                JSONObject(body)
            }
        }.getOrNull()
    }
}
