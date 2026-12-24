package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * 1.7.5 (011): the two palettes are pure data, so the unit test can prove what the screenshots
 * cannot — that every colour parses, that the dark mode is not pure black, and that body text
 * keeps a readable contrast on the card and on the canvas.
 */
class UiPaletteTest {
    private fun channels(hex: String): Triple<Int, Int, Int> {
        // #RRGGBB, or #AARRGGBB for the scrims; the alpha is validated, not used.
        require((hex.length == 7 || hex.length == 9) && hex[0] == '#') { "not a hex colour: $hex" }
        val value = hex.substring(1).toLong(16)
        return Triple(((value shr 16) and 0xFF).toInt(), ((value shr 8) and 0xFF).toInt(), (value and 0xFF).toInt())
    }

    private fun luminance(hex: String): Double {
        fun channel(raw: Int): Double {
            val c = raw / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        val (r, g, b) = channels(hex)
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }

    private fun contrast(a: String, b: String): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun everyColour(palette: UiPalette.Palette): List<String> = listOf(
        palette.canvas, palette.warnSurface, palette.muted, palette.text, palette.body,
        palette.bodyStrong, palette.chip, palette.chipLabel, palette.accent, palette.workspace,
        palette.rail, palette.railOff, palette.navSelected, palette.primary, palette.primaryDark,
        palette.primarySoft, palette.track, palette.border, palette.offText, palette.statusOnText,
        palette.statusOnBg, palette.statusOffText, palette.surface, palette.helpMark,
        palette.helpMarkText, palette.hintBg, palette.focusGlow,
    )

    @Test
    fun everyColourIsAHexColour() {
        for (palette in listOf(UiPalette.LIGHT, UiPalette.DARK)) {
            for (colour in everyColour(palette)) {
                channels(colour)
            }
        }
    }

    @Test
    fun darkModeIsNotPureBlackAndKeepsCardsApartFromTheCanvas() {
        assertNotEquals("#000000", UiPalette.DARK.canvas)
        assertTrue(contrast(UiPalette.DARK.canvas, UiPalette.DARK.surface) > 1.05)
        assertTrue(contrast(UiPalette.LIGHT.canvas, UiPalette.LIGHT.surface) > 1.05)
    }

    @Test
    fun bodyTextStaysReadableInBothModes() {
        for (palette in listOf(UiPalette.LIGHT, UiPalette.DARK)) {
            assertTrue(
                "text on card",
                contrast(palette.text, palette.surface) >= 4.5,
            )
            assertTrue(
                "body text on canvas",
                contrast(palette.body, palette.canvas) >= 4.5,
            )
        }
    }

    @Test
    fun themeModeParsesAndSavesTheThreeModes() {
        assertEquals(ThemeMode.DARK, ThemeMode.parse("dark"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.parse("light"))
        assertEquals(ThemeMode.FOLLOW_SYSTEM, ThemeMode.parse("system"))
        assertEquals(ThemeMode.FOLLOW_SYSTEM, ThemeMode.parse(null))
        assertEquals(ThemeMode.FOLLOW_SYSTEM, ThemeMode.parse("nonsense"))
    }

    @Test
    fun followSystemRidesTheSystemFlag() {
        assertTrue(ThemeMode.isDark(ThemeMode.FOLLOW_SYSTEM, systemNight = true))
        assertFalse(ThemeMode.isDark(ThemeMode.FOLLOW_SYSTEM, systemNight = false))
        assertFalse(ThemeMode.isDark(ThemeMode.LIGHT, systemNight = true))
        assertTrue(ThemeMode.isDark(ThemeMode.DARK, systemNight = false))
    }
}
