package com.dongdong.unlock

import android.graphics.Bitmap
import android.widget.ImageView

/**
 * Two cross faded image layers for one bottom corner prop. Boxes and cartridges change
 * with the game, so they use the same alpha-only timeline as the cover; when a game has
 * no art for that corner the previous one fades out instead of disappearing.
 */
internal class CornerArt(val views: Array<ImageView>) {
    var activeIndex = 0

    fun reset() {
        views.forEach { view ->
            view.animate().cancel()
            view.setImageDrawable(null)
            view.alpha = 0f
        }
        activeIndex = 0
    }

    fun show(bitmap: Bitmap?, firstClip: Boolean, fadeMs: Int) {
        if (bitmap == null) {
            if (firstClip) {
                reset()
            } else {
                views.forEach { view ->
                    if (view.alpha > 0f) {
                        view.animate().alpha(0f).setDuration(fadeMs.toLong()).start()
                    }
                }
            }
            return
        }
        if (firstClip) {
            views.forEach { view ->
                view.animate().cancel()
                view.setImageDrawable(null)
                view.alpha = 0f
            }
            val current = views[activeIndex]
            current.setImageBitmap(bitmap)
            current.alpha = 1f
            return
        }
        val nextIndex = 1 - activeIndex
        val next = views[nextIndex]
        val current = views[activeIndex]
        next.animate().cancel()
        next.setImageBitmap(bitmap)
        next.alpha = 0f
        next.animate().alpha(1f).setDuration(fadeMs.toLong()).start()
        current.animate().cancel()
        current.animate().alpha(0f).setDuration(fadeMs.toLong()).start()
        activeIndex = nextIndex
    }
}
