package com.dongdong.unlock.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dongdong.unlock.ColorPalette
import com.dongdong.unlock.DOT_COLOR_FOLLOW_TEXT
import com.dongdong.unlock.DotShape
import com.dongdong.unlock.IconColorMode
import com.dongdong.unlock.LockAppearance
import com.dongdong.unlock.LockAppearanceSettings
import com.dongdong.unlock.LockBackgroundImageLoader
import com.dongdong.unlock.LockBehaviorSettings
import com.dongdong.unlock.LockIconShape
import com.dongdong.unlock.PaletteSwatch
import com.dongdong.unlock.R
import com.dongdong.unlock.dotColorOr
import java.util.Calendar
import java.util.Locale
import androidx.compose.ui.unit.Dp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
internal fun AppearanceScreen(
    appearance: LockAppearance,
    onUpdate: ((android.content.Context) -> Unit) -> Unit,
    onPickBackgroundImage: () -> Unit,
    onRemoveBackgroundImage: () -> Unit,
    onBackgroundColor: (Int) -> Unit,
    onResetAppearance: () -> Unit,
    previewTimeText: String? = null,
    spec: ComposeLayoutSpec,
    showPreview: Boolean = true,
    onCustomBackgroundColor: (Int) -> Unit = onBackgroundColor,
    scrollToBlockKey: String? = null,
    onScrollToBlockDone: () -> Unit = {},
) {
    var confirmReset by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // P-01 b: the appearance page used to reload behavior prefs on every
    // recomposition (including every scroll frame). The page only needs the
    // screen-off seconds, and the card owns edits after the first load.
    val behavior = remember { LockBehaviorSettings.load(context) }
    ResponsiveSettingsPage(
        title = stringResource(R.string.settings_tab_appearance),
        summary = stringResource(R.string.appearance_summary),
        spec = spec,
        header = if (showPreview) {
            {
                PreviewCard(
                    appearance = appearance,
                    onReset = { confirmReset = true },
                    previewTimeText = previewTimeText,
                )
            }
        } else {
            null
        },
        blocks = listOf(
            SettingsBlock("appearance-background") {
                BackgroundCard(
                    appearance = appearance,
                    onPickBackgroundImage = onPickBackgroundImage,
                    onRemoveBackgroundImage = onRemoveBackgroundImage,
                    onBackgroundColor = onBackgroundColor,
                    onCustomBackgroundColor = onCustomBackgroundColor,
                )
            },
            SettingsBlock("appearance-time") {
                TimeCard(
                    appearance = appearance,
                    screenOffSeconds = behavior.screenOffSeconds,
                    onUpdate = onUpdate,
                )
            },
            SettingsBlock("appearance-icon") { IconCard(appearance = appearance, onUpdate = onUpdate) },
            SettingsBlock("appearance-text") { TextCard(appearance = appearance, onUpdate = onUpdate) },
            SettingsBlock("appearance-dot", span = spec.columns) {
                DotCard(appearance = appearance, onUpdate = onUpdate)
            },
        ),
        scrollToBlockKey = scrollToBlockKey,
        onScrollToBlockDone = onScrollToBlockDone,
    )
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.restore_default_appearance)) },
            text = { Text(stringResource(R.string.compose_reset_appearance_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmReset = false
                        onResetAppearance()
                    },
                ) { Text(stringResource(R.string.restore_default_appearance)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

/** ≥1100 dp: the preview moves to its own column instead of the page header. */
@Composable
internal fun AppearanceSidePreview(
    appearance: LockAppearance,
    previewTimeText: String?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDongDongColors.current
    Column(modifier = modifier.background(colors.rail).padding(12.dp)) {
        Text(
            text = stringResource(R.string.settings_tab_appearance),
            fontSize = st(12f),
            fontWeight = FontWeight.Bold,
            color = colors.muted,
        )
        Spacer(modifier = Modifier.height(8.dp))
        PreviewCard(
            appearance = appearance,
            onReset = {},
            previewTimeText = previewTimeText,
        )
    }
}

@android.annotation.SuppressLint("DiscouragedApi")
@Composable
private fun PreviewCard(
    appearance: LockAppearance,
    onReset: () -> Unit,
    previewTimeText: String? = null,
) {
    val context = LocalContext.current
    val uri = appearance.backgroundImageUri
    val bitmap = remember(uri) {
        uri?.let {
            runCatching { LockBackgroundImageLoader.load(context, it, 800, 420) }.getOrNull()
        }
    }
    val textColor = Color(appearance.textColor).copy(alpha = appearance.textOpacity / 100f)
    val dotColor = Color(appearance.dotColorOr(appearance.textColor))
        .copy(alpha = appearance.textOpacity / 100f)
    val eyeIconRes = remember(context) {
        val id = context.resources.getIdentifier("ic_eye", "drawable", context.packageName)
        if (id != 0) id else null
    }
    SettingCard(
        title = stringResource(R.string.appearance_preview_title),
        titleIconRes = eyeIconRes,
        titleEnd = { CompactResetButton(onClick = onReset) },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(appearance.backgroundColor)),
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.36f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.30f),
                                ),
                            ),
                        ),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = previewTimeText ?: previewTime(appearance.time24Hour),
                    fontSize = (13f * appearance.textScale / 100f).sp,
                    color = textColor,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (appearance.showBatteryPercent) {
                        Text(
                            text = "100%",
                            fontSize = (13f * appearance.textScale / 100f).sp,
                            color = textColor,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    BatteryGlyph(color = textColor, modifier = Modifier.width(18.dp).height(10.dp))
                }
            }
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (appearance.showHomeIcon) {
                    val iconColor = Color(appearance.iconColor)
                        .copy(alpha = appearance.iconOpacity / 100f)
                    val size = (56f * appearance.iconScale / 100f).coerceAtLeast(14f).dp
                    StarGlyph(
                        iconColor = iconColor,
                        mode = appearance.iconColorMode,
                        shape = appearance.iconShape,
                        modifier = Modifier.size(size),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
                if (appearance.showHomeText) {
                    Text(
                        text = stringResource(R.string.lock_prompt),
                        fontSize = (10f * appearance.textScale / 100f).sp,
                        color = textColor,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                DotRow(
                    shape = appearance.dotShape,
                    color = dotColor,
                    textScale = appearance.textScale,
                )
            }
        }
    }
}

