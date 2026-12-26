package com.dongdong.unlock

import java.text.Normalizer
import java.util.Locale

/**
 * 首版游戏启动的精确映射索引（ID-007 R2）：媒体条目 → ROM 绝对路径。
 *
 * 键是 (库, 平台, 归一化标题)。只做精确匹配：不折叠全角/半角、不删标点、不做相似度；
 * 同键歧义（多个不同 canonical 路径）在构建期就丢弃，不进入索引。
 */
internal data class ClipKey(
    val library: String,
    val system: String,
    val title: String,
)

internal data class LaunchPlan(
    val key: ClipKey,
    val romPath: String,
)

internal data class RomIndexStats(
    val esdeMapped: Int = 0,
    val esdeMissing: Int = 0,
    val esdeAmbiguous: Int = 0,
    val tianmaMapped: Int = 0,
    val tianmaMissing: Int = 0,
    val tianmaAmbiguous: Int = 0,
) {
    val esdeTotal: Int get() = esdeMapped + esdeMissing + esdeAmbiguous
    val tianmaTotal: Int get() = tianmaMapped + tianmaMissing + tianmaAmbiguous
    val plans: Int get() = esdeMapped + tianmaMapped
    val missing: Int get() = esdeMissing + tianmaMissing
    val ambiguous: Int get() = esdeAmbiguous + tianmaAmbiguous

    fun summary(): String =
        "esde=$esdeMapped/$esdeTotal tianma=$tianmaMapped/$tianmaTotal" +
            " missing=$missing ambiguous=$ambiguous plans=$plans"
}

internal class RomIndex(
    plans: Map<ClipKey, LaunchPlan>,
    val stats: RomIndexStats = RomIndexStats(),
) {
    private val plans: Map<ClipKey, LaunchPlan> = HashMap(plans)

    val size: Int get() = plans.size

    fun launchPlanFor(clip: MediaClip): LaunchPlan? =
        launchPlanFor(clip.library, clip.system, clip.title)

    fun launchPlanFor(library: String, system: String, title: String): LaunchPlan? =
        plans[ClipKey(library, system, normalizeTitle(title))]

    fun allPlans(): Collection<LaunchPlan> = plans.values

    companion object {
        val EMPTY = RomIndex(emptyMap())

        /** trim → Unicode NFC → lowercase(Locale.ROOT)；仅此三项，不做任何模糊归一化。 */
        fun normalizeTitle(raw: String): String =
            Normalizer.normalize(raw.trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)

        /** 只剥掉最后一个 `.` 之后的后缀；无扩展名（或点开头的隐藏名）保持不变。 */
        fun stripExtension(name: String): String {
            val base = name.substringAfterLast('/')
            val dot = base.lastIndexOf('.')
            return if (dot <= 0) base else base.substring(0, dot)
        }

        fun titleKeyOfFile(name: String): String = normalizeTitle(stripExtension(name))
    }
}
