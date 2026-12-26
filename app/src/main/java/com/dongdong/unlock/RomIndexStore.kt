package com.dongdong.unlock

import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * `filesDir/rom_index.tsv`：游戏启动映射索引的磁盘缓存，与媒体快照（MediaClipStore）分开存。
 *
 * header 带版本和 rootKey（esdeRoot|esdeRomRoot|tianmaRoot|appDataDir）；任一不匹配就整份
 * 丢弃重建，不做迁移。保存时先写 temp 再 rename，避免读到半截文件。
 */
internal object RomIndexStore {
    const val FILE_NAME = "rom_index.tsv"
    private const val HEADER_NAME = "rom-index"
    private const val HEADER_VERSION = "1"
    private const val MAX_ROWS = 50_000

    fun file(filesDir: File): File = File(filesDir, FILE_NAME)

    fun encode(rootKey: String, index: RomIndex): String {
        val builder = StringBuilder(HEADER_NAME)
        builder.append('\t').append(HEADER_VERSION)
        builder.append('\t').append(encodeField(rootKey)).append('\n')
        index.allPlans()
            .sortedWith(compareBy({ it.key.library }, { it.key.system }, { it.key.title }))
            .forEach { plan ->
                builder.append(
                    listOf(
                        plan.key.library,
                        plan.key.system,
                        plan.key.title,
                        plan.romPath,
                    ).joinToString("\t") { encodeField(it) },
                )
                builder.append('\n')
            }
        return builder.toString()
    }

    /** header 版本或 rootKey 不符、行格式损坏时返回 null（调用方重扫重建）。 */
    fun decode(text: String, rootKey: String): RomIndex? {
        val lines = text.split('\n')
        if (lines.isEmpty() || lines.size > MAX_ROWS + 1) return null
        val header = lines[0].split('\t')
        if (header.size != 3) return null
        if (header[0] != HEADER_NAME || header[1] != HEADER_VERSION) return null
        if (decodeField(header[2]) != rootKey) return null
        val plans = LinkedHashMap<ClipKey, LaunchPlan>()
        lines.forEachIndexed { index, line ->
            if (index == 0 || line.isEmpty()) return@forEachIndexed
            val fields = line.split('\t').map(::decodeField)
            if (fields.size != 4) return null
            val (library, system, title, romPath) = fields
            if (library.isEmpty() || system.isEmpty() || title.isEmpty() || romPath.isEmpty()) {
                return null
            }
            val key = ClipKey(library, system, title)
            plans.putIfAbsent(key, LaunchPlan(key, romPath))
        }
        return RomIndex(plans)
    }

    fun persist(filesDir: File, rootKey: String, index: RomIndex): Boolean {
        val target = file(filesDir)
        return runCatching {
            val temp = File(target.parentFile, target.name + ".tmp")
            temp.writeText(encode(rootKey, index))
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            true
        }.getOrDefault(false)
    }

    private fun encodeField(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun decodeField(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (_: IllegalArgumentException) {
        value
    }
}
