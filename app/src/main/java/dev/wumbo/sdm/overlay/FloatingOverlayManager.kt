package dev.wumbo.sdm.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.wumbo.sdm.capture.SdmAccessibilityService
import dev.wumbo.sdm.data.DownloadState
import dev.wumbo.sdm.data.DownloadStore
import dev.wumbo.sdm.data.DownloadTask
import dev.wumbo.sdm.data.SdmPrefs
import dev.wumbo.sdm.data.rememberSdmStrings
import dev.wumbo.sdm.ui.BrowserSessionStore
import dev.wumbo.sdm.ui.components.SdmFloatingCard
import dev.wumbo.sdm.ui.components.rememberLiveTelemetry
import dev.wumbo.sdm.ui.theme.SdmTheme
import kotlin.math.roundToInt

class FloatingOverlayManager(private val ctx: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeWm: WindowManager = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var mainView: View? = null
    private var dismissView: ComposeView? = null
    private var mainOwner: OverlayLifecycleOwner? = null
    private var dismissOwner: OverlayLifecycleOwner? = null
    private var mainParams: WindowManager.LayoutParams? = null
    private var isDraggingState = mutableStateOf(false)
    private var isHoveringDismissState = mutableStateOf(false)
    private var savedBubbleX: Int = 0
    private var savedBubbleY: Int = Int.MIN_VALUE
    private var savedCardY: Int = Int.MIN_VALUE
    private var lastHostCtx: Context? = null
    private var lastWinType: Int = 0
    private var isFullScreenMode: Boolean = false

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(ctx) || SdmAccessibilityService.instance != null

    private fun resolveHostAndType(): Triple<Context, WindowManager, Int> {
        // Prefer standard TYPE_APPLICATION_OVERLAY when granted (proven 100% stable on all OEM ROMs)
        if (Settings.canDrawOverlays(ctx)) {
            return Triple(ctx, ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager, overlayType())
        }
        val a11y = SdmAccessibilityService.instance
        if (a11y != null) {
            return Triple(
                a11y,
                a11y.getSystemService(Context.WINDOW_SERVICE) as WindowManager,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            )
        }
        return Triple(ctx, ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager, overlayType())
    }

    private fun ensureDismissViewAttached() {
        if (dismissView != null) return
        val hostCtx = lastHostCtx ?: return
        val dm = hostCtx.resources.displayMetrics
        val dOwner = OverlayLifecycleOwner().also { it.onCreate(); it.onStart(); it.onResume() }
        val dView = ComposeView(hostCtx).apply {
            setViewTreeLifecycleOwner(dOwner)
            setViewTreeSavedStateRegistryOwner(dOwner)
            setViewTreeViewModelStoreOwner(dOwner)
            setContent {
                SdmTheme {
                    DismissZoneOverlay(
                        visible = isDraggingState.value,
                        hovering = isHoveringDismissState.value
                    )
                }
            }
        }
        val dParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            (130 * dm.density).roundToInt(),
            lastWinType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }
        val dAdded = runCatching { activeWm.addView(dView, dParams) }.isSuccess
        if (dAdded) {
            dismissView = dView
            dismissOwner = dOwner
        } else {
            dOwner.onDestroy()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (!canDrawOverlays()) return
        if (mainView != null) return

        val (hostCtx, wm, winType) = resolveHostAndType()
        activeWm = wm
        lastHostCtx = hostCtx
        lastWinType = winType
        val dm = hostCtx.resources.displayMetrics
        val screenH = dm.heightPixels
        if (savedCardY == Int.MIN_VALUE) savedCardY = (screenH * 0.14f).roundToInt()
        if (savedBubbleY == Int.MIN_VALUE) savedBubbleY = (screenH * 0.42f).roundToInt()

        // Main floating window (TOP gravity prevents vertical center-shift oscillation during manual bottom resize)
        val mOwner = OverlayLifecycleOwner().also { it.onCreate(); it.onStart(); it.onResume() }
        val mParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            winType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = savedCardY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        mainParams = mParams

        val container = object : FrameLayout(hostCtx) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && DownloadStore.selectedTabIndex.value == 0) {
                    val wv = BrowserSessionStore.activeWebView()
                    val canWebBack = wv != null && wv.canGoBack()
                    val inFull = BrowserSessionStore.isBrowserFullScreen
                    if (canWebBack || inFull) {
                        if (event.action == KeyEvent.ACTION_UP) {
                            if (canWebBack) wv?.goBack() else BrowserSessionStore.isBrowserFullScreen = false
                        }
                        return true
                    }
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setViewTreeLifecycleOwner(mOwner)
            setViewTreeSavedStateRegistryOwner(mOwner)
            setViewTreeViewModelStoreOwner(mOwner)
        }
        val mView = ComposeView(hostCtx).apply {
            setViewTreeLifecycleOwner(mOwner)
            setViewTreeSavedStateRegistryOwner(mOwner)
            setViewTreeViewModelStoreOwner(mOwner)
            setContent {
                SdmTheme {
                    FloatingOverlayRoot(
                        onModeChange = { minimized, focusable ->
                            val p = mainParams ?: return@FloatingOverlayRoot
                            val targetW = if (minimized) WindowManager.LayoutParams.WRAP_CONTENT else WindowManager.LayoutParams.MATCH_PARENT
                            val targetH = if (!minimized && isFullScreenMode) {
                                WindowManager.LayoutParams.MATCH_PARENT
                            } else {
                                WindowManager.LayoutParams.WRAP_CONTENT
                            }
                            val targetFlags = when {
                                focusable && !minimized && isFullScreenMode ->
                                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                                focusable && !minimized ->
                                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                                !minimized && isFullScreenMode ->
                                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                                else ->
                                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                            }
                            val targetX = if (minimized) savedBubbleX else 0
                            val targetY = when {
                                minimized -> savedBubbleY
                                isFullScreenMode -> 0
                                else -> savedCardY
                            }
                            if (p.width != targetW || p.height != targetH || p.flags != targetFlags || p.x != targetX || p.y != targetY) {
                                p.width = targetW
                                p.height = targetH
                                p.flags = targetFlags
                                p.x = targetX
                                p.y = targetY
                                runCatching { activeWm.updateViewLayout(container, p) }
                            }
                        },
                        onFullScreenChange = { full ->
                            isFullScreenMode = full
                            val p = mainParams ?: return@FloatingOverlayRoot
                            if (p.width == WindowManager.LayoutParams.WRAP_CONTENT) return@FloatingOverlayRoot
                            val targetH = if (full) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT
                            val targetY = if (full) 0 else savedCardY
                            val targetFlags = if (full) {
                                (p.flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
                            } else {
                                p.flags and WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN.inv()
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                            }
                            if (p.height != targetH || p.y != targetY || p.flags != targetFlags) {
                                p.height = targetH
                                p.y = targetY
                                p.flags = targetFlags
                                runCatching { activeWm.updateViewLayout(container, p) }
                            }
                        },
                        onEnsureFitsHeight = { desiredCardHeightPx ->
                            val p = mainParams ?: return@FloatingOverlayRoot
                            if (isFullScreenMode || p.width == WindowManager.LayoutParams.WRAP_CONTENT) return@FloatingOverlayRoot
                            val maxTop = (screenH - desiredCardHeightPx - (24 * dm.density).roundToInt()).coerceAtLeast(0)
                            if (p.y > maxTop) {
                                p.y = maxTop
                                savedCardY = maxTop
                                runCatching { activeWm.updateViewLayout(container, p) }
                            }
                        },
                        onDragStart = {
                            ensureDismissViewAttached()
                            isDraggingState.value = true
                        },
                        onDragDelta = { dx, dy, localY ->
                            val p = mainParams ?: return@FloatingOverlayRoot
                            if (isFullScreenMode && p.width != WindowManager.LayoutParams.WRAP_CONTENT) return@FloatingOverlayRoot
                            val isBubble = p.width == WindowManager.LayoutParams.WRAP_CONTENT
                            if (isBubble) {
                                p.x += dx.roundToInt()
                                savedBubbleX = p.x
                                p.y = (p.y + dy.roundToInt()).coerceIn(0, (screenH - 80).coerceAtLeast(0))
                                savedBubbleY = p.y
                            } else {
                                p.y = (p.y + dy.roundToInt()).coerceIn(0, (screenH - 120).coerceAtLeast(0))
                                savedCardY = p.y
                            }
                            runCatching { activeWm.updateViewLayout(container, p) }
                            val approxScreenY = p.y + localY
                            isHoveringDismissState.value = approxScreenY > screenH * 0.78f
                        },
                        onDragEnd = {
                            val shouldDismiss = isHoveringDismissState.value
                            isDraggingState.value = false
                            isHoveringDismissState.value = false
                            if (shouldDismiss) {
                                DownloadStore.hideOverlay()
                            }
                        },
                        onResetCenter = {
                            val p = mainParams ?: return@FloatingOverlayRoot
                            p.x = 0
                            p.y = if (isFullScreenMode) 0 else savedCardY
                            runCatching { activeWm.updateViewLayout(container, p) }
                        }
                    )
                }
            }
        }
        container.addView(
            mView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        val mAdded = runCatching { activeWm.addView(container, mParams) }.isSuccess
        if (mAdded) {
            mainView = container
            mainOwner = mOwner
        } else {
            mOwner.onDestroy()
            mainParams = null
        }
    }

    fun hide() {
        val mv = mainView
        val dv = dismissView
        val mo = mainOwner
        val doOwner = dismissOwner
        val wm = activeWm
        mainView = null
        dismissView = null
        mainOwner = null
        dismissOwner = null
        mainParams = null
        isDraggingState.value = false
        isHoveringDismissState.value = false

        // Post removal/destroy to next frame so Compose finishes any in-flight onClick event safely
        mainHandler.post {
            mv?.let { v -> runCatching { wm.removeViewImmediate(v) }.onFailure { runCatching { wm.removeView(v) } } }
            dv?.let { v -> runCatching { wm.removeViewImmediate(v) }.onFailure { runCatching { wm.removeView(v) } } }
            runCatching { mo?.onDestroy() }
            runCatching { doOwner?.onDestroy() }
        }
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)
        override val viewModelStore = ViewModelStore()
        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

        fun onCreate() {
            savedStateController.performRestore(null)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }
        fun onStart() = lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        fun onResume() = lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        fun onDestroy() {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            viewModelStore.clear()
        }
    }
}

