package dev.wumbo.sdm.data

import java.util.Locale

enum class DownloadState {
    QUEUED,
    CONNECTING,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED
}

enum class SegmentState {
    WAITING,
    ACTIVE,
    RESCUING,
    DONE
}

data class SegmentSnapshot(
    val id: Int,
    val start: Long,
    val current: Long,
    val end: Long,
    val state: SegmentState
) {
    val total: Long get() = (end - start + 1L).coerceAtLeast(1L)
    val downloaded: Long get() = (current - start).coerceIn(0L, total)
    val progress: Float get() = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
}

data class DownloadTask(
    val id: Long,
    val url: String,
    val finalUrl: String = url,
    val fileName: String,
    val mimeType: String = "application/octet-stream",
    val savedUri: String = "",
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Double = 0.0,
    val etaSeconds: Long = -1L,
    val activeConnections: Int = 0,
    val supportsRange: Boolean = false,
    val state: DownloadState = DownloadState.QUEUED,
    val error: String = "",
    val needsCookie: Boolean = false,
    val segments: List<SegmentSnapshot> = emptyList(),
    val cookie: String = "",
    val referer: String = "",
    val userAgent: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long = 0L
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

object Formatters {
    fun formatSpeedExact(bytesPerSec: Double): String {
        if (bytesPerSec <= 0.5) return "0 B/s"
        return when {
            bytesPerSec >= 1024.0 * 1024.0 -> String.format(Locale.US, "%.2f MB/s", bytesPerSec / (1024.0 * 1024.0))
            bytesPerSec >= 1024.0 -> String.format(Locale.US, "%.1f KB/s", bytesPerSec / 1024.0)
            else -> String.format(Locale.US, "%.0f B/s", bytesPerSec)
        }
    }

    fun formatBytesExact(bytes: Long): String {
        if (bytes < 0L) return "?"
        return when {
            bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0L) return "--"
        val isId = SdmPrefs.settings.value.language == AppLanguage.ID
        val hU = if (isId) "j" else "h"
        val sU = if (isId) "d" else "s"
        if (seconds == 0L) return "0$sU"
        val h = seconds / 3600L
        val m = (seconds % 3600L) / 60L
        val s = seconds % 60L
        return when {
            h > 0L -> String.format(Locale.US, "%d%s %02dm", h, hU, m)
            m > 0L -> String.format(Locale.US, "%dm %02d%s", m, s, sU)
            else -> String.format(Locale.US, "%d%s", s, sU)
        }
    }
}
