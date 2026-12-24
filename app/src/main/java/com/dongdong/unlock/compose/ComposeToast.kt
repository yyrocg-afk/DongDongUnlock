package com.dongdong.unlock.compose

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 应用内轻提示（替代系统 Toast）。
 *
 * 系统 Toast 在 Android 11+ 是白底浮条、左侧图标被强制绑成应用图标，深色模式下很突兀；
 * 这里改成自绘圆角浮条：底色/文字/描边全部取 DongDongColors，深浅主题自动跟随，
 * 图标换成可控的小圆点（提示）或勾（完成），也可以 [LightToastKind.PLAIN] 纯文字。
 *
 * 只做“显示”这一件事：浮条本身不可点击、不可聚焦，出现与消失都不动焦点，
 * 手柄操作时不会把选中项抢走。
 */
internal enum class LightToastKind {
    /** 普通提示：左侧一个小圆点。 */
    INFO,

    /** 操作完成：左侧一个勾，绿色。 */
    DONE,

    /** 纯文字：不画图标。 */
    PLAIN,
}

internal data class LightToastMessage(
    val id: Long,
    /** 已经是文字的提示（少数直接传字符串的场合）。 */
    val text: String?,
    /** 传资源 id 的提示：由宿主在显示那一刻解析，切语言重建后能拿到新语言的文案。 */
    val resId: Int,
    val args: List<Any>,
    val kind: LightToastKind,
)

internal object LightToast {
    private val state = MutableStateFlow<LightToastMessage?>(null)

    internal val current: StateFlow<LightToastMessage?> = state.asStateFlow()

    private var seq = 0L

    /** 显示一条轻提示；连着来两条时后者直接顶掉前者（不排队，避免堆积）。 */
    fun show(text: CharSequence, kind: LightToastKind = LightToastKind.INFO) {
        val body = text.toString()
        if (body.isBlank()) return
        seq += 1
        state.value = LightToastMessage(seq, body, 0, emptyList(), kind)
    }

    /**
     * 显示一条资源文案的提示。文案不在这里解析，留到宿主显示时用当时的 Context 取，
     * 这样「切语言 → 重建」时显示的是新语言。
     */
    fun showResource(@StringRes res: Int, args: List<Any>, kind: LightToastKind) {
        seq += 1
        state.value = LightToastMessage(seq, null, res, args, kind)
    }

    internal fun clear(id: Long) {
        if (state.value?.id == id) state.value = null
    }
}

/** 在任意地方（含非 Composable 回调）弹一条提示。 */
internal fun lightToast(@StringRes res: Int, vararg args: Any) {
    LightToast.showResource(res, args.toList(), LightToastKind.INFO)
}

/** 完成类提示（带勾）。 */
internal fun lightToastDone(@StringRes res: Int, vararg args: Any) {
    LightToast.showResource(res, args.toList(), LightToastKind.DONE)
}

/**
 * 轻提示的宿主，挂在设置页最外层 Box 的最后一个子节点（浮在内容与向导之上）。
 * 放在 Compose 树最顶层是为了：页面切换、向导开合都不会把正在显示的提示带走。
 */
@Composable
internal fun LightToastHost(modifier: Modifier = Modifier) {
    val colors = LocalDongDongColors.current
    val message by LightToast.current.collectAsState()
    var shown by remember { mutableStateOf<LightToastMessage?>(null) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(message?.id) {
        val incoming = message
        if (incoming == null) {
            visible = false
            return@LaunchedEffect
        }
        shown = incoming
        visible = true
        delay(2200)
        if (LightToast.current.value?.id == incoming.id) {
            visible = false
            // 等淡出播完再清状态，否则新挂载的宿主（如切语言重建后）会把旧提示重播一遍。
            delay(220)
            LightToast.clear(incoming.id)
        }
    }

    val shape = RoundedCornerShape(12.dp)
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = visible && shown != null,
            enter = fadeIn(tween(140)) + slideInVertically(tween(180)) { it / 3 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 3 },
        ) {
            val body = shown ?: return@AnimatedVisibility
            val context = LocalContext.current
            // 文案在这里才解析：切语言触发重建后，宿主用的是新 Activity 的 Context。
            val text = if (body.resId != 0) {
                if (body.args.isEmpty()) {
                    context.getString(body.resId)
                } else {
                    context.getString(body.resId, *body.args.toTypedArray())
                }
            } else {
                body.text.orEmpty()
            }
            Row(
                modifier = Modifier
                    .padding(start = 24.dp, end = 24.dp, bottom = 28.dp)
                    .widthIn(max = 520.dp)
                    .shadow(10.dp, shape)
                    .clip(shape)
                    .background(colors.surface)
                    .border(1.dp, colors.border, shape)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (body.kind) {
                    LightToastKind.INFO -> Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(colors.primary, CircleShape),
                    )

                    LightToastKind.DONE -> Text(
                        text = "✓",
                        color = colors.statusOnText,
                        fontSize = st(14f),
                        fontWeight = FontWeight.Bold,
                    )

                    LightToastKind.PLAIN -> Unit
                }
                Text(
                    text = text,
                    color = colors.text,
                    fontSize = st(13f),
                    lineHeight = st(19f),
                )
            }
        }
    }
}
