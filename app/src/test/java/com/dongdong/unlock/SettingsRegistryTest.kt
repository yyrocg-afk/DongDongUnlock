package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.7.2 (024): the registry is the single source of truth for the appearance page, so these
 * checks are what keeps a typo in it from silently producing a broken row at runtime.
 */
class SettingsRegistryTest {
    private val items: List<SettingsItem> = SettingsRegistry.sections
        .flatMap { section -> section.groups.flatMap { group -> group.items } }

    @Test
    fun keysAreUnique() {
        val duplicated = items.groupBy { it.key }.filterValues { it.size > 1 }.keys
        assertTrue("duplicated keys: " + duplicated, duplicated.isEmpty())
    }

    @Test
    fun everyItemCanBeRendered() {
        items.forEach { item ->
            val titled = item.titleRes != 0 || item.customId.isNotEmpty()
            assertTrue("item " + item.key + " has no title and no custom block", titled)
            assertTrue("item " + item.key + " span out of range", item.span in 1..2)
            // CUSTOM blocks are composite widgets (radio strips, dialogs, action rows); they
            // need not belong to a reset group, only plain settings do.
            if (item.type != SettingsItemType.CUSTOM) {
                assertNotNull("item " + item.key + " has no reset group", item.resetGroup)
            }
        }
    }

    @Test
    fun appearanceDefaultsMatchStoredDefaults() {
        val byKey = items.associateBy { it.key }
        assertEquals(LockAppearanceSettings.DEFAULT_SHOW_HOME_ICON, byKey.getValue("show_home_icon").defaultValue)
        assertEquals(LockAppearanceSettings.DEFAULT_SCALE, byKey.getValue("icon_scale").defaultValue)
        assertEquals(LockAppearanceSettings.DEFAULT_OPACITY, byKey.getValue("icon_opacity").defaultValue)
        assertEquals(LockAppearanceSettings.DEFAULT_SCALE, byKey.getValue("text_scale").defaultValue)
        assertEquals(LockAppearanceSettings.DEFAULT_OPACITY, byKey.getValue("text_opacity").defaultValue)
        assertEquals(
            LockAppearanceSettings.DEFAULT_BACKGROUND_COLOR,
            byKey.getValue("background_color").defaultValue,
        )
        assertEquals(LockAppearanceSettings.DEFAULT_ICON_COLOR, byKey.getValue("icon_color").defaultValue)
        assertEquals(LockAppearanceSettings.DEFAULT_TEXT_COLOR, byKey.getValue("text_color").defaultValue)
    }

    @Test
    fun paletteSizesMatchTheDesign() {
        assertEquals(14, ColorPalette.BACKGROUND.size)
        assertEquals(18, ColorPalette.FOREGROUND.size)
        // 053: the background grid is three rows of seven named swatches.
        assertTrue(ColorPalette.BACKGROUND.all { it.nameRes != 0 })
        assertEquals(7, ColorPalette.BACKGROUND.take(7).map { it.color }.toSet().size)
    }

    @Test
    fun everySliderDeclaresItsRange() {
        items.filter { it.type == SettingsItemType.SLIDER }.forEach { item ->
            assertTrue("slider " + item.key + " has an empty range", item.minValue < item.maxValue)
        }
    }

    /** 1.7.5 (005): the icon pass must not silently shrink to a couple of rows. */
    @Test
    fun rowsCarryIcons() {
        val iconized = items.filter { it.iconRes != 0 }.map { it.key }.toSet()
        // 1.9.8: 20 → 19。「启动时自动扫描」不再是注册表行——它并进了媒体页「媒体库」卡的
        // SwitchRow（ComposeCustomBlocks.MediaLibraryBlock），ICONS 里的 media_auto_scan 因此
        // 不再对应任何 item。其余行不变，总数仍然卡住，防止哪天有行悄悄掉图标。
        assertEquals(19, iconized.size)
        listOf(
            "app_theme",
            "time_24_hour",
            "animation_enabled",
            "haptic_tiers_enabled",
            "media_enabled",
            "media_playback",
            "volume_percent",
            "input_swap_ab",
        ).forEach { key -> assertTrue("missing icon for " + key, iconized.contains(key)) }
        // Buttons (colour pickers, resets, backup) stay text-only on purpose.
        assertTrue(iconized.none { it.endsWith("_color") || it.endsWith("_reset") })
    }

