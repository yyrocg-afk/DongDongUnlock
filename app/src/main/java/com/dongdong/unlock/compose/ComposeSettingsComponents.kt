package com.dongdong.unlock.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.dongdong.unlock.ColorSampling
import com.dongdong.unlock.PaletteSwatch
import com.dongdong.unlock.R
import android.view.KeyEvent as NativeKeyEvent
import kotlin.math.abs
import kotlin.math.roundToInt

private val RowShape = RoundedCornerShape(12.dp)
private val CardShape = RoundedCornerShape(16.dp)

/**
 * ID-126：整行设置项的焦点环画在行外侧并留 [gap] 间隙，不占用布局、也不贴住/压到
 * 行首文字与尾部控件；未聚焦不画。必须在 `.clip(...)` 之前使用，环才不会被裁掉。
 */
private fun Modifier.focusRingOutside(
    focused: Boolean,
    color: Color,
    cornerRadius: Dp,
    gap: Dp = 1.5.dp,
    stroke: Dp = 2.dp,
): Modifier = drawWithContent {
    drawContent()
    if (!focused) return@drawWithContent
    val strokePx = stroke.toPx()
    val expand = gap.toPx() + strokePx / 2f
    drawRoundRect(
        color = color,
        topLeft = Offset(-expand, -expand),
        size = Size(size.width + expand * 2f, size.height + expand * 2f),
        cornerRadius = CornerRadius(cornerRadius.toPx() + expand, cornerRadius.toPx() + expand),
        style = Stroke(width = strokePx),
    )
}

@Composable
internal fun SettingCard(
    title: String? = null,
    titleIconRes: Int? = null,
    titleEnd: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalDongDongColors.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (LocalSettingCardFillHeight.current) Modifier.fillMaxHeight() else Modifier,
            ),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = colors.cardElevation),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (LocalSettingCardFillHeight.current) Modifier.fillMaxHeight() else Modifier,
                )
                // 1.9.8 spacing pass: card edge 14dp vertical (was 16) and rows 6dp (was 8), so the
                // in-card row pitch is 12dp and the edge-to-text distance is 20dp — the gap between
                // two rows inside a card must stay smaller than the gap between two cards, otherwise
                // cards read as one block and rows read as separate blocks.
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (titleIconRes != null) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.badgeBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(titleIconRes),
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = title,
                        fontSize = st(16f),
                        fontWeight = FontWeight.Bold,
                        color = colors.primary,
                        modifier = Modifier.weight(1f),
                    )
                    titleEnd?.invoke()
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
            content()
        }
    }
}

/** Set by the responsive grid so cards in one row all paint the same height. */
internal val LocalSettingCardFillHeight = staticCompositionLocalOf { false }

/**
 * 1.9.8 帮助气泡（ID-：用户「老界面上有很多问号提示，现在看不到了」）。
 *
 * 旧 View 设置页在每一行的右端留了 16dp 的「?」圆点（`SettingsRenderer.helpMark`），点开是
 * `AlertDialog` + 一段说明；Compose 重做时整套没跟过来，提示文字只剩「摘要」一行，用户看到的
 * 就是干巴巴的灰字。这里按原意补回：20dp 圆点放在标题行尾（触摸比 16dp 稳），点开是
 * 标题 + 说明 + 「知道了」。
 *
 * 不做成整行可点：行本身已经有开关/滑杆/点击语义，再叠一个点击区会让「点一下到底改了谁」变得含糊。
 */
