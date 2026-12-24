package com.dongdong.unlock

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * 1.8.1 / ID-090: a soft card shadow drawn by hand.
 *
 * The settings cards used to combine a 1 dp stroke with `elevation`, so on a 3.5x phone screen the
 * rounded corners showed a hard grey line plus a soft halo. `Paint.setShadowLayer` does not work for
 * shapes on a hardware canvas, so the depth is built from a handful of concentric rounded rects
 * instead: each layer grows 0.6 dp, fades from 8% to 0, and shifts down 1 dp. The fill is drawn on
 * top, then a 1 dp inner highlight keeps the edge crisp without a border.
 *
 * 1.9.0 / ID-090 follow-up: a View's background is clipped to its own bounds, so the old layers that
 * grew *past* the bounds only survived in the corner cut-outs, which is what made the corners look
 * dirty. Everything is now drawn inside the bounds: the white card is inset by [insetDp] and the
 * shadow occupies that transparent ring (callers add the same inset to their padding). No
 * elevation/layer is used by the cards.
 */
internal class SoftCardDrawable(
    density: Float,
    surfaceColor: Int,
    shadowColor: Int,
    innerStrokeColor: Int,
    private val cornerRadiusDp: Float = UiSpec.RADIUS_CARD.toFloat(),
    private val layers: Int = 7,
    private val insetDp: Float = UiSpec.CARD_SHADOW_INSET.toFloat(),
) : Drawable() {

    private val density = density
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = shadowColor
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = surfaceColor
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = innerStrokeColor
    }
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val radius = cornerRadiusDp * density
        val spread = 0.6f * density
        val yOffset = 1f * density
        val edge = insetDp * density

        val left = bounds.left + edge
        val top = bounds.top + edge
        val right = bounds.right - edge
        val bottom = bounds.bottom - edge
        if (right <= left || bottom <= top) return

        // Outer (transparent) to inner (8%): overlapping alphas give a smooth falloff. Every layer is
        // clamped to the view bounds so nothing is clipped at the corners.
        for (layer in layers downTo 1) {
            val grow = spread * layer
            val fraction = if (layers > 1) 1f - (layer - 1).toFloat() / (layers - 1) else 1f
            shadowPaint.alpha = (0.08f * fraction * 255).toInt().coerceIn(0, 255)
            rect.set(
                (left - grow).coerceAtLeast(bounds.left.toFloat()),
                (top - grow + yOffset).coerceAtLeast(bounds.top.toFloat()),
                (right + grow).coerceAtMost(bounds.right.toFloat()),
                (bottom + grow + yOffset).coerceAtMost(bounds.bottom.toFloat()),
            )
            canvas.drawRoundRect(rect, radius + grow, radius + grow, shadowPaint)
        }

        rect.set(left, top, right, bottom)
        canvas.drawRoundRect(rect, radius, radius, fillPaint)

        val inset = 0.5f * density
        rect.set(left + inset, top + inset, right - inset, bottom - inset)
        canvas.drawRoundRect(rect, radius - inset, radius - inset, strokePaint)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit

    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}