    @Test
    fun retiredBackgroundsMapToSurvivingSwatches() {
        // 1.9.6 (ID-116 T9): saved colours from the retired seven must not leak into the picker.
        val retired = mapOf(
            0xFFF7C6D9.toInt() to 0xFFEFA7BE.toInt(),
            0xFFC9D6E8.toInt() to 0xFFA8D8F0.toInt(),
            0xFFFFC9A8.toInt() to 0xFFF7C0AE.toInt(),
            0xFFE8B4A0.toInt() to 0xFFEFA7BE.toInt(),
            0xFF2A2A2A.toInt() to 0xFF141416.toInt(),
            0xFFF3EAD8.toInt() to 0xFFFBF3E4.toInt(),
            0xFFB7D3A8.toInt() to 0xFFA8E6CF.toInt(),
        )
        val kept = ColorPalette.BACKGROUND.map { it.color }.toSet()
        retired.forEach { (old, expected) ->
            assertEquals(expected, ColorPalette.migrateBackground(old))
            assertTrue("mapped colour must exist in the palette", kept.contains(expected))
        }
        kept.forEach { assertEquals(it, ColorPalette.migrateBackground(it)) }
        assertEquals(0xFF000000.toInt(), ColorPalette.migrateBackground(0xFF000000.toInt()))
    }

    /** ID-135：三击 START 启动游戏移到高级→实验性；彩蛋开关只在调试包可见。 */
    @Test
    fun gameLaunchMovesToExperimentalAndCelebrationNeedsDebugBuild() {
        val mediaKeys = SettingsRegistry.media
            .flatMap { section -> section.groups }
            .flatMap { group -> group.items }
            .map { it.key }
        assertFalse(mediaKeys.contains("game_launch_enabled"))

        val experimental = SettingsRegistry.advanced
            .first { it.id == "advancedExperimental" }
            .groups
            .flatMap { group -> group.items }
        val gameLaunch = experimental.first { it.key == "game_launch_enabled" }
        assertEquals("media", gameLaunch.resetGroup)
        val celebration = experimental.first { it.key == CelebrationSettings.KEY_ENABLED }

        val debugState = testState(debuggable = true)
        val releaseState = testState(debuggable = false)
        assertTrue(gameLaunch.visibleWhen(debugState))
        assertTrue(gameLaunch.visibleWhen(releaseState))
        assertTrue(celebration.visibleWhen(debugState))
        assertFalse(celebration.visibleWhen(releaseState))
    }

    private fun testState(debuggable: Boolean): SettingsState = SettingsState(
        appearance = LockAppearance(
            backgroundImageUri = null,
            backgroundColor = LockAppearanceSettings.DEFAULT_BACKGROUND_COLOR,
            iconColor = LockAppearanceSettings.DEFAULT_ICON_COLOR,
            textColor = LockAppearanceSettings.DEFAULT_TEXT_COLOR,
            iconScale = LockAppearanceSettings.DEFAULT_SCALE,
            iconOpacity = LockAppearanceSettings.DEFAULT_OPACITY,
            textScale = LockAppearanceSettings.DEFAULT_SCALE,
            textOpacity = LockAppearanceSettings.DEFAULT_OPACITY,
            time24Hour = true,
            showHomeIcon = LockAppearanceSettings.DEFAULT_SHOW_HOME_ICON,
            showBatteryPercent = LockAppearanceSettings.DEFAULT_SHOW_BATTERY_PERCENT,
            dotStyle = LockAppearanceSettings.DEFAULT_DOT_STYLE,
        ),
        behavior = LockBehavior(
            animationEnabled = LockBehaviorSettings.DEFAULT_ANIMATION_ENABLED,
            screenOffSeconds = LockBehaviorSettings.DEFAULT_SCREEN_OFF_SECONDS,
            revealPace = LockBehaviorSettings.DEFAULT_REVEAL_PACE,
            hapticTiersEnabled = LockBehaviorSettings.DEFAULT_HAPTIC_TIERS_ENABLED,
            hapticTierMs = LockBehaviorSettings.DEFAULT_HAPTIC_TIER_MS,
        ),
        media = MediaScreensaverSettings(
            enabled = true,
            coverSeconds = MediaScreensaverSettingsStore.DEFAULT_COVER_SECONDS,
            startDelaySeconds = MediaScreensaverSettingsStore.DEFAULT_START_DELAY_SECONDS,
            keepScreenOn = false,
            blurBackground = MediaScreensaverSettingsStore.DEFAULT_BLUR_BACKGROUND,
            scanlines = false,
            volumePercent = 0,
            playbackMode = MediaScreensaverSettingsStore.DEFAULT_PLAYBACK_MODE,
            fitVideo = false,
            coverFadeMs = 900,
            autoOffSeconds = 60,
            cornerTopLeft = MediaCornerItem.INFO,
            cornerTopRight = MediaCornerItem.LOGO,
            cornerBottomLeft = MediaCornerItem.NONE,
            cornerBottomRight = MediaCornerItem.NONE,
            platformFilter = emptySet(),
        ),
        debuggable = debuggable,
    )
}
