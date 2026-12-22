package com.lumina.captions.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import com.lumina.captions.domain.model.OverlayConfig
import com.lumina.captions.domain.model.OverlayTheme
import com.lumina.captions.domain.model.SubtitleDisplayMode
import com.lumina.captions.realtime.RealtimeStatus
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class OverlayRenderState(
    val status: RealtimeStatus = RealtimeStatus.IDLE,
    val source: String = "",
    val translation: String = "",
    val paused: Boolean = false,
    val warning: String? = null,
    val error: String? = null,
    val latencyMs: Long? = null,
    val amplitude: Float = 0f,
    val isSpeaking: Boolean = false,
)

interface OverlayViewCallbacks {
    fun onDragStart(rawX: Float, rawY: Float)
    fun onDragMove(rawX: Float, rawY: Float)
    fun onDragEnd()
    fun onResizeStart()
    fun onResizeMove(deltaX: Float)
    fun onResizeEnd()
    fun onBallTap()
    fun onControlMode()
    fun onControlPause()
    fun onControlLock()
    fun onControlMinimize()
}

/**
 * Cross-app floating subtitle capsule drawn with native Canvas for minimal overhead:
 * translucent gradient glass, specular highlight, luminous rim, rounded typography, compact
 * controls, drag / width-resize gestures and a morphing mini ball. No Compose lifecycle or
 * real-time blur is required; it degrades gracefully on any WindowManager overlay window.
 */
