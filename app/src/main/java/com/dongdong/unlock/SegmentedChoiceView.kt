package com.dongdong.unlock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 1.8.1 / ID-093: one-row segmented choice control.
 *
 * Three settings used to be vertical/horizontal `RadioGroup`s: the vertical theme radios wasted
 * ~96 dp and left two thirds of the card empty. This control puts every option in one pill, evenly
 * weighted, with the selected option on a white chip. It is hand-drawn because the project has no
 * Material dependency, and it caps itself at 360 dp so the KPA does not show three giant buttons.
 *
 * `select()` never invokes `onPick`: refresh paths (`onCustomRefresh`, recreate) must be able to
 * reflect the stored value without writing it back.
 */
internal class SegmentedChoiceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    private var onPick: ((Int) -> Unit)? = null
    private var selectedId: Int = Int.MIN_VALUE
    private var sizeChecked = false

    init {
        orientation = HORIZONTAL
        setPadding(dp(3), dp(3), dp(3), dp(3))
        background = GradientDrawable().apply {
            cornerRadius = dp(25).toFloat()
            setColor(Color.parseColor(Tokens.CHIP))
        }
    }

    fun setOptions(options: List<Pair<Int, String>>, selectedId: Int, onPick: (Int) -> Unit) {
        removeAllViews()
        this.onPick = onPick
        this.selectedId = selectedId
        options.forEachIndexed { index, (id, label) ->
            val segment = TextView(context).apply {
                text = label
                textSize = 13f
                gravity = Gravity.CENTER
                // 1.9.3 (ID-111 task 2): English labels are wider than the Chinese ones ("Follow
                // system" vs "跟随系统"), and at two or three columns a single line ellipsized them
                // to "Follow …". Two lines keep the whole label while the pill stays one row tall.
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                minHeight = dp(44)
                includeFontPadding = false
                setLineSpacing(0f, 1.05f)
                setPadding(dp(4), dp(2), dp(4), dp(2))
                isClickable = true
                tag = id
                setOnClickListener {
                    if (id != this@SegmentedChoiceView.selectedId) {
                        this@SegmentedChoiceView.selectedId = id
                        paintSelection()
                        this@SegmentedChoiceView.onPick?.invoke(id)
                    }
                }
            }
            // 1.8.1 / ID-093: the default 13 dp ring does not match the 22 dp pill; attach here
            // with the control's own radius. attachAll() later sees it already attached and skips.
            SettingsFocus.attach(segment, insetDp = 2f, radiusDp = 22f)
            addView(
                segment,
                LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (index > 0) leftMargin = dp(2)
                },
            )
        }
        paintSelection()
    }

    fun select(id: Int) {
        if (selectedId == id) return
        selectedId = id
        paintSelection()
    }

    /**
     * 1.9.4 (ID-112 follow-up): the width this strip needs to keep every label on one line at
     * 13 sp. The page builder compares it with one column and gives the card two columns when three
     * segments would break ("Follow system" on an English three column page).
     */
    fun requiredWidthPx(): Int {
        if (childCount < 3) return 0
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.textSize = 13f * resources.displayMetrics.scaledDensity
        var widest = 0f
        for (i in 0 until childCount) {
            val segment = getChildAt(i) as? TextView ?: continue
            widest = maxOf(widest, paint.measureText(segment.text.toString()))
        }
        if (widest <= 0f) return 0
        val perSegment = widest + dp(8) + dp(2)
        return (perSegment * childCount).toInt() + paddingLeft + paddingRight
    }

    /**
     * 1.9.4 (ID-112 T4): with three segments the card splits its width three ways, and 13 sp CJK
     * labels no longer fit — "跟随系统" needs about 104 px on the KPA while each segment gets 86.
     * The text was then clipped by the segment (the white chip looked narrower than the label).
     * When the widest label plus a 12 px breathing inset cannot fit, the whole control drops to
     * 12 sp so every segment keeps its full text; two-option rows are left alone.
     */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (sizeChecked || childCount < 3 || w <= 0) return
        sizeChecked = true
        val perSegment = (w - paddingLeft - paddingRight - dp(2) * (childCount - 1)) / childCount
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.textSize = 13f * resources.displayMetrics.scaledDensity
        var widest = 0f
        for (i in 0 until childCount) {
            val segment = getChildAt(i) as? TextView ?: continue
            widest = maxOf(widest, paint.measureText(segment.text.toString()))
        }
        if (widest > 0f && perSegment < widest + dp(8)) {
            for (i in 0 until childCount) {
                val segment = getChildAt(i) as? TextView ?: continue
                segment.textSize = 12f
                // The chip is drawn inside the segment minus the 2 dp focus inset, so the segment
                // padding has to stay at or below that: 4 dp each side would push the label past
                // the capsule (1.9.4, measured: 84 px of text inside a 78 px chip).
                segment.setPadding(dp(2), dp(2), dp(2), dp(2))
            }
        }
    }

    // 1.9.2 (ID-111): the 360 dp cap used to stop the three segments from stretching, which left
    // them clinging to the left edge of a wide card. The control now fills whatever width the card
    // gives it, exactly like the sliders next to it.

    private fun paintSelection() {
        for (index in 0 until childCount) {
            val segment = getChildAt(index) as TextView
            val selected = segment.tag == selectedId
            // 1.8.1: a fixed 18 dp radius on a 44 dp chip made the two sides look unequal inside
            // the 25 dp pill. The chip is now a true capsule (radius = half its own height), so its
            // arcs stay concentric with the pill's and both ends read as the same curve.
            segment.background = if (selected) {
                CapsuleDrawable(
                    fillColor = Color.parseColor(Tokens.SURFACE),
                    strokeColor = Color.parseColor(Tokens.CARD_INNER_STROKE),
                    strokeWidth = dp(1).toFloat(),
                )
            } else {
                null
            }
            segment.setTextColor(Color.parseColor(if (selected) Tokens.TEXT else Tokens.MUTED))
            segment.setTypeface(
                segment.typeface,
                if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL,
            )
        }
    }

    /**
     * Round rect whose radius follows the bounds, which is what makes the chip read as one capsule
     * instead of a rectangle with unequal corners.
     */
    private class CapsuleDrawable(
        private val fillColor: Int,
        private val strokeColor: Int,
        private val strokeWidth: Float,
    ) : Drawable() {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.strokeWidth = this@CapsuleDrawable.strokeWidth
        }
        private val rect = RectF()

        override fun draw(canvas: Canvas) {
            val inset = strokeWidth / 2f
            rect.set(
                bounds.left + inset,
                bounds.top + inset,
                bounds.right - inset,
                bounds.bottom - inset,
            )
            val radius = rect.height() / 2f
            fillPaint.color = fillColor
            canvas.drawRoundRect(rect, radius, radius, fillPaint)
            strokePaint.color = strokeColor
            canvas.drawRoundRect(rect, radius, radius, strokePaint)
        }

        override fun setAlpha(alpha: Int) = Unit

        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit

        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
