package com.dongdong.unlock

/**
 * WO-02 阶段 A（C 类冷启遮挡）：onServiceConnected() 时是否立刻走安全唤醒布防（connect_awake）。
 *
 * WO-07 4.5 旧口径只在「屏幕已亮且系统键卫在显」时抢先布防；desk 口径（locksettings=true，
 * 无系统键卫）冷启连接后只能等系统迟到的 ACTION_SCREEN_ON 广播或迟到 OFF 的 recover，
 * S5 场景一实测 `Waking up`→opaque 463–922ms、off0.15 中段露桌面 710ms。现在亮屏连接
 * （无键卫）同样立刻布防；唯一例外是开机自动绑定早于外部存储挂载（ID-191 的
 * `bg| load_failed` 特征）——那是「开机停在桌面」的既有行为，不盖屏。
 */
internal object ConnectOcclusionPolicy {
    fun shouldArmConnectWake(
        interactive: Boolean,
        keyguardShowing: Boolean,
        externalStorageMounted: Boolean,
    ): Boolean = interactive && (keyguardShowing || externalStorageMounted)
}
