package com.dongdong.unlock.compose

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dongdong.unlock.LockAppearanceSettings
import com.dongdong.unlock.LockBehaviorSettings
import com.dongdong.unlock.AppLanguage
import com.dongdong.unlock.MediaPlaybackMode
import com.dongdong.unlock.MediaScreensaverSettingsStore
import com.dongdong.unlock.PaletteSwatch
import com.dongdong.unlock.R
import com.dongdong.unlock.RevealPace
import com.dongdong.unlock.SettingsItem
import com.dongdong.unlock.SettingsItemType
import com.dongdong.unlock.SettingsGroup
import com.dongdong.unlock.SettingsRegistry
import com.dongdong.unlock.SettingsSection
import com.dongdong.unlock.SettingsState
import com.dongdong.unlock.IntegrationHint
import com.dongdong.unlock.IntegrationHintLevel
import com.dongdong.unlock.SystemIntegrationStatus
import com.dongdong.unlock.ThemeMode
import com.dongdong.unlock.findActivity

internal enum class RegistryScope { APPEARANCE, MEDIA, BEHAVIOR, ADVANCED }

@Composable
internal fun RegistryPage(
    sections: List<SettingsSection>,
    title: String,
    summary: String,
    spec: ComposeLayoutSpec,
    scope: RegistryScope,
    initialState: SettingsState,
    onStateChange: (SettingsState) -> Unit = {},
    onOpenWizard: (Int) -> Unit,
    onChangeMediaRoot: (String) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onExportDiagnostics: () -> Unit,
    previewMediaRoot: String? = null,
    previewTianmaRoot: String? = null,
    scrollToBlockKey: String? = null,
    onScrollToBlockDone: () -> Unit = {},
) {
    val context = LocalContext.current
    var state by remember { mutableStateOf(initialState) }
    // ID-196：高级页的开关值不在 SettingsState 里（各自读 prefs），写盘后 state 常是等值实例；
    // 用一次递增版本让 values 快照重建一次，开关才会立即跟着 prefs 翻转（仍是每写一次读一次）。
    var reloadVersion by remember { mutableIntStateOf(0) }
    // P-01 a: one snapshot per state, so scrolling never hits SharedPreferences from
    // each row's composition. A write updates only the touched key, then reloads the
    // one preference file that owns the page (not all three).
    val values: Map<String, Any?> = remember(state, reloadVersion) {
        buildMap {
            sections.forEach { section ->
                section.groups.forEach { group ->
                    group.items.forEach { item ->
                        put(item.key, item.stateValue(state) ?: item.read(context))
                    }
                }
            }
        }
    }
    val reload = {
        state = when (scope) {
            RegistryScope.APPEARANCE -> state.copy(appearance = LockAppearanceSettings.load(context))
            RegistryScope.MEDIA -> state.copy(
                media = MediaScreensaverSettingsStore.load(
                    context,
                    previewMediaRoot,
                    previewTianmaRoot,
                ),
            )
            RegistryScope.BEHAVIOR -> state.copy(behavior = LockBehaviorSettings.load(context))
            // ID-196：高级页的「三击 START 启动游戏」取自 state.media，其余开关（交换 AB /
            // 诊断日志 / 彩蛋）由 item.read 直接读 prefs；重读 media + 递增 reloadVersion，
            // 让 values 重建一次，UI 与 prefs 立即一致。
            RegistryScope.ADVANCED -> state.copy(
                media = MediaScreensaverSettingsStore.load(
                    context,
                    previewMediaRoot,
                    previewTianmaRoot,
                ),
            )
        }
        reloadVersion++
        onStateChange(state)
    }
    val visibleSections = sections.filter { it.visibleWhen(state) }
    CompositionLocalProvider(
        LocalMediaPreview provides if (previewMediaRoot != null) {
            MediaPreviewConfig(
                esdePath = previewMediaRoot,
                tianmaPath = previewTianmaRoot,
            )
        } else {
            null
        },
    ) {
        ResponsiveSettingsPage(
            title = title,
            summary = summary,
            spec = spec,
            blocks = visibleSections.map { section ->
                SettingsBlock(key = section.id, span = section.span) {
                    SectionCard(
                        section = section,
                        state = state,
                        values = values,
                        reload = reload,
                        onOpenWizard = onOpenWizard,
                        onChangeMediaRoot = onChangeMediaRoot,
                        onExportBackup = onExportBackup,
                        onImportBackup = onImportBackup,
                        onExportDiagnostics = onExportDiagnostics,
                    )
                }
            },
            animateChanges = scope == RegistryScope.MEDIA,
            scrollToBlockKey = scrollToBlockKey,
            onScrollToBlockDone = onScrollToBlockDone,
        )
    }
}