/** Small battery outline used by the preview; the lock screen uses BatteryIconView. */
@Composable
private fun BatteryGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = 1.dp.toPx()
        val capWidth = 2.dp.toPx()
        val bodyWidth = (size.width - capWidth - stroke).coerceAtLeast(1f)
        val bodyHeight = (size.height - stroke).coerceAtLeast(1f)
        val inset = stroke / 2f
        drawRoundRect(
            color = color,
            topLeft = Offset(inset, inset),
            size = Size(bodyWidth, bodyHeight),
            cornerRadius = CornerRadius(2.dp.toPx()),
            style = Stroke(width = stroke),
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(inset + bodyWidth * 0.12f, inset + bodyHeight * 0.18f),
            size = Size(bodyWidth * 0.76f, bodyHeight * 0.64f),
            cornerRadius = CornerRadius(1.dp.toPx()),
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(inset + bodyWidth + stroke * 0.25f, size.height * 0.32f),
            size = Size(capWidth, size.height * 0.36f),
            cornerRadius = CornerRadius(1.dp.toPx()),
        )
    }
}

@Composable
private fun CompactResetButton(onClick: () -> Unit) {
    val colors = LocalDongDongColors.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .height(32.dp)
            .focusSlot()
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(colors.primary.copy(alpha = 0.08f))
            .border(1.dp, if (focused) colors.primary else colors.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.size(4.dp))
        Text(
            text = stringResource(R.string.restore_default_appearance),
            fontSize = st(12f),
            color = colors.primary,
        )
    }
}

