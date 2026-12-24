package com.dongdong.unlock

import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * On-disk snapshot of the merged media library.
 *
 * The directory scan needs ~6 s warm and up to 33 s right after boot, and the only consumer is
 * the wake path, where that latency is pure black screen. The service therefore loads this
 * snapshot on connect so the first lock can start immediately, then refreshes it in the
 * background. Stale entries are safe: a cover that no longer decodes is skipped by
 * showNextMediaClip() and a missing video simply falls back to the still.
 */
internal object MediaClipStore {
    private const val HEADER_NAME = "media-clips"
    // 1.7.1 (038): version 2 adds the displayTitle column.
    // 1.7.3 (027): version 3 adds the cover width/height pair used for same-ratio carousel runs.
    // An older snapshot is rejected and silently rebuilt, which is why the store may drop one
    // without a migration step.
    // 1.8.6 follow-up: the key is now "esde|<tianma>" (both folders), so older snapshots are
// rejected by the header check and rebuilt by one scan.
    private const val HEADER_VERSION = "4"
    private const val MAX_LINES = 50_000

    /** Shared by the service (cold start) and the settings page (first paint + manual scan). */
    const val SNAPSHOT_FILE_NAME = "media_clips.tsv"

    fun encode(rootKey: String, clips: List<MediaClip>): String {
        val builder = StringBuilder(HEADER_NAME)
        builder.append('\t').append(HEADER_VERSION)
        builder.append('\t').append(encodeField(rootKey)).append('\n')
        clips.forEach { clip ->
            builder.append(
                listOf(
                    clip.library,
                    clip.source,
                    clip.system,
                    clip.title,
                    clip.cover.absolutePath,
                    clip.logo?.absolutePath ?: "",
                    clip.box3d?.absolutePath ?: "",
                    clip.physical?.absolutePath ?: "",
                    clip.video?.absolutePath ?: "",
                    clip.displayTitle,
                    clip.width.toString(),
                    clip.height.toString(),
                ).joinToString("\t") { encodeField(it) },
            )
            builder.append('\n')
        }
        return builder.toString()
    }

    /** Returns null when the snapshot is missing, malformed or belongs to another root folder. */
    fun decode(text: String, rootKey: String): List<MediaClip>? {
        val lines = text.split('\n')
        if (lines.size < 2 || lines.size > MAX_LINES) return null
        val header = lines[0].split('\t')
        if (header.size != 3) return null
        if (header[0] != HEADER_NAME || header[1] != HEADER_VERSION) return null
        if (decodeField(header[2]) != rootKey) return null
        val clips = ArrayList<MediaClip>(lines.size - 1)
        lines.forEachIndexed { index, line ->
            if (index == 0 || line.isEmpty()) return@forEachIndexed
            val fields = line.split('\t').map(::decodeField)
            if (fields.size != 12) return null
            val (library, source, system, title, cover) = fields
            if (cover.isEmpty()) return null
            clips.add(
                MediaClip(
                    title = title,
                    system = system,
                    cover = File(cover),
                    logo = fields[5].takeIf { it.isNotEmpty() }?.let(::File),
                    source = source,
                    box3d = fields[6].takeIf { it.isNotEmpty() }?.let(::File),
                    physical = fields[7].takeIf { it.isNotEmpty() }?.let(::File),
                    library = library,
                    video = fields[8].takeIf { it.isNotEmpty() }?.let(::File),
                    displayTitle = fields[9],
                    width = fields[10].toIntOrNull() ?: 0,
                    height = fields[11].toIntOrNull() ?: 0,
                ),
            )
        }
        return clips.ifEmpty { null }
    }

    private fun encodeField(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun decodeField(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (error: IllegalArgumentException) {
        value
    }
}