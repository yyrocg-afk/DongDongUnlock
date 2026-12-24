package com.dongdong.unlock

import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * 1.7.3 (037): one progress tick from [MediaLibrary.scanAll].
 *
 * [platform] is the platform folder being walked (null while the ES-DE library is read), [done]
 * counts clips collected so far and [total] is the expected number from the manifest, or null when
 * the manifest holds no count for this run. Only the settings page consumes it; the lock screen
 * never draws progress.
 */
internal data class ScanProgress(val platform: String?, val done: Int, val total: Int?)

/**
 * 1.7.3 (025): the scan manifest — the only reason a cold start can skip walking 2700 folders.
 *
 * One row per scan unit: "esde" for the whole ES-DE library, "tianma:<platform>" for one 天马G
 * platform. [mtime] is the newest modification time of that unit directory tree (directory mtimes
 * only, see [mtimeOfTianmaPlatform]); [count] is how many clips the last scan produced, and
 * [scannedAt] is wall-clock time for the settings page line.
 *
 * A row only proves "the folder tree looks unchanged". The clips themselves still come from the
 * snapshot: a count cannot rebuild a list, so [unchanged] is always combined with the previous
 * snapshot by the caller.
 */
internal object MediaScanManifest {
    private const val HEADER_NAME = "media-scan"
    private const val HEADER_VERSION = "1"
    private const val FILE_NAME = "media_scan_manifest.tsv"
    private const val MAX_ROWS = 512

    const val KEY_ESDE = "esde"

    fun keyOfTianma(system: String): String = "tianma:" + system

    data class Entry(val key: String, val mtime: Long, val count: Int, val scannedAt: Long)

    fun file(filesDir: File): File = File(filesDir, FILE_NAME)

    /**
     * Rows are written through a temp file + rename for the same reason the snapshot is: the
     * service may read the manifest while the settings page rewrites it. Malformed rows are
     * dropped individually, so one bad byte does not throw the whole manifest away.
     */
    fun load(file: File): Map<String, Entry> {
        if (!file.isFile) return emptyMap()
        val rows = LinkedHashMap<String, Entry>()
        val lines = runCatching { file.readLines() }.getOrDefault(emptyList())
        lines.drop(1).take(MAX_ROWS).forEach { line ->
            if (line.isBlank()) return@forEach
            val fields = line.split('\t')
            if (fields.size != 4) return@forEach
            val key = runCatching { URLDecoder.decode(fields[0], "UTF-8") }.getOrNull()
                ?: return@forEach
            val mtime = fields[1].toLongOrNull() ?: return@forEach
            val count = fields[2].toIntOrNull() ?: return@forEach
            val scannedAt = fields[3].toLongOrNull() ?: return@forEach
            rows[key] = Entry(key, mtime, count, scannedAt)
        }
        return rows
    }

    fun save(file: File, entries: Collection<Entry>) {
        val builder = StringBuilder(HEADER_NAME)
        builder.append('\t').append(HEADER_VERSION).append('\n')
        entries.sortedBy { it.key }.forEach { entry ->
            builder.append(URLEncoder.encode(entry.key, "UTF-8"))
            builder.append('\t').append(entry.mtime)
            builder.append('\t').append(entry.count)
            builder.append('\t').append(entry.scannedAt)
            builder.append('\n')
        }
        val temp = File(file.parentFile, file.name + ".tmp")
        runCatching { temp.writeText(builder.toString()) }
            .onSuccess {
                if (!temp.renameTo(file)) {
                    temp.copyTo(file, overwrite = true)
                    temp.delete()
                }
            }
            .onFailure { temp.delete() }
    }

    /**
     * Newest mtime of one 天马G platform tree: the platform folder, its flat media folder and every
     * grouped `<group>/media` folder. Adding or removing a game directory bumps the folder that
     * directly contains it, so this catches both layouts without walking game folders.
     */
    fun mtimeOfTianmaPlatform(tianma: File, system: String): Long {
        val platform = File(tianma, system)
        if (!platform.isDirectory) return 0L
        var newest = platform.lastModified()
        val mediaDirs = ArrayList<File>()
        val flat = File(platform, "media")
        if (flat.isDirectory) mediaDirs.add(flat)
        platform.listFiles()
            ?.filter { it.isDirectory }
            ?.forEach { group ->
                val nested = File(group, "media")
                if (nested.isDirectory) mediaDirs.add(nested)
            }
        mediaDirs.forEach { dir ->
            newest = maxOf(newest, dir.lastModified())
        }
        return newest
    }

    /** Newest mtime of the ES-DE library: the root plus its immediate system folders. */
    fun mtimeOfEsde(root: File): Long {
        if (!root.isDirectory) return 0L
        var newest = root.lastModified()
        root.listFiles()
            ?.filter { it.isDirectory }
            ?.forEach { system -> newest = maxOf(newest, system.lastModified()) }
        return newest
    }

    /**
     * Scan units whose stored mtime still matches the folder tree. Callers pair this with the
     * previous snapshot: unchanged units are copied over instead of being walked again.
     */
    fun unchanged(esdeRoot: File, tianma: File, previous: Map<String, Entry>): Set<String> {
        if (previous.isEmpty()) return emptySet()
        val result = HashSet<String>()
        val esdeEntry = previous[KEY_ESDE]
        if (esdeEntry != null && esdeEntry.mtime == mtimeOfEsde(esdeRoot)) {
            result.add(KEY_ESDE)
        }
        MediaLibrary.tianmaPlatforms(tianma).forEach { system ->
            val key = keyOfTianma(system)
            val entry = previous[key]
            if (entry != null && entry.mtime == mtimeOfTianmaPlatform(tianma, system)) {
                result.add(key)
            }
        }
        return result
    }

    /** Fresh rows for a finished scan, derived from the clips it produced. */
    fun entriesFor(
        esdeRoot: File,
        tianma: File,
        clips: List<MediaClip>,
        scannedAt: Long,
    ): List<Entry> {
        val counts = clips.groupingBy { clip ->
            if (clip.library == MediaLibrary.LIBRARY_ESDE) KEY_ESDE else keyOfTianma(clip.system)
        }.eachCount()
        val entries = ArrayList<Entry>()
        if (counts.containsKey(KEY_ESDE) || esdeRoot.isDirectory) {
            entries.add(
                Entry(
                    KEY_ESDE,
                    mtimeOfEsde(esdeRoot),
                    counts[KEY_ESDE] ?: 0,
                    scannedAt,
                ),
            )
        }
        MediaLibrary.tianmaPlatforms(tianma).forEach { system ->
            val key = keyOfTianma(system)
            entries.add(
                Entry(
                    key,
                    mtimeOfTianmaPlatform(tianma, system),
                    counts[key] ?: 0,
                    scannedAt,
                ),
            )
        }
        return entries
    }
}