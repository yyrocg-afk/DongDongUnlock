package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 1.8.9 (078 data tier): the folder checks decide whether a pick is accepted at all, so each
 * accepted and each rejected shape from the real device gets a case here.
 */
class MediaLibraryStructureTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun dir(root: File, relativePath: String): File {
        val file = File(root, relativePath)
        file.mkdirs()
        return file
    }

    private val esdeRoot: File get() = File(temporaryFolder.root, "ES-DE")

    private val mediaRoot: File get() = File(esdeRoot, "downloaded_media")

    private val tianmaRoot: File get() = File(temporaryFolder.root, "Roms")

    @Test
    fun esdeAcceptsCoversFolder() {
        dir(mediaRoot, "gba/covers")
        assertTrue(MediaLibrary.looksLikeEsde(mediaRoot).ok)
    }

    @Test
    fun esdeAcceptsScreenshotsOnly() {
        dir(mediaRoot, "snes/screenshots")
        val check = MediaLibrary.looksLikeEsde(mediaRoot)
        assertTrue(check.ok)
        assertEquals(1, check.platformCount)
    }

    @Test
    fun esdeAcceptsPhysicalMediaOnly() {
        dir(mediaRoot, "gba/physicalmedia")
        assertTrue(MediaLibrary.looksLikeEsde(mediaRoot).ok)
    }

    @Test
    fun esdeAcceptsTheParentOfDownloadedMedia() {
        dir(mediaRoot, "gba/covers")
        val check = MediaLibrary.looksLikeEsde(esdeRoot)
        assertTrue(check.ok)
        assertEquals(1, check.platformCount)
    }

    @Test
    fun esdeRejectsAPlatformFolder() {
        dir(mediaRoot, "gba/covers")
        assertFalse(MediaLibrary.looksLikeEsde(dir(mediaRoot, "gba")).ok)
    }

    @Test
    fun esdeRejectsAnEmptyFolder() {
        val empty = dir(temporaryFolder.root, "empty")
        assertFalse(MediaLibrary.looksLikeEsde(empty).ok)
    }

    @Test
    fun esdeSystemsAreSortedAndSkipHidden() {
        dir(mediaRoot, "snes/covers")
        dir(mediaRoot, "gba/covers")
        dir(mediaRoot, ".stfolder/covers")
        assertEquals(listOf("gba", "snes"), MediaLibrary.esdeSystems(mediaRoot))
    }

    @Test
    fun esdeRootResolvesDownloadedMedia() {
        dir(mediaRoot, "gba/covers")
        assertEquals(mediaRoot, MediaLibrary.esdeRoot(esdeRoot))
    }

    @Test
    fun esdeRootKeepsAMediaRootAsIs() {
        dir(mediaRoot, "gba/covers")
        assertEquals(mediaRoot, MediaLibrary.esdeRoot(mediaRoot))
    }

    @Test
    fun tianmaAcceptsASinglePlatform() {
        dir(tianmaRoot, "FC/media/1943")
        val check = MediaLibrary.looksLikeTianma(tianmaRoot)
        assertTrue(check.ok)
        assertEquals(1, check.platformCount)
    }

    @Test
    fun tianmaAcceptsGroupedPlatforms() {
        dir(tianmaRoot, "Arcade/FBNEO/media")
        dir(tianmaRoot, "FC/media")
        assertTrue(MediaLibrary.looksLikeTianma(tianmaRoot).ok)
        assertEquals(2, MediaLibrary.looksLikeTianma(tianmaRoot).platformCount)
    }

    @Test
    fun tianmaRejectsAPlatformFolder() {
        dir(tianmaRoot, "FC/media/1943")
        assertFalse(MediaLibrary.looksLikeTianma(dir(tianmaRoot, "FC")).ok)
    }

    @Test
    fun tianmaRejectsAnEmptyFolder() {
        val empty = dir(temporaryFolder.root, "RomsEmpty")
        assertFalse(MediaLibrary.looksLikeTianma(empty).ok)
    }

    @Test
    fun esdeAndTianmaShapesAreExclusive() {
        dir(mediaRoot, "gba/covers")
        dir(tianmaRoot, "FC/media")
        assertFalse(MediaLibrary.looksLikeEsde(tianmaRoot).ok)
        assertFalse(MediaLibrary.looksLikeTianma(mediaRoot).ok)
    }
}