@Composable
private fun StarGlyph(
    iconColor: Color,
    mode: IconColorMode,
    shape: LockIconShape,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (shape == LockIconShape.HOUSE) {
            val w = size.width
            val h = size.height
            val glyphSize = min(w, h)
            val cx = w / 2f
            val cy = h / 2f
            drawCircle(
                color = iconColor,
                radius = glyphSize * 0.445f,
                center = androidx.compose.ui.geometry.Offset(cx, cy),
                style = Stroke(width = glyphSize * 0.052f),
            )
            val house = Path().apply {
                fillType = PathFillType.EvenOdd
                moveTo(cx, h * 0.275f)
                lineTo(w * 0.235f, h * 0.485f)
                quadraticTo(w * 0.215f, h * 0.505f, w * 0.25f, h * 0.505f)
                lineTo(w * 0.305f, h * 0.505f)
                lineTo(w * 0.305f, h * 0.735f)
                quadraticTo(w * 0.305f, h * 0.755f, w * 0.325f, h * 0.755f)
                lineTo(w * 0.675f, h * 0.755f)
                quadraticTo(w * 0.695f, h * 0.755f, w * 0.695f, h * 0.735f)
                lineTo(w * 0.695f, h * 0.505f)
                lineTo(w * 0.75f, h * 0.505f)
                quadraticTo(w * 0.785f, h * 0.505f, w * 0.765f, h * 0.485f)
                close()
                addRect(
                    androidx.compose.ui.geometry.Rect(
                        w * 0.425f,
                        h * 0.535f,
                        w * 0.575f,
                        h * 0.655f,
                    ),
                )
            }
            drawPath(house, iconColor)
            return@Canvas
        }
        val cx = size.width / 2f
        val cy = size.height / 2f
        val outer = min(size.width, size.height) * 0.46f
        val inner = outer * 0.46f
        val path = Path()
        for (i in 0 until 10) {
            val radius = if (i % 2 == 0) outer else inner
            val angle = (-90f + i * 36f) * (Math.PI.toFloat() / 180f)
            val x = cx + radius * cos(angle)
            val y = cy + radius * sin(angle)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        val fill = when (mode) {
            IconColorMode.MONO -> iconColor
            IconColorMode.ORIGINAL, IconColorMode.FOLLOW -> Color(0xFFFFD54F)
        }
        drawPath(path, fill)
        val outline = when (mode) {
            IconColorMode.MONO -> null
            IconColorMode.ORIGINAL -> Color(0xFF1A1A1A)
            IconColorMode.FOLLOW -> iconColor
        }
        if (outline != null) {
            drawPath(path, outline, style = Stroke(width = 2.dp.toPx()))
        }
    }
}

@Composable
private fun DotRow(
    shape: DotShape,
    color: Color,
    textScale: Int,
) {
    // 1.9.8: the style picker was removed; the hint always starts hollow and fills.
    val glyph = when (shape) {
        DotShape.CIRCLE -> "○  ○  ○"
        DotShape.STAR -> "☆  ☆  ☆"
        DotShape.TRIANGLE -> "△  △  △"
        DotShape.SQUARE -> "□  □  □"
    }
    Text(
        text = glyph,
        fontSize = (12f * textScale / 100f).sp,
        color = color,
        letterSpacing = 1.sp,
    )
}