internal fun loadSettingsState(
    context: Context,
    previewMediaRoot: String? = null,
    previewTianmaRoot: String? = null,
): SettingsState = SettingsState(
    appearance = LockAppearanceSettings.load(context),
    behavior = LockBehaviorSettings.load(context),
    media = MediaScreensaverSettingsStore.load(context, previewMediaRoot, previewTianmaRoot),
    // ID-135: 预览里取不到 flags 时按调试包处理，免得 @Preview 少一行。
    debuggable = runCatching {
        (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }.getOrDefault(true),
)

/** Media rows read the already-loaded snapshot so previews never touch Environment. */
private fun SettingsItem.stateValue(state: SettingsState): Any? = when (key) {
    "media_enabled" -> state.media.enabled
    "favorite_enabled" -> state.media.favoriteEnabled
    "game_launch_enabled" -> state.media.gameLaunchEnabled
    "cover_seconds" -> state.media.coverSeconds
    "start_delay_seconds" -> state.media.startDelaySeconds
    "cover_fade_ms" -> state.media.coverFadeMs
    "volume_percent" -> state.media.volumePercent
    "quiet_hours_enabled", "quiet_hours" -> state.media.quietHoursEnabled
    "headphones_skip_quiet" -> state.media.headphonesSkipQuiet
    "keep_screen_on" -> state.media.keepScreenOn
    "auto_off_seconds" -> state.media.autoOffSeconds
    "blur_background" -> state.media.blurBackground
    "fit_video" -> state.media.fitVideo
    "logo_scale_percent" -> state.media.logoScalePercent
    "box_art_scale_percent" -> state.media.boxArtScalePercent
    "cart_art_scale_percent" -> state.media.cartArtScalePercent
    "media_auto_scan" -> state.media.autoScan
    else -> null
}

@Composable
private fun SectionCard(
    section: SettingsSection,
    state: SettingsState,
    values: Map<String, Any?>,
    reload: () -> Unit,
    onOpenWizard: (Int) -> Unit,
    onChangeMediaRoot: (String) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onExportDiagnostics: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalDongDongColors.current
    // 卡头右侧只放问号提示（helpRes）；系统集成的服务状态已挪进第一行的行尾徽标。
    val titleEndSlot: (@Composable () -> Unit)? = if (section.helpRes != 0) {
        {
            HelpMark(
                title = stringResource(section.titleRes),
                body = stringResource(section.helpRes),
            )
        }
    } else {
        null
    }
    SettingCard(
        title = if (section.titleRes != 0) stringResource(section.titleRes) else null,
        titleIconRes = if (section.titleIconRes != 0) section.titleIconRes else null,
        // 1.9.8 找回「?」提示：整卡一段总说明的（播放内容、四角），问号放卡头右侧；
        // 行级说明走下面的 SettingsItem.helpRes，挂在行标题尾，不抢开关的位置。
        titleEnd = titleEndSlot,
    ) {
        val groups = section.groups
        var groupIndex = 0
        while (groupIndex < groups.size) {
            val group = groups[groupIndex]
            if (group.sideBySide) {
                // 1.9.8（行为页一屏化）：相邻的并排组打包成两栏。判据用 screenWidthDp 而不是
                // BoxWithConstraints——本卡片身处 ResponsiveSettingsPage 的 IntrinsicSize.Min 行里，
                // SubcomposeLayout 在这里查 intrinsic 会直接抛异常（UnifiedColorGrid 踩过同一个坑）。
                val rowGroups = mutableListOf<SettingsGroup>()
                while (groupIndex < groups.size && groups[groupIndex].sideBySide) {
                    rowGroups += groups[groupIndex]
                    groupIndex++
                }
                val narrow = LocalConfiguration.current.screenWidthDp < 600
                if (narrow) {
                    // 竖屏窄屏退回上下堆叠：第二组开始要有组前距，否则「震动反馈」小标题会贴死
                    // 在上一组分段控件的底边上；收尾再补页脚间距，别让三档方框碰到「恢复默认」。
                    rowGroups.forEachIndexed { column, sideGroup ->
                        GroupLabel(group = sideGroup, section = section, first = column == 0)
                        GroupItems(
                            group = sideGroup,
                            state = state,
                            values = values,
                            reload = reload,
                            onOpenWizard = onOpenWizard,
                            onChangeMediaRoot = onChangeMediaRoot,
                            onExportBackup = onExportBackup,
                            onImportBackup = onImportBackup,
                            onExportDiagnostics = onExportDiagnostics,
                        )
                    }
                    if (groupIndex < groups.size) Spacer(modifier = Modifier.height(12.dp))
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        rowGroups.forEachIndexed { column, sideGroup ->
                            if (column > 0) {
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .fillMaxHeight()
                                        .background(colors.border),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                GroupLabel(group = sideGroup, section = section, first = true)
                                GroupItems(
                                    group = sideGroup,
                                    state = state,
                                    values = values,
                                    reload = reload,
                                    onOpenWizard = onOpenWizard,
                                    onChangeMediaRoot = onChangeMediaRoot,
                                    onExportBackup = onExportBackup,
                                    onImportBackup = onImportBackup,
                                    onExportDiagnostics = onExportDiagnostics,
                                )
                            }
                        }
                    }
                    // 两栏之后紧跟的页脚组（恢复默认）留一段与组内行距不同的呼吸空间。
                    if (groupIndex < groups.size) Spacer(modifier = Modifier.height(12.dp))
                }
                continue
            }
            GroupLabel(group = group, section = section, first = groupIndex == 0)
            GroupItems(
                group = group,
                state = state,
                values = values,
                reload = reload,
                onOpenWizard = onOpenWizard,
                onChangeMediaRoot = onChangeMediaRoot,
                onExportBackup = onExportBackup,
                onImportBackup = onImportBackup,
                onExportDiagnostics = onExportDiagnostics,
            )
            groupIndex++
        }
    }
}

