package com.dongdong.unlock

/**
 * 2026-12-13（用户拍板）：色板不再"从前往后铺"，而是按格数等距取样。
 *
 * 原话：「预设的色卡颜色很多，如果从头铺开，就会有很多相近颜色，后面的颜色看不到，
 * 能不能加一个算法，根据铺的数量，隔着出颜色」，另有两条要求：
 * ① 选中色必须出现（否则用户看不到自己当前选的是哪个）；
 * ② 格数少时自动剔除色差过小的相邻色（等距取样本身就达到这个效果）。
 *
 * 背景色的机身色不走取样：[arrange] 里 [fixed] 给的几个固定常驻在前排，剩下的槽位才由
 * 补充色按色相等距补齐。用户 2026-12-13 定：机身色按色阶排、特别版排在海军蓝之后。
 *
 * 这里不用 `android.graphics.Color.colorToHSV`，自己算 RGB→HSV：单测跑在 JVM 上，
 * android.graphics 的方法在本地单测里只会抛 "Stub!"。
 */
internal object ColorSampling {

    /** 饱和度低于这个值当无彩色（白/灰/黑），它们没有有意义的色相。 */
    private const val ACHROMATIC_SATURATION = 0.08f

    /**
     * @param palette 全量预设
     * @param fixed 必须出现在结果里、且保持原顺序排在前面的色（背景色的机身色）
     * @param count 本次要摆几个预设（不包含尾部的"自定义"）
     * @param selected 当前选中的颜色，保证出现
     */
    fun arrange(
        palette: List<PaletteSwatch>,
        fixed: List<PaletteSwatch>,
        count: Int,
        selected: Int,
    ): List<PaletteSwatch> {
        if (count <= 0) return emptyList()
        val paletteColors = palette.mapTo(HashSet()) { it.color }
        val head = fixed.filter { it.color in paletteColors }.take(count)
        val slots = count - head.size
        if (slots <= 0) return head

        val fixedColors = head.mapTo(HashSet()) { it.color }
        val pool = sortByHue(palette.filter { it.color !in fixedColors })
        if (pool.size <= slots) return head + pool
        return head + pickEvenly(pool, slots, selected)
    }

    /**
     * 从已按色相排好的 [pool] 里等距取 [slots] 个：首尾各取一个、中间按步长取，
     * 格数少时也不会出现"前几个颜色挤在一起、后面的颜色看不到"。
     */
    private fun pickEvenly(pool: List<PaletteSwatch>, slots: Int, selected: Int): List<PaletteSwatch> {
        val picked = LinkedHashSet<Int>()
        if (slots == 1) {
            picked += pool.indexOfFirst { it.color == selected }.takeIf { it >= 0 } ?: (pool.size / 2)
        } else {
            for (i in 0 until slots) {
                val index = Math.round(i * (pool.size - 1).toFloat() / (slots - 1))
                picked += index.coerceIn(0, pool.size - 1)
            }
        }

        // 选中色不在取样点上时，替换掉离它最近的那个取样点：色相顺序不乱，用户也能看到自己选的色。
        val selectedIndex = pool.indexOfFirst { it.color == selected }
        if (selectedIndex >= 0 && selectedIndex !in picked) {
            val nearest = picked.minByOrNull { Math.abs(it - selectedIndex) }
            if (nearest != null) {
                picked -= nearest
                picked += selectedIndex
            }
        }

        // 理论上前面已经取满；万一因替换重复，补足到 slots 个，避免返回少一格。
        var cursor = 0
        while (picked.size < slots && cursor < pool.size) {
            picked += cursor
            cursor++
        }
        return picked.sorted().map { pool[it] }
    }

    /** 无彩色按亮度从亮到暗排在最前，其余按色相环升序。 */
    private fun sortByHue(swatches: List<PaletteSwatch>): List<PaletteSwatch> = swatches.sortedWith { a, b ->
        val hsvA = hsvOf(a.color)
        val hsvB = hsvOf(b.color)
        val achromaticA = hsvA.saturation < ACHROMATIC_SATURATION
        val achromaticB = hsvB.saturation < ACHROMATIC_SATURATION
        when {
            achromaticA && achromaticB -> hsvB.value.compareTo(hsvA.value)
            achromaticA -> -1
            achromaticB -> 1
            else -> hsvA.hue.compareTo(hsvB.hue)
        }
    }

    private data class Hsv(val hue: Float, val saturation: Float, val value: Float)

    private fun hsvOf(color: Int): Hsv {
        val r = ((color shr 16) and 0xFF) / 255f
        val g = ((color shr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        val hue = when {
            delta == 0f -> 0f
            max == r -> 60f * (((g - b) / delta) % 6f)
            max == g -> 60f * ((b - r) / delta + 2f)
            else -> 60f * ((r - g) / delta + 4f)
        }.let { if (it < 0f) it + 360f else it }
        val saturation = if (max == 0f) 0f else delta / max
        return Hsv(hue, saturation, max)
    }
}
