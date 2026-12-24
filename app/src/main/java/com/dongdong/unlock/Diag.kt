package com.dongdong.unlock

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 1.9.7 (087): one funnel in front of [Log].
 *
 * The lock screen used to log around 100 lines unconditionally, so a release build kept writing
 * a running commentary into logcat that no one could switch off. Everything now goes through
 * [i] / [w], which return immediately when the user (or the build type) says diagnostics are off.
 *
 * The switch lives in its own prefs file (`diagnostics` / `log_enabled`) rather than in
 * BuildConfig: a debug build defaults to on so hand tests keep their logs, a release build
 * defaults to off, and the advanced page can flip it either way without a rebuild.
 *
 * The last [RING_CAPACITY] lines are also kept in memory so the new "export diagnostics" action
 * can hand a supporter one txt file instead of asking for a logcat session.
 */
object Diag {
    const val TAG = "TripleUnlock"

    const val PREFS = "diagnostics"
    const val KEY_LOG_ENABLED = "log_enabled"

    private const val RING_CAPACITY = 200
    private val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Volatile
    var enabled: Boolean = false
        private set

    private val ring = ArrayDeque<String>(RING_CAPACITY)
    private var installed = false

    /**
     * Reads the switch and starts watching it. Safe to call from every entry point (the service's
     * `onCreate`, the settings activity) — the listener is registered once per process.
     */
    fun install(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        enabled = prefs.getBoolean(KEY_LOG_ENABLED, defaultEnabled(app))
        if (installed) return
        installed = true
        prefs.registerOnSharedPreferenceChangeListener { changed, key ->
            if (key == KEY_LOG_ENABLED) {
                enabled = changed.getBoolean(KEY_LOG_ENABLED, defaultEnabled(app))
            }
        }
    }

    fun isEnabled(context: Context): Boolean {
        install(context)
        return enabled
    }

    fun setEnabled(context: Context, value: Boolean) {
        // Turning on has to say so after the gate opens, turning off before it closes; otherwise
        // the switch line is dropped by the gate that the switch itself just moved.
        if (value) {
            enabled = true
            i(TAG, "diag| log switched on")
        } else {
            i(TAG, "diag| log switched off")
            enabled = false
        }
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putBoolean(KEY_LOG_ENABLED, value)
            .apply()
    }

    fun i(tag: String, msg: String) = emit("I", tag, msg, null)

    fun i(msg: String) = i(TAG, msg)

    fun w(tag: String, msg: String) = emit("W", tag, msg, null)

    fun w(msg: String) = w(TAG, msg)

    fun w(tag: String, msg: String, error: Throwable?) = emit("W", tag, msg, error)

    fun e(tag: String, msg: String) = emit("E", tag, msg, null)

    fun e(tag: String, msg: String, error: Throwable?) = emit("E", tag, msg, error)

    /** The in-memory tail, oldest first. Empty when diagnostics were off the whole session. */
    fun snapshot(): List<String> = synchronized(ring) { ring.toList() }

    private fun emit(level: String, tag: String, msg: String, error: Throwable?) {
        if (!enabled) return
        when (level) {
            "I" -> Log.i(tag, msg)
            "W" -> Log.w(tag, msg, error)
            else -> Log.e(tag, msg, error)
        }
        val line = stamp.format(Date()) + " " + level + " " + msg +
            (error?.let { " | " + it.javaClass.simpleName + ": " + it.message } ?: "")
        synchronized(ring) {
            if (ring.size >= RING_CAPACITY) ring.removeFirst()
            ring.addLast(line)
        }
    }

    private fun defaultEnabled(context: Context): Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
}
