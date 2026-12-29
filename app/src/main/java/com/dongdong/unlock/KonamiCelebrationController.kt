package com.dongdong.unlock

import android.animation.ValueAnimator
import android.view.View
import android.widget.ImageView

/** Konami 彩蛋（大肥鱼 + 两次玻璃轻震 + 三点星形 + 图标旋转 + 固定截止解锁）；状态仍在服务里（纯搬家）。 */
internal class KonamiCelebrationController(private val host: UnlockAccessibilityService) {
    private val TAG get() = UnlockAccessibilityService.TAG
    private val mainHandler get() = host.mainHandler
    private val lockOverlay: View? get() = host.lockOverlay
    private val lockHomeIconView: HomeIconView? get() = host.lockHomeIconView
    private val konamiBearView: ImageView? get() = host.konamiBearView
    private val konamiRipples: Array<TapRippleView?> get() = host.konamiRipples
    private val progressView: DotProgressView? get() = host.progressView
    private var konamiPlaying: Boolean
        get() = host.konamiPlaying
        set(value) { host.konamiPlaying = value }

    private fun unlock(hapticFeedback: Boolean, delayMillis: Long = 0L) = host.unlock(hapticFeedback, delayMillis)
    private fun vibrateOnce(ms: Int) = host.vibrateOnce(ms)
    private fun refreshLaunchVisual() = host.refreshLaunchVisual()
    private fun updateStartHint(show: Boolean) = host.updateStartHint(show)

    /**
     * 1.9.7 (059): bear up, two taps on the glass, the three dots become stars, the centre glyph
     * spins, then the ordinary [unlock] runs. The unlock sits on a fixed deadline rather than on
     * an animator callback, so a stalled animation can never leave the panel locked.
     */
    internal fun playKonamiCelebration() {
        if (konamiPlaying) return
        konamiPlaying = true
        Diag.i(TAG, "egg| konami start")
        val bear = konamiBearView
        val bearMs = if (bear != null) KonamiTiming.BEAR_HOLD_MS else 0L
        val icon = lockHomeIconView
        val dots = progressView
        val dotsBefore = dots?.currentAppearance()
        // ID-019: 庆祝期间三点都保持星形；结束 restore 后按当前帧重新套用启动态。
        dots?.setLaunchMode(false, UiPalette.GAME_LAUNCH_ACCENT)
        dots?.cancelPulse()
        updateStartHint(false)
        if (bear != null) {
            bear.visibility = View.VISIBLE
            bear.translationY = bear.height.toFloat().coerceAtLeast(320f)
            bear.animate().translationY(0f).setDuration(KonamiTiming.BEAR_SLIDE_MS).start()
        }
        mainHandler.postDelayed({ glassTap(0) }, bearMs + KonamiTiming.TAP_FIRST_DELAY_MS)
        mainHandler.postDelayed({ glassTap(1) }, bearMs + KonamiTiming.TAP_SECOND_DELAY_MS)
        mainHandler.postDelayed({
            dots?.setAppearance(DotProgressView.Shape.STAR, 0xFFFFFFFF.toInt(), true, 1f)
            icon?.animate()
                ?.rotation(360f)
                ?.setDuration(KonamiTiming.SPIN_MS)
                ?.withEndAction { icon.rotation = 0f }
                ?.start()
        }, bearMs + KonamiTiming.STAR_DELAY_MS)
        // A fixed deadline, never an animator callback: a stalled animation must not keep the
        // panel locked.
        mainHandler.postDelayed({
            konamiPlaying = false
            bear?.visibility = View.INVISIBLE
            konamiRipples.forEach { ring -> ring?.visibility = View.INVISIBLE }
            if (dots != null && dotsBefore != null) dots.restoreAppearance(dotsBefore)
            refreshLaunchVisual()
            unlock(false)
            Diag.i(TAG, "egg| konami unlock")
        }, KonamiTiming.totalMs(bear != null))
    }

    private fun glassTap(index: Int) {
        val root = lockOverlay as? android.view.ViewGroup ?: return
        vibrateOnce(LockBehaviorSettings.HAPTIC_MS_FLAT)
        Diag.i(TAG, "egg| glassTap index=$index")
        root.animate().cancel()
        root.animate().scaleX(0.986f).scaleY(0.986f).setDuration(70L).withEndAction {
            root.animate().scaleX(1f).scaleY(1f).setDuration(90L).start()
        }.start()
        val ring = konamiRipples.getOrNull(index) ?: return
        ring.visibility = View.VISIBLE
        ring.setProgress(0f)
        val animator = ValueAnimator.ofFloat(0f, 1f)
        animator.duration = 320L
        animator.addUpdateListener { ring.setProgress(it.animatedValue as Float) }
        animator.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                ring.visibility = View.INVISIBLE
            }
        })
        animator.start()
    }
}
