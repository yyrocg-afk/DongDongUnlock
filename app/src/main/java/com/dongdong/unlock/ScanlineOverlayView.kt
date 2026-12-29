package com.dongdong.unlock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.math.roundToInt

internal class ScanlineOverlayView(context: Context) : View(context) {
    private val linePaint = Paint().apply {
        color = 0x22FFFFFF
        strokeWidth = 1f
    }

    init {
        isFocusable = false
        isClickable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val step = dp(3).coerceAtLeast(2)
        var y = 0f
        while (y < height) {
            canvas.drawLine(0f, y, width.toFloat(), y, linePaint)
            y += step
        }
    }
}
