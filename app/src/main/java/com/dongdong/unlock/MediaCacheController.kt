package com.dongdong.unlock

import android.os.SystemClock
import java.io.File

/** 媒体缓存（快照 / ROM 索引 / 后台扫描）；状态仍在服务里，经委托访问（纯搬家）。 */
internal class MediaCacheController(private val host: UnlockAccessibilityService) {
    private val TAG get() = UnlockAccessibilityService.TAG
    private val mainHandler get() = host.mainHandler
    private val filesDir get() = host.filesDir
    private val lockCycleState: LockCycleState get() = host.lockCycleState
    private val unlockPending: Boolean get() = host.unlockPending
    private val mediaActive: Boolean get() = host.mediaActive
    private val mediaScanExecutor get() = host.mediaScanExecutor

    private var mediaClipsCacheRoot: String?
        get() = host.mediaClipsCacheRoot
        set(value) { host.mediaClipsCacheRoot = value }
    private var mediaClipsCache: List<MediaClip>?
        get() = host.mediaClipsCache
        set(value) { host.mediaClipsCache = value }
    private var mediaClipsScanning: Boolean
        get() = host.mediaClipsScanning
        set(value) { host.mediaClipsScanning = value }
    private var mediaClipsCacheFresh: Boolean
        get() = host.mediaClipsCacheFresh
        set(value) { host.mediaClipsCacheFresh = value }
    private var romIndex: RomIndex
        get() = host.romIndex
        set(value) { host.romIndex = value }

    private fun isScreenInteractive(): Boolean = host.isScreenInteractive()
    private fun startMediaPlayback() = host.startMediaPlayback()
    private fun refreshLaunchVisual() = host.refreshLaunchVisual()

    /** "tianma=2221 esde=484 total=2705"，日志和判卷都认这个格式。 */
    internal fun clipSummary(clips: List<MediaClip>): String =
        clips.groupingBy { it.library }.eachCount()
            .entries.joinToString(" ") { "${it.key}=${it.value}" } + " total=${clips.size}"

    private fun mediaClipsCacheFile(): File = File(filesDir, MediaClipStore.SNAPSHOT_FILE_NAME)