@Composable
private fun BackgroundCard(
    appearance: LockAppearance,
    onPickBackgroundImage: () -> Unit,
    onRemoveBackgroundImage: () -> Unit,
    onBackgroundColor: (Int) -> Unit,
    onCustomBackgroundColor: (Int) -> Unit,
) {
    val colors = LocalDongDongColors.current
    val uri = appearance.backgroundImageUri
    val context = LocalContext.current
    // 只在 URI 变化时查一次文件在不在，不在每帧里碰存储（KPA 的 SoC 弱）。
    val imageMissing = remember(uri) { uri != null && !backgroundImageExists(context, uri) }
    SettingCard(
        title = stringResource(R.string.background_title),
        titleIconRes = R.drawable.ic_image,
    ) {
        // 2026-12-13（用户）：这一行要和旁边「24 小时制」那类开关行同字号、同上下留白——14sp、
        // 上下各 6dp。原来写成 13.sp 的裸文本，既比右边一节字号小，也没有行内留白，两卡首行对不齐。
        Text(
            text = stringResource(R.string.background_color_value),
            fontSize = st(14f),
            color = colors.text,
            modifier = Modifier.padding(vertical = 6.dp),
        )
        UnifiedColorGrid(
            presets = ColorPalette.BACKGROUND,
            selected = appearance.backgroundColor,
            onPick = onBackgroundColor,
            onPickCustom = onCustomBackgroundColor,
            customSelected = appearance.backgroundCustomColor,
            customInitial = appearance.backgroundColor,
            fixedHead = ColorPalette.BACKGROUND_HOST,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(
                R.string.background_current,
                when {
                    uri == null -> backgroundColorLabel(
                        appearance.backgroundColor,
                        appearance.backgroundCustomColor,
                    )
                    imageMissing -> stringResource(R.string.background_missing)
                    else -> stringResource(R.string.background_custom_image)
                },
            ),
            fontSize = st(13f),
            color = if (imageMissing) colors.statusOffText else colors.body,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Spacer(modifier = Modifier.weight(1f))
        BackgroundImageButton(
            uri = appearance.backgroundImageUri,
            onPick = onPickBackgroundImage,
            onRemove = onRemoveBackgroundImage,
        )
    }
}

/** 背景色的可读名称：色板里有的用色名，自定义取色回退到 #RRGGBB。 */
@Composable
private fun backgroundColorLabel(color: Int, custom: Boolean): String {
    val nameRes = ColorPalette.backgroundNameRes(color)
    return if (!custom && nameRes != 0) {
        stringResource(nameRes)
    } else {
        "#%06X".format(color and 0xFFFFFF)
    }
}

/** 只判断文件还在不在；打不开一律当丢失，不抛出。 */
private fun backgroundImageExists(context: android.content.Context, uri: String): Boolean =
    runCatching {
        context.contentResolver.openFileDescriptor(android.net.Uri.parse(uri), "r")?.use { true }
            ?: false
    }.getOrDefault(false)

@Composable
private fun BackgroundImageButton(
    uri: String?,
    onPick: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = LocalDongDongColors.current
    var focused by remember { mutableStateOf(false) }
    val shape = CircleShape
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .focusSlot()
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(colors.chip)
            .border(1.dp, if (focused) colors.primary else colors.border, shape)
            .clickable(onClick = onPick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(
                if (uri == null) {
                    R.string.choose_background_image
                } else {
                    R.string.change_background_image
                },
            ),
            modifier = Modifier.weight(1f),
            fontSize = st(13f),
            color = if (uri == null) colors.primary else colors.body,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (uri != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.background_clear),
                    tint = colors.muted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun CompactClearIcon(onClick: () -> Unit) {
    val colors = LocalDongDongColors.current
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(30.dp)
            .focusSlot()
            .onFocusChanged { focused = it.isFocused }
            .clip(CircleShape)
            .border(1.dp, if (focused) colors.primary else Color.Transparent, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.background_clear),
            tint = colors.muted,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun TimeCard(
    appearance: LockAppearance,
    screenOffSeconds: Int,
    onUpdate: ((android.content.Context) -> Unit) -> Unit,
) {
    SettingCard(
        title = stringResource(R.string.time_display_title),
        titleIconRes = R.drawable.ic_clock,
    ) {
        SwitchRow(
            title = stringResource(R.string.time_24_hour_title),
            summary = stringResource(R.string.time_24_hour_summary),
            checked = appearance.time24Hour,
            onCheckedChange = { value ->
                onUpdate { LockAppearanceSettings.setTime24Hour(it, value) }
            },
        )
        SwitchRow(
            title = stringResource(R.string.show_battery_percent_title),
            summary = stringResource(R.string.show_battery_percent_summary),
            checked = appearance.showBatteryPercent,
            onCheckedChange = { value ->
                onUpdate { LockAppearanceSettings.setShowBatteryPercent(it, value) }
            },
        )
        SliderRow(
            title = stringResource(R.string.screen_off_timeout_label),
            // 1.9.8 用户反馈「外观页（锁屏）这一行老界面有「?」」：外观页是自绘卡片，
            // 不走注册表的 helpRes，所以在这里单独挂一条专用说明（轮播时长那条讲的是另一个开关）。
            helpTitle = stringResource(R.string.screen_off_timeout_label),
            helpBody = stringResource(R.string.help_screen_off_body),
            value = screenOffSeconds,
            min = LockBehaviorSettings.MIN_SCREEN_OFF_SECONDS,
            max = LockBehaviorSettings.MAX_SCREEN_OFF_SECONDS,
            suffix = stringResource(R.string.compose_seconds_suffix),
            onCommit = { value ->
                onUpdate { LockBehaviorSettings.setScreenOffSeconds(it, value) }
            },
        )
    }
}

@Composable
private fun IconCard(
    appearance: LockAppearance,
    onUpdate: ((android.content.Context) -> Unit) -> Unit,
) {
    val colors = LocalDongDongColors.current
    SettingCard(
        title = stringResource(R.string.icon_style_title),
        titleIconRes = R.drawable.ic_theme,
    ) {
        SwitchRow(
            title = stringResource(R.string.icon_visible_title),
            summary = if (appearance.showHomeIcon) {
                null
            } else {
                stringResource(R.string.icon_visible_summary)
            },
            checked = appearance.showHomeIcon,
            summaryBelow = true,
            onCheckedChange = { value ->
                onUpdate { LockAppearanceSettings.setShowHomeIcon(it, value) }
            },
        )
        AnimatedVisibility(visible = appearance.showHomeIcon) {
            Column {
                SliderRow(
                    title = stringResource(R.string.icon_size_label),
                    value = appearance.iconScale,
                    min = LockAppearanceSettings.MIN_SCALE,
                    max = LockAppearanceSettings.MAX_SCALE,
                    suffix = "%",
                    onCommit = { value ->
                        onUpdate { LockAppearanceSettings.setIconScale(it, value) }
                    },
                )
                SliderRow(
                    title = stringResource(R.string.icon_opacity_label),
                    value = appearance.iconOpacity,
                    min = LockAppearanceSettings.MIN_OPACITY,
                    max = LockAppearanceSettings.MAX_OPACITY,
                    suffix = "%",
                    onCommit = { value ->
                        onUpdate { LockAppearanceSettings.setIconOpacity(it, value) }
                    },
                )
                // 图标颜色（057 的原意）：只保留单色染色，取色即等于「纯色」模式。
                // 「图标配色」三态是想法池对单子的扩写，2026-12-13 用户拍板不做，故不摆这行。
                Text(
                    text = stringResource(R.string.icon_color_value),
                    fontSize = st(13f),
                    color = colors.body,
                    // 1.9.8 用户反馈「图标颜色、文字颜色不平」：这里比文字卡多压了 10dp 上边距，
                    // 两卡并排时色板行整体低 15px（1.5x 屏）。删掉，跟文字卡同一套纵向节奏。
                )
                Spacer(modifier = Modifier.height(6.dp))
                UnifiedColorGrid(
                    presets = ColorPalette.FOREGROUND,
                    selected = appearance.iconColor,
                    onPick = { color ->
                        onUpdate {
                            LockAppearanceSettings.setIconColor(it, color)
                            LockAppearanceSettings.setIconColorMode(it, IconColorMode.MONO)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun TextCard(
    appearance: LockAppearance,
    onUpdate: ((android.content.Context) -> Unit) -> Unit,
) {
    SettingCard(
        title = stringResource(R.string.text_style_title),
        titleIconRes = R.drawable.ic_text,
    ) {
        SwitchRow(
            title = stringResource(R.string.text_visible_title),
            summary = if (appearance.showHomeText) {
                null
            } else {
                stringResource(R.string.text_visible_summary)
            },
            checked = appearance.showHomeText,
            summaryBelow = true,
            onCheckedChange = { value ->
                onUpdate { LockAppearanceSettings.setShowHomeText(it, value) }
            },
        )
        SliderRow(
            title = stringResource(R.string.text_size_label),
            value = appearance.textScale,
            min = LockAppearanceSettings.MIN_SCALE,
            max = LockAppearanceSettings.MAX_SCALE,
            suffix = "%",
            onCommit = { value ->
                onUpdate { LockAppearanceSettings.setTextScale(it, value) }
            },
        )
        SliderRow(
            title = stringResource(R.string.text_opacity_label),
            value = appearance.textOpacity,
            min = LockAppearanceSettings.MIN_OPACITY,
            max = LockAppearanceSettings.MAX_OPACITY,
            suffix = "%",
            onCommit = { value ->
                onUpdate { LockAppearanceSettings.setTextOpacity(it, value) }
            },
        )
        Text(
            text = stringResource(R.string.text_color_value),
            fontSize = st(13f),
            color = LocalDongDongColors.current.body,
        )
        Spacer(modifier = Modifier.height(6.dp))
        UnifiedColorGrid(
            presets = ColorPalette.FOREGROUND,
            selected = appearance.textColor,
            onPick = { color ->
                onUpdate { LockAppearanceSettings.setTextColor(it, color) }
            },
        )
    }
}

@Composable
private fun DotCard(
    appearance: LockAppearance,
    onUpdate: ((android.content.Context) -> Unit) -> Unit,
) {
    val colors = LocalDongDongColors.current
    SettingCard(
        title = stringResource(R.string.triple_tap_settings_title),
        titleIconRes = R.drawable.ic_vibrate,
    ) {
        Text(
            text = stringResource(R.string.dot_shape_title),
            fontSize = st(13f),
            color = colors.body,
            modifier = Modifier.padding(top = 10.dp),
        )
        Spacer(modifier = Modifier.height(6.dp))
        SegmentedRow(
            options = listOf(
                stringResource(R.string.dot_shape_circle),
                stringResource(R.string.dot_shape_star),
                stringResource(R.string.dot_shape_triangle),
                stringResource(R.string.dot_shape_square),
            ),
            selectedIndex = appearance.dotShape.ordinal,
            onSelect = { index ->
                onUpdate {
                    LockAppearanceSettings.setDotShape(it, DotShape.entries[index])
                }
            },
        )
        // "跟随文字"按钮原来摆在色板右侧，占掉 120dp 左右，色板只剩 6 列宽、第三行放不下
        // 13 个预设只好退回 12 格。挪到标题行右侧后色板能占满卡片宽度，13 预设 + 自定义
        // 正好 7 列两行（卡片更窄时 UnifiedColorGrid 自动退回 12 格）。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.dot_color_title),
                fontSize = st(13f),
                color = colors.body,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    onUpdate { LockAppearanceSettings.setDotColor(it, DOT_COLOR_FOLLOW_TEXT) }
                },
                modifier = Modifier.heightIn(min = 32.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text(
                    text = stringResource(R.string.compose_follow_text),
                    fontSize = st(12f),
                    fontWeight = if (appearance.dotColor == DOT_COLOR_FOLLOW_TEXT) {
                        FontWeight.Bold
                    } else {
                        FontWeight.Normal
                    },
                    color = if (appearance.dotColor == DOT_COLOR_FOLLOW_TEXT) {
                        colors.primary
                    } else {
                        colors.muted
                    },
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        UnifiedColorGrid(
            presets = ColorPalette.FOREGROUND,
            selected = appearance.dotColor,
            onPick = { color ->
                onUpdate { LockAppearanceSettings.setDotColor(it, color) }
            },
            customInitial = if (appearance.dotColor == DOT_COLOR_FOLLOW_TEXT) {
                appearance.textColor
            } else {
                appearance.dotColor
            },
            // 三击设置的形状色块只摆一排：间距跟上面"文字颜色"那排一致，
            // 宽度能塞几个就摆几个，不换行（换行会显得稀、而且尾行容易只剩一格）。
            presetLimit = 13,
            singleRow = true,
        )
    }
}

private fun previewTime(time24Hour: Boolean): String {
    val calendar = Calendar.getInstance()
    val hour = calendar.get(Calendar.HOUR_OF_DAY)
    val minute = calendar.get(Calendar.MINUTE)
    return if (time24Hour) {
        String.format(Locale.US, "%02d:%02d", hour, minute)
    } else {
        val displayHour = if (hour % 12 == 0) 12 else hour % 12
        val meridiem = if (hour < 12) "AM" else "PM"
        String.format(Locale.US, "%d:%02d %s", displayHour, minute, meridiem)
    }
}
