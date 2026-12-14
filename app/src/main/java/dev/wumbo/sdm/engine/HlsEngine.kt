package dev.wumbo.sdm.engine

import android.content.Context
import dev.wumbo.sdm.data.DownloadState
import dev.wumbo.sdm.data.DownloadStore
import dev.wumbo.sdm.data.DownloadTask
import dev.wumbo.sdm.data.SdmPrefs
import dev.wumbo.sdm.data.SegmentSnapshot
import dev.wumbo.sdm.data.SegmentState
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * Native multi-thread HLS (.m3u8) video stream downloader & merger.
 * Automatically picks the highest-bitrate variant from master playlists, downloads
 * all media segments in parallel (4..32 threads), and merges them into one playable video file.
 */
object HlsEngine {
    private class ActiveHlsRun(
        val cancelFlag: AtomicBoolean = AtomicBoolean(false),
        var pool: ExecutorService? = null
    )

    private val activeRuns = ConcurrentHashMap<Long, ActiveHlsRun>()

    fun isHlsUrl(url: String): Boolean {
        val lower = url.lowercase().substringBefore('?')
        return lower.endsWith(".m3u8") || lower.contains(".m3u8/")
    }

    fun pause(taskId: Long) {
        activeRuns.remove(taskId)?.let { run ->
            run.cancelFlag.set(true)
            runCatching { run.pool?.shutdownNow() }
        }
    }

    fun cancelAndDiscard(ctx: Context, taskId: Long) {
        pause(taskId)
        thread { runCatching { File(ctx.filesDir, "work/hls_$taskId").deleteRecursively() } }
    }

    fun start(
        ctx: Context,
        taskId: Long,
        onComplete: (DownloadTask) -> Unit = {}
    ): Boolean {
        val task = DownloadStore.getTask(taskId) ?: return false
        if (!isHlsUrl(task.url)) return false
        if (activeRuns.containsKey(taskId)) return true

        val run = ActiveHlsRun()
        activeRuns[taskId] = run

        DownloadStore.updateTask(taskId, persist = false) {
            it.copy(state = DownloadState.CONNECTING, error = "", needsCookie = false)
        }

        thread(name = "hls-master-$taskId") {
            try {
                executeHls(ctx.applicationContext, task, run, onComplete)
            } catch (e: Throwable) {
                if (!run.cancelFlag.get()) {
                    DownloadStore.updateTask(taskId) {
                        it.copy(
                            state = DownloadState.FAILED,
                            speedBytesPerSec = 0.0,
                            activeConnections = 0,
                            error = e.message ?: "HLS download failed"
                        )
                    }
                }
            } finally {
                activeRuns.remove(taskId)
                runCatching { run.pool?.shutdownNow() }
            }
        }
        return true
    }

    private fun executeHls(
        ctx: Context,
        task: DownloadTask,
        run: ActiveHlsRun,
        onComplete: (DownloadTask) -> Unit
    ) {
        val taskClient = IdmEngine.newTaskClient()
        val settings = SdmPrefs.settings.value
        val threads = settings.threads.coerceIn(4, 32)
        val dir = File(ctx.filesDir, "work/hls_${task.id}").apply { mkdirs() }

        fun fetchText(url: String): String {
            val req = buildReq(url, task)
            taskClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HLS HTTP ${resp.code}")
                return resp.body?.string().orEmpty()
            }
        }

        // 1. Fetch playlist (resolve master -> highest-bandwidth variant if needed)
        var mediaPlaylistUrl = task.url
        var playlistText = fetchText(mediaPlaylistUrl)
        if (run.cancelFlag.get()) return

        if (playlistText.contains("#EXT-X-STREAM-INF")) {
            val bestVariant = pickHighestBandwidthVariant(mediaPlaylistUrl, playlistText)
            if (bestVariant != null) {
                mediaPlaylistUrl = bestVariant
                playlistText = fetchText(mediaPlaylistUrl)
            }
        }
        if (run.cancelFlag.get()) return

        val segmentUrls = parseSegmentUrls(mediaPlaylistUrl, playlistText)
        if (segmentUrls.isEmpty()) {
            throw IllegalStateException("No playable video segments found in .m3u8")
        }

        val totalSegs = segmentUrls.size
        val baseName = task.fileName
            .substringBeforeLast('.')
            .ifBlank { "hls_video_${task.id}" }
        val outFileName = "$baseName.ts"

