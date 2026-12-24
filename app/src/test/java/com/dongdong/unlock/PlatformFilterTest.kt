package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 1.8.6 (079): the platform filter became namespaced (`tianma:FC` / `esde:snes` / `lib:*`) so the
 * two libraries cannot collide on names like `Snes` vs `snes`. These tests pin the rules the
 * picker, the scan and the lock screen all share.
 */
class PlatformFilterTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun clip(system: String, library: String = MediaLibrary.LIBRARY_TIANMA): MediaClip {
        val cover = File(temporaryFolder.root, "$library/$system/cover.png")
        cover.parentFile?.mkdirs()
        cover.writeBytes(byteArrayOf(1))
        return MediaClip(title = system, system = system, cover = cover, logo = null, source = "covers", library = library)
    }

    @Test
    fun emptyFilterKeepsEveryClip() {
        val clips = listOf(clip("FC"), clip("Snes", MediaLibrary.LIBRARY_ESDE))
        assertTrue(clips.all { MediaLibrary.matchesFilter(it, emptySet()) })
    }

    @Test
    fun libraryWildcardCoversNewSystems() {
        val filter = setOf("tianma:*")
        assertTrue(MediaLibrary.matchesFilter(clip("FC"), filter))
        assertTrue(MediaLibrary.matchesFilter(clip("GBA hack"), filter))
        assertFalse(MediaLibrary.matchesFilter(clip("snes", MediaLibrary.LIBRARY_ESDE), filter))
    }

    @Test
    fun systemTokensAreExactAndCaseSensitive() {
        val filter = setOf("tianma:Snes", "esde:snes")
        assertTrue(MediaLibrary.matchesFilter(clip("Snes"), filter))
        assertTrue(MediaLibrary.matchesFilter(clip("snes", MediaLibrary.LIBRARY_ESDE), filter))
        assertFalse(MediaLibrary.matchesFilter(clip("Snes", MediaLibrary.LIBRARY_ESDE), filter))
        assertFalse(MediaLibrary.matchesFilter(clip("FC"), filter))
    }

    @Test
    fun upgradeKeepsOldBareNamesAndMapsTheEsdeToken() {
        assertEquals("tianma:GBA hack", MediaScreensaverSettingsStore.upgradeToken("GBA hack"))
        assertEquals("esde:*", MediaScreensaverSettingsStore.upgradeToken("esde"))
        assertEquals("tianma:FC", MediaScreensaverSettingsStore.upgradeToken("tianma:FC"))
    }

    @Test
    fun parseUpgradesStoredLegacyValue() {
        val parsed = MediaScreensaverSettingsStore.parsePlatformFilter("esde,GBA hack,FC")
        assertEquals(setOf("esde:*", "tianma:GBA hack", "tianma:FC"), parsed)
    }

    @Test
    fun esdeSystemsOnlyListsFoldersWithMedia() {
        val root = File(temporaryFolder.root, "ES-DE/downloaded_media")
        File(root, "gba/covers").mkdirs()
        File(root, "snes/videos").mkdirs()
        File(root, "empty").mkdirs()
        assertEquals(listOf("gba", "snes"), MediaLibrary.esdeSystems(root))
    }

    /**
     * 1.8.6 fix (user 2026-11-22): detection must count every folder the lock screen can draw
     * with, not just `covers` / `videos`. A library that ships only screenshots or physicalmedia
     * used to be rejected.
     */
    @Test
    fun esdeStructureAcceptsAnySourceFolder() {
        val root = File(temporaryFolder.root, "ES-DE/downloaded_media")
        File(root, "gba/screenshots").mkdirs()
        File(root, "snes/physicalmedia").mkdirs()
        File(root, "gb/logos").mkdirs()
        File(root, "empty").mkdirs()

        val check = MediaLibrary.looksLikeEsde(root)
        assertTrue(check.ok)
        assertEquals(3, check.platformCount)
        assertEquals(listOf("gb", "gba", "snes"), MediaLibrary.esdeSystems(root))
    }

    /** 1.8.6 fix: one platform with media is a legitimate 天马G root (the ">= 2" guard was wrong). */
    @Test
    fun tianmaStructureAcceptsSinglePlatform() {
        val root = File(temporaryFolder.root, "Roms")
        val game = File(root, "FC/media/1943")
        game.mkdirs()
        File(game, "boxfront.png").writeBytes(byteArrayOf(1))

        val check = MediaLibrary.looksLikeTianma(root)
        assertTrue(check.ok)
        assertEquals(1, check.platformCount)
    }

    /** Picking a platform folder instead of the root still fails: its children are game folders. */
    @Test
    fun tianmaStructureRejectsPlatformFolder() {
        val platform = File(temporaryFolder.root, "Roms/FC")
        val game = File(platform, "media/1943")
        game.mkdirs()
        File(game, "boxfront.png").writeBytes(byteArrayOf(1))

        assertFalse(MediaLibrary.looksLikeTianma(platform).ok)
    }

    /** A real install keeps the media in `ES-DE/downloaded_media`; picking `ES-DE` must still work. */
    @Test
    fun esdeStructureAcceptsPickedParentFolder() {
        val parent = File(temporaryFolder.root, "ES-DE")
        val system = File(parent, "downloaded_media/gba/screenshots")
        system.mkdirs()
        File(system, "Mario.png").writeBytes(byteArrayOf(1))

        assertEquals(1, MediaLibrary.looksLikeEsde(parent).platformCount)
        assertEquals(listOf("gba"), MediaLibrary.esdeSystems(parent))
        assertEquals(1, MediaLibrary.scan(parent).size)
    }

    @Test
    fun scanHonoursNamespacedFilter() {
        val root = File(temporaryFolder.root, "ES-DE/downloaded_media")
        // 天马G keeps one folder per game under <platform>/media; ES-DE mirrors the media type.
        val fc = File(File(temporaryFolder.root, "Roms"), "FC/media/1943")
        fc.mkdirs()
        File(fc, "boxfront.png").writeBytes(byteArrayOf(1))
        val gba = File(root, "gba/covers")
        gba.mkdirs()
        File(gba, "Mario.png").writeBytes(byteArrayOf(1))

        val tianmaRoot = File(temporaryFolder.root, "Roms")
        val onlyTianma = MediaLibrary.scanAll(
            root = root,
            tianma = tianmaRoot,
            platforms = setOf("tianma:FC"),
        )
        assertEquals(listOf("1943"), onlyTianma.map { it.title })

        val onlyEsde = MediaLibrary.scanAll(
            root = root,
            tianma = tianmaRoot,
            platforms = setOf("esde:gba"),
        )
        assertEquals(listOf("Mario"), onlyEsde.map { it.title })

        val empty = MediaLibrary.scanAll(
            root = root,
            tianma = tianmaRoot,
            platforms = setOf("tianma:SFC"),
        )
        assertTrue(empty.isEmpty())
    }
}
