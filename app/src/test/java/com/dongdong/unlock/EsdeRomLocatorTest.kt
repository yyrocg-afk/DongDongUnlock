package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EsdeRomLocatorTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun appDataDirGoesUpFromDownloadedMedia() {
        val esde = File(temporaryFolder.root, "ES-DE")
        File(esde, "gamelists").mkdirs()
        val mediaRoot = File(esde, "downloaded_media").apply { mkdirs() }
        val appData = EsdeRomLocator.appDataDir(mediaRoot, File(temporaryFolder.root, "default"))
        assertEquals(esde.canonicalPath, appData?.canonicalPath)
    }

    @Test
    fun appDataDirAcceptsRootWithSettings() {
        val root = File(temporaryFolder.root, "picked").apply { mkdirs() }
        File(root, "settings").mkdirs()
        val appData = EsdeRomLocator.appDataDir(root, File(temporaryFolder.root, "default"))
        assertEquals(root.canonicalPath, appData?.canonicalPath)
    }

    @Test
    fun appDataDirFallsBackToDefaultWhenPickedHasNoData() {
        val picked = File(temporaryFolder.root, "empty").apply { mkdirs() }
        val default = File(temporaryFolder.root, "default")
        File(default, "gamelists").mkdirs()
        val appData = EsdeRomLocator.appDataDir(picked, default)
        assertEquals(default.canonicalPath, appData?.canonicalPath)
    }

    @Test
    fun appDataDirNullWhenNothingExists() {
        val picked = File(temporaryFolder.root, "empty").apply { mkdirs() }
        val default = File(temporaryFolder.root, "default-missing")
        assertNull(EsdeRomLocator.appDataDir(picked, default))
    }

    @Test
    fun parsesRomDirectoryFromSettings() {
        val settings = File(temporaryFolder.root, "es_settings.xml")
        settings.writeText(
            "<?xml version=\"1.0\"?><config>" +
                "<string name=\"ROMDirectory\" value=\"/storage/emulated/0/ROMs\" />" +
                "<string name=\"Other\" value=\"x\" /></config>",
        )
        assertEquals("/storage/emulated/0/ROMs", EsdeRomLocator.parseRomDirectory(settings))
    }

    @Test
    fun brokenOrMissingSettingsReturnNull() {
        val broken = File(temporaryFolder.root, "broken.xml")
        broken.writeText("<config><string name=\"ROMDirectory\"")
        assertNull(EsdeRomLocator.parseRomDirectory(broken))
        assertNull(EsdeRomLocator.parseRomDirectory(File(temporaryFolder.root, "missing.xml")))
    }

    @Test
    fun romRootUsesExistingAbsoluteDirectory() {
        val appData = File(temporaryFolder.root, "ES-DE")
        File(appData, "settings").mkdirs()
        val custom = File(temporaryFolder.root, "CustomRoms").apply { mkdirs() }
        File(appData, "settings/es_settings.xml").writeText(
            "<config><string name=\"ROMDirectory\" value=\"${custom.absolutePath}\" /></config>",
        )
        val root = EsdeRomLocator.romRoot(appData, File(temporaryFolder.root, "fallback"))
        assertEquals(custom.canonicalPath, root?.canonicalPath)
    }

    @Test
    fun romRootFallsBackOnWindowsPathEmptyMissingOrNonDirectory() {
        val appData = File(temporaryFolder.root, "ES-DE")
        File(appData, "settings").mkdirs()
        val fallback = File(temporaryFolder.root, "ROMs").apply { mkdirs() }
        val settings = File(appData, "settings/es_settings.xml")
        val notDirectory = File(temporaryFolder.root, "afile").apply { writeText("x") }

        listOf(
            "Z:\\Games\\整合包\\Roms",
            "",
            File(temporaryFolder.root, "missing-dir").absolutePath,
            notDirectory.absolutePath,
        ).forEach { configured ->
            settings.writeText(
                "<config><string name=\"ROMDirectory\" value=\"$configured\" /></config>",
            )
            val root = EsdeRomLocator.romRoot(appData, fallback)
            assertEquals("configured=$configured", fallback.canonicalPath, root?.canonicalPath)
        }
    }

    @Test
    fun romRootNullWhenFallbackMissing() {
        val appData = File(temporaryFolder.root, "ES-DE").apply { mkdirs() }
        assertNull(EsdeRomLocator.romRoot(appData, File(temporaryFolder.root, "missing")))
    }

    @Test
    fun romRootFallsBackToExternalSdVolumeWhenInternalMissing() {
        val appData = File(temporaryFolder.root, "ES-DE")
        File(appData, "settings").mkdirs()
        File(appData, "settings/es_settings.xml").writeText(
            "<config><string name=\"ROMDirectory\" value=\"G:\\ES-DE\\ROMs\\\" /></config>",
        )
        val storage = File(temporaryFolder.root, "storage")
        File(storage, "emulated/0/ROMs").mkdirs()
        val sdGba = File(storage, "8074-D693/Roms/gba").apply { mkdirs() }
        File(storage, "self").mkdirs()

        val root = EsdeRomLocator.romRoot(
            appDataDir = appData,
            defaultRomRoot = File(storage, "emulated/0/ROMs"),
            storageRoot = storage,
            system = "gba",
        )
        assertEquals(File(storage, "8074-D693/Roms").canonicalPath, root?.canonicalPath)
        assertEquals(sdGba.canonicalPath, EsdeRomLocator.resolveSystemDir(root!!, "gba")?.canonicalPath)
    }

    @Test
    fun romRootPrefersVolumeContainingRequestedSystem() {
        val appData = File(temporaryFolder.root, "ES-DE").apply { mkdirs() }
        val storage = File(temporaryFolder.root, "storage")
        val withGba = File(storage, "8074-D693/Roms/gba").apply { mkdirs() }
        val internal = File(storage, "emulated/0/ROMs").apply { mkdirs() }

        val root = EsdeRomLocator.romRoot(
            appDataDir = appData,
            defaultRomRoot = internal,
            storageRoot = storage,
            system = "gba",
        )
        assertEquals(withGba.parentFile?.canonicalPath, root?.canonicalPath)
        // 没有 system 约束时保持旧回退顺序：内部默认根优先。
        val plain = EsdeRomLocator.romRoot(appData, internal, storage)
        assertEquals(internal.canonicalPath, plain?.canonicalPath)
    }

    @Test
    fun resolveSystemDirExactThenCaseInsensitive() {
        val romRoot = File(temporaryFolder.root, "ROMs")
        val upper = File(romRoot, "GBA").apply { mkdirs() }
        assertEquals(upper.canonicalPath, EsdeRomLocator.resolveSystemDir(romRoot, "gba")?.canonicalPath)

        val exact = File(romRoot, "gba").apply { mkdirs() }
        assertEquals(exact.canonicalPath, EsdeRomLocator.resolveSystemDir(romRoot, "gba")?.canonicalPath)
        assertNull(EsdeRomLocator.resolveSystemDir(romRoot, "snes"))
    }
}
