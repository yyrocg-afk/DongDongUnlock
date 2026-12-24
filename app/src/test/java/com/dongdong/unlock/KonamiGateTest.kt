package com.dongdong.unlock

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 1.9.7 (059): the fork that decides whether a press belongs to the Konami code or to the normal
 * triple-press unlock. The cases below mirror the acceptance list in the construction order.
 */
class KonamiGateTest {

    private val up = KeyEvent.KEYCODE_DPAD_UP
    private val down = KeyEvent.KEYCODE_DPAD_DOWN
    private val tail = intArrayOf(
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_BUTTON_B,
        KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_BUTTON_START,
    )

    private fun press(gate: KonamiGate, key: Int, at: Long, count: Int, previous: Int) =
        gate.onPress(key, at, count, previous, 1_000L)

    @Test
    fun twoUpsThenDownOpensTheCode() {
        val gate = KonamiGate()
        assertEquals(KonamiGate.Action.PASS, press(gate, up, 0, 0, 0))
        assertEquals(KonamiGate.Action.PASS, press(gate, up, 200, 1, up))
        assertEquals(KonamiGate.Action.START_MATCH, press(gate, down, 400, 2, up))
    }

    @Test
    fun thirdUpKeepsTheNormalTriplePress() {
        val gate = KonamiGate()
        assertEquals(KonamiGate.Action.PASS, press(gate, up, 0, 0, 0))
        assertEquals(KonamiGate.Action.PASS, press(gate, up, 200, 1, up))
        assertEquals(KonamiGate.Action.PASS, press(gate, up, 400, 2, up))
    }

    @Test
    fun fullSequenceTriggers() {
        val gate = KonamiGate()
        press(gate, up, 0, 0, 0)
        press(gate, up, 100, 1, up)
        assertEquals(KonamiGate.Action.START_MATCH, press(gate, down, 200, 2, up))
        var at = 300L
        tail.forEachIndexed { index, key ->
            val expected = if (index == tail.lastIndex) {
                KonamiGate.Action.TRIGGER
            } else {
                KonamiGate.Action.PROGRESS
            }
            assertEquals("step $index", expected, press(gate, key, at, 0, 0))
            at += 120L
        }
    }

    @Test
    fun theStandardCodeHasTwoDowns() {
        val gate = KonamiGate()
        press(gate, up, 0, 0, 0)
        press(gate, up, 100, 1, up)
        // The first DOWN opens the fork; it is not counted as tail[0].
        assertEquals(KonamiGate.Action.START_MATCH, press(gate, down, 200, 2, up))
        // The standard code's second DOWN is part of the code, not a fresh fork.
        assertEquals(KonamiGate.Action.PROGRESS, press(gate, down, 300, 0, 0))
        assertEquals(KonamiGate.Action.PROGRESS, press(gate, KeyEvent.KEYCODE_DPAD_LEFT, 400, 0, 0))
    }

    @Test
    fun wrongKeyAbandonsForTheCycle() {
        val gate = KonamiGate()
        press(gate, up, 0, 0, 0)
        press(gate, up, 100, 1, up)
        press(gate, down, 200, 2, up)
        assertEquals(KonamiGate.Action.ABANDON, press(gate, KeyEvent.KEYCODE_BUTTON_X, 300, 0, 0))
        // Once abandoned the same lock cycle never starts again, even with a fresh prefix.
        assertEquals(KonamiGate.Action.PASS, press(gate, down, 400, 2, up))
        gate.clearCycle()
        assertEquals(KonamiGate.Action.START_MATCH, press(gate, down, 500, 2, up))
    }

    @Test
    fun slowTypingAbandons() {
        val gate = KonamiGate()
        press(gate, up, 0, 0, 0)
        press(gate, up, 100, 1, up)
        press(gate, down, 200, 2, up)
        assertEquals(
            KonamiGate.Action.ABANDON,
            gate.onPress(KeyEvent.KEYCODE_DPAD_LEFT, 1_400, 0, 0, 1_000L),
        )
    }

    @Test
    fun singleUpThenDownIsJustAnUnlockPress() {
        val gate = KonamiGate()
        assertEquals(KonamiGate.Action.PASS, press(gate, up, 0, 0, 0))
        assertEquals(KonamiGate.Action.PASS, press(gate, down, 100, 1, up))
    }
}