@Composable
internal fun HelpMark(title: String, body: String) {
    val colors = LocalDongDongColors.current
    var open by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(colors.badgeBg)
            .clickable { open = true }
            .focusProperties { canFocus = false }
            .semantics { contentDescription = title },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "?",
            // 1.9.8 用户反馈「问号没在圆圈中间」：「?」是单字符，系统字体的行盒上下留白不对称，
            // 居中排出来会整体偏下。关掉 includeFontPadding、把行高压成字号并让行高居中，
            // 字形才会落在圆心。
            style = LocalTextStyle.current.copy(
                fontSize = st(11f),
                lineHeight = st(11f),
                fontWeight = FontWeight.Bold,
                color = colors.primary,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.None,
                ),
            ),
        )
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = {
                Text(text = title, fontSize = st(16f), fontWeight = FontWeight.Bold, color = colors.text)
            },
            text = {
                // 13sp / 20sp 行距：旧对话框用的是系统默认 14sp 正文，中文在浅底上偏挤；
                // 这里按设置页的正文规格来，长句拆成短句后读起来是一段话而不是一堵字。
                Text(text = body, fontSize = st(13f), lineHeight = st(20f), color = colors.body)
            },
            confirmButton = {
                TextButton(onClick = { open = false }) {
                    Text(text = stringResource(R.string.help_dismiss), color = colors.primary)
                }
            },
            containerColor = colors.surface,
        )
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    summary: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    summaryBelow: Boolean = false,
    helpTitle: String? = null,
    helpBody: String? = null,
) {
    val colors = LocalDongDongColors.current
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val scale = if (focused) 1.02f else 1f
                scaleX = scale
                scaleY = scale
            }
            .focusSlot()
            .onFocusChanged { focused = it.isFocused }
            // ID-126：焦点环外置留间隙，行首文字与开关不再被描边压住。
            .focusRingOutside(focused = focused, color = colors.primary, cornerRadius = 12.dp)
            .clip(RowShape)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            // 1.9.8 spacing pass: rows used to carry a 10dp horizontal inset while the segmented
            // controls and group labels sat flush at the card's 16dp padding, so the left edge of a
            // card zig-zagged by 10dp from one row to the next. The tap target is unaffected (the
            // clickable modifier is applied before this padding), so the inset goes to zero and
            // every row in every card shares one left baseline.
            .padding(horizontal = 0.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        fontSize = st(14f),
                        color = if (enabled) colors.text else colors.offText,
                        modifier = Modifier.weight(1f),
                    )
                    if (helpTitle != null && helpBody != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        HelpMark(title = helpTitle, body = helpBody)
                    }
                }
                if (!summaryBelow && !summary.isNullOrBlank()) {
                    Text(
                        text = summary,
                        fontSize = st(12f),
                        lineHeight = st(16f),
                        color = if (enabled) colors.muted else colors.offText.copy(alpha = 0.6f),
                        // 1.9.8 phone pass: one line plus an ellipsis cut summaries like
                        // "Default is A to confirm and B to go back" in half on a 360dp screen.
                        // Two lines costs nothing on the desktop widths and keeps the whole hint.
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // 1.9.8（工单④「? 紧贴开关、各行位置不一」）：问号原本正好顶在 Switch 左沿上，看着像
            // 开关的一部分；固定留 10dp，所有开关行的问号因此落在同一条竖线上。
            Spacer(modifier = Modifier.width(10.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
                modifier = Modifier.focusProperties { canFocus = false },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = colors.primary,
                    uncheckedThumbColor = colors.muted,
                    uncheckedTrackColor = colors.track,
                ),
            )
        }
        if (summaryBelow && !summary.isNullOrBlank()) {
            Text(
                text = summary,
                fontSize = st(12f),
                lineHeight = st(16f),
                color = if (enabled) colors.muted else colors.offText.copy(alpha = 0.6f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SliderRow(
    title: String,
    value: Int,
    min: Int,
    max: Int,
    suffix: String,
    valueText: ((Int) -> String)? = null,
    enabled: Boolean = true,
    /** 1.9.8（四角卡）：连排多条滑杆时收起行距与滑轨高度，见 [SettingsItem.dense]。 */
    dense: Boolean = false,
    onCommit: (Int) -> Unit,
    helpTitle: String? = null,
    helpBody: String? = null,
) {
    val colors = LocalDongDongColors.current
    val focusManager = LocalFocusManager.current
    var local by remember(value) { mutableFloatStateOf(value.toFloat()) }
    var focused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }

    fun commit(next: Float) {
        local = next.coerceIn(min.toFloat(), max.toFloat())
        if (enabled) onCommit(local.roundToInt().coerceIn(min, max))
    }

    val valueLabel = valueText?.invoke(local.roundToInt()) ?: "${local.roundToInt()}$suffix"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val scale = if (focused) 1.02f else 1f
                scaleX = scale
                scaleY = scale
            }
            .focusSlot()
            .onFocusChanged { focused = it.isFocused }
            // ID-126：焦点环外置留间隙，不再贴住行首标题与滑轨两端；调节态仍加粗到 3dp。
            .focusRingOutside(
                focused = focused,
                color = colors.primary,
                cornerRadius = 12.dp,
                stroke = if (editing) 3.dp else 2.dp,
            )
            .clip(RowShape)
            .padding(horizontal = 0.dp, vertical = if (dense) 2.dp else 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                // 1.9.8 density pass: 14sp matches SwitchRow, so a switch row and a slider row in
                // the same card no longer differ by one step.
                fontSize = st(14f),
                color = if (enabled) colors.text else colors.offText,
                modifier = Modifier.weight(1f),
            )
            if (helpTitle != null && helpBody != null) {
                Spacer(modifier = Modifier.width(8.dp))
                HelpMark(title = helpTitle, body = helpBody)
            }
            // 1.9.8（工单④「画面卡问号对齐」）：滑杆行的问号原来紧跟在数值胶囊左边，开关行跟在
            // Switch 左边，而两者宽度不同（Switch 盒子固定 52dp、胶囊随文字长短变化），同一张卡里
            // 几个问号落在不同竖线上。这里给滑杆行也留一个 52dp 的尾部控制位、10dp 间隙，内容右
            // 对齐并允许无界测量（wrapContentSize unbounded = true），所以「900 毫秒」这种长数值会
            // 向左溢出这个位而不是把问号挤开——问号因此和开关行落在同一条竖线上。
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .width(52.dp)
                    .wrapContentSize(Alignment.CenterEnd, unbounded = true),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.valueChip)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = valueLabel,
                        fontSize = st(12f),
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = if (enabled) colors.valueChipText else colors.offText,
                    )
                }
            }
        }
        // 1.9.8 视觉微调：数值胶囊原本紧贴在拖动条正上方，读起来像同一块控件；
        // 留 6dp 呼吸间距，再按粗轨道的高度撑开拖动条区域。
        Spacer(Modifier.height(if (dense) 4.dp else 6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (dense) 30.dp else 38.dp)
                .focusable(enabled)
                .focusSlot()
                .onFocusChanged {
                    focused = it.isFocused
                    if (!it.isFocused) editing = false
                }
                .onPreviewKeyEvent { event ->
                    if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val native = event.nativeKeyEvent
                    val confirm = event.key == Key.DirectionCenter ||
                        event.key == Key.Enter ||
                        native.keyCode == NativeKeyEvent.KEYCODE_BUTTON_A
                    if (confirm) {
                        if (native.repeatCount == 0) editing = !editing
                        return@onPreviewKeyEvent true
                    }
                    // 只有按 A 进入调节态后，左右才改值；平时左右移动焦点，避免被 Slider 吞掉。
                    if (!editing) {
                        // 非调节态按右还是按真实方向找邻居；按左交给内容区统一处理
                        // （同排左邻优先，没有就出界回当前 Tab），否则这里先吃掉按键，
                        // 会把「该回左侧栏」的那一步也当成几何查找。
                        if (event.key == Key.DirectionRight) {
                            focusManager.moveFocus(FocusDirection.Right)
                            return@onPreviewKeyEvent true
                        }
                        return@onPreviewKeyEvent false
                    }
                    when (event.key) {
                        Key.DirectionLeft -> {
                            commit(local - 1f)
                            true
                        }
                        Key.DirectionRight -> {
                            commit(local + 1f)
                            true
                        }
                        else -> false
                    }
                },
        ) {
            ThickSlider(
                value = local,
                onValueChange = { if (enabled) local = it },
                min = min.toFloat(),
                max = max.toFloat(),
                enabled = enabled,
                onValueChangeFinished = { if (enabled) onCommit(local.roundToInt().coerceIn(min, max)) },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * 1.9.8 视觉微调：继续用「粗轨道 + 竖棍」的样子，但不再借 M3 Slider 的几何 ——
 * M3 的 thumb 行程两端留有内缩，滑到 0%/100% 时竖棍中心对不上端点小圆点，
 * 而且它把 stop dot 画在轨道层，会被竖棍整块盖住。
 * 这里自绘：竖棍两端行程就是两颗小圆点的圆心（端点必对齐），小圆点最后画（始终在竖棍上层）。
 */
@Composable
private fun ThickSlider(
    value: Float,
    min: Float,
    max: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDongDongColors.current
    val thumbWidth = 8.dp
    val thumbHeight = 24.dp
    val trackHeight = 16.dp
    val dotRadius = 2.dp
    // 圆心距控件左右边 8dp：留出半径后，两端胶囊的圆弧正好包住小圆点。
    val dotInset = 8.dp
    // 竖棍与轨道之间的断开量，沿用 M3 的 6dp。
    val thumbGap = 6.dp
    val span = (max - min).coerceAtLeast(0.0001f)
    val fraction = ((value - min) / span).coerceIn(0f, 1f)
    val trackColor = if (enabled) colors.track else colors.offText.copy(alpha = 0.35f)
    val activeColor = if (enabled) colors.primary else colors.offText.copy(alpha = 0.55f)
    val thumbColor = if (enabled) colors.primary else colors.offText

    Canvas(
        modifier = modifier
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value, min..max)
                setProgress { target ->
                    if (enabled) {
                        onValueChange(target.coerceIn(min, max))
                        onValueChangeFinished()
                    }
                    true
                }
            }
            .pointerInput(enabled, min, max) {
                if (!enabled) return@pointerInput
                val insetPx = dotInset.toPx()
                fun valueAt(x: Float): Float {
                    val travel = (size.width - insetPx * 2f).coerceAtLeast(1f)
                    val f = ((x - insetPx) / travel).coerceIn(0f, 1f)
                    return min + f * (max - min)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var dragging = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            onValueChange(valueAt(change.position.x))
                            onValueChangeFinished()
                            break
                        }
                        if (!dragging) {
                            val dx = abs(change.position.x - down.position.x)
                            val dy = abs(change.position.y - down.position.y)
                            if (dx > viewConfiguration.touchSlop || dy > viewConfiguration.touchSlop) {
                                // 竖向为主就让给列表滚动，别把滑杆当滚轮。
                                if (dy > dx) break
                                dragging = true
                            }
                        }
                        if (dragging) {
                            onValueChange(valueAt(change.position.x))
                            change.consume()
                        }
                    }
                }
            },
    ) {
        val half = trackHeight.toPx() / 2f
        val cy = size.height / 2f
        val insetPx = dotInset.toPx()
        val dotX0 = insetPx
        val dotX1 = (size.width - insetPx).coerceAtLeast(dotX0 + 1f)
        val thumbW = thumbWidth.toPx()
        val thumbC = dotX0 + (dotX1 - dotX0) * fraction
        val thumbH = thumbHeight.toPx()
        val gapPx = thumbGap.toPx()
        val outer = CornerRadius(half, half)
        val inner = CornerRadius(2.dp.toPx(), 2.dp.toPx())

        // 轨道在竖棍两侧断开（M3 同款层次）：断开处露出卡片底色，而不是垫一条深色轨道。
        // 轨道两端画到控件边缘（0 / width），小圆点才是内缩 8dp —— 圆点落在轨道圆弧里，
        // 不是悬在轨道端点外面；竖棍行程仍以圆点圆心为准。
        val activeRight = thumbC - thumbW / 2f - gapPx
        if (activeRight > dotX0 + 0.5f) {
            drawPath(
                path = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = 0f,
                            top = cy - half,
                            right = activeRight,
                            bottom = cy + half,
                            topLeftCornerRadius = outer,
                            bottomLeftCornerRadius = outer,
                            topRightCornerRadius = inner,
                            bottomRightCornerRadius = inner,
                        ),
                    )
                },
                color = activeColor,
            )
        }
        val inactiveLeft = thumbC + thumbW / 2f + gapPx
        if (inactiveLeft < dotX1 - 0.5f) {
            drawPath(
                path = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = inactiveLeft,
                            top = cy - half,
                            right = size.width,
                            bottom = cy + half,
                            topLeftCornerRadius = inner,
                            bottomLeftCornerRadius = inner,
                            topRightCornerRadius = outer,
                            bottomRightCornerRadius = outer,
                        ),
                    )
                },
                color = trackColor,
            )
        }
        // 竖棍。
        drawRoundRect(
            color = thumbColor,
            topLeft = Offset(thumbC - thumbW / 2f, cy - thumbH / 2f),
            size = Size(thumbW, thumbH),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        )
        // 端点小圆点最后画：滑到两头时落在竖棍上层，竖棍中心与圆心重合。
        drawCircle(color = colors.muted, radius = dotRadius.toPx(), center = Offset(dotX0, cy))
        drawCircle(color = colors.muted, radius = dotRadius.toPx(), center = Offset(dotX1, cy))
    }
}

