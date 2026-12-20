package dev.wumbo.sdm.capture

import android.content.ClipboardManager
import android.content.Context
import dev.wumbo.sdm.data.DownloadState
import dev.wumbo.sdm.data.DownloadStore
import dev.wumbo.sdm.data.RadarItem
import dev.wumbo.sdm.data.RadarStore
import dev.wumbo.sdm.service.DownloadService

object LinkCatcher {
    private val URL_REGEX = Regex("(https?://[^\\s\"'<>]+|magnet:\\?xt=[^\\s\"'<>]+)", RegexOption.IGNORE_CASE)
    private val DOWNLOAD_EXT_REGEX = Regex(
        "\\.(zip|rar|7z|tar|gz|bz2|xz|apk|apks|xapk|mp4|mkv|webm|avi|mov|mp3|flac|aac|ogg|wav|pdf|iso|img|exe|msi|dmg|deb|rpm|bin|torrent)(\\?.*)?$",
        RegexOption.IGNORE_CASE
    )

    @Volatile
    private var lastUrl: String = ""
    @Volatile
    private var lastCaughtMs: Long = 0L

    fun extractUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return URL_REGEX.find(raw.trim())?.value?.trimEnd('.', ',', ')', ']')
    }

    fun looksDownloadable(url: String): Boolean {
        if (url.startsWith("magnet:", ignoreCase = true)) return true
        if (url.contains("pixeldrain.com/u/", ignoreCase = true) || url.contains("pixeldrain.com/api/file/", ignoreCase = true)) return true
        return DOWNLOAD_EXT_REGEX.containsMatchIn(url) || MediaExtractor.isSocialOrPageHost(url)
    }

    fun readClipboardUrl(ctx: Context): String? {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        val text = clip.getItemAt(0)?.coerceToText(ctx)?.toString()
        return extractUrl(text)
    }

    @Synchronized
    fun dispatchIfNew(ctx: Context, url: String, force: Boolean = false): Boolean {
        val now = System.currentTimeMillis()
        if (url == lastUrl && now - lastCaughtMs < 8000L) {
            return false
        }
        val existingActive = DownloadStore.tasks.value.firstOrNull { t ->
            (t.url == url || t.finalUrl == url) &&
                (t.state == DownloadState.QUEUED ||
                    t.state == DownloadState.CONNECTING ||
                    t.state == DownloadState.RUNNING)
        }
        if (existingActive != null && !force) {
            DownloadStore.showOverlay(existingActive.id, minimized = false)
            return false
        }

        lastUrl = url
        lastCaughtMs = now

        if (url.startsWith("magnet:", ignoreCase = true)) {
            RadarStore.add(RadarItem(url, "Magnet Torrent", "Torrent"))
            DownloadService.enqueue(ctx, url, showFloating = true)
            return true
        }

        if (MediaExtractor.isSocialOrPageHost(url) && !DOWNLOAD_EXT_REGEX.containsMatchIn(url)) {
            DownloadService.extractAndMaybeEnqueue(ctx, url)
            return true
        }

        DownloadService.enqueue(ctx, url, showFloating = true)
        return true
    }
}
