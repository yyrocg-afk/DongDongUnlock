package com.dongdong.unlock

import android.content.Context
import java.io.File

internal data class MediaScreensaverSettings(
    val enabled: Boolean,
    val coverSeconds: Int,
    val startDelaySeconds: Int,
    val keepScreenOn: Boolean,
    val blurBackground: Boolean,
    val scanlines: Boolean,
    val volumePercent: Int,
    // 1.7.1 (010): the quiet window. Outside it the clip plays at [volumePercent]; inside it the
    // picture keeps rolling but the sound is off entirely (user's reading of the feature, m00566 /
    // checklist 1.7.1 Q4-B). Headphones exempt themselves: nobody else hears the panel at night.
    val quietHoursEnabled: Boolean = MediaScreensaverSettingsStore.DEFAULT_QUIET_HOURS_ENABLED,
    val quietStartMinutes: Int = MediaScreensaverSettingsStore.DEFAULT_QUIET_START_MINUTES,
    val quietEndMinutes: Int = MediaScreensaverSettingsStore.DEFAULT_QUIET_END_MINUTES,
    val headphonesSkipQuiet: Boolean = MediaScreensaverSettingsStore.DEFAULT_HEADPHONES_SKIP_QUIET,
    // 1.5.19: the carousel is either stills or footage, never both. A mixed rotation flashed
    // whenever a still was followed by a video, so the mix is gone instead of guarded.
    val playbackMode: MediaPlaybackMode,
    // Letterbox the footage instead of stretching a 4:3 GB game across a 3:2 panel.
    val fitVideo: Boolean,
    val coverFadeMs: Int,
    val autoOffSeconds: Int,
    // 1.6.1: each of the four lockscreen props sits in exactly one corner and the user picks
    // which one. The 1.5.x booleans survive as derived getters so old backups still restore.
    val cornerTopLeft: MediaCornerItem,
    val cornerTopRight: MediaCornerItem,
    val cornerBottomLeft: MediaCornerItem,
    val cornerBottomRight: MediaCornerItem,
    // 1.6: which platforms may appear in the carousel. Empty = every platform; otherwise the
    // 天马G folder names plus [MediaLibrary.LIBRARY_ESDE] for the whole ES-DE library.
    val platformFilter: Set<String>,
    // 1.7.3 (025): startup scans only when this is on. Off = the snapshot is the only source and
    // the settings page scans on demand, so a big library no longer walks the tree on every boot.
    val autoScan: Boolean = false,
    // 1.7.4 (003): the media library is no longer nailed to ES-DE's folder. Absolute path, or
    // blank for the ES-DE default; [rootDirectory] always resolves to a real file.
    val mediaRoot: String = "",
    // 1.8.6 follow-up: 天马G's own folder. Blank means its fixed Roms folder, so an untouched
    // install behaves exactly as before.
    val tianmaMediaRoot: String = "",
    // 1.7.5 (004): per-element size in percent, 50–200, default 100. The lock screen applies it
    // while the overlay is assembled, never on a visible frame (HANDOFF §0.6).
    val logoScalePercent: Int = MediaScreensaverSettingsStore.DEFAULT_CORNER_SCALE_PERCENT,
    val boxArtScalePercent: Int = MediaScreensaverSettingsStore.DEFAULT_CORNER_SCALE_PERCENT,
    val cartArtScalePercent: Int = MediaScreensaverSettingsStore.DEFAULT_CORNER_SCALE_PERCENT,
    // 1.8.9 (083): the heart at the end of the game-info line. Off by default — it is a
    // tap target on the lock screen, so it only appears when the user asks for it.
    val favoriteEnabled: Boolean = MediaScreensaverSettingsStore.DEFAULT_FAVORITE_ENABLED,
    // ID-007 R2: triple START on a launchable GBA frame launches RetroArch instead of unlocking.
    val gameLaunchEnabled: Boolean = MediaScreensaverSettingsStore.DEFAULT_GAME_LAUNCH_ENABLED,
) {
    val rootDirectory: File
        get() = if (mediaRoot.isBlank()) {
            MediaScreensaverSettingsStore.defaultMediaRoot()
        } else {
            File(mediaRoot)
        }

    /** 1.8.6 follow-up: the 天马G folder, defaulting to its fixed `Roms` root. */
    val tianmaRootDirectory: File
        get() = if (tianmaMediaRoot.isBlank()) {
            MediaScreensaverSettingsStore.defaultTianmaRoot()
        } else {
            File(tianmaMediaRoot)
        }

    /** Both folders key the scan snapshot and the manifest: a scan is only valid for this pair. */
    val mediaRootKey: String
        get() = rootDirectory.absolutePath + "|" + tianmaRootDirectory.absolutePath

    /** Derived from the corner assignment: one element can only occupy one corner. */
    val showGameInfo: Boolean get() = corners().containsValue(MediaCornerItem.INFO)
    val showLogo: Boolean get() = corners().containsValue(MediaCornerItem.LOGO)
    val showBoxArt: Boolean get() = corners().containsValue(MediaCornerItem.BOX_3D)
    val showCartArt: Boolean get() = corners().containsValue(MediaCornerItem.CART)

    /** 1.5.x semantics, kept for backup export and old preference migration. */
    val showBottomLeftArt: Boolean get() = cornerBottomLeft == MediaCornerItem.BOX_3D
    val showBottomRightArt: Boolean get() = cornerBottomRight == MediaCornerItem.CART

    /**
     * True when [minutesOfDay] falls inside the quiet window. The window wraps midnight
     * (22:00–08:00 is the default), and start == end is treated as "no window" rather than as
     * "silent all day".
     */
    fun isQuietAt(minutesOfDay: Int): Boolean {
        if (!quietHoursEnabled) return false
        if (quietStartMinutes == quietEndMinutes) return false
        return if (quietStartMinutes < quietEndMinutes) {
            minutesOfDay >= quietStartMinutes && minutesOfDay < quietEndMinutes
        } else {
            minutesOfDay >= quietStartMinutes || minutesOfDay < quietEndMinutes
        }
    }

    fun cornerOf(corner: MediaCorner): MediaCornerItem = when (corner) {
        MediaCorner.TOP_LEFT -> cornerTopLeft
        MediaCorner.TOP_RIGHT -> cornerTopRight
        MediaCorner.BOTTOM_LEFT -> cornerBottomLeft
        MediaCorner.BOTTOM_RIGHT -> cornerBottomRight
    }

    /** 1.7.5 (004): the size of one prop; INFO and NONE have no slider and keep 100 %. */
    fun scaleOf(item: MediaCornerItem): Int = when (item) {
        MediaCornerItem.LOGO -> logoScalePercent
        MediaCornerItem.BOX_3D -> boxArtScalePercent
        MediaCornerItem.CART -> cartArtScalePercent
        else -> MediaScreensaverSettingsStore.DEFAULT_CORNER_SCALE_PERCENT
    }

    fun corners(): Map<MediaCorner, MediaCornerItem> = linkedMapOf(
        MediaCorner.TOP_LEFT to cornerTopLeft,
        MediaCorner.TOP_RIGHT to cornerTopRight,
        MediaCorner.BOTTOM_LEFT to cornerBottomLeft,
        MediaCorner.BOTTOM_RIGHT to cornerBottomRight,
    )
}