@Composable
internal fun SegmentedRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val colors = LocalDongDongColors.current
    var focusedIndex by remember { mutableIntStateOf(-1) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.groove)
            .padding(3.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val focused = index == focusedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        val scale = if (focused) 1.02f else 1f
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) colors.segmentedSelected else Color.Transparent)
                    .border(
                        width = 2.dp,
                        color = if (focused) colors.primary else Color.Transparent,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .focusSlot()
                    .onFocusChanged {
                        if (it.isFocused) focusedIndex = index
                        else if (focusedIndex == index) focusedIndex = -1
                    }
                    .clickable { onSelect(index) }
                    // 1.9.8（工单③）：分段条在行为页是竖向最贵的一块，8dp → 6dp，整条降到 26dp，
                    // 文字仍是 12sp、可点区域不缩（padding 在 clickable 之后）。
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = st(12f),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = if (selected) colors.segmentedSelectedText else colors.body,
                )
            }
        }
    }
}

/**
 * The four appearance colour pickers share this exact grid: a fixed number of preset
 * swatches plus one trailing custom-colour cell, wrapped into rows that always fill
 * evenly. The width is measured with onSizeChanged instead of BoxWithConstraints
 * because this composable sits inside ResponsiveSettingsPage's IntrinsicSize.Min row,
 * where BoxWithConstraints throws the SubcomposeLayout intrinsic exception.
 *
 * `presetLimit` 是"这一处想摆几个预设"：默认 11 个，加自定义正好 12 格、6 列两行，
 * 1:1 / 3:2 / 4:3 / 16:9 各比例下都排得整齐。三击设置的形状色块看着稀，按 13 个预设
 * （加自定义 14 格、7 列两行）来摆；卡片窄到放不下 7 列时自动退回 12 格——宁可少显示，
 * 也不出现最后一行只剩一格的情况。
 */
