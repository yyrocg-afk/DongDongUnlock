package com.dongdong.unlock

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * 1.7.2 (024): the settings pages are described here instead of being hand-assembled in
 * createContentView. Adding an option is one entry in a group plus its strings; the renderer
 * owns rows, visibility, resets and the colour dialog.
 */
internal enum class SettingsItemType { SWITCH, SLIDER, COLOR, ACTION, CUSTOM }

/** Snapshot handed to visibleWhen: a row may depend on any of the three preference files. */
internal data class SettingsState(
    val appearance: LockAppearance,
    val behavior: LockBehavior,
    val media: MediaScreensaverSettings,
    /** ID-135: 调试包（FLAG_DEBUGGABLE）才显示彩蛋开关；正式版/非调试测试包隐藏。 */
    val debuggable: Boolean = true,
)

internal data class SettingsItem(
    val key: String,
    val type: SettingsItemType,
    val titleRes: Int = 0,
    /** 1.7.5 (005): 24 dp leading icon; 0 keeps the row text-only. */
    val iconRes: Int = 0,
    val summaryRes: Int = 0,
    val helpRes: Int = 0,
    val minValue: Int = 0,
    val maxValue: Int = 100,
    val suffixRes: Int = 0,
    val span: Int = 1,
    val resetGroup: String? = null,
    val defaultValue: Any? = null,
    val palette: List<PaletteSwatch> = emptyList(),
    val visibleWhen: (SettingsState) -> Boolean = { true },
    /** 1.7.2: a row can stay in place and be greyed out instead of disappearing. */
    val enabledWhen: (SettingsState) -> Boolean = { true },
    val read: (Context) -> Any? = { null },
    val write: (Context, Any?) -> Unit = { _, _ -> },
    val customId: String = "",
    /**
     * 1.9.8（行为页两栏）：并排成两栏时开关行可用宽度只剩半张卡，标题列再被开关和问号挤掉
     * 一百多 dp，说明文字（尤其英文）会被 maxLines=2 截断。置 true 让说明落到开关下方、按整栏
     * 宽度排版。默认仍是右侧说明，其余页面的观感不变。
     */
    val summaryBelow: Boolean = false,
    /**
     * 1.9.8（四角卡）：同一张卡里连排三条滑杆时，默认行距（上下各 6 dp + 标题下 6 dp）会把卡片
     * 撑得比上面的预览框还长。置 true 收成紧凑行距（上下各 2 dp、滑轨高度 30 dp）。
     */
    val dense: Boolean = false,
)

internal data class SettingsGroup(
    val id: String,
    val titleRes: Int,
    val items: List<SettingsItem>,
    val collapsible: Boolean = false,
    /**
     * 1.9.8（高级页重构）：卡片有卡头时组名默认不显示（同一句话不叠两遍）。但「备份与诊断」这类
     * 合卡里，两个组是不同的事，组名本身是分区信息而不是重复，置 true 让它照常显示。
     */
    val showGroupTitle: Boolean = false,
    /**
     * 1.9.8（行为页一屏化，工单③）：相邻的 sideBySide 组在宽屏上并排成两栏、中间一条 1dp 分隔线，
     * 窄屏（手机单列）自动退回上下堆叠。只为「行为」页这种两组都很短、又要一屏装下的场景准备，
     * 其余页面的组一律保持上下堆叠。
     */
    val sideBySide: Boolean = false,
)

internal data class SettingsSection(
    val id: String,
    val titleRes: Int,
    /**
     * 1.9.8 设置页重构（用户拍板方案 A）：四页统一「16sp 卡头 + 24dp 徽章」这一套语言。外观页
     * 一直有卡头，其余三页把组标签当标题用、卡片本身无头，于是同一套 token 在三页上无处落地。
     * 组标签升级为卡头后，卡内不再重复组名。
     */
    val titleIconRes: Int = 0,
    val summaryRes: Int = 0,
    /**
     * 1.9.8 帮助气泡（用户「老界面上有很多问号提示，现在看不到了」）：整张卡只有一段总说明的
     * （内容页的播放说明、四角、震感），把「?」放在卡头右侧；行级的提示走 `SettingsItem.helpRes`。
     */
    val helpRes: Int = 0,
    val groups: List<SettingsGroup>,
    val span: Int = 1,
    /** 1.7.2: a card that only makes sense with the master switch on. */
    val visibleWhen: (SettingsState) -> Boolean = { true },
    /**
     * 1.9.2 (ID-111): the card is deliberately half a row. The renderer promotes a card to a full
     * row when its summary wraps four times, which is right for a long paragraph and wrong for a
     * card that only pairs with its neighbour on purpose (media corners + playback rhythm).
     */
    val spanLocked: Boolean = false,
)

internal object SettingsRegistry {
    /** Custom blocks are built by MainActivity and placed by a registry entry, never hard-coded. */
    const val CUSTOM_APPEARANCE_WALLPAPER = "appearance.wallpaper"

    /** 1.7.5 (011): the three-mode theme chooser; 1.8.2 (069) moved it to the advanced page. */
    const val CUSTOM_SETTINGS_THEME = "appearance.theme"

    /** 1.8.3 (091): the idle-timeout explainer card, moved from the behaviour page. */
    const val CUSTOM_APPEARANCE_SCREEN_OFF_NOTE = "appearance.screenOffNote"

    /** 1.8.3 (074): the two-segment chooser for how the three unlock dots fill in. */
    const val CUSTOM_APPEARANCE_DOT_STYLE = "appearance.dotStyle"

    /** 1.8.8 (074②): circle / star picker for the unlock dots. */
    const val CUSTOM_APPEARANCE_DOT_SHAPE = "appearance.dotShape"

    /** 1.9.7 (057): three ink pairs for the new star glyph. */
    const val CUSTOM_APPEARANCE_ICON_COLOR_MODE = "appearance.iconColorMode"

