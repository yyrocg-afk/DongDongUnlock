package com.dongdong.unlock.compose

import android.app.TimePickerDialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dongdong.unlock.KeyMapping
import com.dongdong.unlock.LockBehaviorSettings
import com.dongdong.unlock.MediaClipStore
import com.dongdong.unlock.MediaCorner
import com.dongdong.unlock.MediaCornerItem
import com.dongdong.unlock.MediaLibrary
import com.dongdong.unlock.MediaScanManifest
import com.dongdong.unlock.MediaScreensaverSettings
import com.dongdong.unlock.MediaScreensaverSettingsStore
import com.dongdong.unlock.MediaStorageAccess
import com.dongdong.unlock.R
import com.dongdong.unlock.SettingsBackup
import com.dongdong.unlock.findActivity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Preview-only switch so screenshot rendering never asks the platform for storage state. */
internal data class MediaPreviewConfig(
    val hasAccess: Boolean = true,
    val esdePath: String? = null,
    val tianmaPath: String? = null,
)

internal val LocalMediaPreview = staticCompositionLocalOf<MediaPreviewConfig?> { null }

@Composable
internal fun MediaLibraryBlock(
    media: MediaScreensaverSettings,
    reload: () -> Unit,
    onChangeRoot: (String) -> Unit,
) {
    val context = LocalContext.current
    val preview = LocalMediaPreview.current
    val hasAccess = preview?.hasAccess ?: MediaStorageAccess.hasAccess(context)
    // Every tab switch recomposes this block. The directory-shape probe and the snapshot
    // parse are cheap next to a full scan, but they still produced a visible "检查中"
    // flash each time; keep the last result for this root/filter pair until a scan or a
    // folder change invalidates it.
    val cacheKey = media.mediaRootKey + "|" + media.platformFilter.sorted().joinToString(",")
    val cached = if (preview == null) MediaMasterCache.get(cacheKey) else null
    // The media page is rebuilt by AnimatedContent on every master-switch flip. Directory
    // probes and the 1000-entry snapshot parse used to run inside remember{} on the main
    // thread, which made the expand/collapse animation visibly stutter. Start from cheap
    // placeholders and fill them in off the main thread.
    var esdePath by remember(cacheKey) {
        mutableStateOf(cached?.esdePath ?: media.rootDirectory.absolutePath)
    }
    var esdeOk by remember(cacheKey, hasAccess, preview) {
        mutableStateOf(cached?.esdeOk ?: (preview != null))
    }
    var tianmaOk by remember(cacheKey, hasAccess, preview) {
        mutableStateOf(cached?.tianmaOk ?: (preview != null))
    }
    var status by remember(cacheKey, preview) {
        mutableStateOf(cached?.status ?: MediaStatus(0, 0L, media.rootDirectory.absolutePath))
    }
    var checking by remember(cacheKey, hasAccess, preview) {
        mutableStateOf(preview == null && cached == null)
    }
    LaunchedEffect(cacheKey, hasAccess, preview) {
        if (preview != null) {
            checking = false
            return@LaunchedEffect
        }
        if (cached != null) {
            checking = false
            return@LaunchedEffect
        }
        checking = true
        val startedAt = System.currentTimeMillis()
        val loaded = withContext(Dispatchers.IO) {
            val esdeDir = MediaLibrary.esdeRoot(media.rootDirectory)
            MasterStatus(
                esdePath = esdeDir.absolutePath,
                esdeOk = hasAccess && MediaLibrary.looksLikeEsde(media.rootDirectory).ok,
                tianmaOk = hasAccess && MediaLibrary.looksLikeTianma(media.tianmaRootDirectory).ok,
                status = loadMediaStatus(context, media),
            )
        }
        // Keep the checking state on screen for a beat even when the probe is instant;
        // otherwise "✓ 已识别" flashes in and out within one frame.
        val remaining = 650L - (System.currentTimeMillis() - startedAt)
        if (remaining > 0L) delay(remaining)
        esdePath = loaded.esdePath
        esdeOk = loaded.esdeOk
        tianmaOk = loaded.tianmaOk
        status = loaded.status
        MediaMasterCache.put(cacheKey, loaded)
        checking = false
    }
    var scanning by remember { mutableStateOf(false) }
    // 1.9.8 (媒体库卡紧凑化): 一行标题带状态徽标、一行路径、一行快照、一个整宽按钮。
    // 快照与上次扫描原来各占一行，现在合成「已收录 N 个条目 · 上次扫描 …」。
    val checkingText = stringResource(R.string.compose_media_checking)
    val metaText = if (checking) {
        checkingText
    } else {
        val countText = if (status.total == 0) {
            stringResource(R.string.compose_media_empty)
        } else {
            stringResource(R.string.compose_media_count, status.total)
        }
        val scanText = if (status.lastScan == 0L) {
            stringResource(R.string.compose_last_scan_never)
        } else {
            stringResource(
                R.string.compose_last_scan,
                SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(status.lastScan)),
            )
        }
        stringResource(R.string.compose_media_meta, countText, scanText)
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // 进度条只在检查期间占位：检查完不再留一条 3dp 空带，卡片第一行直接是目录。
        if (checking) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = LocalDongDongColors.current.primary,
            )
        }
        MediaLibraryRow(
            title = stringResource(R.string.media_library_esde),
            path = preview?.esdePath ?: esdePath,
            found = esdeOk,
            hasAccess = hasAccess,
            checking = checking,
            onChange = {
                if (hasAccess) {
                    onChangeRoot(MediaLibrary.LIBRARY_ESDE)
                } else {
                    // 1.9.8: LocalContext 可能是语言包装后的 ContextWrapper，不能再强转。
                    runCatching { context.findActivity()?.let { MediaStorageAccess.request(it) } }
                }
            },
            onClear = {
                MediaScreensaverSettingsStore.resetMediaRoot(context)
                reload()
            },
        )
        MediaLibraryRow(
            title = stringResource(R.string.media_library_tianma),
            path = preview?.tianmaPath ?: media.tianmaRootDirectory.absolutePath,
            found = tianmaOk,
            hasAccess = hasAccess,
            checking = checking,
            onChange = {
                if (hasAccess) {
                    onChangeRoot(MediaLibrary.LIBRARY_TIANMA)
                } else {
                    runCatching { context.findActivity()?.let { MediaStorageAccess.request(it) } }
                }
            },
            onClear = {
                MediaScreensaverSettingsStore.resetTianmaRoot(context)
                reload()
            },
        )
        Text(
            text = metaText,
            fontSize = st(11f),
            lineHeight = st(15f),
            color = LocalDongDongColors.current.muted,
            maxLines = 2,
        )
        // 1.9.8（媒体库卡收口）：自动扫描开关从「高级」搬回本卡，紧贴在手工扫描按钮上方。
        // 两者本来就是同一件事的两面（扫不扫 / 什么时候扫），分放在两页会被读成两个互不相干
        // 的功能；现在在一张卡里上下相邻，关系一眼可见。
        SwitchRow(
            title = stringResource(R.string.media_auto_scan),
            summary = stringResource(R.string.media_auto_scan_summary),
            checked = media.autoScan,
            summaryBelow = true,
            onCheckedChange = { value ->
                MediaScreensaverSettingsStore.setAutoScan(context, value)
                reload()
            },
        )
        // 1.9.8 (拆分媒体卡): 手工扫描留在两行状态下面，本卡不再带滑杆。
        // 1.9.8 (媒体库卡紧凑化): 由文字链改成整宽按钮，作为本卡唯一的主操作。
        MediaScanButton(
            text = if (scanning) {
                stringResource(R.string.compose_scanning)
            } else {
                stringResource(R.string.compose_scan)
            },
            scanning = scanning,
            onClick = {
                if (scanning) return@MediaScanButton
                scanning = true
                val esdePathForScan = esdePath
                Thread {
                    // 2026-12-25: 手工扫描也是后台重活，降到 background 优先级，扫描期间不拖慢设置页滚动。
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                    val snapshot = File(context.filesDir, MediaClipStore.SNAPSHOT_FILE_NAME)
                    val previous = runCatching {
                        snapshot.readText().let { MediaClipStore.decode(it, media.mediaRootKey) }
                    }.getOrNull()
                    val manifest = MediaScanManifest.file(context.filesDir)
                    val unchanged = if (previous.isNullOrEmpty()) {
                        emptySet()
                    } else {
                        MediaScanManifest.unchanged(
                            media.rootDirectory,
                            media.tianmaRootDirectory,
                            MediaScanManifest.load(manifest),
                        )
                    }
                    val clips = runCatching {
                        MediaLibrary.scanAll(
                            media.rootDirectory,
                            media.tianmaRootDirectory,
                            emptySet(),
                            previous,
                            unchanged,
                        )
                    }.getOrNull()
                    if (clips != null) {
                        runCatching {
                            val temp = File(snapshot.parentFile, snapshot.name + ".tmp")
                            temp.writeText(MediaClipStore.encode(media.mediaRootKey, clips))
                            if (!temp.renameTo(snapshot)) {
                                temp.copyTo(snapshot, overwrite = true)
                                temp.delete()
                            }
                            MediaScanManifest.save(
                                manifest,
                                MediaScanManifest.entriesFor(
                                    media.rootDirectory,
                                    media.tianmaRootDirectory,
                                    clips,
                                    System.currentTimeMillis(),
                                ),
                            )
                        }
                        // ID-007 R2 批 1: 手工扫描后同步重建启动索引并落盘（与服务端同一纯逻辑）。
                        runCatching {
                            val result = com.dongdong.unlock.RomIndexBuilder.buildAndResolve(
                                media.rootDirectory,
                                media.tianmaRootDirectory,
                                hasStorageAccess = MediaStorageAccess.hasAccess(context),
                            )
                            com.dongdong.unlock.RomIndexStore.persist(
                                context.filesDir,
                                result.roots.key,
                                result.index,
                            )
                        }
                    }
                    val nextStatus = loadMediaStatus(context, media)
                    val nextEsdeOk = runCatching {
                        MediaLibrary.looksLikeEsde(media.rootDirectory).ok
                    }.getOrDefault(false)
                    val nextTianmaOk = runCatching {
                        MediaLibrary.looksLikeTianma(media.tianmaRootDirectory).ok
                    }.getOrDefault(false)
                    Handler(Looper.getMainLooper()).post {
                        scanning = false
                        status = nextStatus
                        esdeOk = nextEsdeOk
                        tianmaOk = nextTianmaOk
                        MediaMasterCache.put(
                            cacheKey,
                            MasterStatus(esdePathForScan, nextEsdeOk, nextTianmaOk, nextStatus),
                        )
                        if (clips == null) {
                            lightToast(R.string.compose_scan_failed)
                        } else {
                            lightToastDone(R.string.compose_media_updated)
                        }
                        reload()
                    }
                }.start()
            },
        )
    }
}