/**
 * 1.9.8 设置页重构：卡片已有 16sp 卡头时，组名不再在卡内重复一遍（同一句话在两张卡上出现才是
 * 重复；卡头 + 组名叠着说就是同一个入口两条）——只在无卡头的卡里保留组标签。
 * showGroupTitle：合卡里两个组是不同的事（备份 / 诊断、动画 / 震动），组名是分区信息而非重复。
 */
@Composable
private fun GroupLabel(group: SettingsGroup, section: SettingsSection, first: Boolean) {
    if (group.titleRes == 0) return
    if (!(section.titleRes == 0 || group.showGroupTitle)) return
    // 1.9.8 density pass: the appearance page renders group labels as 13sp body text with a 10dp
    // lead-in; the other pages used a 12sp bold muted label, so the same card read as two different
    // components. Unified on the appearance page's scale.
    Text(
        text = stringResource(group.titleRes),
        fontSize = st(13f),
        color = LocalDongDongColors.current.body,
        modifier = Modifier.padding(
            // 1.9.8 spacing pass: group lead-in 12dp matches the row pitch (12dp), so a second group
            // in the same card separates by 12 + 6 = 18dp instead of 16dp.
            top = if (first) 0.dp else 12.dp,
            bottom = 6.dp,
        ),
    )
}