/** 1.5.19: what the carousel plays. A still followed by a video used to flash on the panel. */
internal enum class MediaPlaybackMode { IMAGES, VIDEOS }

/** 1.6.1: a lockscreen corner. [preferenceKey] doubles as the persisted key. */
internal enum class MediaCorner(val preferenceKey: String) {
    TOP_LEFT("corner_top_left"),
    TOP_RIGHT("corner_top_right"),
    BOTTOM_LEFT("corner_bottom_left"),
    BOTTOM_RIGHT("corner_bottom_right"),
}

/** 1.6.1: what can be drawn in a corner. NONE leaves it empty. */
internal enum class MediaCornerItem { NONE, INFO, LOGO, BOX_3D, CART }

/** Parses a stored corner item, falling back to [fallback] (unknown = default, never a crash). */
internal fun cornerItemOf(raw: String?, fallback: MediaCornerItem): MediaCornerItem =
    MediaCornerItem.values().firstOrNull { it.name == raw } ?: fallback

/**
 * The same element can only sit in one corner. A duplicate — hand-edited prefs, or two old
 * switches pointing at the same artwork — keeps the first corner and empties the later one.
 */
internal fun normalizeCorners(items: List<MediaCornerItem>): List<MediaCornerItem> {
    val seen = mutableSetOf<MediaCornerItem>()
    return items.map { item ->
        when {
            item == MediaCornerItem.NONE -> item
            seen.add(item) -> item
            else -> MediaCornerItem.NONE
        }
    }
}