@Composable
private fun MediaLibraryRow(
    title: String,
    path: String,
    found: Boolean,
    hasAccess: Boolean,
    checking: Boolean = false,
    onChange: () -> Unit,
    onClear: (() -> Unit)? = null,
) {
    val colors = LocalDongDongColors.current
    val ok = found && !checking
    val statusText = stringResource(
        when {
            checking -> R.string.media_status_checking
            !hasAccess -> R.string.media_status_required
            found -> R.string.media_status_found
            else -> R.string.media_status_missing
        },
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        // 1.9.8 (媒体库卡紧凑化): 状态由第三行改成标题右侧的徽标，行高只剩标题 + 路径两行；
        // 顶对齐让「更改 / 清空」贴着标题行，窄栏路径折行时按钮不会落到路径中间。
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    // fill = false：标题过长时先省略标题，徽标不被挤出可见区。
                    modifier = Modifier.weight(1f, fill = false),
                    fontSize = st(13f),
                    fontWeight = FontWeight.Bold,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = statusText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background((if (ok) colors.primary else colors.muted).copy(alpha = 0.12f))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                    fontSize = st(10f),
                    color = if (ok) colors.primary else colors.muted,
                    maxLines = 1,
                )
            }
            // 1.9.8 (拆分媒体卡): 窄栏里长路径会折行，继承下来的行高把三行撑得很散；压到 13sp。
            Text(
                text = path,
                fontSize = st(10f),
                lineHeight = st(13f),
                color = colors.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            QuietTextButton(
                text = stringResource(
                    if (hasAccess) R.string.media_row_change else R.string.media_row_grant,
                ),
                onClick = onChange,
            )
            if (onClear != null) {
                QuietTextButton(
                    text = stringResource(R.string.media_row_clear),
                    onClick = onClear,
                )
            }
        }
    }
}

