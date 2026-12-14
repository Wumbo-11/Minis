package dev.wumbo.sdm.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.wumbo.sdm.BuildConfig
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
import dev.wumbo.sdm.data.rememberSdmStrings
import dev.wumbo.sdm.overlay.openDownloadedFile
import dev.wumbo.sdm.service.DownloadService
import dev.wumbo.sdm.ui.BrowserController
import dev.wumbo.sdm.ui.BrowserSessionStore
import dev.wumbo.sdm.ui.CookieGrabberActivity
import dev.wumbo.sdm.ui.EmbeddedSnifferBrowser
import kotlinx.coroutines.launch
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
        UpdateChecker.checkInBackground(ctx)
    }
    val pagerState = rememberPagerState(initialPage = desiredTab.coerceIn(0, 3), pageCount = { 4 })
    var showAddBar by remember { mutableStateOf(false) }
    var showBrowserTools by remember { mutableStateOf(false) }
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
    val targetPagerHeight = when (pagerState.settledPage) {
        0 -> browserHeightDp.coerceIn(200f, maxBrowserHeightDp).dp
        1 -> {
            val base = when {
                activeTasks.size <= 1 -> 185f
                activeTasks.size == 2 -> 300f
                else -> 415f
            }
            (base + otherTabsDeltaDp).coerceIn(150f, 520f).dp
        }
        else -> (245f + otherTabsDeltaDp).coerceIn(160f, 520f).dp
    }
    val animatedPagerHeight by animateDpAsState(
        targetValue = targetPagerHeight,
        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
        label = "pagerHeight"
    )
    val effectivePagerHeight = if (isResizing) targetPagerHeight else animatedPagerHeight

    val hasCustomBg = settings.backgroundStyle != BackgroundStyle.NONE
    val cardCorner = if (activeFullScreen) 10.dp else 24.dp
    val cardHPad = if (activeFullScreen) 2.dp else 6.dp

    Surface(
        modifier = modifier
            .then(if (activeFullScreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
            .padding(horizontal = cardHPad)
            .clip(RoundedCornerShape(cardCorner)),
        shape = RoundedCornerShape(cardCorner),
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
        Box(modifier = if (activeFullScreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
            if (hasCustomBg) {
                ThemeBackgroundCanvas(
                    style = settings.backgroundStyle,
                    modifier = Modifier.matchParentSize()
                )
            }
            Column(
                modifier = Modifier
                    .then(if (activeFullScreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                    .then(
                        if (hasCustomBg) Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = (opacity * 0.72f).coerceIn(0.25f, 0.95f)))
                        else Modifier
                    )
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
            // Compact Header: ⚡ SDM (dedicated click/long-press without parent drag conflict) + Draggable Tab Bar + Quick Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val sdmSelected = pagerState.currentPage == 0
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (sdmSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.combinedClickable(
                        onClick = {
                            if (pagerState.currentPage == 0) {
                                showBrowserTools = !showBrowserTools
                            } else {
                                browserMounted = true
                                scope.launch { pagerState.animateScrollToPage(0) }
                            }
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            browserMounted = true
                            if (pagerState.currentPage != 0) {
                                scope.launch { pagerState.animateScrollToPage(0) }
                                showBrowserTools = true
                            } else {
                                showBrowserTools = !showBrowserTools
                            }
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Bolt,
                            contentDescription = "Browser",
                            tint = if (sdmSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (radarItems.isNotEmpty()) "Minis ${radarItems.size}" else "Minis",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (sdmSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Spacer(Modifier.width(6.dp))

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
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabNames.forEachIndexed { idx, label ->
                        val pageIdx = idx + 1
                        val selected = pagerState.currentPage == pageIdx
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.clickable {
                                scope.launch { pagerState.animateScrollToPage(pageIdx) }
                            }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                maxLines = 1
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { showAddBar = !showAddBar },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        if (showAddBar) Icons.Rounded.Close else Icons.Rounded.Add,
                        contentDescription = "Add URL",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (showOverlayControls) {
                    IconButton(
                        onClick = onMinimize,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Minimize,
                            contentDescription = "Minimize",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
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
                                        scope.launch { pagerState.animateScrollToPage(1) }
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

            // Inline Add URL Bar
            AnimatedVisibility(visible = showAddBar) {
                InlineAddUrlBar(
                    s = s,
                    onAdd = { url ->
                        showAddBar = false
                        DownloadService.enqueue(ctx, url, showFloating = Settings.canDrawOverlays(ctx))
                        scope.launch { pagerState.animateScrollToPage(1) }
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
                                scope.launch { pagerState.animateScrollToPage(1) }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize())
                    }
                    1 -> ActiveDownloadsList(activeTasks = activeTasks, ctx = ctx, s = s, onShowAdd = { showAddBar = true })
                    2 -> CompletedFilesList(completedTasks = completedTasks, ctx = ctx, s = s)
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
                                    val totalCardPx = ((BrowserSessionStore.browserHeightDp + 96f) * density).roundToInt()
                                    onEnsureFitsHeight(totalCardPx)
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

@Composable
private fun InlineAddUrlBar(s: SdmStrings, onAdd: (String) -> Unit) {
    val ctx = LocalContext.current
    var url by remember { mutableStateOf("") }

    Column(modifier = Modifier.padding(top = 8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                placeholder = { Text(s.addLinkHint, style = MaterialTheme.typography.bodySmall) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            )
            IconButton(
                onClick = {
                    val clip = LinkCatcher.readClipboardUrl(ctx)
                    if (clip != null) url = clip
                    else Toast.makeText(ctx, s.pasteEmpty, Toast.LENGTH_SHORT).show()
                }
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste", tint = MaterialTheme.colorScheme.primary)
            }
            Button(
                onClick = {
                    val valid = LinkCatcher.extractUrl(url)
                    if (valid != null) onAdd(valid)
                    else Toast.makeText(ctx, s.invalidUrl, Toast.LENGTH_SHORT).show()
                },
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(s.downloadBtn, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun ActiveDownloadsList(
    activeTasks: List<DownloadTask>,
    ctx: Context,
    s: SdmStrings,
    onShowAdd: () -> Unit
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

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(activeTasks, key = { it.id }) { task ->
            DownloadItemCard(task = task, ctx = ctx, s = s)
        }
    }
}

@Composable
private fun DownloadItemCard(task: DownloadTask, ctx: Context, s: SdmStrings) {
    val live = rememberLiveTelemetry(task)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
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
                height = 10.dp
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
                        Icon(Icons.Rounded.Pause, contentDescription = "Jeda", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    }
                } else {
                    IconButton(
                        onClick = { DownloadService.resume(ctx, task.id) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Lanjut", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    }
                }

                IconButton(
                    onClick = { DownloadService.cancel(ctx, task.id) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Batal", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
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
        }
    }
}

@Composable
private fun CompletedFilesList(completedTasks: List<DownloadTask>, ctx: Context, s: SdmStrings) {
    var filterIdx by remember { mutableStateOf(0) }
    val filters = listOf(s.filterAll, s.filterVideo, s.filterApk, s.filterArchive, s.filterDocs)
    val filtered = remember(completedTasks, filterIdx) {
        completedTasks.filter { t ->
            val n = t.fileName.lowercase()
            when (filterIdx) {
                1 -> n.endsWith(".mp4") || n.endsWith(".mkv") || n.endsWith(".webm") || n.endsWith(".mov")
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
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            filters.forEachIndexed { idx, f ->
                FilterChip(
                    selected = filterIdx == idx,
                    onClick = { filterIdx = idx },
                    label = { Text(f, style = MaterialTheme.typography.labelSmall) }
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
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.id }) { task ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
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
                                Icon(Icons.Rounded.FolderOpen, contentDescription = "Buka", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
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
                                        ctx.startActivity(Intent.createChooser(share, "Bagikan file").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Bagikan", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = { DownloadStore.removeTask(task.id) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactSettingsList(ctx: Context, s: SdmStrings, onRequestFocusable: (Boolean) -> Unit = {}) {
    val settings by SdmPrefs.settings.collectAsState()
    val hasOverlay = Settings.canDrawOverlays(ctx)
    val hasAccessibility = SdmAccessibilityService.isRunning
    var homepageDraft by remember(settings.browserHomepage) { mutableStateOf(settings.browserHomepage) }
    var threadsDraft by remember(settings.threads) { mutableFloatStateOf(settings.threads.toFloat()) }
    var opacityDraft by remember(settings.overlayOpacity) { mutableFloatStateOf(settings.overlayOpacity) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Language quick switcher
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(s.languageLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = settings.language == lang,
                            onClick = { SdmPrefs.update { it.copy(language = lang) } },
                            label = { Text(lang.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        // Permissions quick row
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.overlayPermTitle, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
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
                        Text(s.autoCatchTitle, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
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
            }
        }

        // Threads & Booster
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    "${s.parallelConns}: ${threadsDraft.roundToInt()} Thread",
                    style = MaterialTheme.typography.labelLarge,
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
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(s.slowRescue, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    Switch(checked = settings.autoRescue, onCheckedChange = { v -> SdmPrefs.update { it.copy(autoRescue = v) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(s.autoCatchClipboard, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    Switch(checked = settings.autoCatchClipboard, onCheckedChange = { v -> SdmPrefs.update { it.copy(autoCatchClipboard = v) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(s.wifiOnlyLabel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    Switch(checked = settings.wifiOnly, onCheckedChange = { v -> SdmPrefs.update { it.copy(wifiOnly = v) } })
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "${s.maxConcurrentLabel}: ${settings.maxConcurrent}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..4).forEach { count ->
                        FilterChip(
                            selected = settings.maxConcurrent == count,
                            onClick = { SdmPrefs.update { it.copy(maxConcurrent = count) } },
                            label = { Text("$count", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        // Theme & Appearance (manual bottom handle replaces static height scale slider)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(s.webDarkModeLabel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    Switch(checked = settings.webDarkMode, onCheckedChange = { v -> SdmPrefs.update { it.copy(webDarkMode = v) } })
                }

                Text(
                    "${s.floatingOpacity}: ${(opacityDraft * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge,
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

                Text(s.themeLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { SdmPrefs.update { it.copy(themeMode = mode) } },
                            label = { Text(s.themeLabel(mode), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Text(s.paletteLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PaletteStyle.entries.forEach { style ->
                        FilterChip(
                            selected = settings.paletteStyle == style,
                            onClick = { SdmPrefs.update { it.copy(paletteStyle = style) } },
                            label = { Text(style.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Text(s.bgLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BackgroundStyle.entries.forEach { bg ->
                        FilterChip(
                            selected = settings.backgroundStyle == bg,
                            onClick = { SdmPrefs.update { it.copy(backgroundStyle = bg) } },
                            label = { Text(s.bgLabel(bg), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        // Custom Homepage & DNS (DoH)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(s.dnsLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DnsMode.entries.forEach { dns ->
                        FilterChip(
                            selected = settings.dnsMode == dns,
                            onClick = { SdmPrefs.update { it.copy(dnsMode = dns) } },
                            label = { Text(dns.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Text(s.homepageLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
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
        }

        // App Version & Manual Update Check
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Minis", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
