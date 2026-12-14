package dev.wumbo.sdm.data

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import dev.wumbo.sdm.BuildConfig
import dev.wumbo.sdm.R
import dev.wumbo.sdm.SdmApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

data class AppUpdateInfo(
    val versionTag: String,
    val title: String,
    val notes: String,
    val apkUrl: String,
    val releasePageUrl: String
)

object UpdateChecker {
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/Wumbo-11/Minis/releases/latest"
    private const val UPDATE_NOTIF_ID = 2002

    private val checkedOnce = AtomicBoolean(false)
    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    private val _dismissedInSession = MutableStateFlow(false)
    val dismissedInSession: StateFlow<Boolean> = _dismissedInSession.asStateFlow()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    fun dismissBanner() {
        _dismissedInSession.value = true
    }

    fun checkInBackground(ctx: Context, force: Boolean = false) {
        if (!force && !checkedOnce.compareAndSet(false, true)) return
        val appCtx = ctx.applicationContext
        thread(name = "minis-update-check") {
            runCatching {
                val req = Request.Builder()
                    .url(LATEST_RELEASE_API)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Minis-Android/${BuildConfig.VERSION_NAME}")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return@use
                    val json = JSONObject(body)
                    val tag = json.optString("tag_name").trim()
                    if (tag.isBlank()) return@use
                    if (!isNewerVersion(remote = tag, current = BuildConfig.VERSION_NAME)) return@use

                    val releaseUrl = json.optString("html_url", "https://github.com/Wumbo-11/Minis/releases/latest")
                    val assets = json.optJSONArray("assets")
                    var apkUrl = ""
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val a = assets.getJSONObject(i)
                            val name = a.optString("name")
                            if (name.endsWith(".apk", ignoreCase = true)) {
                                apkUrl = a.optString("browser_download_url")
                                break
                            }
                        }
                    }

                    val info = AppUpdateInfo(
                        versionTag = tag,
                        title = json.optString("name").ifBlank { "Minis $tag" },
                        notes = json.optString("body").trim(),
                        apkUrl = apkUrl,
                        releasePageUrl = releaseUrl
                    )
                    _availableUpdate.value = info
                    _dismissedInSession.value = false
                    maybePostUpdateNotification(appCtx, info)
                }
            }
        }
    }

    private fun maybePostUpdateNotification(ctx: Context, info: AppUpdateInfo) {
        val prefs = ctx.getSharedPreferences("sdm_prefs", Context.MODE_PRIVATE)
        val lastNotified = prefs.getString("last_notified_update_tag", "").orEmpty()
        if (lastNotified == info.versionTag) return
        prefs.edit().putString("last_notified_update_tag", info.versionTag).apply()

        val targetUrl = info.apkUrl.ifBlank { info.releasePageUrl }
        val openIntent = PendingIntent.getActivity(
            ctx,
            UPDATE_NOTIF_ID,
            Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val nm = ctx.getSystemService(NotificationManager::class.java)
        val notif = NotificationCompat.Builder(ctx, SdmApp.CHANNEL_COMPLETED)
            .setSmallIcon(R.drawable.ic_sdm_tile)
            .setContentTitle("Minis ${info.versionTag} Available")
            .setContentText("A new version of Minis is ready. Tap to download the update.")
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(UPDATE_NOTIF_ID, notif) }
    }

    internal fun isNewerVersion(remote: String, current: String): Boolean {
        val r = parseSemver(remote)
        val c = parseSemver(current)
        val len = maxOf(r.size, c.size)
        for (i in 0 until len) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    private fun parseSemver(raw: String): List<Int> {
        val clean = raw.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        return clean.split('.').map { it.toIntOrNull() ?: 0 }
    }
}
