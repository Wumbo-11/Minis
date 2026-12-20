package dev.wumbo.sdm.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.Message
import android.provider.Settings
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import dev.wumbo.sdm.capture.AdBlockEngine
import dev.wumbo.sdm.capture.LinkCatcher
import dev.wumbo.sdm.capture.MediaExtractor
import dev.wumbo.sdm.data.BackgroundStyle
import dev.wumbo.sdm.data.DownloadStore
import dev.wumbo.sdm.data.RadarItem
import dev.wumbo.sdm.data.RadarStore
import dev.wumbo.sdm.data.SdmPrefs
import dev.wumbo.sdm.data.rememberSdmStrings
import dev.wumbo.sdm.service.DownloadService
import dev.wumbo.sdm.ui.components.ThemeBackgroundCanvas
import dev.wumbo.sdm.ui.theme.SdmTheme
import dev.wumbo.sdm.ui.theme.isSdmDarkTheme
import kotlin.math.abs

/**
 * Floating translucent Activity hosting the AdBlock + Real-Time Media Sniffer WebView.
 * Runs in a genuine Activity context so WebView is 100% crash-free across Android 9-15+.
 */
class SnifferBrowserActivity : ComponentActivity() {
    private var reopenOverlayOnExit = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DownloadStore.hideOverlay()
        val initialUrl = intent.getStringExtra(EXTRA_URL)
            ?.takeIf { it.isNotBlank() }
            ?: SdmPrefs.settings.value.browserHomepage.ifBlank { "https://www.google.com" }

        setContent {
            SdmTheme {
                SnifferBrowserContent(
                    initialUrl = initialUrl,
                    onSwitchToTab = { tabIdx ->
                        DownloadStore.selectTab(tabIdx)
                        reopenOverlayOnExit = true
                        finish()
                    },
                    onClose = {
                        reopenOverlayOnExit = false
                        finish()
                    },
                    onDownloadStarted = {
                        DownloadStore.selectTab(1)
                        reopenOverlayOnExit = true
                        finish()
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!isChangingConfigurations && reopenOverlayOnExit && Settings.canDrawOverlays(this)) {
            DownloadService.showOverlay(this)
        }
    }

    companion object {
        private const val EXTRA_URL = "url"

        fun launch(ctx: Context, url: String? = null) {
            val i = Intent(ctx, SnifferBrowserActivity::class.java).apply {
                if (!url.isNullOrBlank()) putExtra(EXTRA_URL, url)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun SnifferBrowserContent(
    initialUrl: String,
    onSwitchToTab: (Int) -> Unit,
    onClose: () -> Unit,
    onDownloadStarted: () -> Unit
) {
    val s = rememberSdmStrings()
    val sdmSettings by SdmPrefs.settings.collectAsState()
    val radarItems by RadarStore.items.collectAsState()

    val opacity = sdmSettings.overlayOpacity.coerceIn(0.35f, 1.0f)
    val hasCustomBg = sdmSettings.backgroundStyle != BackgroundStyle.NONE

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.30f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClose() },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.66f)
                .padding(horizontal = 6.dp)
                .clip(RoundedCornerShape(24.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { /* consume clicks */ },
            shape = RoundedCornerShape(24.dp),
            color = if (hasCustomBg) {
                MaterialTheme.colorScheme.surface.copy(alpha = (opacity * 0.72f).coerceIn(0.25f, 0.95f))
            } else {
                MaterialTheme.colorScheme.surface.copy(alpha = opacity)
            },
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            tonalElevation = 10.dp,
            shadowElevation = 18.dp
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (hasCustomBg) {
                    ThemeBackgroundCanvas(
                        style = sdmSettings.backgroundStyle,
                        modifier = Modifier.matchParentSize()
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (hasCustomBg) Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = (opacity * 0.72f).coerceIn(0.25f, 0.95f)))
                            else Modifier
                        )
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Unified SDM Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (radarItems.isNotEmpty()) "Minis ${radarItems.size}" else "Minis",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }

                        val tabNames = listOf(s.tabDownloads, s.tabCompleted, s.tabSettings)
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            tabNames.forEachIndexed { idx, label ->
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.clickable { onSwitchToTab(idx + 1) }
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Tutup", modifier = Modifier.size(18.dp))
                        }
                    }

                    EmbeddedSnifferBrowser(
                        initialUrl = initialUrl,
                        onDownloadStarted = onDownloadStarted,
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    )
                }
            }
        }
    }
}

