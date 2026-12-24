package com.dongdong.unlock

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.Gravity
import android.view.View

/**
 * 1.7.1 (046): the media logo slot, painted against the corner it was seated in.
 *
 * The slot has always been a fixed 268x88 dp box so a logo swap never relayouts the overlay
 * (a mid-rotation relayout is a white-frame risk, HANDOFF §0.6). The box used to be an
 * [android.widget.ImageView] with a hard-coded FIT_END, which is correct in the right corner and
 * pushes the artwork ~240 dp towards the middle in the left corner — the asymmetry the user
 * reported. This view keeps the fixed box and draws the bitmap against the nine-grid anchor the
 * corner implies, so left and right corners mirror each other; swapping the artwork only calls
 * [invalidate], never requestLayout.
 */
internal class CornerArtView(context: Context) : View(context) {

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private var artwork: Bitmap? = null

    /** 1.6.x behaviour was right-aligned; a slot starts there until the corner is assigned. */
    private var alignment: Int = Gravity.TOP or Gravity.END

    fun setArtwork(value: Bitmap?) {
        artwork = value
        invalidate()
    }

    /** Called while the overlay is being assembled, never while it is on screen. */
    fun setCornerAlignment(gravity: Int) {
        if (alignment == gravity) return
        alignment = gravity
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val bitmap = artwork ?: return
        val usableWidth = width - paddingLeft - paddingRight
        val usableHeight = height - paddingTop - paddingBottom
        if (usableWidth <= 0 || usableHeight <= 0 || bitmap.width <= 0 || bitmap.height <= 0) return
        // Same content fit as FIT_CENTER / FIT_END: shrink to fit, never upscale past the slot.
        val scale = minOf(
            usableWidth.toFloat() / bitmap.width,
            usableHeight.toFloat() / bitmap.height,
        )
        val drawWidth = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val drawHeight = (bitmap.height * scale).toInt().coerceAtLeast(1)
        val left = when (alignment and Gravity.HORIZONTAL_GRAVITY_MASK) {
            Gravity.LEFT, Gravity.START -> paddingLeft
            Gravity.RIGHT, Gravity.END -> paddingLeft + usableWidth - drawWidth
            else -> paddingLeft + (usableWidth - drawWidth) / 2
        }
        val top = when (alignment and Gravity.VERTICAL_GRAVITY_MASK) {
            Gravity.TOP -> paddingTop
            Gravity.BOTTOM -> paddingTop + usableHeight - drawHeight
            else -> paddingTop + (usableHeight - drawHeight) / 2
        }
        canvas.drawBitmap(
            bitmap,
            Rect(0, 0, bitmap.width, bitmap.height),
            Rect(left, top, left + drawWidth, top + drawHeight),
            paint,
        )
    }
}
