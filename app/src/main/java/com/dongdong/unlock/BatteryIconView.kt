package com.dongdong.unlock

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.min
import kotlin.math.roundToInt

// 纯代码构造（无 XML 布局），不需要 tools 约定的一参构造；拆分后从内部类变顶层类触发 ViewConstructor 误报。
@SuppressLint("ViewConstructor")
internal class BatteryIconView(context: Context, private val iconColor: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()
    private val boltPath = Path()
    private var batteryLevel = 0
    private var isCharging = false
    private var isFull = false
    private var chargingAnimationEnabled = true
    private var chargePulse = 1f
    private var chargingAnimator: ValueAnimator? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setBatteryLevel(level: Int) {
        batteryLevel = level.coerceIn(0, 100)
        invalidate()
    }

    fun setCharging(charging: Boolean) {
        if (isCharging != charging) {
            isCharging = charging
            invalidate()
        }
        updateChargingAnimation()
    }

    fun setFull(full: Boolean) {
        if (isFull != full) {
            isFull = full
            invalidate()
        }
    }

    fun setChargingAnimationEnabled(enabled: Boolean) {
        if (chargingAnimationEnabled == enabled) return
        chargingAnimationEnabled = enabled
        updateChargingAnimation()
    }

    private fun updateChargingAnimation() {
        if (isCharging && chargingAnimationEnabled && isAttachedToWindow) {
            startChargingAnimation()
        } else {
            stopChargingAnimation()
        }
    }

    private fun startChargingAnimation() {
        if (chargingAnimator?.isRunning == true) return
        chargingAnimator = ValueAnimator.ofFloat(0.4f, 1f).apply {
            duration = CHARGING_PULSE_DURATION_MS
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { animation ->
                chargePulse = animation.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopChargingAnimation() {
        chargingAnimator?.cancel()
        chargingAnimator = null
        chargePulse = 1f
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateChargingAnimation()
    }

    override fun onDetachedFromWindow() {
        stopChargingAnimation()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val viewWidth = width.toFloat()
        val viewHeight = height.toFloat()
        if (viewWidth <= 0f || viewHeight <= 0f) return

        val strokeWidth = viewHeight * 0.1f
        val terminalWidth = viewHeight * 0.13f
        val terminalGap = viewHeight * 0.06f
        val bodyRight = viewWidth - terminalWidth - terminalGap

        paint.color = iconColor
        paint.strokeWidth = strokeWidth
        paint.style = Paint.Style.STROKE
        bounds.set(
            strokeWidth / 2f,
            strokeWidth / 2f,
            bodyRight - strokeWidth / 2f,
            viewHeight - strokeWidth / 2f,
        )
        val bodyRadius = viewHeight * 0.14f
        canvas.drawRoundRect(bounds, bodyRadius, bodyRadius, paint)

        paint.style = Paint.Style.FILL
        bounds.set(
            bodyRight + terminalGap,
            viewHeight * 0.31f,
            viewWidth,
            viewHeight * 0.69f,
        )
        val terminalRadius = viewHeight * 0.06f
        canvas.drawRoundRect(bounds, terminalRadius, terminalRadius, paint)

        val fillInset = strokeWidth * 2.35f
        val fillLeft = fillInset
        val fillRightLimit = bodyRight - fillInset
        val fillRight = fillLeft +
            (fillRightLimit - fillLeft) * (batteryLevel / 100f)
        if (fillRight > fillLeft) {
            paint.color = when {
                isFull -> FULL_FILL_COLOR
                isCharging -> CHARGING_FILL_COLOR
                else -> iconColor
            }
            bounds.set(
                fillLeft,
                fillInset,
                fillRight,
                viewHeight - fillInset,
            )
            val fillRadius = viewHeight * 0.06f
            canvas.drawRoundRect(bounds, fillRadius, fillRadius, paint)
        }

        if (isCharging) {
            paint.color = withAlpha(iconColor, (chargePulse * 255).roundToInt())
            paint.style = Paint.Style.FILL
            drawChargingBolt(canvas, bodyRight, fillInset, viewHeight)
        }
    }

    private fun drawChargingBolt(
        canvas: Canvas,
        bodyRight: Float,
        fillInset: Float,
        viewHeight: Float,
    ) {
        val innerLeft = fillInset
        val innerRight = bodyRight - fillInset
        val innerTop = fillInset
        val innerBottom = viewHeight - fillInset
        val innerWidth = innerRight - innerLeft
        val innerHeight = innerBottom - innerTop
        if (innerWidth <= 0f || innerHeight <= 0f) return

        // 1.7.1 (012): the bolt now runs along the battery instead of standing in it — a
        // vertical bolt inside a 30x16 dp body barely read at this size (user report).
        val boltWidth = innerWidth * 0.66f
        val boltHeight = min(boltWidth * 0.62f, innerHeight * 0.80f)
        val x = (innerLeft + innerRight) / 2f - boltWidth / 2f
        val y = (innerTop + innerBottom) / 2f - boltHeight / 2f
        val w = boltWidth
        val h = boltHeight

        boltPath.reset()
        boltPath.moveTo(x, y + 0.58f * h)
        boltPath.lineTo(x + 0.54f * w, y + 0.14f * h)
        boltPath.lineTo(x + 0.54f * w, y + 0.44f * h)
        boltPath.lineTo(x + w, y + 0.32f * h)
        boltPath.lineTo(x + 0.43f * w, y + 0.86f * h)
        boltPath.lineTo(x + 0.43f * w, y + 0.55f * h)
        boltPath.lineTo(x, y + 0.70f * h)
        boltPath.close()
        paint.style = Paint.Style.FILL_AND_STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = (viewHeight * 0.06f).coerceAtLeast(1f)
        canvas.drawPath(boltPath, paint)
    }

    companion object {
        private const val CHARGING_FILL_COLOR = 0xFFFF9F1C.toInt()
        private const val FULL_FILL_COLOR = 0xFF34C759.toInt()
        private const val CHARGING_PULSE_DURATION_MS = 620L
    }
}
