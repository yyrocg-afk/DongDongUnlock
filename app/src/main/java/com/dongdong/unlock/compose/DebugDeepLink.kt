package com.dongdong.unlock.compose

import android.content.pm.ApplicationInfo
import com.dongdong.unlock.SettingsRegistry

/**
 * 实机调试提速（ID-198）：debug-only 深链的纯逻辑部分。
 *
 * `adb shell am start -n com.dongdong.unlock/.compose.ComposeSettingsActivity --es dd_goto <条目 key>`
 * 进来后按 key 找到所在 Tab 与卡片（SettingsBlock 粒度），由设置页切 Tab 并把这卡滚进视口。
 * 只在 debuggable 包生效：入口先用 [isDebuggable] 判定，非调试包直接忽略 intent（零行为）。
 * 不引 BuildConfig（AGP 9 默认不生成）。
 */
internal object DebugDeepLink {
    const val EXTRA_GOTO = "dd_goto"
    const val EXTRA_DIAG = "dd_diag"

    /** 目标：哪个 Tab + 哪张卡（[SettingsBlock.key]）。 */
    data class Goto(val tab: SettingsTab, val blockKey: String?)

    fun isDebuggable(flags: Int): Boolean = (flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    // 锁屏页（appearance）只有一个 SettingsSection，页面按 group 拆成五张卡：group id → SettingsBlock.key。
    private val APPEARANCE_GROUP_BLOCKS = mapOf(
        "wallpaper" to "appearance-background",
        "time" to "appearance-time",
        "icon" to "appearance-icon",
        "text" to "appearance-text",
        "tripleTap" to "appearance-dot",
    )

    /**
     * key → (Tab, SettingsBlock.key)。映射粒度是卡片（registry 的 section；锁屏页按 group 映射到卡片），
     * 不是单条目——条目就在卡里，滚到卡就进视口。未知 / 空 key 返回 null，调用方忽略（不切页、不滚）。
     */
    fun resolveGoto(key: String): Goto? {
        val k = key.trim()
        if (k.isEmpty()) return null
        SettingsRegistry.appearance.groups
            .firstOrNull { group -> group.items.any { it.key == k } }
            ?.let { group -> APPEARANCE_GROUP_BLOCKS[group.id]?.let { return Goto(SettingsTab.APPEARANCE, it) } }
        val pages = listOf(
            SettingsTab.MEDIA to SettingsRegistry.media,
            SettingsTab.BEHAVIOR to SettingsRegistry.behavior,
            SettingsTab.ADVANCED to SettingsRegistry.advanced,
        )
        for ((tab, sections) in pages) {
            val section = sections.firstOrNull { section ->
                section.groups.any { group -> group.items.any { it.key == k } }
            }
            if (section != null) return Goto(tab, section.id)
        }
        return null
    }
}
