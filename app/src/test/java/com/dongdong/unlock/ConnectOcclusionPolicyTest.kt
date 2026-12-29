package com.dongdong.unlock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** WO-02 阶段 A：亮屏连接是否立刻 connect_awake 的纯逻辑判定。 */
class ConnectOcclusionPolicyTest {

    @Test
    fun interactiveWithKeyguard_armsEvenBeforeStorageReady() {
        // 键卫在显（kg 口径，含开机 kg 自动绑定）：沿用 WO-07 4.5，不看存储
        assertTrue(ConnectOcclusionPolicy.shouldArmConnectWake(true, true, true))
        assertTrue(ConnectOcclusionPolicy.shouldArmConnectWake(true, true, false))
    }

    @Test
    fun interactiveWithoutKeyguard_armsOnceStorageIsMounted() {
        // desk 口径（locksettings=true）冷启/重启后首次启用：屏幕已亮、存储已挂载 → 抢先布防
        assertTrue(ConnectOcclusionPolicy.shouldArmConnectWake(true, false, true))
    }

    @Test
    fun interactiveWithoutKeyguardBeforeStorageReady_doesNotArm() {
        // 开机自动绑定早于外置存储挂载（ID-191 bg| load_failed）：保留「开机停在桌面」
        assertFalse(ConnectOcclusionPolicy.shouldArmConnectWake(true, false, false))
    }

    @Test
    fun darkScreenNeverArmsConnectWake() {
        // 熄屏期绑定走暗态布防（armed），不走 connect_awake
        assertFalse(ConnectOcclusionPolicy.shouldArmConnectWake(false, false, true))
        assertFalse(ConnectOcclusionPolicy.shouldArmConnectWake(false, true, true))
        assertFalse(ConnectOcclusionPolicy.shouldArmConnectWake(false, false, false))
    }
}
