package com.dongdong.unlock.compose

import com.dongdong.unlock.UiSpec

/**
 * One source of truth for the responsive shape of the Compose settings page.
 *
 * The legacy settings screen computed this inline in
 * `MainActivity.currentLayoutSpec()`; keeping the Compose copy pure makes the
 * 600/1100/232 decisions testable without an Activity or a device.
 */
data class ComposeLayoutSpec(
    val mobile: Boolean,
    val railDp: Int,
    val columns: Int,
    val sidePreview: Boolean,
    val cardWidthDp: Int,
    val spacingDp: Int,
)

/**
 * @param screenWidthDp the usable screen width reported by the platform
 * @param insetDp left + right window insets (cutout / system bars), in dp
 */
fun computeLayoutSpec(screenWidthDp: Int, insetDp: Int = 0): ComposeLayoutSpec {
    // 10 dp content padding on each side is part of the fixed cost.
    val availW = (screenWidthDp - insetDp - 20).coerceAtLeast(320)
    val mobile = availW < 600
    val railDp = if (mobile) 0 else UiSpec.RAIL_WIDTH
    val sidePreview = availW >= SIDE_PREVIEW_MIN_WIDTH_DP
    val previewDp = if (sidePreview) PREVIEW_COLUMN_WIDTH_DP + 10 else 0
    val cardW = (availW - railDp - previewDp).coerceAtLeast(UiSpec.MIN_CARD_WIDTH)
    val spacingDp = when {
        cardW > 840 -> 12
        cardW > 600 -> 8
        else -> 6
    }
    val columns = ((cardW + spacingDp) / (UiSpec.MIN_CARD_WIDTH + spacingDp)).coerceIn(1, 3)
    return ComposeLayoutSpec(
        mobile = mobile,
        railDp = railDp,
        columns = columns,
        sidePreview = sidePreview,
        cardWidthDp = cardW,
        spacingDp = spacingDp,
    )
}

/** Kept next to the pure function so the Compose and legacy thresholds cannot drift. */
internal const val SIDE_PREVIEW_MIN_WIDTH_DP = 1100
internal const val PREVIEW_COLUMN_WIDTH_DP = 252