        DownloadStore.updateTask(task.id, persist = true) {
            it.copy(
                fileName = outFileName,
                mimeType = "video/mp2t",
                state = DownloadState.RUNNING
            )
        }

        val doneCount = AtomicInteger(0)
        val totalBytesDl = AtomicLong(0L)
        val activeConns = AtomicInteger(0)
        val sampler = SpeedSampler(1000L)
        val segDoneFlags = BooleanArray(totalSegs)

        val pool = Executors.newFixedThreadPool(threads.coerceAtMost(totalSegs))
        run.pool = pool
        val latch = CountDownLatch(totalSegs)
        val failed = AtomicBoolean(false)

        val monitorDone = AtomicBoolean(false)
        val monitor = thread(name = "hls-tel-${task.id}") {
            var lastUiPush = 0L
            while (!monitorDone.get() && !run.cancelFlag.get()) {
                val now = System.currentTimeMillis()
                val done = doneCount.get()
                val dl = totalBytesDl.get()
                val estTotal = if (done > 0) (dl * totalSegs) / done else (totalSegs * 512L * 1024L)
                val spd = sampler.speedBytesPerSec(now)
                val rem = (estTotal - dl).coerceAtLeast(0L)
                val eta = if (spd > 100.0) (rem / spd).toLong() else -1L
                val buckets = threads.coerceAtMost(totalSegs).coerceIn(1, 32)
                val snap = buildHlsBuckets(segDoneFlags, buckets, estTotal, activeConns.get() > 0)

                DownloadStore.updateTelemetry(task.id, dl, estTotal, spd, eta, activeConns.get(), snap)
                if (now - lastUiPush >= 400L) {
                    lastUiPush = now
                    DownloadStore.updateTask(task.id, persist = false) {
                        it.copy(
                            downloadedBytes = dl,
                            totalBytes = estTotal,
                            speedBytesPerSec = spd,
                            etaSeconds = eta,
                            activeConnections = activeConns.get(),
                            segments = snap
                        )
                    }
                }
                Thread.sleep(40L)
            }
        }

        for (i in 0 until totalSegs) {
            val segUrl = segmentUrls[i]
            val segFile = File(dir, "seg_%06d.ts".format(i))
            pool.execute {
                try {
                    if (run.cancelFlag.get() || failed.get()) return@execute
                    if (segFile.exists() && segFile.length() > 0L) {
                        segDoneFlags[i] = true
                        totalBytesDl.addAndGet(segFile.length())
                        doneCount.incrementAndGet()
                        return@execute
                    }
                    activeConns.incrementAndGet()
                    try {
                        downloadSingleSegment(taskClient, segUrl, task, segFile, sampler, totalBytesDl, run)
                        segDoneFlags[i] = true
                        doneCount.incrementAndGet()
                    } finally {
                        activeConns.decrementAndGet()
                    }
                } catch (_: Throwable) {
                    if (!run.cancelFlag.get()) failed.set(true)
                } finally {
                    latch.countDown()
                }
            }
        }

        latch.await()
        monitorDone.set(true)
        runCatching { monitor.join(400) }
        if (run.cancelFlag.get()) return
        if (failed.get()) throw IllegalStateException("Some HLS video segments failed to download")

        // Merge segments sequentially into one playable video file
        val merged = File(dir, outFileName)
        val copyBuf = ByteArray(256 * 1024)
        BufferedOutputStream(FileOutputStream(merged), 256 * 1024).use { out ->
            for (i in 0 until totalSegs) {
                val segFile = File(dir, "seg_%06d.ts".format(i))
                if (segFile.exists()) {
                    FileInputStream(segFile).use { input ->
                        while (true) {
                            val n = input.read(copyBuf)
                            if (n == -1) break
                            out.write(copyBuf, 0, n)
                        }
                    }
                }
            }
        }

        val finalSize = merged.length()
        val savedUri = IdmEngine.exportToDownloads(ctx, merged, outFileName, "video/mp2t")
        runCatching { dir.deleteRecursively() }

