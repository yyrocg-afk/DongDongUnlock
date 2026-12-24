package com.dongdong.unlock.compose

import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * 设置页字号的唯一来源（1.9.8 字号收紧那一档就改在这里）。
 *
 * 四个页面（锁屏 / 媒体 / 行为 / 高级）加上外观页的所有可见文字，一律经 [st] 换算，
 * 这样“整体缩一档”只动 [SCALE] 一个数，不会出现某一页漏改、另几页照旧的情况。
 * dp（内边距、行距、卡片高度）不归这里管，仍由 UiSpec / ComposeLayoutSpec 决定。
 */
internal object SettingsType {
    /**
     * 整体缩放。0.92 约等于中文正文 13sp→12sp、分段控件 12sp→11sp。
     * 想再紧一档就把这个数调小（如 0.88），想恢复原型就写回 1.0f。
     */
    const val SCALE = 0.92f
}

/**
 * 把设计稿字号换成实际 sp：base 是“未缩放”的设计值，返回乘过 [SettingsType.SCALE] 的字号。
 * 注意：外观页里按用户设定实时预览的锁屏字号不走这个函数（那是锁屏真实大小，不是设置页字号）。
 */
internal fun st(base: Float): TextUnit = (base * SettingsType.SCALE).sp
