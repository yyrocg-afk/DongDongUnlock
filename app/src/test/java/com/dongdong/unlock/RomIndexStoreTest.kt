package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RomIndexStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun sampleIndex(): RomIndex {
        val esdeKey = ClipKey(MediaLibrary.LIBRARY_ESDE, "gba", RomIndex.normalizeTitle("口袋妖怪 叶绿"))
        val tianmaKey = ClipKey(MediaLibrary.LIBRARY_TIANMA, "GBA", RomIndex.normalizeTitle("100% [2]+测试"))
        return RomIndex(
            mapOf(
                esdeKey to LaunchPlan(esdeKey, "/storage/emulated/0/ROMs/GBA/口袋妖怪 叶绿.zip"),
                tianmaKey to LaunchPlan(tianmaKey, "/storage/emulated/0/Roms/GBA/100% [2]+测试.zip"),
            ),
            RomIndexStats(esdeMapped = 1, tianmaMapped = 1),
        )
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val index = sampleIndex()
        val text = RomIndexStore.encode("esde|roms|tianma|app", index)
        val decoded = RomIndexStore.decode(text, "esde|roms|tianma|app")
        assertNotNull(decoded)
        assertEquals(index.size, decoded!!.size)
        assertEquals(
            "/storage/emulated/0/ROMs/GBA/口袋妖怪 叶绿.zip",
            decoded.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "口袋妖怪 叶绿")?.romPath,
        )
        assertEquals(
            "/storage/emulated/0/Roms/GBA/100% [2]+测试.zip",
            decoded.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", "100% [2]+测试")?.romPath,
        )
    }

    @Test
    fun emptyIndexRoundTrips() {
        val text = RomIndexStore.encode("k", RomIndex.EMPTY)
        val decoded = RomIndexStore.decode(text, "k")
        assertNotNull(decoded)
        assertEquals(0, decoded!!.size)
    }

    @Test
    fun versionMismatchIsRejected() {
        val text = RomIndexStore.encode("k", sampleIndex()).replaceFirst("rom-index\t1", "rom-index\t2")
        assertNull(RomIndexStore.decode(text, "k"))
    }

    @Test
    fun rootKeyMismatchIsRejected() {
        val text = RomIndexStore.encode("old-key", sampleIndex())
        assertNull(RomIndexStore.decode(text, "new-key"))
    }

    @Test
    fun malformedRowsAreRejected() {
        val broken = "rom-index\t1\tk\nonly-two\tfields\n"
        assertNull(RomIndexStore.decode(broken, "k"))
        val emptyField = "rom-index\t1\tk\tesde\tgba\t\tpath\n"
        assertNull(RomIndexStore.decode(emptyField, "k"))
    }

    @Test
    fun persistWritesReplaceableSnapshot() {
        val dir = temporaryFolder.root
        val index = sampleIndex()
        assertEquals(true, RomIndexStore.persist(dir, "k", index))
        val file = RomIndexStore.file(dir)
        assertEquals(RomIndexStore.FILE_NAME, file.name)
        val decoded = RomIndexStore.decode(file.readText(), "k")
        assertNotNull(decoded)
        assertEquals(index.size, decoded!!.size)

        val empty = RomIndex.EMPTY
        assertEquals(true, RomIndexStore.persist(dir, "k2", empty))
        assertEquals(0, RomIndexStore.decode(file.readText(), "k2")?.size)
        assertNull(RomIndexStore.decode(file.readText(), "k"))
    }
}
