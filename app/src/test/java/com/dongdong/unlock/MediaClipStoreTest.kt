package com.dongdong.unlock

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaClipStoreTest {
    // Host-absolute so File equality survives the round trip on any OS.
    private val root = File("/storage/emulated/0/ES-DE").absolutePath

    private fun media(vararg parts: String): File = File(root, parts.joinToString("/"))

    private fun clip(
        title: String,
        withVideo: Boolean = true,
        displayTitle: String = "",
        width: Int = 0,
        height: Int = 0,
    ) = MediaClip(
        title = title,
        system = "gba",
        displayTitle = displayTitle,
        width = width,
        height = height,
        cover = media("gba", "screenshots", "$title.png"),
        logo = media("gba", "logos", "$title.svg"),
        source = "screenshots",
        box3d = media("gba", "3dboxes", "$title.png"),
        physical = null,
        library = MediaLibrary.LIBRARY_ESDE,
        video = if (withVideo) media("gba", "videos", "$title.mp4") else null,
    )

    @Test
    fun roundTripsEveryField() {
        val clips = listOf(clip("Metroid Fusion"), clip("Golden Sun", withVideo = false))
        val decoded = MediaClipStore.decode(MediaClipStore.encode(root, clips), root)
        assertEquals(clips, decoded)
    }

    @Test
    fun keepsTitlesWithSeparatorsAndUnicode() {
        val titles = listOf("口袋妖怪 绿宝石\t特别版", "A/B %20 C")
        val clips = titles.map { clip(it) }
        val decoded = MediaClipStore.decode(MediaClipStore.encode(root, clips), root)
        assertEquals(titles, decoded?.map { it.title })
    }

    @Test
    fun roundTripsTheChineseDisplayTitle() {
        // 1.7.1 (038): 天马G keeps the readable game name in metadata.pegasus.txt; the lock screen
        // shows it after a cold start, so it has to travel through the snapshot as well.
        val clips = listOf(clip("1943 - The Battle of Midway", displayTitle = "1943 中途岛海战"))
        val decoded = MediaClipStore.decode(MediaClipStore.encode(root, clips), root)
        assertEquals("1943 中途岛海战", decoded?.first()?.displayTitle)
        assertEquals(clips, decoded)
    }

    @Test
    fun roundTripsCoverDimensions() {
        // 1.7.3 (027): the carousel groups stills by aspect ratio, so the snapshot carries the
        // real cover size across a cold start.
        val clips = listOf(
            clip("Rayman", width = 720, height = 480),
            clip("Aladdin", width = 1280, height = 720),
        )
        val decoded = MediaClipStore.decode(MediaClipStore.encode(root, clips), root)
        assertEquals(clips, decoded)
        assertEquals(1280, decoded?.get(1)?.width)
        assertEquals(720, decoded?.get(1)?.height)
    }

    @Test
    fun rejectsOlderSnapshots() {
        // A version 1 (no displayTitle), 2 (no width/height) or 3 (one shared folder) snapshot is rebuilt
        // than migrated: the walk is cheap and the store may drop a format.
        val text = MediaClipStore.encode(root, listOf(clip("Metroid Fusion")))
        assertNull(MediaClipStore.decode(text.replaceFirst("media-clips\t4\t", "media-clips\t1\t"), root))
        assertNull(MediaClipStore.decode(text.replaceFirst("media-clips\t4\t", "media-clips\t2\t"), root))
        // 1.8.6 follow-up: version 3 keyed the snapshot by the ES-DE folder only.
        assertNull(MediaClipStore.decode(text.replaceFirst("media-clips\t4\t", "media-clips\t3\t"), root))
    }

    @Test
    fun rejectsSnapshotOfAnotherRoot() {
        val text = MediaClipStore.encode(root, listOf(clip("Metroid Fusion")))
        assertNull(MediaClipStore.decode(text, File(root, "Other").absolutePath))
    }

    @Test
    fun rejectsTruncatedLine() {
        val text = MediaClipStore.encode(root, listOf(clip("Metroid Fusion")))
        val broken = text.substringBeforeLast('\t')
        assertNull(MediaClipStore.decode(broken, root))
    }

    @Test
    fun rejectsForeignOrEmptyPayload() {
        assertNull(MediaClipStore.decode("", root))
        assertNull(MediaClipStore.decode("something else\nmore", root))
        assertNull(MediaClipStore.decode(MediaClipStore.encode(root, emptyList()), root))
    }

    @Test
    fun emptyOptionalFieldsDecodeToNull() {
        val text = MediaClipStore.encode(root, listOf(clip("Bare", withVideo = false)))
        val decoded = MediaClipStore.decode(text, root)
        assertEquals(1, decoded?.size)
        assertTrue(decoded!!.first().video == null)
        assertTrue(decoded.first().physical == null)
    }
}