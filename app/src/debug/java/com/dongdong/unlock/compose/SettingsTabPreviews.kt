package com.dongdong.unlock.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.dongdong.unlock.LockAppearance
import com.dongdong.unlock.LockAppearanceSettings

/**
 * Android Studio 预览入口：标准 @Preview 只放在 debug 源集，
 * 与 screenshotTest 的 @PreviewTest 参考图并存，互不影响 CI。
 * 预览参数变化时先刷新 AS 的资源索引，避免旧 R 类缓存导致 ic_eye 之类字段误报。
 */

@Preview(
    name = "KPA-appearance",
    device = "spec:width=960px,height=640px,dpi=240",
    locale = "zh-rCN",
    showBackground = true,
)
@Composable
fun TabAppearancePreview() = TabPreviewPage(SettingsTab.APPEARANCE)

@Preview(
    name = "KPA-media",
    device = "spec:width=960px,height=640px,dpi=240",
    locale = "zh-rCN",
    showBackground = true,
)
@Composable
fun TabMediaPreview() = TabPreviewPage(SettingsTab.MEDIA, mediaEnabled = true)

@Preview(
    name = "KPA-behavior",
    device = "spec:width=960px,height=640px,dpi=240",
    locale = "zh-rCN",
    showBackground = true,
)
@Composable
fun TabBehaviorPreview() = TabPreviewPage(SettingsTab.BEHAVIOR)

@Preview(
    name = "KPA-advanced",
    device = "spec:width=960px,height=640px,dpi=240",
    locale = "zh-rCN",
    showBackground = true,
)
@Composable
fun TabAdvancedPreview() = TabPreviewPage(SettingsTab.ADVANCED)

@Preview(
    name = "720p-appearance",
    device = "spec:width=1280px,height=720px,dpi=320",
    locale = "zh-rCN",
    showBackground = true,
)
@Composable
fun TabAppearanceWidePreview() = TabPreviewPage(SettingsTab.APPEARANCE)

@Preview(
    name = "720p-media",
    device = "spec:width=1280px,height=720px,dpi=320",
    locale = "zh-rCN",
    showBackground = true,
)
@Composable
fun TabMediaWidePreview() = TabPreviewPage(SettingsTab.MEDIA, mediaEnabled = true)

@Preview(
    name = "720p-behavior",
    device = "spec:width=1280px,height=720px,dpi=320",
    locale = "zh-rCN",
    showBackground = true,
)
@Composable
fun TabBehaviorWidePreview() = TabPreviewPage(SettingsTab.BEHAVIOR)

@Preview(
    name = "720p-advanced",
    device = "spec:width=1280px,height=720px,dpi=320",
    locale = "zh-rCN",
    showBackground = true,
)
@Composable
fun TabAdvancedWidePreview() = TabPreviewPage(SettingsTab.ADVANCED)

@Preview(
    name = "appearance-light",
    device = "spec:width=960px,height=640px,dpi=240",
    locale = "zh-rCN",
    showBackground = true,
)
@Composable
fun TabAppearanceLightPreview() = TabPreviewPage(SettingsTab.APPEARANCE, dark = false)

@Preview(
    name = "appearance-en",
    device = "spec:width=960px,height=640px,dpi=240",
    locale = "en",
    showBackground = true,
)
@Composable
fun TabAppearanceEnPreview() = TabPreviewPage(
    SettingsTab.APPEARANCE,
    timeText = "10:30 PM",
    time24 = false,
)

@Composable
private fun TabPreviewPage(
    tab: SettingsTab,
    dark: Boolean = true,
    timeText: String = "22:30",
    time24: Boolean = true,
    mediaEnabled: Boolean = false,
) {
    DongDongTheme(dark = dark) {
        ComposeSettingsApp(
            appearance = previewAppearance(time24),
            onUpdate = {},
            onPickBackgroundImage = {},
            onRemoveBackgroundImage = {},
            onBackgroundColor = {},
            onResetAppearance = {},
            onOpenWizard = {},
            onChangeMediaRoot = {},
            onExportBackup = {},
            onImportBackup = {},
            onExportDiagnostics = {},
            initialTab = tab,
            previewTimeText = timeText,
            previewMediaRoot = "/storage/emulated/0/ES-DE/downloaded_media",
            previewTianmaRoot = "/storage/emulated/0/Roms",
            // 媒体页关着总开关时只剩一张开关卡，预览看不出任何排版；预览入口默认按「已开启」渲染。
            previewMediaEnabled = mediaEnabled,
        )
    }
}

private fun previewAppearance(time24Hour: Boolean) = LockAppearance(
    backgroundImageUri = null,
    backgroundColor = LockAppearanceSettings.DEFAULT_BACKGROUND_COLOR,
    iconColor = LockAppearanceSettings.DEFAULT_ICON_COLOR,
    textColor = LockAppearanceSettings.DEFAULT_TEXT_COLOR,
    iconScale = LockAppearanceSettings.DEFAULT_SCALE,
    iconOpacity = LockAppearanceSettings.DEFAULT_OPACITY,
    textScale = LockAppearanceSettings.DEFAULT_SCALE,
    textOpacity = LockAppearanceSettings.DEFAULT_OPACITY,
    time24Hour = time24Hour,
    showHomeIcon = true,
    showBatteryPercent = true,
    dotStyle = LockAppearanceSettings.DEFAULT_DOT_STYLE,
)
