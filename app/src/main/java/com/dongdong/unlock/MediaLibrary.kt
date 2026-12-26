package com.dongdong.unlock

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import java.io.File
import java.util.Locale
import java.util.concurrent.CancellationException

internal data class MediaClip(
    val title: String,
    val system: String,
    val cover: File,
    val logo: File?,
    /** ES-DE media folder the cover was taken from, e.g. "covers" or "3dboxes". */
    val source: String,
    /** 3dboxes render, shown small in the bottom left corner when the system has one. */
    val box3d: File? = null,
    /** physicalmedia cartridge, shown small in the bottom right corner when the system has one. */
    val physical: File? = null,
    /** Which library this clip came from: [MediaLibrary.LIBRARY_ESDE] or [MediaLibrary.LIBRARY_TIANMA]. */
    val library: String = MediaLibrary.LIBRARY_ESDE,
    /**
     * Human readable game name taken from the frontend metadata (天马G `metadata.pegasus.txt`).
     * Empty when the folder name is already the game name; the lock screen falls back to [title].
     */
    val displayTitle: String = "",
    /** Per-game video shipped next to the artwork (天马G keeps one); null when there is none. */
    val video: File? = null,
    /** 1.7.3 (027): cover pixel width; 0 on a snapshot that predates the column. */
    val width: Int = 0,
    /** 1.7.3 (027): cover pixel height; see [width]. */
    val height: Int = 0,
)

internal object MediaLibrary {
    /** Real 2D box art. */
    const val SOURCE_COVERS = "covers"

    /** 3D box render; never used full screen, only as the bottom left corner prop. */
    const val BOX_3D_SOURCE = "3dboxes"

    /** Physical cartridge render; never used full screen, only as the bottom right corner prop. */
    const val PHYSICAL_SOURCE = "physicalmedia"

    private val coverExtensions = setOf("jpg", "jpeg", "png", "webp")

    /** Covers taken from /sdcard/ES-DE/downloaded_media; see [scan]. */
    const val LIBRARY_ESDE = "esde"

    /** Covers and videos taken from the 天马G frontend pack; see [scanTianma]. */
    const val LIBRARY_TIANMA = "tianma"

    /** 1.7.3 (037): emit progress at most every [PROGRESS_CLIP_STEP] clips ... */
    private const val PROGRESS_CLIP_STEP = 50

    /** ... or every [PROGRESS_MIN_MS], whichever comes first the other way round. */
    private const val PROGRESS_MIN_MS = 100L

    /** 天马G media root folder name under external storage. */
    const val TIANMA_ROOT_NAME = "Roms"

    private val videoExtensions = setOf("mp4", "mkv", "webm")

    /** 天马G media root: /sdcard/Roms. */
    fun tianmaRoot(): File = File(Environment.getExternalStorageDirectory(), TIANMA_ROOT_NAME)

    /**
     * 天马G 整合包媒体库：Roms/<平台>/media/<游戏>/{boxfront,mini_boxfront,logo,video}。
     *
     * 布局和 ES-DE 完全不同（ES-DE 是 <系统>/<类型>/<游戏>.png，天马G 是每台游戏一个目录、
     * 各类型只是目录里的文件），所以单独扫一遍，不硬塞进 [scan]。没有封面的目录直接跳过：
     * 图片轮播没有封面就无内容可显示；视频字段照旧带出去，留给 1.4 的视频屏保用。
     */
    fun scanTianma(root: File = tianmaRoot()): List<MediaClip> {
        if (!root.isDirectory) return emptyList()
        val clips = ArrayList<MediaClip>()
        root.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            ?.forEach { platform -> clips.addAll(scanTianmaPlatform(platform)) }
        return clips
    }