/** 1.5.x config had one switch per prop; this is where those booleans land in v1.6.1. */
internal fun defaultCornerItem(
    corner: MediaCorner,
    showGameInfo: Boolean,
    showLogo: Boolean,
    showBox3d: Boolean,
    showCart: Boolean,
): MediaCornerItem = when {
    corner == MediaCorner.TOP_LEFT && showGameInfo -> MediaCornerItem.INFO
    corner == MediaCorner.TOP_RIGHT && showLogo -> MediaCornerItem.LOGO
    corner == MediaCorner.BOTTOM_LEFT && showBox3d -> MediaCornerItem.BOX_3D
    corner == MediaCorner.BOTTOM_RIGHT && showCart -> MediaCornerItem.CART
    else -> MediaCornerItem.NONE
}

/**
 * 2026-12-25 性能：`load()` 的旧版单根迁移判断每次都要扫两棵目录树（只设了 ES-DE 根、没设天马根时，
 * 每次按键 / 提示周期 / 设置页重组都会触发 600+ 次 stat）。同一条路径只探测一次，根目录被改写时
 * 由 [MediaScreensaverSettingsStore] 的 set/reset 失效重新探测。
 */
internal class LegacyTianmaProbeCache {
    private var probedPath: String? = null
    private var migrate = false

    fun shouldMigrate(candidate: String, probe: (String) -> Boolean): Boolean {
        if (probedPath == candidate) return migrate
        val result = probe(candidate)
        probedPath = candidate
        migrate = result
        return result
    }

    fun invalidate() {
        probedPath = null
    }
}

internal object MediaScreensaverSettingsStore {
    const val DEFAULT_ENABLED = false
    const val MIN_COVER_SECONDS = 1
    const val MAX_COVER_SECONDS = 8
    // 2026-12-26（ID-133）：用户要求预设值「封面停留时间 5 秒、锁屏出现后延迟 5 秒」。
    const val DEFAULT_COVER_SECONDS = 5
    const val MIN_START_DELAY_SECONDS = 0
    const val MAX_START_DELAY_SECONDS = 15
    // 1.9.3 曾把默认延迟压到 1 秒；2026-12-26（ID-133）按用户要求改回 5 秒。
    const val DEFAULT_START_DELAY_SECONDS = 5
    const val DEFAULT_KEEP_SCREEN_ON = false
    // 2026-12-26（ID-134）：用户要求模糊背景填充默认开启。
    const val DEFAULT_BLUR_BACKGROUND = true
    const val DEFAULT_SHOW_GAME_INFO = true
    const val DEFAULT_SCANLINES = false
    const val DEFAULT_SHOW_LOGO = true
    const val MIN_VOLUME_PERCENT = 0
    const val MAX_VOLUME_PERCENT = 100
    // 2026-12-26（2.0.1）：视频音量预设 0% → 25%。
    const val DEFAULT_VOLUME_PERCENT = 25
    // 1.7.1 (010): minute-of-day window bounds and defaults (22:00–08:00, off by default).
    const val MIN_QUIET_MINUTES = 0
    const val MAX_QUIET_MINUTES = 24 * 60 - 1
    const val DEFAULT_QUIET_HOURS_ENABLED = false
    const val DEFAULT_QUIET_START_MINUTES = 22 * 60
    const val DEFAULT_QUIET_END_MINUTES = 8 * 60
    const val DEFAULT_HEADPHONES_SKIP_QUIET = true
    @JvmStatic
    val DEFAULT_PLAYBACK_MODE: MediaPlaybackMode = MediaPlaybackMode.VIDEOS
    // 2026-12-26（2.0.1）：视频等比例播放预设改为开启（按原始比例留黑边）。
    const val DEFAULT_FIT_VIDEO = true
    // 2026-12-26（ID-131）：四角预设只保留左上游戏名称、右上游戏 Logo；左下、右下默认不显示。
    const val DEFAULT_SHOW_BOTTOM_LEFT_ART = false
    const val DEFAULT_SHOW_BOTTOM_RIGHT_ART = false

