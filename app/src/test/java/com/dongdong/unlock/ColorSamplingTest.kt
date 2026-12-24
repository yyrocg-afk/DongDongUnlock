package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorSamplingTest {

    private fun swatches(vararg colors: Int): List<PaletteSwatch> =
        colors.map { PaletteSwatch(it) }

    @Test
    fun `takes evenly spread colours instead of the first few`() {
        val palette = swatches(
            0xFFFFFFFF.toInt(), 0xFFF5F0E6.toInt(), 0xFFE8E8E8.toInt(), 0xFFC9D6E8.toInt(),
            0xFFA8C8F0.toInt(), 0xFF8FB8FF.toInt(), 0xFF2B6BFF.toInt(), 0xFF7FE0C0.toInt(),
            0xFF3FBF7F.toInt(), 0xFFA8E0B8.toInt(), 0xFFF0D9A8.toInt(), 0xFFFFC978.toInt(),
            0xFFFF9E7A.toInt(), 0xFFFF5A5A.toInt(), 0xFFF0B8C8.toInt(), 0xFFE0A8F0.toInt(),
            0xFF9B7FE0.toInt(), 0xFFFFD700.toInt(),
        )

        val picked = ColorSampling.arrange(palette, emptyList(), 5, selected = 0)

        assertEquals(5, picked.size)
        assertEquals(5, picked.map { it.color }.distinct().size)
        // 首尾都取到：第一个是无彩色里最亮的白，最后一个落在色相环的暖粉段；
        // 中间也要跨到蓝色——而不是把前 5 个（白、米、灰、浅蓝、蓝）原样铺出来。
        assertEquals(0xFFFFFFFF.toInt(), picked.first().color)
        assertTrue(picked.any { it.color == 0xFF8FB8FF.toInt() })
        assertTrue(picked.count { it.color in palette.map { p -> p.color }.take(5) } <= 2)
    }

    @Test
    fun `keeps the selected colour even when it is not on a sample point`() {
        val palette = swatches(
            0xFF000000.toInt(), 0xFF101010.toInt(), 0xFF202020.toInt(), 0xFF303030.toInt(),
            0xFF404040.toInt(), 0xFF505050.toInt(), 0xFF606060.toInt(), 0xFF707070.toInt(),
            0xFF808080.toInt(), 0xFF909090.toInt(), 0xFFA0A0A0.toInt(), 0xFFB0B0B0.toInt(),
        )

        // 全灰（都算无彩色）时按亮度排序，选一个正常取样点之外的色。
        val picked = ColorSampling.arrange(palette, emptyList(), 4, selected = 0xFF404040.toInt())

        assertEquals(4, picked.size)
        assertTrue(picked.any { it.color == 0xFF404040.toInt() })
    }

    @Test
    fun `fixed swatches stay in front in the given order`() {
        val palette = swatches(
            0xFF141416.toInt(), 0xFF1B2A4A.toInt(), 0xFF2B1016.toInt(), 0xFF8A8A85.toInt(),
            0xFFF26B4B.toInt(), 0xFFEFA7BE.toInt(), 0xFFF7C0AE.toInt(), 0xFFA8E6CF.toInt(),
            0xFFA8D8F0.toInt(), 0xFFF5D76E.toInt(), 0xFFC3B1E1.toInt(), 0xFFFBF3E4.toInt(),
            0xFFD6F5A3.toInt(), 0xFFD96C6C.toInt(),
        )
        val host = palette.take(7)

        val picked = ColorSampling.arrange(palette, host, 11, selected = 0xFFD6F5A3.toInt())

        assertEquals(11, picked.size)
        assertEquals(host.map { it.color }, picked.take(7).map { it.color })
        // 选中的补充色也要露出来。
        assertTrue(picked.any { it.color == 0xFFD6F5A3.toInt() })
    }

    @Test
    fun `returns everything when the grid is wide enough`() {
        val palette = swatches(
            0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFFFF.toInt(),
            0xFF808080.toInt(),
        )

        val picked = ColorSampling.arrange(palette, emptyList(), 11, selected = 0)

        assertEquals(palette.size, picked.size)
        // 无彩色排在最前，其余按色相（红 0° → 绿 120° → 蓝 240°）。
        assertEquals(listOf(
            0xFFFFFFFF.toInt(), 0xFF808080.toInt(),
            0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(),
        ), picked.map { it.color })
    }

    @Test
    fun `never returns duplicates`() {
        val palette = swatches(
            0xFF101010.toInt(), 0xFF202020.toInt(), 0xFF303030.toInt(),
            0xFF404040.toInt(), 0xFF505050.toInt(), 0xFF606060.toInt(),
        )

        val picked = ColorSampling.arrange(palette, emptyList(), 4, selected = 0xFF303030.toInt())

        assertEquals(picked.size, picked.map { it.color }.distinct().size)
    }
}