@Composable
internal fun UnifiedColorGrid(
    presets: List<PaletteSwatch>,
    selected: Int,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    customInitial: Int = selected,
    presetLimit: Int = 11,
    singleRow: Boolean = false,
    fixedHead: List<PaletteSwatch> = emptyList(),
    /** 自定义取色返回的 ARGB 也走这里，和点预设色分开，调用方才能记录颜色来源。 */
    onPickCustom: (Int) -> Unit = onPick,
    /** 当前颜色的来源是自定义；此时即使色值撞了某个预设，也不让预设入口显示选中内环。 */
    customSelected: Boolean = false,
) {
    val colors = LocalDongDongColors.current
    var availableWidth by remember { mutableStateOf(0) }
    var customOpen by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val widthDp = with(density) { availableWidth.toDp() }
    val swatchSize = 28.dp
    val gap = 8.dp
    val layout = remember(widthDp, presets, presetLimit, singleRow) {
        unifiedLayout(widthDp, presetLimit, singleRow)
    }
    val items = remember(presets, layout, fixedHead, selected) {
        // 2026-12-13：按格数等距取样（见 ColorSampling），不再"从头 take n 个"。
        ColorSampling.arrange(presets, fixedHead, layout.presetCount, selected)
    }
    val total = items.size + 1
    val layoutColumns = layout.columns

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { availableWidth = it.width },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            // 列数是按"总数能被整除"挑出来的，所以行数正好是整数、每行都填满。
            val rows = total / layoutColumns
            repeat(rows) { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (layout.singleRow) {
                        // 单排时按"和上面那排色块一样的间距"左起排列，剩余宽度留白，不再拉散。
                        Arrangement.spacedBy(layout.gap)
                    } else {
                        Arrangement.SpaceBetween
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(layoutColumns) { column ->
                        val index = row * layoutColumns + column
                        when {
                            index < items.size -> UnifiedSwatch(
                                swatch = items[index],
                                selected = selected,
                                customSelected = customSelected,
                                size = swatchSize,
                                onPick = onPick,
                            )
                            index == items.size -> UnifiedCustomSwatch(
                                size = swatchSize,
                                selected = customSelected,
                                onClick = { customOpen = true },
                            )
                            else -> Spacer(modifier = Modifier.size(swatchSize))
                        }
                    }
                }
            }
        }
    }
    if (customOpen) {
        CustomColorDialog(
            initial = customInitial,
            onDismiss = { customOpen = false },
            onPick = {
                customOpen = false
                onPickCustom(it)
            },
        )
    }
}