    /** Empty = all platforms. Stored comma separated; folder names may contain spaces. */
    @JvmStatic
    val DEFAULT_PLATFORM_FILTER: Set<String> = emptySet()
    const val DEFAULT_AUTO_SCAN = false
    /** 1.7.4 (003): relative to the external storage root; the wizard and the media page can move it. */
    const val DEFAULT_MEDIA_ROOT_REL = "ES-DE/downloaded_media"
    const val MIN_COVER_FADE_MS = 100
    const val MAX_COVER_FADE_MS = 2000
    const val DEFAULT_COVER_FADE_MS = 900
    // 1.7.5 (004): the three corner props scale between these bounds.
    // 2026-12-26（ID-121）：用户要求放宽可调范围，70–130 → 50–200。
    const val MIN_CORNER_SCALE_PERCENT = 50
    const val MAX_CORNER_SCALE_PERCENT = 200
    const val DEFAULT_CORNER_SCALE_PERCENT = 100
    const val MIN_AUTO_OFF_SECONDS = 15
    const val MAX_AUTO_OFF_SECONDS = 300
    const val DEFAULT_AUTO_OFF_SECONDS = 60
    // 1.8.9 (083): see [MediaScreensaverSettings.favoriteEnabled].
    const val DEFAULT_FAVORITE_ENABLED = false
    // ID-007 R2: triple START launches the mapped GBA game by default.
    const val DEFAULT_GAME_LAUNCH_ENABLED = true

    private const val PREFERENCES_NAME = "media_screensaver"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_COVER_SECONDS = "cover_seconds"
    private const val KEY_START_DELAY_SECONDS = "start_delay_seconds"
    private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
    private const val KEY_BLUR_BACKGROUND = "blur_background"
    private const val KEY_SHOW_GAME_INFO = "show_game_info"
    private const val KEY_SCANLINES = "scanlines"
    private const val KEY_SHOW_LOGO = "show_logo"
    private const val KEY_VOLUME_PERCENT = "volume_percent"
    private const val KEY_QUIET_HOURS_ENABLED = "quiet_hours_enabled"
    private const val KEY_QUIET_START_MINUTES = "quiet_start_minutes"
    private const val KEY_QUIET_END_MINUTES = "quiet_end_minutes"
    private const val KEY_HEADPHONES_SKIP_QUIET = "headphones_skip_quiet"
    private const val KEY_PLAYBACK_MODE = "playback_mode"
    private const val KEY_FIT_VIDEO = "fit_video"
    private const val KEY_COVER_FADE_MS = "cover_fade_ms"
    private const val KEY_AUTO_OFF_SECONDS = "auto_off_seconds"
    private const val KEY_SHOW_BOTTOM_LEFT_ART = "show_bottom_left_art"
    private const val KEY_SHOW_BOTTOM_RIGHT_ART = "show_bottom_right_art"
    private const val KEY_PLATFORM_FILTER = "platform_filter"
    private const val KEY_AUTO_SCAN = "auto_scan"
    private const val KEY_MEDIA_ROOT = "media_root"
    // 1.8.6 follow-up (user 2026-11-22 21:55): the two libraries used to share KEY_MEDIA_ROOT, so
    // picking Roms made the ES-DE row report "not found" and vice versa. Each library now has its
    // own folder; KEY_MEDIA_ROOT stays the ES-DE one for backward compatibility.
    private const val KEY_TIANMA_ROOT = "tianma_root"
    private const val KEY_FAVORITE_ENABLED = "favorite_enabled"
    private const val KEY_GAME_LAUNCH_ENABLED = "game_launch_enabled"
    private const val KEY_LOGO_SCALE_PERCENT = "logo_scale_percent"
    private const val KEY_BOX_ART_SCALE_PERCENT = "box_art_scale_percent"
    private const val KEY_CART_ART_SCALE_PERCENT = "cart_art_scale_percent"

    private val legacyProbe = LegacyTianmaProbeCache()

    /** 供服务监听 `game_launch_enabled` 变更（锁屏热路径不再每次 [load]）。 */
    fun preferences(context: Context): android.content.SharedPreferences =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    /** 只读一个布尔值，不触发 [load] 的全量解析与旧根迁移探测。 */
    fun isGameLaunchEnabled(preferences: android.content.SharedPreferences): Boolean =
        preferences.getBoolean(KEY_GAME_LAUNCH_ENABLED, DEFAULT_GAME_LAUNCH_ENABLED)

    /** 监听者判断「是否与 game_launch_enabled 有关」用；key 为 null 表示清空。 */
    fun isGameLaunchKey(key: String?): Boolean =
        key == null || key == KEY_GAME_LAUNCH_ENABLED