@Composable
private fun GroupItems(
    group: SettingsGroup,
    state: SettingsState,
    values: Map<String, Any?>,
    reload: () -> Unit,
    onOpenWizard: (Int) -> Unit,
    onChangeMediaRoot: (String) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onExportDiagnostics: () -> Unit,
) {
    val context = LocalContext.current
    group.items.forEach { item ->
        if (!item.visibleWhen(state)) return@forEach
        if (item.key == "quiet_hours") return@forEach
        key(item.key) {
            ItemRow(
                item = item,
                state = state,
                values = values,
                reload = reload,
                onOpenWizard = onOpenWizard,
                onChangeMediaRoot = onChangeMediaRoot,
                onExportBackup = onExportBackup,
                onImportBackup = onImportBackup,
                onExportDiagnostics = onExportDiagnostics,
                context = context,
            )
        }
    }
}

@Composable
private fun ItemRow(
    item: SettingsItem,
    state: SettingsState,
    values: Map<String, Any?>,
    reload: () -> Unit,
    onOpenWizard: (Int) -> Unit,
    onChangeMediaRoot: (String) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onExportDiagnostics: () -> Unit,
    context: Context,
) {
    val enabled = item.enabledWhen(state)
    when (item.type) {
        SettingsItemType.SWITCH -> {
            if (item.titleRes == 0) return
            SwitchRow(
                title = stringResource(item.titleRes),
                summary = if (item.summaryRes != 0) stringResource(item.summaryRes) else null,
                checked = values[item.key] == true,
                enabled = enabled,
                summaryBelow = item.summaryBelow,
                helpTitle = if (item.helpRes != 0) stringResource(item.titleRes) else null,
                helpBody = if (item.helpRes != 0) stringResource(item.helpRes) else null,
                onCheckedChange = {
                    item.write(context, it)
                    reload()
                },
            )
        }
        SettingsItemType.SLIDER -> {
            if (item.titleRes == 0) return
            val value = ((values[item.key]) as? Int ?: item.minValue)
                .coerceIn(item.minValue, item.maxValue)
            val resources = context.resources
            SliderRow(
                title = stringResource(item.titleRes),
                value = value,
                min = item.minValue,
                max = item.maxValue,
                suffix = "",
                valueText = { current ->
                    if (item.suffixRes != 0) {
                        resources.getString(item.suffixRes, current)
                    } else {
                        resources.getString(R.string.appearance_percent_value, current)
                    }
                },
                enabled = enabled,
                dense = item.dense,
                helpTitle = if (item.helpRes != 0) stringResource(item.titleRes) else null,
                helpBody = if (item.helpRes != 0) stringResource(item.helpRes) else null,
                onCommit = {
                    item.write(context, it)
                    reload()
                },
            )
        }
        SettingsItemType.COLOR -> {
            if (item.titleRes == 0) return
            val fallback = (item.defaultValue as? Int) ?: 0
            val selected = (values[item.key] as? Int) ?: fallback
            val swatches = if (item.palette.none { it.color == fallback }) {
                item.palette + PaletteSwatch(fallback)
            } else {
                item.palette
            }
            ColorSection(
                label = stringResource(item.titleRes),
                swatches = swatches,
                selected = selected,
                onPick = {
                    item.write(context, it)
                    reload()
                },
            )
        }
        SettingsItemType.CUSTOM -> CustomRow(
            item = item,
            state = state,
            reload = reload,
            onOpenWizard = onOpenWizard,
            onChangeMediaRoot = onChangeMediaRoot,
            onExportBackup = onExportBackup,
            onImportBackup = onImportBackup,
            onExportDiagnostics = onExportDiagnostics,
            context = context,
        )
        else -> Unit
    }
}