    /**
     * 1.7.5 (005): one icon per row, looked up by key so the many SettingsItem(...) call sites stay
     * untouched. Rows that are buttons (colour pickers, resets, backups) are already visually
     * distinct and get none.
     */
    private val ICONS: Map<String, Int> = mapOf(
        "app_theme" to R.drawable.ic_theme,
        "time_24_hour" to R.drawable.ic_clock,
        "icon_scale" to R.drawable.ic_resize,
        "icon_opacity" to R.drawable.ic_opacity,
        "text_scale" to R.drawable.ic_text,
        "text_opacity" to R.drawable.ic_text,
        "animation_enabled" to R.drawable.ic_motion,
        "haptic_tiers_enabled" to R.drawable.ic_vibrate,
        "screen_off_seconds" to R.drawable.ic_timer,
        "media_enabled" to R.drawable.ic_film,
        "media_auto_scan" to R.drawable.ic_film,
        "media_playback" to R.drawable.ic_play,
        "cover_seconds" to R.drawable.ic_timer,
        "start_delay_seconds" to R.drawable.ic_timer,
        "cover_fade_ms" to R.drawable.ic_motion,
        "volume_percent" to R.drawable.ic_volume,
        "keep_screen_on" to R.drawable.ic_timer,
        "blur_background" to R.drawable.ic_opacity,
        "fit_video" to R.drawable.ic_resize,
        "input_swap_ab" to R.drawable.ic_swap,
    )

    private fun SettingsSection.withIcons(): SettingsSection = copy(
        groups = groups.map { group ->
            group.copy(
                items = group.items.map { item ->
                    if (item.iconRes != 0) item else item.copy(iconRes = ICONS[item.key] ?: 0)
                },
            )
        },
    )

