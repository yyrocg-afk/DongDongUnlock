package com.dongdong.unlock.compose

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import kotlin.math.max
import kotlin.math.min

/**
 * 1.9.8（方向键细修）：设置页里「按左」原来交给 `FocusManager.moveFocus(Left)`，它先找同排
 * 左邻，找不到就退回二维半平面搜索——于是「媒体库」行右端的「更改」按左会跳到上一张卡片的
 * 图片上，图片再按左又跳到下面卡片的「选择轮播平台」，甚至把列表滚一下。
 *
 * 这里登记每个可聚焦控件的布局坐标，按左时按需求根矩形并算一次「同排左邻」：
 * - 只有竖直方向重叠够多的才算同一排（同排左邻照旧走，比如「清空」→「更改」）；
 * - 同排没有左邻就判定为「该出内容区了」，直接交给当前 Tab，做二维回退。
 *
 * 只登记设置页内容区的控件；左侧导航栏 / 底部栏自己另用 FocusRequester，不进来，
 * 否则它们会被当成内容区的左邻。
 */
internal class FocusSlotRegistry {

    private val coordinates = LinkedHashMap<FocusRequester, LayoutCoordinates>()
    private val cachedRects = LinkedHashMap<FocusRequester, Rect>()
    private var geometryVersion = 0L
    private var cachedVersion = -1L

    /** 当前持有焦点的槽位；由各控件 onFocusChanged 维护。 */
    internal var focused: FocusRequester? = null
        private set

    /** 每次布局只更新引用；真正的 boundsInRoot 矩阵换算推迟到方向键查询。 */
    internal fun onPlaced(requester: FocusRequester, layoutCoordinates: LayoutCoordinates) {
        coordinates[requester] = layoutCoordinates
        geometryVersion++
    }

    internal fun onFocusChange(requester: FocusRequester, isFocused: Boolean) {
        if (isFocused) {
            focused = requester
        } else if (focused === requester) {
            focused = null
        }
    }

    internal fun onDetached(requester: FocusRequester) {
        coordinates.remove(requester)
        cachedRects.remove(requester)
        geometryVersion++
        if (focused === requester) focused = null
    }

    /** 换页/换卡片时把旧坐标和缓存清掉，避免拿着已经离开组合的 FocusRequester 去 requestFocus。 */
    internal fun clear() {
        coordinates.clear()
        cachedRects.clear()
        geometryVersion++
        focused = null
    }

    /**
     * 找当前焦点左边、且竖直方向算「同一排」的最近的槽位。
     * 同一排的判定：两个矩形竖直投影的重叠高度 ≥ 两者较矮那个的一半。
     *
     * 用中心点比较左右，而不是右边缘比较：分段控件（图片 / 视频）两半的矩形会互相叠几个
     * 像素，按「右边缘要完全在左边」判会把同排的左邻居直接漏掉，于是按左误出界。
     */
    internal fun findLeftNeighbor(tolerancePx: Float): FocusRequester? {
        val current = focused ?: return null
        refreshRectCache()
        val currentRect = cachedRects[current] ?: return null
        val currentCenterX = currentRect.center.x
        var best: FocusRequester? = null
        var bestGap = Float.MAX_VALUE
        for ((requester, rect) in cachedRects) {
            if (requester === current) continue
            val centerX = rect.center.x
            if (centerX >= currentCenterX - tolerancePx) continue
            val overlap = min(currentRect.bottom, rect.bottom) - max(currentRect.top, rect.top)
            val shorter = min(currentRect.height, rect.height)
            if (shorter <= 0f || overlap < shorter * 0.5f) continue
            val gap = currentCenterX - centerX
            if (gap < bestGap) {
                bestGap = gap
                best = requester
            }
        }
        return best
    }

    /**
     * 滚动会连续触发布局，但只有按左键才需要矩形。版本号在每次登记/移除时递增，
     * 因此按住方向键连发时复用同一轮布局的缓存，几何一变下次查询必定重算。
     */
    private fun refreshRectCache() {
        if (cachedVersion == geometryVersion) return
        cachedRects.clear()
        for ((requester, layoutCoordinates) in coordinates) {
            if (layoutCoordinates.isAttached) {
                cachedRects[requester] = layoutCoordinates.boundsInRoot()
            }
        }
        cachedVersion = geometryVersion
    }
}

/** 内容区由设置页外壳提供；对话弹窗、引导页等没有这个 local，登记器退化成空实现。 */
internal val LocalFocusSlotRegistry = compositionLocalOf<FocusSlotRegistry?> { null }

/**
 * 「按左出内容区」的出口。桌面是左侧导航栏、竖屏是底部标签栏，由外壳分别提供，
 * 所以同一个控件在两套布局里都能把焦点交回「当前 Tab」。
 * 返回 false 表示没有可用出口（此时调用方自行决定是否放弃这次按键）。
 */
internal val LocalNavigateOutLeft = compositionLocalOf<(() -> Boolean)?> { null }

/**
 * 把控件登记进 [FocusSlotRegistry]：挂一个独立的 FocusRequester（必须排在 clickable /
 * focusable 之前），布局时只保存 LayoutCoordinates 引用，并记录自己是不是当前焦点。
 *
 * `onGloballyPositioned` 在列表滚动时每次布局都会回调，所以这里绝不能在回调里做
 * `boundsInRoot()`：那会为每个色块/开关/滑块反算图层矩阵。引用更新是常数开销，
 * 根矩形只在按左键查同排邻居时批量计算并缓存；焦点由 onFocusChanged 另外维护。
 */
internal fun Modifier.focusSlot(): Modifier = composed {
    val registry = LocalFocusSlotRegistry.current ?: return@composed this
    val requester = remember { FocusRequester() }
    DisposableEffect(requester) {
        onDispose { registry.onDetached(requester) }
    }
    this
        .focusRequester(requester)
        .onGloballyPositioned { registry.onPlaced(requester, it) }
        .onFocusChanged { registry.onFocusChange(requester, it.isFocused) }
}

/**
 * 内容区按下方向键时的统一出口：同排左邻优先，没有就出界。
 * 用 `runCatching` 包 requestFocus：槽位可能刚好在本帧被回收，失败就当没这个人，
 * 不能让一次按键把设置页抛崩。
 */
internal fun FocusSlotRegistry.moveLeftOrExit(tolerancePx: Float, exit: () -> Boolean): Boolean {
    val neighbor = findLeftNeighbor(tolerancePx)
    if (neighbor != null && runCatching { neighbor.requestFocus() }.isSuccess) return true
    return exit()
}