class BrowserController {
    var isDesktopMode by mutableStateOf(false)
    var showTabsStrip by mutableStateOf(false)
    internal var onToggleDesktop: () -> Unit = {}
    internal var onReload: () -> Unit = {}
    internal var onAddTab: () -> Unit = {}
    internal var onGrabMedia: () -> Unit = {}

    fun toggleDesktopMode() = onToggleDesktop()
    fun reload() = onReload()
    fun addTab() = onAddTab()
    fun grabMedia() = onGrabMedia()
}

data class BrowserTabItem(
    val id: Long,
    val url: String,
    val title: String,
    val draftInput: String? = null
)

/**
 * Process-scoped persistent session store for the embedded SDM browser & floating window size.
 * Survives overlay minimize/restore and HorizontalPager tab switches without reloading to Google
 * or destroying active WebViews (fixes blank search & reset-on-minimize bugs).
 */
object BrowserSessionStore {
    val tabs = mutableStateListOf<BrowserTabItem>()
    var activeTabIndex by mutableIntStateOf(0)
    var nextTabId = 2
    val webViews = HashMap<Long, WebView>()

    var browserHeightDp by androidx.compose.runtime.mutableFloatStateOf(390f)
    var isBrowserFullScreen by mutableStateOf(false)
    var otherTabsDeltaDp by androidx.compose.runtime.mutableFloatStateOf(0f)

    fun ensureInitialized(initialUrl: String) {
        if (tabs.isEmpty()) {
            tabs.add(BrowserTabItem(1L, initialUrl, "Tab 1"))
            activeTabIndex = 0
        }
    }

    fun addTab(url: String): BrowserTabItem {
        val id = nextTabId++.toLong()
        val item = BrowserTabItem(id, url, "Tab ${tabs.size + 1}")
        tabs.add(item)
        activeTabIndex = tabs.lastIndex
        return item
    }

    fun closeTab(index: Int) {
        if (tabs.size <= 1 || index !in tabs.indices) return
        val removed = tabs.removeAt(index)
        webViews.remove(removed.id)?.let { wv ->
            runCatching {
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.stopLoading()
                wv.destroy()
            }
        }
        if (activeTabIndex >= tabs.size) {
            activeTabIndex = tabs.lastIndex
        }
    }

    fun updateTabById(tabId: Long, transform: (BrowserTabItem) -> BrowserTabItem) {
        val idx = tabs.indexOfFirst { it.id == tabId }
        if (idx >= 0) {
            tabs[idx] = transform(tabs[idx])
        }
    }

    fun activeWebView(): WebView? {
        val idx = activeTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
        val id = tabs.getOrNull(idx)?.id ?: return null
        return webViews[id]
    }
}

