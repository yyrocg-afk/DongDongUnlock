package com.dongdong.unlock.compose

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dongdong.unlock.KeyMapping
import com.dongdong.unlock.MediaLibrary
import com.dongdong.unlock.MediaScreensaverSettingsStore
import com.dongdong.unlock.MediaStorageAccess
import com.dongdong.unlock.R
import com.dongdong.unlock.findActivity
import java.io.File

/**
 * 新手引导（1.9.9）：原来那套 556 行的 View 向导换到这里。
 *
 * 状态放在 [OnboardingController] 里而不是 composable 里，因为按键自检要靠
 * Activity.dispatchKeyEvent 截住手柄按键——Compose 的 onKeyEvent 只能收到已获焦的
 * 那一个节点，按键还在系统层时拦不到。
 */
internal class OnboardingController(private val activity: Activity) {
    var visible by mutableStateOf(false)
        private set
    var step by mutableIntStateOf(0)
        private set
    var capturing by mutableStateOf(false)
        private set
    var roleIndex by mutableIntStateOf(0)
        private set
    var notice by mutableStateOf<String?>(null)
        private set

    /** 12 个角色都走完（记下或跳过）之后为 true——这时「自检」页的主按钮要换成「下一步」。 */
    val rolesDone: Boolean
        get() = roleIndex >= KeyMapping.roles.size

    /** 已记录的角色 → 键值。自检过程中逐条回填，界面上直接显示。 */
    val captured = mutableStateMapOf<String, Int>()

    /** 每改一次就重组，用来重读「服务开没开 / 目录选没选」这类外部状态。 */
    var tick by mutableIntStateOf(0)
        private set

    fun start(at: Int) {
        step = at.coerceIn(0, LAST_STEP)
        visible = true
        capturing = false
        roleIndex = 0
        notice = null
        captured.clear()
        tick++
    }

    fun refresh() {
        tick++
    }

    fun next() {
        if (step < LAST_STEP) {
            step++
            notice = null
        }
    }

    fun back() {
        if (step > 0) {
            step--
            notice = null
        } else {
            finish()
        }
    }

    fun finish() {
        KeyMapping.setOnboardingDone(activity, true)
        visible = false
        capturing = false
    }

    fun startCapture() {
        capturing = true
        roleIndex = 0
        captured.clear()
        notice = null
    }

    fun cancelCapture() {
        capturing = false
        notice = activity.getString(R.string.onboarding_keys_cancelled)
    }

    fun skipRole() {
        if (!capturing) return
        val role = KeyMapping.roles[roleIndex]
        val code = KeyMapping.defaultFor(role)
        KeyMapping.store(activity, role, code)
        captured[role] = code
        notice = activity.getString(R.string.onboarding_keys_skipped, label(role))
        advanceRole()
    }

    /** @return true 表示这个键被向导吃掉了，不要再往系统传。 */
    fun onKey(code: Int): Boolean {
        if (!capturing) return false
        if (code == AndroidKeyEvent.KEYCODE_BACK) {
            cancelCapture()
            return true
        }
        val role = KeyMapping.roles[roleIndex]
        val clash = captured.entries.firstOrNull { it.value == code && it.key != role }?.key
        if (clash != null) {
            notice = activity.getString(R.string.onboarding_keys_conflict, label(role), label(clash))
            return true
        }
        KeyMapping.store(activity, role, code)
        captured[role] = code
        notice = null
        advanceRole()
        return true
    }

    private fun advanceRole() {
        if (roleIndex + 1 >= KeyMapping.roles.size) {
            roleIndex = KeyMapping.roles.size
            capturing = false
        } else {
            roleIndex++
        }
    }

    private fun label(role: String): String = activity.getString(KeyMapping.labelRes(role))

    companion object {
        const val LAST_STEP = 5

        /** 向导总步数；顶部六段式进度条按它画。 */
        const val STEP_COUNT = LAST_STEP + 1
    }
}

