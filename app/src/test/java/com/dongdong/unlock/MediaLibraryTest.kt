package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MediaLibraryTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val root: File
        get() = File(temporaryFolder.root, "ES-DE/downloaded_media")

    private fun image(relativePath: String): File {
        val file = File(root, relativePath)
        file.parentFile?.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3))
        return file
    }

    @Test
    fun screenshotsWinOverBoxArt() {
        // ES-DE covers already show the game logo, which the lock screen also draws in the
        // corner, so the in-game screenshot is the preferred full-screen artwork.
        image("gba/covers/Mario.png")
        image("gba/titlescreens/Mario.png")
        image("gba/fanart/Mario.png")
        image("gba/screenshots/Mario.png")

        val clips = MediaLibrary.scan(root)

        assertEquals(1, clips.size)
        assertEquals("screenshots", clips.single().source)
        assertEquals("Mario", clips.single().title)
        assertEquals("gba", clips.single().system)
        assertFalse(MediaLibrary.usedFallback(clips))
    }

    @Test
    fun gamesFallBackInPriorityOrder() {
        image("gba/backcovers/Knuckles.png")
        image("gba/covers/Luigi.png")
        image("gba/fanart/Sonic.png")
        image("gba/titlescreens/Zelda.png")
        image("gba/screenshots/Tails.png")

        val clips = MediaLibrary.scan(root)

        assertEquals(
            listOf(
                "Tails" to "screenshots",
                "Sonic" to "fanart",
                "Zelda" to "titlescreens",
                "Luigi" to MediaLibrary.SOURCE_COVERS,
                "Knuckles" to "backcovers",
            ),
            clips.map { it.title to it.source },
        )
        assertTrue(MediaLibrary.usedFallback(clips))
        assertEquals(
            "backcovers 1 · covers 1 · fanart 1 · screenshots 1 · titlescreens 1",
            MediaLibrary.sourceBreakdown(clips),
        )
    }

    @Test
    fun boxArtStillWinsOverBackCovers() {
        image("snes/covers/Metroid.png")
        image("snes/backcovers/Metroid.png")

        val clips = MediaLibrary.scan(root)

        assertEquals(MediaLibrary.SOURCE_COVERS, clips.single().source)
        assertTrue(MediaLibrary.usedFallback(clips))
    }

    @Test
    fun threeDimensionalFoldersAreNeverUsedAsCovers() {
        image("gba/3dboxes/Mario.png")
        image("gba/miximages/Mario.png")
        image("gba/physicalmedia/Mario.png")

        assertTrue(MediaLibrary.scan(root).isEmpty())
    }

    @Test
    fun fallbackDoesNotDuplicateGamesThatHaveBothArtworks() {
        image("snes/fanart/Metroid.png")
        image("snes/titlescreens/Metroid.png")
        image("snes/covers/Metroid.png")

        val clips = MediaLibrary.scan(root)

        assertEquals(1, clips.size)
        assertEquals("fanart", clips.single().source)
    }

    @Test
    fun marqueesProvideLogosWhenLogosFolderIsMissing() {
        image("gba/fanart/Mario.png")
        image("gba/marquees/Mario.png")
        image("gba/covers/Kirby.png")

        val clips = MediaLibrary.scan(root).associateBy { it.title }

        assertEquals("Mario.png", clips.getValue("Mario").logo?.name)
        assertEquals(null, clips.getValue("Kirby").logo)
    }

    @Test
    fun nonImageFilesAndVideoFoldersAreIgnored() {
        image("gba/covers/Mario.png")
        image("gba/covers/readme.txt")
        image("gba/videos/Mario.mp4")

        val clips = MediaLibrary.scan(root)

        assertEquals(listOf("Mario"), clips.map { it.title })
    }

    @Test
    fun missingRootProducesEmptyLibrary() {
        val clips = MediaLibrary.scan(File(temporaryFolder.root, "nope"))

        assertTrue(clips.isEmpty())
        assertFalse(MediaLibrary.usedFallback(clips))
    }

    @Test
    fun systemsAreSortedAndHiddenFoldersSkipped() {
        image("snes/covers/B.png")
        image("gba/covers/A.png")
        image(".cache/covers/Hidden.png")

        val clips = MediaLibrary.scan(root)

        assertEquals(listOf("gba", "snes"), clips.map { it.system })
    }
}
