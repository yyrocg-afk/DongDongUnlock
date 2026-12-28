package com.dongdong.unlock

import android.content.pm.ApplicationInfo
import com.dongdong.unlock.compose.DebugDeepLink
import com.dongdong.unlock.compose.SettingsTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ID-198：debug-only 深链的 key → (Tab, 卡片) 映射与 debuggable 判定。 */
class DebugDeepLinkTest {

    @Test
    fun debuggableFlagFollowsApplicationInfoFlag() {
        assertFalse(DebugDeepLink.isDebuggable(0))
        // release 测试包的常见组合：HAS_CODE(1) | ALLOW_CLEAR_USER_DATA(64)，不含 DEBUGGABLE(2)
        assertFalse(DebugDeepLink.isDebuggable(1 or ApplicationInfo.FLAG_ALLOW_CLEAR_USER_DATA))
        assertTrue(DebugDeepLink.isDebuggable(ApplicationInfo.FLAG_DEBUGGABLE))
        assertTrue(DebugDeepLink.isDebuggable(ApplicationInfo.FLAG_DEBUGGABLE or 1 or ApplicationInfo.FLAG_ALLOW_CLEAR_USER_DATA))
    }

    @Test
    fun appearanceKeysMapToCards() {
        assertEquals(DebugDeepLink.Goto(SettingsTab.APPEARANCE, "appearance-background"), DebugDeepLink.resolveGoto("background_image"))
        assertEquals(DebugDeepLink.Goto(SettingsTab.APPEARANCE, "appearance-time"), DebugDeepLink.resolveGoto("time_24_hour"))
        assertEquals(DebugDeepLink.Goto(SettingsTab.APPEARANCE, "appearance-icon"), DebugDeepLink.resolveGoto("icon_scale"))
        assertEquals(DebugDeepLink.Goto(SettingsTab.APPEARANCE, "appearance-text"), DebugDeepLink.resolveGoto("text_color"))
        assertEquals(DebugDeepLink.Goto(SettingsTab.APPEARANCE, "appearance-dot"), DebugDeepLink.resolveGoto("dot_style"))
    }

    @Test
    fun registryPagesMapToSections() {
        assertEquals(DebugDeepLink.Goto(SettingsTab.MEDIA, "mediaMaster"), DebugDeepLink.resolveGoto("media_enabled"))
        assertEquals(DebugDeepLink.Goto(SettingsTab.MEDIA, "mediaRhythm"), DebugDeepLink.resolveGoto("cover_seconds"))
        assertEquals(DebugDeepLink.Goto(SettingsTab.BEHAVIOR, "behaviorBoard"), DebugDeepLink.resolveGoto("animation_enabled"))
        assertEquals(DebugDeepLink.Goto(SettingsTab.ADVANCED, "settingsTheme"), DebugDeepLink.resolveGoto("app_theme"))
        assertEquals(DebugDeepLink.Goto(SettingsTab.ADVANCED, "advancedInput"), DebugDeepLink.resolveGoto("input_swap_ab"))
        assertEquals(DebugDeepLink.Goto(SettingsTab.ADVANCED, "advancedBackup"), DebugDeepLink.resolveGoto("log_enabled"))
        assertEquals(DebugDeepLink.Goto(SettingsTab.ADVANCED, "advancedExperimental"), DebugDeepLink.resolveGoto("game_launch_enabled"))
        assertEquals(DebugDeepLink.Goto(SettingsTab.ADVANCED, "advancedAbout"), DebugDeepLink.resolveGoto("about_block"))
    }

    @Test
    fun unknownOrBlankKeyIsIgnored() {
        assertNull(DebugDeepLink.resolveGoto(""))
        assertNull(DebugDeepLink.resolveGoto("   "))
        assertNull(DebugDeepLink.resolveGoto("no_such_setting_key"))
        assertNull(DebugDeepLink.resolveGoto("media_enabled_x"))
    }

    @Test
    fun keyIsTrimmed() {
        assertEquals(DebugDeepLink.Goto(SettingsTab.MEDIA, "mediaMaster"), DebugDeepLink.resolveGoto("  media_enabled  "))
    }

    @Test
    fun everyRegistryKeyResolvesToItsOwnPageAndCard() {
        val pages = listOf(
            Pair(SettingsTab.MEDIA, SettingsRegistry.media),
            Pair(SettingsTab.BEHAVIOR, SettingsRegistry.behavior),
            Pair(SettingsTab.ADVANCED, SettingsRegistry.advanced),
        )
        val appearanceBlocks = setOf(
            "appearance-background", "appearance-time", "appearance-icon", "appearance-text", "appearance-dot",
        )
        SettingsRegistry.appearance.groups.flatMap { it.items }.forEach { item ->
            val hit = DebugDeepLink.resolveGoto(item.key)
            assertNotNull("appearance key ${item.key} unresolved", hit)
            assertEquals(item.key, SettingsTab.APPEARANCE, hit!!.tab)
            assertTrue(item.key, hit.blockKey != null && hit.blockKey in appearanceBlocks)
        }
        pages.forEach { entry ->
            val tab = entry.first
            val sections = entry.second
            val sectionIds = sections.map { it.id }.toSet()
            sections.flatMap { sec -> sec.groups.flatMap { it.items } }.forEach { item ->
                val hit = DebugDeepLink.resolveGoto(item.key)
                assertNotNull("${tab.name} key ${item.key} unresolved", hit)
                assertEquals(item.key, tab, hit!!.tab)
                assertTrue("${item.key} → ${hit.blockKey}", hit.blockKey != null && hit.blockKey in sectionIds)
            }
        }
    }
}