@Composable
internal fun OnboardingOverlay(
    controller: OnboardingController,
    onChooseMediaRoot: (String) -> Unit,
) {
    if (!controller.visible) return
    val context = LocalContext.current
    val step = controller.step
    // 每步都重读一次外部状态：服务可能刚在系统设置里打开，目录也可能刚选完。
    val tick = controller.tick
    val serviceOn = remember(tick, step) { isAccessibilityServiceEnabled(context) }
    val storageOn = remember(tick, step) { MediaStorageAccess.hasAccess(context) }
    val media = remember(tick, step) { MediaScreensaverSettingsStore.load(context) }
    val esde = media.rootDirectory
    val tianma = media.tianmaRootDirectory
    val primaryFocus = remember { FocusRequester() }
    val captureFocus = remember { FocusRequester() }

    LaunchedEffect(step, controller.capturing) {
        if (controller.capturing) {
            runCatching { captureFocus.requestFocus() }
        } else {
            runCatching { primaryFocus.requestFocus() }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD90B1220))
            // 按键自检期间整层截键：预览监听从根往下走，能抢在按钮的焦点处理之前拿到手柄键。
            .onPreviewKeyEvent { event ->
                if (!controller.capturing) {
                    false
                } else {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        controller.onKey(event.nativeKeyEvent.keyCode)
                    }
                    true
                }
            }
            .focusRequester(captureFocus)
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        OnboardingCard(
            step = step,
            onExit = controller::finish,
            // 卡片按内容收紧：短步骤不留大片空白，长步骤到上限后正文内部滚动。
            maxHeight = maxHeight * 0.9f,
            content = {
                when (step) {
                    0 -> StepService(serviceOn = serviceOn)
                    1 -> StepStorage(storageOn = storageOn)
                    2 -> StepMediaRoot(
                        isEsde = true,
                        root = esde,
                    )
                    3 -> StepMediaRoot(
                        isEsde = false,
                        root = tianma,
                    )
                    4 -> StepKeyCapture(controller)
                    else -> StepFinish()
                }
            },
            footer = {
                // 按键录制期间不给「上一步」：录到一半退出去，松手时的那个键会漏记。
                if (step > 0 && !controller.capturing) {
                    QuietTextButton(
                        text = stringResource(R.string.onboarding_prev),
                        onClick = controller::back,
                    )
                }
                Spacer(Modifier.weight(1f))
                when (step) {
                    0 -> {
                        QuietTextButton(
                            text = stringResource(R.string.onboarding_next),
                            onClick = controller::next,
                        )
                        Spacer(Modifier.width(8.dp))
                        FilledButton(
                            text = stringResource(R.string.onboarding_service_button),
                            modifier = Modifier.focusRequester(primaryFocus),
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                }
                            },
                        )
                    }
                    1 -> {
                        QuietTextButton(
                            text = stringResource(R.string.onboarding_next),
                            onClick = controller::next,
                        )
                        Spacer(Modifier.width(8.dp))
                        FilledButton(
                            text = stringResource(R.string.onboarding_storage_button),
                            modifier = Modifier.focusRequester(primaryFocus),
                            // 1.9.8: LocalContext 可能是语言包装后的 ContextWrapper，回落到真实 Activity。
                            onClick = {
                                context.findActivity()?.let { MediaStorageAccess.request(it) }
                            },
                        )
                    }
                    2, 3 -> {
                        // 目录永远有值（没选过就是默认路径），所以「跳过此步」只在默认路径识别不出这个库时
                        // 才出现：那时主按钮是「选择」，选对路径才会变成「下一步」。
                        val isEsdeStep = step == 2
                        val root = if (isEsdeStep) esde else tianma
                        val library = if (isEsdeStep) {
                            MediaLibrary.LIBRARY_ESDE
                        } else {
                            MediaLibrary.LIBRARY_TIANMA
                        }
                        val usable = remember(root, isEsdeStep) {
                            if (isEsdeStep) {
                                MediaLibrary.looksLikeEsde(root).ok
                            } else {
                                MediaLibrary.looksLikeTianma(root).ok
                            }
                        }
                        if (!usable) {
                            QuietTextButton(
                                text = stringResource(R.string.onboarding_media_skip),
                                onClick = controller::next,
                            )
                        } else {
                            QuietTextButton(
                                text = stringResource(R.string.onboarding_media_choose),
                                onClick = { onChooseMediaRoot(library) },
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledButton(
                            text = stringResource(
                                if (usable) R.string.onboarding_next else R.string.onboarding_media_choose,
                            ),
                            modifier = Modifier.focusRequester(primaryFocus),
                            onClick = if (usable) {
                                controller::next
                            } else {
                                { onChooseMediaRoot(library) }
                            },
                        )
                    }
                    4 -> {
                        if (controller.capturing) {
                            QuietTextButton(
                                text = stringResource(R.string.onboarding_keys_skip_role),
                                onClick = controller::skipRole,
                            )
                            Spacer(Modifier.width(8.dp))
                            FilledButton(
                                text = stringResource(R.string.onboarding_next),
                                modifier = Modifier.focusRequester(primaryFocus),
                                enabled = false,
                                onClick = {},
                            )
                        } else if (controller.rolesDone) {
                            // 12 个角色都点过之后必须能往前走，否则用户会卡在这一步。
                            QuietTextButton(
                                text = stringResource(R.string.onboarding_keys_redo),
                                onClick = controller::startCapture,
                            )
                            Spacer(Modifier.width(8.dp))
                            FilledButton(
                                text = stringResource(R.string.onboarding_next),
                                modifier = Modifier.focusRequester(primaryFocus),
                                onClick = { controller.next() },
                            )
                        } else {
                            FilledButton(
                                text = stringResource(R.string.onboarding_keys_start),
                                modifier = Modifier.focusRequester(primaryFocus),
                                onClick = controller::startCapture,
                            )
                        }
                    }
                    else -> FilledButton(
                        text = stringResource(R.string.onboarding_finish),
                        modifier = Modifier.focusRequester(primaryFocus),
                        onClick = controller::finish,
                    )
                }
            },
        )
    }
}