    val appearance = SettingsSection(
        id = "appearance",
        titleRes = R.string.appearance_title,
        summaryRes = R.string.appearance_summary,
        groups = listOf(
            // 1.8.2 (069): the settings window's own theme moved to the advanced page, so this
            // page is only about the lock screen.
            // 031: the everyday options come first, every colour lives in the collapsed group.
            SettingsGroup(
                id = "wallpaper",
                titleRes = R.string.background_title,
                items = listOf(
                    SettingsItem(
                        key = "background_image",
                        type = SettingsItemType.CUSTOM,
                        customId = CUSTOM_APPEARANCE_WALLPAPER,
                        span = 2,
                        resetGroup = "appearance",
                    ),
                    // 1.8.3 (075): every colour now lives with the thing it colours, so the
                    // collapsed "颜色" group is gone and the background swatch sits under the photo.
                    SettingsItem(
                        key = "background_color",
                        type = SettingsItemType.COLOR,
                        titleRes = R.string.background_color_value,
                        defaultValue = LockAppearanceSettings.DEFAULT_BACKGROUND_COLOR,
                        palette = ColorPalette.BACKGROUND,
                        resetGroup = "appearance",
                        read = { LockAppearanceSettings.load(it).backgroundColor },
                        write = { context, value ->
                            LockAppearanceSettings.setBackgroundColor(context, value as Int, custom = false)
                            // 1.8.2 (072): a solid colour has to replace the photo, otherwise the
                            // photo keeps covering it and the pick looks broken. Dropping the
                            // persisted read permission also keeps the provider list from growing.
                            LockAppearanceSettings.load(context).backgroundImageUri?.let { old ->
                                try {
                                    context.contentResolver.releasePersistableUriPermission(
                                        Uri.parse(old),
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                    )
                                } catch (_: SecurityException) {
                                    // The provider may already have revoked the permission.
                                }
                                LockAppearanceSettings.setBackgroundImageUri(context, null)
                            }
                        },
                    ),
                ),
            ),
            SettingsGroup(
                id = "time",
                titleRes = R.string.time_display_title,
                items = listOf(
                    SettingsItem(
                        key = "time_24_hour",
                        type = SettingsItemType.SWITCH,
                        titleRes = R.string.time_24_hour_title,
                        summaryRes = R.string.time_24_hour_summary,
                        defaultValue = false,
                        resetGroup = "appearance",
                        read = { LockAppearanceSettings.load(it).time24Hour },
                        write = { context, value ->
                            LockAppearanceSettings.setTime24Hour(context, value == true)
                        },
                    ),
                    // 1.8.3 (073): hide the digits, keep the battery glyph.
                    SettingsItem(
                        key = "show_battery_percent",
                        type = SettingsItemType.SWITCH,
                        titleRes = R.string.show_battery_percent_title,
                        summaryRes = R.string.show_battery_percent_summary,
                        defaultValue = LockAppearanceSettings.DEFAULT_SHOW_BATTERY_PERCENT,
                        resetGroup = "appearance",
                        read = { LockAppearanceSettings.load(it).showBatteryPercent },
                        write = { context, value ->
                            LockAppearanceSettings.setShowBatteryPercent(context, value == true)
                        },
                    ),
                    // 1.8.3 (091): the idle timer moved here from the behaviour page — it is a
                    // time setting, and the data still lives in LockBehaviorSettings.
                    SettingsItem(
                        key = "screen_off_seconds",
                        type = SettingsItemType.SLIDER,
                        titleRes = R.string.screen_off_timeout_label,
                        minValue = LockBehaviorSettings.MIN_SCREEN_OFF_SECONDS,
                        maxValue = LockBehaviorSettings.MAX_SCREEN_OFF_SECONDS,
                        defaultValue = LockBehaviorSettings.DEFAULT_SCREEN_OFF_SECONDS,
                        suffixRes = R.string.seconds_value,
                        helpRes = R.string.help_two_timers_body,
                        resetGroup = "appearance",
                        read = { LockBehaviorSettings.load(it).screenOffSeconds },
                        write = { context, value ->
                            LockBehaviorSettings.setScreenOffSeconds(context, value as Int)
                        },
                    ),
                    SettingsItem(
                        key = "screen_off_note",
                        type = SettingsItemType.CUSTOM,
                        customId = CUSTOM_APPEARANCE_SCREEN_OFF_NOTE,
                        resetGroup = "appearance",
                    ),
                ),
            ),
            SettingsGroup(
                id = "icon",
                titleRes = R.string.icon_style_title,
                items = listOf(
                    SettingsItem(
                        key = "show_home_icon",
                        type = SettingsItemType.SWITCH,
                        titleRes = R.string.icon_visible_title,
                        summaryRes = R.string.icon_visible_summary,
                        defaultValue = LockAppearanceSettings.DEFAULT_SHOW_HOME_ICON,
                        resetGroup = "appearance",
                        read = { LockAppearanceSettings.load(it).showHomeIcon },
                        write = { context, value ->
                            LockAppearanceSettings.setShowHomeIcon(context, value == true)
                        },
                    ),
                    SettingsItem(
                        key = "icon_scale",
                        type = SettingsItemType.SLIDER,
                        titleRes = R.string.icon_size_label,
                        minValue = LockAppearanceSettings.MIN_SCALE,
                        maxValue = LockAppearanceSettings.MAX_SCALE,
                        defaultValue = LockAppearanceSettings.DEFAULT_SCALE,
                        resetGroup = "appearance",
                        visibleWhen = { it.appearance.showHomeIcon },
                        read = { LockAppearanceSettings.load(it).iconScale },
                        write = { context, value ->
                            LockAppearanceSettings.setIconScale(context, value as Int)
                        },
                    ),
                    SettingsItem(
                        key = "icon_opacity",
                        type = SettingsItemType.SLIDER,
                        titleRes = R.string.icon_opacity_label,
                        minValue = LockAppearanceSettings.MIN_OPACITY,
                        maxValue = LockAppearanceSettings.MAX_OPACITY,
                        defaultValue = LockAppearanceSettings.DEFAULT_OPACITY,
                        resetGroup = "appearance",
                        visibleWhen = { it.appearance.showHomeIcon },
                        read = { LockAppearanceSettings.load(it).iconOpacity },
                        write = { context, value ->
                            LockAppearanceSettings.setIconOpacity(context, value as Int)
                        },
                    ),
                    // 1.8.3 (075 A): the icon colour belongs to the icon group.
                    SettingsItem(
                        key = "icon_color",
                        type = SettingsItemType.COLOR,
                        titleRes = R.string.icon_color_value,
                        defaultValue = LockAppearanceSettings.DEFAULT_ICON_COLOR,
                        palette = ColorPalette.FOREGROUND,
                        resetGroup = "appearance",
                        visibleWhen = { it.appearance.showHomeIcon },
                        read = { LockAppearanceSettings.load(it).iconColor },
                        write = { context, value ->
                            LockAppearanceSettings.setIconColor(context, value as Int)
                        },
                    ),
                    // 1.9.7 (057): how the star is inked — solid, artwork, or follow the accent.
                    SettingsItem(
                        key = "icon_color_mode",
                        type = SettingsItemType.CUSTOM,
                        titleRes = R.string.icon_color_mode_title,
                        summaryRes = R.string.icon_color_mode_summary,
                        defaultValue = LockAppearanceSettings.DEFAULT_ICON_COLOR_MODE.name,
                        resetGroup = "appearance",
                        visibleWhen = { it.appearance.showHomeIcon },
                        read = { LockAppearanceSettings.load(it).iconColorMode.name },
                        write = { context, value ->
                            val mode = runCatching {
                                IconColorMode.valueOf(value as String)
                            }.getOrDefault(LockAppearanceSettings.DEFAULT_ICON_COLOR_MODE)
                            LockAppearanceSettings.setIconColorMode(context, mode)
                        },
                        customId = CUSTOM_APPEARANCE_ICON_COLOR_MODE,
                    ),
                ),
            ),
            SettingsGroup(
                id = "text",
                titleRes = R.string.text_style_title,
                items = listOf(
                    SettingsItem(
                        key = "text_scale",
                        type = SettingsItemType.SLIDER,
                        titleRes = R.string.text_size_label,
                        minValue = LockAppearanceSettings.MIN_SCALE,
                        maxValue = LockAppearanceSettings.MAX_SCALE,
                        defaultValue = LockAppearanceSettings.DEFAULT_SCALE,
                        resetGroup = "appearance",
                        read = { LockAppearanceSettings.load(it).textScale },
                        write = { context, value ->
                            LockAppearanceSettings.setTextScale(context, value as Int)
                        },
                    ),
                    SettingsItem(
                        key = "text_opacity",
                        type = SettingsItemType.SLIDER,
                        titleRes = R.string.text_opacity_label,
                        minValue = LockAppearanceSettings.MIN_OPACITY,
                        maxValue = LockAppearanceSettings.MAX_OPACITY,
                        defaultValue = LockAppearanceSettings.DEFAULT_OPACITY,
                        resetGroup = "appearance",
                        read = { LockAppearanceSettings.load(it).textOpacity },
                        write = { context, value ->
                            LockAppearanceSettings.setTextOpacity(context, value as Int)
                        },
                    ),
                    // 1.8.3 (075 B): the text colour belongs to the text group.
                    SettingsItem(
                        key = "text_color",
                        type = SettingsItemType.COLOR,
                        titleRes = R.string.text_color_value,
                        defaultValue = LockAppearanceSettings.DEFAULT_TEXT_COLOR,
                        palette = ColorPalette.FOREGROUND,
                        resetGroup = "appearance",
                        read = { LockAppearanceSettings.load(it).textColor },
                        write = { context, value ->
                            LockAppearanceSettings.setTextColor(context, value as Int)
                        },
                    ),
                ),
            ),
            // 1.8.3 (075 C): the dots picker used to live under a group called "解锁元素"; it is
            // now a proper setting of its own, named after what it belongs to.
            SettingsGroup(
                id = "tripleTap",
                titleRes = R.string.triple_tap_settings_title,
                items = listOf(
                    SettingsItem(
                        key = "dot_style",
                        type = SettingsItemType.CUSTOM,
                        customId = CUSTOM_APPEARANCE_DOT_STYLE,
                        span = 2,
                        resetGroup = "appearance",
                    ),
                    // 1.8.8 (074② / Q3=A): shape is a picker, colour rides the text palette and
                    // defaults to "follow the text colour" (its DEFAULT cell writes -1).
                    SettingsItem(
                        key = "dot_shape",
                        type = SettingsItemType.CUSTOM,
                        customId = CUSTOM_APPEARANCE_DOT_SHAPE,
                        span = 2,
                        resetGroup = "appearance",
                    ),
                    SettingsItem(
                        key = "dot_color",
                        type = SettingsItemType.COLOR,
                        titleRes = R.string.dot_color_title,
                        defaultValue = DOT_COLOR_FOLLOW_TEXT,
                        palette = ColorPalette.FOREGROUND,
                        resetGroup = "appearance",
                        read = { LockAppearanceSettings.load(it).dotColor },
                        write = { context, value ->
                            LockAppearanceSettings.setDotColor(context, value as Int)
                        },
                    ),
                ),
            ),
        ),
    ).withIcons()