/**
 * 1.9.8 (媒体库卡紧凑化): 扫描原来是一个和「更改 / 清空」同款的文字链，夹在两个文字链中间
 * 分不出主次。改成整宽、带主色底纹的按钮：手柄焦点用 2dp 主色描边表示，不叠 ripple，
 * 避免深色页面上按一下闪一次白。
 */
@Composable
private fun MediaScanButton(
    text: String,
    scanning: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalDongDongColors.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(shape)
            // 焦点态先于 clickable 挂 onFocusChanged：onFocusChanged 必须排在 focus target
            // 之前（与 QuietTextButton 同序），排在 clickable 之后收不到焦点事件。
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
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = !scanning,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (scanning) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = colors.primary,
                )
            }
            Text(
                text = text,
                fontSize = st(13f),
                fontWeight = FontWeight.Bold,
                color = colors.primary,
                maxLines = 1,
            )
        }
    }
}

private data class MediaStatus(val total: Int, val lastScan: Long, val root: String)

private data class MasterStatus(
    val esdePath: String,
    val esdeOk: Boolean,
    val tianmaOk: Boolean,
    val status: MediaStatus,
)

/** Process-wide cache so switching tabs does not re-probe the media folders. */
private object MediaMasterCache {
    private var key: String? = null
    private var value: MasterStatus? = null

    fun get(key: String): MasterStatus? = if (this.key == key) value else null

    fun put(key: String, status: MasterStatus) {
        this.key = key
        value = status
    }
}

private fun loadMediaStatus(context: Context, media: MediaScreensaverSettings): MediaStatus {
    val snapshot = File(context.filesDir, MediaClipStore.SNAPSHOT_FILE_NAME)
    val clips = runCatching {
        MediaClipStore.decode(snapshot.readText(), media.mediaRootKey)
    }.getOrNull().orEmpty()
    val shown = if (media.platformFilter.isEmpty()) {
        clips
    } else {
        clips.filter { MediaLibrary.matchesFilter(it, media.platformFilter) }
    }
    val last = MediaScanManifest.load(MediaScanManifest.file(context.filesDir))
        .values.maxOfOrNull { it.scannedAt } ?: 0L
    return MediaStatus(shown.size, last, media.rootDirectory.absolutePath)
}