    /**
     * One 天马G platform folder. Split out of [scanTianma] so 1.7.3 can reuse an unchanged platform
     * straight from the previous snapshot instead of walking its media folders again.
     */
    /**
     * 1.7.3 (027): reads a cover's pixel size without decoding it into memory.
     *
     * The carousel only needs the aspect ratio; inJustDecodeBounds keeps the scan cheap (one header
     * read per file) and falls back to 4:3 when the file is unreadable.
     */
    fun imageSize(file: File): Pair<Int, Int> = try {
        val options = BitmapFactory.Options()
        options.inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.absolutePath, options)
        if (options.outWidth > 0 && options.outHeight > 0) {
            options.outWidth to options.outHeight
        } else {
            MediaBuckets.FALLBACK_WIDTH to MediaBuckets.FALLBACK_HEIGHT
        }
    } catch (_: Throwable) {
        MediaBuckets.FALLBACK_WIDTH to MediaBuckets.FALLBACK_HEIGHT
    }

    fun scanTianmaPlatform(platform: File, onClip: (() -> Unit)? = null): List<MediaClip> {
        if (!platform.isDirectory) return emptyList()
        val clips = ArrayList<MediaClip>()
        mediaFoldersOf(platform).flatMap { mediaDir ->
            // Each media folder carries a sibling metadata file: the platform folder for a
            // flat layout, the arcade group folder (`Arcade/FBNEO KOF`) for a grouped one.
            val names = pegasusNames(File(mediaDir.parentFile, PEGASUS_FILE))
            mediaDir.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                ?.map { it to names }
                ?: emptyList()
        }.forEach { (game, names) ->
            val entries = game.listFiles()
                ?.filter { it.isFile }
                ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                ?: return@forEach
            val cover = fileNamed(entries, "boxfront")
                ?: fileNamed(entries, "mini_boxfront")
                ?: return@forEach
            val size = imageSize(cover)
            onClip?.invoke()
            clips.add(
                MediaClip(
                    title = game.name,
                    displayTitle = names[zipKey(game.name)].orEmpty(),
                    system = platform.name,
                    cover = cover,
                    logo = fileNamed(entries, "logo"),
                    source = SOURCE_COVERS,
                    library = LIBRARY_TIANMA,
                    video = entries.firstOrNull {
                        it.extension.lowercase(Locale.ROOT) in videoExtensions
                    },
                    width = size.first,
                    height = size.second,
                ),
            )
        }
        return clips
    }

    /**
     * 天马G 同一个平台下有两种布局：平铺的 `FC/media/<游戏>`，和分组夹一层的
     * `Arcade/<FBNEO MSLUG>/media/<游戏>`。街机 578 个游戏全在分组里，只看一层会把整层漏掉。
     * 分组名不进 UI：clip 的 system 仍然用平台名（Arcade）。
     */
    private fun mediaFoldersOf(platform: File): List<File> {
        val flat = File(platform, "media")
        if (flat.isDirectory) return listOf(flat)
        return platform.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            ?.map { File(it, "media") }
            ?.filter { it.isDirectory }
            ?: emptyList()
    }

    private fun fileNamed(entries: List<File>, name: String): File? =
        entries.firstOrNull {
            it.nameWithoutExtension.lowercase(Locale.ROOT) == name &&
                it.extension.lowercase(Locale.ROOT) in coverExtensions
        }

    /** Frontend metadata shipped next to every 天马G platform (and arcade group) folder. */
    private const val PEGASUS_FILE = "metadata.pegasus.txt"

    /** Parsed metadata cached per file; the carousel rescans on every enable toggle. */
    private val pegasusCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Map<String, String>>>()

    /**
     * Reads `metadata.pegasus.txt` into "zip base name → game name".
     *
     * 天马G lists a game either on a single `file: mslug.zip` line or under a `files:` block with
     * one indented file per line (arcade entries list every regional/bootleg variant). Only
     * honouring `file:` covered 349 of 578 arcade romsets (60.4%); supporting both reaches 578/578.
     */
    internal fun parsePegasus(lines: Sequence<String>): Map<String, String> {
        val names = LinkedHashMap<String, String>()
        var game: String? = null
        var inFiles = false
        lines.forEach { raw ->
            val line = raw.trimEnd('\r')
            if (line.isBlank()) return@forEach
            val trimmed = line.trim()
            if (trimmed.startsWith("#")) return@forEach
            if (inFiles && (line.first() == ' ' || line.first() == '\t')) {
                val current = game
                if (current != null && trimmed.isNotEmpty()) names.putIfAbsent(zipKey(trimmed), current)
                return@forEach
            }
            val colon = trimmed.indexOf(':')
            if (colon <= 0) return@forEach
            val key = trimmed.substring(0, colon).trim().lowercase(Locale.ROOT)
            val value = trimmed.substring(colon + 1).trim()
            when (key) {
                "game" -> {
                    game = value.ifEmpty { null }
                    inFiles = false
                }
                "files" -> inFiles = true
                "file" -> {
                    inFiles = false
                    val current = game
                    if (current != null && value.isNotEmpty()) names.putIfAbsent(zipKey(value), current)
                }
            }
        }
        return names
    }

    /** ID-007 R2: one Pegasus `game:` entry with its raw `file:` / `files:` declarations. */
    internal data class PegasusEntry(val name: String, val files: List<String>)

    /**
     * ID-007 R2: richer sibling of [parsePegasus] that keeps the `game:` name and every declared
     * file path (instead of zip basename → display name). Same block rules: `game:` opens an
     * entry, `file:` appends one line, `files:` starts an indented block; other indented blocks
     * such as `ignore-files:` are ignored. Missing or unparseable metadata yields an empty list.
     */
    internal fun parsePegasusEntries(lines: Sequence<String>): List<PegasusEntry> {
        val entries = ArrayList<PegasusEntry>()
        var game: String? = null
        var files = ArrayList<String>()
        var inFiles = false
        fun flush() {
            val current = game
            if (!current.isNullOrEmpty()) entries.add(PegasusEntry(current, files.toList()))
            game = null
            files = ArrayList()
        }
        lines.forEach { raw ->
            val line = raw.trimEnd('\r')
            if (line.isBlank()) return@forEach
            val trimmed = line.trim()
            if (trimmed.startsWith("#")) return@forEach
            if (inFiles && (line.first() == ' ' || line.first() == '\t')) {
                if (game != null && trimmed.isNotEmpty()) files.add(trimmed)
                return@forEach
            }
            val colon = trimmed.indexOf(':')
            if (colon <= 0) return@forEach
            val key = trimmed.substring(0, colon).trim().lowercase(Locale.ROOT)
            val value = trimmed.substring(colon + 1).trim()
            when (key) {
                "game" -> {
                    flush()
                    game = value.ifEmpty { null }
                    inFiles = false
                }
                "files" -> inFiles = true
                "file" -> {
                    inFiles = false
                    if (game != null && value.isNotEmpty()) files.add(value)
                }
                else -> inFiles = false
            }
        }
        flush()
        return entries
    }

    private val pegasusEntriesCache =
        java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<PegasusEntry>>>()

    /** [parsePegasusEntries] cached per file until the file's mtime changes. Empty when missing. */
    internal fun pegasusEntries(file: File): List<PegasusEntry> {
        val path = file.absolutePath
        if (!file.isFile) {
            pegasusEntriesCache.remove(path)
            return emptyList()
        }
        val stamp = file.lastModified()
        val cached = pegasusEntriesCache[path]
        if (cached != null && cached.first == stamp) return cached.second
        val parsed = runCatching {
            if (file.length() > 20L * 1024L * 1024L) emptyList()
            else file.bufferedReader().useLines { parsePegasusEntries(it) }
        }.getOrDefault(emptyList())
        pegasusEntriesCache[path] = stamp to parsed
        return parsed
    }

    private fun zipKey(name: String): String =
        name.substringAfterLast('/').substringBeforeLast('.').trim().lowercase(Locale.ROOT)

    /** Parsed metadata for [file], cached until the file's mtime changes. Empty when missing. */
    internal fun pegasusNames(file: File): Map<String, String> {
        val path = file.absolutePath
        if (!file.isFile) {
            pegasusCache.remove(path)
            return emptyMap()
        }
        val stamp = file.lastModified()
        val cached = pegasusCache[path]
        if (cached != null && cached.first == stamp) return cached.second
        val parsed = runCatching {
            file.bufferedReader().useLines { parsePegasus(it) }
        }.getOrDefault(emptyMap())
        pegasusCache[path] = stamp to parsed
        return parsed
    }

    /**
     * 中文平台名；没收录的平台原样返回。设置页与锁屏角标共用，避免两处各写一份映射。
     */
    fun platformLabel(context: Context, system: String): String {
        // 1.7.0 (040): translating every console was a guess that aged badly — fc/md/sfc meant
        // nothing to most players and "gba hack"/"gba vib" were the 天马G folder names leaking
        // into the UI. Only the arcade cabinet keeps a translation; everything else stands as
        // the library spells it, so the badge, the platform row and the folder always agree.
        return when (system.lowercase(Locale.ROOT)) {
            "arcade" -> context.getString(R.string.platform_arcade)
            else -> system
        }
    }

    /** Platforms the carousel can be limited to: the 天马G folder names plus the ES-DE library. */
    fun tianmaPlatforms(root: File = tianmaRoot()): List<String> =
        root.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") && !it.name.startsWith("_") }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            ?.map { it.name }
            ?: emptyList()

    /**
     * 1.8.6 (079): systems inside an ES-DE media root — same test as [scan], so a system listed
     * here is one the picker can actually select.
     */
    fun esdeSystems(root: File): List<String> =
        esdeRoot(root).listFiles()
            ?.filter { dir -> dir.isDirectory && !dir.name.startsWith(".") && hasEsdeMedia(dir) }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            ?.map { it.name }
            ?: emptyList()

    /** Empty filter = everything. `tianma:*` / `esde:*` cover a whole library. */
    fun includesLibrary(filter: Set<String>, library: String): Boolean =
        filter.isEmpty() || filter.any { it.startsWith("$library:") }

    /** Per-platform test used while walking 天马G folders, so unselected folders cost nothing. */
    fun includesPlatform(filter: Set<String>, library: String, system: String): Boolean =
        filter.isEmpty() || "$library:*" in filter || "$library:$system" in filter

    /**
     * 1.8.6 (079): the one place that decides whether a clip is in the carousel. Earlier there
     * were three near-copies of this rule (scan, the settings filter, the lock screen), which is
     * exactly how a namespaced token quietly stops working. Case is preserved on purpose:
     * 天马G `Snes` and ES-DE `snes` are different systems and must not swallow each other.
     */
    fun matchesFilter(clip: MediaClip, filter: Set<String>): Boolean {
        if (filter.isEmpty()) return true
        val library = clip.library
        if ("$library:*" in filter) return true
        return "$library:${clip.system}" in filter
    }

    /** Which integration pack a folder looks like; ID-078 asks for a hint instead of a path. */
    internal enum class LibraryKind { ESDE, TIANMA }

    /**
     * Result of the folder shape check. [platformCount] is what the toast reports, so a user can
     * see whether the whole library was picked or only one platform.
     */
    internal data class StructureCheck(val kind: LibraryKind, val platformCount: Int) {
        val ok: Boolean
            get() = when (kind) {
                LibraryKind.ESDE -> platformCount >= 1
                // 1.8.6 fix: a single platform with media is a legitimate 天马G root — the earlier
                // ">= 2" guard was meant to reject a platform folder picked instead of the root,
                // but that case fails anyway (a platform's children are game folders, which carry
                // no media/ folder), so it only rejected valid single-platform libraries.
                LibraryKind.TIANMA -> platformCount >= 1
            }
    }

    /**
     * ES-DE: one folder per system, each holding `covers/` and/or `videos/` — the same test
     * [scan] uses, so a folder that passes here yields clips there.
     */
    fun looksLikeEsde(root: File): StructureCheck {
        val mediaRoot = esdeRoot(root)
        val count = if (mediaRoot.isDirectory) {
            mediaRoot.listFiles()
                ?.count { dir ->
                    dir.isDirectory && !dir.name.startsWith(".") && hasEsdeMedia(dir)
                } ?: 0
        } else {
            0
        }
        return StructureCheck(LibraryKind.ESDE, count)
    }

    /**
     * 1.8.6 fix (KPA, 2026-11-22 20:33): real installs keep the media one level down, in
     * `ES-DE/downloaded_media`, and the folder picker can only hand back a directory. Picking
     * `/sdcard/ES-DE` — the natural choice — used to fail both the shape check and the scan and
     * the ES-DE row said "not found" while the library was right there. Accept either: the picked
     * folder when it already holds system folders, or its `downloaded_media` child. A genuinely
     * wrong pick still resolves to itself and keeps failing.
     */
    internal fun esdeRoot(root: File): File {
        if (hasEsdeSystems(root)) return root
        val nested = File(root, "downloaded_media")
        return if (hasEsdeSystems(nested)) nested else root
    }

    /** `<ES-DE 应用数据目录>/gamelists`；应用数据目录无法定位时返回 null。 */
    private fun esdeGamelistDir(mediaRoot: File): File? {
        val appData = EsdeRomLocator.appDataDir(mediaRoot) ?: return null
        return File(appData, "gamelists")
    }

    private fun hasEsdeSystems(root: File): Boolean =
        root.isDirectory &&
            root.listFiles()?.any { dir ->
                dir.isDirectory && !dir.name.startsWith(".") && hasEsdeMedia(dir)
            } == true

    /**
     * 天马G: `<platform>/media`, or `<platform>/<group>/media` for arcade. Reuses
     * [mediaFoldersOf] so the check cannot drift away from what the scanner actually reads.
     */
    fun looksLikeTianma(root: File): StructureCheck {
        val count = if (root.isDirectory) {
            root.listFiles()
                ?.count { dir ->
                    dir.isDirectory && !dir.name.startsWith(".") &&
                        mediaFoldersOf(dir).isNotEmpty()
                } ?: 0
        } else {
            0
        }
        return StructureCheck(LibraryKind.TIANMA, count)
    }

    /**
     * ES-DE media folders usable as a full-screen cover, best match first.
     *
     * Box art ("covers") is deliberately ranked below the system's own artwork: an ES-DE
     * cover already carries the game logo printed on it, and the lock screen draws the same
     * logo in the top right corner, so a cover reads as a duplicated logo. Gameplay
     * screenshots win because they are pure in-game art; fanart and title screens follow.
     * 3dboxes/miximages/physicalmedia are 3D renders and look poor when scaled to a
     * full-screen slideshow, so they are never used.
     */
    val coverSources = listOf(
        "screenshots",
        "fanart",
        "titlescreens",
        SOURCE_COVERS,
        "backcovers",
    )

    private val logoSources = listOf("logos", "marquees")

    /**
     * 1.8.6 fix (user 2026-11-22): every ES-DE folder this app actually draws with — full-screen
     * covers, the top-right logo, the two corner props and videos. Detection used to test only
     * `covers` / `videos`, so a library that ships just screenshots or physicalmedia was rejected
     * even though the lock screen can show it.
     */
    private val esdeMediaFolders: Set<String> =
        (coverSources + logoSources + listOf(BOX_3D_SOURCE, PHYSICAL_SOURCE, "videos")).toSet()

    private fun hasEsdeMedia(dir: File): Boolean = esdeMediaFolders.any { File(dir, it).isDirectory }

    fun scan(root: File, onClip: (() -> Unit)? = null): List<MediaClip> {
        if (!root.isDirectory) return emptyList()
        val mediaRoot = esdeRoot(root)
        val systems = mediaRoot.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            ?: return emptyList()
        val gamelistDir = esdeGamelistDir(mediaRoot)

        val clips = ArrayList<MediaClip>()
        systems.forEach { system ->
            // One cover per game title: the first folder in coverSources that has it wins.
            val picks = LinkedHashMap<String, Pair<String, File>>()
            coverSources.forEach { name ->
                mediaFiles(File(system, name)).forEach { (base, file) ->
                    picks.putIfAbsent(base, name to file)
                }
            }
            if (picks.isEmpty()) return@forEach
            val gamelistNames = gamelistDir
                ?.let { EsdeGamelist.names(File(File(it, system.name), "gamelist.xml")) }
                .orEmpty()

            val logos = LinkedHashMap<String, File>()
            logoSources.forEach { name ->
                mediaFiles(File(system, name)).forEach { (base, file) ->
                    logos.putIfAbsent(base, file)
                }
            }
            // Corner props are picked per game independently of the full-screen cover: a
            // system may have a screenshot but no 3D render, or the other way round. Missing
            // art simply stays hidden, it never falls back to another folder.
            val boxArt = mediaFiles(File(system, BOX_3D_SOURCE))
            val physicalArt = mediaFiles(File(system, PHYSICAL_SOURCE))
            // ES-DE keeps gameplay clips one folder up, named after the same game title, so the
            // cover's base name is the key into both maps.
            val videos = videoFiles(File(system, "videos"))
            picks.forEach { (base, pick) ->
                val (source, cover) = pick
                val title = cover.name.substringBeforeLast('.')
                val size = imageSize(cover)
                onClip?.invoke()
                clips.add(
                    MediaClip(
                        title = title,
                        system = system.name,
                        cover = cover,
                        logo = logos[base],
                        source = source,
                        box3d = boxArt[base],
                        physical = physicalArt[base],
                        video = videos[base],
                        displayTitle = gamelistNames[zipKey(cover.name)].orEmpty(),
                        width = size.first,
                        height = size.second,
                    ),
                )
            }
        }
        return clips
    }

    /**
     * Both libraries for the carousel: ES-DE first, then 天马G.
     *
     * 1.8.6 (2026-11-22, user decision C): no cross-library de-duplication. The same game in both
     * libraries keeps both entries, and the user narrows the carousel with the per-library platform
     * filter instead — merging silently dropped the 天马G videos/logos whenever ES-DE won the match.
     */
    fun scanAll(
        root: File,
        tianma: File = tianmaRoot(),
        platforms: Set<String> = emptySet(),
        reuse: List<MediaClip>? = null,
        unchanged: Set<String> = emptySet(),
        onProgress: ((ScanProgress) -> Unit)? = null,
        cancelled: (() -> Boolean)? = null,
        totalEstimate: Int = 0,
    ): List<MediaClip> {
        // 1.8.6 (079): the filter is namespaced (`tianma:<folder>` / `esde:<system>`, `lib:*` for
        // the whole library). An empty set still means "no filtering".
        val includeEsde = includesLibrary(platforms, LIBRARY_ESDE)
        val previous = reuse.orEmpty()
        fun checkCancelled() {
            if (cancelled?.invoke() == true) throw CancellationException("media scan cancelled")
        }

        // 1.7.3 (037): progress counts the whole scan, not the current platform, and is throttled —
        // 2700 folders otherwise post thousands of updates the UI cannot draw.
        var done = 0
        var sinceEmit = 0
        var lastEmitAt = 0L
        var label: String? = null
        fun emit(force: Boolean = false) {
            val handler = onProgress ?: return
            val now = System.nanoTime() / 1_000_000L
            if (!force && sinceEmit < PROGRESS_CLIP_STEP && now - lastEmitAt < PROGRESS_MIN_MS) {
                return
            }
            sinceEmit = 0
            lastEmitAt = now
            handler(ScanProgress(label, done, totalEstimate.takeIf { it > 0 }))
        }
        fun advance(count: Int = 1) {
            done += count
            sinceEmit += count
            emit()
        }
        // 1.7.3 (025): a unit whose folder tree still matches the manifest is copied from the
        // previous snapshot instead of being walked again — 2700 folders cost ~10 s.
        val reusableEsde = previous.filter { it.library == LIBRARY_ESDE }
        val esde = when {
            !includeEsde -> emptyList()
            MediaScanManifest.KEY_ESDE in unchanged && reusableEsde.isNotEmpty() -> {
                advance(reusableEsde.size)
                reusableEsde
            }
            else -> {
                checkCancelled()
                label = null
                emit(force = true)
                scan(root) { advance() }
            }
        }
        val names = if (includeEsde) namesByPlatform(tianma) else emptyMap()
        val extra = ArrayList<MediaClip>()
        tianma.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            ?.forEach { platform ->
                checkCancelled()
                val system = platform.name
                label = system
                if (!includesPlatform(platforms, LIBRARY_TIANMA, system)) return@forEach
                val reusable = previous.filter {
                    it.library == LIBRARY_TIANMA && it.system == system
                }
                val clips = if (
                    MediaScanManifest.keyOfTianma(system) in unchanged && reusable.isNotEmpty()
                ) {
                    advance(reusable.size)
                    emit(force = true)
                    reusable
                } else {
                    emit(force = true)
                    scanTianmaPlatform(platform) { advance() }
                }
                clips.forEach { extra.add(it) }
            }
        // ES-DE arcade folders are romset short names too, so the same metadata applies — but only
        // from the clip's own platform: a zip name shared by two platforms must not borrow the other
        // platform's title (2026-11-18, IDEAS ID-036).
        val gamelistDir = if (includeEsde) esdeGamelistDir(esdeRoot(root)) else null
        val gamelistTables = HashMap<String, Map<String, String>>()
        fun gamelistNameFor(clip: MediaClip): String? {
            if (clip.library != LIBRARY_ESDE) return null
            val dir = gamelistDir ?: return null
            val table = gamelistTables.getOrPut(clip.system) {
                EsdeGamelist.names(File(File(dir, clip.system), "gamelist.xml"))
            }
            return table[zipKey(clip.cover.name)]?.takeIf { it.isNotEmpty() }
        }
        return (esde + extra).map { clip ->
            val gamelistName = gamelistNameFor(clip)
            when {
                gamelistName != null -> clip.copy(displayTitle = gamelistName)
                clip.displayTitle.isNotEmpty() -> clip
                else -> nameFor(clip, names)?.let { clip.copy(displayTitle = it) } ?: clip
            }
        }
    }

    /**
     * 天马G metadata keyed by platform: "platform → zip base name → game name".
     *
     * 早先合并成一张全平台表，同名 rom（街机 1943 / FC 1943 之类）会互相覆盖，翻译可能串台
     * （2026-11-18，IDEAS ID-036）。分组布局（`Arcade/FBNEO KOF`）的条目归到平台 `Arcade` 名下。
     */
    private fun namesByPlatform(root: File): Map<String, Map<String, String>> {
        val byPlatform = LinkedHashMap<String, LinkedHashMap<String, String>>()
        val dirs = root.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?: return emptyMap()
        dirs.forEach { platform ->
            val table = byPlatform.getOrPut(platformKey(platform.name)) { LinkedHashMap() }
            val flat = File(platform, PEGASUS_FILE)
            if (flat.isFile) table.putAll(pegasusNames(flat))
            platform.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.forEach { group ->
                    val nested = File(group, PEGASUS_FILE)
                    if (nested.isFile) {
                        pegasusNames(nested).forEach { (key, name) -> table.putIfAbsent(key, name) }
                    }
                }
        }
        return byPlatform
    }

    /**
     * ES-DE 的系统名和天马G 的目录名不一定一样（ES-DE 用 `nes`/`snes`/`genesis`），
     * 折叠成同一个键后再查表；天马G 自己的平台名走 else 分支（`GBA hack` → `gba hack`）。
     */
    internal fun platformKey(system: String): String =
        when (val key = system.trim().lowercase(Locale.ROOT)) {
            "nes", "famicom" -> "fc"
            "snes", "superfamicom", "super famicom" -> "sfc"
            "genesis", "megadrive", "mega drive" -> "md"
            "gameboy" -> "gb"
            "gameboycolor" -> "gbc"
            "gameboyadvance" -> "gba"
            else -> key
        }

    /**
     * 这一条 clip 在哪张表里找名字：先按它自己的平台，找不到再退回「全库唯一」的猜法 ——
     * 同名 rom 在两个平台指向不同名字时宁可不翻译，也不显示错的游戏名。
     */
    private fun nameFor(clip: MediaClip, names: Map<String, Map<String, String>>): String? {
        val key = zipKey(clip.title)
        names[platformKey(clip.system)]?.get(key)?.let { return it }
        return names.values.mapNotNull { it[key] }.distinct().singleOrNull()
    }

    /** The folder the slideshow prefers; every other folder is a fallback. */
    val primarySource: String = coverSources.first()

    /** True when the library had to fall back past [primarySource] for at least one game. */
    fun usedFallback(clips: List<MediaClip>): Boolean =
        clips.any { it.source != primarySource }

    /** How many covers came from each media folder, most common first. */
    fun sourceCounts(clips: List<MediaClip>): List<Pair<String, Int>> =
        clips.groupingBy { it.source }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key to it.value }

    /** Human-readable breakdown such as "screenshots 5 · covers 3", most common first. */
    fun sourceBreakdown(clips: List<MediaClip>): String =
        sourceCounts(clips).joinToString(" · ") { (source, count) -> "$source $count" }

    private fun videoFiles(directory: File): Map<String, File> {
        val result = LinkedHashMap<String, File>()
        directory.listFiles()
            ?.filter { it.isFile }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            ?.forEach { file ->
                val extension = file.extension.lowercase(Locale.ROOT)
                if (extension !in videoExtensions) return@forEach
                val baseName = file.nameWithoutExtension.lowercase(Locale.ROOT)
                if (baseName.isNotEmpty()) result.putIfAbsent(baseName, file)
            }
        return result
    }

    private fun mediaFiles(directory: File): Map<String, File> {
        val result = LinkedHashMap<String, File>()
        directory.listFiles()
            ?.filter { it.isFile }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            ?.forEach { file ->
                val extension = file.extension.lowercase(Locale.ROOT)
                if (extension !in coverExtensions) return@forEach
                val baseName = file.nameWithoutExtension.lowercase(Locale.ROOT)
                if (baseName.isNotEmpty()) result.putIfAbsent(baseName, file)
            }
        return result
    }
}

internal object MediaStorageAccess {
    const val REQUEST_CODE = 4201

    fun hasAccess(context: Context): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.isExternalStorageManager()
            } else {
                context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }.getOrDefault(false)
    }

    fun request(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val appIntent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${activity.packageName}"),
            )
            try {
                activity.startActivity(appIntent)
                return
            } catch (_: RuntimeException) {
                // Some OEMs only implement the global all-files page.
            }
            try {
                activity.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            } catch (_: RuntimeException) {
                // The caller shows an explanatory toast when no settings page is available.
            }
        } else {
            activity.requestPermissions(
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE),
                REQUEST_CODE,
            )
        }
    }
}