    // 1.7.2 (C/D/E): the three remaining pages. Composite widgets (radio strips, the platform
    // button, the quiet-hours cells, the corner grid, the step list) stay in MainActivity as
    // custom blocks; everything that is a switch or a slider is data.
    const val CUSTOM_BEHAVIOR_REVEAL = "behavior.reveal"
    const val CUSTOM_BEHAVIOR_TIERS = "behavior.tiers"
    const val CUSTOM_BEHAVIOR_RESET = "behavior.reset"
    const val CUSTOM_MEDIA_MASTER = "media.master"
    // 1.9.8 (拆分媒体卡): 目录/收录/扫描从轮播卡里搬出来，单独一张「媒体库」卡。
    const val CUSTOM_MEDIA_LIBRARY = "media.library"
    const val CUSTOM_MEDIA_PLAYBACK = "media.playback"
    const val CUSTOM_MEDIA_PLATFORM = "media.platform"
    const val CUSTOM_MEDIA_QUIET_TIMES = "media.quietTimes"
    const val CUSTOM_MEDIA_CORNERS = "media.corners"
    const val CUSTOM_MEDIA_RESET = "media.reset"
    const val CUSTOM_ADVANCED_SERVICE = "advanced.service"
    const val CUSTOM_ADVANCED_BACKUP = "advanced.backup"
    const val CUSTOM_ADVANCED_INPUT = "advanced.input"
    const val CUSTOM_ADVANCED_ABOUT = "advanced.about"

    /** 1.9.7 (087): the diagnostics row lives with the service buttons, next to the switch. */
    const val CUSTOM_ADVANCED_DIAG = "advanced.diag"

    private val videoOnly: (SettingsState) -> Boolean = {
        it.media.playbackMode == MediaPlaybackMode.VIDEOS
    }
    private val mediaVisible: (SettingsState) -> Boolean = { it.media.enabled }

    private fun switchItem(
        key: String,
        titleRes: Int,
        summaryRes: Int = 0,
        helpRes: Int = 0,
        resetGroup: String? = null,
        visibleWhen: (SettingsState) -> Boolean = { true },
    enabledWhen: (SettingsState) -> Boolean = { true },
    summaryBelow: Boolean = false,
    read: (Context) -> Boolean,
    write: (Context, Boolean) -> Unit,
): SettingsItem = SettingsItem(
        key = key,
        type = SettingsItemType.SWITCH,
        titleRes = titleRes,
        summaryRes = summaryRes,
        helpRes = helpRes,
        resetGroup = resetGroup,
    visibleWhen = visibleWhen,
    enabledWhen = enabledWhen,
    summaryBelow = summaryBelow,
    read = { context -> read(context) },
    write = { context, value -> write(context, value == true) },
)

    private fun sliderItem(
        key: String,
        titleRes: Int,
        min: Int,
        max: Int,
        suffixRes: Int,
        helpRes: Int = 0,
        resetGroup: String? = null,
        visibleWhen: (SettingsState) -> Boolean = { true },
        enabledWhen: (SettingsState) -> Boolean = { true },
        read: (Context) -> Int,
        write: (Context, Int) -> Unit,
        dense: Boolean = false,
    ): SettingsItem = SettingsItem(
        key = key,
        type = SettingsItemType.SLIDER,
        titleRes = titleRes,
        minValue = min,
        maxValue = max,
        suffixRes = suffixRes,
        helpRes = helpRes,
        resetGroup = resetGroup,
        visibleWhen = visibleWhen,
        enabledWhen = enabledWhen,
        read = { context -> read(context) },
        write = { context, value -> write(context, value as Int) },
        dense = dense,
    )

    private fun customItem(
        key: String,
        customId: String,
        resetGroup: String? = null,
        visibleWhen: (SettingsState) -> Boolean = { true },
    ): SettingsItem = SettingsItem(
        key = key,
        type = SettingsItemType.CUSTOM,
        customId = customId,
        resetGroup = resetGroup,
        visibleWhen = visibleWhen,
    )