@Composable
internal fun MediaCornersBlock(media: MediaScreensaverSettings, reload: () -> Unit) {
    val context = LocalContext.current
    var pick by remember { mutableStateOf<MediaCorner?>(null) }
    var pending by remember { mutableStateOf<Pair<MediaCorner, MediaCornerItem>?>(null) }
    val labels = mapOf(
        MediaCorner.TOP_LEFT to stringResource(R.string.corner_slot_tl),
        MediaCorner.TOP_RIGHT to stringResource(R.string.corner_slot_tr),
        MediaCorner.BOTTOM_LEFT to stringResource(R.string.corner_slot_bl),
        MediaCorner.BOTTOM_RIGHT to stringResource(R.string.corner_slot_br),
    )
    val colors = LocalDongDongColors.current
    // 1.9.9（工单「四角卡 = 模拟屏幕」）：原来四角只是 2×2 的四块文字格，看不出「这是屏幕的四角」。
    // 改成一块 16:9 的迷你屏幕轮廓：四个角位真实贴在屏幕四角，每格 = 元素图标 + 当前名称；
    // 点任意角位仍然弹同一张选择列表，显示/互换逻辑一点没动。
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.media_corners_caption),
            fontSize = st(11f),
            color = colors.muted,
        )
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    // 宽屏上限 460dp：340dp 在 477V（内容宽约 620dp）上两侧各留约 140dp 空白；
                    // 竖屏内容不足 460dp，fillMaxWidth 仍铺满可用宽度，所以手机形态不变。
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .aspectRatio(SCREEN_ASPECT)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.chip)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp)),
            ) {
                MediaCorner.entries.forEach { corner ->
                    CornerCell(
                        item = media.cornerOf(corner),
                        align = when (corner) {
                            MediaCorner.TOP_LEFT -> Alignment.TopStart
                            MediaCorner.TOP_RIGHT -> Alignment.TopEnd
                            MediaCorner.BOTTOM_LEFT -> Alignment.BottomStart
                            MediaCorner.BOTTOM_RIGHT -> Alignment.BottomEnd
                        },
                    ) { pick = corner }
                }
            }
        }
    }

    val corner = pick
    if (corner != null) {
        val currentItem = media.cornerOf(corner)
        val cancelFocus = remember { FocusRequester() }
        val firstRowFocus = remember { FocusRequester() }
        val lastRowFocus = remember { FocusRequester() }
        // 工单「角位弹窗瘦身」：AlertDialog 自带的大内边距 + 5×43dp 行把弹窗撑到近满屏，
        // 且「游戏 Logo 现在在右上角」这种长句把行切成左右两半。改成自绘 Surface：
        // 顶部一行标题、5 行「图标 + 名称 + 占用徽章」、底部只留「取消」，整卡随内容包裹。
        Dialog(
            onDismissRequest = { pick = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Surface(
                    // 先卡上限再按比例取宽：fillMaxWidth 会锁死宽度约束，写在 widthIn 前面
                    // 会让 400dp 的上限失效（实测弹窗被撑到 540dp 宽）。
                    modifier = Modifier
                        .widthIn(max = 400.dp)
                        .fillMaxWidth(0.84f)
                        .heightIn(max = maxHeight * 0.9f),
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surface,
                    tonalElevation = 0.dp,
                ) {
                    Column {
                        // 第一段：固定顶栏（只有角位名，当前值由行内高亮表达，不再重复一遍）。
                        Text(
                            text = labels.getValue(corner),
                            fontSize = st(16f),
                            fontWeight = FontWeight.Bold,
                            color = colors.text,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp),
                        )
                        // 第二段：5 个选项，行高按内容压扁；选项多时内部滚动，不撑高弹窗。
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            MediaCornerItem.entries.forEach { item ->
                                val current = currentItem == item
                                val owner = media.corners().entries
                                    .firstOrNull { it.value == item && it.key != corner }?.key
                                val first = item == MediaCornerItem.entries.first()
                                val last = item == MediaCornerItem.entries.last()
                                var focused by remember(item) { mutableStateOf(false) }
                                val interaction = remember(item) { MutableInteractionSource() }
                                val rowShape = RoundedCornerShape(10.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 1.dp)
                                        .clip(rowShape)
                                        // 十字键不许跑出弹窗：第一行按上 / 最后一行按下都落在「取消」上，
                                        // 「取消」按上回到最后一行。不设出口的弹窗按方向键会掉进内容区背后。
                                        .focusProperties {
                                            if (first) up = cancelFocus
                                            if (last) down = cancelFocus
                                        }
                                        .then(
                                            when {
                                                last -> Modifier.focusRequester(lastRowFocus)
                                                first -> Modifier.focusRequester(firstRowFocus)
                                                else -> Modifier
                                            },
                                        )
                                        .onFocusChanged { focused = it.isFocused }
                                        .background(
                                            if (current) {
                                                colors.primary.copy(alpha = if (colors.isDark) 0.20f else 0.12f)
                                            } else {
                                                Color.Transparent
                                            },
                                        )
                                        .then(
                                            if (focused) {
                                                Modifier.border(2.dp, colors.primary, rowShape)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .clickable(interactionSource = interaction, indication = null) {
                                            pick = null
                                            if (item != MediaCornerItem.NONE && owner != null &&
                                                media.cornerOf(corner) != MediaCornerItem.NONE
                                            ) {
                                                pending = corner to item
                                            } else {
                                                MediaScreensaverSettingsStore.setCornerItem(context, corner, item)
                                                reload()
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        painter = painterResource(cornerIconRes(item)),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = if (current) colors.primary else colors.muted,
                                    )
                                    Spacer(Modifier.size(10.dp))
                                    Text(
                                        text = cornerItemLabel(item),
                                        fontSize = st(14f),
                                        fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (current) colors.primary else colors.text,
                                        modifier = Modifier.weight(1f),
                                    )
                                    when {
                                        // 已被别的角位占用：只留一枚紧凑徽章「右上角」，不再左右拉一条长句。
                                        owner != null && item != MediaCornerItem.NONE -> Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(colors.valueChip)
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = labels.getValue(owner),
                                                fontSize = st(10f),
                                                color = colors.muted,
                                            )
                                        }
                                        current -> Text("✓", fontSize = st(14f), color = colors.primary)
                                    }
                                }
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
                        // 第三段：固定底栏。选中即生效，这里只需要一个关闭键。
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = { pick = null },
                                modifier = Modifier
                                    // 「取消」在列表下方：按上回到最后一行，按下绕回第一行，弹窗内闭环。
                                    .focusProperties {
                                        up = lastRowFocus
                                        down = firstRowFocus
                                    }
                                    .focusRequester(cancelFocus),
                            ) {
                                Text(
                                    text = stringResource(android.R.string.cancel),
                                    fontSize = st(13f),
                                    color = colors.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val conflict = pending
    if (conflict != null) {
        val (targetCorner, targetItem) = conflict
        val owner = media.corners().entries.first { it.value == targetItem }.key
        AlertDialog(
            onDismissRequest = { pending = null },
            title = {
                Text(
                    stringResource(
                        R.string.corner_conflict_title,
                        cornerItemLabel(targetItem),
                        labels.getValue(owner),
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val map = media.corners().toMutableMap()
                    val displaced = map.getValue(targetCorner)
                    map[targetCorner] = targetItem
                    map[owner] = displaced
                    MediaScreensaverSettingsStore.setCorners(context, map)
                    pending = null
                    reload()
                }) { Text(stringResource(R.string.corner_conflict_swap)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    MediaScreensaverSettingsStore.setCornerItem(context, targetCorner, targetItem)
                    pending = null
                    reload()
                }) { Text(stringResource(R.string.corner_conflict_move, cornerItemLabel(media.cornerOf(targetCorner)))) }
            },
        )
    }
}

/** 16:9 迷你屏幕的宽高比：要看得出来是块屏，又不能把卡片撑成一整屏。 */
private const val SCREEN_ASPECT = 16f / 9f

/**
 * 迷你屏幕四角的一格：元素图标 + 当前名称（ID-130：去掉「左上角」等角位小字，把空间留给
 * 图标与名称放大）。整格可点可聚焦，焦点只叠一圈主题色描边（不叠 ripple，深色页面上按一下
 * 不会闪白）。
 */
@Composable
private fun BoxScope.CornerCell(
    item: MediaCornerItem,
    align: Alignment,
    onClick: () -> Unit,
) {
    val colors = LocalDongDongColors.current
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(10.dp)
    val empty = item == MediaCornerItem.NONE
    Column(
        modifier = Modifier
            .align(align)
            .padding(8.dp)
            .clip(shape)
            // focusSlot 让「按左出内容区」能把这格算作同排槽位，注册必须排在 clickable 之前。
            .focusSlot()
            .onFocusChanged { focused = it.isFocused }
            .then(if (focused) Modifier.border(2.dp, colors.primary, shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(cornerIconRes(item)),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = if (empty) colors.offText else colors.body,
            )
            Spacer(Modifier.size(6.dp))
            Text(
                text = cornerItemLabel(item),
                fontSize = st(14f),
                fontWeight = FontWeight.Bold,
                color = if (empty) colors.muted else colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 角位元素的图标：LOGO 借用画面卡那张「图片」图标，其余三个是本轮新增的 24dp 矢量。 */
private fun cornerIconRes(item: MediaCornerItem): Int = when (item) {
    MediaCornerItem.NONE -> R.drawable.ic_corner_none
    MediaCornerItem.INFO -> R.drawable.ic_corner_info
    MediaCornerItem.LOGO -> R.drawable.ic_image
    MediaCornerItem.BOX_3D -> R.drawable.ic_corner_box
    MediaCornerItem.CART -> R.drawable.ic_corner_cart
}

@Composable
private fun cornerItemLabel(item: MediaCornerItem): String = when (item) {
    MediaCornerItem.NONE -> stringResource(R.string.corner_item_none)
    MediaCornerItem.INFO -> stringResource(R.string.corner_item_info)
    MediaCornerItem.LOGO -> stringResource(R.string.corner_item_logo)
    MediaCornerItem.BOX_3D -> stringResource(R.string.corner_item_box3d)
    MediaCornerItem.CART -> stringResource(R.string.corner_item_cart)
}

@Composable
internal fun QuietTimesBlock(media: MediaScreensaverSettings, reload: () -> Unit) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        TimeCell(
            label = stringResource(R.string.media_quiet_start_label),
            minutes = media.quietStartMinutes,
            modifier = Modifier.weight(1f),
        ) { minutes ->
            MediaScreensaverSettingsStore.setQuietStartMinutes(context, minutes)
            reload()
        }
        TimeCell(
            label = stringResource(R.string.media_quiet_end_label),
            minutes = media.quietEndMinutes,
            modifier = Modifier.weight(1f),
        ) { minutes ->
            MediaScreensaverSettingsStore.setQuietEndMinutes(context, minutes)
            reload()
        }
    }
}

@Composable
private fun TimeCell(
    label: String,
    minutes: Int,
    modifier: Modifier = Modifier,
    onPick: (Int) -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .clickable {
                TimePickerDialog(
                    context,
                    { _, hour, minute -> onPick(hour * 60 + minute) },
                    minutes / 60,
                    minutes % 60,
                    true,
                ).show()
            }
            .padding(vertical = 8.dp, horizontal = 10.dp),
    ) {
        Text(label, fontSize = st(11f), color = LocalDongDongColors.current.muted)
        Text(
            "%02d:%02d".format(minutes / 60, minutes % 60),
            fontSize = st(15f),
            fontWeight = FontWeight.Bold,
            color = LocalDongDongColors.current.primary,
        )
    }
}

@Composable
internal fun ResetBlock(
    title: String,
    message: String,
    onReset: () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    // 1.9.8（工单③）：整宽卡里一行纯文字链在卡底显得没着落；改成居中的紧凑胶囊（32dp 高、
    // 带重置图标、主色描边），既比动作按钮轻，又明确是「这一页的恢复默认」。
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        RoundedActionButton(
            text = title,
            onClick = { confirm = true },
            iconRes = R.drawable.ic_restore,
            compact = true,
        )
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.reset_confirm_title)) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = {
                    onReset()
                    confirm = false
                }) { Text(stringResource(R.string.reset_confirm_action)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@Composable
internal fun BackupBlock(onExport: () -> Unit, onImport: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // 1.9.8（高级页重构）：两句文字链换成两颗圆角按钮，与「扫描媒体库」同一套按钮语言。
        RoundedActionButton(
            text = stringResource(R.string.backup_export),
            onClick = onExport,
            modifier = Modifier.weight(1f),
        )
        RoundedActionButton(
            text = stringResource(R.string.backup_import),
            onClick = onImport,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun InputBlock(context: Context, onOpenWizard: (Int) -> Unit) {
    // 1.9.8（高级页重构）：原来这里把 11 个按键角色逐行印成一张静态表，卡片一进页面就是一大段
    // 「A → 键名」的只读文本，看着像设置结果堆在左边。改成一个「重新检测手柄按键」的整行入口：
    // 想看按键对不对就点它，实际映射在检测面板里验证；右边只剩交换 A/B 与重跑引导两个动作。
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ActionRow(
            title = stringResource(R.string.input_retest_keys),
            emphasized = true,
            onClick = { onOpenWizard(4) },
        )
        ActionRow(
            title = stringResource(R.string.input_rerun_onboarding),
            onClick = { onOpenWizard(0) },
        )
    }
}

@Composable
internal fun DiagnosticsBlock(onExport: () -> Unit) {
    ActionRow(title = stringResource(R.string.diag_export), onClick = onExport)
}

@Composable
internal fun PlatformFilterBlock(
    media: MediaScreensaverSettings,
    reload: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalDongDongColors.current
    var open by remember { mutableStateOf(false) }
    val summary = if (media.platformFilter.isEmpty()) {
        stringResource(R.string.media_platform_all)
    } else {
        stringResource(R.string.compose_platform_count, media.platformFilter.size)
    }
    // 1.9.8（工单⑥「播放内容卡重排」）：原来是「标题 / 摘要 / 文字链按钮」三行堆叠，手机宽度下
    // 三行加起来比一个开关行还高，按钮又贴在最左边。改成一行导航行——左边标题+摘要，
    // 右边主色「选择轮播平台」，整行可点；窄屏时摘要自动换行，不会把右侧文字挤掉。
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { open = true }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.media_platform_label), fontSize = st(13f), color = colors.text)
            Text(
                summary,
                fontSize = st(12f),
                color = colors.muted,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text(
            text = stringResource(R.string.compose_choose_platforms),
            fontSize = st(13f),
            fontWeight = FontWeight.Bold,
            color = colors.primary,
            maxLines = 1,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
    if (open) {
        val settings = MediaScreensaverSettingsStore.load(context)
        val esde = remember { MediaLibrary.esdeSystems(settings.rootDirectory) }
        val tianma = remember { MediaLibrary.tianmaPlatforms() }
        val all = remember(settings.platformFilter) {
            buildSet {
                if ("lib:*" in settings.platformFilter) {
                    addAll(esde.map { "esde:$it" })
                }
                addAll(settings.platformFilter.filter { it.startsWith("esde:") || it.startsWith("tianma:") })
            }
        }
        var checked by remember(settings.platformFilter) { mutableStateOf(all) }
        // 1.9.8（轮播平台弹窗重构）：原来是一条单列列表，960×640 下右侧空掉大半张卡；列表一滚
        // 还会顶到顶部说明上。现在整张卡分三段——顶栏（标题 + 已选状态 + 全部/清空）、可滚动的
        // 3 列胶囊网格、底栏（取消/确定），滚动区自己裁切，永远压不到上下两条分隔线。
        val esdeRows = (esde.size + PILL_COLUMNS - 1) / PILL_COLUMNS
        val tianmaRows = (tianma.size + PILL_COLUMNS - 1) / PILL_COLUMNS
        val hasAny = esde.isNotEmpty() || tianma.isNotEmpty()
        // 手柄焦点出口：网格首行按上回顶栏「全部平台」，末行按下落到「确定」。
        // 反向出口（顶栏按下、底栏按上）不绑定首/末胶囊的 requester：网格是 Lazy 的，滚走后
        // 首/末项会离开组合，已离线的 requester 会让方向键求焦直接崩溃；交给几何搜索选当前可见项。
        val titleFocus = remember { FocusRequester() }
        val cancelFocus = remember { FocusRequester() }
        val confirmFocus = remember { FocusRequester() }
        // 网格还能往下滚时，最后一行会以「半截」露在分隔线上。给它压一层底色渐变，裁切边
        // 就变成「还有内容」的暗示，而不是被切掉一半的胶囊。滚到底后渐变自己淡出。
        val gridState = rememberLazyGridState()
        val canScrollMore by remember { derivedStateOf { gridState.canScrollForward } }
        val canScrollBack by remember { derivedStateOf { gridState.canScrollBackward } }
        val bottomFade by animateFloatAsState(
            targetValue = if (canScrollMore) 1f else 0f,
            animationSpec = tween(durationMillis = 160),
            label = "platformGridFade",
        )
        val topFade by animateFloatAsState(
            targetValue = if (canScrollBack) 1f else 0f,
            animationSpec = tween(durationMillis = 160),
            label = "platformGridTopFade",
        )
        Dialog(
            onDismissRequest = { open = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                // 卡片高度跟内容走：平台少的库不会撑出一整屏空白；超过屏幕 90% 才由网格内部滚动。
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .widthIn(max = 620.dp)
                        .heightIn(max = maxHeight * 0.9f),
                    shape = RoundedCornerShape(22.dp),
                    color = colors.surface,
                    tonalElevation = 0.dp,
                ) {
                    Column {
                        // 第一段：固定顶栏。不参与滚动，网格滚到哪都不会盖住标题。
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.media_platform_label),
                                    fontSize = st(17f),
                                    fontWeight = FontWeight.Bold,
                                    color = colors.text,
                                )
                                Text(
                                    // 已选状态：空筛选等于全部参与轮播，与卡片上的摘要口径一致。
                                    text = if (checked.isEmpty()) {
                                        stringResource(R.string.media_platform_all)
                                    } else {
                                        stringResource(R.string.compose_platform_count, checked.size)
                                    },
                                    fontSize = st(11f),
                                    color = colors.muted,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            if (hasAny) {
                                QuietTextButton(
                                    text = stringResource(R.string.media_platform_all),
                                    onClick = {
                                        checked = esde.map { "esde:$it" }.toSet() + tianma.map { "tianma:$it" }
                                    },
                                    // 顶栏按钮按下时不写死目标：Lazy 首项滚出组合后 requester 会失效，
                                    // 交给几何搜索找当前可见的最近胶囊。
                                    modifier = Modifier.focusRequester(titleFocus),
                                )
                                Spacer(Modifier.size(14.dp))
                                QuietTextButton(
                                    text = stringResource(R.string.media_row_clear),
                                    onClick = { checked = emptySet() },
                                )
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
                        if (!hasAny) {
                            // 没有 ES-DE / 天马G 目录时列表是空的：给明确空态，并隐藏「全部/清空」。
                            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                                Text(
                                    stringResource(R.string.media_platform_help),
                                    fontSize = st(11f),
                                    color = colors.muted,
                                )
                                Text(
                                    stringResource(R.string.media_platform_empty),
                                    fontSize = st(13f),
                                    color = colors.text,
                                    modifier = Modifier.padding(top = 12.dp),
                                )
                            }
                        } else {
                            // 第二段：独立滚动区。weight(fill = false) 让平台少时卡片缩到内容高度，
                            // 平台多时才吃满剩余高度；clipToBounds 保证列表项不会画到分隔线外面。
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(PILL_COLUMNS),
                                state = gridState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = false)
                                    .clipToBounds()
                                    .drawWithContent {
                                        drawContent()
                                        if (topFade > 0f) {
                                            val h = 18.dp.toPx()
                                            drawRect(
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(
                                                        colors.surface.copy(alpha = topFade),
                                                        Color.Transparent,
                                                    ),
                                                    startY = 0f,
                                                    endY = h,
                                                ),
                                            )
                                        }
                                        if (bottomFade > 0f) {
                                            val h = 26.dp.toPx()
                                            drawRect(
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(
                                                        Color.Transparent,
                                                        colors.surface.copy(alpha = bottomFade),
                                                    ),
                                                    startY = size.height - h,
                                                    endY = size.height,
                                                ),
                                            )
                                        }
                                    },
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Text(
                                        stringResource(R.string.media_platform_help),
                                        fontSize = st(11f),
                                        color = colors.muted,
                                    )
                                }
                                if (esde.isNotEmpty()) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        PlatformGroupHeader(
                                            label = stringResource(R.string.media_platform_group_esde),
                                            count = esde.size,
                                        )
                                    }
                                    itemsIndexed(esde) { index, system ->
                                        val token = "esde:$system"
                                        PlatformPill(
                                            label = MediaLibrary.platformLabel(context, system),
                                            checked = token in checked,
                                            onClick = {
                                                checked = if (token in checked) checked - token else checked + token
                                            },
                                            isFirstRow = index == 0,
                                            isLastRow = tianma.isEmpty() && index / PILL_COLUMNS == esdeRows - 1,
                                            focusUp = titleFocus,
                                            focusDown = confirmFocus,
                                        )
                                    }
                                }
                                if (tianma.isNotEmpty()) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        PlatformGroupHeader(
                                            label = stringResource(R.string.media_platform_group_tianma),
                                            count = tianma.size,
                                        )
                                    }
                                    itemsIndexed(tianma) { index, system ->
                                        val token = "tianma:$system"
                                        PlatformPill(
                                            label = MediaLibrary.platformLabel(context, system),
                                            checked = token in checked,
                                            onClick = {
                                                checked = if (token in checked) checked - token else checked + token
                                            },
                                            isFirstRow = esde.isEmpty() && index == 0,
                                            isLastRow = index / PILL_COLUMNS == tianmaRows - 1,
                                            focusUp = titleFocus,
                                            focusDown = confirmFocus,
                                        )
                                    }
                                }
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
                        // 第三段：固定底栏。
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = { open = false },
                                modifier = Modifier.focusRequester(cancelFocus),
                            ) {
                                Text(
                                    text = stringResource(android.R.string.cancel),
                                    fontSize = st(13f),
                                    color = colors.primary,
                                )
                            }
                            Spacer(Modifier.size(6.dp))
                            TextButton(
                                onClick = {
                                    val tokens = LinkedHashSet<String>()
                                    if (esde.isNotEmpty()) {
                                        val ticked = esde.filter { "esde:$it" in checked }
                                        if (ticked.size == esde.size) tokens.add("lib:*")
                                        else ticked.forEach { tokens.add("esde:$it") }
                                    }
                                    tianma.filter { "tianma:$it" in checked }
                                        .forEach { tokens.add("tianma:$it") }
                                    MediaScreensaverSettingsStore.setPlatformFilter(context, tokens)
                                    open = false
                                    reload()
                                },
                                modifier = Modifier.focusRequester(confirmFocus),
                            ) {
                                Text(
                                    text = stringResource(android.R.string.ok),
                                    fontSize = st(13f),
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primary,
                                )
                            }
                        }
                    }
                }

            }
        }
    }
}

