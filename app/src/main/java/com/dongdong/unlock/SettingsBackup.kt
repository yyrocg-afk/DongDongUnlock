package com.dongdong.unlock

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

internal object SettingsBackup {
    const val REQUEST_CREATE = 4311
    const val REQUEST_OPEN = 4312
    const val WARN_BACKGROUND_BYTES = 20L * 1024L * 1024L

    // 2.0.0 (ID-139): bumped when language/theme/input/diagnostics/favourites joined the zip.
    // Restore never checks this number: 1.9.9 backups simply lack the new keys and keep current.
    private const val FORMAT_VERSION = 2
    private const val ENTRY_SETTINGS = "settings.json"
    private const val ENTRY_BACKGROUND = "background"
    private const val MAX_BACKGROUND_BYTES = 64 * 1024 * 1024
    private const val BACKGROUND_DIRECTORY = "lock_background"

    internal data class BackgroundBlob(val bytes: ByteArray, val mimeType: String?)

    internal data class RestoreSummary(val backgroundRestored: Boolean)

    fun readBackground(context: Context, uriValue: String?): BackgroundBlob? {
        if (uriValue == null) return null
        val uri = Uri.parse(uriValue)
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return null
        if (bytes.isEmpty()) return null
        // file:// URIs (a background written by a previous restore) have no MIME in the
        // ContentResolver; fall back to sniffing the magic bytes so re-export keeps it.
        val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            ?: ImageMimeSniffer.sniff(bytes)
        return BackgroundBlob(bytes, mimeType)
    }

