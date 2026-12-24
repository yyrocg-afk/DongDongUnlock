package com.dongdong.unlock

import android.content.Context
import android.content.res.Configuration

/**
 * 1.7.5 (011, ID-011 Q12=B): three modes — follow the system, always light, always dark.
 *
 * There is no appcompat here, so the theme is picked once in [MainActivity.onCreate] before any
 * view is built: the system mode rides the values-night resources, while the two fixed modes use
 * the explicit Light/Dark styles. A change recreates the Activity, which is why no view ever has
 * to be repainted.
 */
internal enum class ThemeMode(val stored: String) {
    FOLLOW_SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    ;

    companion object {
        private const val PREFERENCES_NAME = "app_theme"
        private const val KEY_MODE = "mode"

        fun parse(raw: String?): ThemeMode = when (raw) {
            LIGHT.stored -> LIGHT
            DARK.stored -> DARK
            else -> FOLLOW_SYSTEM
        }

        fun load(context: Context): ThemeMode =
            parse(context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE).getString(KEY_MODE, null))

        fun save(context: Context, mode: ThemeMode) {
            context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MODE, mode.stored)
                .apply()
        }

        /** Pure: [systemNight] is the uiMode flag of the current configuration. */
        fun isDark(mode: ThemeMode, systemNight: Boolean): Boolean = when (mode) {
            FOLLOW_SYSTEM -> systemNight
            LIGHT -> false
            DARK -> true
        }

        fun systemNight(context: Context): Boolean =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

        fun isDarkNow(context: Context): Boolean = isDark(load(context), systemNight(context))

        fun styleRes(mode: ThemeMode): Int = when (mode) {
            FOLLOW_SYSTEM -> R.style.Theme_DongDongUnlock
            LIGHT -> R.style.Theme_DongDongUnlock_Light
            DARK -> R.style.Theme_DongDongUnlock_Dark
        }
    }
}