/** 3 列网格的列数；行内「首行按上 / 末行按下」的判据也要用它。 */
private const val PILL_COLUMNS = 3

/** 通栏分组标题：ES-DE / 天马G 后面带上本组平台数，免得两组合并后看不出各有多少。 */
@Composable
private fun PlatformGroupHeader(label: String, count: Int) {
    val colors = LocalDongDongColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = st(12f), fontWeight = FontWeight.Bold, color = colors.text)
        Text(" · $count", fontSize = st(11f), color = colors.muted)
    }
}

/**
 * 网格里的平台胶囊：勾选态用主色底 + 主色描边，焦点态再叠 2dp 主色环。不叠 ripple
 * （indication = null），深色页面上按一下不会闪白。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlatformPill(
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    isFirstRow: Boolean,
    isLastRow: Boolean,
    focusUp: FocusRequester?,
    focusDown: FocusRequester?,
) {
    val colors = LocalDongDongColors.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val interaction = remember { MutableInteractionSource() }
    val scope = rememberCoroutineScope()
    val bringInto = remember { BringIntoViewRequester() }
    var pillWidth by remember { mutableStateOf(0) }
    var pillHeight by remember { mutableStateOf(0) }
    // 焦点落到只露出一半的行上时，网格默认只滚到「有一点交集」就停，胶囊会被分隔线切掉半颗。
    // 下面的 onFocusChanged 会主动把整颗胶囊请求进视野，可见区上下各留 2dp 防亚像素裁边——
    // 留多了会把上方的分组标题顶进裁切边，反而难看。
    val slack = with(LocalDensity.current) { 2.dp.roundToPx() }.toFloat()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .clip(shape)
            .bringIntoViewRequester(bringInto)
            .onSizeChanged { pillWidth = it.width; pillHeight = it.height }
            // 方向出口与焦点监听都必须排在 clickable（焦点 target）之前。
            .focusProperties {
                if (isFirstRow) focusUp?.let { up = it }
                if (isLastRow) focusDown?.let { down = it }
            }
            .onFocusChanged {
                focused = it.isFocused
                // 主动把整颗胶囊滚进视野（含上面那点 slack），避免只露半颗。
                if (it.isFocused) {
                    scope.launch {
                        bringInto.bringIntoView(
                            Rect(0f, -slack, pillWidth.toFloat(), pillHeight + slack),
                        )
                    }
                }
            }
            .background(
                if (checked) {
                    colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.14f)
                } else {
                    colors.chip
                },
            )
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = when {
                    focused -> colors.primary
                    checked -> colors.primary.copy(alpha = 0.55f)
                    else -> colors.border
                },
                shape = shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (checked) {
                Text("✓", fontSize = st(11f), fontWeight = FontWeight.Bold, color = colors.primary)
            }
            Text(
                text = label,
                fontSize = st(12f),
                fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal,
                color = if (checked) colors.primary else colors.text,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun BackupLargeConfirm(
    message: String,
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_large_title)) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onContinue) { Text(stringResource(R.string.backup_continue)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
internal fun RestoreConfirm(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_restore_confirm_title)) },
        text = { Text(stringResource(R.string.backup_restore_confirm_message)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.backup_restore_action)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
internal fun BehaviorResetBlock(reload: () -> Unit) {
    val context = LocalContext.current
    ResetBlock(
        title = stringResource(R.string.restore_default_behavior),
        message = stringResource(R.string.reset_confirm_message_behavior),
        onReset = {
            LockBehaviorSettings.reset(context)
            lightToastDone(R.string.restore_default_behavior)
            reload()
        },
    )
}