    /**
     * Writes the snapshot through a temp file + rename: a concurrent reader (another service
     * instance reconnecting while this scan finishes) must never see a half-written list —
     * observed once on device as `media| disk_cache miss` caused by a truncated read.
     */
    private fun persistMediaClips(rootKey: String, clips: List<MediaClip>) {
        val target = mediaClipsCacheFile()
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.writeText(MediaClipStore.encode(rootKey, clips))
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    /**
     * Loads the snapshot written by [prewarmMediaClips]. Called from onServiceConnected, before the
     * scan, so the first lock after a reboot has media to show. A snapshot for another root folder,
     * or a truncated one, is discarded and the scan rebuilds it.
     */
    internal fun restoreMediaClipsFromDisk(settings: MediaScreensaverSettings) {
        val file = mediaClipsCacheFile()
        if (!file.isFile) return
        val started = SystemClock.uptimeMillis()
        val clips = try {
            MediaClipStore.decode(file.readText(), settings.mediaRootKey)
        } catch (error: Throwable) {
            Diag.w(TAG, "media| disk_cache read failed", error)
            null
        }
        if (clips == null) {
            Diag.i(TAG, "media| disk_cache miss")
            return
        }
        mediaClipsCacheRoot = settings.mediaRootKey
        mediaClipsCache = clips
        mediaClipsCacheFresh = false
        Diag.i(TAG, "media| disk_cache " + clipSummary(clips) +
            " took=" + (SystemClock.uptimeMillis() - started) + "ms size=" + file.length())
    }

    /**
     * ID-007 R2 批 1: 从 `rom_index.tsv` 恢复启动索引。header 版本或 rootKey（媒体根 / ROM 根 /
     * ES-DE 应用数据目录）不匹配、文件缺失时返回 false，由调用方在后台线程重建。
     */
    internal fun restoreRomIndexFromDisk(settings: MediaScreensaverSettings): Boolean {
        if (!MediaStorageAccess.hasAccess(host)) {
            romIndex = RomIndex.EMPTY
            Diag.i(TAG, "launch| index skip=no_access plans=0")
            return true
        }
        val file = RomIndexStore.file(filesDir)
        if (!file.isFile) return false
        val roots = RomIndexBuilder.resolveRoots(settings.rootDirectory, settings.tianmaRootDirectory)
        val started = SystemClock.uptimeMillis()
        val index = try {
            RomIndexStore.decode(file.readText(), roots.key)
        } catch (error: Throwable) {
            Diag.w(TAG, "launch| index cache read failed", error)
            null
        }
        if (index == null) {
            Diag.i(TAG, "launch| index cache miss")
            return false
        }
        romIndex = index
        mainHandler.post { refreshLaunchVisual() }
        Diag.i(TAG, "launch| index restored plans=" + index.size +
            " took=" + (SystemClock.uptimeMillis() - started) + "ms size=" + file.length())
        return true
    }

    /**
     * ID-007 R2 批 1: 在媒体扫描线程重建 GBA 精确映射索引并落盘。首版只解析 ES-DE
     * `gamelists/gba/gamelist.xml` 与天马 `Roms/GBA/metadata.pegasus.txt`；权限缺失给空索引。
     */
    internal fun rebuildRomIndex(settings: MediaScreensaverSettings) {
        if (!MediaStorageAccess.hasAccess(host)) {
            romIndex = RomIndex.EMPTY
            Diag.i(TAG, "launch| index skip=no_access plans=0")
            return
        }
        val started = SystemClock.uptimeMillis()
        val result = try {
            RomIndexBuilder.buildAndResolve(
                settings.rootDirectory,
                settings.tianmaRootDirectory,
                hasStorageAccess = true,
            )
        } catch (error: Throwable) {
            Diag.w(TAG, "launch| index build failed", error)
            return
        }
        romIndex = result.index
        mainHandler.post { refreshLaunchVisual() }
        if (!RomIndexStore.persist(filesDir, result.roots.key, result.index)) {
            Diag.w(TAG, "launch| index write failed")
        }
        Diag.i(TAG, "launch| index " + result.index.stats.summary() +
            " took=" + (SystemClock.uptimeMillis() - started) + "ms")
    }

    internal fun prewarmMediaClips(settings: MediaScreensaverSettings, force: Boolean = false) {
        val key = settings.mediaRootKey
        if (mediaClipsScanning) return
        if (!force && mediaClipsCacheRoot == key && mediaClipsCache != null && mediaClipsCacheFresh) {
            return
        }
        mediaClipsCacheRoot = key
        mediaClipsScanning = true
        mediaScanExecutor.execute { scanMediaClips(settings, key) }
    }

    /**
     * 1.7.3 (025): incremental walk. Platforms whose folder tree still matches the manifest are
     * copied from the previous snapshot, so a run with nothing changed touches no media folder and
     * no game directory. The result refreshes both the snapshot and the manifest.
     */
    private fun scanMediaClips(settings: MediaScreensaverSettings, key: String) {
        val started = SystemClock.uptimeMillis()
        val rootDir = settings.rootDirectory
        val tianma = settings.tianmaRootDirectory
        val manifestFile = MediaScanManifest.file(filesDir)
        val previous = mediaClipsCache
        val unchanged = if (previous.isNullOrEmpty()) {
            emptySet()
        } else {
            MediaScanManifest.unchanged(rootDir, tianma, MediaScanManifest.load(manifestFile))
        }
        val scanned = try {
            MediaLibrary.scanAll(rootDir, tianma, emptySet(), previous, unchanged)
        } catch (cancelled: java.util.concurrent.CancellationException) {
            Diag.i(TAG, "media| prewarm cancelled")
            mainHandler.post { mediaClipsScanning = false }
            return
        } catch (error: RuntimeException) {
            Diag.w(TAG, "media| prewarm failed", error)
            mainHandler.post { mediaClipsScanning = false }
            return
        }
        if (scanned.isNotEmpty()) {
            try {
                persistMediaClips(key, scanned)
                MediaScanManifest.save(
                    manifestFile,
                    MediaScanManifest.entriesFor(rootDir, tianma, scanned, System.currentTimeMillis()),
                )
            } catch (error: Throwable) {
                Diag.w(TAG, "media| disk_cache write failed", error)
            }
        }
        rebuildRomIndex(settings)
        mainHandler.post {
            mediaClipsScanning = false
            mediaClipsCache = scanned
            mediaClipsCacheFresh = true
            Diag.i(TAG, "media| sources prewarm " + clipSummary(scanned) +
                " took=" + (SystemClock.uptimeMillis() - started) + "ms unchanged=" + unchanged.size)
            // 扫完了而锁屏还亮着（冷启后第一次锁屏）：直接补上媒体开场，不用等下一次唤醒。
            if (scanned.isNotEmpty() && !mediaActive && lockCycleState.isLocked &&
                !unlockPending && isScreenInteractive()
            ) {
                startMediaPlayback()
            }
        }
    }

}