@Composable
private fun CustomRow(
    item: SettingsItem,
    state: SettingsState,
    reload: () -> Unit,
    onOpenWizard: (Int) -> Unit,
    onChangeMediaRoot: (String) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onExportDiagnostics: () -> Unit,
    context: Context,
) {
    when (item.customId) {
        SettingsRegistry.CUSTOM_MEDIA_PLAYBACK -> {
            val mode = state.media.playbackMode
            SegmentedRow(
                options = listOf(
                    stringResource(R.string.compose_playback_images),
                    stringResource(R.string.compose_playback_videos),
                ),
                selectedIndex = mode.ordinal,
                onSelect = { index ->
                    MediaScreensaverSettingsStore.setPlaybackMode(
                        context,
                        MediaPlaybackMode.entries[index],
                    )
                    reload()
                },
            )
        }
        SettingsRegistry.CUSTOM_BEHAVIOR_REVEAL -> {
            val pace = state.behavior.revealPace
            SegmentedRow(
                options = listOf(
                    stringResource(R.string.compose_reveal_standard),
                    stringResource(R.string.compose_reveal_slow),
                ),
                selectedIndex = pace.ordinal,
                onSelect = { index ->
                    LockBehaviorSettings.setRevealPace(context, RevealPace.entries[index])
                    reload()
                },
            )
        }
        SettingsRegistry.CUSTOM_BEHAVIOR_TIERS -> HapticTiers(state.behavior.hapticTierMs) { index, next ->
            val updated = state.behavior.hapticTierMs.toMutableList()
            updated[index] = next
            LockBehaviorSettings.setHapticTierMs(context, updated)
            reload()
        }
        SettingsRegistry.CUSTOM_SETTINGS_THEME -> {
            val mode = ThemeMode.load(context)
            SegmentedRow(
                options = listOf(
                    stringResource(R.string.compose_theme_system),
                    stringResource(R.string.compose_theme_light),
                    stringResource(R.string.compose_theme_dark),
                ),
                selectedIndex = mode.ordinal,
                onSelect = { index ->
                    ThemeMode.save(context, ThemeMode.entries[index])
                    // 1.9.8：主题要换窗口底色/状态栏，仍然得重建；用 findActivity 是因为
                    // LocalContext 现在可能是语言包装后的 ContextWrapper，不再是 Activity 本身。
                    context.findActivity()?.recreate()
                },
            )
        }
        SettingsRegistry.CUSTOM_ADVANCED_SERVICE -> ServiceButtons(context)
        SettingsRegistry.CUSTOM_ADVANCED_ABOUT -> AboutBlock(context)
        SettingsRegistry.CUSTOM_MEDIA_LIBRARY -> MediaLibraryBlock(state.media, reload, onChangeMediaRoot)
        SettingsRegistry.CUSTOM_MEDIA_PLATFORM -> PlatformFilterBlock(state.media, reload)
        SettingsRegistry.CUSTOM_MEDIA_CORNERS -> MediaCornersBlock(state.media, reload)
        SettingsRegistry.CUSTOM_MEDIA_QUIET_TIMES -> QuietTimesBlock(state.media, reload)
        SettingsRegistry.CUSTOM_MEDIA_RESET -> ResetBlock(
            title = stringResource(R.string.media_restore),
            message = stringResource(R.string.reset_confirm_message),
            onReset = {
                MediaScreensaverSettingsStore.reset(context)
                lightToastDone(R.string.media_restored)
                reload()
            },
        )
        SettingsRegistry.CUSTOM_BEHAVIOR_RESET -> BehaviorResetBlock(reload)
        SettingsRegistry.CUSTOM_ADVANCED_BACKUP -> BackupBlock(onExportBackup, onImportBackup)
        SettingsRegistry.CUSTOM_ADVANCED_INPUT -> InputBlock(context, onOpenWizard)
        SettingsRegistry.CUSTOM_ADVANCED_DIAG -> DiagnosticsBlock(onExportDiagnostics)
        else -> FallbackRow(item = item)
    }
}

