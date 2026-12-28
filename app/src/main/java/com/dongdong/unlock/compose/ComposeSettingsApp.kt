package com.dongdong.unlock.compose

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.dongdong.unlock.LockAppearance
import com.dongdong.unlock.LockAppearanceSettings
import com.dongdong.unlock.R
import com.dongdong.unlock.SettingsState
import com.dongdong.unlock.SettingsRegistry
import com.dongdong.unlock.UnlockAccessibilityService
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlin.math.roundToInt

internal enum class SettingsTab(
    val labelRes: Int,
    val summaryRes: Int,
    val iconRes: Int,
) {
    APPEARANCE(R.string.settings_tab_appearance, R.string.appearance_summary, R.drawable.ic_tab_appearance),
    MEDIA(R.string.settings_tab_media, R.string.media_summary, R.drawable.ic_tab_media),
    BEHAVIOR(R.string.settings_tab_behavior, R.string.behavior_summary, R.drawable.ic_tab_behavior),
    ADVANCED(R.string.settings_tab_advanced, R.string.advanced_summary, R.drawable.ic_tab_advanced),
}

@Composable
internal fun ComposeSettingsApp(
    appearance: LockAppearance,
    onUpdate: ((android.content.Context) -> Unit) -> Unit,
    onPickBackgroundImage: () -> Unit,
    onRemoveBackgroundImage: () -> Unit,
    onBackgroundColor: (Int) -> Unit,
    onResetAppearance: () -> Unit,
    onOpenWizard: (Int) -> Unit,
    onChangeMediaRoot: (String) -> Unit = {},
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onExportDiagnostics: () -> Unit = {},
    initialTab: SettingsTab = SettingsTab.APPEARANCE,
    previewTimeText: String? = null,
    previewMediaRoot: String? = null,
    previewTianmaRoot: String? = null,
    previewMediaEnabled: Boolean = false,
    onAppearanceReload: () -> Unit = {},
    onCustomBackgroundColor: (Int) -> Unit = onBackgroundColor,
    // debug-only 深链（ID-198）：非调试包入口不会解析 intent，这里永远是默认值（零开销）。
    debugGoto: DebugDeepLink.Goto? = null,
    debugGotoSerial: Int = 0,
) {
    val colors = LocalDongDongColors.current
    // 1.9.8: 1.9.8 之前这里是 remember(initialTab)，所以只要 Activity 重建一次（换语言、换主题都会
    // 走 recreate），整个页面就退回锁屏页——用户看到的就是「一选语言就跳到锁屏」。改成
    // rememberSaveable 后重建会接住原来的 Tab（SettingsTab 是 enum，Bundle 直接存），
    // 各页滚动位置再由下面的 SaveableStateProvider 恢复，页面停在原地。
    var tab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }
    // 深链待滚动目标：只在 debugGotoSerial 变化时由 LaunchedEffect 设置，页面滚到位后回调清回 null。
    // 正常打开时 serial=0、debugGoto=null，pendingBlock 一直是 null，页面收不到任何额外状态变化。
    var pendingBlock by remember { mutableStateOf(if (debugGotoSerial > 0) debugGoto?.blockKey else null) }
    LaunchedEffect(debugGotoSerial) {
        if (debugGotoSerial > 0 && debugGoto != null) {
            com.dongdong.unlock.Diag.i("deeplink", "effect serial=$debugGotoSerial target=${debugGoto.tab}/${debugGoto.blockKey}")
            tab = debugGoto.tab
            pendingBlock = debugGoto.blockKey
        }
    }
    // 2026-12-13：外观之外的页面（例如高级页的「中央图标（调试）」）直接写
    // SharedPreferences，不经过 Activity 的 appearanceState；切回外观页要把外观重新读一遍，
    // 否则预览卡还停在旧的图标形状（用户报的「高级设成五角星，预览还是房子」）。
    LaunchedEffect(tab) {
        if (tab == SettingsTab.APPEARANCE) onAppearanceReload()
    }
    val context = LocalContext.current
    var cachedSettings by remember(previewMediaRoot, previewTianmaRoot, previewMediaEnabled) {
        mutableStateOf(
            loadSettingsState(context, previewMediaRoot, previewTianmaRoot).let { loaded ->
                // 2026-12-13：给 Android Studio 的 @Preview 用。媒体页除总开关外的卡片都由
                // media.enabled 控制显隐，预览读到的是本机 prefs（关着），于是整页只剩一张开关卡。
                // 预览入口显式把 enabled 置 true，只为看得全，不写回任何存储。
                if (previewMediaEnabled) {
                    loaded.copy(media = loaded.media.copy(enabled = true))
                } else {
                    loaded
                }
            },
        )
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val serviceEnabled = remember(resumeTick) { isAccessibilityServiceEnabled(context) }
    val railTabFocus = remember { SettingsTab.entries.associateWith { FocusRequester() } }
    val bottomTabFocus = remember { SettingsTab.entries.associateWith { FocusRequester() } }
    val focusManager = LocalFocusManager.current
    // 方向键先走几何最近邻；只有「已经出内容区」那一步才把焦点交给当前页对应的 Tab。
    // 这样内容内部保持几何走位（右列 → 同排左列 → 行内左邻），出界时落点固定是当前 Tab。
    var railContentHasFocus by remember { mutableStateOf(false) }
    var bottomContentHasFocus by remember { mutableStateOf(false) }
    // 1.9.8（方向键细修）：几何最近邻在「同排没有左邻」时会退化成二维搜索，跨卡片乱跳
    // （媒体库「更改」→ 上一张卡的图片 → 下一张卡的「选择轮播平台」还带滚动）。
    // 这里给内容区控件统一登记矩形，按左时先算「同排左邻」，算不到就直接出界回当前 Tab。
    val focusSlots = remember { FocusSlotRegistry() }
    val density = LocalDensity.current
    val leftTolerancePx = remember(density) { with(density) { 2.dp.toPx() } }
    // 换页就把登记表清空：旧页面的槽位已经离开组合，留着会被算进「同排左邻」。
    LaunchedEffect(tab) { focusSlots.clear() }
    val navigateOutToRail: () -> Boolean = {
        railTabFocus.getValue(tab).requestFocus()
        true
    }
    val navigateOutToBottomBar: () -> Boolean = {
        bottomTabFocus.getValue(tab).requestFocus()
        true
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.ButtonL1 -> {
                        tab = SettingsTab.entries[(tab.ordinal + 3) % 4]
                        true
                    }
                    Key.ButtonR1 -> {
                        tab = SettingsTab.entries[(tab.ordinal + 1) % 4]
                        true
                    }
                    else -> false
                }
            },
    ) {
        val spec = computeLayoutSpec(maxWidth.value.roundToInt())
        // 内容区按左：先在同一排里找左邻，找不到才算「出内容区」，交给当前 Tab。
        // 登记表里没有当前焦点（个别控件还没登记）时退回原来的几何 moveFocus，
        // 免得「本该在行内左移」被误判成出界。
        val exitToTab: () -> Boolean = if (spec.mobile) navigateOutToBottomBar else navigateOutToRail
        val navigateLeft: () -> Boolean = {
            val contentHasFocus = if (spec.mobile) bottomContentHasFocus else railContentHasFocus
            if (focusSlots.focused == null) {
                val moved = focusManager.moveFocus(FocusDirection.Left)
                if (!moved || !contentHasFocus) exitToTab()
                true
            } else {
                focusSlots.moveLeftOrExit(leftTolerancePx, exitToTab)
            }
        }
        if (spec.mobile) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { bottomContentHasFocus = it.hasFocus }
                    .onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when (event.key) {
                            Key.DirectionLeft -> navigateLeft()
                            Key.DirectionDown -> {
                                val moved = focusManager.moveFocus(FocusDirection.Down)
                                if (!moved || !bottomContentHasFocus) {
                                    bottomTabFocus.getValue(tab).requestFocus()
                                }
                                true
                            }
                            else -> false
                        }
                    },
            ) {
                CompositionLocalProvider(
                    LocalFocusSlotRegistry provides focusSlots,
                    LocalNavigateOutLeft provides exitToTab,
                ) {
                    TabContentHost(
                        tab = tab,
                        spec = spec,
                        appearance = appearance,
                        onUpdate = onUpdate,
                        onPickBackgroundImage = onPickBackgroundImage,
                        onRemoveBackgroundImage = onRemoveBackgroundImage,
                        onBackgroundColor = onBackgroundColor,
                        onCustomBackgroundColor = onCustomBackgroundColor,
                        onResetAppearance = onResetAppearance,
                        onOpenWizard = onOpenWizard,
                        onChangeMediaRoot = onChangeMediaRoot,
                        onExportBackup = onExportBackup,
                        onImportBackup = onImportBackup,
                        onExportDiagnostics = onExportDiagnostics,
                        previewTimeText = previewTimeText,
                        previewMediaRoot = previewMediaRoot,
                        previewTianmaRoot = previewTianmaRoot,
                        settings = cachedSettings,
                        onSettingsChange = { cachedSettings = it },
                        scrollToBlockKey = pendingBlock,
                        onScrollToBlockDone = { pendingBlock = null },
                    )
                }
                BottomTabBar(
                    tab = tab,
                    onSelect = { tab = it },
                    focusRequesters = bottomTabFocus,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        } else {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    tab = tab,
                    onSelect = { tab = it },
                    focusRequesters = railTabFocus,
                    serviceEnabled = serviceEnabled,
                    onTest = {
                        if (!UnlockAccessibilityService.lockNow()) {
                            lightToast(R.string.service_disabled)
                        }
                    },
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { railContentHasFocus = it.hasFocus }
                        .onKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                                navigateLeft()
                            } else {
                                false
                            }
                        },
                ) {
                    CompositionLocalProvider(
                        LocalFocusSlotRegistry provides focusSlots,
                        LocalNavigateOutLeft provides exitToTab,
                    ) {
                        TabContentHost(
                            tab = tab,
                            spec = spec,
                            appearance = appearance,
                            onUpdate = onUpdate,
                            onPickBackgroundImage = onPickBackgroundImage,
                            onRemoveBackgroundImage = onRemoveBackgroundImage,
                            onBackgroundColor = onBackgroundColor,
                            onCustomBackgroundColor = onCustomBackgroundColor,
                            onResetAppearance = onResetAppearance,
                            onOpenWizard = onOpenWizard,
                            onChangeMediaRoot = onChangeMediaRoot,
                            onExportBackup = onExportBackup,
                            onImportBackup = onImportBackup,
                            onExportDiagnostics = onExportDiagnostics,
                            previewTimeText = previewTimeText,
                            previewMediaRoot = previewMediaRoot,
                            previewTianmaRoot = previewTianmaRoot,
                            settings = cachedSettings,
                            onSettingsChange = { cachedSettings = it },
                            scrollToBlockKey = pendingBlock,
                            onScrollToBlockDone = { pendingBlock = null },
                        )
                    }
                }
                if (spec.sidePreview && tab == SettingsTab.APPEARANCE) {
                    AppearanceSidePreview(
                        appearance = appearance,
                        previewTimeText = previewTimeText,
                        modifier = Modifier
                            .width(252.dp)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun NavigationRail(
    tab: SettingsTab,
    onSelect: (SettingsTab) -> Unit,
    focusRequesters: Map<SettingsTab, FocusRequester>,
    serviceEnabled: Boolean,
    onTest: () -> Unit,
) {
    val colors = LocalDongDongColors.current
    val context = LocalContext.current
    BoxWithConstraints(
        modifier = Modifier
            .width(96.dp)
            .fillMaxHeight()
            .padding(vertical = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.rail)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .padding(start = 0.dp, top = 8.dp, end = 0.dp, bottom = 4.dp),
    ) {
        val showLabels = maxHeight >= 320.dp
        val showExtras = showLabels || maxHeight >= 240.dp
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (showExtras) {
                val statusText = stringResource(
                    if (serviceEnabled) R.string.service_enabled else R.string.service_disabled,
                )
                Text(
                    text = statusText,
                    fontSize = st(10f),
                    fontWeight = FontWeight.Bold,
                    color = if (serviceEnabled) colors.statusOnText else colors.statusOffText,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    lineHeight = st(11f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (serviceEnabled) colors.statusOnBg else colors.warnSurface)
                        .focusProperties { canFocus = false }
                        .clickable {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            }
                        }
                        .padding(horizontal = 2.dp, vertical = 7.dp),
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            SettingsTab.entries.forEach { item ->
                    RailItem(
                        item = item,
                        selected = item == tab,
                        showLabel = showLabels,
                        focusRequester = focusRequesters.getValue(item),
                        onClick = { onSelect(item) },
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
                Spacer(modifier = Modifier.weight(1f))
                if (showExtras) {
                    ArcadeStartButton(onClick = onTest)
                }
        }
    }
}

@Composable
private fun ArcadeStartButton(onClick: () -> Unit) {
    val colors = LocalDongDongColors.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val dark = colors.canvas.luminance() < 0.5f
    // START 保持静态：周期呼吸即使低频步进，也只在重绘时闪烁，静置白白占帧且会抢交互帧。
    // 获焦用焦点环、按压用水波纹和白色描边做即时反馈；两者都只在状态变化时重绘。
    val container = if (dark) Color(0xFF132E27) else Color(0xFFDCFCE7)
    val outline = if (dark) Color(0xFF265C4D) else Color(0xFF86EFAC)
    val startColor = if (dark) Color(0xFF4ADE80) else Color(0xFF15803D)
    val subtitleColor = if (dark) Color(0xFF86EFAC) else Color(0xFF166534)
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .padding(bottom = 12.dp)
            .height(48.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(container)
            .border(
                width = 1.dp,
                color = if (focused || pressed) Color.White.copy(alpha = 0.85f) else outline,
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "START",
            fontSize = st(17f),
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp,
            color = startColor,
            lineHeight = st(17f),
        )
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = stringResource(R.string.rail_test_button),
            fontSize = st(8f),
            fontWeight = FontWeight.Medium,
            color = subtitleColor,
            lineHeight = st(9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RailItem(
    item: SettingsTab,
    selected: Boolean,
    showLabel: Boolean,
    focusRequester: FocusRequester,
    onClick: () -> Unit,
) {
    val colors = LocalDongDongColors.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val selectedBackground = colors.segmentedSelected
    val selectedForeground = colors.segmentedSelectedText
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale = remember { Animatable(1f) }
    LaunchedEffect(pressed) {
        if (pressed) {
            pressScale.animateTo(0.88f, animationSpec = tween(durationMillis = 40))
        } else {
            pressScale.animateTo(
                1f,
                animationSpec = spring(
                    dampingRatio = 0.25f,
                    stiffness = 500f,
                ),
            )
        }
    }
    val background by animateColorAsState(
        targetValue = if (selected) selectedBackground else Color.Transparent,
        animationSpec = tween(durationMillis = 160),
        label = "railBackground",
    )
    val tint by animateColorAsState(
        targetValue = if (selected) selectedForeground else colors.offText,
        animationSpec = tween(durationMillis = 160),
        label = "railForeground",
    )
    val itemShape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp)
                .graphicsLayer {
                    val scale = pressScale.value * if (focused) 1.04f else 1f
                    scaleX = scale
                    scaleY = scale
                }
                .clip(itemShape)
                .background(background)
                .border(
                    width = 3.dp,
                    // 选中项也要画焦点环：手柄 LEFT 从卡片回到导航时，焦点正好落在
                    // 当前 Tab 上，若只在 !selected 时画环，画面看起来「焦点丢了」。
                    color = if (focused) colors.primary else Color.Transparent,
                    shape = itemShape,
                )
                .padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                painter = painterResource(item.iconRes),
                contentDescription = stringResource(item.labelRes),
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            if (showLabel) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(item.labelRes),
                    fontSize = st(11f),
                    fontWeight = FontWeight.Bold,
                    color = tint,
                    lineHeight = st(15f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun BottomTabBar(
    tab: SettingsTab,
    onSelect: (SettingsTab) -> Unit,
    focusRequesters: Map<SettingsTab, FocusRequester>,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDongDongColors.current
    val dark = colors.isDark
    val shape = RoundedCornerShape(16.dp)
    val barColor = colors.surface
    val borderColor = colors.border
    val selectedBackground = colors.segmentedSelected
    val selectedForeground = colors.segmentedSelectedText
    val unselectedForeground = colors.muted

    Row(
        modifier = modifier
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)
            .height(68.dp)
            .clip(shape)
            .background(barColor)
            .then(if (dark) Modifier else Modifier.border(1.dp, borderColor, shape)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsTab.entries.forEach { item ->
            val selected = item == tab
            val interactionSource = remember { MutableInteractionSource() }
            var focused by remember { mutableStateOf(false) }
            val pressed by interactionSource.collectIsPressedAsState()
            val pressScale = remember { Animatable(1f) }
            LaunchedEffect(pressed) {
                if (pressed) {
                    pressScale.animateTo(0.88f, animationSpec = tween(durationMillis = 40))
                } else {
                    pressScale.animateTo(
                        1f,
                        animationSpec = spring(
                            dampingRatio = 0.25f,
                            stiffness = 500f,
                        ),
                    )
                }
            }
            val itemBackground by animateColorAsState(
                targetValue = if (selected) selectedBackground else Color.Transparent,
                animationSpec = tween(160),
                label = "tabBackground",
            )
            val foreground by animateColorAsState(
                targetValue = if (selected) selectedForeground else unselectedForeground,
                animationSpec = tween(160),
                label = "tabForeground",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(focusRequesters.getValue(item))
                    // 竖屏从内容区按 DOWN 会把焦点交给底部 Tab；不画环的话焦点落在
                    // 选中项上同样「看不见」。onFocusChanged 必须排在 clickable 之前。
                    .onFocusChanged { focused = it.isFocused }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = { onSelect(item) },
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxHeight()
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .graphicsLayer {
                            scaleX = pressScale.value
                            scaleY = pressScale.value
                        }
                        .clip(RoundedCornerShape(16.dp))
                        .background(itemBackground)
                        .border(
                            width = 2.dp,
                            color = if (focused) colors.primary else Color.Transparent,
                            shape = RoundedCornerShape(16.dp),
                        )
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(item.iconRes),
                        contentDescription = stringResource(item.labelRes),
                        tint = foreground,
                        modifier = Modifier.size(20.dp),
                    )
                    androidx.compose.foundation.layout.Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(item.labelRes),
                        fontSize = st(11f),
                        fontWeight = FontWeight.Medium,
                        color = foreground,
                        lineHeight = st(15f),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun TabContent(
    tab: SettingsTab,
    spec: ComposeLayoutSpec,
    appearance: LockAppearance,
    onUpdate: ((android.content.Context) -> Unit) -> Unit,
    onPickBackgroundImage: () -> Unit,
    onRemoveBackgroundImage: () -> Unit,
    onBackgroundColor: (Int) -> Unit,
    onCustomBackgroundColor: (Int) -> Unit,
    onResetAppearance: () -> Unit,
    onOpenWizard: (Int) -> Unit,
    onChangeMediaRoot: (String) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onExportDiagnostics: () -> Unit,
    previewTimeText: String? = null,
    previewMediaRoot: String? = null,
    previewTianmaRoot: String? = null,
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
    scrollToBlockKey: String? = null,
    onScrollToBlockDone: () -> Unit = {},
) {
    when (tab) {
        SettingsTab.APPEARANCE -> AppearanceScreen(
            appearance = appearance,
            onUpdate = onUpdate,
            onPickBackgroundImage = onPickBackgroundImage,
            onRemoveBackgroundImage = onRemoveBackgroundImage,
            onBackgroundColor = onBackgroundColor,
            onCustomBackgroundColor = onCustomBackgroundColor,
            onResetAppearance = onResetAppearance,
            previewTimeText = previewTimeText,
            spec = spec,
            showPreview = !spec.sidePreview,
            scrollToBlockKey = scrollToBlockKey,
            onScrollToBlockDone = onScrollToBlockDone,
        )
        SettingsTab.MEDIA, SettingsTab.BEHAVIOR, SettingsTab.ADVANCED -> RegistryPage(
            sections = when (tab) {
                SettingsTab.MEDIA -> SettingsRegistry.media
                SettingsTab.BEHAVIOR -> SettingsRegistry.behavior
                else -> SettingsRegistry.advanced
            },
            title = stringResource(tab.labelRes),
            summary = stringResource(tab.summaryRes),
            spec = spec,
            scope = when (tab) {
                SettingsTab.MEDIA -> RegistryScope.MEDIA
                SettingsTab.BEHAVIOR -> RegistryScope.BEHAVIOR
                else -> RegistryScope.ADVANCED
            },
            initialState = settings,
            onStateChange = onSettingsChange,
            onOpenWizard = onOpenWizard,
            onChangeMediaRoot = onChangeMediaRoot,
            onExportBackup = onExportBackup,
            onImportBackup = onImportBackup,
            onExportDiagnostics = onExportDiagnostics,
            previewMediaRoot = previewMediaRoot,
            previewTianmaRoot = previewTianmaRoot,
            scrollToBlockKey = scrollToBlockKey,
            onScrollToBlockDone = onScrollToBlockDone,
        )
    }
}

@Composable
private fun TabContentHost(
    tab: SettingsTab,
    spec: ComposeLayoutSpec,
    appearance: LockAppearance,
    onUpdate: ((android.content.Context) -> Unit) -> Unit,
    onPickBackgroundImage: () -> Unit,
    onRemoveBackgroundImage: () -> Unit,
    onBackgroundColor: (Int) -> Unit,
    onCustomBackgroundColor: (Int) -> Unit,
    onResetAppearance: () -> Unit,
    onOpenWizard: (Int) -> Unit,
    onChangeMediaRoot: (String) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onExportDiagnostics: () -> Unit,
    previewTimeText: String? = null,
    previewMediaRoot: String? = null,
    previewTianmaRoot: String? = null,
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
    scrollToBlockKey: String? = null,
    onScrollToBlockDone: () -> Unit = {},
) {
    val saveableState = rememberSaveableStateHolder()
    Box(modifier = Modifier.fillMaxSize()) {
        saveableState.SaveableStateProvider(tab.name) {
            Box(modifier = Modifier.fillMaxSize()) {
                TabContent(
                    tab = tab,
                    spec = spec,
                    appearance = appearance,
                    onUpdate = onUpdate,
                    onPickBackgroundImage = onPickBackgroundImage,
                    onRemoveBackgroundImage = onRemoveBackgroundImage,
                    onBackgroundColor = onBackgroundColor,
                    onCustomBackgroundColor = onCustomBackgroundColor,
                    onResetAppearance = onResetAppearance,
                    onOpenWizard = onOpenWizard,
                    onChangeMediaRoot = onChangeMediaRoot,
                    onExportBackup = onExportBackup,
                    onImportBackup = onImportBackup,
                    onExportDiagnostics = onExportDiagnostics,
                    previewTimeText = previewTimeText,
                    previewMediaRoot = previewMediaRoot,
                    previewTianmaRoot = previewTianmaRoot,
                    settings = settings,
                    onSettingsChange = onSettingsChange,
                    scrollToBlockKey = scrollToBlockKey,
                    onScrollToBlockDone = onScrollToBlockDone,
                )
            }
        }
    }
}

@Composable
internal fun TabIcon(item: SettingsTab): Painter = painterResource(item.iconRes)

@Preview(name = "中文预览", showBackground = true, widthDp = 960, heightDp = 1800, locale = "zh-rCN")
@Composable
private fun ComposeSettingsAppPreview() {
    DongDongTheme(dark = true) {
        ComposeSettingsApp(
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
                showHomeIcon = true,
                showBatteryPercent = true,
                dotStyle = LockAppearanceSettings.DEFAULT_DOT_STYLE,
            ),
            onUpdate = {},
            onPickBackgroundImage = {},
            onRemoveBackgroundImage = {},
            onBackgroundColor = {},
            onResetAppearance = {},
            onOpenWizard = {},
        )
    }
}
