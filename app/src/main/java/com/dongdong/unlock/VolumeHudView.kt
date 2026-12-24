package com.dongdong.unlock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View

/**
 * 1.7.1 (006): the lock screen owns the window, so the system volume panel is drawn behind it and
 * the user gets no feedback when pressing the volume keys. This view is built with the overlay and
 * afterwards only ever changes alpha; the level is repainted in place, never re-laid out.
 */
class VolumeHudView(context: Context) : View(context) {
    private var level = 0

    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt() }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textSize = sp(13f)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val pill = RectF()
    private val bar = RectF()

    init {
        isFocusable = false
        isClickable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** 0..100; a repaint is enough, the view never changes size. */
    fun setLevel(percent: Int) {
        val next = percent.coerceIn(0, 100)
        if (next == level) return
        level = next
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val radius = height / 2f
        pill.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(pill, radius, radius, pillPaint)

        val left = dp(16f)
        val right = (width - dp(58f)).coerceAtLeast(left + dp(8f))
        val half = dp(4f)
        val centerY = height / 2f
        bar.set(left, centerY - half, right, centerY + half)
        val barRadius = half
        canvas.drawRoundRect(bar, barRadius, barRadius, trackPaint)
        if (level > 0) {
            bar.right = left + (right - left) * level / 100f
            canvas.drawRoundRect(bar, barRadius, barRadius, fillPaint)
        }

        val baseline = centerY - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText("$level%", width - dp(29f), baseline, textPaint)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private fun sp(value: Float): Float = value * resources.displayMetrics.scaledDensity
}