/**
 * 色板网格尺寸：先按卡片宽度算一行最多能放几列（单格 28dp + 8dp 间距，按 36dp 估）。
 * 想要更密的色板（presetLimit > 11）时，只有"总数能被 2 整除、列数放得下"才用，
 * 也就是 14 格排 7 列两行；否则退回默认 12 格，按 6/4/3/2 列排，保证每行填满。
 */
private fun unifiedLayout(
    width: Dp,
    presetLimit: Int,
    singleRow: Boolean = false,
): UnifiedColorGridLayout {
    val maxColumns = if (width <= 0.dp) 6 else ((width + 8.dp) / 36.dp).toInt().coerceIn(2, 12)
    if (singleRow) {
        // 单排：间距沿用"上面那排 6 个色块"用 SpaceBetween 排出来的实际间距，
        // 这样两排的疏密看起来一致；这一排能塞几个就摆几个，不换行、不拉散。
        val referenceColumns = listOf(12, 6, 4, 3, 2).firstOrNull { it <= maxColumns } ?: 2
        val cell = 28.dp
        val gap = if (referenceColumns > 1 && width > cell * referenceColumns) {
            ((width - cell * referenceColumns) / (referenceColumns - 1).toFloat())
                .coerceAtLeast(6.dp)
        } else {
            8.dp
        }
        // 先按理想间距向上取整，再逐格回退到"确实放得下"的最大格数。
        // 直接向下取整会在宽度略小于理想值时白丢一格（KPA 三击设置因此只排出 11 格）。
        var count = ((width + gap) / (cell + gap)).toInt() + 1
        while (count > 2 && cell * count + gap * (count - 1) > width) count--
        count = count.coerceIn(2, presetLimit + 1)
        return UnifiedColorGridLayout(
            columns = count,
            presetCount = count - 1,
            gap = gap,
            singleRow = true,
        )
    }
    val wideTotal = presetLimit + 1
    if (presetLimit > 11 && wideTotal % 2 == 0) {
        val columns = wideTotal / 2
        if (columns in 2..maxColumns) return UnifiedColorGridLayout(columns, presetLimit)
    }
    val columns = listOf(12, 6, 4, 3, 2).firstOrNull { it <= maxColumns } ?: 1
    return UnifiedColorGridLayout(columns, minOf(11, presetLimit))
}

