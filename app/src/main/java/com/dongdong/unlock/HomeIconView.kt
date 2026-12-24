package com.dongdong.unlock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.animation.ValueAnimator
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The centre glyph drawn on the lock screen.
 *
 * 1.7.0 (030) moved the house out of UnlockAccessibilityService so the settings page could draw
 * the same shape instead of a fake oval: a wrong outline or a heavier stroke was invisible until
 * the lock screen came up.
 *
 * 1.9.7 (057) replaces that house with the "knocked star" from the icon artwork: a five-point star
 * with two small sparkles and, at larger sizes, three motion arcs. The shape is built from polar
 * coordinates rather than traced from the JPG, so it stays crisp at every size and can be reduced
 * to a plain star plus two dots below 48 dp where the arcs would smear into noise.
 */
class HomeIconView(context: Context, color: Int = 0xFFFFFFFF.toInt()) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val starPath = Path()
    private val sparklePath = Path()
    private val housePath = Path()
    private var iconColor: Int = color

    /**
     * 1.9.7 (057 / Q=按建议): a single-colour star, because that is what existing installs have
     * been looking at. ORIGINAL and FOLLOW are one tap away in the appearance page.
     */
    private var colorMode: IconColorMode = IconColorMode.MONO
    private var iconShape: LockIconShape = LockIconShape.STAR

    // 1.8.8 (065): tapping the icon scales it down and back — never alpha, because alpha is
    // owned by the reveal timeline and ID-061 showed how easily that fights the wake animation.
    private var pressScale = 1f
    private var pressAnimator: ValueAnimator? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setColor(color: Int) {
        if (iconColor == color) return
        iconColor = color
        invalidate()
    }

    internal fun setColorMode(mode: IconColorMode) {
        if (colorMode == mode) return
        colorMode = mode
        invalidate()
    }

    /** Debug-only: switch between the 1.9.7 star and the 1.7 house until the artwork is signed off. */
    internal fun setIconShape(shape: LockIconShape) {
        if (iconShape == shape) return
        iconShape = shape
        invalidate()
    }

    /** 1.8.8 (065): a 120 ms dip, purely visual feedback for a counted tap. */
    fun playPress() {
        pressAnimator?.cancel()
        pressAnimator = ValueAnimator.ofFloat(0.94f, 1f).apply {
            duration = 120L
            addUpdateListener { animation ->
                pressScale = animation.animatedValue as Float
                invalidate()
            }
        }.also { it.start() }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val viewWidth = width.toFloat()
        val viewHeight = height.toFloat()
        if (pressScale != 1f) {
            canvas.save()
            canvas.scale(pressScale, pressScale, viewWidth / 2f, viewHeight / 2f)
        }
        val size = min(viewWidth, viewHeight)
        val centerX = viewWidth / 2f
        val centerY = viewHeight / 2f

        if (iconShape == LockIconShape.HOUSE) {
            drawHouse(canvas, viewWidth, viewHeight, centerX, centerY)
            if (pressScale != 1f) canvas.restore()
            return
        }

        // Same outer radius and stroke weight the house ring used, so an install that never opens
        // this page keeps the icon size it had.
        val outer = size * 0.445f
        val stroke = size * 0.052f
        // Opacity is carried on the icon colour (the reveal timeline fades the whole view), so the
        // fixed artwork inks borrow its alpha instead of painting over the fade.
        val alpha = Color.alpha(iconColor)
        val ink = alpha shl 24
        val fill = if (colorMode == IconColorMode.MONO) iconColor else STAR_FILL and 0x00FFFFFF or ink
        val outline = when (colorMode) {
            IconColorMode.ORIGINAL -> STAR_OUTLINE and 0x00FFFFFF or ink
            IconColorMode.FOLLOW -> iconColor
            IconColorMode.MONO -> iconColor
        }

        starPath.reset()
        buildStar(starPath, centerX, centerY, outer, outer * 0.42f, 5, -90f, 0f)
        paint.style = Paint.Style.FILL
        paint.color = fill
        canvas.drawPath(starPath, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = outline
        canvas.drawPath(starPath, paint)

        // Two sparkles sit up and to the right, inside the same 0.5 * size half-box.
        paint.style = Paint.Style.FILL
        paint.color = fill
        drawSparkle(canvas, centerX + outer * 0.62f, centerY - outer * 0.66f, outer * 0.16f)
        drawSparkle(canvas, centerX + outer * 0.92f, centerY - outer * 0.28f, outer * 0.10f)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke * 0.55f
        paint.color = outline
        drawSparkle(canvas, centerX + outer * 0.62f, centerY - outer * 0.66f, outer * 0.16f)
        drawSparkle(canvas, centerX + outer * 0.92f, centerY - outer * 0.28f, outer * 0.10f)

        // The three arcs are the first thing to disappear when the icon is small: at 48 dp they
        // merge into a grey smudge behind the sparkles.
        if (size >= dp(72f)) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = stroke * 0.55f
            paint.color = outline
            val arcs = RectF(
                centerX - outer * 0.98f,
                centerY - outer * 0.98f,
                centerX + outer * 0.98f,
                centerY + outer * 0.98f,
            )
            canvas.drawArc(arcs, -34f, 16f, false, paint)
            canvas.drawArc(arcs, -14f, 18f, false, paint)
            canvas.drawArc(arcs, 8f, 16f, false, paint)
        }
        if (pressScale != 1f) canvas.restore()
    }

    /** The 1.7 house, kept verbatim from the pre-1.9.7 drawing for the debug comparison. */
    private fun drawHouse(
        canvas: Canvas,
        viewWidth: Float,
        viewHeight: Float,
        centerX: Float,
        centerY: Float,
    ) {
        val size = min(viewWidth, viewHeight)
        paint.color = iconColor
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * 0.052f
        canvas.drawCircle(centerX, centerY, size * 0.445f, paint)

        paint.style = Paint.Style.FILL
        housePath.reset()
        housePath.fillType = Path.FillType.EVEN_ODD
        housePath.moveTo(centerX, viewHeight * 0.275f)
        housePath.lineTo(viewWidth * 0.235f, viewHeight * 0.485f)
        housePath.quadTo(
            viewWidth * 0.215f,
            viewHeight * 0.505f,
            viewWidth * 0.25f,
            viewHeight * 0.505f,
        )
        housePath.lineTo(viewWidth * 0.305f, viewHeight * 0.505f)
        housePath.lineTo(viewWidth * 0.305f, viewHeight * 0.735f)
        housePath.quadTo(
            viewWidth * 0.305f,
            viewHeight * 0.755f,
            viewWidth * 0.325f,
            viewHeight * 0.755f,
        )
        housePath.lineTo(viewWidth * 0.675f, viewHeight * 0.755f)
        housePath.quadTo(
            viewWidth * 0.695f,
            viewHeight * 0.755f,
            viewWidth * 0.695f,
            viewHeight * 0.735f,
        )
        housePath.lineTo(viewWidth * 0.695f, viewHeight * 0.505f)
        housePath.lineTo(viewWidth * 0.75f, viewHeight * 0.505f)
        housePath.quadTo(
            viewWidth * 0.785f,
            viewHeight * 0.505f,
            viewWidth * 0.765f,
            viewHeight * 0.485f,
        )
        housePath.close()
        housePath.addRect(
            viewWidth * 0.425f,
            viewHeight * 0.535f,
            viewWidth * 0.575f,
            viewHeight * 0.655f,
            Path.Direction.CW,
        )
        canvas.drawPath(housePath, paint)
    }

    private fun drawSparkle(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        sparklePath.reset()
        buildStar(sparklePath, cx, cy, radius, radius * 0.30f, 4, -90f, 0f)
        canvas.drawPath(sparklePath, paint)
    }

    /**
     * A star by polar coordinates: alternating outer / inner vertices. [points] is the number of
     * spikes, so 5 gives the classic star and 4 gives the diamond sparkle.
     */
    private fun buildStar(
        path: Path,
        cx: Float,
        cy: Float,
        outer: Float,
        inner: Float,
        points: Int,
        startDeg: Float,
        rotationDeg: Float,
    ) {
        val step = 360f / points
        for (index in 0 until points * 2) {
            val radius = if (index % 2 == 0) outer else inner
            val angle = Math.toRadians((startDeg + rotationDeg + index * step / 2f).toDouble())
            val x = cx + (radius * cos(angle)).toFloat()
            val y = cy + (radius * sin(angle)).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private companion object {
        /** The artwork's warm yellow; the outline stays dark unless the user follows the icon colour. */
        const val STAR_FILL = 0xFFF5C242.toInt()
        const val STAR_OUTLINE = 0xFF2B2B2B.toInt()
    }
}