@Composable
private fun DismissZoneOverlay(visible: Boolean, hovering: Boolean) {
    val s = rememberSdmStrings()
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut()
        ) {
            val scale by animateFloatAsState(
                targetValue = if (hovering) 1.22f else 1.0f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "dismissScale"
            )
            Surface(
                modifier = Modifier.scale(scale),
                shape = CircleShape,
                color = if (hovering) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                contentColor = if (hovering) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface,
                tonalElevation = 8.dp,
                shadowElevation = 10.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Tutup Floating",
                        tint = if (hovering) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (hovering) s.dragDismissRelease else s.dragDismissHint,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (hovering) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingOverlayRoot(
    onModeChange: (minimized: Boolean, focusable: Boolean) -> Unit,
    onFullScreenChange: (Boolean) -> Unit,
    onEnsureFitsHeight: (Int) -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Float, Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onResetCenter: () -> Unit
) {
    val tasks by DownloadStore.tasks.collectAsState()
    val minimized by DownloadStore.overlayMinimized.collectAsState()
    val focusableState = remember { mutableStateOf(false) }

    LaunchedEffect(minimized, focusableState.value) {
        onModeChange(minimized, focusableState.value)
    }

    if (minimized) {
        val primaryTask = remember(tasks) {
            tasks.firstOrNull {
                it.state == DownloadState.RUNNING ||
                    it.state == DownloadState.CONNECTING ||
                    it.state == DownloadState.QUEUED
            } ?: tasks.firstOrNull()
        }
        FloatingPill(
            task = primaryTask,
            onExpand = {
                DownloadStore.setOverlayMinimized(false)
                onResetCenter()
            },
            onDragStart = onDragStart,
            onDragDelta = onDragDelta,
            onDragEnd = onDragEnd
        )
    } else {
        SdmFloatingCard(
            showOverlayControls = true,
            onMinimize = { DownloadStore.setOverlayMinimized(true) },
            onClose = { DownloadStore.hideOverlay() },
            onRequestFocusable = { needFocus -> focusableState.value = needFocus },
            onFullScreenChange = onFullScreenChange,
            onEnsureFitsHeight = onEnsureFitsHeight,
            onDragStart = onDragStart,
            onDragDelta = onDragDelta,
            onDragEnd = onDragEnd
        )
    }
}

@Composable
private fun FloatingPill(
    task: DownloadTask?,
    onExpand: () -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Float, Float, Float) -> Unit,
    onDragEnd: () -> Unit
) {
    val isDownloading = task != null && (
        task.state == DownloadState.RUNNING ||
            task.state == DownloadState.CONNECTING ||
            task.state == DownloadState.QUEUED
        )

    val sonarTransition = rememberInfiniteTransition(label = "sonar")
    val sonarProgress by sonarTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sonarWave"
    )

    val dotGreen = androidx.compose.ui.graphics.Color(0xFF00E676)

    Box(
        modifier = Modifier
            .size(40.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { onDragStart() },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDragDelta(dragAmount.x, dragAmount.y, change.position.y)
                    }
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onExpand() },
        contentAlignment = Alignment.Center
    ) {
        if (isDownloading) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val minR = 6.dp.toPx()
                val maxR = (size.minDimension / 2f) - 1.dp.toPx()
                val phases = floatArrayOf(
                    sonarProgress,
                    (sonarProgress + 0.333f) % 1f,
                    (sonarProgress + 0.666f) % 1f
                )
                for (t in phases) {
                    val r = minR + (maxR - minR) * t
                    val fade = (1f - t) * (1f - t)
                    drawCircle(
                        color = dotGreen.copy(alpha = (fade * 0.78f).coerceIn(0f, 1f)),
                        radius = r,
                        style = Stroke(width = (2.2.dp.toPx() * (1f - t * 0.5f)).coerceAtLeast(0.8f))
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .size(13.dp)
                .clip(CircleShape)
                .background(dotGreen)
                .padding(2.dp)
        )
    }
}

fun openDownloadedFile(ctx: Context, task: DownloadTask) {
    if (task.savedUri.isBlank()) {
        Toast.makeText(ctx, "File not available yet", Toast.LENGTH_SHORT).show()
        return
    }
    DownloadStore.setOverlayMinimized(true)
    runCatching {
        val uri = Uri.parse(task.savedUri)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, task.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(intent)
    }.onFailure {
        Toast.makeText(ctx, "No app found to open this file", Toast.LENGTH_SHORT).show()
    }
}