@Composable
private fun HapticTiers(
    tiers: List<Int>,
    onCycle: (Int, Int) -> Unit,
) {
    val colors = LocalDongDongColors.current
    val names = listOf(
        stringResource(R.string.compose_haptic_light),
        stringResource(R.string.compose_haptic_medium),
        stringResource(R.string.compose_haptic_strong),
    )
    val presets = listOf(32, 50, 130)
    // 1.9.8（行为页一屏化，工单③）：三格原来只有按下的水波纹、没有焦点态，手柄切过来看不出
    // 现在停在哪一格。与分段条同一套反馈：焦点格 2dp 主色边框 + 1.02 放大。
    var focusedIndex by remember { mutableIntStateOf(-1) }
    // 1.9.8 density pass: the three tier blocks were 11sp label + 15sp number with no capsule,
    // while the same page's slider rows show numbers in a 12sp monospace value chip. Unified on
    // the slider's capsule so numbers read the same everywhere, and widened the gap from 6dp to 8dp
    // to match the card's block rhythm.
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        names.forEachIndexed { index, name ->
            val current = tiers.getOrElse(index) { presets[index] }
            val focused = index == focusedIndex
            Column(
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        val scale = if (focused) 1.02f else 1f
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.chip)
                    .border(
                        width = 2.dp,
                        color = if (focused) colors.primary else colors.border,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .focusSlot()
                    .onFocusChanged {
                        if (it.isFocused) focusedIndex = index
                        else if (focusedIndex == index) focusedIndex = -1
                    }
                    .clickable {
                        val next = presets[(presets.indexOf(current).let { if (it < 0) -1 else it } + 1) % presets.size]
                        onCycle(index, next)
                    }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(text = name, fontSize = st(12f), color = colors.body)
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.valueChip)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "$current ms",
                        fontSize = st(12f),
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = colors.valueChipText,
                    )
                }
            }
        }
    }
}

@SuppressLint("BatteryLife")
@Composable
private fun ServiceButtons(context: Context) {
    // 回到设置页（ON_RESUME）时刷新服务 / 后台运行 / 系统锁屏三项状态。
    val lifecycleOwner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) tick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val serviceEnabled = remember(tick) { isAccessibilityServiceEnabled(context) }
    val serviceHint = SystemIntegrationStatus.serviceHint(serviceEnabled)
    val batteryHint = remember(tick) {
        SystemIntegrationStatus.batteryHint(isIgnoringBatteryOptimizations(context))
    }
    val lockHint = remember(tick) {
        SystemIntegrationStatus.lockScreenHint(
            isDeviceSecure(context),
            isLockScreenDisabled(),
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // 1.9.8（高级页重构）：三行是整行条目（整行可点、整行可聚焦、右端带 ›）；
        // 每行标题右侧挂一枚同尺寸状态胶囊，服务关闭时第一行仍以主色强调。
        ServiceActionRow(
            title = stringResource(R.string.open_accessibility_settings),
            hint = serviceHint,
            emphasized = !serviceEnabled,
            onClick = {
            runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            },
        )
        ServiceActionRow(
            title = stringResource(R.string.compose_battery_settings),
            hint = batteryHint,
            onClick = {
                val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                if (power.isIgnoringBatteryOptimizations(context.packageName)) {
                    lightToastDone(R.string.compose_battery_allowed)
                } else {
                    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                        .setData(Uri.parse("package:${context.packageName}"))
                    runCatching { context.startActivity(direct) }.onFailure {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    }
                }
            },
        )
        ServiceActionRow(
            title = stringResource(R.string.compose_system_lock_settings),
            hint = lockHint,
            onClick = {
                runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
            },
        )
    }
}

/**
 * 系统集成卡的动作行：与 [ActionRow] 同一套整行可点/焦点环/强调样式，标题右侧挂一枚
 * 固定尺寸的状态胶囊（三行同宽同高、右缘对齐）。徽标只显示短状态，长说明不再塞进行内。
 */
@Composable
private fun ServiceActionRow(
    title: String,
    hint: IntegrationHint,
    emphasized: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalDongDongColors.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val background = when {
        emphasized && focused -> colors.primary.copy(alpha = if (colors.isDark) 0.26f else 0.16f)
        emphasized -> colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.10f)
        focused -> colors.chip
        else -> Color.Transparent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(shape)
            // focusSlot 必须排在 clickable 之前，否则收不到焦点事件（同 ActionRow）。
            .focusSlot()
            .onFocusChanged { focused = it.isFocused }
            .background(background)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = when {
                    focused -> colors.primary
                    emphasized -> colors.primary.copy(alpha = 0.45f)
                    else -> colors.border
                },
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = st(13f),
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Medium,
            color = if (emphasized) colors.primary else colors.text,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        ServiceStatusPill(hint)
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = "›", fontSize = st(16f), color = colors.muted)
    }
}

