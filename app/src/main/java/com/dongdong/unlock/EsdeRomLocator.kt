package com.dongdong.unlock

import java.io.File
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/**
 * ES-DE 两处路径的定位：应用数据目录（gamelists/settings 所在）与 ROM 根目录。
 *
 * ES-DE 的 es_settings.xml 里 ROMDirectory 常是桌面版留下的 Windows 路径（G:\ 或 Z:\），
 * ES-DE 自己在 Android 上按默认根展开：内部存储 /storage/emulated/0/ROMs，没有时用外置
 * SD 卷 /storage/<卷ID>/Roms（477V 实测 /storage/8074-D693/Roms）。因此只采用本机真实
 * 存在的绝对路径；其余按默认根 → 外置卷顺序回退，并优先选包含目标 system 子目录的根。
 * system 子目录先精确匹配，再大小写不敏感（gba → GBA）。
 */
internal object EsdeRomLocator {
    const val DEFAULT_APP_DATA = "/storage/emulated/0/ES-DE"
    const val DEFAULT_ROM_ROOT = "/storage/emulated/0/ROMs"
    const val DEFAULT_STORAGE_ROOT = "/storage"
    private const val MAX_SETTINGS_BYTES = 2L * 1024L * 1024L
    private val NON_VOLUME_NAMES = setOf("emulated", "self", "sdcard0")

    /** 从媒体根推导 ES-DE 应用数据目录；推导结果不存在 gamelists/settings 时返回 null。 */
    fun appDataDir(
        esdeRoot: File,
        defaultAppData: File = File(DEFAULT_APP_DATA),
    ): File? {
        val candidates = ArrayList<File>(2)
        if (esdeRoot.name == "downloaded_media") {
            esdeRoot.parentFile?.let { candidates.add(it) }
        } else {
            candidates.add(esdeRoot)
        }
        candidates.add(defaultAppData)
        return candidates.firstOrNull { dir ->
            File(dir, "gamelists").isDirectory || File(dir, "settings").isDirectory
        }
    }

    /** 优先读取 es_settings.xml 的 ROMDirectory（仅本机真实存在的绝对目录）；否则回退默认根/外置卷。 */
    fun romRoot(
        appDataDir: File,
        defaultRomRoot: File = File(DEFAULT_ROM_ROOT),
        storageRoot: File = File(DEFAULT_STORAGE_ROOT),
        system: String? = null,
    ): File? {
        val settingsFile = File(File(appDataDir, "settings"), "es_settings.xml")
        val configured = parseRomDirectory(settingsFile)
        if (configured != null) {
            val dir = File(configured)
            if (dir.isAbsolute && dir.isDirectory) return dir
        }
        val candidates = ArrayList<File>()
        if (defaultRomRoot.isDirectory) candidates.add(defaultRomRoot)
        candidates.addAll(externalRomRoots(storageRoot))
        if (system != null) {
            candidates.firstOrNull { resolveSystemDir(it, system) != null }?.let { return it }
        }
        return candidates.firstOrNull()
    }

    /** 枚举 /storage 下已挂载外置卷里的 Roms/ROMs/roms 目录，跳过模拟存储与别名卷。 */
    private fun externalRomRoots(storageRoot: File): List<File> {
        val volumes = storageRoot.listFiles()
            ?.filter { it.isDirectory && it.name.lowercase() !in NON_VOLUME_NAMES }
            ?.sortedBy { it.name }
            ?: return emptyList()
        return volumes.flatMap { volume ->
            volume.listFiles()
                ?.filter { it.isDirectory && it.name.equals("roms", ignoreCase = true) }
                ?.sortedBy { it.name }
                ?: emptyList()
        }
    }

    fun parseRomDirectory(settingsFile: File): String? {
        if (!settingsFile.isFile || settingsFile.length() > MAX_SETTINGS_BYTES) return null
        return runCatching {
            val handler = RomDirectoryHandler()
            val factory = SAXParserFactory.newInstance().apply {
                isNamespaceAware = false
                isValidating = false
            }
            factory.newSAXParser().parse(settingsFile, handler)
            handler.value
        }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** `<romRoot>/<system>` 先精确匹配；找不到再在根下找同名（忽略大小写）的目录。 */
    fun resolveSystemDir(romRoot: File, system: String): File? {
        val exact = File(romRoot, system)
        if (exact.isDirectory) return exact
        return romRoot.listFiles()
            ?.filter { it.isDirectory && it.name.equals(system, ignoreCase = true) }
            ?.minByOrNull { it.name }
    }

    private class RomDirectoryHandler : DefaultHandler() {
        var value: String? = null

        override fun startElement(
            uri: String?,
            localName: String?,
            qName: String?,
            attributes: Attributes?,
        ) {
            if (value != null || qName == null || !qName.equals("string", ignoreCase = true)) return
            if (attributes?.getValue("name") != "ROMDirectory") return
            value = attributes.getValue("value")
        }
    }
}
