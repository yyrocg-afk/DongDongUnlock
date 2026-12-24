package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TianmaMediaLibraryTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    /** 天马G root: /sdcard/Roms. */
    private val tianmaRoot: File
        get() = File(temporaryFolder.root, "Roms")

    private val esdeRoot: File
        get() = File(temporaryFolder.root, "ES-DE/downloaded_media")

    private fun file(root: File, relativePath: String): File {
        val file = File(root, relativePath)
        file.parentFile?.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3))
        return file
    }

    @Test
    fun readsBoxfrontLogoAndVideoPerGame() {
        // 天马G keeps one folder per game instead of one folder per media type.
        file(tianmaRoot, "GBA/media/游戏甲/boxfront.png")
        file(tianmaRoot, "GBA/media/游戏甲/logo.png")
        file(tianmaRoot, "GBA/media/游戏甲/video.mp4")

        val clip = MediaLibrary.scanTianma(tianmaRoot).single()

        assertEquals("游戏甲", clip.title)
        assertEquals("GBA", clip.system)
        assertEquals(MediaLibrary.LIBRARY_TIANMA, clip.library)
        assertEquals("boxfront.png", clip.cover.name)
        assertEquals("logo.png", clip.logo?.name)
        assertEquals("video.mp4", clip.video?.name)
    }

    @Test
    fun fallsBackToMiniBoxfront() {
        file(tianmaRoot, "SFC/media/游戏乙/mini_boxfront.jpg")

        assertEquals("mini_boxfront.jpg", MediaLibrary.scanTianma(tianmaRoot).single().cover.name)
    }

    @Test
    fun skipsGamesWithoutCover() {
        // A video alone has nothing to draw in the still-image carousel.
        file(tianmaRoot, "MD/media/只有视频/video.mp4")

        assertTrue(MediaLibrary.scanTianma(tianmaRoot).isEmpty())
    }

    @Test
    fun missingRootIsEmpty() {
        assertTrue(MediaLibrary.scanTianma(File(temporaryFolder.root, "nope")).isEmpty())
    }

    @Test
    fun readsEsdeVideoNextToTheCover() {
        // ES-DE keeps clips in <system>/videos, keyed by the same game name as the cover.
        file(esdeRoot, "gba/covers/Mario.png")
        file(esdeRoot, "gba/videos/Mario.mp4")

        assertEquals("Mario.mp4", MediaLibrary.scan(esdeRoot).single().video?.name)
    }

    @Test
    fun esdeClipWithoutVideoKeepsTheStillCover() {
        file(esdeRoot, "snes/covers/Zelda.png")

        assertTrue(MediaLibrary.scan(esdeRoot).single().video == null)
    }

    @Test
    fun keepsBothLibrariesWhenTheyShareAGame() {
        file(esdeRoot, "gba/screenshots/Mario.png")
        file(tianmaRoot, "GBA/media/Mario/boxfront.png")
        file(tianmaRoot, "GBA/media/Mario/video.mp4")
        file(tianmaRoot, "FC/media/Contra/boxfront.png")

        val clips = MediaLibrary.scanAll(esdeRoot, tianmaRoot)

        // 1.8.6 (user decision C): no cross-library de-duplication — both entries stay, and the
        // per-library platform filter is what narrows the carousel.
        assertEquals(
            listOf(
                "Mario" to MediaLibrary.LIBRARY_ESDE,
                "Contra" to MediaLibrary.LIBRARY_TIANMA,
                "Mario" to MediaLibrary.LIBRARY_TIANMA,
            ),
            clips.map { it.title to it.library },
        )
        assertEquals("video.mp4", clips.last().video?.name)
    }

    @Test
    fun readsGroupedArcadeMedia() {
        // 天马G 街机在平台和 media 之间多一层分组文件夹（FBNEO MSLUG 等）。
        file(tianmaRoot, "Arcade/FBNEO MSLUG/media/mslug/boxFront.jpg")
        file(tianmaRoot, "Arcade/FBNEO MSLUG/media/mslug/video.mp4")
        file(tianmaRoot, "Arcade/FBNEO KOF/media/kof98/boxFront.jpg")
        file(tianmaRoot, "FC/media/Contra/boxfront.png")

        val clips = MediaLibrary.scanTianma(tianmaRoot)

        assertEquals(
            setOf("Contra" to "FC", "kof98" to "Arcade", "mslug" to "Arcade"),
            clips.map { it.title to it.system }.toSet(),
        )
        assertEquals("video.mp4", clips.first { it.title == "mslug" }.video?.name)
    }
}