    fun load(
        context: Context,
        previewMediaRoot: String? = null,
        previewTianmaRoot: String? = null,
    ): MediaScreensaverSettings {
        val preferences = preferences(context)
        // 1.8.6 follow-up: before the split both rows wrote KEY_MEDIA_ROOT, so a folder that only
        // looks like 天马G was really the user's Tianma pick. Move it to its own key once and let
        // ES-DE fall back to its default, instead of leaving one row permanently "not found".
        var esdeStorage = preferences.getString(KEY_MEDIA_ROOT, null)?.takeIf { it.isNotBlank() }
        var tianmaStorage = preferences.getString(KEY_TIANMA_ROOT, null)?.takeIf { it.isNotBlank() }
        val storedRoot = esdeStorage
        if (tianmaStorage == null && storedRoot != null && legacyProbe.shouldMigrate(storedRoot) {
                path ->
            val legacy = File(path)
            MediaLibrary.looksLikeTianma(legacy).ok && !MediaLibrary.looksLikeEsde(legacy).ok
        }) {
            edit(context).putString(KEY_TIANMA_ROOT, storedRoot).remove(KEY_MEDIA_ROOT).apply()
            tianmaStorage = storedRoot
            esdeStorage = null
        }
        // 1.6.1: corner assignment is one preference key per corner. Configs written by 1.5.x have
        // no corner keys, so each corner falls back to where its old switch used to draw the prop.
        val showGameInfo = preferences.getBoolean(KEY_SHOW_GAME_INFO, DEFAULT_SHOW_GAME_INFO)
        val showLogo = preferences.getBoolean(KEY_SHOW_LOGO, DEFAULT_SHOW_LOGO)
        val showBox3d = preferences.getBoolean(KEY_SHOW_BOTTOM_LEFT_ART, DEFAULT_SHOW_BOTTOM_LEFT_ART)
        val showCart = preferences.getBoolean(KEY_SHOW_BOTTOM_RIGHT_ART, DEFAULT_SHOW_BOTTOM_RIGHT_ART)
        val corners = normalizeCorners(
            MediaCorner.values().map { corner ->
                cornerItemOf(
                    preferences.getString(corner.preferenceKey, null),
                    defaultCornerItem(corner, showGameInfo, showLogo, showBox3d, showCart),
                )
            },
        )
        return MediaScreensaverSettings(
            enabled = preferences.getBoolean(KEY_ENABLED, DEFAULT_ENABLED),
            coverSeconds = preferences.getInt(KEY_COVER_SECONDS, DEFAULT_COVER_SECONDS)
                .coerceIn(MIN_COVER_SECONDS, MAX_COVER_SECONDS),
            startDelaySeconds = preferences.getInt(
                KEY_START_DELAY_SECONDS,
                DEFAULT_START_DELAY_SECONDS,
            ).coerceIn(MIN_START_DELAY_SECONDS, MAX_START_DELAY_SECONDS),
            keepScreenOn = preferences.getBoolean(KEY_KEEP_SCREEN_ON, DEFAULT_KEEP_SCREEN_ON),
            blurBackground = preferences.getBoolean(
                KEY_BLUR_BACKGROUND,
                DEFAULT_BLUR_BACKGROUND,
            ),
            scanlines = preferences.getBoolean(KEY_SCANLINES, DEFAULT_SCANLINES),
            volumePercent = preferences.getInt(KEY_VOLUME_PERCENT, DEFAULT_VOLUME_PERCENT)
                .coerceIn(MIN_VOLUME_PERCENT, MAX_VOLUME_PERCENT),
            quietHoursEnabled = preferences.getBoolean(
                KEY_QUIET_HOURS_ENABLED,
                DEFAULT_QUIET_HOURS_ENABLED,
            ),
            quietStartMinutes = preferences.getInt(KEY_QUIET_START_MINUTES, DEFAULT_QUIET_START_MINUTES)
                .coerceIn(MIN_QUIET_MINUTES, MAX_QUIET_MINUTES),
            quietEndMinutes = preferences.getInt(KEY_QUIET_END_MINUTES, DEFAULT_QUIET_END_MINUTES)
                .coerceIn(MIN_QUIET_MINUTES, MAX_QUIET_MINUTES),
            headphonesSkipQuiet = preferences.getBoolean(
                KEY_HEADPHONES_SKIP_QUIET,
                DEFAULT_HEADPHONES_SKIP_QUIET,
            ),
            playbackMode = playbackModeOf(preferences.getString(KEY_PLAYBACK_MODE, null)),
            fitVideo = preferences.getBoolean(KEY_FIT_VIDEO, DEFAULT_FIT_VIDEO),
            coverFadeMs = preferences.getInt(KEY_COVER_FADE_MS, DEFAULT_COVER_FADE_MS)
                .coerceIn(MIN_COVER_FADE_MS, MAX_COVER_FADE_MS),
            autoOffSeconds = preferences.getInt(KEY_AUTO_OFF_SECONDS, DEFAULT_AUTO_OFF_SECONDS)
                .coerceIn(MIN_AUTO_OFF_SECONDS, MAX_AUTO_OFF_SECONDS),
            cornerTopLeft = corners[0],
            cornerTopRight = corners[1],
            cornerBottomLeft = corners[2],
            cornerBottomRight = corners[3],
            platformFilter = parsePlatformFilter(preferences.getString(KEY_PLATFORM_FILTER, null)),
            autoScan = preferences.getBoolean(KEY_AUTO_SCAN, DEFAULT_AUTO_SCAN),
            mediaRoot = esdeStorage ?: previewMediaRoot ?: defaultMediaRoot().absolutePath,
            tianmaMediaRoot = tianmaStorage ?: previewTianmaRoot ?: "",
            logoScalePercent = clampCornerScale(
                preferences.getInt(KEY_LOGO_SCALE_PERCENT, DEFAULT_CORNER_SCALE_PERCENT),
            ),
            boxArtScalePercent = clampCornerScale(
                preferences.getInt(KEY_BOX_ART_SCALE_PERCENT, DEFAULT_CORNER_SCALE_PERCENT),
            ),
            cartArtScalePercent = clampCornerScale(
                preferences.getInt(KEY_CART_ART_SCALE_PERCENT, DEFAULT_CORNER_SCALE_PERCENT),
            ),
            favoriteEnabled = preferences.getBoolean(KEY_FAVORITE_ENABLED, DEFAULT_FAVORITE_ENABLED),
            gameLaunchEnabled = preferences.getBoolean(
                KEY_GAME_LAUNCH_ENABLED,
                DEFAULT_GAME_LAUNCH_ENABLED,
            ),
        )
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        edit(context).putBoolean(KEY_ENABLED, enabled).apply()
    }

