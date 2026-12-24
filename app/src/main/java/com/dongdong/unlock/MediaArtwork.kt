package com.dongdong.unlock

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter

/**
 * Load-time artwork helpers for the media screensaver.
 *
 * Shadows are baked into the bitmap on the decode worker instead of being drawn by the view
 * layer: the media layer only ever changes alpha, and a per-frame [android.graphics.Paint.setShadowLayer]
 * on a scaled ImageView is both slow and easy to clip at the view bounds.
 */
internal object MediaArtwork {
    /**
     * Returns a new bitmap with a soft drop shadow behind [source].
     *
     * The alpha channel is copied into a mask, scaled down and back up to approximate a
     * gaussian blur, then composited behind the source. Down/up scaling is used instead of
     * RenderScript because the app still supports API 26 and RenderScript is deprecated.
     */
    fun withDropShadow(source: Bitmap, radiusPx: Int, dyPx: Int, shadowAlpha: Int): Bitmap {
        if (radiusPx <= 0 || shadowAlpha <= 0) return source
        val pad = radiusPx + kotlin.math.abs(dyPx)
        val out = Bitmap.createBitmap(
            source.width + pad * 2,
            source.height + pad * 2,
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(out)
        val mask = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val maskCanvas = Canvas(mask)
        val silhouette = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN)
        }
        maskCanvas.drawBitmap(source, 0f, 0f, silhouette)
        val divisor = (radiusPx / 2).coerceAtLeast(2)
        val small = Bitmap.createScaledBitmap(
            mask,
            (mask.width / divisor).coerceAtLeast(1),
            (mask.height / divisor).coerceAtLeast(1),
            true,
        )
        val blurred = Bitmap.createScaledBitmap(small, mask.width, mask.height, true)
        val shadowPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = shadowAlpha }
        canvas.drawBitmap(blurred, pad.toFloat(), (pad + dyPx).toFloat(), shadowPaint)
        canvas.drawBitmap(source, pad.toFloat(), pad.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
        if (blurred !== mask) blurred.recycle()
        if (small !== mask) small.recycle()
        mask.recycle()
        return out
    }
}