/** 卡片外壳：遮罩 + 圆角卡 + 标题行 + 可滚动正文 + 底部按钮，预览与正式共用。 */
@Composable
private fun OnboardingCard(
    step: Int,
    onExit: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
    footer: @Composable RowScope.() -> Unit,
    maxHeight: Dp = 620.dp,
) {
    val colors = LocalDongDongColors.current
    val scroll = rememberScrollState()
    // 六步统一外框高度：短步骤不再缩成一小条，翻页时卡片不会忽高忽低。
    // 上限按屏幕算（960×640 平板的可用高度只有 ≈384dp），手机竖屏再压到 520dp，
    // 免得一页几乎空的步骤也把整屏占满。
    val cap = if (maxHeight < 520.dp) maxHeight else 520.dp
    Column(
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .height(cap)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .border(1.dp, colors.border, RoundedCornerShape(20.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        // 六段式进度：每段等宽，走过的段高亮，翻页时位置不动。
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(OnboardingController.STEP_COUNT) { index ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (index <= step) colors.primary else colors.track),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        // 固定行高：「退出引导」按钮在最后一步不画，少了它这一行会矮 18px，
        // 六步的标题就会上下跳一格。48dp 是这一行带「退出引导」时的实测高度（M3 TextButton
        // 的最小可触区撑起来的），写死它，有没有按钮都同高。
        Row(
            modifier = Modifier.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(
                    R.string.onboarding_step,
                    step + 1,
                    OnboardingController.STEP_COUNT,
                ),
                color = colors.muted,
                fontSize = st(12f),
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.weight(1f))
            // 最后一步已是收尾，不再给「退出引导」——两个出口挨着容易被按成「放弃」。
            if (step < OnboardingController.LAST_STEP) {
                QuietTextButton(
                    text = stringResource(R.string.onboarding_exit),
                    onClick = onExit,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        // 内容区吃满中间剩余高度（fill=true），页脚才永远贴底：fill=false 时短内容会把
        // 页脚顶上去，同一套固定高度下六步的按钮却在上下跳。内容超长时在这里内部滚动。
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) { footer() }
    }
}

@Composable
private fun StepTitle(text: String) {
    Text(text, color = LocalDongDongColors.current.text, fontSize = st(17f), fontWeight = FontWeight.Bold)
}

@Composable
private fun StepBody(text: String) {
    Text(text, color = LocalDongDongColors.current.body, fontSize = st(13f), lineHeight = st(20f))
}

@Composable
private fun StatusLine(text: String, ok: Boolean) {
    val colors = LocalDongDongColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (ok) colors.statusOnText else colors.muted),
        )
        Spacer(Modifier.width(8.dp))
        Text(text, color = if (ok) colors.statusOnText else colors.muted, fontSize = st(13f))
    }
}

@Composable
private fun StepService(serviceOn: Boolean) {
    StepTitle(stringResource(R.string.onboarding_service_title))
    StepBody(stringResource(R.string.onboarding_service_body))
    Spacer(Modifier.height(4.dp))
    StatusLine(
        text = stringResource(
            if (serviceOn) R.string.onboarding_service_on else R.string.onboarding_service_off,
        ),
        ok = serviceOn,
    )
}

