package com.dongdong.unlock

import android.content.Context
import android.content.SharedPreferences

/**
 * 1.8.3 / ID-074: which way the three unlock dots fill in as the triple-press progresses.
 */
internal enum class DotStyle {
    /** ○ ○ ○ → ● ● ● (the behaviour that shipped up to 1.8.2). */
    HOLLOW_FILL,

    /** ● ● ● → ○ ○ ○, the reverse order requested in ID-074. */
    FILL_HOLLOW,
}

/**
 * 1.8.8 / ID-074 ②: the glyph the three dots are drawn with. Geometry and stepping are shared,
 * so this only changes what each dot looks like.
 */
internal enum class DotShape {
    CIRCLE,
    STAR,
    TRIANGLE,
    SQUARE,
}

/**
 * 1.9.7 (057): how the star centre icon takes its two colours.
 *
 * The house it replaced was a single-colour glyph, so the icon colour was the whole story. The
 * star is a two-tone drawing (warm fill, dark outline): [ORIGINAL] keeps the artwork's own inks,
 * [FOLLOW] paints the outline with the user's icon colour, and [MONO] paints the whole glyph with
 * it, which is what the old house effectively looked like.
 */
internal enum class IconColorMode {
    ORIGINAL,
    FOLLOW,
    MONO,
}

/**
 * Debug-only: which glyph the centre lock-screen icon draws.
 *
 * The 1.9.7 star replaced the 1.7 house; keep the old shape reachable behind an advanced-page
 * switch until the artwork is signed off. Remove this enum together with the debug row before
 * release.
 */
internal enum class LockIconShape {
    STAR,
    HOUSE,
}

/** 1.8.8 (074② / Q3=A): the dots follow the text colour until one of their own is picked. */
internal const val DOT_COLOR_FOLLOW_TEXT = -1

internal fun DotShape.toViewShape(): DotProgressView.Shape = when (this) {
    DotShape.CIRCLE -> DotProgressView.Shape.CIRCLE
    DotShape.STAR -> DotProgressView.Shape.STAR
    DotShape.TRIANGLE -> DotProgressView.Shape.TRIANGLE
    DotShape.SQUARE -> DotProgressView.Shape.SQUARE
}

internal fun LockAppearance.dotColorOr(textColor: Int): Int =
    if (dotColor == DOT_COLOR_FOLLOW_TEXT) textColor else dotColor

internal data class LockAppearance(
    val backgroundImageUri: String?,
    val backgroundColor: Int,
    val iconColor: Int,
    val textColor: Int,
    val iconScale: Int,
    val iconOpacity: Int,
    val textScale: Int,
    val textOpacity: Int,
    val time24Hour: Boolean,
    val showHomeIcon: Boolean,
    val showHomeText: Boolean = true,
    val showBatteryPercent: Boolean,
    val dotStyle: DotStyle,
    val dotShape: DotShape = DotShape.CIRCLE,
    val dotColor: Int = DOT_COLOR_FOLLOW_TEXT,
    val iconColorMode: IconColorMode = IconColorMode.MONO,
    val iconShape: LockIconShape = LockIconShape.HOUSE,
    /**
     * 背景色来自「自定义」还是色板预设。颜色值本身不足以区分：自定义完全可以调成和某个
     * 预设一模一样的 ARGB。背景页据此只让一个入口显示选中内环，并决定显示色名还是 #RRGGBB。
     */
    val backgroundCustomColor: Boolean = false,
)

internal object LockAppearanceSettings {
    // 2026-12-13（用户拍板）：背景默认色从纯黑改成色板里的「传承灰」，新装与「恢复默认」
    // 都落到这一格；老用户已经存下的黑背景不受影响（只在没有存过值时才用这个默认）。
    const val DEFAULT_BACKGROUND_COLOR = 0xFF8A8A85.toInt()
    const val DEFAULT_ICON_COLOR = 0xFFE8E8E8.toInt()
    const val DEFAULT_TEXT_COLOR = 0xFFE8E8E8.toInt()

    const val MIN_SCALE = 50
    const val MAX_SCALE = 150
    const val DEFAULT_SCALE = 100

    const val MIN_OPACITY = 0
    const val MAX_OPACITY = 100
    const val DEFAULT_OPACITY = 100
    const val DEFAULT_SHOW_HOME_ICON = true
    const val DEFAULT_SHOW_HOME_TEXT = true
    const val DEFAULT_SHOW_BATTERY_PERCENT = true
    val DEFAULT_DOT_STYLE = DotStyle.HOLLOW_FILL
    val DEFAULT_DOT_SHAPE = DotShape.CIRCLE
    val DEFAULT_ICON_COLOR_MODE = IconColorMode.MONO
    val DEFAULT_ICON_SHAPE = LockIconShape.HOUSE