    val behavior: List<SettingsSection> = listOf(
        SettingsSection(
            id = "behaviorBoard",
            titleRes = R.string.behavior_card_title,
            titleIconRes = R.drawable.ic_tab_behavior,
            summaryRes = R.string.behavior_summary,
            // 1.9.8（行为页一屏化，工单③「适配 960×640 一屏完整显示」）：原来是两张满宽卡上下堆叠，
            // 实测 KPA（960×640 / density 240）内容底边落在 760px，可视区只有 616px，差 96dp；把内边距、
            // 分段条、三档格全压一遍最多只能省 47dp，压不出来。改成一张卡里两栏并排：左「过渡动画」、
            // 右「震动反馈」，中间 1dp 分隔线；页级的「恢复默认行为」落到卡底做页脚。整页竖向从约
            // 460dp 降到约 215dp，一屏完整可见。卡头保留（四页同一套「16sp + 24dp 徽章」语言不断）。
            span = 2,
            groups = listOf(
                SettingsGroup(
                    id = "animation",
                    titleRes = R.string.behavior_group_animation,
                    // 两栏各自的小标题是分区信息（左管动画、右管震动），不是卡头的重复。
                    showGroupTitle = true,
                    sideBySide = true,
                    items = listOf(
                        switchItem(
                            key = "animation_enabled",
                            titleRes = R.string.animation_toggle_title,
                            summaryRes = R.string.animation_toggle_summary,
                            resetGroup = "behavior",
                            summaryBelow = true,
                            read = { LockBehaviorSettings.load(it).animationEnabled },
                            write = { context, value ->
                                LockBehaviorSettings.setAnimationEnabled(context, value)
                            },
                        ),
                        customItem(
                            key = "reveal_pace",
                            customId = CUSTOM_BEHAVIOR_REVEAL,
                            resetGroup = "behavior",
                            visibleWhen = { it.behavior.animationEnabled },
                        ),
                    ),
                ),
                SettingsGroup(
                    id = "haptic",
                    titleRes = R.string.behavior_group_haptic,
                    showGroupTitle = true,
                    sideBySide = true,
                    items = listOf(
                        switchItem(
                            key = "haptic_tiers_enabled",
                            titleRes = R.string.haptic_tiers_title,
                            summaryRes = R.string.haptic_tiers_summary,
                            helpRes = R.string.help_haptic_body,
                            resetGroup = "behavior",
                            summaryBelow = true,
                            read = { LockBehaviorSettings.load(it).hapticTiersEnabled },
                            write = { context, value ->
                                LockBehaviorSettings.setHapticTiersEnabled(context, value)
                            },
                        ),
                        customItem(
                            key = "haptic_tiers",
                            customId = CUSTOM_BEHAVIOR_TIERS,
                            resetGroup = "behavior",
                            visibleWhen = { it.behavior.hapticTiersEnabled },
                        ),
                    ),
                ),
                // 1.9.8（行为页一屏化）：页级重置不再挂在「震动反馈」栏尾——两栏并排时它会跟着右栏
                // 缩到半宽，看着像只重置震动。单独作一个满宽组落到卡底，读作「这一页的恢复默认」。
                SettingsGroup(
                    id = "behaviorReset",
                    titleRes = 0,
                    items = listOf(
                        customItem(
                            key = "behavior_reset",
                            customId = CUSTOM_BEHAVIOR_RESET,
                            resetGroup = "behavior",
                        ),
                    ),
                ),
            ),
        ),
    ).map { it.withIcons() }

