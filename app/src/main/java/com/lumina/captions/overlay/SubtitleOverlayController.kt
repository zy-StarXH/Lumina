package com.lumina.captions.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import com.lumina.captions.domain.model.OverlayConfig
import com.lumina.captions.domain.model.SubtitleDisplayMode
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Owns the TYPE_APPLICATION_OVERLAY window: attaches/detaches the view, keeps it inside safe
 * bounds (system bars + cutout), persists drag/resize/control changes and reacts to rotation.
 */
class SubtitleOverlayController(
    private val context: Context,
    private val onPatchConfig: (OverlayConfig) -> Unit,
    private val onTogglePause: () -> Unit,
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val displayManager = context.getSystemService(DisplayManager::class.java)
    private val density = context.resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())

    private var view: SubtitleOverlayView? = null
    private var params: WindowManager.LayoutParams? = null
    private var config = OverlayConfig()
    private var attached = false
    private var displayRegistered = false

    private var currentX = 0
    private var currentY = 0
    private var dragDownRawX = 0f
    private var dragDownRawY = 0f
    private var dragStartX = 0
    private var dragStartY = 0
    private var resizeStartWidthDp = 0
    private var resizeStartX = 0
    private var resizingWidthDp = 0

    private val callbacks = object : OverlayViewCallbacks {
        override fun onDragStart(rawX: Float, rawY: Float) {
            dragDownRawX = rawX
            dragDownRawY = rawY
            dragStartX = currentX
            dragStartY = currentY
        }

        override fun onDragMove(rawX: Float, rawY: Float) {
            if (!attached) return
            val p = params ?: return
            val safe = safeBounds()
            val itemW = view?.width?.takeIf { it > 0 } ?: p.width
            val itemH = view?.height?.takeIf { it > 0 } ?: estimateHeightPx()
            currentX = clamp(
                dragStartX + (rawX - dragDownRawX).roundToInt(),
                safe.left + dp(MARGIN_DP),
                (safe.right - itemW - dp(MARGIN_DP)).coerceAtLeast(safe.left + dp(MARGIN_DP)),
            )
            currentY = clamp(
                dragStartY + (rawY - dragDownRawY).roundToInt(),
                safe.top + dp(MARGIN_DP),
                (safe.bottom - itemH - dp(MARGIN_DP)).coerceAtLeast(safe.top + dp(MARGIN_DP)),
            )
            p.x = currentX
            p.y = currentY
            safeUpdateLayout()
        }

        override fun onDragEnd() {
            if (!attached) return
            onPatchConfig(config.copy(x = currentX, y = currentY))
        }

        override fun onResizeStart() {
            resizeStartWidthDp = config.widthDp
            resizingWidthDp = config.widthDp
            resizeStartX = currentX
        }

        override fun onResizeMove(deltaX: Float) {
            if (!attached) return
            val p = params ?: return
            val safe = safeBounds()
            val safeWidthDp = (safe.width() / density - 16f).coerceAtLeast(MIN_WIDTH_DP.toFloat())
            val maxDp = min(MAX_WIDTH_DP.toFloat(), safeWidthDp).roundToInt()
            val targetDp = (resizeStartWidthDp + deltaX / density).roundToInt()
                .coerceIn(MIN_WIDTH_DP, maxDp.coerceAtLeast(MIN_WIDTH_DP))
            if (targetDp == resizingWidthDp && p.width == dp(targetDp)) return
            resizingWidthDp = targetDp
            val newWidthPx = dp(targetDp)
            p.width = newWidthPx
            currentX = clamp(
                resizeStartX,
                safe.left + dp(MARGIN_DP),
                (safe.right - newWidthPx - dp(MARGIN_DP)).coerceAtLeast(safe.left + dp(MARGIN_DP)),
            )
            p.x = currentX
            safeUpdateLayout()
            view?.post { clampAndUpdate() }
        }

        override fun onResizeEnd() {
            if (!attached) return
            onPatchConfig(config.copy(widthDp = resizingWidthDp, x = currentX, y = currentY))
        }

        override fun onBallTap() {
            if (!attached) return
            onPatchConfig(config.copy(minimized = false))
        }

        override fun onControlMode() {
            if (!attached) return
            val next = when (config.mode) {
                SubtitleDisplayMode.BILINGUAL -> SubtitleDisplayMode.SOURCE
                SubtitleDisplayMode.SOURCE -> SubtitleDisplayMode.TRANSLATION
                SubtitleDisplayMode.TRANSLATION -> SubtitleDisplayMode.BILINGUAL
            }
            onPatchConfig(config.copy(mode = next))
        }

        override fun onControlPause() {
            onTogglePause()
        }

        override fun onControlLock() {
            if (!attached) return
            onPatchConfig(config.copy(locked = !config.locked))
        }

        override fun onControlMinimize() {
            if (!attached) return
            onPatchConfig(config.copy(minimized = true))
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (attached && displayId == Display.DEFAULT_DISPLAY) {
                handler.post { handleDisplayChange() }
            }
        }
    }

    fun canDrawOverlay(): Boolean = Settings.canDrawOverlays(context)

    fun attach(
        initialConfig: OverlayConfig,
        render: OverlayRenderState,
        reduceMotion: Boolean,
        powerSaver: Boolean,
    ): Boolean {
        if (attached) return true
        if (!canDrawOverlay()) return false
        config = initialConfig
        val v = SubtitleOverlayView(context, callbacks).apply {
            applyConfig(initialConfig)
            setRender(render)
            setAnimationOptions(reduceMotion, powerSaver)
        }
        val p = buildLayoutParams(initialConfig)
        return try {
            windowManager.addView(v, p)
            view = v
            params = p
            attached = true
            registerDisplayListener()
            // Content growth/shrink changes measured height; re-clamp so the capsule never leaves safe bounds.
            v.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                if (attached && (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)) {
                    clampAndUpdate()
                }
            }
            v.post {
                // After first measure, clamp using real height.
                if (!attached) return@post
                if (config.x == null || config.y == null) {
                    applyDefaultPosition()
                }
                clampAndUpdate()
            }
            true
        } catch (_: Exception) {
            runCatching { windowManager.removeViewImmediate(v) }
            view = null
            params = null
            attached = false
            false
        }
    }

    fun updateConfig(newConfig: OverlayConfig) {
        val old = config
        config = newConfig
        val v = view ?: return
        v.applyConfig(newConfig)
        if (!attached) return
        val p = params ?: return
        val minimized = newConfig.minimized
        val safe = safeBounds()
        val targetWidth = if (minimized) dp(BALL_DP) else dp(clampWidthDp(newConfig.widthDp, safe))
        p.width = targetWidth
        p.height = if (minimized) dp(BALL_DP) else WindowManager.LayoutParams.WRAP_CONTENT
        p.flags = buildFlags(newConfig)
        p.alpha = if (newConfig.clickThrough) 0.8f else 1f
        if (newConfig.x != null) currentX = newConfig.x
        if (newConfig.y != null) currentY = newConfig.y
        if (newConfig.x == null || newConfig.y == null) {
            applyDefaultPosition()
        } else {
            clampPositionInto(safe, targetWidth, estimateHeightPx())
        }
        p.x = currentX
        p.y = currentY
        safeUpdateLayout()
        if (old.minimized != newConfig.minimized) {
            v.post { clampAndUpdate() }
        }
    }

    fun updateRender(render: OverlayRenderState) {
        view?.setRender(render)
    }

    fun updateAnimationOptions(reduceMotion: Boolean, powerSaver: Boolean) {
        view?.setAnimationOptions(reduceMotion, powerSaver)
    }

    /** Call from Service.onConfigurationChanged as a fallback on OEMs with delayed display callbacks. */
    fun onConfigurationChanged() {
        if (attached) handleDisplayChange()
    }

    fun detach() {
        if (!attached) return
        attached = false
        unregisterDisplayListener()
        val v = view
        view = null
        params = null
        if (v != null) {
            runCatching { windowManager.removeViewImmediate(v) }
        }
    }

    private fun buildLayoutParams(initial: OverlayConfig): WindowManager.LayoutParams {
        val safe = safeBounds()
        val minimized = initial.minimized
        val width = if (minimized) dp(BALL_DP) else dp(clampWidthDp(initial.widthDp, safe))
        val p = WindowManager.LayoutParams(
            width,
            if (minimized) dp(BALL_DP) else WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            buildFlags(initial),
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = if (initial.clickThrough) 0.8f else 1f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val itemH = estimateHeightPx()
        currentX = initial.x ?: defaultX(safe, width)
        currentY = initial.y ?: defaultY(safe, itemH)
        clampPositionInto(safe, width, itemH)
        p.x = currentX
        p.y = currentY
        return p
    }

    private fun buildFlags(cfg: OverlayConfig): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (cfg.clickThrough) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return flags
    }

    @Suppress("DEPRECATION")
    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun handleDisplayChange() {
        if (!attached) return
        val v = view ?: return
        val p = params ?: return
        val safe = safeBounds()
        val width = if (config.minimized) dp(BALL_DP) else dp(clampWidthDp(config.widthDp, safe))
        if (p.width != width) p.width = width
        if (config.minimized && p.height != dp(BALL_DP)) p.height = dp(BALL_DP)
        if (config.x == null || config.y == null) {
            applyDefaultPosition()
        } else {
            clampPositionInto(safe, width, estimateHeightPx())
        }
        p.x = currentX
        p.y = currentY
        safeUpdateLayout()
        v.requestLayout()
        v.post { clampAndUpdate() }
    }

    private fun applyDefaultPosition() {
        val safe = safeBounds()
        val width = params?.width?.takeIf { it > 0 } ?: dp(clampWidthDp(config.widthDp, safe))
        currentX = defaultX(safe, width)
        currentY = defaultY(safe, estimateHeightPx())
    }

    private fun clampAndUpdate() {
        if (!attached) return
        val v = view ?: return
        val p = params ?: return
        val safe = safeBounds()
        val itemW = v.width.takeIf { it > 0 } ?: p.width
        val itemH = v.height.takeIf { it > 0 } ?: estimateHeightPx()
        clampPositionInto(safe, itemW, itemH)
        if (p.x != currentX || p.y != currentY) {
            p.x = currentX
            p.y = currentY
            safeUpdateLayout()
        }
    }

    private fun clampPositionInto(safe: Rect, itemW: Int, itemH: Int) {
        val margin = dp(MARGIN_DP)
        val minX = safe.left + margin
        val maxX = (safe.right - itemW - margin).coerceAtLeast(minX)
        val minY = safe.top + margin
        val maxY = (safe.bottom - itemH - margin).coerceAtLeast(minY)
        currentX = clamp(currentX, minX, maxX)
        currentY = clamp(currentY, minY, maxY)
    }

    private fun safeUpdateLayout() {
        if (!attached) return
        val v = view ?: return
        val p = params ?: return
        runCatching { windowManager.updateViewLayout(v, p) }
    }

    private fun defaultX(safe: Rect, itemW: Int): Int {
        val margin = dp(MARGIN_DP)
        return clamp(
            safe.left + (safe.width() - itemW) / 2,
            safe.left + margin,
            (safe.right - itemW - margin).coerceAtLeast(safe.left + margin),
        )
    }

    private fun defaultY(safe: Rect, itemH: Int): Int {
        val margin = dp(MARGIN_DP)
        val bottomOffset = dp(24)
        return clamp(
            safe.bottom - itemH - bottomOffset,
            safe.top + margin,
            (safe.bottom - itemH - margin).coerceAtLeast(safe.top + margin),
        )
    }

    private fun safeBounds(): Rect {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val metrics = windowManager.currentWindowMetrics
                val bounds = metrics.bounds
                val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                Rect(
                    bounds.left + insets.left,
                    bounds.top + insets.top,
                    bounds.right - insets.right,
                    bounds.bottom - insets.bottom,
                )
            }.getOrElse { legacySafeBounds() }
        } else {
            legacySafeBounds()
        }
    }

    private fun legacySafeBounds(): Rect {
        val dm = context.resources.displayMetrics
        val top = systemDimen("status_bar_height")
        val bottom = systemDimen("navigation_bar_height")
        return Rect(0, top, dm.widthPixels, (dm.heightPixels - bottom).coerceAtLeast(top + dp(120)))
    }

    private fun systemDimen(name: String): Int {
        val id = context.resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else 0
    }

    private fun estimateHeightPx(): Int {
        if (config.minimized) return dp(BALL_DP)
        return dp(118 + (config.maxLines.coerceIn(1, 4) - 1) * 24)
    }

    private fun clampWidthDp(widthDp: Int, safe: Rect): Int {
        val maxDp = min(MAX_WIDTH_DP.toFloat(), (safe.width() / density - 16f).coerceAtLeast(MIN_WIDTH_DP.toFloat())).roundToInt()
        return widthDp.coerceIn(MIN_WIDTH_DP, maxDp.coerceAtLeast(MIN_WIDTH_DP))
    }

    private fun registerDisplayListener() {
        if (displayRegistered) return
        runCatching {
            displayManager.registerDisplayListener(displayListener, handler)
            displayRegistered = true
        }
    }

    private fun unregisterDisplayListener() {
        if (!displayRegistered) return
        runCatching { displayManager.unregisterDisplayListener(displayListener) }
        displayRegistered = false
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()
    private fun clamp(value: Int, minValue: Int, maxValue: Int): Int = value.coerceIn(minValue, maxValue)

    companion object {
        const val MIN_WIDTH_DP = 240
        const val MAX_WIDTH_DP = 640
        const val BALL_DP = 58
        const val MARGIN_DP = 8
    }
}
