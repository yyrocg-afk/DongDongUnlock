package com.dongdong.unlock

import android.view.KeyEvent

/**
 * 1.9.8 (A2): every delay the celebration uses, in one place. The numbers are the 1.9.7
 * values verbatim; only their names and home changed.
 */
internal object KonamiTiming {
    const val MAX_GAP_MS = 1_000L
    const val BEAR_SLIDE_MS = 300L
    const val BEAR_HOLD_MS = 360L
    const val TAP_FIRST_DELAY_MS = 40L
    const val TAP_SECOND_DELAY_MS = 300L
    const val STAR_DELAY_MS = 520L
    const val SPIN_MS = 600L
    const val UNLOCK_LEAD_MS = 60L

    fun totalMs(withBear: Boolean): Long =
        (if (withBear) BEAR_HOLD_MS else 0L) + STAR_DELAY_MS + SPIN_MS + UNLOCK_LEAD_MS
}

/**
 * 1.9.7 (059): the Konami code used to be a wish in IDEAS.md. While the lock screen is lit the
 * pad's first two UP presses already count towards the triple-press unlock, so the third press is
 * the only place where a second interpretation can start without changing how unlocking feels.
 *
 * The sequence is UP UP DOWN DOWN LEFT RIGHT LEFT RIGHT B A START. The first DOWN opens the code
 * (the third press is the only fork); the second DOWN is the first key of [tail]. This class only
 * decides; the caller owns the counter, the overlay and the unlock path.
 */
internal class KonamiGate {

    enum class Action {
        /** Not part of the code — the caller keeps its normal triple-press semantics. */
        PASS,

        /** The press opened the code; it must not count as an unlock press. */
        START_MATCH,

        /** A correct press inside the code; it must not count as an unlock press. */
        PROGRESS,

        /** The code completed — the caller plays the celebration and unlocks. */
        TRIGGER,

        /** The code broke; this press counts under the normal triple-press rules again. */
        ABANDON,
    }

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

    private var index = 0
    private var abandoned = false
    private var lastPressAt = 0L

    val matching: Boolean
        get() = index > 0 || matchingStarted

    private var matchingStarted = false

    /** Called with the counter's state *before* the press is counted. */
    fun onPress(
        keyCode: Int,
        now: Long,
        precededByCount: Int,
        precededByKey: Int,
        maximumGapMillis: Long,
    ): Action {
        if (matchingStarted) {
            if (now - lastPressAt > maximumGapMillis) {
                reset()
                abandoned = true
                return Action.ABANDON
            }
            lastPressAt = now
            if (keyCode == tail[index]) {
                index += 1
                if (index >= tail.size) {
                    reset()
                    return Action.TRIGGER
                }
                return Action.PROGRESS
            }
            reset()
            abandoned = true
            return Action.ABANDON
        }
        if (abandoned) return Action.PASS
        if (precededByCount == 2 &&
            precededByKey == KeyEvent.KEYCODE_DPAD_UP &&
            keyCode == KeyEvent.KEYCODE_DPAD_DOWN
        ) {
            matchingStarted = true
            index = 0
            lastPressAt = now
            return Action.START_MATCH
        }
        return Action.PASS
    }

    /** The next lock cycle starts clean: another light-up may run the code again. */
    fun clearCycle() {
        reset()
        abandoned = false
    }

    private fun reset() {
        matchingStarted = false
        index = 0
        lastPressAt = 0L
    }
}
