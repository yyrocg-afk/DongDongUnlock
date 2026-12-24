package com.dongdong.unlock

import android.content.SharedPreferences

/**
 * AS 预览里给 [SharedPreferences.Editor] 套的一层壳。
 *
 * 背景：layoutlib（Android Studio 的预览渲染器）用的是 SharedPreferences 的假实现，
 * `putInt` 之类的方法会返回 null。于是 `edit().putInt(...).apply()` 这种链式写法
 * 在预览里直接抛 `NullPointerException: ... because the return value of "putInt(...)" is null`，
 * 表现为「渲染期间引发异常」，一拖预览里的滑块就红屏（2026-12-13 的日志里就是
 * `MediaScreensaverSettingsStore.setCornerScale` → `putInt` → NPE）。
 *
 * 这层壳的做法：写入照旧转发给真 Editor，但链式方法一律返回自己，apply/commit 吞掉异常。
 * 真机上与原 Editor 行为一致（数据照常落盘）；预览里写入静默丢弃，不会再把整个预览打红。
 *
 * 用法：把 `prefs.edit()` 换成 `prefs.previewSafeEdit()`，其余代码不用动。
 */
internal class PreviewSafeEditor(
    private val delegate: SharedPreferences.Editor,
) : SharedPreferences.Editor {

    override fun putString(key: String, value: String?): SharedPreferences.Editor =
        forward { delegate.putString(key, value) }

    override fun putStringSet(
        key: String,
        values: MutableSet<String>?,
    ): SharedPreferences.Editor = forward { delegate.putStringSet(key, values) }

    override fun putInt(key: String, value: Int): SharedPreferences.Editor =
        forward { delegate.putInt(key, value) }

    override fun putLong(key: String, value: Long): SharedPreferences.Editor =
        forward { delegate.putLong(key, value) }

    override fun putFloat(key: String, value: Float): SharedPreferences.Editor =
        forward { delegate.putFloat(key, value) }

    override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor =
        forward { delegate.putBoolean(key, value) }

    override fun remove(key: String): SharedPreferences.Editor = forward { delegate.remove(key) }

    override fun clear(): SharedPreferences.Editor = forward { delegate.clear() }

    override fun commit(): Boolean = runCatching { delegate.commit() }.getOrDefault(false)

    override fun apply() {
        runCatching { delegate.apply() }
    }

    /** 转发一次写入并忽略它的返回值（预览的假实现会返回 null）。 */
    private inline fun forward(block: () -> Any?): SharedPreferences.Editor {
        runCatching(block)
        return this
    }
}

/** `edit()` 的预览安全版本，见 [PreviewSafeEditor]。 */
internal fun SharedPreferences.previewSafeEdit(): SharedPreferences.Editor =
    PreviewSafeEditor(edit())
