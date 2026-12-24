package com.dongdong.unlock

/**
 * 1.7.2 (053): the swatches carry the name the user picked them by. The KONKR Pocket ADVANCE
 * body colours keep the names from the original design; the fourteen light colours above them
 * were named here so the picker never shows a bare colour code.
 */
internal data class PaletteSwatch(val color: Int, val nameRes: Int = 0)

internal object ColorPalette {
    /** 1.9.6 (ID-116 T9): 14 colours, two rows of seven. The seven near-duplicates are gone. */
    val BACKGROUND = listOf(
        PaletteSwatch(0xFF1B2A4A.toInt(), R.string.color_name_navy),
        PaletteSwatch(0xFFF26B4B.toInt(), R.string.color_name_coral),
        PaletteSwatch(0xFF8A8A85.toInt(), R.string.color_name_heritage_grey),
        PaletteSwatch(0xFFF7C0AE.toInt(), R.string.color_name_peach),
        PaletteSwatch(0xFF141416.toInt(), R.string.color_name_onyx_ice),
        PaletteSwatch(0xFFEFA7BE.toInt(), R.string.color_name_ice_pink),
        PaletteSwatch(0xFF2B1016.toInt(), R.string.color_name_special_edition),
        PaletteSwatch(0xFFA8E6CF.toInt(), R.string.color_name_mint),
        PaletteSwatch(0xFFA8D8F0.toInt(), R.string.color_name_sky),
        PaletteSwatch(0xFFF5D76E.toInt(), R.string.color_name_amber),
        PaletteSwatch(0xFFC3B1E1.toInt(), R.string.color_name_twilight),
        PaletteSwatch(0xFFFBF3E4.toInt(), R.string.color_name_cream),
        PaletteSwatch(0xFFD6F5A3.toInt(), R.string.color_name_lime),
        PaletteSwatch(0xFFD96C6C.toInt(), R.string.color_name_cherry),
    )

    /**
     * 2026-12-13（用户拍板）：背景色板前排固定摆这 7 个机身色，不参与等距取样，
     * 其余补充色只补后面的槽位。顺序按色阶由暗到亮，特别版排在海军蓝之后。
     */
    val BACKGROUND_HOST = listOf(
        PaletteSwatch(0xFF141416.toInt(), R.string.color_name_onyx_ice),
        PaletteSwatch(0xFF1B2A4A.toInt(), R.string.color_name_navy),
        PaletteSwatch(0xFF2B1016.toInt(), R.string.color_name_special_edition),
        PaletteSwatch(0xFF8A8A85.toInt(), R.string.color_name_heritage_grey),
        PaletteSwatch(0xFFF26B4B.toInt(), R.string.color_name_coral),
        PaletteSwatch(0xFFEFA7BE.toInt(), R.string.color_name_ice_pink),
        PaletteSwatch(0xFFF7C0AE.toInt(), R.string.color_name_peach),
    )

    /**
     * 1.9.6 (ID-116 T9): colours dropped from the palette stay readable in saved settings. Each
     * one maps to the closest surviving swatch so an old background never turns into a colour the
     * picker cannot show.
     */
    private val LEGACY_BACKGROUND = mapOf(
        0xFFF7C6D9.toInt() to 0xFFEFA7BE.toInt(), // sakura → ice pink
        0xFFC9D6E8.toInt() to 0xFFA8D8F0.toInt(), // mist blue → sky
        0xFFFFC9A8.toInt() to 0xFFF7C0AE.toInt(), // peach orange → peach
        0xFFE8B4A0.toInt() to 0xFFEFA7BE.toInt(), // rose gold → ice pink
        0xFF2A2A2A.toInt() to 0xFF141416.toInt(), // graphite → onyx ice
        0xFFF3EAD8.toInt() to 0xFFFBF3E4.toInt(), // ivory → cream
        0xFFB7D3A8.toInt() to 0xFFA8E6CF.toInt(), // matcha → mint
    )

    /** Returns the stored colour, remapped only when it belongs to the retired seven. */
    fun migrateBackground(color: Int): Int = LEGACY_BACKGROUND[color] ?: color

    /**
     * 1.9.8（用户拍板）：背景卡要写出「当前背景：冰透黑」这样的可读名字。
     * 命中色板就返回色名资源，自定义取色查不到时返回 0，由调用方退回 #RRGGBB。
     */
    fun backgroundNameRes(color: Int): Int {
        val resolved = migrateBackground(color)
        return BACKGROUND.firstOrNull { it.color == resolved }?.nameRes ?: 0
    }

    /** Light foregrounds for the center icon and the text/status block; named in 1.7.5. */
    val FOREGROUND = listOf(
        0xFFFFFFFF.toInt(),
        0xFFF5F0E6.toInt(),
        0xFFE8E8E8.toInt(),
        0xFFC9D6E8.toInt(),
        0xFFA8C8F0.toInt(),
        0xFF8FB8FF.toInt(),
        0xFF7FE0C0.toInt(),
        0xFFA8E0B8.toInt(),
        0xFFF0D9A8.toInt(),
        0xFFFFC978.toInt(),
        0xFFFF9E7A.toInt(),
        0xFFF0B8C8.toInt(),
        0xFFE0A8F0.toInt(),
        0xFFB9A8F0.toInt(),
        0xFF7FE0E0.toInt(),
        0xFFFFD700.toInt(),
        0xFFB8B8B8.toInt(),
        0xFF808080.toInt(),
    ).map { PaletteSwatch(it) }
}
