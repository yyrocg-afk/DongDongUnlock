package com.dongdong.unlock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/**
 * 1.9.7 (059): the white ring that spreads out when the bear taps the glass. It owns no animator —
 * the celebration drives [setProgress] so both rings share one clock and one cleanup path.
 */
internal class TapRippleView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
        color = 0xFFFFFFFF.toInt()
    }

    private var progress = 0f

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setProgress(value: Float) {
        progress = value.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val grown = Math.min(width, height) / 2f * (0.18f + 0.82f * progress)
        paint.alpha = ((1f - progress) * 210f).toInt().coerceIn(0, 255)
        canvas.drawCircle(width / 2f, height / 2f, grown, paint)
    }
}