        val doneSnap = listOf(SegmentSnapshot(0, 0L, finalSize, (finalSize - 1L).coerceAtLeast(0L), SegmentState.DONE))
        DownloadStore.updateTelemetry(task.id, finalSize, finalSize, 0.0, 0L, 0, doneSnap)
        var finishedTask: DownloadTask? = null
        DownloadStore.updateTask(task.id) {
            val u = it.copy(
                fileName = outFileName,
                downloadedBytes = finalSize,
                totalBytes = finalSize,
                speedBytesPerSec = 0.0,
                etaSeconds = 0L,
                activeConnections = 0,
                savedUri = savedUri,
                state = DownloadState.COMPLETED,
                completedAt = System.currentTimeMillis(),
                segments = doneSnap
            )
            finishedTask = u
            u
        }
        finishedTask?.let(onComplete)
    }

    private fun downloadSingleSegment(
        client: okhttp3.OkHttpClient,
        url: String,
        task: DownloadTask,
        dest: File,
        sampler: SpeedSampler,
        totalBytesDl: AtomicLong,
        run: ActiveHlsRun
    ) {
        val buf = ByteArray(64 * 1024)
        var attempt = 0
        while (attempt < 5 && !run.cancelFlag.get()) {
            try {
                client.newCall(buildReq(url, task)).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    val body = resp.body ?: throw IllegalStateException("Empty segment")
                    val tmp = File(dest.parentFile, "${dest.name}.part")
                    FileOutputStream(tmp).use { out ->
                        val stream = body.byteStream()
                        while (!run.cancelFlag.get()) {
                            val n = stream.read(buf)
                            if (n == -1) break
                            if (n > 0) {
                                out.write(buf, 0, n)
                                totalBytesDl.addAndGet(n.toLong())
                                sampler.record(n.toLong())
                            }
                        }
                    }
                    if (!run.cancelFlag.get()) tmp.renameTo(dest)
                    return
                }
            } catch (e: Throwable) {
                attempt++
                if (attempt >= 5 || run.cancelFlag.get()) throw e
                Thread.sleep(250L * attempt)
            }
        }
    }

    private fun buildReq(url: String, task: DownloadTask): Request {
        val ua = task.userAgent.ifBlank {
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
        }
        return Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .apply {
                if (task.cookie.isNotBlank()) header("Cookie", task.cookie)
                if (task.referer.isNotBlank()) header("Referer", task.referer)
            }
            .build()
    }

    private fun pickHighestBandwidthVariant(baseUrl: String, text: String): String? {
        val lines = text.lines().map { it.trim() }
        var bestBw = -1L
        var bestUrl: String? = null
        for (i in lines.indices) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                val bw = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val nextUrl = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }
                if (nextUrl != null && bw >= bestBw) {
                    bestBw = bw
                    bestUrl = resolveUrl(baseUrl, nextUrl)
                }
            }
        }
        return bestUrl
    }

    private fun parseSegmentUrls(baseUrl: String, text: String): List<String> {
        val out = ArrayList<String>()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isBlank() || line.startsWith("#")) continue
            out += resolveUrl(baseUrl, line)
        }
        return out
    }

    private fun resolveUrl(base: String, rel: String): String {
        if (rel.startsWith("http://", true) || rel.startsWith("https://", true)) return rel
        return runCatching { URI(base).resolve(rel).toString() }.getOrDefault(rel)
    }

    private fun buildHlsBuckets(
        doneFlags: BooleanArray,
        buckets: Int,
        estTotal: Long,
        active: Boolean
    ): List<SegmentSnapshot> {
        val total = doneFlags.size.coerceAtLeast(1)
        val out = ArrayList<SegmentSnapshot>(buckets)
        val bytesPerBucket = (estTotal / buckets).coerceAtLeast(1L)
        for (b in 0 until buckets) {
            val sIdx = (b * total) / buckets
            val eIdx = (((b + 1) * total) / buckets).coerceAtLeast(sIdx + 1).coerceAtMost(total)
            var doneInB = 0
            for (k in sIdx until eIdx) if (doneFlags[k]) doneInB++
            val frac = doneInB.toFloat() / (eIdx - sIdx).coerceAtLeast(1).toFloat()
            val startB = b * bytesPerBucket
            val endB = if (b == buckets - 1) (estTotal - 1L).coerceAtLeast(startB) else (startB + bytesPerBucket - 1L)
            val curB = startB + ((endB - startB + 1L) * frac).toLong()
            val state = when {
                doneInB >= (eIdx - sIdx) -> SegmentState.DONE
                active && doneInB > 0 -> SegmentState.ACTIVE
                else -> SegmentState.WAITING
            }
            out += SegmentSnapshot(b, startB, curB, endB, state)
        }
        return out
    }
}