    fun write(
        context: Context,
        target: Uri,
        background: BackgroundBlob?,
    ) {
        val settings = buildSettings(context, background)
        val stream = context.contentResolver.openOutputStream(target)
            ?: throw IOException("Cannot open the backup destination")
        BufferedOutputStream(stream).use { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry(ENTRY_SETTINGS))
                zip.write(settings.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                if (background != null) {
                    zip.putNextEntry(ZipEntry(ENTRY_BACKGROUND))
                    zip.write(background.bytes)
                    zip.closeEntry()
                }
            }
        }
    }

    fun restore(context: Context, source: Uri): RestoreSummary {
        var settingsText: String? = null
        var backgroundBytes: ByteArray? = null
        val stream = context.contentResolver.openInputStream(source)
            ?: throw IOException("Cannot open the backup file")
        stream.use { input ->
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    when (entry.name) {
                        ENTRY_SETTINGS -> settingsText = zip.readEntryBytes().toString(Charsets.UTF_8)
                        ENTRY_BACKGROUND -> backgroundBytes = zip.readEntryBytes()
                    }
                    zip.closeEntry()
                }
            }
        }
        val json = JSONObject(settingsText ?: throw IOException("Backup has no settings"))
        applySettings(context, json)
        if (json.optBoolean("hasBackground", false) && backgroundBytes != null) {
            return RestoreSummary(backgroundRestored = applyBackground(context, json, backgroundBytes))
        }
        return RestoreSummary(backgroundRestored = false)
    }

    private fun buildSettings(context: Context, background: BackgroundBlob?): JSONObject {
        val appearance = LockAppearanceSettings.load(context)
        val behavior = LockBehaviorSettings.load(context)
        val media = MediaScreensaverSettingsStore.load(context)
        val inputState = KeyMapping.rawState(context)
        val extras = readExtras(context)
        return JSONObject().apply {
            put("format", FORMAT_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("hasBackground", background != null)
            put("backgroundMime", background?.mimeType ?: JSONObject.NULL)
            put(
                "appearance",
                JSONObject().apply {
                    put("backgroundColor", appearance.backgroundColor)
                    put("backgroundCustomColor", appearance.backgroundCustomColor)
                    put("iconColor", appearance.iconColor)
                    put("textColor", appearance.textColor)
                    put("iconScale", appearance.iconScale)
                    put("iconOpacity", appearance.iconOpacity)
                    put("textScale", appearance.textScale)
                    put("textOpacity", appearance.textOpacity)
                    put("time24Hour", appearance.time24Hour)
                    put("showHomeIcon", appearance.showHomeIcon)
                    // 1.8.3 (073/074): the battery digits and the dot direction are appearance too.
                    put("showBatteryPercent", appearance.showBatteryPercent)
                    put("dotStyle", appearance.dotStyle.name)
                    // 1.9.7 (057): the star's ink pair travels with the rest of the appearance.
                    put("iconColorMode", appearance.iconColorMode.name)
                },
            )
            put(
                "behavior",
                JSONObject().apply {
                    put("animationEnabled", behavior.animationEnabled)
                    put("screenOffSeconds", behavior.screenOffSeconds)
                    put("revealPace", behavior.revealPace.name)
                    put("hapticTiersEnabled", behavior.hapticTiersEnabled)
                    put("hapticTierMs", JSONArray(behavior.hapticTierMs))
                },
            )
            put(
                "media",
                JSONObject().apply {
                    put("enabled", media.enabled)
                    put("coverSeconds", media.coverSeconds)
                    put("startDelaySeconds", media.startDelaySeconds)
                    put("keepScreenOn", media.keepScreenOn)
                    put("blurBackground", media.blurBackground)
                    put("showGameInfo", media.showGameInfo)
                    put("scanlines", media.scanlines)
                    put("showLogo", media.showLogo)
                    put("volumePercent", media.volumePercent)
                    put("quietHoursEnabled", media.quietHoursEnabled)
                    put("quietStartMinutes", media.quietStartMinutes)
                    put("quietEndMinutes", media.quietEndMinutes)
                    put("headphonesSkipQuiet", media.headphonesSkipQuiet)
                    put("playbackMode", media.playbackMode.name)
                    put("fitVideo", media.fitVideo)
                    put("coverFadeMs", media.coverFadeMs)
                    put("autoOffSeconds", media.autoOffSeconds)
                    put("showBottomLeftArt", media.showBottomLeftArt)
                    put("showBottomRightArt", media.showBottomRightArt)
                    // 1.6.1: the actual seats. The booleans above stay for older readers.
                    put("cornerTopLeft", media.cornerTopLeft.name)
                    put("cornerTopRight", media.cornerTopRight.name)
                    put("cornerBottomLeft", media.cornerBottomLeft.name)
                    put("cornerBottomRight", media.cornerBottomRight.name)
                    put(
                        "platformFilter",
                        MediaScreensaverSettingsStore.serializePlatformFilter(media.platformFilter),
                    )
                    put("autoScan", media.autoScan)
                    // 1.7.4 (003): absolute media root; older backups simply keep the default.
                    put("mediaRoot", media.mediaRoot)
                    // 1.8.6 follow-up: the 天马G folder travels with the backup too.
                    put("tianmaRoot", media.tianmaMediaRoot)
                    // 1.7.5 (004): per-element sizes; older files import as 100 %.
                    put("logoScalePercent", media.logoScalePercent)
                    put("boxArtScalePercent", media.boxArtScalePercent)
                    put("cartArtScalePercent", media.cartArtScalePercent)
                    // ID-007 R2: game launch toggle; older backups keep the default (on).
                    put("gameLaunchEnabled", media.gameLaunchEnabled)
                },
            )
            put(
                "input",
                JSONObject().apply {
                    put("onboardingDone", extras.input?.onboardingDone ?: inputState.onboardingDone)
                    put("swapAb", extras.input?.swapAb ?: inputState.swapAb)
                    put(
                        "keys",
                        JSONObject().apply {
                            (extras.input?.keys ?: inputState.rawKeys).forEach { (role, code) ->
                                put(role, code)
                            }
                        },
                    )
                },
            )
            put("language", extras.language)
            put("theme", extras.theme)
            put("diagnostics", JSONObject().apply { put("logEnabled", extras.diagnosticsLogEnabled) })
            put("favorites", JSONObject().apply { put("ids", JSONArray(extras.favorites.orEmpty())) })
        }
    }

    private fun playbackModeOf(media: JSONObject): MediaPlaybackMode {
        val raw = media.optString("playbackMode", "")
        return MediaPlaybackMode.values().firstOrNull { it.name == raw }
            ?: MediaPlaybackMode.IMAGES
    }

    private fun applySettings(context: Context, json: JSONObject) {
        json.optJSONObject("appearance")?.let { appearance ->
            if (appearance.has("backgroundColor")) {
                val color = appearance.getInt("backgroundColor")
                val custom = if (appearance.has("backgroundCustomColor")) {
                    appearance.optBoolean("backgroundCustomColor", false)
                } else {
                    ColorPalette.backgroundNameRes(color) == 0
                }
                LockAppearanceSettings.setBackgroundColor(context, color, custom)
            }
            if (appearance.has("iconColor")) {
                LockAppearanceSettings.setIconColor(context, appearance.getInt("iconColor"))
            }
            if (appearance.has("textColor")) {
                LockAppearanceSettings.setTextColor(context, appearance.getInt("textColor"))
            }
            if (appearance.has("iconScale")) {
                LockAppearanceSettings.setIconScale(context, appearance.getInt("iconScale"))
            }
            if (appearance.has("iconOpacity")) {
                LockAppearanceSettings.setIconOpacity(context, appearance.getInt("iconOpacity"))
            }
            if (appearance.has("textScale")) {
                LockAppearanceSettings.setTextScale(context, appearance.getInt("textScale"))
            }
            if (appearance.has("textOpacity")) {
                LockAppearanceSettings.setTextOpacity(context, appearance.getInt("textOpacity"))
            }
            if (appearance.has("time24Hour")) {
                LockAppearanceSettings.setTime24Hour(context, appearance.getBoolean("time24Hour"))
            }
            if (appearance.has("showHomeIcon")) {
                LockAppearanceSettings.setShowHomeIcon(context, appearance.getBoolean("showHomeIcon"))
            }
            if (appearance.has("showBatteryPercent")) {
                LockAppearanceSettings.setShowBatteryPercent(
                    context,
                    appearance.getBoolean("showBatteryPercent"),
                )
            }
            if (appearance.has("dotStyle")) {
                val style = runCatching {
                    DotStyle.valueOf(appearance.getString("dotStyle"))
                }.getOrDefault(LockAppearanceSettings.DEFAULT_DOT_STYLE)
                LockAppearanceSettings.setDotStyle(context, style)
            }
            if (appearance.has("iconColorMode")) {
                val mode = runCatching {
                    IconColorMode.valueOf(appearance.getString("iconColorMode"))
                }.getOrDefault(LockAppearanceSettings.DEFAULT_ICON_COLOR_MODE)
                LockAppearanceSettings.setIconColorMode(context, mode)
            }
        }
        json.optJSONObject("behavior")?.let { behavior ->
            if (behavior.has("animationEnabled")) {
                LockBehaviorSettings.setAnimationEnabled(context, behavior.getBoolean("animationEnabled"))
            }
            if (behavior.has("screenOffSeconds")) {
                LockBehaviorSettings.setScreenOffSeconds(context, behavior.getInt("screenOffSeconds"))
            }
            if (behavior.has("hapticTiersEnabled")) {
                LockBehaviorSettings.setHapticTiersEnabled(
                    context,
                    behavior.getBoolean("hapticTiersEnabled"),
                )
            }
            // 1.5.10 renamed the field: a 1.5c backup holds HapticFeedbackConstants, not
            // milliseconds, so it is ignored and the three tiers stay at their new defaults.
            behavior.optJSONArray("hapticTierMs")?.let { array ->
                if (array.length() == 3) {
                    LockBehaviorSettings.setHapticTierMs(
                        context,
                        (0 until 3).map { array.optInt(it) },
                    )
                }
            }
            if (behavior.has("revealPace")) {
                val pace = runCatching {
                    RevealPace.valueOf(behavior.getString("revealPace"))
                }.getOrDefault(LockBehaviorSettings.DEFAULT_REVEAL_PACE)
                LockBehaviorSettings.setRevealPace(context, pace)
            }
        }
        json.optJSONObject("media")?.let { media ->
            if (media.has("enabled")) {
                MediaScreensaverSettingsStore.setEnabled(context, media.getBoolean("enabled"))
            }
            if (media.has("coverSeconds")) {
                MediaScreensaverSettingsStore.setCoverSeconds(context, media.getInt("coverSeconds"))
            }
            if (media.has("startDelaySeconds")) {
                MediaScreensaverSettingsStore.setStartDelaySeconds(
                    context,
                    media.getInt("startDelaySeconds"),
                )
            }
            if (media.has("keepScreenOn")) {
                MediaScreensaverSettingsStore.setKeepScreenOn(context, media.getBoolean("keepScreenOn"))
            }
            if (media.has("blurBackground")) {
                MediaScreensaverSettingsStore.setBlurBackground(
                    context,
                    media.getBoolean("blurBackground"),
                )
            }
            if (media.has("showGameInfo")) {
                MediaScreensaverSettingsStore.setShowGameInfo(context, media.getBoolean("showGameInfo"))
            }
            if (media.has("scanlines")) {
                MediaScreensaverSettingsStore.setScanlines(context, media.getBoolean("scanlines"))
            }
            if (media.has("showLogo")) {
                MediaScreensaverSettingsStore.setShowLogo(context, media.getBoolean("showLogo"))
            }
            if (media.has("volumePercent")) {
                MediaScreensaverSettingsStore.setVolumePercent(context, media.getInt("volumePercent"))
            }
            if (media.has("quietHoursEnabled")) {
                MediaScreensaverSettingsStore.setQuietHoursEnabled(
                    context,
                    media.getBoolean("quietHoursEnabled"),
                )
            }
            if (media.has("quietStartMinutes")) {
                MediaScreensaverSettingsStore.setQuietStartMinutes(
                    context,
                    media.getInt("quietStartMinutes"),
                )
            }
            if (media.has("quietEndMinutes")) {
                MediaScreensaverSettingsStore.setQuietEndMinutes(
                    context,
                    media.getInt("quietEndMinutes"),
                )
            }
            if (media.has("headphonesSkipQuiet")) {
                MediaScreensaverSettingsStore.setHeadphonesSkipQuiet(
                    context,
                    media.getBoolean("headphonesSkipQuiet"),
                )
            }
            if (media.has("playbackMode")) {
                MediaScreensaverSettingsStore.setPlaybackMode(context, playbackModeOf(media))
            } else if (media.has("imagesOnly")) {
                // A 1.5.x file could only say "stills only" or "mixed"; mixed no longer exists
                // and is the mode that flashed, so every old backup restores as stills.
                MediaScreensaverSettingsStore.setPlaybackMode(
                    context,
                    MediaPlaybackMode.IMAGES,
                )
            }
            if (media.has("fitVideo")) {
                MediaScreensaverSettingsStore.setFitVideo(context, media.getBoolean("fitVideo"))
            }
            if (media.has("coverFadeMs")) {
                MediaScreensaverSettingsStore.setCoverFadeMs(context, media.getInt("coverFadeMs"))
            }
            if (media.has("autoOffSeconds")) {
                MediaScreensaverSettingsStore.setAutoOffSeconds(
                    context,
                    media.getInt("autoOffSeconds"),
                )
            }
            if (media.has("showBottomLeftArt")) {
                MediaScreensaverSettingsStore.setShowBottomLeftArt(
                    context,
                    media.getBoolean("showBottomLeftArt"),
                )
            }
            if (media.has("showBottomRightArt")) {
                MediaScreensaverSettingsStore.setShowBottomRightArt(
                    context,
                    media.getBoolean("showBottomRightArt"),
                )
            }
            if (media.has("platformFilter")) {
                MediaScreensaverSettingsStore.setPlatformFilter(
                    context,
                    MediaScreensaverSettingsStore.parsePlatformFilter(
                        media.optString("platformFilter"),
                    ),
                )
            }
            if (media.has("autoScan")) {
                // 1.7.3: older backups have no such key; they import with the default (off).
                MediaScreensaverSettingsStore.setAutoScan(context, media.getBoolean("autoScan"))
            }
            if (media.has("mediaRoot")) {
                // 1.7.4 (003): a backup taken on another device can name a folder that does not
                // exist here; the page then shows the missing path instead of hiding the mismatch.
                MediaScreensaverSettingsStore.setMediaRoot(
                    context,
                    media.optString("mediaRoot"),
                )
            }
            if (media.has("tianmaRoot")) {
                // 1.8.6 follow-up: older backups have no 天马G folder and import with the default.
                MediaScreensaverSettingsStore.setTianmaRoot(
                    context,
                    media.optString("tianmaRoot"),
                )
            }
            // 1.7.5 (004): absent in older backups, which keep the default 100 %.
            if (media.has("logoScalePercent")) {
                MediaScreensaverSettingsStore.setCornerScale(
                    context,
                    MediaCornerItem.LOGO,
                    media.getInt("logoScalePercent"),
                )
            }
            if (media.has("boxArtScalePercent")) {
                MediaScreensaverSettingsStore.setCornerScale(
                    context,
                    MediaCornerItem.BOX_3D,
                    media.getInt("boxArtScalePercent"),
                )
            }
            if (media.has("cartArtScalePercent")) {
                MediaScreensaverSettingsStore.setCornerScale(
                    context,
                    MediaCornerItem.CART,
                    media.getInt("cartArtScalePercent"),
                )
            }
            if (media.has("gameLaunchEnabled")) {
                MediaScreensaverSettingsStore.setGameLaunchEnabled(
                    context,
                    media.getBoolean("gameLaunchEnabled"),
                )
            }
            if (media.has("showCornerArt")) {
                // 1.5.10 backups carried one switch for both props.
                val both = media.getBoolean("showCornerArt")
                if (!media.has("showBottomLeftArt")) {
                    MediaScreensaverSettingsStore.setShowBottomLeftArt(context, both)
                }
                if (!media.has("showBottomRightArt")) {
                    MediaScreensaverSettingsStore.setShowBottomRightArt(context, both)
                }
            }
            if (media.has("cornerTopLeft") ||
                media.has("cornerTopRight") ||
                media.has("cornerBottomLeft") ||
                media.has("cornerBottomRight")
            ) {
                // Applied last: a 1.6.1 file carries both the derived booleans and the real seats.
                MediaScreensaverSettingsStore.setCorners(
                    context,
                    mapOf(
                        MediaCorner.TOP_LEFT to cornerItemOf(
                            media.optString("cornerTopLeft"),
                            MediaCornerItem.NONE,
                        ),
                        MediaCorner.TOP_RIGHT to cornerItemOf(
                            media.optString("cornerTopRight"),
                            MediaCornerItem.NONE,
                        ),
                        MediaCorner.BOTTOM_LEFT to cornerItemOf(
                            media.optString("cornerBottomLeft"),
                            MediaCornerItem.NONE,
                        ),
                        MediaCorner.BOTTOM_RIGHT to cornerItemOf(
                            media.optString("cornerBottomRight"),
                            MediaCornerItem.NONE,
                        ),
                    ),
                )
            }
        }
        val backupExtras = runCatching { parseExtras(json) }.getOrNull()
        if (backupExtras != null) {
            val current = readExtras(context)
            applyExtras(context, current, SettingsBackupExtras.merge(current, backupExtras))
        }
    }

    /** 2.0.0 (ID-139): everything the zip now carries beyond appearance/behavior/media. */
    private fun readExtras(context: Context): BackupExtras {
        val input = KeyMapping.rawState(context)
        return BackupExtras(
            input = BackupInput(input.onboardingDone, input.swapAb, input.rawKeys),
            language = AppLanguage.stored(context),
            theme = ThemeMode.load(context).stored,
            diagnosticsLogEnabled = Diag.isEnabled(context),
            favorites = MediaFavorites.all(context).sorted(),
        )
    }

    /** Reads only well-typed values; missing or malformed fields come back null and keep current. */
    private fun parseExtras(json: JSONObject): BackupExtras {
        val input = json.optJSONObject("input")?.let { obj ->
            val keys = obj.optJSONObject("keys")?.let { map ->
                KeyMapping.roles.mapNotNull { role ->
                    val raw = map.opt(role)
                    if (raw is Int && raw > 0) role to raw else null
                }.toMap()
            }
            BackupInput(
                onboardingDone = obj.opt("onboardingDone") as? Boolean,
                swapAb = obj.opt("swapAb") as? Boolean,
                keys = keys,
            )
        }
        val favorites = json.optJSONObject("favorites")?.let { obj ->
            val array = obj.optJSONArray("ids") ?: return@let null
            val items = (0 until array.length()).map { index -> array.opt(index) as? String }
            if (items.any { it == null }) null else items.filterNotNull()
        }
        return BackupExtras(
            input = input,
            language = json.opt("language") as? String,
            theme = json.opt("theme") as? String,
            diagnosticsLogEnabled = json.optJSONObject("diagnostics")?.opt("logEnabled") as? Boolean,
            favorites = favorites,
        )
    }

    /** Writes only what actually changed, so a 1.9.9 backup touches none of the new prefs. */
    private fun applyExtras(context: Context, current: BackupExtras, merged: BackupExtras) {
        merged.input?.let { input ->
            if (input != current.input) {
                KeyMapping.restoreRaw(
                    context,
                    KeyMapping.RawState(
                        onboardingDone = input.onboardingDone ?: false,
                        swapAb = input.swapAb ?: false,
                        rawKeys = input.keys.orEmpty(),
                    ),
                )
            }
        }
        merged.language?.let { language ->
            if (language != current.language) AppLanguage.saveStored(context, language)
        }
        merged.theme?.let { theme ->
            if (theme != current.theme) ThemeMode.save(context, ThemeMode.parse(theme))
        }
        merged.diagnosticsLogEnabled?.let { enabled ->
            if (enabled != current.diagnosticsLogEnabled) Diag.setEnabled(context, enabled)
        }
        merged.favorites?.let { favorites ->
            if (favorites.toSet() != current.favorites.orEmpty().toSet()) {
                MediaFavorites.replaceAll(context, favorites.toSet())
            }
        }
    }

    private fun applyBackground(context: Context, json: JSONObject, bytes: ByteArray): Boolean {
        val previousUri = LockAppearanceSettings.load(context).backgroundImageUri
        val directory = File(context.filesDir, BACKGROUND_DIRECTORY)
        directory.mkdirs()
        directory.listFiles()?.forEach { it.delete() }
        val file = File(directory, "background" + extensionFor(json.optString("backgroundMime")))
        file.writeBytes(bytes)
        val uri = Uri.fromFile(file).toString()
        LockAppearanceSettings.setBackgroundImageUri(context, uri)
        if (previousUri != null && previousUri != uri && previousUri.startsWith("content://")) {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(previousUri),
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        val metrics = context.resources.displayMetrics
        LockBackgroundImageCache.preload(
            context,
            uri,
            metrics.widthPixels,
            metrics.heightPixels,
            blocking = true,
        )
        return true
    }

    private fun extensionFor(mimeType: String?): String = when (mimeType) {
        "image/png" -> ".png"
        "image/webp" -> ".webp"
        "image/jpeg", "image/jpg" -> ".jpg"
        "image/gif" -> ".gif"
        "image/bmp" -> ".bmp"
        else -> ".img"
    }

    private fun ZipInputStream.readEntryBytes(): ByteArray {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val read = read(chunk)
            if (read < 0) break
            total += read
            if (total > MAX_BACKGROUND_BYTES) throw IOException("Backup entry is too large")
            buffer.write(chunk, 0, read)
        }
        return buffer.toByteArray()
    }
}
