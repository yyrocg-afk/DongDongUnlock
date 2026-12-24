package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Test

class KonamiTimingTest {

    @Test
    fun totalWithBearIsTheOldDeadline() {
        assertEquals(1_540L, KonamiTiming.totalMs(withBear = true))
    }

    @Test
    fun totalWithoutBearIsTheOldDeadline() {
        assertEquals(1_180L, KonamiTiming.totalMs(withBear = false))
    }

    @Test
    fun maxGapIsUnchanged() {
        assertEquals(1_000L, KonamiTiming.MAX_GAP_MS)
    }
}