    /** 1.7.3 (025): startup media scan on/off (default off, see [DEFAULT_AUTO_SCAN]). */
    fun setAutoScan(context: Context, enabled: Boolean) {
        edit(context).putBoolean(KEY_AUTO_SCAN, enabled).apply()
    }

    /** 1.8.9 (083): show a tappable heart at the end of the game-info line. */
    fun setFavoriteEnabled(context: Context, enabled: Boolean) {
        edit(context).putBoolean(KEY_FAVORITE_ENABLED, enabled).apply()
    }

    /** ID-007 R2: triple START on a launchable GBA frame launches RetroArch when on. */
    fun setGameLaunchEnabled(context: Context, enabled: Boolean) {
        edit(context).putBoolean(KEY_GAME_LAUNCH_ENABLED, enabled).apply()
    }

    /** 1.7.5 (004): pure clamp, so a hand-edited pref cannot shrink a prop to nothing. */
    internal fun clampCornerScale(percent: Int): Int =
        percent.coerceIn(MIN_CORNER_SCALE_PERCENT, MAX_CORNER_SCALE_PERCENT)

    /** 1.7.5 (004): one setter for the three sliders; INFO and NONE have no slider. */
    fun setCornerScale(context: Context, item: MediaCornerItem, percent: Int) {
        val key = when (item) {
            MediaCornerItem.LOGO -> KEY_LOGO_SCALE_PERCENT
            MediaCornerItem.BOX_3D -> KEY_BOX_ART_SCALE_PERCENT
            MediaCornerItem.CART -> KEY_CART_ART_SCALE_PERCENT
            else -> return
        }
        edit(context).putInt(key, clampCornerScale(percent)).apply()
    }

    /** 1.7.4 (003): ES-DE's own download folder, used until the user picks another one. */
    fun defaultMediaRoot(): File = File(
        android.os.Environment.getExternalStorageDirectory(),
        DEFAULT_MEDIA_ROOT_REL,
    )

    /** 1.8.6 follow-up: 天马G's folder, fixed at `Roms` until the user picks another one. */
    fun defaultTianmaRoot(): File = MediaLibrary.tianmaRoot()

    /**
     * 1.7.4 (003): stores the picked media root. The ES-DE default is stored as "no key" so a
     * future storage change keeps resolving correctly; every other folder is kept absolute.
     */
    fun setMediaRoot(context: Context, path: String) {
        legacyProbe.invalidate()
        val trimmed = path.trim()
        if (trimmed.isEmpty() || trimmed == defaultMediaRoot().absolutePath) {
            edit(context).remove(KEY_MEDIA_ROOT).apply()
        } else {
            edit(context).putString(KEY_MEDIA_ROOT, trimmed).apply()
        }
    }