internal data class UnifiedColorGridLayout(
    /** 每行摆几个色块。 */
    val columns: Int,
    /** 实际显示的预设数（自定义格另加一格）。 */
    val presetCount: Int,
    /** 行内色块间距（单排模式用；多行模式走 SpaceBetween）。 */
    val gap: Dp = 8.dp,
    /** 是否只摆一排。 */
    val singleRow: Boolean = false,
)

/**
 * 色块与卡片底色的对比度低于 1.3 时，返回一圈极淡内衬描边色（深色主题偏白、浅色主题偏黑）。
 * 用途：近黑 / 近白的预设色在对应主题下会和卡片底融成一片、看着"空了一块"，
 * 描边画在色块内侧 0.5dp 处，只勾勒轮廓、不向外扩，因此不会出现毛边或双层圈。
 */
internal fun swatchEdgeColor(swatch: Int, surface: Color): Color? {
    val a = Color(swatch).luminance()
    val b = surface.luminance()
    val ratio = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
    if (ratio >= 1.3f) return null
    return if (b > 0.5f) Color.Black.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.22f)
}

@Composable
private fun UnifiedSwatch(
    swatch: PaletteSwatch,
    selected: Int,
    customSelected: Boolean,
    size: Dp,
    onPick: (Int) -> Unit,
) {
    val colors = LocalDongDongColors.current
    val focusRing = if (colors.isDark) Color(0xFF8AB4F8) else Color(0xFF1D4ED8)
    var focused by remember { mutableStateOf(false) }
    val picked = !customSelected && selected == swatch.color
    // 选中态已有内部高对比内环，再叠内衬会成双环；只给未选中态补轮廓。
    val edge = if (picked) null else swatchEdgeColor(swatch.color, colors.surface)
    Box(
        modifier = Modifier
            .size(size)
            .focusSlot()
            .onFocusChanged { focused = it.isFocused }
            // 焦点环画在色块外侧：与色块本体留 2.5dp 间隙 + 2dp 描边，不挤压色块本身。
            .drawBehind {
                if (focused) {
                    drawCircle(
                        color = focusRing,
                        radius = this.size.minDimension / 2f + 4.5.dp.toPx(),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
            .clip(CircleShape)
            .background(Color(swatch.color))
            .clickable { onPick(swatch.color) },
        contentAlignment = Alignment.Center,
    ) {
        if (edge != null) {
            // 内衬描边：贴着色块内侧走一圈，只作轮廓提示。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawCircle(
                            color = edge,
                            radius = this.size.minDimension / 2f - 0.5.dp.toPx(),
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    },
            )
        }
        if (picked) {
            // 选中态在色块内部表达：本体尺寸不变，仅在内部画一圈高对比内环。
            // 浅色块用深色内环、深色块用白色内环，保证任何底色都看得清。
            val mark = if (Color(swatch.color).luminance() > 0.5f) Color(0xFF16181D) else Color.White
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawCircle(
                            color = mark,
                            radius = this.size.minDimension / 2f - 3.5.dp.toPx(),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    },
            )
        }
    }
}

@Composable
private fun UnifiedCustomSwatch(size: Dp, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalDongDongColors.current
    val focusRing = if (colors.isDark) Color(0xFF8AB4F8) else Color(0xFF1D4ED8)
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(size)
            .focusSlot()
            .onFocusChanged { focused = it.isFocused }
            .drawBehind {
                if (focused) {
                    drawCircle(
                        color = focusRing,
                        radius = this.size.minDimension / 2f + 3.dp.toPx(),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
            .clip(CircleShape)
            .background(colors.chip)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    Brush.sweepGradient(
                        listOf(
                            Color(0xFFFF5A5F),
                            Color(0xFFFFB35A),
                            Color(0xFFFFE45A),
                            Color(0xFF5AD67D),
                            Color(0xFF5AC8FA),
                            Color(0xFF8A7CFF),
                            Color(0xFFFF6AD5),
                            Color(0xFFFF5A5F),
                        ),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp)
                    .clip(CircleShape)
                    .background(colors.chip),
            )
            if (selected) {
                // 自定义被选中时在彩虹圈内侧画一道深浅双描边，和只表示手柄焦点的外圈蓝环
                // 分开；预设入口的 picked 由 customSelected 关掉，两者始终只有一处选中。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val radius = this.size.minDimension / 2f - 2.5.dp.toPx()
                            drawCircle(
                                color = Color.Black.copy(alpha = 0.55f),
                                radius = radius,
                                style = Stroke(width = 3.dp.toPx()),
                            )
                            drawCircle(
                                color = Color.White,
                                radius = radius,
                                style = Stroke(width = 1.25.dp.toPx()),
                            )
                        },
                )
            }
        }
        Text(
            text = "+",
            fontSize = st(16f),
            fontWeight = FontWeight.Medium,
            color = colors.text,
        )
    }
}

