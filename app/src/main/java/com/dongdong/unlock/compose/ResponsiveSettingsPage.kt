package com.dongdong.unlock.compose

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * One card in the responsive settings grid.
 *
 * [span] follows the legacy SettingsSection.span contract: it is only honoured
 * when the grid really has more than one column, and a 3-column grid may place
 * a span=2 card in a full row instead of squeezing a neighbour beside it.
 */
internal class SettingsBlock(
    val key: String,
    val span: Int = 1,
    val content: @Composable () -> Unit,
)

/**
 * Shared four-page scaffold: the header is the first LazyColumn item, so it
 * scrolls away with the cards. Cards are packed into rows of [spec.columns]
 * columns; each row uses IntrinsicSize.Min + fillMaxHeight so the cards in one
 * row end up the same height even when their bodies differ.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ResponsiveSettingsPage(
    title: String,
    summary: String,
    spec: ComposeLayoutSpec,
    blocks: List<SettingsBlock>,
    header: (@Composable () -> Unit)? = null,
    animateChanges: Boolean = false,
    // debug-only 深链（ID-198）：非 null 时用一次 LaunchedEffect 把对应 SettingsBlock 滚进视口，
    // 滚完回调 onScrollToBlockDone 让上层清掉这个 key。正常打开页面时为 null，不挂协程、不读状态。
    scrollToBlockKey: String? = null,
    onScrollToBlockDone: () -> Unit = {},
) {
    val colors = LocalDongDongColors.current
    val rows = rememberPackedRows(blocks, spec.columns)
    val listState = rememberLazyListState()
    // 媒体页（animateChanges）把整页卡片放在同一个 LazyColumn item 的 AnimatedContent 里，没有行号可滚，
    // 只能让目标卡自己登记 BringIntoViewRequester，再请 LazyColumn 把它滚进来。
    val bringRequesters = remember { mutableMapOf<String, BringIntoViewRequester>() }
    if (scrollToBlockKey != null) {
        LaunchedEffect(scrollToBlockKey) {
            val key = scrollToBlockKey
            com.dongdong.unlock.Diag.i("deeplink", "scroll key=$key blocks=${blocks.joinToString("|") { it.key }}")
            if (blocks.any { it.key == key }) {
                if (!animateChanges) {
                    val rowIndex = rows.indexOfFirst { row -> row.any { it.key == key } }
                    // +1：LazyColumn 第 0 项是 page-header
                    if (rowIndex >= 0) listState.scrollToItem(rowIndex + 1)
                } else {
                    var tries = 0
                    while (bringRequesters[key] == null && tries < 10) {
                        withFrameNanos { }
                        tries++
                    }
                    // 等这一帧的测量/布局把节点挂上，再请求滚进视口
                    withFrameNanos { }
                    runCatching { bringRequesters[key]?.bringIntoView() }
                }
            }
            onScrollToBlockDone()
        }
    }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val portrait = maxHeight > maxWidth || maxWidth < 600.dp
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = 8.dp,
                end = 8.dp,
                top = 4.dp,
                bottom = if (spec.mobile) 96.dp else 84.dp,
            ),
            // 1.9.8 spacing pass: 16dp between cards vs 12dp between rows inside a card — the
            // hierarchy has to read card-gap > row-gap, otherwise four stacked cards blur into one.
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "page-header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 4.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp),
                    ) {
                        if (portrait) {
                            Text(
                                text = title,
                                fontSize = st(20f),
                                lineHeight = st(28f),
                                fontWeight = FontWeight.Bold,
                                color = colors.text,
                            )
                            Text(
                                text = summary,
                                fontSize = st(12f),
                                lineHeight = st(17f),
                                color = colors.muted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = title,
                                    fontSize = st(20f),
                                    lineHeight = st(28f),
                                    fontWeight = FontWeight.Bold,
                                    color = colors.text,
                                    maxLines = 1,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = summary,
                                    fontSize = st(12f),
                                    lineHeight = st(17f),
                                    color = colors.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    if (header != null) {
                        Box(modifier = Modifier.padding(top = 10.dp)) { header() }
                    }
                }
            }
            if (!animateChanges) {
                itemsIndexed(rows) { _, row ->
                    SettingsRow(row, spec)
                }
            } else {
                item(key = "animated-cards") {
                    AnimatedContent(
                        targetState = blocks,
                        contentKey = { target -> target.joinToString("|") { it.key } },
                        transitionSpec = {
                            (fadeIn(tween(320)) + scaleIn(tween(320), initialScale = 0.94f))
                                .togetherWith(
                                    fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.98f),
                                )
                                .using(
                                    SizeTransform(
                                        clip = false,
                                        sizeAnimationSpec = { _, _ -> tween(340) },
                                    ),
                                )
                        },
                        label = "settings-cards",
                    ) { target ->
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            rememberPackedRows(target, spec.columns).forEachIndexed { index, row ->
                                var shown by remember(target, index) { mutableStateOf(false) }
                                LaunchedEffect(target, index) {
                                    delay(index * 45L)
                                    shown = true
                                }
                                val rowAlpha by animateFloatAsState(
                                    targetValue = if (shown) 1f else 0f,
                                    animationSpec = tween(280),
                                    label = "row-alpha-$index",
                                )
                                val rowOffset by animateDpAsState(
                                    targetValue = if (shown) 0.dp else 20.dp,
                                    animationSpec = tween(280),
                                    label = "row-offset-$index",
                                )
                                Box(
                                    modifier = Modifier.graphicsLayer {
                                        alpha = rowAlpha
                                        translationY = rowOffset.toPx()
                                    },
                                ) {
                                    // 仅深链定位期间才挂 BringIntoViewRequester；平时媒体页不多挂任何节点
                                    SettingsRow(row, spec, if (scrollToBlockKey != null) bringRequesters else null)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SettingsRow(
    row: List<SettingsBlock>,
    spec: ComposeLayoutSpec,
    bringRequesters: MutableMap<String, BringIntoViewRequester>? = null,
) {
    // 2026-12-15 夜间自查（477V 四角卡底部约 157dp 空白）：同一行有多张卡时才需要
    // IntrinsicSize.Min + fillMaxHeight 拉齐高度；独占一行的卡（如 span=2 的四角卡）
    // 走 intrinsic 会被 aspectRatio 子项的固有高度高估撑高，卡内底部多出一大块空白。
    // 单卡行直接按实际内容测量，不再做固有高度查询。
    val solo = row.size == 1
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (solo) Modifier else Modifier.height(IntrinsicSize.Min)),
        horizontalArrangement = Arrangement.spacedBy(spec.spacingDp.dp),
    ) {
        row.forEach { block ->
            val requester = if (bringRequesters != null) {
                remember(bringRequesters, block.key) {
                    BringIntoViewRequester().also { bringRequesters[block.key] = it }
                }
            } else {
                null
            }
            Box(
                modifier = Modifier
                    .weight(block.span.toFloat())
                    .then(if (solo) Modifier else Modifier.fillMaxHeight())
                    .then(if (requester != null) Modifier.bringIntoViewRequester(requester) else Modifier),
            ) {
                CompositionLocalProvider(LocalSettingCardFillHeight provides !solo) {
                    block.content()
                }
            }
        }
    }
}

private fun rememberPackedRows(
    blocks: List<SettingsBlock>,
    columns: Int,
): List<List<SettingsBlock>> {
    val safeColumns = columns.coerceAtLeast(1)
    val rows = mutableListOf<List<SettingsBlock>>()
    var current = mutableListOf<SettingsBlock>()
    var used = 0
    blocks.forEach { block ->
        val span = block.span.coerceIn(1, safeColumns)
        if (current.isNotEmpty() && used + span > safeColumns) {
            rows += current
            current = mutableListOf()
            used = 0
        }
        current += block
        used += span
    }
    if (current.isNotEmpty()) rows += current
    return rows
}