class SubtitleOverlayView(
    context: Context,
    private val callbacks: OverlayViewCallbacks,
) : View(context) {

    private enum class Control { MODE, PAUSE, LOCK, MINIMIZE }
    private enum class TouchMode { NONE, BALL, DRAG_PENDING, DRAG, RESIZE }

    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.scaledDensity
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    private var config = OverlayConfig()
    private var render = OverlayRenderState()
    private var reduceMotion = false
    private var powerSaver = false

    private val paddingH = dp(16f)
    private val paddingTop = dp(10f)
    private val paddingBottom = dp(13f)
    private val headerHeight = dp(30f)
    private val cornerRadius = dp(26f)
    private val ballSize = dp(58f)
    private val controlSize = dp(28f)
    private val controlGap = dp(3f)

    // StaticLayout handles centering itself; drawText paints must stay LEFT-aligned or lines
    // would be drawn centered around the layout origin and clipped on the left.
    private val primaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        textAlign = Paint.Align.LEFT
    }
    private val secondaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        textAlign = Paint.Align.LEFT
    }
    private val warningPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
        textSize = sp(11f)
    }
    private val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        textSize = sp(11f)
        textAlign = Paint.Align.LEFT
    }
    private val modePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        textSize = sp(11f)
        textAlign = Paint.Align.CENTER
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    private val rect = RectF()

    private var primaryLayout: StaticLayout? = null
    private var secondaryLayout: StaticLayout? = null
    private var warningText: String? = null
    private val controlRects = mutableMapOf<Control, RectF>()

    private var contentKey: String = ""
    private var contentProgress = 1f
    private var contentAnimator: ValueAnimator? = null
    private var phase = 0f
    private var frameScheduled = false
    private var pressedControl: Control? = null

    private var touchMode = TouchMode.NONE
    private var downRawX = 0f
    private var downRawY = 0f
    private var moved = false

    init {
        setWillNotDraw(false)
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun applyConfig(newConfig: OverlayConfig) {
        val modeChanged = config.minimized != newConfig.minimized
        config = newConfig
        if (modeChanged) {
            // Window size changes; controller updates LayoutParams and calls requestLayout.
            requestLayout()
            post { playMorphAnimation() }
        }
        refreshContent(animate = false)
        updateAnimationLoop()
        invalidate()
    }

    fun setRender(newRender: OverlayRenderState) {
        if (render == newRender) return
        render = newRender
        refreshContent(animate = isLaidOut && width > 0)
        updateAnimationLoop()
        contentDescription = buildAccessibilityText()
        invalidate()
    }

    fun setAnimationOptions(reduceMotion: Boolean, powerSaver: Boolean) {
        this.reduceMotion = reduceMotion
        this.powerSaver = powerSaver
        updateAnimationLoop()
        invalidate()
    }

    fun playMorphAnimation() {
        if (reduceMotion) return
        scaleX = 0.86f
        scaleY = 0.86f
        alpha = 0.4f
        animate().scaleX(1f).scaleY(1f).alpha(1f)
            .setDuration(240L)
            .setInterpolator(OvershootInterpolator(1.15f))
            .start()
    }

    override fun onDetachedFromWindow() {
        contentAnimator?.cancel()
        contentAnimator = null
        frameScheduled = false
        removeCallbacks(frameRunnable)
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (config.minimized) {
            val size = ballSize.roundToInt()
            setMeasuredDimension(size, size)
            return
        }
        val width = MeasureSpec.getSize(widthMeasureSpec).coerceAtLeast(dp(200f).roundToInt())
        refreshLayouts(width, animate = false)
        val secondaryH = secondaryLayout?.height ?: 0
        val primaryH = primaryLayout?.height ?: 0
        val gapBetween = if (secondaryH > 0 && primaryH > 0) dp(5f) else 0f
        val warningH = if (warningText != null) dp(18f) else 0f
        val total = paddingTop + headerHeight + dp(2f) + secondaryH + gapBetween + primaryH +
            warningH + paddingBottom
        setMeasuredDimension(width, total.roundToInt().coerceAtLeast(dp(64f).roundToInt()))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutControls(w)
        if (w != oldw && w > 0 && !config.minimized) {
            refreshLayouts(w, animate = false)
        }
    }

    private fun layoutControls(width: Int) {
        controlRects.clear()
        if (config.minimized) return
        val top = paddingTop + dp(1f)
        var right = width - paddingH
        val order = listOf(Control.MINIMIZE, Control.LOCK, Control.PAUSE, Control.MODE)
        for (control in order) {
            right -= controlSize
            controlRects[control] = RectF(right, top, right + controlSize, top + controlSize)
            right -= controlGap
        }
    }

    private fun resizeHandleRect(): RectF {
        val size = dp(36f)
        return RectF(width - size, height - size, width.toFloat(), height.toFloat())
    }

    private fun refreshContent(animate: Boolean) {
        if (config.minimized) {
            contentKey = contentKeyFor()
            return
        }
        if (width > 0) refreshLayouts(width, animate)
        else contentKey = contentKeyFor()
    }

    private fun contentKeyFor(): String =
        "${render.status}|${render.paused}|${render.error}|${render.source}|${render.translation}|" +
            "${config.mode}|${config.theme}|${render.warning}|${config.minimized}"

    private fun refreshLayouts(viewWidth: Int, animate: Boolean) {
        val available = (viewWidth - paddingH * 2f).roundToInt().coerceAtLeast(48)
        val display = resolveDisplay()
        val key = contentKeyFor()
        val changed = key != contentKey || primaryLayout == null
        contentKey = key

        val palette = palette()
        primaryPaint.textSize = sp(config.translationFontSp.coerceIn(15, 40).toFloat())
        primaryPaint.color = palette.primaryText
        primaryPaint.setShadowLayer(
            if (palette.darkSurface) dp(5f) else 0f,
            0f,
            dp(1.5f),
            if (palette.darkSurface) Color.argb(170, 0, 0, 0) else Color.TRANSPARENT,
        )
        secondaryPaint.textSize = sp(config.sourceFontSp.coerceIn(10, 28).toFloat())
        secondaryPaint.color = palette.secondaryText
        secondaryPaint.setShadowLayer(
            if (palette.darkSurface) dp(4f) else 0f,
            0f,
            dp(1.2f),
            if (palette.darkSurface) Color.argb(150, 0, 0, 0) else Color.TRANSPARENT,
        )
        warningPaint.color = palette.warning
        headerPaint.color = palette.secondaryText

        val maxLines = config.maxLines.coerceIn(1, 4)
        secondaryLayout = display.secondary?.takeIf { it.isNotBlank() }?.let { text ->
            buildLayout(text, secondaryPaint, available, 2)
        }
        primaryLayout = display.primary.takeIf { it.isNotBlank() }?.let { text ->
            buildLayout(text, primaryPaint, available, maxLines)
        }
        warningText = if (render.error == null && !render.paused) render.warning?.takeIf { it.isNotBlank() } else null

        if (changed && animate && !reduceMotion) {
            contentAnimator?.cancel()
            contentProgress = 0f
            contentAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = if (powerSaver) 120L else 190L
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    contentProgress = it.animatedValue as Float
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        contentProgress = 1f
                        invalidate()
                    }
                })
                start()
            }
        } else if (!animate || reduceMotion) {
            contentProgress = 1f
        }
    }

    private fun buildLayout(text: String, paint: TextPaint, width: Int, maxLines: Int): StaticLayout {
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setLineSpacing(0f, 0.98f)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .build()
    }

    private data class Display(val primary: String, val secondary: String?)

    private fun resolveDisplay(): Display {
        val src = render.source.trim()
        val tr = render.translation.trim()
        val errorText = render.error?.trim().orEmpty()
        return when {
            errorText.isNotEmpty() -> Display("字幕已停止", errorText)
            render.paused -> Display("已暂停", "点击播放按钮继续")
            src.isEmpty() && tr.isEmpty() -> {
                val primary = when (render.status) {
                    RealtimeStatus.STARTING -> "正在准备音频采集…"
                    RealtimeStatus.RUNNING -> "正在聆听音频…"
                    RealtimeStatus.STOPPING -> "正在结束…"
                    else -> "等待字幕"
                }
                Display(primary, null)
            }
            config.mode == SubtitleDisplayMode.SOURCE -> Display(src.ifBlank { tr }, null)
            config.mode == SubtitleDisplayMode.TRANSLATION -> {
                if (tr.isNotBlank()) Display(tr, null)
                else Display(src, "翻译中…")
            }
            else -> {
                if (tr.isNotBlank()) Display(tr, src.takeIf { it.isNotBlank() })
                else Display(src, "翻译中…")
            }
        }
    }

    private fun buildAccessibilityText(): String {
        val parts = buildList {
            add(when {
                render.paused -> "已暂停"
                render.status == RealtimeStatus.RUNNING -> "实时字幕运行中"
                else -> "字幕"
            })
            render.source.takeIf { it.isNotBlank() }?.let { add("原文：$it") }
            render.translation.takeIf { it.isNotBlank() }?.let { add("译文：$it") }
            render.warning?.takeIf { it.isNotBlank() }?.let { add("提示：$it") }
            render.error?.takeIf { it.isNotBlank() }?.let { add("错误：$it") }
        }
        return parts.joinToString("，")
    }

    private data class Palette(
        val top: Int,
        val bottom: Int,
        val backgroundAlpha: Float,
        val border: Int,
        val highlight: Int,
        val primaryText: Int,
        val secondaryText: Int,
        val accent: Int,
        val warning: Int,
        val controlBackground: Int,
        val controlPressed: Int,
        val controlIcon: Int,
        val darkSurface: Boolean,
    )

    private fun palette(): Palette {
        val accent = runCatching { Color.parseColor(config.accentHex) }.getOrDefault(Color.rgb(103, 232, 249))
        val baseAlpha = when (config.theme) {
            OverlayTheme.CLEAR -> 0.32f * config.opacity
            else -> config.opacity
        }.coerceIn(0.18f, 1f)
        // Android 12+ blocks touches through untrusted overlays when combined opacity > 0.8.
        val alpha = if (config.clickThrough) min(baseAlpha, 0.76f) else baseAlpha
        return when (config.theme) {
            OverlayTheme.DARK -> Palette(
                top = Color.rgb(13, 19, 43),
                bottom = Color.rgb(30, 20, 58),
                backgroundAlpha = alpha,
                border = Color.argb(88, 255, 255, 255),
                highlight = Color.argb(200, 255, 255, 255),
                primaryText = Color.WHITE,
                secondaryText = Color.rgb(213, 224, 255),
                accent = Color.rgb(125, 227, 244),
                warning = Color.rgb(253, 230, 138),
                controlBackground = Color.argb(32, 255, 255, 255),
                controlPressed = Color.argb(78, 125, 227, 244),
                controlIcon = Color.WHITE,
                darkSurface = true,
            )
            OverlayTheme.LIGHT -> Palette(
                top = Color.rgb(250, 252, 255),
                bottom = Color.rgb(224, 234, 255),
                backgroundAlpha = alpha,
                border = Color.argb(210, 255, 255, 255),
                highlight = Color.WHITE,
                primaryText = Color.rgb(12, 18, 32),
                secondaryText = Color.rgb(62, 76, 102),
                accent = Color.rgb(79, 70, 229),
                warning = Color.rgb(180, 83, 9),
                controlBackground = Color.argb(24, 15, 23, 42),
                controlPressed = Color.argb(52, 79, 70, 229),
                controlIcon = Color.rgb(30, 41, 59),
                darkSurface = false,
            )
            OverlayTheme.CLEAR -> Palette(
                top = Color.rgb(18, 24, 46),
                bottom = Color.rgb(24, 18, 48),
                backgroundAlpha = alpha,
                border = Color.argb(110, 255, 255, 255),
                highlight = Color.argb(215, 255, 255, 255),
                primaryText = Color.WHITE,
                secondaryText = Color.rgb(226, 232, 240),
                accent = Color.rgb(125, 211, 252),
                warning = Color.rgb(253, 224, 71),
                controlBackground = Color.argb(38, 255, 255, 255),
                controlPressed = Color.argb(82, 125, 211, 252),
                controlIcon = Color.WHITE,
                darkSurface = true,
            )
            OverlayTheme.CUSTOM -> Palette(
                top = Color.rgb(9, 12, 28),
                bottom = blend(Color.rgb(18, 14, 40), accent, 0.18f),
                backgroundAlpha = alpha,
                border = withAlpha(accent, 155),
                highlight = Color.argb(205, 255, 255, 255),
                primaryText = Color.WHITE,
                secondaryText = blend(Color.WHITE, accent, 0.25f),
                accent = accent,
                warning = Color.rgb(253, 230, 138),
                controlBackground = withAlpha(accent, 34),
                controlPressed = withAlpha(accent, 86),
                controlIcon = Color.WHITE,
                darkSurface = true,
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val palette = palette()
        if (config.minimized) {
            drawBall(canvas, palette)
            return
        }
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        path.reset()
        path.addRoundRect(0f, 0f, w, h, cornerRadius, cornerRadius, Path.Direction.CW)

        // 1. Translucent base gradient
        fillPaint.shader = LinearGradient(
            0f, 0f, w, h,
            withAlpha(palette.top, (palette.backgroundAlpha * 255).roundToInt()),
            withAlpha(palette.bottom, (palette.backgroundAlpha * 255).roundToInt()),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, fillPaint)

        // 2. Clipped specular highlights (top-left white bloom + bottom-right accent glow)
        canvas.save()
        canvas.clipPath(path)
        fillPaint.shader = RadialGradient(
            w * 0.18f, -h * 0.08f, maxOf(w, h) * 0.72f,
            intArrayOf(
                Color.argb(if (palette.darkSurface) 78 else 150, 255, 255, 255),
                Color.argb(if (palette.darkSurface) 18 else 42, 255, 255, 255),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        fillPaint.shader = RadialGradient(
            w * 0.88f, h * 1.08f, maxOf(w, h) * 0.62f,
            intArrayOf(withAlpha(palette.accent, if (palette.darkSurface) 86 else 48), Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        // Diagonal refraction streak
        val streak = Path().apply {
            moveTo(w * 0.62f, 0f)
            lineTo(w * 0.82f, 0f)
            lineTo(w * 0.58f, h)
            lineTo(w * 0.38f, h)
            close()
        }
        fillPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(Color.TRANSPARENT, Color.argb(if (palette.darkSurface) 18 else 46, 255, 255, 255), Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(streak, fillPaint)
        canvas.restore()

        // 3. Luminous rim
        strokePaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(palette.highlight, palette.border, withAlpha(palette.accent, 130)),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP,
        )
        strokePaint.strokeWidth = dp(1.15f)
        canvas.drawPath(path, strokePaint)
        strokePaint.shader = LinearGradient(
            0f, 0f, w, 0f,
            intArrayOf(Color.TRANSPARENT, Color.argb(170, 255, 255, 255), Color.TRANSPARENT),
            floatArrayOf(0f, 0.36f, 1f),
            Shader.TileMode.CLAMP,
        )
        strokePaint.strokeWidth = dp(1f)
        canvas.drawLine(paddingH * 1.25f, dp(1.4f), w - paddingH * 1.25f, dp(1.4f), strokePaint)
        strokePaint.shader = null

        drawHeader(canvas, w, palette)
        drawSubtitleContent(canvas, w, palette)
        if (!config.locked) drawResizeHandle(canvas, w, h, palette)
    }

    private fun drawHeader(canvas: Canvas, w: Float, palette: Palette) {
        val centerY = paddingTop + headerHeight / 2f
        // Drag handle: 2x3 dots
        val dotColor = withAlpha(palette.secondaryText, if (config.locked) 45 else 130)
        fillPaint.shader = null
        fillPaint.color = dotColor
        val dotR = dp(1.35f)
        val handleX = paddingH + dp(3f)
        val gapY = dp(4.2f)
        val gapX = dp(4.2f)
        for (row in -1..1) {
            for (col in 0..1) {
                canvas.drawCircle(handleX + col * gapX, centerY + row * gapY, dotR, fillPaint)
            }
        }

        // Status dot or animated equalizer + label
        val statusX = handleX + dp(15f)
        val statusColor = when {
            render.error != null -> Color.rgb(251, 113, 133)
            render.paused -> palette.warning
            render.status == RealtimeStatus.RUNNING -> palette.accent
            else -> palette.secondaryText
        }
        if (render.status == RealtimeStatus.RUNNING && !render.paused && render.error == null) {
            drawMiniEqualizer(canvas, statusX, centerY, statusColor)
        } else {
            fillPaint.color = statusColor
            canvas.drawCircle(statusX, centerY, dp(3.2f), fillPaint)
        }

        val statusLabel = buildString {
            append(
                when {
                    render.error != null -> "已停止"
                    render.paused -> "已暂停"
                    render.status == RealtimeStatus.STARTING -> "启动中"
                    render.status == RealtimeStatus.RUNNING -> "实时"
                    render.status == RealtimeStatus.STOPPING -> "结束中"
                    else -> "待机"
                }
            )
            val latency = render.latencyMs
            if (latency != null && render.status == RealtimeStatus.RUNNING && !render.paused) {
                append(" · ")
                append(String.format(java.util.Locale.US, "%.1fs", latency / 1000f))
            }
        }
        headerPaint.color = palette.secondaryText
        val labelStart = statusX + dp(10f)
        val modeRect = controlRects[Control.MODE]
        val maxLabelWidth = ((modeRect?.left ?: (w - paddingH)) - labelStart - dp(6f)).coerceAtLeast(0f)
        if (maxLabelWidth > dp(24f)) {
            val ellipsized = TextUtils.ellipsize(statusLabel, headerPaint, maxLabelWidth, TextUtils.TruncateAt.END)
            val fm = headerPaint.fontMetrics
            val baseline = centerY - (fm.ascent + fm.descent) / 2f
            canvas.drawText(ellipsized.toString(), labelStart, baseline, headerPaint)
        }

        // Controls
        for ((control, rect) in controlRects) {
            val pressed = pressedControl == control
            fillPaint.shader = null
            fillPaint.color = if (pressed) palette.controlPressed else palette.controlBackground
            canvas.drawCircle(rect.centerX(), rect.centerY(), controlSize / 2f, fillPaint)
            when (control) {
                Control.MODE -> {
                    modePaint.color = if (config.mode == SubtitleDisplayMode.BILINGUAL) palette.controlIcon else palette.accent
                    val label = when (config.mode) {
                        SubtitleDisplayMode.BILINGUAL -> "双"
                        SubtitleDisplayMode.SOURCE -> "原"
                        SubtitleDisplayMode.TRANSLATION -> "译"
                    }
                    val fm = modePaint.fontMetrics
                    canvas.drawText(label, rect.centerX(), rect.centerY() - (fm.ascent + fm.descent) / 2f, modePaint)
                }
                Control.PAUSE -> drawPausePlayIcon(canvas, rect.centerX(), rect.centerY(), palette.controlIcon)
                Control.LOCK -> drawLockIcon(canvas, rect.centerX(), rect.centerY(), if (config.locked) palette.accent else palette.controlIcon)
                Control.MINIMIZE -> drawMinimizeIcon(canvas, rect.centerX(), rect.centerY(), palette.controlIcon)
            }
        }
    }

    private fun drawMiniEqualizer(canvas: Canvas, cx: Float, cy: Float, color: Int) {
        fillPaint.shader = null
        fillPaint.color = color
        val barW = dp(2.2f)
        val gap = dp(2.4f)
        val base = if (render.isSpeaking) 1f else 0.45f
        val amp = render.amplitude.coerceIn(0f, 1f)
        for (i in -1..1) {
            val wave = if (reduceMotion) 0f else sin(phase * 2f * Math.PI.toFloat() + i * 1.3f)
            val h = dp(4f + 7f * (0.45f * base + 0.35f * abs(wave) * base + 0.45f * amp)).coerceAtMost(dp(13f))
            val left = cx + i * (barW + gap) - barW / 2f
            rect.set(left, cy - h / 2f, left + barW, cy + h / 2f)
            canvas.drawRoundRect(rect, barW / 2f, barW / 2f, fillPaint)
        }
    }

    private fun drawPausePlayIcon(canvas: Canvas, cx: Float, cy: Float, color: Int) {
        iconPaint.color = color
        if (render.paused) {
            val p = Path().apply {
                moveTo(cx - dp(4f), cy - dp(6f))
                lineTo(cx + dp(6f), cy)
                lineTo(cx - dp(4f), cy + dp(6f))
                close()
            }
            canvas.drawPath(p, iconPaint)
        } else {
            val barW = dp(3.4f)
            val barH = dp(12f)
            val gap = dp(3f)
            rect.set(cx - gap / 2f - barW, cy - barH / 2f, cx - gap / 2f, cy + barH / 2f)
            canvas.drawRoundRect(rect, dp(1.4f), dp(1.4f), iconPaint)
            rect.set(cx + gap / 2f, cy - barH / 2f, cx + gap / 2f + barW, cy + barH / 2f)
            canvas.drawRoundRect(rect, dp(1.4f), dp(1.4f), iconPaint)
        }
    }

    private fun drawLockIcon(canvas: Canvas, cx: Float, cy: Float, color: Int) {
        iconPaint.color = color
        val bodyW = dp(11f)
        val bodyH = dp(8.5f)
        val bodyTop = cy - dp(1f)
        rect.set(cx - bodyW / 2f, bodyTop, cx + bodyW / 2f, bodyTop + bodyH)
        canvas.drawRoundRect(rect, dp(2.2f), dp(2.2f), iconPaint)
        iconPaint.style = Paint.Style.STROKE
        iconPaint.strokeWidth = dp(1.7f)
        val shackle = RectF(cx - dp(3.8f), bodyTop - dp(5.8f), cx + dp(3.8f), bodyTop + dp(2.4f))
        if (config.locked) {
            canvas.drawArc(shackle, 180f, 180f, false, iconPaint)
            canvas.drawLine(shackle.left, shackle.centerY(), shackle.left, bodyTop, iconPaint)
            canvas.drawLine(shackle.right, shackle.centerY(), shackle.right, bodyTop, iconPaint)
        } else {
            canvas.drawArc(RectF(cx - dp(1.0f), bodyTop - dp(5.8f), cx + dp(6.6f), bodyTop + dp(2.4f)), 185f, 150f, false, iconPaint)
            canvas.drawLine(cx + dp(2.8f), bodyTop - dp(0.6f), cx + dp(2.8f), bodyTop, iconPaint)
        }
        iconPaint.style = Paint.Style.FILL
    }

    private fun drawMinimizeIcon(canvas: Canvas, cx: Float, cy: Float, color: Int) {
        iconPaint.color = color
        iconPaint.style = Paint.Style.STROKE
        iconPaint.strokeWidth = dp(2.1f)
        val p = Path().apply {
            moveTo(cx - dp(5f), cy - dp(1.5f))
            lineTo(cx, cy + dp(3.5f))
            lineTo(cx + dp(5f), cy - dp(1.5f))
        }
        canvas.drawPath(p, iconPaint)
        canvas.drawLine(cx - dp(5f), cy + dp(5.6f), cx + dp(5f), cy + dp(5.6f), iconPaint)
        iconPaint.style = Paint.Style.FILL
    }

    private fun drawSubtitleContent(canvas: Canvas, w: Float, palette: Palette) {
        var y = paddingTop + headerHeight + dp(2f)
        val alpha = (contentProgress.coerceIn(0f, 1f) * 255).roundToInt()
        val shift = (1f - contentProgress.coerceIn(0f, 1f)) * dp(4f)
        val secondary = secondaryLayout
        val primary = primaryLayout
        if (secondary != null) {
            secondaryPaint.alpha = alpha
            canvas.save()
            canvas.translate(paddingH, y + shift)
            secondary.draw(canvas)
            canvas.restore()
            secondaryPaint.alpha = 255
            y += secondary.height
            if (primary != null) y += dp(5f)
        }
        if (primary != null) {
            primaryPaint.alpha = alpha
            canvas.save()
            canvas.translate(paddingH, y + shift)
            primary.draw(canvas)
            canvas.restore()
            primaryPaint.alpha = 255
            y += primary.height
        }
        warningText?.let { warning ->
            val drawY = y + dp(5f)
            val maxWidth = w - paddingH * 2f - dp(8f)
            val ellipsized = TextUtils.ellipsize(warning, warningPaint, maxWidth, TextUtils.TruncateAt.END)
            val baseline = drawY + dp(12f)
            canvas.drawText(ellipsized.toString(), w / 2f, baseline, warningPaint)
        }
    }

    private fun drawResizeHandle(canvas: Canvas, w: Float, h: Float, palette: Palette) {
        strokePaint.shader = null
        strokePaint.color = withAlpha(palette.secondaryText, 105)
        strokePaint.strokeWidth = dp(1.5f)
        strokePaint.strokeCap = Paint.Cap.ROUND
        val x = w - dp(9f)
        val y = h - dp(9f)
        for (i in 0..2) {
            val offset = dp(4f + i * 4f)
            canvas.drawLine(x - offset, y, x, y - offset, strokePaint)
        }
        strokePaint.strokeCap = Paint.Cap.BUTT
    }

    private fun drawBall(canvas: Canvas, palette: Palette) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val radius = min(w, h) / 2f - dp(1.5f)
        fillPaint.shader = null
        fillPaint.color = withAlpha(palette.top, (palette.backgroundAlpha * 255).roundToInt())
        canvas.drawCircle(cx, cy, radius, fillPaint)
        // Gloss highlight clipped to the circle
        path.reset()
        path.addCircle(cx, cy, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(path)
        fillPaint.shader = RadialGradient(
            cx - radius * 0.35f, cy - radius * 0.45f, radius * 1.5f,
            intArrayOf(Color.argb(120, 255, 255, 255), Color.argb(28, 255, 255, 255), Color.TRANSPARENT),
            floatArrayOf(0f, 0.4f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, radius, fillPaint)
        fillPaint.shader = RadialGradient(
            cx + radius * 0.4f, cy + radius * 0.85f, radius * 1.1f,
            intArrayOf(withAlpha(palette.accent, 135), Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, radius, fillPaint)
        canvas.restore()
        strokePaint.shader = null
        strokePaint.color = palette.border
        strokePaint.strokeWidth = dp(1.2f)
        canvas.drawCircle(cx, cy, radius, strokePaint)
        strokePaint.color = Color.argb(150, 255, 255, 255)
        strokePaint.strokeWidth = dp(1f)
        rect.set(cx - radius + dp(5f), cy - radius + dp(5f), cx + radius - dp(5f), cy + radius - dp(5f))
        canvas.drawArc(rect, 205f, 80f, false, strokePaint)

        when {
            render.error != null -> {
                val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(251, 113, 133)
                    textSize = sp(20f)
                    textAlign = Paint.Align.CENTER
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                }
                val fm = paint.fontMetrics
                canvas.drawText("!", cx, cy - (fm.ascent + fm.descent) / 2f, paint)
            }
            render.paused -> drawPausePlayIcon(canvas, cx, cy, palette.controlIcon)
            else -> {
                // Animated waveform bars in the ball
                fillPaint.shader = null
                val barW = dp(3.2f)
                val gap = dp(3.6f)
                val speakingBoost = if (render.isSpeaking) 1f else 0.55f
                val amp = render.amplitude.coerceIn(0f, 1f)
                for (i in -2..2) {
                    val wave = if (reduceMotion) 0.25f else abs(sin(phase * 2f * Math.PI.toFloat() + i * 0.85f))
                    val normalized = (0.22f + 0.5f * wave * speakingBoost + 0.6f * amp).coerceIn(0.15f, 1f)
                    val barH = dp(5f + 19f * normalized)
                    val left = cx + i * (barW + gap) - barW / 2f
                    rect.set(left, cy - barH / 2f, left + barW, cy + barH / 2f)
                    fillPaint.color = if (i == 0) palette.accent else withAlpha(palette.primaryText, 225)
                    canvas.drawRoundRect(rect, barW / 2f, barW / 2f, fillPaint)
                }
            }
        }
    }

    private fun shouldAnimate(): Boolean =
        !reduceMotion && render.error == null && render.status == RealtimeStatus.RUNNING && !render.paused

    private val frameRunnable = object : Runnable {
        override fun run() {
            frameScheduled = false
            if (!shouldAnimate()) return
            phase = (phase + if (powerSaver) 0.035f else 0.055f) % 1f
            invalidate()
            scheduleFrame()
        }
    }

    private fun scheduleFrame() {
        if (frameScheduled || !shouldAnimate() || !isAttachedToWindow) return
        frameScheduled = true
        postDelayed(frameRunnable, if (powerSaver) 85L else 32L)
    }

    private fun updateAnimationLoop() {
        if (shouldAnimate()) {
            scheduleFrame()
        } else {
            frameScheduled = false
            removeCallbacks(frameRunnable)
            phase = 0f
        }
    }

    private fun controlAt(x: Float, y: Float): Control? {
        for ((control, rect) in controlRects) {
            val slop = dp(3f)
            if (x >= rect.left - slop && x <= rect.right + slop && y >= rect.top - slop && y <= rect.bottom + slop) {
                return control
            }
        }
        return null
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                moved = false
                pressedControl = null
                if (config.minimized) {
                    touchMode = TouchMode.BALL
                    return true
                }
                val hit = controlAt(event.x, event.y)
                if (hit != null) {
                    pressedControl = hit
                    touchMode = TouchMode.NONE
                    invalidate()
                    return true
                }
                if (!config.locked && resizeHandleRect().contains(event.x, event.y)) {
                    touchMode = TouchMode.RESIZE
                    callbacks.onResizeStart()
                    return true
                }
                touchMode = if (config.locked) TouchMode.NONE else TouchMode.DRAG_PENDING
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val distance = hypot(event.rawX - downRawX, event.rawY - downRawY)
                when (touchMode) {
                    TouchMode.BALL -> {
                        if (!moved && distance > touchSlop) {
                            moved = true
                            callbacks.onDragStart(downRawX, downRawY)
                        }
                        if (moved) callbacks.onDragMove(event.rawX, event.rawY)
                    }
                    TouchMode.DRAG_PENDING -> {
                        if (distance > touchSlop) {
                            moved = true
                            touchMode = TouchMode.DRAG
                            callbacks.onDragStart(downRawX, downRawY)
                            callbacks.onDragMove(event.rawX, event.rawY)
                        }
                    }
                    TouchMode.DRAG -> callbacks.onDragMove(event.rawX, event.rawY)
                    TouchMode.RESIZE -> callbacks.onResizeMove(event.rawX - downRawX)
                    TouchMode.NONE -> Unit
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val control = pressedControl
                when (touchMode) {
                    TouchMode.BALL -> {
                        if (!moved) {
                            performClick()
                            callbacks.onBallTap()
                        } else {
                            callbacks.onDragEnd()
                        }
                    }
                    TouchMode.DRAG -> callbacks.onDragEnd()
                    TouchMode.RESIZE -> callbacks.onResizeEnd()
                    else -> Unit
                }
                if (control != null && controlAt(event.x, event.y) == control) {
                    performClick()
                    when (control) {
                        Control.MODE -> callbacks.onControlMode()
                        Control.PAUSE -> callbacks.onControlPause()
                        Control.LOCK -> callbacks.onControlLock()
                        Control.MINIMIZE -> callbacks.onControlMinimize()
                    }
                }
                pressedControl = null
                touchMode = TouchMode.NONE
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                when (touchMode) {
                    TouchMode.DRAG -> callbacks.onDragEnd()
                    TouchMode.BALL -> if (moved) callbacks.onDragEnd()
                    TouchMode.RESIZE -> callbacks.onResizeEnd()
                    else -> Unit
                }
                pressedControl = null
                touchMode = TouchMode.NONE
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun dp(value: Float): Float = value * density
    private fun sp(value: Float): Float = value * scaledDensity

    companion object {
        fun withAlpha(color: Int, alpha: Int): Int = Color.argb(
            alpha.coerceIn(0, 255),
            Color.red(color),
            Color.green(color),
            Color.blue(color),
        )

        fun blend(base: Int, overlay: Int, fraction: Float): Int {
            val f = fraction.coerceIn(0f, 1f)
            return Color.rgb(
                (Color.red(base) * (1f - f) + Color.red(overlay) * f).roundToInt(),
                (Color.green(base) * (1f - f) + Color.green(overlay) * f).roundToInt(),
                (Color.blue(base) * (1f - f) + Color.blue(overlay) * f).roundToInt(),
            )
        }
    }
}
