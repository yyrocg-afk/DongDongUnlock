package com.dongdong.unlock

/**
 * 1.7.5 (011): the settings window keeps one semantic palette.
 *
 * Every call site already wrote `Color.parseColor(Tokens.X)`, so switching modes only rewrites
 * these hex strings before the view tree is built. The Activity is recreated when the mode
 * changes, so a cached TextView can never keep a colour from the other palette.
 */
internal object Tokens {
    var CANVAS = "#F5F7FB"
    var WARN_SURFACE = "#FEF3C7"
    var MUTED = "#6B7280"
    var TEXT = "#111827"
    var BODY = "#4B5563"
    var BODY_STRONG = "#374151"
    var CHIP = "#F1F5FD"
    var CHIP_LABEL = "#64748B"
    var ACCENT = "#2563EB"
    var WORKSPACE = "#F4F6FA"
    var RAIL = "#EBF0F7"
    var RAIL_OFF = "#42526B"
    var NAV_SELECTED = "#3B6EF6"
    var PRIMARY = "#4C7DFF"
    var PRIMARY_DARK = "#244AA5"
    var PRIMARY_SOFT = "#B8C8F5"
    var TRACK = "#D1D5DB"
    var BORDER = "#E5E7EB"
    var OFF_TEXT = "#9CA3AF"
    var STATUS_ON_TEXT = "#15803D"
    var STATUS_ON_BG = "#DCFCE7"
    var STATUS_OFF_TEXT = "#B45309"

    // 1.7.5 (011): card and control surfaces used to be Color.WHITE, which cannot follow a theme.
    var SURFACE = "#FFFFFF"
    // 1.8.1 / ID-090: the card draws its own soft shadow instead of using elevation.
    var CARD_SHADOW = "#1F2A44"
    var CARD_INNER_STROKE = "#EFF1F5"
    var HELP_MARK = "#CBD5E1"
    var HELP_MARK_TEXT = "#374151"
    var HINT_BG = "#CC0F172A"
    var FOCUS_GLOW = "#334C7DFF"
}

internal object UiPalette {
    /** ID-019: 可启动帧上 ▶ 与脉冲的暖色强调（琥珀色），锁屏与设置页共用。 */
    val GAME_LAUNCH_ACCENT: Int = 0xFFFFB74D.toInt()

    /** One complete palette. Kept as a data class so a test can compare light and dark key by key. */
    internal data class Palette(
        val canvas: String,
        val warnSurface: String,
        val muted: String,
        val text: String,
        val body: String,
        val bodyStrong: String,
        val chip: String,
        val chipLabel: String,
        val accent: String,
        val workspace: String,
        val rail: String,
        val railOff: String,
        val navSelected: String,
        val primary: String,
        val primaryDark: String,
        val primarySoft: String,
        val track: String,
        val border: String,
        val offText: String,
        val statusOnText: String,
        val statusOnBg: String,
        val statusOffText: String,
        val surface: String,
        val cardShadow: String,
        val cardInnerStroke: String,
        val helpMark: String,
        val helpMarkText: String,
        val hintBg: String,
        val focusGlow: String,
    )

    internal val LIGHT = Palette(
        canvas = "#F5F7FB",
        warnSurface = "#FEF3C7",
        muted = "#6B7280",
        text = "#111827",
        body = "#4B5563",
        bodyStrong = "#374151",
        chip = "#F1F5FD",
        chipLabel = "#64748B",
        accent = "#2563EB",
        workspace = "#F4F6FA",
        rail = "#EBF0F7",
        railOff = "#42526B",
        navSelected = "#3B6EF6",
        primary = "#4C7DFF",
        primaryDark = "#244AA5",
        primarySoft = "#B8C8F5",
        track = "#D1D5DB",
        border = "#E5E7EB",
        offText = "#9CA3AF",
        statusOnText = "#15803D",
        statusOnBg = "#DCFCE7",
        statusOffText = "#B45309",
        surface = "#FFFFFF",
        cardShadow = "#1F2A44",
        cardInnerStroke = "#EFF1F5",
        helpMark = "#CBD5E1",
        helpMarkText = "#374151",
        hintBg = "#CC0F172A",
        focusGlow = "#334C7DFF",
    )

    /**
     * Deep blue-grey instead of pure black: the KPA panel washes black out, and the cards need to
     * stay distinguishable from the canvas at 640p.
     */
    internal val DARK = Palette(
        canvas = "#0F1520",
        warnSurface = "#3A2E18",
        muted = "#9AA6B8",
        text = "#E8EDF5",
        body = "#C3CBD8",
        bodyStrong = "#D6DDE8",
        chip = "#232B3B",
        chipLabel = "#93A1B5",
        accent = "#6C9BFF",
        workspace = "#0B0F16",
        rail = "#141B26",
        railOff = "#A9B6CC",
        navSelected = "#3B6EF6",
        primary = "#6C9BFF",
        primaryDark = "#A9C1FF",
        primarySoft = "#3A4E86",
        track = "#3A4356",
        border = "#2C3444",
        offText = "#6F7B8F",
        statusOnText = "#6EE7A0",
        statusOnBg = "#14351F",
        statusOffText = "#F0B45E",
        surface = "#1B2130",
        cardShadow = "#000000",
        cardInnerStroke = "#3A4356",
        helpMark = "#3A4356",
        helpMarkText = "#D6DDE8",
        hintBg = "#CC0F172A",
        focusGlow = "#4D8FB4FF",
    )

    fun of(dark: Boolean): Palette = if (dark) DARK else LIGHT

    fun apply(dark: Boolean) {
        val palette = of(dark)
        Tokens.CANVAS = palette.canvas
        Tokens.WARN_SURFACE = palette.warnSurface
        Tokens.MUTED = palette.muted
        Tokens.TEXT = palette.text
        Tokens.BODY = palette.body
        Tokens.BODY_STRONG = palette.bodyStrong
        Tokens.CHIP = palette.chip
        Tokens.CHIP_LABEL = palette.chipLabel
        Tokens.ACCENT = palette.accent
        Tokens.WORKSPACE = palette.workspace
        Tokens.RAIL = palette.rail
        Tokens.RAIL_OFF = palette.railOff
        Tokens.NAV_SELECTED = palette.navSelected
        Tokens.PRIMARY = palette.primary
        Tokens.PRIMARY_DARK = palette.primaryDark
        Tokens.PRIMARY_SOFT = palette.primarySoft
        Tokens.TRACK = palette.track
        Tokens.BORDER = palette.border
        Tokens.OFF_TEXT = palette.offText
        Tokens.STATUS_ON_TEXT = palette.statusOnText
        Tokens.STATUS_ON_BG = palette.statusOnBg
        Tokens.STATUS_OFF_TEXT = palette.statusOffText
        Tokens.SURFACE = palette.surface
        Tokens.CARD_SHADOW = palette.cardShadow
        Tokens.CARD_INNER_STROKE = palette.cardInnerStroke
        Tokens.HELP_MARK = palette.helpMark
        Tokens.HELP_MARK_TEXT = palette.helpMarkText
        Tokens.HINT_BG = palette.hintBg
        Tokens.FOCUS_GLOW = palette.focusGlow
    }
}