/** 三行状态徽标固定同宽（能容下中英文最长文案），三行右缘因此对齐。 */
private val ServiceStatusPillWidth = 112.dp

@Composable
private fun ServiceStatusPill(hint: IntegrationHint) {
    val colors = LocalDongDongColors.current
    val (bg, fg) = when (hint.level) {
        IntegrationHintLevel.OK -> colors.statusOnBg to colors.statusOnText
        IntegrationHintLevel.WARN -> colors.warnSurface to colors.statusOffText
        IntegrationHintLevel.NEUTRAL -> colors.chip to colors.muted
    }
    Text(
        text = stringResource(hint.messageRes),
        fontSize = st(11f),
        fontWeight = FontWeight.Bold,
        color = fg,
        maxLines = 1,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .width(ServiceStatusPillWidth)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

/** 后台运行白名单读数；拿不到（含 @Preview / 系统服务异常）返回 null，展示中性提示。 */
private fun isIgnoringBatteryOptimizations(context: Context): Boolean? = runCatching {
    val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    power?.isIgnoringBatteryOptimizations(context.packageName)
}.getOrNull()

/** 系统是否设了安全锁屏（PIN / 图案 / 密码 / 生物识别）；拿不到返回 null，不猜状态。 */
private fun isDeviceSecure(context: Context): Boolean? = runCatching {
    val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    keyguard?.isDeviceSecure()
}.getOrNull()

/**
 * 系统锁屏是否已禁用（滑动锁屏关闭，与 `locksettings get-disabled` 同一判据）。
 *
 * KeyguardManager 只回答「有没有安全锁」，区分不出滑动锁屏开关。唯一可靠的判据是系统
 * lock_settings 服务的 ILockSettings.getBoolean("lockscreen.disabled", false, 0)
 * （LockPatternUtils.isLockScreenDisabled 走同一路径）。逐机静态核对 + 实测：
 * - Android 12（SDK 31，KPA / KPA2 实测）：hiddenapi 为 unsupported，SELinux 允许
 *   untrusted_app find lock_settings_service，服务端 checkReadPermission 只拦通讯录 /
 *   密码类键，lockscreen.disabled 可读。
 * - Android 10（SDK 29，一加3）：SELinux 拒绝 untrusted_app find lock_settings_service
 *   （avc denied），getService 直接返回 null，binder 拿不到；代理方法也是 max-target-o。
 * - Android 14（SDK 34，477V / vivo）：代理方法为 max-target-o 反射被拒；服务端
 *   checkDatabaseReadPermission 要求 ACCESS_KEYGUARD_SECURE_STORAGE（signature|privileged），
 *   即便改用原始 IBinder.transact 也会 SecurityException。
 * 因此只在 Android 12（SDK 31..32）探测，其余版本直接返回 null，避免刷无谓的隐藏 API /
 * SELinux 拒绝日志。Settings.Secure 的 lockscreen.disabled 实测不随 `locksettings
 * set-disabled` 更新（477V / 一加3 切 false 后仍为 1，KPA2 恒 0），任何版本都不能当判据。
 * 读不到返回 null，由调用方显示「无法确认」，不猜。
 */
@SuppressLint("PrivateApi")
private fun isLockScreenDisabled(): Boolean? {
    if (Build.VERSION.SDK_INT !in 31..32) return null
    return runCatching {
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java)
            .invoke(null, "lock_settings") as? android.os.IBinder ?: return null
        val lockSettings = Class.forName("com.android.internal.widget.ILockSettings\$Stub")
            .getMethod("asInterface", android.os.IBinder::class.java)
            .invoke(null, binder) ?: return null
        lockSettings.javaClass
            .getMethod(
                "getBoolean",
                String::class.java,
                Boolean::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            .invoke(lockSettings, "lockscreen.disabled", false, 0) as? Boolean
    }.getOrNull()
}

@Composable
private fun AboutBlock(context: Context) {
    val colors = LocalDongDongColors.current
    var showPrivacy by remember { mutableStateOf(false) }
    val version = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "2.0.3"
    }
    Text(
        text = stringResource(R.string.about_version, version),
        fontSize = st(13f),
        fontWeight = FontWeight.Bold,
        color = colors.text,
    )
    Text(
        text = stringResource(R.string.compose_about_privacy_body),
        fontSize = st(11f),
        lineHeight = st(15f),
        color = colors.muted,
        modifier = Modifier.padding(top = 4.dp),
    )
    // 1.9.8（高级页重构）：项目主页与隐私政策原来是两行彩色小字，混在说明文字里分不清哪些能点。
    // 改成一浅一深两个整行条目，位置固定、可聚焦。
    Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ActionRow(
            title = stringResource(R.string.about_credit),
            // 夜间自查（360dp vivo / 411dp 一加3）：署名 +「点这一行打开上游项目」在 2 行内放不下，
            // 尾巴被裁掉。这是整段需要读的署名，不截断，按可用宽度自然换行（中文最多 4 行）。
            titleMaxLines = Int.MAX_VALUE,
            onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UPSTREAM_URL)))
                }.onFailure {
                    lightToast(R.string.about_link_failed)
                }
            },
        )
        ActionRow(
            title = stringResource(R.string.about_privacy_title),
            onClick = { showPrivacy = true },
        )
    }
    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { Text(stringResource(R.string.about_privacy_title)) },
            text = { Text(stringResource(R.string.about_privacy_body)) },
            confirmButton = {
                TextButton(onClick = { showPrivacy = false }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }
    Text(
        text = stringResource(R.string.language_title),
        fontSize = st(11f),
        color = colors.muted,
        modifier = Modifier.padding(top = 10.dp),
    )
    SegmentedRow(
        options = listOf(
            stringResource(R.string.language_system),
            stringResource(R.string.language_zh),
            stringResource(R.string.language_en),
        ),
        selectedIndex = AppLanguage.current(context),
        onSelect = { index ->
            if (index != AppLanguage.current(context)) {
                AppLanguage.save(context, index)
                lightToast(R.string.language_changed)
                // 1.9.8: 语言仍然走 recreate（只有重建才能让对话框、原生 AlertDialog 一起换语言），
                // 「不跳回锁屏页」由 ComposeSettingsApp 里 rememberSaveable 的 Tab 状态负责。
                context.findActivity()?.recreate()
            }
        },
    )
}