@Composable
internal fun SwatchGrid(
    swatches: List<PaletteSwatch>,
    selected: Int,
    onPick: (Int) -> Unit,
    columns: Int = 5,
    swatchSize: Dp = 36.dp,
    spacing: Dp = 8.dp,
    onCustom: (() -> Unit)? = null,
) {
    val colors = LocalDongDongColors.current
    var focusedColor by remember { mutableIntStateOf(Int.MIN_VALUE) }
    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
        swatches.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
                row.forEach { swatch ->
                    val picked = swatch.color == selected
                    val focused = focusedColor == swatch.color
                    val edge = if (picked) null else swatchEdgeColor(swatch.color, colors.surface)
                    Box(
                        modifier = Modifier
                            .size(swatchSize)
                            .focusSlot()
                            .onFocusChanged {
                                if (it.isFocused) focusedColor = swatch.color
                                else if (focusedColor == swatch.color) focusedColor = Int.MIN_VALUE
                            }
                            // 焦点环在色块外侧，与本体之间留 2.5dp 间隙；选中态另在内部表达。
                            .drawBehind {
                                if (focused) {
                                    drawCircle(
                                        color = colors.text,
                                        radius = this.size.minDimension / 2f + 4.5.dp.toPx(),
                                        style = Stroke(width = 2.dp.toPx()),
                                    )
                                }
                            }
                            .clickable { onPick(swatch.color) }
                            .clip(CircleShape)
                            .padding(3.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(Color(swatch.color))
                                .border(1.dp, if (picked) Color.Transparent else colors.border, CircleShape),
                        ) {
                            if (edge != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .drawBehind {
                                            drawCircle(
                                                color = edge,
                                                radius = this.size.minDimension / 2f - 0.5.dp.toPx(),
                                                style = Stroke(width = 1.dp.toPx()),
                                            )
                                        },
                                )
                            }
                            if (picked) {
                                val mark = if (Color(swatch.color).luminance() > 0.5f) Color(0xFF16181D) else Color.White
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .drawBehind {
                                            drawCircle(
                                                color = mark,
                                                radius = this.size.minDimension / 2f - 3.5.dp.toPx(),
                                                style = Stroke(width = 2.dp.toPx()),
                                            )
                                        },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (onCustom != null) {
            TextButton(onClick = onCustom) {
                Text(stringResource(R.string.compose_custom_color), fontSize = st(12f))
            }
        }
    }
}

@Composable
internal fun ColorSection(
    label: String,
    swatches: List<PaletteSwatch>,
    selected: Int,
    onPick: (Int) -> Unit,
    columns: Int = 7,
    swatchSize: Dp = 36.dp,
    spacing: Dp = 8.dp,
    topPadding: Dp = 6.dp,
) {
    val colors = LocalDongDongColors.current
    var customOpen by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(top = topPadding)) {
        Text(text = label, fontSize = st(13f), color = colors.body)
        Spacer(modifier = Modifier.height(6.dp))
        SwatchGrid(
            swatches = swatches,
            selected = selected,
            onPick = onPick,
            columns = columns,
            swatchSize = swatchSize,
            spacing = spacing,
            onCustom = { customOpen = true },
        )
        if (customOpen) {
            CustomColorDialog(
                initial = selected,
                onDismiss = { customOpen = false },
                onPick = {
                    customOpen = false
                    onPick(it)
                },
            )
        }
    }
}

@Composable
internal fun CustomColorDialog(
    initial: Int,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
) {
    val start = Color(initial)
    var red by remember { mutableFloatStateOf(start.red * 255f) }
    var green by remember { mutableFloatStateOf(start.green * 255f) }
    var blue by remember { mutableFloatStateOf(start.blue * 255f) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.compose_custom_color_title)) },
        text = {
            Column {
                ColorSlider(stringResource(R.string.compose_rgb_red), red) { red = it }
                ColorSlider(stringResource(R.string.compose_rgb_green), green) { green = it }
                ColorSlider(stringResource(R.string.compose_rgb_blue), blue) { blue = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.compose_color_preview),
                        fontSize = st(12f),
                        color = LocalDongDongColors.current.muted,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(red.toInt(), green.toInt(), blue.toInt())),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onPick(Color(red.toInt(), green.toInt(), blue.toInt()).toArgb())
            }) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun ColorSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            fontSize = st(12f),
            color = LocalDongDongColors.current.muted,
            modifier = Modifier.width(28.dp),
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..255f,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value.toInt().toString(),
            fontSize = st(12f),
            color = LocalDongDongColors.current.body,
            modifier = Modifier.width(32.dp),
        )
    }
}

