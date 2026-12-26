package com.dongdong.unlock

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import java.util.Locale

/**
 * 1.8.4 (086): the single place that knows how the UI language is stored and applied.
 *
 * Both the settings activity and the accessibility service wrap their base context with
 * [wrap], so the lock screen prompts (and every other string the overlay builds) follow the
 * same choice. Anything that reads a string from a context created before a change keeps the
 * old wording until it is recreated — the activity recreates itself, the service picks the new
 * language up the next time it is bound.
 */
internal object AppLanguage {
    const val SYSTEM = 0
    const val ZH = 1
    const val EN = 2

    private const val PREFS = "app_language"
    private const val KEY = "mode"

    fun current(context: Context): Int =
        when (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)) {
            "zh" -> ZH
            "en" -> EN
            else -> SYSTEM
        }

    /** 2.0.0 (ID-139): the stored value for backups ("system" / "zh" / "en"). */
    fun stored(context: Context): String =
        when (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)) {
            "zh" -> "zh"
            "en" -> "en"
            else -> "system"
        }

    /** 2.0.0 (ID-139): writes a backup's language value; anything unknown falls back to system. */
    fun saveStored(context: Context, stored: String) {
        val value = when (stored) {
            "zh" -> "zh"
            "en" -> "en"
            else -> "system"
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putString(KEY, value)
            .apply()
    }

    fun save(context: Context, mode: Int) {
        val stored = when (mode) {
            ZH -> "zh"
            EN -> "en"
            else -> "system"
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putString(KEY, stored)
            .apply()
    }

    // We never ship an app bundle with per-language splits (the app is sideloaded as a single
    // APK), so the Play Core advice behind AppBundleLocaleChanges does not apply here.
    @SuppressLint("AppBundleLocaleChanges")
    fun wrap(base: Context): Context {
        val tag = when (current(base)) {
            ZH -> "zh"
            EN -> "en"
            else -> return base
        }
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(tag))
        return base.createConfigurationContext(configuration)
    }
}

/**
 * 1.9.8: walk up the [ContextWrapper] chain until the hosting activity shows up.
 *
 * Compose hands the activity out through `LocalContext.current`, but that context can be a wrapper
 * (themed or language contexts), where a plain `context as Activity` cast would crash.
 */
internal fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
