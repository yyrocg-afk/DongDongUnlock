package com.dongdong.unlock

/**
 * WO-07 4.4（ID-190）：锁屏背景图加载的退避重试状态机（纯逻辑，单测见 BackgroundLoadRetryPolicyTest）。
 *
 * 重启后首次绑定服务常早于外置存储挂载，背景解码返回 null。旧逻辑对 null 直接丢弃、永不重试，
 * 预建的锁屏浮层整场停在黑底。这里在失败后按 [backoffMs] 逐个递增延迟重试；成功、换 URI 或
 * 新的外部触发（存储就绪广播、亮/熄屏）会把预算重新放开。耗尽后返回 -1 表示本次不再自动重试，
 * 等下一个触发点。
 *
 * 不引用 Android 类型，JVM 单测直接驱动。本题思路为通用指数型退避，无外部代码来源。
 */
class BackgroundLoadRetryPolicy(
    private val backoffMs: LongArray = DEFAULT_BACKOFF_MS,
) {
    private var trackUri: String? = null
    private var failCount = 0

    /** 当前 URI 已连续失败的次数（成功/换 URI/触发后清零）。 */
    val attempt: Int get() = failCount

    /** 一次加载开始：URI 变了（用户换图/重建浮层）则从第一次重试重新计。 */
    fun beginAttempt(uri: String) {
        if (trackUri != uri) {
            trackUri = uri
            failCount = 0
        }
    }

    /** 加载成功并已应用（或已暂存待 attach）。 */
    fun onSuccess() {
        failCount = 0
    }

    /** 外部触发点（USER_UNLOCKED / MEDIA_MOUNTED / 新一次亮熄屏）：重开已耗尽的预算。 */
    fun onTrigger() {
        failCount = 0
    }

    /** 失败后取下一次重试延迟（毫秒）；预算耗尽返回 -1。调用一次记一次失败。 */
    fun nextRetryDelayMs(): Long {
        if (failCount >= backoffMs.size) {
            failCount = backoffMs.size
            return -1L
        }
        val delay = backoffMs[failCount]
        failCount++
        return delay
    }

    companion object {
        /** 首次失败后 0.3 / 0.7 / 1.5 / 3 / 6 秒，累计约 11.5 秒后交给外部触发。 */
        val DEFAULT_BACKOFF_MS = longArrayOf(300L, 700L, 1_500L, 3_000L, 6_000L)
    }
}
