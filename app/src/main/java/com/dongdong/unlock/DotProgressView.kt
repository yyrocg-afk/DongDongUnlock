package com.dongdong.unlock

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * 1.8.8 (066 / 065 / 074②): the three unlock dots, drawn instead of being a TextView.
 *
 * A TextView had to [android.widget.TextView.setText] on every change, which requests a layout
 * pass on the lock screen overlay — exactly the kind of View-tree churn HANDOFF §0.6 forbids
 * while the panel is lit. This view only calls [invalidate] and paints three shapes, so the
 * swipe progress can follow the finger at display rate.
 *
 * [Shape] is pluggable on purpose: the easter-egg direction (ID-074 ②) only swaps the glyph, the
 * geometry and the stepping logic stay identical.
 */
internal class DotProgressView(context: Context) : View(context) {

    enum class Shape { CIRCLE, STAR, TRIANGLE, SQUARE }

    /** 1.9.7 (059): everything [setAppearance] takes, so the egg can put it back unchanged. */
    data class Appearance(
        val shape: Shape,
        val color: Int,
        val filledIsDone: Boolean,
        val scale: Float,
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val starPath = Path()
    private val trianglePath = Path()
    private val playPath = Path()
    private val starBounds = RectF()

    private val diameter = dp(13f)
    private val gap = dp(12f)
    private val strokeWidth = dp(2f)

    private var litCount = 0
    private var partial = 0f
    private var shape = Shape.CIRCLE
    private var filledIsDone = true
    private var dotColor = 0xFFFFFFFF.toInt()
    private var iconScale = 1f
    private var launchMode = false
    private var launchAccent = UiPalette.GAME_LAUNCH_ACCENT
    private var pulseIndex = -1
    private var pulseProgress = 0f
    private var pulseAnimator: ValueAnimator? = null

    /** Which glyph means "done"; true for the default 空心变实心 direction. */
    fun setAppearance(shape: Shape, color: Int, filledIsDone: Boolean, scale: Float) {
        if (this.shape == shape && dotColor == color && this.filledIsDone == filledIsDone &&
            iconScale == scale
        ) {
            return
        }
        this.shape = shape
        dotColor = color
        this.filledIsDone = filledIsDone
        iconScale = scale.coerceIn(0.6f, 1.6f)
        paint.color = color
        requestLayout()
        invalidate()
    }

    /** 1.9.7 (059): the easter egg swaps the glyph and must hand the user's choice back. */
    fun currentAppearance(): Appearance = Appearance(shape, dotColor, filledIsDone, iconScale)

    fun restoreAppearance(appearance: Appearance) {
        setAppearance(appearance.shape, appearance.color, appearance.filledIsDone, appearance.scale)
    }

    /** [lit] dots are complete; [fraction] is the fill of the next one (0…1). */
    fun setProgress(lit: Int, fraction: Float) {
        val clampedLit = lit.coerceIn(0, 3)
        val clampedFraction = fraction.coerceIn(0f, 1f)
        if (clampedLit == litCount && clampedFraction == partial) return
        litCount = clampedLit
        partial = clampedFraction
        contentDescription = context.getString(R.string.dot_progress_description, clampedLit)
        invalidate()
    }

    /**
     * ID-019: 仅绘制态切换，不 requestLayout；launchMode 下第 3 位改画暖色右向 ▶，
     * 第 1/2 位与用户外观设置保持不变。
     */
    fun setLaunchMode(active: Boolean, accentColor: Int = UiPalette.GAME_LAUNCH_ACCENT) {
        if (launchMode == active && launchAccent == accentColor) return
        launchMode = active
        launchAccent = accentColor
        if (!active && pulseIndex == 2) cancelPulse()
        invalidate()
    }

    /** ID-019: 当前点单次脉冲（约 200ms：放大回落 + 一圈渐隐外环）；只 invalidate。 */
    fun pulseDot(index: Int) {
        pulseAnimator?.cancel()
        pulseAnimator = null
        pulseIndex = index.coerceIn(0, 2)
        pulseProgress = 0f
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = PULSE_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { animation ->
                if (pulseAnimator !== animation) return@addUpdateListener
                pulseProgress = animation.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (pulseAnimator !== animation) return
                    pulseAnimator = null
                    pulseIndex = -1
                    pulseProgress = 0f
                    invalidate()
                }
            })
        }
        pulseAnimator = animator
        animator.start()
        invalidate()
    }

    fun cancelPulse() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        if (pulseIndex == -1 && pulseProgress == 0f) return
        pulseIndex = -1
        pulseProgress = 0f
        invalidate()
    }

    /** 建树期给 startHint 定位用：与 onMeasure 同口径的预留高度（含脉冲框）。 */
    fun reservedHeightPx(): Int = Math.ceil(
        (diameter * iconScale + strokeWidth * iconScale + pulsePad() * iconScale * 2f).toDouble(),
    ).toInt()

    override fun onDetachedFromWindow() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        pulseIndex = -1
        pulseProgress = 0f
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = diameter * iconScale
        val spacing = gap * iconScale
        // 1.9.0 r2 (ID-105): an outlined dot is drawn from its centre out to radius + stroke/2, so
        // the stroke has to be part of the measured box. Without it the outermost ring was clipped
        // by a pixel or two on both sides and the three dots read as squashed.
        val stroke = strokeWidth * iconScale
        val pad = pulsePad() * iconScale
        val width = size * 3 + spacing * 2 + stroke + pad * 2
        val height = size + stroke + pad * 2
        setMeasuredDimension(
            resolveSize(Math.ceil(width.toDouble()).toInt() + paddingLeft + paddingRight, widthMeasureSpec),
            resolveSize(Math.ceil(height.toDouble()).toInt() + paddingTop + paddingBottom, heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        val size = diameter * iconScale
        val spacing = gap * iconScale
        val stroke = strokeWidth * iconScale
        val pad = pulsePad() * iconScale
        val cy = paddingTop + (height - paddingTop - paddingBottom) / 2f
        // Same reason as onMeasure: the first dot's ring extends stroke/2 to the left of its centre.
        val startX = paddingLeft + stroke / 2f + pad + size / 2f
        val baseRadius = size / 2f
        paint.color = dotColor

        for (index in 0 until 3) {
            val cx = startX + index * (size + spacing)
            if (index == pulseIndex && pulseProgress > 0f) {
                val t = pulseProgress.coerceIn(0f, 1f)
                val ringColor = if (launchMode) launchAccent else dotColor
                paint.color = ringColor
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = stroke * RING_STROKE_RATIO
                paint.alpha = ((1f - t) * 210f).toInt().coerceIn(0, 255)
                canvas.drawCircle(cx, cy, baseRadius * (1.08f + 0.22f * t), paint)
            }
            val done = index < litCount
            val inProgress = index == litCount && partial > 0f
            val launchPlay = index == 2 && launchMode
            val fill = when {
                launchPlay -> done || inProgress
                done -> filledIsDone
                inProgress -> filledIsDone
                else -> !filledIsDone
            }
            var scale = if (inProgress) 0.72f + 0.28f * partial else 1f
            if (index == pulseIndex) {
                val t = pulseProgress.coerceIn(0f, 1f)
                scale *= 1f + 0.25f * kotlin.math.sin(Math.PI * t).toFloat()
            }
            val radius = baseRadius * scale
            paint.color = if (launchPlay) launchAccent else dotColor
            paint.style = if (fill) Paint.Style.FILL else Paint.Style.STROKE
            paint.strokeWidth = stroke
            paint.alpha = if (inProgress) (90 + 165 * partial).toInt() else 255
            val bounds = starBounds.apply {
                set(cx - radius, cy - radius, cx + radius, cy + radius)
            }
            if (launchPlay) {
                buildPlayTriangle(bounds)
                canvas.drawPath(playPath, paint)
            } else {
                when (shape) {
                    Shape.CIRCLE -> canvas.drawCircle(cx, cy, radius, paint)
                    Shape.STAR -> {
                        buildStar(bounds)
                        canvas.drawPath(starPath, paint)
                    }
                    Shape.TRIANGLE -> {
                        buildTriangle(bounds)
                        canvas.drawPath(trianglePath, paint)
                    }
                    Shape.SQUARE -> canvas.drawRect(bounds, paint)
                }
            }
        }
        paint.alpha = 255
    }

    /** 右向实心/描边 ▶（ID-019 第三位启动图标）。 */
    private fun buildPlayTriangle(bounds: RectF) {
        playPath.reset()
        val width = bounds.width()
        playPath.moveTo(bounds.left + width * 0.12f, bounds.top)
        playPath.lineTo(bounds.right, bounds.centerY())
        playPath.lineTo(bounds.left + width * 0.12f, bounds.bottom)
        playPath.close()
    }

    /** 脉冲外环与放大所需的外扩量（单边，未乘 iconScale）；onMeasure/onDraw 共用。 */
    private fun pulsePad(): Float = (
        diameter * 0.5f * (MAX_PULSE_SCALE - 1f) -
            strokeWidth * (0.5f - RING_STROKE_RATIO * 0.5f)
        ).coerceAtLeast(0f)

    /** Five-point star, cached per bounds so onDraw does not allocate on every frame. */
    private fun buildStar(bounds: RectF) {
        starPath.reset()
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val outer = bounds.width() / 2f
        val inner = outer * 0.46f
        for (i in 0 until 10) {
            val radius = if (i % 2 == 0) outer else inner
            val angle = Math.toRadians(-90.0 + i * 36.0)
            val x = cx + (radius * Math.cos(angle)).toFloat()
            val y = cy + (radius * Math.sin(angle)).toFloat()
            if (i == 0) starPath.moveTo(x, y) else starPath.lineTo(x, y)
        }
        starPath.close()
    }

    /** Upward equilateral triangle, cached per bounds like the star. */
    private fun buildTriangle(bounds: RectF) {
        trianglePath.reset()
        trianglePath.moveTo(bounds.centerX(), bounds.top)
        trianglePath.lineTo(bounds.right, bounds.bottom)
        trianglePath.lineTo(bounds.left, bounds.bottom)
        trianglePath.close()
    }

    private fun dp(value: Float): Float =
        value * resources.displayMetrics.density

    private companion object {
        const val PULSE_DURATION_MS = 200L
        const val MAX_PULSE_SCALE = 1.30f
        const val RING_STROKE_RATIO = 0.6f
    }
}
