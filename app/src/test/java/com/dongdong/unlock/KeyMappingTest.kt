package com.dongdong.unlock

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.7.4 (003/020): the recorded button map is plain data, so its rules are tested without a device. */
class KeyMappingTest {

    @Test
    fun selfTestCoversElevenDistinctButtons() {
        assertEquals(11, KeyMapping.roles.size)
        val codes = KeyMapping.roles.map { KeyMapping.defaultFor(it) }
        assertEquals(codes.size, codes.toSet().size)
        assertTrue(codes.none { it == KeyEvent.KEYCODE_UNKNOWN })
    }

    @Test
    fun swapOnlyExchangesTheTwoFaceButtons() {
        val normal = KeyMapping.resolve(emptyMap(), swap = false)
        val swapped = KeyMapping.resolve(emptyMap(), swap = true)
        assertEquals(KeyEvent.KEYCODE_BUTTON_B, swapped[KeyMapping.ROLE_CONFIRM])
        assertEquals(KeyEvent.KEYCODE_BUTTON_A, swapped[KeyMapping.ROLE_CANCEL])
        assertEquals(normal[KeyMapping.ROLE_START], swapped[KeyMapping.ROLE_START])
        assertEquals(normal[KeyMapping.ROLE_L1], swapped[KeyMapping.ROLE_L1])
    }

    @Test
    fun recordedCodesWinOverDefaults() {
        val map = KeyMapping.resolve(
            mapOf(KeyMapping.ROLE_CONFIRM to KeyEvent.KEYCODE_BUTTON_1),
            swap = false,
        )
        assertEquals(KeyEvent.KEYCODE_BUTTON_1, map[KeyMapping.ROLE_CONFIRM])
        assertEquals(KeyEvent.KEYCODE_BUTTON_B, map[KeyMapping.ROLE_CANCEL])
    }

    @Test
    fun rawKeysFillDefaultsWithoutApplyingSwap() {
        val raw = KeyMapping.rawKeys(mapOf(KeyMapping.ROLE_CONFIRM to KeyEvent.KEYCODE_BUTTON_1))
        assertEquals(KeyMapping.roles.size, raw.size)
        assertEquals(KeyEvent.KEYCODE_BUTTON_1, raw[KeyMapping.ROLE_CONFIRM])
        assertEquals(KeyEvent.KEYCODE_BUTTON_B, raw[KeyMapping.ROLE_CANCEL])
        assertEquals(raw, KeyMapping.rawKeys(raw))
        val resolved = KeyMapping.resolve(raw, swap = true)
        assertEquals(KeyEvent.KEYCODE_BUTTON_B, resolved[KeyMapping.ROLE_CONFIRM])
        assertEquals(KeyEvent.KEYCODE_BUTTON_1, resolved[KeyMapping.ROLE_CANCEL])
    }
}