    private const val PREFERENCES_NAME = "lock_appearance"
    private const val KEY_BACKGROUND_IMAGE_URI = "background_image_uri"
    private const val KEY_BACKGROUND_COLOR = "background_color"
    private const val KEY_BACKGROUND_COLOR_CUSTOM = "background_color_custom"
    private const val KEY_ICON_COLOR = "icon_color"
    private const val KEY_TEXT_COLOR = "text_color"
    private const val KEY_ICON_SCALE = "icon_scale"
    private const val KEY_ICON_OPACITY = "icon_opacity"
    private const val KEY_TEXT_SCALE = "text_scale"
    private const val KEY_TEXT_OPACITY = "text_opacity"
    private const val KEY_TIME_24_HOUR = "time_24_hour"
    private const val KEY_SHOW_HOME_ICON = "show_home_icon"
    private const val KEY_SHOW_HOME_TEXT = "show_home_text"
    private const val KEY_SHOW_BATTERY_PERCENT = "show_battery_percent"
    private const val KEY_DOT_STYLE = "dot_style"
    private const val KEY_DOT_SHAPE = "dot_shape"
    private const val KEY_DOT_COLOR = "dot_color"
    private const val KEY_ICON_COLOR_MODE = "icon_color_mode"
    private const val KEY_ICON_SHAPE = "icon_shape"

    fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): LockAppearance {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val backgroundColor = ColorPalette.migrateBackground(
            preferences.getInt(KEY_BACKGROUND_COLOR, DEFAULT_BACKGROUND_COLOR),
        )
        // 旧版本只存颜色值：不在色板里的颜色一定是自定义。正好撞了预设色的旧自定义当时
        // 本来就会被当成预设展示，没有额外信息可恢复；新写入的条目带显式来源标记。
        val backgroundCustomColor = if (preferences.contains(KEY_BACKGROUND_COLOR_CUSTOM)) {
            preferences.getBoolean(KEY_BACKGROUND_COLOR_CUSTOM, false)
        } else {
            ColorPalette.backgroundNameRes(backgroundColor) == 0
        }
        return LockAppearance(
            backgroundImageUri = preferences.getString(KEY_BACKGROUND_IMAGE_URI, null),
            // 1.9.6 (ID-116 T9): the palette lost seven near-duplicate colours; a saved value from
            // one of them falls back to the closest survivor here, so the picker always shows a
            // name and the lock screen keeps a sane colour.
            backgroundColor = backgroundColor,
            iconColor = preferences.getInt(KEY_ICON_COLOR, DEFAULT_ICON_COLOR),
            textColor = preferences.getInt(KEY_TEXT_COLOR, DEFAULT_TEXT_COLOR),
            iconScale = preferences.getInt(KEY_ICON_SCALE, DEFAULT_SCALE)
                .coerceIn(MIN_SCALE, MAX_SCALE),
            iconOpacity = preferences.getInt(KEY_ICON_OPACITY, DEFAULT_OPACITY)
                .coerceIn(MIN_OPACITY, MAX_OPACITY),
            textScale = preferences.getInt(KEY_TEXT_SCALE, DEFAULT_SCALE)
                .coerceIn(MIN_SCALE, MAX_SCALE),
            textOpacity = preferences.getInt(KEY_TEXT_OPACITY, DEFAULT_OPACITY)
                .coerceIn(MIN_OPACITY, MAX_OPACITY),
            time24Hour = preferences.getBoolean(KEY_TIME_24_HOUR, false),
            showHomeIcon = preferences.getBoolean(KEY_SHOW_HOME_ICON, DEFAULT_SHOW_HOME_ICON),
            showHomeText = preferences.getBoolean(KEY_SHOW_HOME_TEXT, DEFAULT_SHOW_HOME_TEXT),
            showBatteryPercent = preferences.getBoolean(
                KEY_SHOW_BATTERY_PERCENT,
                DEFAULT_SHOW_BATTERY_PERCENT,
            ),
            // 1.9.8: the style picker was removed; the pre-lock hint always goes hollow → solid.
            dotStyle = DotStyle.HOLLOW_FILL,
            dotShape = preferences.getString(KEY_DOT_SHAPE, null)
                ?.let { stored -> DotShape.entries.firstOrNull { it.name == stored } }
                ?: DEFAULT_DOT_SHAPE,
            dotColor = preferences.getInt(KEY_DOT_COLOR, DOT_COLOR_FOLLOW_TEXT),
            // 1.9.8: the colouring picker was removed; the icon always uses the selected icon
            // colour (the old "mono" mode).
            iconColorMode = IconColorMode.MONO,
            // 1.9.8: 形状只有调试页能改；release 包固定房子，免得调试留下的星形一直生效。
            iconShape = if (context.isDebuggable()) {
                preferences.getString(KEY_ICON_SHAPE, null)
                    ?.let { stored -> LockIconShape.entries.firstOrNull { it.name == stored } }
                    ?: DEFAULT_ICON_SHAPE
            } else {
                LockIconShape.HOUSE
            },
            backgroundCustomColor = backgroundCustomColor,
        )
    }

    fun setBackgroundImageUri(context: Context, uri: String?) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .apply {
                if (uri == null) {
                    remove(KEY_BACKGROUND_IMAGE_URI)
                } else {
                    putString(KEY_BACKGROUND_IMAGE_URI, uri)
                    // 照片只盖住纯色，不替用户改选中的背景色/来源。锁屏根层始终纯黑，
                    // 照片/纯色各自由独立背景层做揭幕动画（见 UnlockAccessibilityService）；
                    // 以前这里把颜色覆写成灰，导致照片上仍选中传承灰，慢速揭屏也会先露灰。
                }
            }
            .apply()
    }

    /**
     * 0xFF8A8A85 之类的色值可能既是预设又是自定义调出来的颜色，所以来源由入口显式传入。
     * 备份/旧调用不传时按是否在色板内推断；预设写回时也走色板迁移。
     */
    fun setBackgroundColor(
        context: Context,
        color: Int,
        custom: Boolean = ColorPalette.backgroundNameRes(color) == 0,
    ) {
        val storedColor = if (custom) color else ColorPalette.migrateBackground(color)
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            // Picking a preset colour is an explicit "use a colour, not a photo" action.
            // Without dropping the image URI the photo keeps covering the selected colour.
            .putInt(KEY_BACKGROUND_COLOR, storedColor)
            .putBoolean(KEY_BACKGROUND_COLOR_CUSTOM, custom)
            .remove(KEY_BACKGROUND_IMAGE_URI)
            .apply()
    }

    fun setIconColorMode(context: Context, mode: IconColorMode) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putString(KEY_ICON_COLOR_MODE, mode.name)
            .apply()
    }

    /** Debug-only; remove with the advanced-page switch before release. */
    fun setIconShape(context: Context, shape: LockIconShape) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putString(KEY_ICON_SHAPE, shape.name)
            .apply()
    }

    fun setIconColor(context: Context, color: Int) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putInt(KEY_ICON_COLOR, color)
            .apply()
    }

    fun setTextColor(context: Context, color: Int) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putInt(KEY_TEXT_COLOR, color)
            .apply()
    }

    fun setIconScale(context: Context, scale: Int) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putInt(KEY_ICON_SCALE, scale.coerceIn(MIN_SCALE, MAX_SCALE))
            .apply()
    }

    fun setIconOpacity(context: Context, opacity: Int) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putInt(KEY_ICON_OPACITY, opacity.coerceIn(MIN_OPACITY, MAX_OPACITY))
            .apply()
    }

    fun setTextScale(context: Context, scale: Int) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putInt(KEY_TEXT_SCALE, scale.coerceIn(MIN_SCALE, MAX_SCALE))
            .apply()
    }

    fun setTextOpacity(context: Context, opacity: Int) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putInt(KEY_TEXT_OPACITY, opacity.coerceIn(MIN_OPACITY, MAX_OPACITY))
            .apply()
    }

    fun setTime24Hour(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putBoolean(KEY_TIME_24_HOUR, enabled)
            .apply()
    }

    /**
     * 1.5b §⑤: the centre circle-house icon gets a real switch. Turning the icon opacity to zero
     * was the documented workaround, but it leaves an invisible view in the layer tree and the
     * dots/hint never move up to use the space.
     */
    /** 中央两行提示文字（连按提示 + 或滑动解锁）的显示开关。 */
    fun setShowHomeText(context: Context, show: Boolean) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putBoolean(KEY_SHOW_HOME_TEXT, show)
            .apply()
    }

    fun setShowHomeIcon(context: Context, show: Boolean) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putBoolean(KEY_SHOW_HOME_ICON, show)
            .apply()
    }

    /** 1.8.3 / ID-073: hide the percentage digits but keep the battery glyph. */
    fun setShowBatteryPercent(context: Context, show: Boolean) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putBoolean(KEY_SHOW_BATTERY_PERCENT, show)
            .apply()
    }

    /** 1.8.3 / ID-074: which order the three unlock dots fill in. */
    fun setDotStyle(context: Context, style: DotStyle) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putString(KEY_DOT_STYLE, style.name)
            .apply()
    }

    /** 1.8.8 / ID-074 ②: circle or star glyph for the three dots. */
    fun setDotShape(context: Context, shape: DotShape) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putString(KEY_DOT_SHAPE, shape.name)
            .apply()
    }

    /** 1.8.8 (074② / Q3=A): [DOT_COLOR_FOLLOW_TEXT] means "use the text colour". */
    fun setDotColor(context: Context, color: Int) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .apply {
                if (color == DOT_COLOR_FOLLOW_TEXT) remove(KEY_DOT_COLOR)
                else putInt(KEY_DOT_COLOR, color)
            }
            .apply()
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .clear()
            .apply()
    }
}

/** 调试用开关只在可调试构建里出现（release 包不显示）。 */
private fun Context.isDebuggable(): Boolean =
    (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