@Composable
internal fun QuietTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDongDongColors.current
    var focused by remember { mutableStateOf(false) }
    TextButton(
        onClick = onClick,
        // 1.9.8 density pass: the appearance page draws its inline actions as 32dp chips; the other
        // pages fell back on the M3 default (40dp + 24dp side padding), which read as a different
        // button family and ate a row of vertical space. The 10dp side padding then became the one
        // remaining left-edge offset once rows dropped theirs, so it is zero as well.
        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .heightIn(min = 32.dp)
            .focusSlot()
            .onFocusChanged { focused = it.isFocused }
            .border(
                width = 2.dp,
                color = if (focused) colors.primary else Color.Transparent,
                shape = RoundedCornerShape(10.dp),
            ),
    ) {
        Text(text = text, fontSize = st(13f), color = colors.primary)
    }
}

@Composable
internal fun Divider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .height(1.dp)
            .background(LocalDongDongColors.current.border),
    )
}

/**
 * 1.9.8（高级页重构）：把「打开系统设置 / 导出诊断 / 重新检测手柄按键」这类跳转动作做成
 * 整行条目——整行可点、整行可聚焦、右侧带一个 › 指示。原来它们是 `[*]` 式纯文字链，
 * 在一堆开关行里看着像裸露的超链接，既不像按钮也不像设置行，焦点框还只框住文字本身。
 *
 * [tint] 为 false 时整行按次要动作处理（弱化底色、正文色标题），用于「重新运行引导」这种
 * 不该和主操作抢位置的动作。
 */
@Composable
internal fun ActionRow(
    title: String,
    summary: String? = null,
    emphasized: Boolean = false,
    // 1.9.8: 「基于 TriplePressUnlock 改写…」这类长署名在 360dp 上会被单行截断，允许逐行指定。
    titleMaxLines: Int = 1,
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
            // focusSlot 必须排在 clickable 之前，否则收不到焦点事件（同 MediaScanButton / QuietTextButton）。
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
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = st(13f),
                fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Medium,
                color = if (emphasized) colors.primary else colors.text,
                maxLines = titleMaxLines,
            )
            if (summary != null) {
                Text(
                    text = summary,
                    fontSize = st(11f),
                    lineHeight = st(15f),
                    color = colors.muted,
                    maxLines = 2,
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = "›", fontSize = st(16f), color = colors.muted)
    }
}

/**
 * 1.9.8（高级页重构）：圆角动作按钮，给「导出备份 / 从备份恢复」这类成对动作用。
 * 与媒体库卡的「扫描媒体库」保持同一套按钮语言（38dp 高、12dp 圆角、主色描边），
 * 不再是一行纯文字链。
 */
@Composable
internal fun RoundedActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconRes: Int = 0,
    compact: Boolean = false,
) {
    val colors = LocalDongDongColors.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            // 1.9.8（工单③「恢复默认行为」做成紧凑次要胶囊）：compact 走 32dp 高、12dp 内缩，
            // 与成对的动作按钮（38dp）区分开，也不至于在一张卡底部压出一整排高按钮。
            .heightIn(min = if (compact) 32.dp else 38.dp)
            .clip(shape)
            .focusSlot()
            .onFocusChanged { focused = it.isFocused }
            .background(
                colors.primary.copy(
                    alpha = when {
                        focused && colors.isDark -> 0.24f
                        focused -> 0.16f
                        colors.isDark -> 0.16f
                        else -> 0.10f
                    },
                ),
            )
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = colors.primary.copy(alpha = if (focused) 1f else 0.45f),
                shape = shape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (compact) 12.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (iconRes != 0) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier
                        .height(if (compact) 14.dp else 16.dp)
                        .width(if (compact) 14.dp else 16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                fontSize = if (compact) st(12f) else st(13f),
                fontWeight = FontWeight.Bold,
                color = colors.primary,
                maxLines = 1,
            )
        }
    }
}
