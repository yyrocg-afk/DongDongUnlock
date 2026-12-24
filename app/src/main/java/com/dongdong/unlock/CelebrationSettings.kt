package com.dongdong.unlock

import android.content.Context

/**
 * 1.9.8 (A2): the Konami celebration can be switched off without rebuilding.
 *
 * The switch lives in its own prefs file and is read on every trigger, so flipping it takes
 * effect on the next code without restarting the accessibility service.
 */
object CelebrationSettings {
    const val PREFS = "easter_egg"
    const val KEY_ENABLED = "celebration_enabled"

    fun isEnabled(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, value: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putBoolean(KEY_ENABLED, value)
            .apply()
    }
}