    fun resetMediaRoot(context: Context) {
        legacyProbe.invalidate()
        edit(context).remove(KEY_MEDIA_ROOT).apply()
    }

    /** 1.8.6 follow-up: 天马G's folder. Its default (`Roms`) is stored as "no key". */
    fun setTianmaRoot(context: Context, path: String) {
        legacyProbe.invalidate()
        val trimmed = path.trim()
        if (trimmed.isEmpty() || trimmed == defaultTianmaRoot().absolutePath) {
            edit(context).remove(KEY_TIANMA_ROOT).apply()
        } else {
            edit(context).putString(KEY_TIANMA_ROOT, trimmed).apply()
        }
    }

    fun resetTianmaRoot(context: Context) {
        legacyProbe.invalidate()
        edit(context).remove(KEY_TIANMA_ROOT).apply()
    }

    fun setCoverSeconds(context: Context, seconds: Int) {
        edit(context).putInt(
            KEY_COVER_SECONDS,
            seconds.coerceIn(MIN_COVER_SECONDS, MAX_COVER_SECONDS),
        ).apply()
    }

    fun setStartDelaySeconds(context: Context, seconds: Int) {
        edit(context).putInt(
            KEY_START_DELAY_SECONDS,
            seconds.coerceIn(MIN_START_DELAY_SECONDS, MAX_START_DELAY_SECONDS),
        ).apply()
    }

    fun setKeepScreenOn(context: Context, enabled: Boolean) {
        edit(context).putBoolean(KEY_KEEP_SCREEN_ON, enabled).apply()
    }

    fun setBlurBackground(context: Context, enabled: Boolean) {
        edit(context).putBoolean(KEY_BLUR_BACKGROUND, enabled).apply()
    }

    /** 1.5.x callers, including the import path: INFO defaults to the top-left corner. */
    fun setShowGameInfo(context: Context, enabled: Boolean) {
        assignItem(context, MediaCornerItem.INFO, if (enabled) MediaCorner.TOP_LEFT else null)
    }

    /**
     * 1.6.1: moves one prop to [corner]. A prop can only sit in one corner, so the corner it used
     * to occupy is emptied; picking NONE just empties [corner].
     */
    fun setCornerItem(context: Context, corner: MediaCorner, item: MediaCornerItem) {
        val assignments = load(context).corners().toMutableMap()
        if (item != MediaCornerItem.NONE) {
            assignments.entries.filter { it.value == item }.forEach { assignments[it.key] = MediaCornerItem.NONE }
        }
        assignments[corner] = item
        writeCorners(context, assignments)
    }

    /** Whole-map restore, used by the backup importer so a file never leaves a stale prop behind. */
    fun setCorners(context: Context, assignments: Map<MediaCorner, MediaCornerItem>) {
        val normalized = normalizeCorners(MediaCorner.values().map { assignments[it] ?: MediaCornerItem.NONE })
        writeCorners(context, MediaCorner.values().zip(normalized).toMap())
    }

    private fun assignItem(context: Context, item: MediaCornerItem, corner: MediaCorner?) {
        val assignments = load(context).corners().toMutableMap()
        assignments.entries.filter { it.value == item }.forEach { assignments[it.key] = MediaCornerItem.NONE }
        if (corner != null) {
            assignments[corner] = item
        }
        writeCorners(context, assignments)
    }

    private fun writeCorners(context: Context, assignments: Map<MediaCorner, MediaCornerItem>) {
        edit(context).apply {
            MediaCorner.values().forEach { corner ->
                putString(corner.preferenceKey, assignments[corner]?.name ?: MediaCornerItem.NONE.name)
            }
            // Keep the 1.5.x booleans in sync: an old backup file restores through them.
            putBoolean(KEY_SHOW_GAME_INFO, MediaCornerItem.INFO in assignments.values)
            putBoolean(KEY_SHOW_LOGO, MediaCornerItem.LOGO in assignments.values)
            putBoolean(KEY_SHOW_BOTTOM_LEFT_ART, assignments[MediaCorner.BOTTOM_LEFT] == MediaCornerItem.BOX_3D)
            putBoolean(KEY_SHOW_BOTTOM_RIGHT_ART, assignments[MediaCorner.BOTTOM_RIGHT] == MediaCornerItem.CART)
        }.apply()
    }

    fun setScanlines(context: Context, enabled: Boolean) {
        edit(context).putBoolean(KEY_SCANLINES, enabled).apply()
    }

    fun setShowLogo(context: Context, enabled: Boolean) {
        assignItem(context, MediaCornerItem.LOGO, if (enabled) MediaCorner.TOP_RIGHT else null)
    }