@Composable
private fun StepStorage(storageOn: Boolean) {
    StepTitle(stringResource(R.string.onboarding_storage_title))
    StepBody(stringResource(R.string.onboarding_storage_body))
    Spacer(Modifier.height(4.dp))
    StatusLine(
        text = stringResource(
            if (storageOn) R.string.onboarding_storage_on else R.string.onboarding_storage_off,
        ),
        ok = storageOn,
    )
    // 后台运行不是权限、是系统设置，放在这一步顺带提一句，比让用户自己去高级页翻要省事。
    Text(
        text = stringResource(R.string.onboarding_storage_bg),
        color = LocalDongDongColors.current.muted,
        fontSize = st(12f),
        lineHeight = st(18f),
    )
}

/** ③ / ④ 单独一个媒体库：只讲这一个库的默认位置、识别状态与路径；选择按钮在页脚。 */
@Composable
private fun StepMediaRoot(
    isEsde: Boolean,
    root: File?,
) {
    StepTitle(
        stringResource(
            if (isEsde) R.string.onboarding_esde_title else R.string.onboarding_tianma_title,
        ),
    )
    StepBody(
        stringResource(
            if (isEsde) R.string.onboarding_esde_body else R.string.onboarding_tianma_body,
        ),
    )
    MediaRootRow(
        label = stringResource(
            if (isEsde) R.string.media_library_esde else R.string.media_library_tianma,
        ),
        hint = stringResource(
            if (isEsde) {
                R.string.onboarding_media_esde_path
            } else {
                R.string.onboarding_media_tianma_path
            },
        ),
        root = root,
        isEsde = isEsde,
    )
}

@Composable
private fun MediaRootRow(
    label: String,
    hint: String,
    root: File?,
    isEsde: Boolean,
) {
    val colors = LocalDongDongColors.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = colors.text, fontSize = st(14f), fontWeight = FontWeight.Medium)
        Text(hint, color = colors.muted, fontSize = st(11f), lineHeight = st(16f))
        if (root == null) {
            StatusLine(
                text = stringResource(
                    if (isEsde) R.string.media_scan_bad_esde else R.string.media_scan_bad_tianma,
                ),
                ok = false,
            )
            Text(
                text = stringResource(R.string.onboarding_media_not_chosen),
                color = colors.muted,
                fontSize = st(11f),
            )
        } else {
            val check = remember(root) {
                if (isEsde) MediaLibrary.looksLikeEsde(root) else MediaLibrary.looksLikeTianma(root)
            }
            StatusLine(
                text = if (check.ok) {
                    stringResource(
                        if (isEsde) R.string.media_scan_ok_esde else R.string.media_scan_ok_tianma,
                        check.platformCount,
                    )
                } else {
                    stringResource(
                        if (isEsde) R.string.media_scan_bad_esde else R.string.media_scan_bad_tianma,
                    )
                },
                ok = check.ok,
            )
            Text(root.absolutePath, color = colors.muted, fontSize = st(11f))
        }
    }
}

@Composable
private fun StepKeyCapture(controller: OnboardingController) {
    val colors = LocalDongDongColors.current
    StepTitle(stringResource(R.string.onboarding_keys_title))
    StepBody(stringResource(R.string.onboarding_keys_body))
    val role = KeyMapping.roles.getOrNull(controller.roleIndex)
    when {
        controller.capturing && role != null -> {
            // 只显示「这一下该按什么」：原来把每个键的原始键值逐行铺满屏幕，
            // 卡片一长就把提示挤走，看着像一张日志表而不是引导。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        R.string.onboarding_keys_waiting,
                        stringResource(KeyMapping.labelRes(role)),
                    ),
                    color = colors.primary,
                    fontSize = st(26f),
                    fontWeight = FontWeight.Bold,
                )
            }
            KeyProgress(done = controller.captured.size, total = KeyMapping.roles.size)
        }
        !controller.capturing && controller.rolesDone -> Text(
            text = stringResource(R.string.onboarding_keys_done),
            color = colors.statusOnText,
            fontSize = st(14f),
        )
        else -> Text(
            text = stringResource(R.string.onboarding_keys_idle),
            color = colors.muted,
            fontSize = st(12f),
        )
    }
    controller.notice?.let { message ->
        Text(message, color = colors.muted, fontSize = st(12f))
    }
}