private const val SMART_DARK_ON_JS = """
(function(){
    try {
        function getLum(el) {
            if (!el) return -1;
            var bg = window.getComputedStyle(el).backgroundColor;
            var m = bg && bg.match(/[\d.]+/g);
            if (!m || m.length < 3) return -1;
            var a = m.length >= 4 ? parseFloat(m[3]) : 1;
            if (a < 0.15) return -1;
            return (0.299 * (+m[0]) + 0.587 * (+m[1]) + 0.114 * (+m[2])) / 255;
        }
        var lumBody = getLum(document.body);
        var lumHtml = getLum(document.documentElement);
        var effectiveLum = lumBody >= 0 ? lumBody : lumHtml;
        var old = document.getElementById('sdm-dark-css');
        if (effectiveLum >= 0 && effectiveLum <= 0.45) {
            if (old) old.remove();
            return;
        }
        if (old) return;
        var s = document.createElement('style');
        s.id = 'sdm-dark-css';
        s.textContent = [
            ':root { color-scheme: dark !important; }',
            'html, body { background-color: #121212 !important; color: #e4e4e7 !important; }',
            'div:not([style*="background-image"]), header, nav, main, article, section, aside, footer, ul, ol, li, table, thead, tbody, tr, th, td, form, fieldset, dialog { background-color: #141418 !important; color: #e4e4e7 !important; border-color: #2c2c32 !important; }',
            'p, span, h1, h2, h3, h4, h5, h6, label, blockquote, small, strong, em, b, i, cite { color: #e4e4e7 !important; }',
            'a, a * { color: #8ab4f8 !important; }',
            'input, textarea, select, button { background-color: #222228 !important; color: #f4f4f5 !important; border-color: #3a3a44 !important; }',
            'img, video, picture, canvas, svg { background-color: transparent !important; }'
        ].join('\n');
        (document.head || document.documentElement).appendChild(s);
    } catch(e){}
})();
"""

private fun applyWebDarkMode(wv: WebView, enabled: Boolean) {
    wv.setBackgroundColor(
        if (enabled) android.graphics.Color.parseColor("#121212") else android.graphics.Color.WHITE
    )
    runCatching {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, enabled)
        }
    }
    wv.evaluateJavascript(if (enabled) SMART_DARK_ON_JS else SMART_DARK_OFF_JS, null)
}

private const val SMART_DARK_OFF_JS = """
(function(){ var s = document.getElementById('sdm-dark-css'); if (s) s.remove(); })();
"""

