package com.dongdong.unlock

import java.io.File
import java.util.Locale

/**
 * 从 ES-DE gamelist 与天马G metadata 构建精确启动索引（首版只含 GBA）。
 *
 * 纯逻辑：只接收目录/文件，不依赖 Android API，便于 JVM 单测。所有 ROM 路径都做 canonical
 * containment 校验（必须在对应 system 目录之内），目录、不可读文件、`..` 越界与带 scheme 的
 * 路径一律拒绝；同键多个不同 canonical 路径判歧义，不进入索引。
 */
internal object RomIndexBuilder {
    const val ESDE_SYSTEM = "gba"
    const val TIANMA_SYSTEM = "GBA"
    private const val PEGASUS_FILE = "metadata.pegasus.txt"

    // 至少两位的 scheme（content:/file:/http: 等）；单字母后跟冒号留给 Windows 盘符绝对路径，
    // 仅 JVM 单测会用到，Android 上 File.isAbsolute 为 false，仍按相对路径做 containment 校验。
    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]+:")

    data class Roots(
        val esdeRoot: File,
        val tianmaRoot: File,
        val appDataDir: File?,
        val romRoot: File?,
    ) {
        /** esdeRoot|esdeRomRoot|tianmaRoot|appDataDir —— 任一变化都让 rom_index.tsv 失效。 */
        val key: String
            get() = listOf(
                esdeRoot.absolutePath,
                romRoot?.absolutePath.orEmpty(),
                tianmaRoot.absolutePath,
                appDataDir?.absolutePath.orEmpty(),
            ).joinToString("|")
    }

    data class Result(val roots: Roots, val index: RomIndex)

    fun resolveRoots(
        esdeRoot: File,
        tianmaRoot: File,
        defaultAppData: File = File(EsdeRomLocator.DEFAULT_APP_DATA),
        defaultRomRoot: File = File(EsdeRomLocator.DEFAULT_ROM_ROOT),
        storageRoot: File = File(EsdeRomLocator.DEFAULT_STORAGE_ROOT),
    ): Roots {
        val appDataDir = EsdeRomLocator.appDataDir(esdeRoot, defaultAppData)
        val romRoot = appDataDir?.let {
            EsdeRomLocator.romRoot(it, defaultRomRoot, storageRoot, ESDE_SYSTEM)
        }
        return Roots(esdeRoot, tianmaRoot, appDataDir, romRoot)
    }

    fun buildAndResolve(
        esdeRoot: File,
        tianmaRoot: File,
        hasStorageAccess: Boolean = true,
        defaultAppData: File = File(EsdeRomLocator.DEFAULT_APP_DATA),
        defaultRomRoot: File = File(EsdeRomLocator.DEFAULT_ROM_ROOT),
        storageRoot: File = File(EsdeRomLocator.DEFAULT_STORAGE_ROOT),
    ): Result {
        val roots = resolveRoots(esdeRoot, tianmaRoot, defaultAppData, defaultRomRoot, storageRoot)
        return Result(roots, build(roots, hasStorageAccess))
    }

    fun build(roots: Roots, hasStorageAccess: Boolean = true): RomIndex {
        if (!hasStorageAccess) return RomIndex.EMPTY
        val plans = HashMap<ClipKey, LaunchPlan>()
        val esde = buildEsde(roots, plans)
        val tianma = buildTianma(roots.tianmaRoot, plans)
        val stats = RomIndexStats(
            esdeMapped = esde.mapped,
            esdeMissing = esde.missing,
            esdeAmbiguous = esde.ambiguous,
            tianmaMapped = tianma.mapped,
            tianmaMissing = tianma.missing,
            tianmaAmbiguous = tianma.ambiguous,
        )
        return RomIndex(plans, stats)
    }

    private class Counts {
        var mapped = 0
        var missing = 0
        var ambiguous = 0
    }

    private fun buildEsde(roots: Roots, plans: MutableMap<ClipKey, LaunchPlan>): Counts {
        val counts = Counts()
        val appDataDir = roots.appDataDir ?: return counts
        val romRoot = roots.romRoot ?: return counts
        val systemDir = EsdeRomLocator.resolveSystemDir(romRoot, ESDE_SYSTEM) ?: return counts
        val gamelist = File(File(File(appDataDir, "gamelists"), ESDE_SYSTEM), "gamelist.xml")
        val entries = EsdeGamelist.entries(gamelist)
        if (entries.isEmpty()) return counts

        val existingByKey = LinkedHashMap<String, MutableList<File>>()
        entries.forEach { entry ->
            val raw = entry.path.trim()
            if (!isSafePath(raw)) return@forEach
            val key = RomIndex.titleKeyOfFile(raw)
            if (key.isEmpty()) return@forEach
            val canonical = resolveContained(systemDir, raw) ?: return@forEach
            val list = existingByKey.getOrPut(key) { ArrayList() }
            if (canonical.isFile && canonical.canRead()) list.add(canonical)
        }
        existingByKey.forEach { (key, files) ->
            val distinct = files.distinctBy { it.path }
            when {
                distinct.size == 1 -> {
                    val clipKey = ClipKey(MediaLibrary.LIBRARY_ESDE, ESDE_SYSTEM, key)
                    plans[clipKey] = LaunchPlan(clipKey, distinct[0].absolutePath)
                    counts.mapped++
                }
                distinct.isEmpty() -> counts.missing++
                else -> counts.ambiguous++
            }
        }
        return counts
    }

    private fun buildTianma(tianmaRoot: File, plans: MutableMap<ClipKey, LaunchPlan>): Counts {
        val counts = Counts()
        val platform = File(tianmaRoot, TIANMA_SYSTEM)
        if (!platform.isDirectory) return counts

        val metadataFiles = ArrayList<File>()
        val flatMeta = File(platform, PEGASUS_FILE)
        if (flatMeta.isFile) metadataFiles.add(flatMeta)
        platform.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            ?.forEach { child ->
                val nested = File(child, PEGASUS_FILE)
                if (nested.isFile) metadataFiles.add(nested)
            }
        if (metadataFiles.isEmpty()) return counts

        val existingByKey = LinkedHashMap<String, MutableList<File>>()
        metadataFiles.forEach { meta ->
            val base = meta.parentFile ?: return@forEach
            // 分组布局：先找组目录里的文件，不存在再回退平台目录（R2 §4.3）。
            val bases = if (base == platform) listOf(platform) else listOf(base, platform)
            MediaLibrary.pegasusEntries(meta).forEach { entry ->
                val key = RomIndex.normalizeTitle(entry.name)
                if (key.isEmpty()) return@forEach
                val list = existingByKey.getOrPut(key) { ArrayList() }
                entry.files.forEach { declared ->
                    resolveFirstExisting(bases, declared)?.let { list.add(it) }
                }
            }
        }
        existingByKey.forEach { (key, files) ->
            val distinct = files.distinctBy { it.path }
            when {
                distinct.size == 1 -> {
                    val clipKey = ClipKey(MediaLibrary.LIBRARY_TIANMA, TIANMA_SYSTEM, key)
                    plans[clipKey] = LaunchPlan(clipKey, distinct[0].absolutePath)
                    counts.mapped++
                }
                distinct.isEmpty() -> counts.missing++
                else -> counts.ambiguous++
            }
        }
        return counts
    }

    private fun resolveFirstExisting(bases: List<File>, declared: String): File? {
        val raw = declared.trim()
        if (!isSafePath(raw)) return null
        bases.forEach { base ->
            val canonical = resolveContained(base, raw) ?: return@forEach
            if (canonical.isFile && canonical.canRead()) return canonical
        }
        return null
    }

    /** 拒绝 `content://` / `file://` 等任何 scheme、反斜杠、NUL 与 `..` 段。 */
    internal fun isSafePath(raw: String): Boolean {
        val path = raw.trim()
        if (path.isEmpty()) return false
        if (path.contains("://") || path.contains('\\') || path.contains('\u0000')) return false
        if (SCHEME.containsMatchIn(path)) return false
        if (path.split('/').any { it == ".." }) return false
        return true
    }

    /**
     * 把 [raw] 解析为 [base] 内的 canonical 文件路径。相对路径基于 [base]，绝对路径也必须
     * 落在 [base] 之内（防 `../` 与符号链接逃逸）。
     */
    internal fun resolveContained(base: File, raw: String): File? {
        if (!isSafePath(raw)) return null
        val baseCanonical = runCatching { base.canonicalFile }.getOrNull() ?: return null
        val candidate = if (raw.startsWith("/") || File(raw).isAbsolute) File(raw) else File(base, raw)
        val canonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        val prefix = baseCanonical.path + File.separator
        if (!canonical.path.startsWith(prefix)) return null
        return canonical
    }
}
