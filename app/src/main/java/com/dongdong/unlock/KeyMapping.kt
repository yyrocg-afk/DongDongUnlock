package com.dongdong.unlock

import android.content.Context
import android.view.KeyEvent

/**
 * 1.7.4 (003/020): the physical buttons the settings page reacts to.
 *
 * The handheld reports itself as an Xbox 360 pad, but the ROM's own key service can remap the face
 * buttons, so nothing here is assumed: the onboarding self-test records the code each role really
 * produced on this device and every later read goes through that map. The defaults are only the
 * fallback for a device that never ran the test.
 */
internal object KeyMapping {
    private const val PREFS = "triplepress_input"
    private const val KEY_DONE = "onboarding_done"
    private const val KEY_SWAP = "input_swap_ab"
    private const val PREFIX = "key_"

    const val ROLE_CONFIRM = "confirm"
    const val ROLE_CANCEL = "cancel"
    const val ROLE_START = "start"
    const val ROLE_SELECT = "select"
    const val ROLE_DPAD_UP = "dpad_up"
    const val ROLE_L1 = "l1"
    const val ROLE_R1 = "r1"
    const val ROLE_L2 = "l2"
    const val ROLE_R2 = "r2"
    const val ROLE_X = "x"
    const val ROLE_Y = "y"

    /** Self-test order; the same list drives the wizard prompts and the advanced summary. */
    val roles: List<String> = listOf(
        ROLE_CONFIRM, ROLE_CANCEL, ROLE_X, ROLE_Y, ROLE_START, ROLE_SELECT,
        ROLE_DPAD_UP, ROLE_L1, ROLE_R1, ROLE_L2, ROLE_R2,
    )

    private val defaults: Map<String, Int> = mapOf(
        ROLE_CONFIRM to KeyEvent.KEYCODE_BUTTON_A,
        ROLE_CANCEL to KeyEvent.KEYCODE_BUTTON_B,
        ROLE_X to KeyEvent.KEYCODE_BUTTON_X,
        ROLE_Y to KeyEvent.KEYCODE_BUTTON_Y,
        ROLE_START to KeyEvent.KEYCODE_BUTTON_START,
        ROLE_SELECT to KeyEvent.KEYCODE_BUTTON_SELECT,
        ROLE_DPAD_UP to KeyEvent.KEYCODE_DPAD_UP,
        ROLE_L1 to KeyEvent.KEYCODE_BUTTON_L1,
        ROLE_R1 to KeyEvent.KEYCODE_BUTTON_R1,
        ROLE_L2 to KeyEvent.KEYCODE_BUTTON_L2,
        ROLE_R2 to KeyEvent.KEYCODE_BUTTON_R2,
    )

    fun defaultFor(role: String): Int = defaults[role] ?: KeyEvent.KEYCODE_UNKNOWN

    /** 2.0.0 (ID-139): what a backup stores — raw stored codes, before any A/B swap is applied. */
    data class RawState(
        val onboardingDone: Boolean,
        val swapAb: Boolean,
        val rawKeys: Map<String, Int>,
    )

    /** Pure: fills never-recorded roles with their defaults, never applies [load]'s swap. */
    fun rawKeys(stored: Map<String, Int>): Map<String, Int> =
        roles.associateWith { role -> stored[role] ?: defaultFor(role) }

    fun rawState(context: Context): RawState {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = roles.mapNotNull { role ->
            if (prefs.contains(PREFIX + role)) role to prefs.getInt(PREFIX + role, defaultFor(role)) else null
        }.toMap()
        return RawState(
            onboardingDone = prefs.getBoolean(KEY_DONE, false),
            swapAb = prefs.getBoolean(KEY_SWAP, false),
            rawKeys = rawKeys(stored),
        )
    }

    fun restoreRaw(context: Context, state: RawState) {
        val keys = rawKeys(state.rawKeys)
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).previewSafeEdit()
        editor.putBoolean(KEY_DONE, state.onboardingDone)
        editor.putBoolean(KEY_SWAP, state.swapAb)
        roles.forEach { role -> editor.putInt(PREFIX + role, keys.getValue(role)) }
        editor.apply()
    }

    /** Applies the recorded codes and, when asked, swaps the two face buttons. Pure for the test. */
    fun resolve(stored: Map<String, Int>, swap: Boolean): Map<String, Int> {
        val merged = defaults + stored
        if (!swap) return merged
        return merged + mapOf(
            ROLE_CONFIRM to merged.getValue(ROLE_CANCEL),
            ROLE_CANCEL to merged.getValue(ROLE_CONFIRM),
        )
    }

    fun load(context: Context): Map<String, Int> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = defaults.keys.associateWith { role -> prefs.getInt(PREFIX + role, defaultFor(role)) }
        return resolve(stored, prefs.getBoolean(KEY_SWAP, false))
    }

    fun store(context: Context, role: String, code: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .previewSafeEdit().putInt(PREFIX + role, code).apply()
    }

    fun swapAb(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SWAP, false)

    fun setSwapAb(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .previewSafeEdit().putBoolean(KEY_SWAP, value).apply()
    }

    fun isOnboardingDone(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DONE, false)

    fun setOnboardingDone(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .previewSafeEdit().putBoolean(KEY_DONE, value).apply()
    }

    fun labelRes(role: String): Int = when (role) {
        ROLE_CONFIRM -> R.string.pad_role_confirm
        ROLE_CANCEL -> R.string.pad_role_cancel
        ROLE_START -> R.string.pad_role_start
        ROLE_SELECT -> R.string.pad_role_select
        ROLE_DPAD_UP -> R.string.pad_role_dpad_up
        ROLE_L1 -> R.string.pad_role_l1
        ROLE_R1 -> R.string.pad_role_r1
        ROLE_L2 -> R.string.pad_role_l2
        ROLE_R2 -> R.string.pad_role_r2
        ROLE_X -> R.string.pad_role_x
        ROLE_Y -> R.string.pad_role_y
        else -> R.string.pad_role_confirm
    }

    /** BUTTON_A reads better than 96 both in logs and on the self-test card. */
    fun keyLabel(code: Int): String = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
}
