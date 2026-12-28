package com.dongdong.unlock

/**
 * 动画代际守卫（ID-176）：每次开始一段带结束回调的动画时取一个新令牌，取消/复位时作废；
 * 结束回调先校验令牌再执行。ValueAnimator.cancel() 与 ViewPropertyAnimator.withEndAction
 * 在取消时同样会回调结束，令牌校验保证被取消或已被新动画取代的旧回调不能触发
 * finishUnlock / hideLockOverlay / 息屏。
 */
internal class UnlockFadeGuard {
    private var current = 0L
    private var issued = 0L

    /** 作废当前代际并开启新代际，返回本次动画的令牌（严格递增，不复用）。 */
    fun begin(): Long {
        issued += 1L
        current = issued
        return current
    }

    /** 作废当前代际；正在取消的动画结束回调从此不再通过校验。 */
    fun cancel() {
        current = 0L
    }

    /** 仅当 [token] 仍是当前生效代际时返回 true。 */
    fun isCurrent(token: Long): Boolean = token != 0L && token == current
}