@Composable
private fun FallbackRow(item: SettingsItem) {
    val colors = LocalDongDongColors.current
    val title = when (item.customId) {
        SettingsRegistry.CUSTOM_MEDIA_CORNERS -> stringResource(R.string.compose_fallback_corners)
        SettingsRegistry.CUSTOM_MEDIA_QUIET_TIMES -> stringResource(R.string.compose_fallback_quiet)
        SettingsRegistry.CUSTOM_MEDIA_RESET -> stringResource(R.string.compose_fallback_media_reset)
        SettingsRegistry.CUSTOM_BEHAVIOR_RESET -> stringResource(R.string.compose_fallback_behavior_reset)
        SettingsRegistry.CUSTOM_ADVANCED_BACKUP -> stringResource(R.string.compose_fallback_backup)
        SettingsRegistry.CUSTOM_ADVANCED_INPUT -> stringResource(R.string.compose_fallback_input)
        SettingsRegistry.CUSTOM_ADVANCED_DIAG -> stringResource(R.string.compose_fallback_diag)
        else -> if (item.titleRes != 0) stringResource(item.titleRes) else item.key
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = st(14f),
                color = colors.text,
            )
            Text(
                text = stringResource(R.string.compose_not_migrated),
                fontSize = st(12f),
                color = colors.muted,
            )
        }
    }
}

private const val UPSTREAM_URL = "https://github.com/ikanam/TriplePressUnlock"
