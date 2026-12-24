package com.dongdong.unlock.compose

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityManager

internal fun isAccessibilityServiceEnabled(context: Context): Boolean {
    // 用字符串而不是 ::class.java：layoutlib/AS @Preview 里没有
    // android.accessibilityservice.AccessibilityService，类字面量会让预览直接崩。
    return runCatching {
        val expectedClass = "com.dongdong.unlock.UnlockAccessibilityService"
        val listed = Settings.Secure
            .getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty()
            .split(':')
            .any { entry ->
                val component = ComponentName.unflattenFromString(entry) ?: return@any false
                component.packageName == context.packageName && component.className == expectedClass
            }
        if (listed) return true
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            ?: return false
        @Suppress("DEPRECATION")
        manager.getEnabledAccessibilityServiceList(
            android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK,
        ).any { info ->
            val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
            context.packageName == serviceInfo.packageName && expectedClass == serviceInfo.name
        }
    }.getOrDefault(false)
}