    fun setVolumePercent(context: Context, percent: Int) {
        edit(context).putInt(
            KEY_VOLUME_PERCENT,
            percent.coerceIn(MIN_VOLUME_PERCENT, MAX_VOLUME_PERCENT),
        ).apply()
    }

    fun setQuietHoursEnabled(context: Context, enabled: Boolean) {
        edit(context).putBoolean(KEY_QUIET_HOURS_ENABLED, enabled).apply()
    }

    fun setQuietStartMinutes(context: Context, minutes: Int) {
        edit(context).putInt(
            KEY_QUIET_START_MINUTES,
            minutes.coerceIn(MIN_QUIET_MINUTES, MAX_QUIET_MINUTES),
        ).apply()
    }

    fun setQuietEndMinutes(context: Context, minutes: Int) {
        edit(context).putInt(
            KEY_QUIET_END_MINUTES,
            minutes.coerceIn(MIN_QUIET_MINUTES, MAX_QUIET_MINUTES),
        ).apply()
    }

    fun setHeadphonesSkipQuiet(context: Context, enabled: Boolean) {
        edit(context).putBoolean(KEY_HEADPHONES_SKIP_QUIET, enabled).apply()
    }

    fun setPlaybackMode(context: Context, mode: MediaPlaybackMode) {
        edit(context).putString(KEY_PLAYBACK_MODE, mode.name).apply()
    }

    fun setFitVideo(context: Context, enabled: Boolean) {
        edit(context).putBoolean(KEY_FIT_VIDEO, enabled).apply()
    }

    fun setCoverFadeMs(context: Context, milliseconds: Int) {
        edit(context).putInt(
            KEY_COVER_FADE_MS,
            milliseconds.coerceIn(MIN_COVER_FADE_MS, MAX_COVER_FADE_MS),
        ).apply()
    }

    fun setAutoOffSeconds(context: Context, seconds: Int) {
        edit(context).putInt(
            KEY_AUTO_OFF_SECONDS,
            seconds.coerceIn(MIN_AUTO_OFF_SECONDS, MAX_AUTO_OFF_SECONDS),
        ).apply()
    }

    fun setShowBottomLeftArt(context: Context, enabled: Boolean) {
        assignItem(context, MediaCornerItem.BOX_3D, if (enabled) MediaCorner.BOTTOM_LEFT else null)
    }

    fun setShowBottomRightArt(context: Context, enabled: Boolean) {
        assignItem(context, MediaCornerItem.CART, if (enabled) MediaCorner.BOTTOM_RIGHT else null)
    }

    fun setPlatformFilter(context: Context, platforms: Set<String>) {
        edit(context).putString(KEY_PLATFORM_FILTER, serializePlatformFilter(platforms)).apply()
    }

    /** Comma separated storage: 天马G folder names like `GBA hack` contain spaces. */
    internal fun serializePlatformFilter(platforms: Set<String>): String =
        platforms.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString(",")

    /**
     * 1.8.6 (079): the filter is namespaced now — `tianma:<folder>` / `esde:<system>`, with
     * `tianma:*` / `esde:*` meaning "everything in that library, including systems added later".
     * Older builds stored bare 天马G folder names plus a magic `esde` token for the whole ES-DE
     * library, so the read path upgrades those in memory. Nothing is written back here: the value
     * on disk only changes when the user confirms the picker.
     */
    internal fun parsePlatformFilter(raw: String?): Set<String> =
        raw?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.map { upgradeToken(it) }
            ?.toSet()
            ?: DEFAULT_PLATFORM_FILTER

    /** Maps a pre-1.8.6 token onto the namespaced form; already namespaced tokens pass through. */
    internal fun upgradeToken(token: String): String = when {
        token == "esde" -> "$LIBRARY_ESDE:$ALL_TOKEN"
        token.contains(':') -> token
        else -> "$LIBRARY_TIANMA:$token"
    }

    private const val LIBRARY_ESDE = "esde"
    private const val LIBRARY_TIANMA = "tianma"
    private const val ALL_TOKEN = "*"

    fun reset(context: Context) {
        legacyProbe.invalidate()
        edit(context).clear().apply()
    }

    private fun playbackModeOf(raw: String?): MediaPlaybackMode =
        MediaPlaybackMode.values().firstOrNull { it.name == raw } ?: DEFAULT_PLAYBACK_MODE

    private fun edit(context: Context) = preferences(context).previewSafeEdit()
}
