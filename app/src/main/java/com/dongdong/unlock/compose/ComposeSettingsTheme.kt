package com.dongdong.unlock.compose

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal data class DongDongColors(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val rail: Color,
    val primary: Color,
    val primarySoft: Color,
    val text: Color,
    val body: Color,
    val muted: Color,
    val border: Color,
    val track: Color,
    val chip: Color,
    val chipLabel: Color,
    val offText: Color,
    val warnSurface: Color,
    val statusOnText: Color,
    val statusOnBg: Color,
    val statusOffText: Color,
    val groove: Color,
    val badgeBg: Color,
    val valueChip: Color,
    val valueChipText: Color,
    val segmentedSelected: Color,
    val segmentedSelectedText: Color,
    val cardElevation: Dp,
)

private fun String.composeColor(): Color = Color(android.graphics.Color.parseColor(this))

internal val LocalDongDongColors = staticCompositionLocalOf<DongDongColors> {
    error("DongDongTheme is missing")
}

@Composable
internal fun DongDongTheme(dark: Boolean, content: @Composable () -> Unit) {
    val palette = remember(dark) {
        DongDongColors(
            isDark = dark,
            canvas = if (dark) Color(0xFF0D1117) else Color(0xFFF3F6FA),
            surface = if (dark) Color(0xFF161C24) else Color(0xFFFFFFFF),
            rail = if (dark) Color(0xFF121820) else Color(0xFFEAF0F6),
            primary = if (dark) Color(0xFF8AB4F8) else Color(0xFF1D4ED8),
            primarySoft = if (dark) Color(0xFF1B2D44) else Color(0xFFDBEAFE),
            text = if (dark) Color(0xFFFFFFFF) else Color(0xFF1E293B),
            body = if (dark) Color(0xFF94A3B8) else Color(0xFF64748B),
            muted = if (dark) Color(0xFF94A3B8) else Color(0xFF64748B),
            border = if (dark) Color(0xFF233345) else Color(0xFFE2E8F0),
            track = if (dark) Color(0xFF233345) else Color(0xFFE2E8F0),
            chip = if (dark) Color(0xFF0E131A) else Color(0xFFF1F5F9),
            chipLabel = if (dark) Color(0xFF8AB4F8) else Color(0xFF1D4ED8),
            offText = if (dark) Color(0xFF64748B) else Color(0xFF94A3B8),
            warnSurface = if (dark) Color(0xFF3A2418) else Color(0xFFFFF1E8),
            statusOnText = if (dark) Color(0xFF4ADE80) else Color(0xFF15803D),
            statusOnBg = if (dark) Color(0xFF132E27) else Color(0xFFDCFCE7),
            statusOffText = if (dark) Color(0xFFFCA5A5) else Color(0xFFB91C1C),
            groove = if (dark) Color(0xFF0E131A) else Color(0xFFF1F5F9),
            badgeBg = if (dark) Color(0xFF1B2D44) else Color(0xFFDBEAFE),
            valueChip = if (dark) Color(0xFF1F2937) else Color(0xFFEFF6FF),
            valueChipText = if (dark) Color(0xFF8AB4F8) else Color(0xFF1D4ED8),
            segmentedSelected = if (dark) Color(0xFF233854) else Color(0xFFDBEAFE),
            segmentedSelectedText = if (dark) Color(0xFF8AB4F8) else Color(0xFF1D4ED8),
            cardElevation = if (dark) 0.dp else 1.dp,
        )
    }
    val scheme = remember(palette, dark) {
        if (dark) {
            darkColorScheme(
                primary = palette.primary,
                onPrimary = Color.White,
                background = palette.canvas,
                onBackground = palette.text,
                surface = palette.surface,
                onSurface = palette.text,
                surfaceVariant = palette.chip,
                onSurfaceVariant = palette.body,
                outline = palette.border,
            )
        } else {
            lightColorScheme(
                primary = palette.primary,
                onPrimary = Color.White,
                background = palette.canvas,
                onBackground = palette.text,
                surface = palette.surface,
                onSurface = palette.text,
                surfaceVariant = palette.chip,
                onSurfaceVariant = palette.body,
                outline = palette.border,
            )
        }
    }
    CompositionLocalProvider(LocalDongDongColors provides palette) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