    val media: List<SettingsSection> = listOf(
        SettingsSection(
            id = "mediaMaster",
            titleRes = R.string.media_carousel_title,
            titleIconRes = R.drawable.ic_film,
            groups = listOf(
                SettingsGroup(
                    id = "master",
                    titleRes = 0,
                    items = listOf(
                        switchItem(
                            key = "media_enabled",
                            titleRes = R.string.media_enable_title,
                            summaryRes = R.string.media_enable_summary,
                            resetGroup = "media",
                            read = { MediaScreensaverSettingsStore.load(it).enabled },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setEnabled(context, value)
                            },
                        ),
                        // 1.9.8 (拆分媒体卡): 两个媒体目录、已收录数、上次扫描与「扫描媒体库」
                        // 原来都塞在这张卡里，手机上一屏放不下；连同「更改媒体目录」一起搬到
                        // 下面的「媒体库」卡。三个滑杆与「播放节奏」卡重复，直接删掉，只留在
                        // 播放节奏里。
                        // 1.8.5 (076): the automatic scan moved to the advanced page, together with
                        // the permission rows it depends on; only the switch itself travelled.
                    ),
                ),
            ),
        ),
        SettingsSection(
            id = "mediaLibrary",
            titleRes = R.string.media_library_title,
            titleIconRes = R.drawable.ic_image,
            visibleWhen = mediaVisible,
            // 1.9.8 (拆分媒体卡): 平板上两列并排时，轮播卡只有一行开关，会被撑到和本卡一样高，
            // 卡里留出一大块空白；占满整行后两张卡各自贴着自己的内容，长路径也不再折行。
            span = 2,
            groups = listOf(
                SettingsGroup(
                    id = "library",
                    titleRes = R.string.media_library_title,
                    items = listOf(
                        customItem(
                            key = "media_library",
                            customId = CUSTOM_MEDIA_LIBRARY,
                            resetGroup = "media",
                        ),
                    ),
                ),
            ),
        ),
        SettingsSection(
            id = "mediaContent",
            titleRes = R.string.media_group_content,
            titleIconRes = R.drawable.ic_play,
            helpRes = R.string.media_playback_help,
            visibleWhen = mediaVisible,
            groups = listOf(
                SettingsGroup(
                    id = "content",
                    titleRes = R.string.media_group_content,
                    items = listOf(
                        customItem(
                            key = "media_playback",
                            customId = CUSTOM_MEDIA_PLAYBACK,
                            resetGroup = "media",
                        ),
                        customItem(
                            key = "media_platform",
                            customId = CUSTOM_MEDIA_PLATFORM,
                            resetGroup = "media",
                        ),
                        switchItem(
                            key = "favorite_enabled",
                            titleRes = R.string.favorite_enabled_title,
                            summaryRes = R.string.favorite_enabled_summary,
                            resetGroup = "media",
                            read = { MediaScreensaverSettingsStore.load(it).favoriteEnabled },
                            write = { context, enabled ->
                                MediaScreensaverSettingsStore.setFavoriteEnabled(context, enabled)
                            },
                        ),
                    ),
                ),
            ),
        ),
        SettingsSection(
            id = "mediaRhythm",
            titleRes = R.string.media_group_rhythm,
            titleIconRes = R.drawable.ic_timer,
            visibleWhen = mediaVisible,
            // 1.9.6 (ID-116 T5): the corners card owns the full row now, so this card pairs
            // with the picture card on the next row instead of being pinned.
            groups = listOf(
                SettingsGroup(
                    id = "rhythm",
                    titleRes = R.string.media_group_rhythm,
                    items = listOf(
                        sliderItem(
                            key = "cover_seconds",
                            titleRes = R.string.media_cover_label,
                            min = MediaScreensaverSettingsStore.MIN_COVER_SECONDS,
                            max = MediaScreensaverSettingsStore.MAX_COVER_SECONDS,
                            suffixRes = R.string.seconds_value,
                            resetGroup = "media",
                            read = { MediaScreensaverSettingsStore.load(it).coverSeconds },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setCoverSeconds(context, value)
                            },
                        ),
                        sliderItem(
                            key = "start_delay_seconds",
                            titleRes = R.string.media_start_delay_label,
                            min = MediaScreensaverSettingsStore.MIN_START_DELAY_SECONDS,
                            max = MediaScreensaverSettingsStore.MAX_START_DELAY_SECONDS,
                            suffixRes = R.string.seconds_value,
                            resetGroup = "media",
                            read = { MediaScreensaverSettingsStore.load(it).startDelaySeconds },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setStartDelaySeconds(context, value)
                            },
                        ),
                        sliderItem(
                            key = "cover_fade_ms",
                            titleRes = R.string.media_cover_fade_label,
                            min = MediaScreensaverSettingsStore.MIN_COVER_FADE_MS,
                            max = MediaScreensaverSettingsStore.MAX_COVER_FADE_MS,
                            suffixRes = R.string.milliseconds_value,
                            resetGroup = "media",
                            read = { MediaScreensaverSettingsStore.load(it).coverFadeMs },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setCoverFadeMs(context, value)
                            },
                        ),
                        sliderItem(
                            key = "volume_percent",
                            titleRes = R.string.media_volume_label,
                            min = MediaScreensaverSettingsStore.MIN_VOLUME_PERCENT,
                            max = MediaScreensaverSettingsStore.MAX_VOLUME_PERCENT,
                            suffixRes = R.string.appearance_percent_value,
                            resetGroup = "media",
                            visibleWhen = videoOnly,
                            enabledWhen = { it.media.enabled },
                            read = { MediaScreensaverSettingsStore.load(it).volumePercent },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setVolumePercent(context, value)
                            },
                        ),
                        switchItem(
                            key = "quiet_hours_enabled",
                            titleRes = R.string.media_quiet_title,
                            summaryRes = R.string.media_quiet_summary,
                            resetGroup = "media",
                            visibleWhen = videoOnly,
                            read = { MediaScreensaverSettingsStore.load(it).quietHoursEnabled },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setQuietHoursEnabled(context, value)
                            },
                        ),
                        customItem(
                            key = "quiet_times",
                            customId = CUSTOM_MEDIA_QUIET_TIMES,
                            resetGroup = "media",
                            visibleWhen = { videoOnly(it) && it.media.quietHoursEnabled },
                        ),
                        switchItem(
                            key = "headphones_skip_quiet",
                            titleRes = R.string.media_quiet_headphones_title,
                            summaryRes = R.string.media_quiet_headphones_summary,
                            resetGroup = "media",
                            visibleWhen = { videoOnly(it) && it.media.quietHoursEnabled },
                            enabledWhen = { it.media.enabled },
                            read = { MediaScreensaverSettingsStore.load(it).headphonesSkipQuiet },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setHeadphonesSkipQuiet(context, value)
                            },
                        ),
                    ),
                ),
            ),
        ),
        SettingsSection(
            id = "mediaFrame",
            titleRes = R.string.media_group_frame,
            titleIconRes = R.drawable.ic_resize,
            visibleWhen = mediaVisible,
            groups = listOf(
                SettingsGroup(
                    id = "frame",
                    titleRes = R.string.media_group_frame,
                    items = listOf(
                        switchItem(
                            key = "keep_screen_on",
                            titleRes = R.string.media_keep_screen_on_title,
                            summaryRes = R.string.media_keep_screen_on_summary,
                            helpRes = R.string.help_keep_screen_body,
                            resetGroup = "media",
                            read = { MediaScreensaverSettingsStore.load(it).keepScreenOn },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setKeepScreenOn(context, value)
                            },
                        ),
                        sliderItem(
                            key = "auto_off_seconds",
                            titleRes = R.string.media_auto_off_label,
                            min = MediaScreensaverSettingsStore.MIN_AUTO_OFF_SECONDS,
                            max = MediaScreensaverSettingsStore.MAX_AUTO_OFF_SECONDS,
                            suffixRes = R.string.seconds_value,
                            helpRes = R.string.help_two_timers_body,
                            resetGroup = "media",
                            enabledWhen = { !it.media.keepScreenOn },
                            read = { MediaScreensaverSettingsStore.load(it).autoOffSeconds },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setAutoOffSeconds(context, value)
                            },
                        ),
                        switchItem(
                            key = "blur_background",
                            titleRes = R.string.media_blur_title,
                            summaryRes = R.string.media_blur_summary,
                            helpRes = R.string.help_blur_body,
                            resetGroup = "media",
                            read = { MediaScreensaverSettingsStore.load(it).blurBackground },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setBlurBackground(context, value)
                            },
                        ),
                        switchItem(
                            key = "fit_video",
                            titleRes = R.string.media_fit_video_title,
                            summaryRes = R.string.media_fit_video_summary,
                            resetGroup = "media",
                            visibleWhen = videoOnly,
                            read = { MediaScreensaverSettingsStore.load(it).fitVideo },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setFitVideo(context, value)
                            },
                        ),
                        // 1.8.6 (084, Q3=A): the quiet window only governs sound, which belongs to
                        // the picture/video card rather than to the carousel master switch.
                        switchItem(
                            key = "quiet_hours",
                            titleRes = R.string.media_quiet_title,
                            summaryRes = R.string.media_quiet_summary,
                            resetGroup = "media",
                            visibleWhen = videoOnly,
                            read = { MediaScreensaverSettingsStore.load(it).quietHoursEnabled },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setQuietHoursEnabled(context, value)
                            },
                        ),
                    ),
                ),
            ),
        ),
        // 1.8.5 (076): corners get their own card, and the three scale sliders follow them — the
        // picture card keeps only what changes the whole frame.
        SettingsSection(
            id = "mediaCorners",
            titleRes = R.string.media_group_corners,
            titleIconRes = R.drawable.ic_image,
            helpRes = R.string.help_corners_body,
            visibleWhen = mediaVisible,
            // 1.9.6 (ID-116 T5): the four corner cells are a 2×2 grid; half a column crushed it.            // 1.9.2 (ID-111): shares a row with the playback rhythm card.
            span = 2,
            groups = listOf(
                SettingsGroup(
                    id = "corners",
                    titleRes = R.string.media_group_corners,
                    items = listOf(

                        customItem(
                            key = "corners",
                            customId = CUSTOM_MEDIA_CORNERS,
                            resetGroup = "media",
                        ),
                        // 1.7.5 (004): the three props had fixed sizes; the 225 dp column made the
                        // logo read too small and the cartridge too big.
                        sliderItem(
                            key = "logo_scale_percent",
                            titleRes = R.string.media_scale_logo_title,
                            min = MediaScreensaverSettingsStore.MIN_CORNER_SCALE_PERCENT,
                            max = MediaScreensaverSettingsStore.MAX_CORNER_SCALE_PERCENT,
                            suffixRes = R.string.appearance_percent_value,
                            // 1.9.8 提问提示：三个滑杆原来共用一个「相对默认尺寸」的说明，放在任一行
                            // 都答不对「这个 100% 到底是哪张图 100%」；按用户反馈拆成各标的物。
                            helpRes = R.string.help_scale_logo_body,
                            resetGroup = "media",
                            // 工单：元素没摆在任何一个角上时，这条滑杆就不该还能调 —— 置灰而不是藏起来。
                            enabledWhen = { it.media.enabled && it.media.showLogo },
                            dense = true,
                            read = { MediaScreensaverSettingsStore.load(it).logoScalePercent },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setCornerScale(
                                    context,
                                    MediaCornerItem.LOGO,
                                    value,
                                )
                            },
                        ),
                        sliderItem(
                            key = "box_art_scale_percent",
                            titleRes = R.string.media_scale_box_title,
                            min = MediaScreensaverSettingsStore.MIN_CORNER_SCALE_PERCENT,
                            max = MediaScreensaverSettingsStore.MAX_CORNER_SCALE_PERCENT,
                            suffixRes = R.string.appearance_percent_value,
                            helpRes = R.string.help_scale_box_body,
                            resetGroup = "media",
                            // 工单：元素没摆在任何一个角上时，这条滑杆就不该还能调 —— 置灰而不是藏起来。
                            enabledWhen = { it.media.enabled && it.media.showBoxArt },
                            dense = true,
                            read = { MediaScreensaverSettingsStore.load(it).boxArtScalePercent },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setCornerScale(
                                    context,
                                    MediaCornerItem.BOX_3D,
                                    value,
                                )
                            },
                        ),
                        sliderItem(
                            key = "cart_art_scale_percent",
                            titleRes = R.string.media_scale_cart_title,
                            min = MediaScreensaverSettingsStore.MIN_CORNER_SCALE_PERCENT,
                            max = MediaScreensaverSettingsStore.MAX_CORNER_SCALE_PERCENT,
                            suffixRes = R.string.appearance_percent_value,
                            helpRes = R.string.help_scale_cart_body,
                            resetGroup = "media",
                            // 工单：元素没摆在任何一个角上时，这条滑杆就不该还能调 —— 置灰而不是藏起来。
                            enabledWhen = { it.media.enabled && it.media.showCartArt },
                            dense = true,
                            read = { MediaScreensaverSettingsStore.load(it).cartArtScalePercent },
                            write = { context, value ->
                                MediaScreensaverSettingsStore.setCornerScale(
                                    context,
                                    MediaCornerItem.CART,
                                    value,
                                )
                            },
                        ),
                        // 1.9.4 (ID-112 follow-up): the page-wide reset closes the card, the same
                        // place the appearance page puts its reset, so the two pages read alike.
                        customItem(
                            key = "media_reset",
                            customId = CUSTOM_MEDIA_RESET,
                            resetGroup = "media",
                        ),
                    ),
                ),
            ),
        ),
    ).let { sections ->
        // 1.9.6 (ID-116 T5): the corner card is a 2×2 grid and takes the full row now; the
        // playback rhythm card pairs with the picture card on the next row.
        val corners = sections.first { it.id == "mediaCorners" }
        val rhythm = sections.first { it.id == "mediaRhythm" }
        val rest = sections.filterNot { it.id == "mediaCorners" || it.id == "mediaRhythm" }
        // 1.9.8 (拆分媒体卡): 前三张（轮播 / 媒体库 / 播放内容）按目录—内容—开关的顺序连着排，
        // 四角与播放节奏仍配对放在它们之后。
        rest.take(3) + listOf(corners) + listOf(rhythm) + rest.drop(3)
    }.map { it.withIcons() }

    val advanced: List<SettingsSection> = listOf(
        // 1.8.2 (069): the app theme used to sit first on the appearance page, where it read as a
        // lock screen option. It only repaints this window, so it belongs to the advanced page.
        SettingsSection(
            id = "settingsTheme",
            titleRes = R.string.appearance_theme_title,
            titleIconRes = R.drawable.ic_theme,
            // 1.9.8（高级页重构）：卡片只有一行段控件，和「服务」卡并排时会被等高机制拉到服务卡的
            // 高度，下面留出一大片空白。高级页每张卡都改成整行宽度，位置固定，不再随邻卡高度变化。
            span = 2,
            groups = listOf(
                SettingsGroup(
                    id = "theme",
                    titleRes = R.string.appearance_theme_title,
                    items = listOf(
                        SettingsItem(
                            key = "app_theme",
                            type = SettingsItemType.CUSTOM,
                            customId = CUSTOM_SETTINGS_THEME,
                            span = 2,
                        ),
                    ),
                ),
            ),
        ),
        SettingsSection(
            id = "advancedService",
            titleRes = R.string.settings_service_title,
            titleIconRes = R.drawable.ic_tab_advanced,
            summaryRes = R.string.settings_service_summary,
            span = 2,
            groups = listOf(
                SettingsGroup(
                    id = "service",
                    titleRes = 0,
                    items = listOf(
                        customItem(key = "service_buttons", customId = CUSTOM_ADVANCED_SERVICE),
                    ),
                ),
            ),
        ),
        // 1.7.4 (Q6): the swap switch is a normal registry row; the recorded map and the two
        // re-run buttons are the custom block under it.
        SettingsSection(
            id = "advancedInput",
            titleRes = R.string.input_group_title,
            titleIconRes = R.drawable.ic_tab_behavior,
            // 1.9.2 (ID-111): the key-swap block is a paragraph plus two full width buttons, so
            // half a column left it squeezed next to a half empty neighbour.
            span = 2,
            groups = listOf(
                SettingsGroup(
                    id = "input",
                    titleRes = R.string.input_group_title,
                    items = listOf(
                        switchItem(
                            key = "input_swap_ab",
                            titleRes = R.string.input_swap_ab_title,
                            summaryRes = R.string.input_swap_ab_summary,
                            resetGroup = "input",
                            read = { context -> KeyMapping.swapAb(context) },
                            write = { context, value -> KeyMapping.setSwapAb(context, value) },
                        ),
                        customItem(
                            key = "input_buttons",
                            customId = CUSTOM_ADVANCED_INPUT,
                        ),
                    ),
                ),
            ),
        ),
        // 1.9.8（高级页重构）：备份和诊断是一回事——出问题时用户要做的正是「记录日志、导出诊断、
        // 把备份交给别人复现」这一串动作。原来诊断的开关和导出条挤在「系统集成」卡里，和两条系统
        // 跳转混在一起；现在整并成一张「备份与诊断」卡，备份在上、诊断在下。
        SettingsSection(
            id = "advancedBackup",
            titleRes = R.string.advanced_group_backup_diag,
            titleIconRes = R.drawable.ic_swap,
            span = 2,
            groups = listOf(
                SettingsGroup(
                    id = "backup",
                    titleRes = 0,
                    items = listOf(
                        customItem(key = "backup_block", customId = CUSTOM_ADVANCED_BACKUP),
                    ),
                ),
                SettingsGroup(
                    id = "diagnostics",
                    titleRes = R.string.diagnostics_group_title,
                    showGroupTitle = true,
                    items = listOf(
                        // 1.9.7 (087): a release build is silent until this is switched on; the
                        // export row sits right under it so the switch and its output read as one.
                        switchItem(
                            key = "log_enabled",
                            titleRes = R.string.log_enabled_title,
                            summaryRes = R.string.log_enabled_summary,
                            resetGroup = "advanced",
                            read = { context -> Diag.isEnabled(context) },
                            write = { context, value -> Diag.setEnabled(context, value) },
                        ),
                        customItem(key = "diag_export", customId = CUSTOM_ADVANCED_DIAG),
                    ),
                ),
            ),
        ),
        // 1.9.8（高级页重构）：彩蛋是三指长按的隐藏玩法，行为还在打磨，和大人的常规开关分开放。
        SettingsSection(
            id = "advancedExperimental",
            titleRes = R.string.advanced_group_experimental,
            titleIconRes = R.drawable.ic_flask,
            summaryRes = R.string.celebration_enabled_summary,
            span = 2,
            groups = listOf(
                SettingsGroup(
                    id = "experimental",
                    titleRes = 0,
                    items = listOf(
                        // ID-135：三击 START 启动游戏还在打磨，从媒体页移到实验性分组；预设仍在
                        // media prefs，resetGroup 保持 "media" 让「恢复默认媒体」照旧能重置它。
                        switchItem(
                            key = "game_launch_enabled",
                            titleRes = R.string.game_launch_enabled_title,
                            summaryRes = R.string.game_launch_enabled_summary,
                            helpRes = R.string.game_launch_enabled_help,
                            resetGroup = "media",
                            read = { MediaScreensaverSettingsStore.load(it).gameLaunchEnabled },
                            write = { context, enabled ->
                                MediaScreensaverSettingsStore.setGameLaunchEnabled(context, enabled)
                            },
                        ),
                        // ID-135：彩蛋开关只在调试包显示；正式版/非调试测试包隐藏该行，
                        // 已存 prefs 与三指长按行为本身都不变。
                        switchItem(
                            key = CelebrationSettings.KEY_ENABLED,
                            titleRes = R.string.celebration_enabled_title,
                            summaryRes = R.string.celebration_enabled_summary,
                            resetGroup = "advanced",
                            visibleWhen = { it.debuggable },
                            read = { context -> CelebrationSettings.isEnabled(context) },
                            write = { context, value ->
                                CelebrationSettings.setEnabled(context, value)
                            },
                        ),
                    ),
                ),
            ),
        ),
        // 1.8.4 (082/086): version, credit, privacy note and the UI language. The whole card is a
        // custom block because none of it is a stored setting.
        SettingsSection(
            id = "advancedAbout",
            titleRes = R.string.about_title,
            titleIconRes = R.drawable.ic_eye,
            span = 2,
            groups = listOf(
                SettingsGroup(
                    id = "about",
                    titleRes = R.string.about_title,
                    items = listOf(
                        customItem(key = "about_block", customId = CUSTOM_ADVANCED_ABOUT),
                    ),
                ),
            ),
        ),
    ).map { it.withIcons() }

    val sections: List<SettingsSection> =
        listOf(appearance) + behavior + media + advanced
}
