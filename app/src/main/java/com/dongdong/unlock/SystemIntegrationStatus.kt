package com.dongdong.unlock

/** 系统集成卡状态提示的级别：OK = 正常，WARN = 建议处理，NEUTRAL = 无法确认 / 仅提示。 */
enum class IntegrationHintLevel { OK, WARN, NEUTRAL }

data class IntegrationHint(val level: IntegrationHintLevel, val messageRes: Int)

/**
 * 高级 → 系统集成卡的状态判定（纯逻辑，不依赖 Android 框架，便于单测）。
 *
 * 输入是 Compose 层从系统 API 读到的结果：true / false 为确定状态，null 表示读不到或
 * 机型差异导致不可靠——输出中性提示，不误报状态。
 */
object SystemIntegrationStatus {
    /** 无障碍服务开关：读 Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES / AccessibilityManager。 */
    fun serviceHint(serviceEnabled: Boolean): IntegrationHint = if (serviceEnabled) {
        IntegrationHint(IntegrationHintLevel.OK, R.string.system_integration_service_on)
    } else {
        IntegrationHint(IntegrationHintLevel.WARN, R.string.system_integration_service_off)
    }

    /** 后台运行：PowerManager.isIgnoringBatteryOptimizations。 */
    fun batteryHint(backgroundAllowed: Boolean?): IntegrationHint = when (backgroundAllowed) {
        true -> IntegrationHint(IntegrationHintLevel.OK, R.string.system_integration_battery_on)
        false -> IntegrationHint(IntegrationHintLevel.WARN, R.string.system_integration_battery_off)
        null -> IntegrationHint(IntegrationHintLevel.NEUTRAL, R.string.system_integration_battery_unknown)
    }

    /** 系统锁屏：KeyguardManager.isDeviceSecure（true = 有安全锁屏）。 */
    fun lockScreenHint(secureLock: Boolean?): IntegrationHint = when (secureLock) {
        true -> IntegrationHint(IntegrationHintLevel.WARN, R.string.system_integration_lock_secure)
        false -> IntegrationHint(IntegrationHintLevel.OK, R.string.system_integration_lock_none)
        null -> IntegrationHint(IntegrationHintLevel.NEUTRAL, R.string.system_integration_lock_unknown)
    }
}
