package com.dongdong.unlock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlockFadeGuardTest {
    @Test
    fun beginReturnsCurrentToken() {
        val guard = UnlockFadeGuard()

        val token = guard.begin()

        assertTrue(guard.isCurrent(token))
    }

    @Test
    fun cancelInvalidatesTokenSoCanceledAnimatorEndIsIgnored() {
        val guard = UnlockFadeGuard()
        val token = guard.begin()

        guard.cancel()

        assertFalse(guard.isCurrent(token))
    }

    @Test
    fun newAnimationSupersedesPreviousToken() {
        val guard = UnlockFadeGuard()
        val first = guard.begin()

        val second = guard.begin()

        assertNotEquals(first, second)
        assertFalse(guard.isCurrent(first))
        assertTrue(guard.isCurrent(second))
    }

    @Test
    fun tokenIsNeverReusedAfterCancel() {
        val guard = UnlockFadeGuard()
        val first = guard.begin()
        guard.cancel()

        val second = guard.begin()

        assertNotEquals(first, second)
        assertFalse(guard.isCurrent(first))
        assertTrue(guard.isCurrent(second))
    }

    @Test
    fun zeroTokenIsNeverCurrent() {
        val guard = UnlockFadeGuard()
        guard.begin()

        assertFalse(guard.isCurrent(0L))
    }
}
