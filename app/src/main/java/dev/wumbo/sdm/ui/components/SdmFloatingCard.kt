package dev.wumbo.sdm.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import android.webkit.CookieManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.wumbo.sdm.BuildConfig
import dev.wumbo.sdm.capture.AdBlockEngine
import dev.wumbo.sdm.capture.LinkCatcher
import dev.wumbo.sdm.capture.SdmAccessibilityService
import dev.wumbo.sdm.data.AppLanguage
import dev.wumbo.sdm.data.BackgroundStyle
import dev.wumbo.sdm.data.DnsMode
import dev.wumbo.sdm.data.DownloadState
import dev.wumbo.sdm.data.DownloadStore
import dev.wumbo.sdm.data.DownloadTask
import dev.wumbo.sdm.data.Formatters
import dev.wumbo.sdm.data.PaletteStyle
import dev.wumbo.sdm.data.RadarStore
import dev.wumbo.sdm.data.SdmPrefs
import dev.wumbo.sdm.data.SdmStrings
import dev.wumbo.sdm.data.ThemeMode
import dev.wumbo.sdm.data.UpdateChecker
import dev.wumbo.sdm.data.WindowSkin
import dev.wumbo.sdm.data.rememberSdmStrings
import dev.wumbo.sdm.engine.IdmEngine
import dev.wumbo.sdm.overlay.openDownloadedFile
import dev.wumbo.sdm.service.DownloadService
import dev.wumbo.sdm.ui.BrowserController
import dev.wumbo.sdm.ui.BrowserSessionStore
import dev.wumbo.sdm.ui.CookieGrabberActivity
import dev.wumbo.sdm.ui.EmbeddedSnifferBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SdmFloatingCard(
    modifier: Modifier = Modifier,
    showOverlayControls: Boolean = true,
    onMinimize: () -> Unit = {},
    onClose: () -> Unit = {},
    onRequestFocusable: (Boolean) -> Unit = {},
    onFullScreenChange: (Boolean) -> Unit = {},
    onEnsureFitsHeight: (Int) -> Unit = {},
    onDragStart: () -> Unit = {},
    onDragDelta: (Float, Float, Float) -> Unit = { _, _, _ -> },
    onDragEnd: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val settings by SdmPrefs.settings.collectAsState()
    val s = rememberSdmStrings()
    val tasks by DownloadStore.tasks.collectAsState()
    val radarItems by RadarStore.items.collectAsState()
    val availableUpdate by UpdateChecker.availableUpdate.collectAsState()
    val updateDismissed by UpdateChecker.dismissedInSession.collectAsState()
    val desiredTab by DownloadStore.selectedTabIndex.collectAsState()

    LaunchedEffect(Unit) {
        // Silent idle pre-warm: keep frame #0 at 60fps, then warm AdBlock + Chromium WebView while idle
        // so opening the Web tab for the first time never freezes the UI!
        delay(450L)
        withContext(Dispatchers.IO) {
            runCatching { AdBlockEngine.shouldBlock("https://example.com/") }
        }
        runCatching {
            Looper.myQueue().addIdleHandler {
                runCatching { CookieManager.getInstance() }
                false
            }
        }
        delay(2000L)
        UpdateChecker.checkInBackground(ctx)
    }
    val pagerState = rememberPagerState(initialPage = desiredTab.coerceIn(0, 3), pageCount = { 4 })
    var showAddBar by remember { mutableStateOf(false) }
    var showBrowserTools by remember { mutableStateOf(false) }
    var showXpStartMenu by remember { mutableStateOf(false) }
    var matrixOverdrive by remember { mutableStateOf(false) }
    var aeroPeek by remember { mutableStateOf(false) }
    var win11SnapIdx by remember { mutableStateOf(0) }
    val browserController = remember { BrowserController() }
    var browserMounted by remember { mutableStateOf(pagerState.currentPage == 0 || BrowserSessionStore.webViews.isNotEmpty()) }
    var isResizing by remember { mutableStateOf(false) }

    val density = LocalDensity.current.density
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.toFloat().coerceAtLeast(560f)
    val maxBrowserHeightDp = (screenHeightDp - 104f).coerceAtLeast(460f)
    val isBrowserFullScreen = BrowserSessionStore.isBrowserFullScreen
    val browserHeightDp = BrowserSessionStore.browserHeightDp
    val otherTabsDeltaDp = BrowserSessionStore.otherTabsDeltaDp

    LaunchedEffect(desiredTab) {
        if (pagerState.currentPage != desiredTab) {
            pagerState.scrollToPage(desiredTab)
        }
    }
    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage == 0) {
            browserMounted = true
        }
    }
    LaunchedEffect(pagerState.settledPage) {
        DownloadStore.selectTab(pagerState.settledPage)
    }

    val activeFullScreen = isBrowserFullScreen && pagerState.settledPage == 0
    LaunchedEffect(activeFullScreen) {
        onFullScreenChange(activeFullScreen)
    }

    LaunchedEffect(showAddBar, pagerState.settledPage) {
        onRequestFocusable(showAddBar || pagerState.settledPage == 0)
    }

    val activeTasks = remember(tasks) {
        tasks.filter { it.state != DownloadState.COMPLETED }
    }
    val completedTasks = remember(tasks) {
        tasks.filter { it.state == DownloadState.COMPLETED }
    }

    val opacity = settings.overlayOpacity.coerceIn(0.35f, 1.0f)
    val targetPagerHeightFloat = when (pagerState.settledPage) {
        0 -> browserHeightDp.coerceIn(200f, maxBrowserHeightDp)
        1 -> {
            val base = when {
                activeTasks.size <= 1 -> 185f
                activeTasks.size == 2 -> 300f
                else -> 415f
            }
            (base + otherTabsDeltaDp).coerceIn(150f, 520f)
        }
        else -> (245f + otherTabsDeltaDp).coerceIn(160f, 520f)
    }
    val pagerHeightAnim = remember { Animatable(targetPagerHeightFloat) }
    LaunchedEffect(targetPagerHeightFloat, isResizing) {
        if (isResizing) {
            pagerHeightAnim.snapTo(targetPagerHeightFloat)
        } else {
            pagerHeightAnim.animateTo(
                targetValue = targetPagerHeightFloat,
                animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing)
            )
        }
    }
    val effectivePagerHeight = (if (isResizing) targetPagerHeightFloat else pagerHeightAnim.value).dp

    val skin = settings.windowSkin
    val hasCustomBg = settings.backgroundStyle != BackgroundStyle.NONE &&
        skin != WindowSkin.RETRO_CRT &&
        skin != WindowSkin.WIN_XP &&
        skin != WindowSkin.WIN7_AERO
    val cardCorner = when {
        activeFullScreen -> 0.dp
        skin == WindowSkin.RETRO_CRT -> 0.dp
        skin == WindowSkin.WIN_XP -> 8.dp
        skin == WindowSkin.WIN11 -> 12.dp
        skin == WindowSkin.WIN7_AERO -> 14.dp
        skin == WindowSkin.MACOS -> 18.dp
        else -> 24.dp
    }
    val cardHPad = if (activeFullScreen) 0.dp else 6.dp
    val cardBorder = when (skin) {
        WindowSkin.RETRO_CRT -> BorderStroke(1.5.dp, Color(0xFF00FF66))
        WindowSkin.WIN_XP -> BorderStroke(2.dp, Color(0xFF0054E3))
        WindowSkin.WIN7_AERO -> BorderStroke(1.5.dp, Color(0xFF7DD3FC).copy(alpha = 0.78f))
        WindowSkin.MACOS -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
        WindowSkin.WIN11 -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f))
        WindowSkin.MODERN -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    }
    val cardSurfaceColor = when (skin) {
        WindowSkin.RETRO_CRT -> Color(0xFF030D06).copy(alpha = opacity.coerceAtLeast(0.90f))
        WindowSkin.WIN7_AERO -> Color(0xFF0D2136).copy(alpha = (opacity * 0.88f).coerceIn(0.65f, 0.95f))
        else -> MaterialTheme.colorScheme.surface.copy(alpha = opacity)
    }

    val cardShape = remember(cardCorner) { RoundedCornerShape(cardCorner) }
    Surface(
        modifier = modifier
            .then(if (activeFullScreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
            .padding(horizontal = cardHPad)
            .alpha(if (skin == WindowSkin.WIN7_AERO && aeroPeek) 0.18f else 1f)
            .graphicsLayer {
                shape = cardShape
                clip = true
            },
        shape = cardShape,
        color = cardSurfaceColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = cardBorder,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Box(modifier = if (activeFullScreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
            if (hasCustomBg) {
                ThemeBackgroundCanvas(
                    style = settings.backgroundStyle,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(opacity)
                )
            }
            // Living OS Skin GPU Effects (low-overhead 13fps, auto-paused during resize or active WebView)
            SkinEffectsOverlay(
                skin = skin,
                overdrive = matrixOverdrive,
                paused = isResizing || pagerState.settledPage == 0,
                modifier = Modifier.matchParentSize()
            )
            Column(
                modifier = Modifier
                    .then(if (activeFullScreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                    .then(
                        if (hasCustomBg) Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.24f))
                        else Modifier
                    )
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
            // Classic Windows XP / Retro CRT / macOS top chrome bar accent
            val headerRowModifier = when (skin) {
                WindowSkin.WIN_XP -> Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF0A246A), Color(0xFF245EDC), Color(0xFF1D4ED8))
                        )
                    )
                    .padding(horizontal = 5.dp, vertical = 4.dp)
                WindowSkin.RETRO_CRT -> Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF06210E))
                    .padding(horizontal = 5.dp, vertical = 4.dp)
                else -> Modifier.fillMaxWidth()
            }

            // Compact Header: OS controls + ⚡ Minis + Draggable Tab Bar + Quick Actions
            Row(
                modifier = headerRowModifier,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // macOS Traffic-Light Window Controls on the Left
                if (skin == WindowSkin.MACOS && showOverlayControls) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF5F56))
                                .semantics { contentDescription = "Close" }
                                .clickable { onClose() }
                        )
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFFBD2E))
                                .semantics { contentDescription = "Minimize" }
                                .clickable { onMinimize() }
                        )
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF27C93F))
                                .clickable {
                                    if (pagerState.currentPage == 0) {
                                        BrowserSessionStore.isBrowserFullScreen = !BrowserSessionStore.isBrowserFullScreen
                                    } else {
                                        browserMounted = true
                                        scope.launch { pagerState.scrollToPage(0) }
                                    }
                                }
                        )
                    }
                }

                // Windows XP Classic Green "start" Button (opens Mini Start Menu!)
                if (skin == WindowSkin.WIN_XP) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 12.dp, bottomEnd = 12.dp),
                        color = Color(0xFF3C9F32),
                        border = BorderStroke(1.dp, Color(0xFFA7F3D0).copy(alpha = 0.7f)),
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .clickable { showXpStartMenu = !showXpStartMenu }
                    ) {
                        Text(
                            text = "start",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                val sdmSelected = pagerState.currentPage == 0
                Surface(
                    shape = RoundedCornerShape(if (skin == WindowSkin.RETRO_CRT) 0.dp else 10.dp),
                    color = when {
                        skin == WindowSkin.RETRO_CRT -> if (sdmSelected) Color(0xFF00FF66) else Color(0xFF0A2E14)
                        skin == WindowSkin.WIN_XP -> if (sdmSelected) Color(0xFF28C740) else Color(0xFF1E3A8A)
                        sdmSelected -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.primaryContainer
                    },
                    modifier = Modifier.combinedClickable(
                        onClick = {
                            if (pagerState.currentPage == 0) {
                                showBrowserTools = !showBrowserTools
                            } else {
                                browserMounted = true
                                scope.launch { pagerState.scrollToPage(0) }
                            }
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            browserMounted = true
                            if (pagerState.currentPage != 0) {
                                scope.launch { pagerState.scrollToPage(0) }
                                showBrowserTools = true
                            } else {
                                showBrowserTools = !showBrowserTools
                            }
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Bolt,
                            contentDescription = "Browser",
                            tint = when {
                                skin == WindowSkin.RETRO_CRT -> if (sdmSelected) Color.Black else Color(0xFF00FF66)
                                skin == WindowSkin.WIN_XP -> Color.White
                                sdmSelected -> MaterialTheme.colorScheme.onPrimary
                                else -> MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = if (radarItems.isNotEmpty()) "Minis ${radarItems.size}" else "Minis",
                            fontSize = 10.sp,
                            fontFamily = if (skin == WindowSkin.RETRO_CRT) FontFamily.Monospace else FontFamily.Default,
                            fontWeight = FontWeight.ExtraBold,
                            color = when {
                                skin == WindowSkin.RETRO_CRT -> if (sdmSelected) Color.Black else Color(0xFF00FF66)
                                skin == WindowSkin.WIN_XP -> Color.White
                                sdmSelected -> MaterialTheme.colorScheme.onPrimary
                                else -> MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Spacer(Modifier.width(3.dp))

                val tabNames = listOf(s.tabDownloads, s.tabCompleted, s.tabSettings)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .pointerInput(showOverlayControls, activeFullScreen) {
                            if (!showOverlayControls || activeFullScreen) return@pointerInput
                            detectDragGestures(
                                onDragStart = { onDragStart() },
                                onDragEnd = { onDragEnd() },
                                onDragCancel = { onDragEnd() },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    onDragDelta(dragAmount.x, dragAmount.y, change.position.y)
                                }
                            )
                        },
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabNames.forEachIndexed { idx, label ->
                        val pageIdx = idx + 1
                        val selected = pagerState.currentPage == pageIdx
                        Surface(
                            shape = RoundedCornerShape(
                                when (skin) {
                                    WindowSkin.RETRO_CRT -> 0.dp
                                    WindowSkin.WIN11, WindowSkin.WIN7_AERO, WindowSkin.WIN_XP -> 6.dp
                                    else -> 50.dp
                                }
                            ),
                            color = when {
                                skin == WindowSkin.RETRO_CRT -> if (selected) Color(0xFF00FF66) else Color.Transparent
                                skin == WindowSkin.WIN_XP -> if (selected) Color.White else Color.White.copy(alpha = 0.16f)
                                selected -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                            },
                            modifier = Modifier.clickable {
                                scope.launch { pagerState.scrollToPage(pageIdx) }
                            }
                        ) {
                            Text(
                                text = label,
                                fontSize = 10.sp,
                                fontFamily = if (skin == WindowSkin.RETRO_CRT) FontFamily.Monospace else FontFamily.Default,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = when {
                                    skin == WindowSkin.RETRO_CRT -> if (selected) Color.Black else Color(0xFF00FF66)
                                    skin == WindowSkin.WIN_XP -> if (selected) Color(0xFF0A246A) else Color.White
                                    selected -> MaterialTheme.colorScheme.onPrimary
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.padding(
                                    horizontal = if (skin == WindowSkin.RETRO_CRT || skin == WindowSkin.WIN_XP) 4.dp else 5.dp,
                                    vertical = 4.dp
                                ),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Hide + button in Win 11 header so the top-right stays clean with authentic Win 11 controls (─ □ ×)
                if (skin != WindowSkin.WIN11) {
                    IconButton(
                        onClick = { showAddBar = !showAddBar },
                        modifier = Modifier.size(23.dp)
                    ) {
                        Icon(
                            if (showAddBar) Icons.Rounded.Close else Icons.Rounded.Add,
                            contentDescription = "Add URL",
                            tint = when (skin) {
                                WindowSkin.RETRO_CRT -> Color(0xFF00FF66)
                                WindowSkin.WIN_XP -> Color.White
                                else -> MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (showOverlayControls && skin != WindowSkin.MACOS) {
                    if (skin == WindowSkin.WIN11) {
                        // Authentic Windows 11 right-side chrome order: Minimize (─), Snap/Maximize (□), Close (×)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onMinimize() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Remove,
                                    contentDescription = "Minimize",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        win11SnapIdx = (win11SnapIdx + 1) % 3
                                        when (win11SnapIdx) {
                                            0 -> {
                                                BrowserSessionStore.isBrowserFullScreen = false
                                                BrowserSessionStore.browserHeightDp = 280f
                                                BrowserSessionStore.otherTabsDeltaDp = -40f
                                            }
                                            1 -> {
                                                BrowserSessionStore.isBrowserFullScreen = false
                                                BrowserSessionStore.browserHeightDp = 440f
                                                BrowserSessionStore.otherTabsDeltaDp = 120f
                                            }
                                            2 -> {
                                                if (pagerState.currentPage == 0) {
                                                    BrowserSessionStore.isBrowserFullScreen = true
                                                } else {
                                                    BrowserSessionStore.otherTabsDeltaDp = 240f
                                                }
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.CropSquare,
                                    contentDescription = "Snap Layout",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onClose() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Close",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else {
                        // Minimize button (long-press on Win 7 Aero activates Aero Peek transparency!)
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .combinedClickable(
                                    onClick = {
                                        if (aeroPeek) aeroPeek = false else onMinimize()
                                    },
                                    onLongClick = {
                                        if (skin == WindowSkin.WIN7_AERO) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            aeroPeek = !aeroPeek
                                            Toast.makeText(
                                                ctx,
                                                if (aeroPeek) "Aero Peek ON (tap ─ to restore)" else "Aero Peek OFF",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Minimize,
                                contentDescription = "Minimize",
                                tint = when (skin) {
                                    WindowSkin.RETRO_CRT -> Color(0xFF00FF66)
                                    WindowSkin.WIN_XP -> Color.White
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        if (skin == WindowSkin.WIN_XP || skin == WindowSkin.WIN7_AERO) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = if (skin == WindowSkin.WIN_XP) Color(0xFFD93B2B) else Color(0xFFDC2626).copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .size(22.dp)
                                    .clickable { onClose() }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Close",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        } else {
                            IconButton(
                                onClick = onClose,
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Close",
                                    tint = if (skin == WindowSkin.RETRO_CRT) Color(0xFF00FF66) else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Hacker CRT Exclusive Live Terminal Bar (tap to toggle Matrix Overdrive!)
            if (skin == WindowSkin.RETRO_CRT) {
                val liveSpd = activeTasks.sumOf { it.speedBytesPerSec }
                val runningCnt = activeTasks.count { it.state == DownloadState.RUNNING }
                val consoleText = if (runningCnt > 0) {
                    "> [ACTIVE:$runningCnt] ${settings.threads}T :: ${Formatters.formatSpeedExact(liveSpd)} :: ${if (matrixOverdrive) "OVERDRIVE" else "NOMINAL"}"
                } else {
                    "> MINIS.EXE READY // ${settings.threads}T // TAP FOR ${if (matrixOverdrive) "NORMAL" else "OVERDRIVE"}"
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 5.dp)
                        .background(Color(0xFF061F0D))
                        .clickable { matrixOverdrive = !matrixOverdrive }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = consoleText,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (matrixOverdrive) Color(0xFFBBF7D0) else Color(0xFF00FF66),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Windows XP Exclusive Mini Start Menu
            AnimatedVisibility(visible = skin == WindowSkin.WIN_XP && showXpStartMenu) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xFFECE9D8),
                    border = BorderStroke(1.5.dp, Color(0xFF0054E3)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val xpActions = listOf(
                            "+ New Download" to { showXpStartMenu = false; showAddBar = true },
                            "Browser" to { showXpStartMenu = false; browserMounted = true; scope.launch { pagerState.scrollToPage(0) } },
                            (if (settings.wifiOnly) "Wi-Fi Only: ON" else "Wi-Fi Only: OFF") to {
                                SdmPrefs.update { it.copy(wifiOnly = !it.wifiOnly) }
                            },
                            "Clear Radar" to { RadarStore.clear(); showXpStartMenu = false },
                            "Check Updates" to {
                                showXpStartMenu = false
                                UpdateChecker.checkInBackground(ctx, force = true)
                                Toast.makeText(ctx, "Checking updates...", Toast.LENGTH_SHORT).show()
                            }
                        )
                        xpActions.forEach { (label, act) ->
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = Color(0xFF0054E3),
                                modifier = Modifier.clickable { act() }
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Long-press (or tap while on browser) ⚡ SDM quick tools strip
            AnimatedVisibility(visible = showBrowserTools && pagerState.currentPage == 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val toolChips = listOf(
                        (if (isBrowserFullScreen) s.exitFullBtn else s.fullScreenBtn) to {
                            BrowserSessionStore.isBrowserFullScreen = !BrowserSessionStore.isBrowserFullScreen
                        },
                        (if (browserController.isDesktopMode) s.modePc else s.modeMobile) to {
                            browserController.toggleDesktopMode()
                        },
                        s.refreshBtn to { browserController.reload() },
                        "+ Tab" to { browserController.addTab() },
                        s.grabFileBtn to { browserController.grabMedia() },
                        s.closeMenuBtn to { showBrowserTools = false }
                    )
                    toolChips.forEach { (label, action) ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.clickable { action() }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // Inline In-App Update Notification Banner (when a newer GitHub Release exists)
            val upd = availableUpdate
            AnimatedVisibility(visible = upd != null && !updateDismissed) {
                if (upd != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${s.updateAvailable}: ${upd.versionTag}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable {
                                    UpdateChecker.dismissBanner()
                                    if (upd.apkUrl.isNotBlank()) {
                                        DownloadService.enqueue(ctx, upd.apkUrl, showFloating = Settings.canDrawOverlays(ctx))
                                        scope.launch { pagerState.scrollToPage(1) }
                                    } else {
                                        ctx.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(upd.releasePageUrl))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                }
                            ) {
                                Text(
                                    text = s.updateBtn,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            IconButton(
                                onClick = { UpdateChecker.dismissBanner() },
                                modifier = Modifier.size(22.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Inline Add URL Bar (supports single URL + custom name OR batch multi-line URLs!)
            AnimatedVisibility(visible = showAddBar) {
                InlineAddUrlBar(
                    s = s,
                    onAddBatch = { urls, customName ->
                        showAddBar = false
                        val showFloat = Settings.canDrawOverlays(ctx)
                        urls.forEachIndexed { idx, u ->
                            DownloadService.enqueue(
                                ctx,
                                u,
                                showFloating = showFloat,
                                fileName = if (urls.size == 1 && idx == 0) customName else ""
                            )
                        }
                        scope.launch { pagerState.scrollToPage(1) }
                    }
                )
            }

            Spacer(Modifier.height(6.dp))

            // Swipeable Content Area (0 = ⚡ SDM Browser, 1 = Downloads, 2 = Files, 3 = Settings)
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 0,
                verticalAlignment = Alignment.Top,
                modifier = (if (activeFullScreen) {
                    Modifier.fillMaxWidth().weight(1f)
                } else {
                    Modifier.fillMaxWidth().height(effectivePagerHeight)
                }).clipToBounds()
            ) { page ->
                when (page) {
                    0 -> if (browserMounted) {
                        EmbeddedSnifferBrowser(
                            controller = browserController,
                            onDownloadStarted = {
                                scope.launch { pagerState.scrollToPage(1) }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize())
                    }
                    1 -> ActiveDownloadsList(
                        activeTasks = activeTasks,
                        ctx = ctx,
                        s = s,
                        skin = skin,
                        onShowAdd = { showAddBar = true },
                        onRequestFocusable = onRequestFocusable
                    )
                    2 -> CompletedFilesList(completedTasks = completedTasks, ctx = ctx, s = s, skin = skin)
                    3 -> CompactSettingsList(ctx = ctx, s = s, onRequestFocusable = onRequestFocusable)
                }
            }

            // Manual bottom expand/shrink drag handle (double-tap on browser toggles full screen)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 2.dp)
                    .pointerInput(pagerState.settledPage) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (pagerState.settledPage == 0) {
                                    BrowserSessionStore.isBrowserFullScreen = !BrowserSessionStore.isBrowserFullScreen
                                }
                            }
                        )
                    }
                    .pointerInput(pagerState.settledPage, maxBrowserHeightDp) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                isResizing = true
                                if (BrowserSessionStore.isBrowserFullScreen && pagerState.settledPage == 0) {
                                    BrowserSessionStore.browserHeightDp = maxBrowserHeightDp
                                    BrowserSessionStore.isBrowserFullScreen = false
                                }
                            },
                            onDragEnd = {
                                isResizing = false
                                if (pagerState.settledPage == 0 && BrowserSessionStore.browserHeightDp >= maxBrowserHeightDp * 0.94f) {
                                    BrowserSessionStore.isBrowserFullScreen = true
                                }
                            },
                            onDragCancel = {
                                isResizing = false
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val deltaDp = dragAmount / density
                                if (pagerState.settledPage == 0) {
                                    BrowserSessionStore.browserHeightDp = (BrowserSessionStore.browserHeightDp + deltaDp).coerceIn(200f, maxBrowserHeightDp)
                                    // Only ask WindowManager to shift Y when expanding downward; avoids SurfaceFlinger flicker when shrinking upward!
                                    if (deltaDp > 0f) {
                                        val totalCardPx = ((BrowserSessionStore.browserHeightDp + 96f) * density).roundToInt()
                                        onEnsureFitsHeight(totalCardPx)
                                    }
                                } else {
                                    BrowserSessionStore.otherTabsDeltaDp = (BrowserSessionStore.otherTabsDeltaDp + deltaDp).coerceIn(-120f, 260f)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(48.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                )
            }
        }
        }
    }
}

private fun copyToClipboard(ctx: Context, label: String, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
}

@Composable
private fun InlineAddUrlBar(s: SdmStrings, onAddBatch: (List<String>, String) -> Unit) {
    val ctx = LocalContext.current
    var urlInput by remember { mutableStateOf("") }
    var customName by remember { mutableStateOf("") }

    val detectedUrls = remember(urlInput) {
        urlInput.split(Regex("[\\r\\n\\s]+"))
            .mapNotNull { LinkCatcher.extractUrl(it) }
            .distinct()
    }

    Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                placeholder = { Text(s.addLinkHint, style = MaterialTheme.typography.bodySmall) },
                maxLines = 3,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            )
            IconButton(
                onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val rawClip = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty().trim()
                    val single = LinkCatcher.readClipboardUrl(ctx)
                    when {
                        rawClip.lines().count { LinkCatcher.extractUrl(it) != null } > 1 -> urlInput = rawClip
                        single != null -> urlInput = single
                        else -> Toast.makeText(ctx, s.pasteEmpty, Toast.LENGTH_SHORT).show()
                    }
                }
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste", tint = MaterialTheme.colorScheme.primary)
            }
            Button(
                onClick = {
                    if (detectedUrls.isNotEmpty()) {
                        onAddBatch(detectedUrls, customName.trim())
                    } else {
                        Toast.makeText(ctx, s.invalidUrl, Toast.LENGTH_SHORT).show()
                    }
                },
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    if (detectedUrls.size > 1) "${s.downloadBtn} (${detectedUrls.size})" else s.downloadBtn,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
        if (detectedUrls.size <= 1) {
            OutlinedTextField(
                value = customName,
                onValueChange = { customName = it },
                placeholder = { Text(s.customNameHint, style = MaterialTheme.typography.bodySmall) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )
        }
    }
}

@Composable
private fun ActiveDownloadsList(
    activeTasks: List<DownloadTask>,
    ctx: Context,
    s: SdmStrings,
    skin: WindowSkin = WindowSkin.MODERN,
    onShowAdd: () -> Unit,
    onRequestFocusable: (Boolean) -> Unit = {}
) {
    if (activeTasks.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Rounded.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    s.readyTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    s.readySubtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onShowAdd,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.addLinkBtn, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        return
    }

    val hasRunning = activeTasks.any { it.state == DownloadState.RUNNING || it.state == DownloadState.CONNECTING || it.state == DownloadState.QUEUED }
    val hasPaused = activeTasks.any { it.state == DownloadState.PAUSED }
    val hasFailed = activeTasks.any { it.state == DownloadState.FAILED }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (activeTasks.size >= 2 || hasFailed) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (hasRunning) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.clickable { DownloadService.pauseAll() }
                    ) {
                        Text(s.pauseAllBtn, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
                    }
                }
                if (hasPaused) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
                        modifier = Modifier.clickable { DownloadService.resumeAll(ctx) }
                    ) {
                        Text(s.resumeAllBtn, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
                    }
                }
                if (hasFailed) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                        modifier = Modifier.clickable { DownloadService.retryFailed(ctx) }
                    ) {
                        Text(s.retryFailedBtn, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(activeTasks, key = { it.id }) { task ->
                DownloadItemCard(
                    task = task,
                    ctx = ctx,
                    s = s,
                    skin = skin,
                    onRequestFocusable = onRequestFocusable
                )
            }
        }
    }
}

@Composable
private fun DownloadItemCard(
    task: DownloadTask,
    ctx: Context,
    s: SdmStrings,
    skin: WindowSkin = WindowSkin.MODERN,
    onRequestFocusable: (Boolean) -> Unit = {}
) {
    val live = rememberLiveTelemetry(task)
    var showDetails by remember(task.id) { mutableStateOf(false) }
    var showRefreshInput by remember(task.id) { mutableStateOf(false) }
    var refreshUrlDraft by remember(task.id) { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(if (skin == WindowSkin.RETRO_CRT) 2.dp else 18.dp),
        color = minisCardSurfaceColor(skin),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = minisCardBorder(skin),
        modifier = Modifier.clickable { showDetails = !showDetails }
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = runCatching { Uri.parse(task.finalUrl).host ?: task.url }.getOrDefault(task.url),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                ) {
                    Text(
                        text = "${live.activeConnections.coerceAtLeast(if (task.state == DownloadState.RUNNING) 1 else 0)}T",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(Modifier.height(7.dp))

            LinearProgressIndicator(
                progress = { live.smoothProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(50))
            )
            Spacer(Modifier.height(4.dp))
            MultiSegmentBar(
                segments = live.segments,
                totalBytes = live.totalBytes,
                overallProgress = live.smoothProgress,
                isRunning = task.state == DownloadState.RUNNING,
                height = 10.dp,
                skin = skin
            )

            Spacer(Modifier.height(6.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = when (task.state) {
                                DownloadState.PAUSED -> s.paused
                                DownloadState.FAILED -> s.failed
                                DownloadState.CONNECTING -> s.connecting
                                else -> Formatters.formatSpeedExact(live.speedBytesPerSec)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (task.state == DownloadState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                        val pct = (live.smoothProgress * 100f).coerceIn(0f, 100f)
                        Text(
                            text = String.format(Locale.US, "%.1f%%", pct),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "${Formatters.formatBytesExact(live.downloadedBytes)} / ${Formatters.formatBytesExact(live.totalBytes)} • ETA ${Formatters.formatEta(live.etaSeconds)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (task.needsCookie) {
                    IconButton(
                        onClick = { CookieGrabberActivity.launch(ctx, task.url, task.id) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Rounded.Cookie, contentDescription = "Cookie", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                    }
                }

                if (task.state == DownloadState.RUNNING || task.state == DownloadState.CONNECTING || task.state == DownloadState.QUEUED) {
                    IconButton(
                        onClick = { DownloadService.pause(ctx, task.id) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Pause, contentDescription = "Pause", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    }
                } else {
                    IconButton(
                        onClick = { DownloadService.resume(ctx, task.id) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    }
                }

                IconButton(
                    onClick = { DownloadService.cancel(ctx, task.id) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }

            if (task.error.isNotBlank()) {
                Text(
                    text = task.error,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Expandable lightweight IDM Quick Actions (Copy URL & Refresh Expired Link)
            AnimatedVisibility(visible = showDetails) {
                Column(modifier = Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.clickable { copyToClipboard(ctx, "URL", task.url) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(12.dp))
                                Text(s.copyUrlBtn, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.clickable {
                                showRefreshInput = !showRefreshInput
                                onRequestFocusable(showRefreshInput)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(12.dp))
                                Text(s.refreshLinkBtn, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    AnimatedVisibility(visible = showRefreshInput) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = refreshUrlDraft,
                                onValueChange = {
                                    onRequestFocusable(true)
                                    refreshUrlDraft = it
                                },
                                placeholder = { Text("Paste new mirror URL...", fontSize = 11.sp) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            Button(
                                onClick = {
                                    val valid = LinkCatcher.extractUrl(refreshUrlDraft)
                                    if (valid != null) {
                                        onRequestFocusable(false)
                                        showRefreshInput = false
                                        refreshUrlDraft = ""
                                        DownloadService.refreshUrlAndResume(ctx, task.id, valid)
                                        Toast.makeText(ctx, "Link updated & resuming", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(ctx, s.invalidUrl, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text("OK", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompletedFilesList(
    completedTasks: List<DownloadTask>,
    ctx: Context,
    s: SdmStrings,
    skin: WindowSkin = WindowSkin.MODERN
) {
    val scope = rememberCoroutineScope()
    var filterIdx by remember { mutableStateOf(0) }
    val filters = listOf(s.filterAll, s.filterVideo, s.filterApk, s.filterArchive, s.filterDocs)
    val filtered = remember(completedTasks, filterIdx) {
        completedTasks.filter { t ->
            val n = t.fileName.lowercase()
            when (filterIdx) {
                1 -> n.endsWith(".mp4") || n.endsWith(".mkv") || n.endsWith(".webm") || n.endsWith(".mov") || n.endsWith(".ts")
                2 -> n.endsWith(".apk") || n.endsWith(".apks") || n.endsWith(".xapk")
                3 -> n.endsWith(".zip") || n.endsWith(".rar") || n.endsWith(".7z") || n.endsWith(".tar.gz")
                4 -> n.endsWith(".pdf") || n.endsWith(".doc") || n.endsWith(".docx") || n.endsWith(".txt")
                else -> true
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            filters.forEachIndexed { idx, f ->
                MinisChip(
                    selected = filterIdx == idx,
                    label = f,
                    skin = skin,
                    onClick = { filterIdx = idx }
                )
            }
            if (completedTasks.isNotEmpty()) {
                MinisChip(
                    selected = false,
                    label = s.clearBtn,
                    skin = skin,
                    onClick = { completedTasks.forEach { DownloadStore.removeTask(it.id) } }
                )
            }
        }

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    s.completedEmpty,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.id }) { task ->
                    var expanded by remember(task.id) { mutableStateOf(false) }
                    var hashResult by remember(task.id) { mutableStateOf("") }
                    var computingHash by remember(task.id) { mutableStateOf(false) }

                    Surface(
                        shape = RoundedCornerShape(if (skin == WindowSkin.RETRO_CRT) 2.dp else 16.dp),
                        color = minisCardSurfaceColor(skin),
                        border = minisCardBorder(skin),
                        modifier = Modifier.clickable { expanded = !expanded }
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF16A34A),
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = task.fileName,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = Formatters.formatBytesExact(task.totalBytes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { openDownloadedFile(ctx, task) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = "Open", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = {
                                        if (task.savedUri.isNotBlank()) {
                                            val share = Intent(Intent.ACTION_SEND).apply {
                                                type = task.mimeType.ifBlank { "*/*" }
                                                putExtra(Intent.EXTRA_STREAM, Uri.parse(task.savedUri))
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            DownloadStore.setOverlayMinimized(true)
                                            ctx.startActivity(Intent.createChooser(share, "Share file").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }
                                    },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = "Share", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                                }
                                IconButton(onClick = { DownloadStore.removeTask(task.id) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                                }
                            }

                            AnimatedVisibility(visible = expanded) {
                                Column(modifier = Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier.clickable { copyToClipboard(ctx, "URL", task.url) }
                                        ) {
                                            Text(s.copyUrlBtn, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier.clickable {
                                                if (computingHash) return@clickable
                                                computingHash = true
                                                scope.launch {
                                                    val h = withContext(Dispatchers.IO) {
                                                        IdmEngine.computeChecksum(ctx, task.savedUri, "SHA-256")
                                                    }
                                                    hashResult = if (h != null) "SHA-256: $h" else "Unavailable"
                                                    computingHash = false
                                                }
                                            }
                                        ) {
                                            Text(if (computingHash) "..." else "SHA-256", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier.clickable {
                                                if (computingHash) return@clickable
                                                computingHash = true
                                                scope.launch {
                                                    val h = withContext(Dispatchers.IO) {
                                                        IdmEngine.computeChecksum(ctx, task.savedUri, "MD5")
                                                    }
                                                    hashResult = if (h != null) "MD5: $h" else "Unavailable"
                                                    computingHash = false
                                                }
                                            }
                                        ) {
                                            Text("MD5", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    }
                                    if (hashResult.isNotBlank()) {
                                        Text(
                                            text = hashResult,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.clickable { copyToClipboard(ctx, "Hash", hashResult.substringAfter(": ")) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun minisCardSurfaceColor(skin: WindowSkin): Color = when (skin) {
    WindowSkin.RETRO_CRT -> Color(0xFF06160B).copy(alpha = 0.92f)
    WindowSkin.WIN7_AERO -> Color(0xFF102A44).copy(alpha = 0.88f)
    WindowSkin.WIN_XP -> Color(0xFFF7F5EB)
    else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.90f)
}

@Composable
private fun minisCardBorder(skin: WindowSkin): BorderStroke = when (skin) {
    WindowSkin.RETRO_CRT -> BorderStroke(1.dp, Color(0xFF16A34A).copy(alpha = 0.78f))
    WindowSkin.WIN7_AERO -> BorderStroke(1.dp, Color(0xFF7DD3FC).copy(alpha = 0.45f))
    WindowSkin.WIN_XP -> BorderStroke(1.dp, Color(0xFF7F9DB9))
    else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
}

@Composable
private fun MinisChip(
    selected: Boolean,
    label: String,
    skin: WindowSkin,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(
            when (skin) {
                WindowSkin.RETRO_CRT -> 2.dp
                WindowSkin.WIN_XP, WindowSkin.WIN11 -> 8.dp
                else -> 12.dp
            }
        ),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
            selectedBorderColor = MaterialTheme.colorScheme.secondaryContainer
        ),
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = if (skin == WindowSkin.RETRO_CRT) FontFamily.Monospace else FontFamily.Default,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    )
}

@Composable
private fun MinisSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
            checkedTrackColor = MaterialTheme.colorScheme.primary,
            uncheckedThumbColor = MaterialTheme.colorScheme.outline,
            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            uncheckedBorderColor = MaterialTheme.colorScheme.outline
        )
    )
}

@Composable
private fun SettingsAccordionCard(
    icon: ImageVector,
    title: String,
    summary: String,
    skin: WindowSkin,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(if (skin == WindowSkin.RETRO_CRT) 2.dp else 16.dp),
        color = minisCardSurfaceColor(skin),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = minisCardBorder(skin)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() }
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(if (skin == WindowSkin.RETRO_CRT) 2.dp else 10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun CompactSettingsList(ctx: Context, s: SdmStrings, onRequestFocusable: (Boolean) -> Unit = {}) {
    val settings by SdmPrefs.settings.collectAsState()
    val skin = settings.windowSkin
    var hasOverlay by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var hasAccessibility by remember { mutableStateOf(SdmAccessibilityService.isRunning) }
    LaunchedEffect(Unit) {
        while (true) {
            hasOverlay = Settings.canDrawOverlays(ctx)
            hasAccessibility = SdmAccessibilityService.isRunning
            delay(900L)
        }
    }
    var homepageDraft by remember(settings.browserHomepage) { mutableStateOf(settings.browserHomepage) }
    var threadsDraft by remember(settings.threads) { mutableFloatStateOf(settings.threads.toFloat()) }
    var opacityDraft by remember(settings.overlayOpacity) { mutableFloatStateOf(settings.overlayOpacity) }
    var openSection by remember { mutableStateOf(0) } // 0..4 collapsible accordion

    val speedLabel = when (settings.speedLimitKbps) {
        0 -> s.unlimitedLabel
        500 -> "500 KB/s"
        1024 -> "1 MB/s"
        2048 -> "2 MB/s"
        5120 -> "5 MB/s"
        else -> "${settings.speedLimitKbps} KB/s"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Speed & Engine
        SettingsAccordionCard(
            icon = Icons.Rounded.Speed,
            title = s.secSpeedEngine,
            summary = "${settings.threads}T • ${if (settings.maxConcurrent == 0) "∞" else "${settings.maxConcurrent}"} • $speedLabel",
            skin = skin,
            expanded = openSection == 0,
            onToggle = { openSection = if (openSection == 0) -1 else 0 }
        ) {
            Text(
                "${s.parallelConns}: ${threadsDraft.roundToInt()} Thread",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Slider(
                value = threadsDraft,
                onValueChange = { threadsDraft = it },
                onValueChangeFinished = {
                    SdmPrefs.update { it.copy(threads = threadsDraft.roundToInt().coerceIn(4, 32)) }
                },
                valueRange = 4f..32f,
                steps = 6
            )

            Text(
                "${s.speedLimiterLabel}: $speedLabel",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(0 to "∞", 500 to "500K", 1024 to "1M", 2048 to "2M", 5120 to "5M").forEach { (kbps, lbl) ->
                    MinisChip(
                        selected = settings.speedLimitKbps == kbps,
                        label = lbl,
                        skin = skin,
                        onClick = { SdmPrefs.update { it.copy(speedLimitKbps = kbps) } }
                    )
                }
            }

            Text(
                "${s.maxConcurrentLabel}: ${if (settings.maxConcurrent == 0) "∞ (${s.unlimitedLabel})" else "${settings.maxConcurrent}"}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(0, 1, 2, 3, 4).forEach { count ->
                    MinisChip(
                        selected = settings.maxConcurrent == count,
                        label = if (count == 0) "∞" else "$count",
                        skin = skin,
                        onClick = { SdmPrefs.update { it.copy(maxConcurrent = count) } }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(s.slowRescue, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                MinisSwitch(checked = settings.autoRescue, onCheckedChange = { v -> SdmPrefs.update { it.copy(autoRescue = v) } })
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(s.wifiOnlyLabel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                MinisSwitch(checked = settings.wifiOnly, onCheckedChange = { v -> SdmPrefs.update { it.copy(wifiOnly = v) } })
            }
        }

        // 2. Storage & Scheduler
        SettingsAccordionCard(
            icon = Icons.Rounded.Folder,
            title = s.secStorageSchedule,
            summary = "${if (settings.autoCategorize) "Auto-Sort" else "Single Folder"} • ${if (settings.scheduleEnabled) "%02d:00".format(settings.scheduleStartHour) else "Instant"}",
            skin = skin,
            expanded = openSection == 1,
            onToggle = { openSection = if (openSection == 1) -1 else 1 }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(s.autoCategorizeLabel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                MinisSwitch(checked = settings.autoCategorize, onCheckedChange = { v -> SdmPrefs.update { it.copy(autoCategorize = v) } })
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(s.lowBatteryPauseLabel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                MinisSwitch(checked = settings.pauseOnLowBattery, onCheckedChange = { v -> SdmPrefs.update { it.copy(pauseOnLowBattery = v) } })
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(s.schedulerLabel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                MinisSwitch(checked = settings.scheduleEnabled, onCheckedChange = { v -> SdmPrefs.update { it.copy(scheduleEnabled = v) } })
            }
            AnimatedVisibility(visible = settings.scheduleEnabled) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0, 1, 2, 3, 22, 23).forEach { hr ->
                        MinisChip(
                            selected = settings.scheduleStartHour == hr,
                            label = "%02d:00".format(hr),
                            skin = skin,
                            onClick = { SdmPrefs.update { it.copy(scheduleStartHour = hr) } }
                        )
                    }
                }
            }
        }

        // 3. Appearance & OS Skins
        SettingsAccordionCard(
            icon = Icons.Rounded.Palette,
            title = s.secAppearance,
            summary = "${settings.windowSkin.label} • ${s.themeLabel(settings.themeMode)}",
            skin = skin,
            expanded = openSection == 2,
            onToggle = { openSection = if (openSection == 2) -1 else 2 }
        ) {
            Text(s.windowSkinLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WindowSkin.entries.forEach { skinOpt ->
                    MinisChip(
                        selected = settings.windowSkin == skinOpt,
                        label = skinOpt.label,
                        skin = skin,
                        onClick = { SdmPrefs.update { it.copy(windowSkin = skinOpt) } }
                    )
                }
            }

            Text(
                "${s.floatingOpacity}: ${(opacityDraft * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Slider(
                value = opacityDraft,
                onValueChange = { opacityDraft = it },
                onValueChangeFinished = {
                    SdmPrefs.update { it.copy(overlayOpacity = opacityDraft.coerceIn(0.35f, 1.0f)) }
                },
                valueRange = 0.35f..1.0f
            )

            Text(s.themeLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    MinisChip(
                        selected = settings.themeMode == mode,
                        label = s.themeLabel(mode),
                        skin = skin,
                        onClick = { SdmPrefs.update { it.copy(themeMode = mode) } }
                    )
                }
            }

            Text(s.paletteLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PaletteStyle.entries.forEach { style ->
                    MinisChip(
                        selected = settings.paletteStyle == style,
                        label = style.label,
                        skin = skin,
                        onClick = { SdmPrefs.update { it.copy(paletteStyle = style) } }
                    )
                }
            }

            Text(s.bgLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BackgroundStyle.entries.forEach { bg ->
                    MinisChip(
                        selected = settings.backgroundStyle == bg,
                        label = s.bgLabel(bg),
                        skin = skin,
                        onClick = { SdmPrefs.update { it.copy(backgroundStyle = bg) } }
                    )
                }
            }
        }

        // 4. Browser & Network
        SettingsAccordionCard(
            icon = Icons.Rounded.Public,
            title = s.secBrowserNet,
            summary = "${if (settings.webDarkMode) "Dark Web" else "Light Web"} • ${settings.dnsMode.label}",
            skin = skin,
            expanded = openSection == 3,
            onToggle = { openSection = if (openSection == 3) -1 else 3 }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(s.webDarkModeLabel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                MinisSwitch(checked = settings.webDarkMode, onCheckedChange = { v -> SdmPrefs.update { it.copy(webDarkMode = v) } })
            }

            Text(s.dnsLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DnsMode.entries.forEach { dns ->
                    MinisChip(
                        selected = settings.dnsMode == dns,
                        label = dns.label,
                        skin = skin,
                        onClick = { SdmPrefs.update { it.copy(dnsMode = dns) } }
                    )
                }
            }

            Text(s.homepageLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = homepageDraft,
                    onValueChange = {
                        onRequestFocusable(true)
                        homepageDraft = it
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
                Button(
                    onClick = {
                        onRequestFocusable(false)
                        val clean = homepageDraft.trim().ifBlank { "https://www.google.com" }
                        SdmPrefs.update { it.copy(browserHomepage = clean) }
                        Toast.makeText(ctx, s.savedToast, Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text("OK", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // 5. System, Permissions & Updates
        SettingsAccordionCard(
            icon = Icons.Rounded.Tune,
            title = s.secSystemUpdates,
            summary = "${settings.language.label} • v${BuildConfig.VERSION_NAME}",
            skin = skin,
            expanded = openSection == 4,
            onToggle = { openSection = if (openSection == 4) -1 else 4 }
        ) {
            Text(s.languageLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppLanguage.entries.forEach { lang ->
                    MinisChip(
                        selected = settings.language == lang,
                        label = lang.label,
                        skin = skin,
                        onClick = { SdmPrefs.update { it.copy(language = lang) } }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(s.autoCatchClipboard, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                MinisSwitch(checked = settings.autoCatchClipboard, onCheckedChange = { v -> SdmPrefs.update { it.copy(autoCatchClipboard = v) } })
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(s.overlayPermTitle, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Text(
                        if (hasOverlay) s.overlayPermActive else s.overlayPermNeeded,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasOverlay) Color(0xFF16A34A) else MaterialTheme.colorScheme.error
                    )
                }
                OutlinedButton(
                    onClick = {
                        DownloadStore.setOverlayMinimized(true)
                        ctx.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) { Text(if (hasOverlay) s.manageBtn else s.allowBtn, style = MaterialTheme.typography.labelSmall) }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(s.autoCatchTitle, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Text(
                        if (hasAccessibility) s.autoCatchActive else s.autoCatchSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = {
                        DownloadStore.setOverlayMinimized(true)
                        ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) { Text(if (hasAccessibility) s.activeBtn else s.openBtn, style = MaterialTheme.typography.labelSmall) }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Minis v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        UpdateChecker.checkInBackground(ctx, force = true)
                        Toast.makeText(ctx, "Checking GitHub Releases...", Toast.LENGTH_SHORT).show()
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(s.checkUpdateBtn, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