private const val GRAB_MEDIA_JS = """
(function(){
    var urls = [];
    document.querySelectorAll('video[src], audio[src], source[src], a[href]').forEach(function(el){
        var u = el.src || el.href || '';
        if (u && u.indexOf('http') === 0) urls.push(u);
    });
    return urls.slice(0, 40).join('\n');
})();
"""

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun EmbeddedSnifferBrowser(
    initialUrl: String = SdmPrefs.settings.value.browserHomepage.ifBlank { "https://www.google.com" },
    controller: BrowserController = remember { BrowserController() },
    onDownloadStarted: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val s = rememberSdmStrings()
    val sdmSettings by SdmPrefs.settings.collectAsState()
    val radarItems by RadarStore.items.collectAsState()
    val isDarkTheme = isSdmDarkTheme()
    val webDarkEnabled = isDarkTheme && sdmSettings.webDarkMode

    val homepage = remember { SdmPrefs.settings.value.browserHomepage.ifBlank { "https://www.google.com" } }
    BrowserSessionStore.ensureInitialized(initialUrl)
    val tabs = BrowserSessionStore.tabs
    val activeTabIndex = BrowserSessionStore.activeTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    val activeTab = tabs[activeTabIndex]

    var urlInput by remember(activeTab.id) { mutableStateOf(activeTab.draftInput ?: activeTab.url) }
    var currentPageUrl by remember(activeTab.id) { mutableStateOf(activeTab.url) }
    var progress by remember { mutableIntStateOf(0) }
    var loadError by remember { mutableStateOf("") }
    var webViewRef by remember(activeTab.id) { mutableStateOf(BrowserSessionStore.webViews[activeTab.id]) }
    var edgeSwipeLeftPx by remember { mutableFloatStateOf(0f) }
    var edgeSwipeRightPx by remember { mutableFloatStateOf(0f) }

    fun updateAddressInput(newText: String) {
        urlInput = newText
        BrowserSessionStore.updateTabById(activeTab.id) { it.copy(draftInput = newText) }
    }

    val mobileUa = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
    val desktopUa = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

    fun activeWebView(): WebView? = BrowserSessionStore.webViews[activeTab.id] ?: webViewRef

    fun applyViewportMode(wv: WebView, desktop: Boolean) {
        controller.isDesktopMode = desktop
        wv.settings.userAgentString = if (desktop) desktopUa else mobileUa
        wv.settings.useWideViewPort = true
        wv.settings.loadWithOverviewMode = true
        wv.settings.textZoom = if (desktop) 78 else 100
        wv.setInitialScale(if (desktop) 45 else 0)
        wv.reload()
        Toast.makeText(ctx, if (desktop) "Desktop Mode (PC)" else "Mobile Mode", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(webDarkEnabled, webViewRef, activeTab.id) {
        val wv = activeWebView() ?: return@LaunchedEffect
        applyWebDarkMode(wv, webDarkEnabled)
    }

    controller.onToggleDesktop = {
        activeWebView()?.let { applyViewportMode(it, !controller.isDesktopMode) }
    }
    controller.onReload = {
        activeWebView()?.reload()
    }
    controller.onAddTab = {
        BrowserSessionStore.addTab(homepage)
        controller.showTabsStrip = true
    }
    controller.onGrabMedia = {
        activeWebView()?.evaluateJavascript(GRAB_MEDIA_JS) { raw ->
            val lines = raw?.trim('"')?.split("\\n").orEmpty()
            var added = 0
            for (u in lines) {
                if (LinkCatcher.looksDownloadable(u)) {
                    val cookie = runCatching { CookieManager.getInstance().getCookie(currentPageUrl) }.getOrNull().orEmpty()
                    val name = Uri.parse(u).lastPathSegment?.takeIf { it.isNotBlank() } ?: "media"
                    RadarStore.add(RadarItem(u, name, "Grab", cookie, currentPageUrl, activeWebView()?.settings?.userAgentString ?: mobileUa))
                    added++
                }
            }
            Toast.makeText(ctx, if (added > 0) "Found $added download link(s)" else "No new media links found", Toast.LENGTH_SHORT).show()
        }
    }

    fun navigateTo(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return
        val target = when {
            trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) -> trimmed
            trimmed.contains('.') && !trimmed.contains(' ') -> "https://$trimmed"
            else -> "https://www.google.com/search?q=${Uri.encode(trimmed)}"
        }
        loadError = ""
        urlInput = target
        currentPageUrl = target
        BrowserSessionStore.updateTabById(activeTab.id) { it.copy(url = target, draftInput = null) }
        activeWebView()?.loadUrl(target)
    }

    fun triggerDownload(url: String, cookie: String = "", referer: String = "", ua: String = "") {
        DownloadService.enqueue(
            ctx,
            url,
            cookie = cookie,
            referer = referer,
            ua = ua,
            showFloating = Settings.canDrawOverlays(ctx)
        )
        onDownloadStarted()
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = { if (activeWebView()?.canGoBack() == true) activeWebView()?.goBack() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", modifier = Modifier.size(18.dp))
                        }

                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { updateAddressInput(it) },
                            placeholder = { Text(s.browserUrlHint, style = MaterialTheme.typography.labelSmall) },
                            singleLine = true,
                            trailingIcon = if (urlInput.isNotEmpty()) {
                                {
                                    var swipeAccum by remember { mutableFloatStateOf(0f) }
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                updateAddressInput("")
                                            }
                                            .pointerInput(Unit) {
                                                detectHorizontalDragGestures(
                                                    onDragStart = { swipeAccum = 0f },
                                                    onDragEnd = { swipeAccum = 0f },
                                                    onDragCancel = { swipeAccum = 0f },
                                                    onHorizontalDrag = { change, dragAmount ->
                                                        if (dragAmount < 0f) {
                                                            change.consume()
                                                            swipeAccum += -dragAmount
                                                            // Gboard-style swipe-left from delete icon: fast segment/word delete or clear all
                                                            if (swipeAccum > 68f * density) {
                                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                updateAddressInput("")
                                                                swipeAccum = 0f
                                                            } else if (swipeAccum > 24f * density && urlInput.isNotEmpty()) {
                                                                val trimmed = urlInput.trimEnd('/', ' ', '.', '-', '_')
                                                                val cut = trimmed.lastIndexOfAny(charArrayOf('/', ' ', '.', '-', '_'))
                                                                val next = if (cut > 0) trimmed.substring(0, cut) else ""
                                                                updateAddressInput(next)
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                swipeAccum = 0f
                                                            }
                                                        }
                                                    }
                                                )
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.Backspace,
                                            contentDescription = "Clear or swipe left to delete",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            } else null,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { navigateTo(urlInput) }),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (controller.showTabsStrip) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .size(38.dp)
                                .clickable {
                                    controller.showTabsStrip = !controller.showTabsStrip
                                }
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${tabs.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (controller.showTabsStrip) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(38.dp)
                                .clickable { navigateTo(urlInput) }
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Search,
                                    contentDescription = "Search",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // Browser Tabs Strip (toggled by tab count button or + Tab)
                    if (controller.showTabsStrip) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            tabs.forEachIndexed { idx, t ->
                                val selected = idx == activeTabIndex
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.clickable { BrowserSessionStore.activeTabIndex = idx }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = t.title.take(14),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                        if (tabs.size > 1) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = "Close Tab",
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .clickable { BrowserSessionStore.closeTab(idx) },
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                modifier = Modifier.clickable { controller.addTab() }
                            ) {
                                Text(
                                    text = "+ Tab",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // Detected Media Strip (only shown when media/torrents are caught)
                    if (radarItems.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "${s.radarDetected} (${radarItems.size})",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (radarItems.size > 1) {
                                        Text(
                                            text = s.downloadAllBtn,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.clickable {
                                                radarItems.forEach { item ->
                                                    DownloadService.enqueue(
                                                        ctx,
                                                        item.url,
                                                        cookie = item.cookie,
                                                        referer = item.referer,
                                                        ua = item.userAgent,
                                                        showFloating = Settings.canDrawOverlays(ctx)
                                                    )
                                                }
                                                onDownloadStarted()
                                            }
                                        )
                                    }
                                    Text(
                                        text = s.clearBtn,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.clickable { RadarStore.clear() }
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    radarItems.forEach { item ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                                            modifier = Modifier.clickable {
                                                triggerDownload(item.url, item.cookie, item.referer, item.userAgent)
                                            }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(Icons.Rounded.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                Text(
                                                    text = "${item.sourceLabel}: ${item.title.take(18)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (loadError.isNotBlank()) {
                        Text(
                            text = loadError,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Clean Embedded WebView (reuses persistent WebView instance per tabId so minimize/tab-switch never resets or blanks)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                        val tabId = activeTab.id
                        androidx.compose.runtime.key(tabId) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { context ->
                                val existing = BrowserSessionStore.webViews[tabId]
                                if (existing != null) {
                                    (existing.parent as? ViewGroup)?.removeView(existing)
                                    applyWebDarkMode(existing, webDarkEnabled)
                                    webViewRef = existing
                                    return@AndroidView existing
                                }
                                WebView(context).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    applyWebDarkMode(this, webDarkEnabled)
                                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                                    isNestedScrollingEnabled = false
                                    overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.databaseEnabled = true
                                    settings.useWideViewPort = true
                                    settings.loadWithOverviewMode = true
                                    settings.setSupportZoom(true)
                                    settings.builtInZoomControls = true
                                    settings.displayZoomControls = false
                                    settings.userAgentString = mobileUa
                                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                    settings.mediaPlaybackRequiresUserGesture = false
                                    settings.setSupportMultipleWindows(true)
                                    settings.javaScriptCanOpenWindowsAutomatically = false
                                    runCatching {
                                        CookieManager.getInstance().setAcceptCookie(true)
                                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                    }

                                    // Instant vertical scroll + normal pinch-to-zoom without HorizontalPager stealing touch
                                    val wv = this
                                    var downX = 0f
                                    var downY = 0f
                                    setOnTouchListener { _, ev ->
                                        when (ev.actionMasked) {
                                            MotionEvent.ACTION_DOWN -> {
                                                downX = ev.x
                                                downY = ev.y
                                                wv.parent?.requestDisallowInterceptTouchEvent(true)
                                            }
                                            MotionEvent.ACTION_MOVE -> {
                                                if (ev.pointerCount > 1) {
                                                    wv.parent?.requestDisallowInterceptTouchEvent(true)
                                                } else {
                                                    val dx = ev.x - downX
                                                    val dy = ev.y - downY
                                                    if (abs(dy) >= abs(dx)) {
                                                        wv.parent?.requestDisallowInterceptTouchEvent(true)
                                                    } else {
                                                        val dir = if (dx > 0f) -1 else 1
                                                        val canScrollH = wv.canScrollHorizontally(dir)
                                                        wv.parent?.requestDisallowInterceptTouchEvent(canScrollH)
                                                    }
                                                }
                                            }
                                        }
                                        false
                                    }
                                    val ua = settings.userAgentString

                                    webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            progress = newProgress
                                        }

                                        override fun onCreateWindow(
                                            view: WebView?,
                                            isDialog: Boolean,
                                            isUserGesture: Boolean,
                                            resultMsg: Message?
                                        ): Boolean {
                                            // Block non-gesture popup ads, but allow user-clicked target="_blank" links
                                            if (!isUserGesture || view == null) return false
                                            val hitUrl = view.hitTestResult?.extra
                                            if (!hitUrl.isNullOrBlank() && (hitUrl.startsWith("http://", true) || hitUrl.startsWith("https://", true))) {
                                                if (!AdBlockEngine.shouldBlock(hitUrl)) {
                                                    view.loadUrl(hitUrl)
                                                }
                                                return false
                                            }
                                            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                            val tempWebView = WebView(view.context).apply {
                                                webViewClient = object : WebViewClient() {
                                                    override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
                                                        val targetUrl = req?.url?.toString().orEmpty()
                                                        if (targetUrl.isNotBlank() && !AdBlockEngine.shouldBlock(targetUrl)) {
                                                            view.loadUrl(targetUrl)
                                                        }
                                                        runCatching { destroy() }
                                                        return true
                                                    }
                                                }
                                            }
                                            transport.webView = tempWebView
                                            resultMsg.sendToTarget()
                                            return true
                                        }

                                        override fun onJsAlert(
                                            view: WebView?,
                                            url: String?,
                                            message: String?,
                                            result: android.webkit.JsResult?
                                        ): Boolean {
                                            result?.cancel()
                                            return true
                                        }

                                        override fun onJsConfirm(
                                            view: WebView?,
                                            url: String?,
                                            message: String?,
                                            result: android.webkit.JsResult?
                                        ): Boolean {
                                            result?.cancel()
                                            return true
                                        }

                                        override fun onJsPrompt(
                                            view: WebView?,
                                            url: String?,
                                            message: String?,
                                            defaultValue: String?,
                                            result: android.webkit.JsPromptResult?
                                        ): Boolean {
                                            result?.cancel()
                                            return true
                                        }
                                    }

                                    webViewClient = object : WebViewClient() {
                                        @SuppressLint("WebViewClientOnReceivedSslError")
                                        override fun onReceivedSslError(
                                            view: WebView?,
                                            handler: SslErrorHandler?,
                                            error: SslError?
                                        ) {
                                            // Allow modern HTTPS sites on older Android 9 CA stores / skewed system clock
                                            handler?.proceed()
                                        }

                                        override fun onReceivedError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            error: WebResourceError?
                                        ) {
                                            if (request?.isForMainFrame == true) {
                                                loadError = error?.description?.toString() ?: "Failed to load page"
                                            }
                                        }

                                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                            val u = request?.url?.toString().orEmpty()
                                            if (u.startsWith("magnet:", true)) {
                                                RadarStore.add(RadarItem(u, "Magnet Torrent", "Torrent"))
                                                triggerDownload(u)
                                                return true
                                            }
                                            if (AdBlockEngine.shouldBlock(u)) return true
                                            if (LinkCatcher.looksDownloadable(u) && !MediaExtractor.isSocialOrPageHost(u)) {
                                                val cookie = runCatching { CookieManager.getInstance().getCookie(currentPageUrl) }.getOrNull().orEmpty()
                                                triggerDownload(u, cookie, currentPageUrl, settings.userAgentString)
                                                return true
                                            }
                                            return false
                                        }

                                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                            val u = request?.url?.toString().orEmpty()
                                            if (AdBlockEngine.shouldBlock(u)) {
                                                return AdBlockEngine.emptyResponse()
                                            }
                                            val lower = u.lowercase()
                                            val isMedia = lower.contains(".mp4") || lower.contains(".webm") ||
                                                lower.contains(".mkv") || lower.contains(".mp3") ||
                                                lower.contains(".m4a") || lower.contains(".apk") ||
                                                lower.contains(".apks") || lower.contains(".xapk") ||
                                                lower.contains(".zip") || lower.contains(".rar") ||
                                                lower.contains(".7z") || lower.contains(".tar.gz") ||
                                                lower.contains(".pdf") || lower.contains(".iso") ||
                                                lower.contains(".exe") || lower.contains(".m3u8") ||
                                                lower.contains(".mpd") || lower.contains(".torrent")
                                            if (isMedia && u.startsWith("http")) {
                                                val cookie = runCatching { CookieManager.getInstance().getCookie(currentPageUrl) }.getOrNull().orEmpty()
                                                val name = Uri.parse(u).lastPathSegment?.takeIf { it.isNotBlank() } ?: "media_file"
                                                val tag = when {
                                                    lower.contains(".apk") || lower.contains(".apks") || lower.contains(".xapk") -> "APK"
                                                    lower.contains(".torrent") -> "Torrent"
                                                    lower.contains(".zip") || lower.contains(".rar") || lower.contains(".7z") || lower.contains(".tar.gz") -> "Archive"
                                                    lower.contains(".mp3") || lower.contains(".m4a") -> "Audio"
                                                    lower.contains(".pdf") -> "PDF"
                                                    lower.contains(".m3u8") || lower.contains(".mpd") -> "Stream"
                                                    else -> "Video"
                                                }
                                                RadarStore.add(
                                                    RadarItem(
                                                        url = u,
                                                        title = name,
                                                        sourceLabel = tag,
                                                        cookie = cookie,
                                                        referer = currentPageUrl,
                                                        userAgent = ua
                                                    )
                                                )
                                            }
                                            return super.shouldInterceptRequest(view, request)
                                        }

                                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                            view?.evaluateJavascript(AdBlockEngine.COSMETIC_JS, null)
                                            if (view != null) applyWebDarkMode(view, webDarkEnabled)
                                        }

                                        override fun onPageCommitVisible(view: WebView?, url: String?) {
                                            view?.evaluateJavascript(AdBlockEngine.COSMETIC_JS, null)
                                            if (view != null) applyWebDarkMode(view, webDarkEnabled)
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            if (url != null) {
                                                val navigatedToNewPage = url != currentPageUrl
                                                currentPageUrl = url
                                                val title = view?.title?.takeIf { it.isNotBlank() }
                                                    ?: runCatching { Uri.parse(url).host }.getOrNull()
                                                    ?: "Tab"
                                                BrowserSessionStore.updateTabById(tabId) {
                                                    if (navigatedToNewPage) {
                                                        it.copy(url = url, title = title, draftInput = null)
                                                    } else {
                                                        it.copy(url = url, title = title)
                                                    }
                                                }
                                                if (navigatedToNewPage) {
                                                    urlInput = url
                                                }
                                            }
                                            view?.evaluateJavascript(AdBlockEngine.COSMETIC_JS, null)
                                            if (view != null) applyWebDarkMode(view, webDarkEnabled)
                                            if (controller.isDesktopMode) {
                                                view?.evaluateJavascript(
                                                    "(function(){var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}m.content='width=1280, initial-scale=0.35, user-scalable=yes';})();",
                                                    null
                                                )
                                            }
                                        }
                                    }

                                    setDownloadListener { dlUrl, userAgent, _, _, _ ->
                                        val cookie = runCatching { CookieManager.getInstance().getCookie(currentPageUrl) }.getOrNull().orEmpty()
                                        triggerDownload(dlUrl, cookie, currentPageUrl, userAgent ?: ua)
                                    }

                                    BrowserSessionStore.webViews[tabId] = this
                                    loadUrl(activeTab.url)
                                    webViewRef = this
                                }
                            }
                        )
                        }
                        if (progress in 5..95) {
                            LinearProgressIndicator(
                                progress = { progress / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.5.dp)
                                    .align(Alignment.TopCenter)
                            )
                        }

                        // Chrome-style Left Edge Swipe -> Back
                        val swipeThresholdPx = 56f * density
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .fillMaxHeight()
                                .width(18.dp)
                                .pointerInput(activeTab.id) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { edgeSwipeLeftPx = 0f },
                                        onDragEnd = {
                                            if (edgeSwipeLeftPx >= swipeThresholdPx && activeWebView()?.canGoBack() == true) {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                activeWebView()?.goBack()
                                            }
                                            edgeSwipeLeftPx = 0f
                                        },
                                        onDragCancel = { edgeSwipeLeftPx = 0f },
                                        onHorizontalDrag = { change, dragAmount ->
                                            if (activeWebView()?.canGoBack() == true) {
                                                change.consume()
                                                edgeSwipeLeftPx = (edgeSwipeLeftPx + dragAmount).coerceIn(0f, swipeThresholdPx * 1.4f)
                                            }
                                        }
                                    )
                                }
                        )
                        if (edgeSwipeLeftPx > 8f) {
                            val ready = edgeSwipeLeftPx >= swipeThresholdPx
                            Surface(
                                shape = CircleShape,
                                color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                shadowElevation = 6.dp,
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .offset { IntOffset((edgeSwipeLeftPx * 0.45f).roundToInt(), 0) }
                                    .size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back",
                                        tint = if (ready) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        // Chrome-style Right Edge Swipe -> Forward
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(18.dp)
                                .pointerInput(activeTab.id) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { edgeSwipeRightPx = 0f },
                                        onDragEnd = {
                                            if (edgeSwipeRightPx >= swipeThresholdPx && activeWebView()?.canGoForward() == true) {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                activeWebView()?.goForward()
                                            }
                                            edgeSwipeRightPx = 0f
                                        },
                                        onDragCancel = { edgeSwipeRightPx = 0f },
                                        onHorizontalDrag = { change, dragAmount ->
                                            if (activeWebView()?.canGoForward() == true) {
                                                change.consume()
                                                edgeSwipeRightPx = (edgeSwipeRightPx - dragAmount).coerceIn(0f, swipeThresholdPx * 1.4f)
                                            }
                                        }
                                    )
                                }
                        )
                        if (edgeSwipeRightPx > 8f) {
                            val ready = edgeSwipeRightPx >= swipeThresholdPx
                            Surface(
                                shape = CircleShape,
                                color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                shadowElevation = 6.dp,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .offset { IntOffset(-(edgeSwipeRightPx * 0.45f).roundToInt(), 0) }
                                    .size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = "Forward",
                                        tint = if (ready) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        }
                    }
    }
}
