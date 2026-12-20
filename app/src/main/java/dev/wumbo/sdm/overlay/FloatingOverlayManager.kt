package dev.wumbo.sdm.overlay

import android.annotation.SuppressLint
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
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
import dev.wumbo.sdm.data.rememberSdmStrings
import dev.wumbo.sdm.ui.BrowserSessionStore
import dev.wumbo.sdm.ui.components.SdmFloatingCard
import dev.wumbo.sdm.ui.theme.SdmTheme
import dev.wumbo.sdm.ui.theme.SystemThemeTracker
import kotlin.math.roundToInt

class FloatingOverlayManager(private val ctx: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeWm: WindowManager = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var mainView: View? = null
    private var dismissView: ComposeView? = null
    private var mainOwner: OverlayLifecycleOwner? = null
    private var dismissOwner: OverlayLifecycleOwner? = null
    private var mainParams: WindowManager.LayoutParams? = null
    private var configCallbacks: ComponentCallbacks? = null
    private var isDraggingState = mutableStateOf(false)
    private var isHoveringDismissState = mutableStateOf(false)
    private var savedBubbleX: Int = Int.MIN_VALUE
    private var savedBubbleY: Int = Int.MIN_VALUE
    private var savedCardY: Int = Int.MIN_VALUE
    private var lastHostCtx: Context? = null
    private var lastWinType: Int = 0
    private var isFullScreenMode: Boolean = false
    private var isCurrentlyMinimized: Boolean = false

    private data class ScreenBounds(val w: Int, val h: Int, val safeTop: Int, val safeBottom: Int)

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(ctx) || SdmAccessibilityService.instance != null

    private fun resolveHostAndType(): Triple<Context, WindowManager, Int> {
        if (Settings.canDrawOverlays(ctx)) {
            val type = overlayType()
            val windowCtx = createOverlayWindowContext(ctx, type)
            val wm = windowCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            return Triple(windowCtx, wm, type)
        }
        val a11y = SdmAccessibilityService.instance
        if (a11y != null) {
            return Triple(
                a11y,
                a11y.getSystemService(Context.WINDOW_SERVICE) as WindowManager,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            )
        }
        val type = overlayType()
        return Triple(ctx, ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager, type)
    }

    private fun createOverlayWindowContext(baseCtx: Context, winType: Int): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val dm = baseCtx.getSystemService(DisplayManager::class.java)
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            if (display != null) {
                return runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        baseCtx.createWindowContext(display, winType, null)
                    } else {
                        @Suppress("DEPRECATION")
                        baseCtx.createDisplayContext(display).createWindowContext(winType, null)
                    }
                }.getOrDefault(baseCtx)
            }
        }
        return baseCtx
    }

    private fun currentBounds(hostCtx: Context, wm: WindowManager): ScreenBounds {
        val dm = hostCtx.resources.displayMetrics
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = wm.currentWindowMetrics
            val b = metrics.bounds
            val topInsets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
            )
            val navInsets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.navigationBars()
            )
            return ScreenBounds(
                w = b.width().coerceAtLeast(320),
                h = b.height().coerceAtLeast(480),
                safeTop = topInsets.top.coerceAtLeast(0),
                safeBottom = navInsets.bottom.coerceAtLeast(0)
            )
        }
        return ScreenBounds(
            w = dm.widthPixels.coerceAtLeast(320),
            h = dm.heightPixels.coerceAtLeast(480),
            safeTop = (26 * dm.density).roundToInt(),
            safeBottom = (44 * dm.density).roundToInt()
        )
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
        SystemThemeTracker.sync(hostCtx.resources.configuration)

        val dm = hostCtx.resources.displayMetrics
        val bounds = currentBounds(hostCtx, wm)
        val pillPx = (52 * dm.density).roundToInt().coerceAtLeast(96)
        if (savedCardY == Int.MIN_VALUE) {
            savedCardY = (bounds.safeTop + (bounds.h * 0.10f).roundToInt()).coerceAtLeast(bounds.safeTop)
        }
        if (savedBubbleX == Int.MIN_VALUE) {
            savedBubbleX = (bounds.w - pillPx - (10 * dm.density).roundToInt()).coerceAtLeast(0)
        }
        if (savedBubbleY == Int.MIN_VALUE) {
            savedBubbleY = (bounds.h * 0.36f).roundToInt()
                .coerceIn(bounds.safeTop, (bounds.h - pillPx - bounds.safeBottom).coerceAtLeast(bounds.safeTop))
        }

        val mOwner = OverlayLifecycleOwner().also { it.onCreate(); it.onStart(); it.onResume() }
        val startMinimized = DownloadStore.overlayMinimized.value
        isCurrentlyMinimized = startMinimized

        val mParams = WindowManager.LayoutParams(
            if (startMinimized) pillPx else WindowManager.LayoutParams.MATCH_PARENT,
            if (startMinimized) pillPx else WindowManager.LayoutParams.WRAP_CONTENT,
            winType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = if (startMinimized) (Gravity.TOP or Gravity.START) else (Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            x = if (startMinimized) savedBubbleX.coerceIn(0, (bounds.w - pillPx).coerceAtLeast(0)) else 0
            y = if (startMinimized) savedBubbleY else savedCardY
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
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

        val cb = object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) {
                SystemThemeTracker.sync(newConfig)
                val p = mainParams ?: return
                val b = currentBounds(hostCtx, activeWm)
                val px = (52 * hostCtx.resources.displayMetrics.density).roundToInt().coerceAtLeast(96)
                if (isCurrentlyMinimized) {
                    savedBubbleX = savedBubbleX.coerceIn(0, (b.w - px).coerceAtLeast(0))
                    savedBubbleY = savedBubbleY.coerceIn(b.safeTop, (b.h - px - b.safeBottom).coerceAtLeast(b.safeTop))
                    p.x = savedBubbleX
                    p.y = savedBubbleY
                } else if (!isFullScreenMode) {
                    savedCardY = savedCardY.coerceIn(b.safeTop, (b.h - (160 * hostCtx.resources.displayMetrics.density).roundToInt()).coerceAtLeast(b.safeTop))
                    p.y = savedCardY
                }
                runCatching { activeWm.updateViewLayout(container, p) }
            }

            override fun onLowMemory() {}
        }
        runCatching { hostCtx.registerComponentCallbacks(cb) }
        configCallbacks = cb

        val mView = ComposeView(hostCtx).apply {
            setViewTreeLifecycleOwner(mOwner)
            setViewTreeSavedStateRegistryOwner(mOwner)
            setViewTreeViewModelStoreOwner(mOwner)
            setContent {
                SdmTheme {
                    FloatingOverlayRoot(
                        onModeChange = { minimized, focusable ->
                            isCurrentlyMinimized = minimized
                            val p = mainParams ?: return@FloatingOverlayRoot
                            val b = currentBounds(hostCtx, activeWm)
                            val curDensity = hostCtx.resources.displayMetrics.density
                            val px = (52 * curDensity).roundToInt().coerceAtLeast(96)

                            val targetW = when {
                                minimized -> px
                                else -> WindowManager.LayoutParams.MATCH_PARENT
                            }
                            val targetH = when {
                                minimized -> px
                                isFullScreenMode -> WindowManager.LayoutParams.MATCH_PARENT
                                else -> WindowManager.LayoutParams.WRAP_CONTENT
                            }
                            val targetGravity = if (minimized) {
                                Gravity.TOP or Gravity.START
                            } else {
                                Gravity.TOP or Gravity.CENTER_HORIZONTAL
                            }
                            val targetFlags = when {
                                minimized ->
                                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                                isFullScreenMode ->
                                    (if (focusable) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or
                                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                                else ->
                                    (if (focusable) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or
                                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                            }
                            val targetSoftInput = if (!minimized && isFullScreenMode) {
                                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                            } else {
                                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
                            }
                            val targetX = if (minimized) {
                                savedBubbleX.coerceIn(0, (b.w - px).coerceAtLeast(0))
                            } else 0
                            val targetY = when {
                                minimized -> savedBubbleY.coerceIn(b.safeTop, (b.h - px - b.safeBottom).coerceAtLeast(b.safeTop))
                                isFullScreenMode -> 0
                                else -> savedCardY.coerceIn(b.safeTop, (b.h - (160 * curDensity).roundToInt()).coerceAtLeast(b.safeTop))
                            }
                            if (p.width != targetW || p.height != targetH || p.gravity != targetGravity ||
                                p.flags != targetFlags || p.softInputMode != targetSoftInput ||
                                p.x != targetX || p.y != targetY
                            ) {
                                p.width = targetW
                                p.height = targetH
                                p.gravity = targetGravity
                                p.flags = targetFlags
                                p.softInputMode = targetSoftInput
                                p.x = targetX
                                p.y = targetY
                                runCatching { activeWm.updateViewLayout(container, p) }
                            }
                        },
                        onFullScreenChange = { full ->
                            isFullScreenMode = full
                            if (isCurrentlyMinimized) return@FloatingOverlayRoot
                            val p = mainParams ?: return@FloatingOverlayRoot
                            val b = currentBounds(hostCtx, activeWm)
                            val targetH = if (full) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT
                            val targetY = if (full) 0 else savedCardY.coerceIn(b.safeTop, (b.h - (160 * hostCtx.resources.displayMetrics.density).roundToInt()).coerceAtLeast(b.safeTop))
                            val targetFlags = if (full) {
                                p.flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                            } else {
                                (p.flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN) and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS.inv()
                            }
                            val targetSoftInput = if (full) {
                                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                            } else {
                                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                            }
                            if (p.height != targetH || p.y != targetY || p.flags != targetFlags || p.softInputMode != targetSoftInput) {
                                p.height = targetH
                                p.y = targetY
                                p.flags = targetFlags
                                p.softInputMode = targetSoftInput
                                runCatching { activeWm.updateViewLayout(container, p) }
                            }
                        },
                        onEnsureFitsHeight = { desiredCardHeightPx ->
                            val p = mainParams ?: return@FloatingOverlayRoot
                            if (isFullScreenMode || isCurrentlyMinimized) return@FloatingOverlayRoot
                            val b = currentBounds(hostCtx, activeWm)
                            val maxTop = (b.h - desiredCardHeightPx - b.safeBottom - (12 * hostCtx.resources.displayMetrics.density).roundToInt())
                                .coerceAtLeast(b.safeTop)
                            if (p.y > maxTop) {
                                p.y = maxTop
                                savedCardY = maxTop
                                runCatching { activeWm.updateViewLayout(container, p) }
                            }
                        },
                        onDragStart = {
                            if (isCurrentlyMinimized) {
                                ensureDismissViewAttached()
                                isDraggingState.value = true
                            }
                        },
                        onDragDelta = { dx, dy, localY ->
                            val p = mainParams ?: return@FloatingOverlayRoot
                            if (isFullScreenMode && !isCurrentlyMinimized) return@FloatingOverlayRoot
                            val b = currentBounds(hostCtx, activeWm)
                            val curDensity = hostCtx.resources.displayMetrics.density
                            val px = (52 * curDensity).roundToInt().coerceAtLeast(96)
                            if (isCurrentlyMinimized) {
                                p.x = (p.x + dx.roundToInt()).coerceIn(0, (b.w - px).coerceAtLeast(0))
                                savedBubbleX = p.x
                                p.y = (p.y + dy.roundToInt()).coerceIn(b.safeTop, (b.h - px - b.safeBottom).coerceAtLeast(b.safeTop))
                                savedBubbleY = p.y
                                val approxScreenY = p.y + localY
                                isHoveringDismissState.value = approxScreenY > b.h * 0.78f
                            } else {
                                // Expanded card moves smoothly along vertical axis only and NEVER disappears when dragged low
                                val minCardBottomPad = (160 * curDensity).roundToInt()
                                p.y = (p.y + dy.roundToInt()).coerceIn(b.safeTop, (b.h - minCardBottomPad).coerceAtLeast(b.safeTop))
                                savedCardY = p.y
                            }
                            runCatching { activeWm.updateViewLayout(container, p) }
                        },
                        onDragEnd = {
                            val shouldDismiss = isCurrentlyMinimized && isHoveringDismissState.value
                            isDraggingState.value = false
                            isHoveringDismissState.value = false
                            if (shouldDismiss) {
                                DownloadStore.hideOverlay()
                            } else if (isCurrentlyMinimized) {
                                // Magnetic edge snap to nearest horizontal side for clean green pill docking
                                val p = mainParams
                                if (p != null) {
                                    val b = currentBounds(hostCtx, activeWm)
                                    val curDensity = hostCtx.resources.displayMetrics.density
                                    val px = (52 * curDensity).roundToInt().coerceAtLeast(96)
                                    val pad = (8 * curDensity).roundToInt()
                                    val center = p.x + px / 2
                                    val targetX = if (center < b.w / 2) pad else (b.w - px - pad).coerceAtLeast(0)
                                    savedBubbleX = targetX
                                    p.x = targetX
                                    runCatching { activeWm.updateViewLayout(container, p) }
                                }
                            }
                        },
                        onResetCenter = {
                            val p = mainParams ?: return@FloatingOverlayRoot
                            val b = currentBounds(hostCtx, activeWm)
                            p.x = 0
                            p.y = if (isFullScreenMode) 0 else savedCardY.coerceIn(b.safeTop, (b.h - 240).coerceAtLeast(b.safeTop))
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
            configCallbacks?.let { runCatching { hostCtx.unregisterComponentCallbacks(it) } }
            configCallbacks = null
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
        val hCtx = lastHostCtx
        val cb = configCallbacks
        mainView = null
        dismissView = null
        mainOwner = null
        dismissOwner = null
        mainParams = null
        configCallbacks = null
        isDraggingState.value = false
        isHoveringDismissState.value = false
        isFullScreenMode = false

        cb?.let { listener -> hCtx?.let { runCatching { it.unregisterComponentCallbacks(listener) } } }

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

    LaunchedEffect(minimized) {
        if (minimized) {
            focusableState.value = false
            onFullScreenChange(false)
        }
    }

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

    val dotGreen = Color(0xFF00E676)

    Box(
        modifier = Modifier
            .size(52.dp)
            .semantics { contentDescription = "FloatingPill" }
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
                val minR = 13.dp.toPx()
                val maxR = (size.minDimension / 2f) - 1.5.dp.toPx()
                val phases = floatArrayOf(
                    sonarProgress,
                    (sonarProgress + 0.333f) % 1f,
                    (sonarProgress + 0.666f) % 1f
                )
                for (t in phases) {
                    val r = minR + (maxR - minR) * t
                    val fade = (1f - t) * (1f - t)
                    drawCircle(
                        color = dotGreen.copy(alpha = (fade * 0.85f).coerceIn(0f, 1f)),
                        radius = r,
                        style = Stroke(width = (2.2.dp.toPx() * (1f - t * 0.5f)).coerceAtLeast(1f))
                    )
                }
            }
        }

        // Crisp, high-contrast green floating orb so it never blends into light/dark wallpapers
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(0xFF051B0F).copy(alpha = 0.86f))
                .border(BorderStroke(2.dp, dotGreen), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = "Expand Minis",
                tint = dotGreen,
                modifier = Modifier.size(18.dp)
            )
        }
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
