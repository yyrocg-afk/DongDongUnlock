package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Test

/** 系统集成卡状态提示：后台运行与系统锁屏的真 / 假 / 未知三态。 */
class SystemIntegrationStatusTest {
    @Test
    fun serviceEnabledShowsOk() {
        val hint = SystemIntegrationStatus.serviceHint(true)
        assertEquals(IntegrationHintLevel.OK, hint.level)
        assertEquals(R.string.system_integration_service_on, hint.messageRes)
    }

    @Test
    fun serviceDisabledWarns() {
        val hint = SystemIntegrationStatus.serviceHint(false)
        assertEquals(IntegrationHintLevel.WARN, hint.level)
        assertEquals(R.string.system_integration_service_off, hint.messageRes)
    }

    @Test
    fun batteryAllowedShowsOk() {
        val hint = SystemIntegrationStatus.batteryHint(true)
        assertEquals(IntegrationHintLevel.OK, hint.level)
        assertEquals(R.string.system_integration_battery_on, hint.messageRes)
    }

    @Test
    fun batteryNotAllowedWarns() {
        val hint = SystemIntegrationStatus.batteryHint(false)
        assertEquals(IntegrationHintLevel.WARN, hint.level)
        assertEquals(R.string.system_integration_battery_off, hint.messageRes)
    }

    @Test
    fun batteryUnknownIsNeutral() {
        val hint = SystemIntegrationStatus.batteryHint(null)
        assertEquals(IntegrationHintLevel.NEUTRAL, hint.level)
        assertEquals(R.string.system_integration_battery_unknown, hint.messageRes)
    }

    @Test
    fun secureLockWarns() {
        val hint = SystemIntegrationStatus.lockScreenHint(true)
        assertEquals(IntegrationHintLevel.WARN, hint.level)
        assertEquals(R.string.system_integration_lock_secure, hint.messageRes)
    }

    @Test
    fun noSecureLockIsOk() {
        val hint = SystemIntegrationStatus.lockScreenHint(false)
        assertEquals(IntegrationHintLevel.OK, hint.level)
        assertEquals(R.string.system_integration_lock_none, hint.messageRes)
    }

    @Test
    fun lockUnknownIsNeutral() {
        val hint = SystemIntegrationStatus.lockScreenHint(null)
        assertEquals(IntegrationHintLevel.NEUTRAL, hint.level)
        assertEquals(R.string.system_integration_lock_unknown, hint.messageRes)
    }
}