/** 「已完成 X / Y 键」+ 细进度条：录制时一眼看出走到哪了，不再靠翻列表数。 */
@Composable
private fun KeyProgress(done: Int, total: Int) {
    val colors = LocalDongDongColors.current
    val ratio = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.onboarding_keys_progress, done, total),
            color = colors.muted,
            fontSize = st(12f),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(colors.track),
        ) {
            if (ratio > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth(ratio)
                        .fillMaxHeight()
                        .background(colors.primary),
                )
            }
        }
    }
}

@Composable
private fun StepFinish() {
    val colors = LocalDongDongColors.current
    StepTitle(stringResource(R.string.onboarding_finish_title))
    StepBody(stringResource(R.string.onboarding_finish_body))
    Text(
        text = stringResource(R.string.onboarding_finish_touch),
        color = colors.body,
        fontSize = st(13f),
        lineHeight = st(20f),
    )
    Text(
        text = stringResource(R.string.onboarding_finish_test),
        color = colors.body,
        fontSize = st(13f),
        lineHeight = st(20f),
    )
    Text(
        text = stringResource(R.string.onboarding_finish_reopen),
        color = colors.muted,
        fontSize = st(12f),
        lineHeight = st(18f),
    )
    Text(
        text = stringResource(R.string.onboarding_finish_disclaimer),
        color = colors.muted,
        fontSize = st(11f),
        lineHeight = st(16f),
    )
}

@Composable
private fun FilledButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = LocalDongDongColors.current
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .height(42.dp)
            .widthIn(min = 120.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) colors.primary else colors.track)
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) colors.text else Color.Transparent,
                shape = RoundedCornerShape(12.dp),
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable(enabled)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) colors.canvas else colors.muted,
            fontSize = st(14f),
            fontWeight = FontWeight.Medium,
        )
    }
}

// region AS 预览：向导六步各一张，改文案/间距时不用装到机器上看。

@Preview(name = "向导①服务", showBackground = true, widthDp = 720, heightDp = 1100, locale = "zh-rCN")
@Composable
private fun OnboardingServicePreview() {
    WizardPreview(step = 0) { StepService(serviceOn = false) }
}

@Preview(name = "向导②存储", showBackground = true, widthDp = 720, heightDp = 1100, locale = "zh-rCN")
@Composable
private fun OnboardingStoragePreview() {
    WizardPreview(step = 1) { StepStorage(storageOn = true) }
}

@Preview(name = "向导③ES-DE 目录", showBackground = true, widthDp = 720, heightDp = 1100, locale = "zh-rCN")
@Composable
private fun OnboardingMediaPreview() {
    WizardPreview(step = 2) {
        StepMediaRoot(
            isEsde = true,
            root = File("/storage/emulated/0/ES-DE/downloaded_media"),
        )
    }
}

@Preview(name = "向导④天马G 目录", showBackground = true, widthDp = 720, heightDp = 1100, locale = "zh-rCN")
@Composable
private fun OnboardingTianmaPreview() {
    WizardPreview(step = 3) {
        StepMediaRoot(
            isEsde = false,
            root = File("/storage/emulated/0/Roms"),
        )
    }
}

@Preview(name = "向导⑤按键自检", showBackground = true, widthDp = 720, heightDp = 1100, locale = "zh-rCN")
@Composable
private fun OnboardingKeysPreview() {
    WizardPreview(step = 4) {
        StepTitle(stringResource(R.string.onboarding_keys_title))
        StepBody(stringResource(R.string.onboarding_keys_body))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(
                    R.string.onboarding_keys_waiting,
                    stringResource(R.string.pad_role_l1),
                ),
                color = LocalDongDongColors.current.primary,
                fontSize = st(26f),
                fontWeight = FontWeight.Bold,
            )
        }
        KeyProgress(done = 3, total = 12)
    }
}

@Preview(name = "向导⑥完成", showBackground = true, widthDp = 720, heightDp = 1100, locale = "zh-rCN")
@Composable
private fun OnboardingFinishPreview() {
    WizardPreview(step = 5) { StepFinish() }
}

@Composable
private fun WizardPreview(step: Int, content: @Composable ColumnScope.() -> Unit) {
    DongDongTheme(dark = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0E13)),
            contentAlignment = Alignment.Center,
        ) {
            OnboardingCard(
                step = step,
                onExit = {},
                content = content,
                footer = {
                    if (step > 0) {
                        QuietTextButton(text = stringResource(R.string.onboarding_prev), onClick = {})
                    }
                    Spacer(Modifier.weight(1f))
                    FilledButton(text = stringResource(R.string.onboarding_next), onClick = {})
                },
            )
        }
    }
}

// endregion
