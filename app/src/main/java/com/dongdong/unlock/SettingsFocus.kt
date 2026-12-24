package com.dongdong.unlock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import java.util.WeakHashMap

/**
 * 1.7.4 (020): one focus look for the whole settings page.
 *
 * The ring is drawn as the view's foreground, so no background is replaced, no extra window or
 * layer is created and the lock overlay is never touched (HANDOFF §0.6: that layer may only change
 * alpha/transform/content after it has been built). Scale follows the ring, and 1.02 stays inside
 * the 18 dp card padding, so nothing grows past its container.
 */
internal object SettingsFocus {
    private const val FOCUS_SCALE = 1.02f

    private val attached = WeakHashMap<View, Boolean>()
    private val skipped = WeakHashMap<View, Boolean>()

    /** Switch rows handle focus on the row itself; the toggle inside must not take it twice. */
    fun skip(view: View) {
        skipped[view] = true
    }

    fun attachAll(root: View) {
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) attachAll(root.getChildAt(index))
        }
        if (!isTarget(root) || attached.containsKey(root)) return
        attach(root)
    }

    private fun isTarget(view: View): Boolean {
        // Hidden and disabled rows are attached too: a page built before it is first shown is GONE
        // at this point, and rows that turn interactive later must still get the ring.
        if (skipped.containsKey(view)) return false
        return view.isClickable ||
            view is android.widget.Switch ||
            view is android.widget.SeekBar ||
            view is android.widget.RadioButton
    }

    fun attach(view: View, insetDp: Float = 3f, radiusDp: Float = 13f) {
        attached[view] = true
        view.isFocusable = true
        // 1.8.0 / ID-067: rows must NOT be focusable in touch mode. When they were, the first
        // tap only moved focus (and drew the ring), so every control needed two taps. The pad
        // path asks for focus explicitly via requestFocusFromTouch() instead.
        // view.isFocusableInTouchMode = true
        val ring = FocusRingDrawable(view.context, insetDp, radiusDp)
        view.foreground = ring
        view.setOnFocusChangeListener { focusedView, hasFocus ->
            ring.focused = hasFocus
            focusedView.animate()
                .scaleX(if (hasFocus) FOCUS_SCALE else 1f)
                .scaleY(if (hasFocus) FOCUS_SCALE else 1f)
                .setDuration(if (hasFocus) 110L else 160L)
                .start()
        }
    }

    private class FocusRingDrawable(
        context: Context,
        private val insetDp: Float,
        private val radiusDp: Float,
    ) : Drawable() {
        private val density = context.resources.displayMetrics.density
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f * density
            color = Color.parseColor(Tokens.FOCUS_GLOW)
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * density
            color = Color.parseColor(Tokens.PRIMARY)
        }

        var focused = false
            set(value) {
                field = value
                invalidateSelf()
            }

        override fun draw(canvas: Canvas) {
            if (!focused) return
            val inset = insetDp * density
            val radius = radiusDp * density
            val rect = RectF(
                bounds.left + inset,
                bounds.top + inset,
                bounds.right - inset,
                bounds.bottom - inset,
            )
            canvas.drawRoundRect(rect, radius, radius, glowPaint)
            canvas.drawRoundRect(rect, radius, radius, strokePaint)
        }

        override fun setAlpha(alpha: Int) = Unit

        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit

        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
