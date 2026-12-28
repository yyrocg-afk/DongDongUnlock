package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WO-07 4.4（ID-190）：背景图加载失败 → 退避重试 → 重试成功应用 的纯逻辑回归。
 * 服务侧的接线（失败回调排期 / 成功应用上屏 / 存储就绪与亮熄屏再触发）由
 * 真机 logcat `bg| load_failed` / `bg| loaded` / `bg| storage_ready` 覆盖（KPA 无背景图时
 * 标注未验）。
 */
class BackgroundLoadRetryPolicyTest {

    @Test
    fun failureSequence_backsOffInOrder_thenGivesUp() {
        val policy = BackgroundLoadRetryPolicy(longArrayOf(300L, 700L, 1_500L))
        policy.beginAttempt("content://media/1")
        assertEquals("成功前 attempt 为 0", 0, policy.attempt)

        assertEquals(300L, policy.nextRetryDelayMs())
        assertEquals(1, policy.attempt)
        assertEquals(700L, policy.nextRetryDelayMs())
        assertEquals(2, policy.attempt)
        assertEquals(1_500L, policy.nextRetryDelayMs())
        assertEquals(3, policy.attempt)
        assertEquals("预算耗尽后返回 -1", -1L, policy.nextRetryDelayMs())
        assertEquals("耗尽后不再累加", 3, policy.attempt)
        assertEquals(-1L, policy.nextRetryDelayMs())
    }

    @Test
    fun retrySuccess_resetsBudget_appliesOnRetry() {
        // 模拟：首次失败（存储未挂载）→ 300ms 后重试成功 → 后续再失败从第一次退避重新算
        val policy = BackgroundLoadRetryPolicy(longArrayOf(300L, 700L))
        policy.beginAttempt("content://media/lock_bg")
        assertEquals(300L, policy.nextRetryDelayMs())
        assertEquals(1, policy.attempt)
        policy.beginAttempt("content://media/lock_bg")
        assertEquals("同一 URI 重试不清进度", 1, policy.attempt)
        policy.onSuccess()
        assertEquals("成功清零", 0, policy.attempt)
        assertEquals("成功后再失败重新从第一档退避", 300L, policy.nextRetryDelayMs())
    }

    @Test
    fun exhaustedBudget_reopenedByTriggerOrUriChange() {
        val policy = BackgroundLoadRetryPolicy(longArrayOf(100L, 200L))
        policy.beginAttempt("content://media/a")
        policy.nextRetryDelayMs()
        policy.nextRetryDelayMs()
        assertEquals(-1L, policy.nextRetryDelayMs())

        // 存储就绪广播等外部触发点：重开预算
        policy.onTrigger()
        assertEquals(0, policy.attempt)
        assertEquals(100L, policy.nextRetryDelayMs())

        // 换成新 URI（用户重选背景）：从第一档重来
        policy.nextRetryDelayMs()
        policy.beginAttempt("content://media/b")
        assertEquals(0, policy.attempt)
        assertEquals(100L, policy.nextRetryDelayMs())
    }

    @Test
    fun defaultSchedule_isMonotonicAndBounded() {
        val policy = BackgroundLoadRetryPolicy()
        val delays = BackgroundLoadRetryPolicy.DEFAULT_BACKOFF_MS
        assertTrue("默认退避应为正且不超过 10 秒", delays.all { it in 1L..10_000L })
        assertTrue("退避应逐档不减", delays.toList().zipWithNext().all { (a, b) -> b >= a })
        policy.beginAttempt("u")
        delays.forEach { assertEquals(it, policy.nextRetryDelayMs()) }
        assertEquals(-1L, policy.nextRetryDelayMs())
    }
}
