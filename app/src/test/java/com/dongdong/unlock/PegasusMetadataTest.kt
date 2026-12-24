package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PegasusMetadataTest {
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
    fun readsSingleFilePath() {
        val names = MediaLibrary.parsePegasus(
            sequenceOf("game: 拳皇95 超级混合版", "file: kof95sr3.zip"),
        )
        assertEquals("拳皇95 超级混合版", names["kof95sr3"])
    }

    /** Arcade entries list every variant under an indented `files:` block. */
    @Test
    fun readsFilesBlock() {
        val names = MediaLibrary.parsePegasus(
            sequenceOf(
                "game: 拳皇94",
                "files: ",
                "  kof94.zip",
                "  kof94br.zip",
                "sort-by: 1001",
                "game: 合金弹头2",
                "file: mslug2.zip",
            ),
        )
        assertEquals("拳皇94", names["kof94"])
        assertEquals("拳皇94", names["kof94br"])
        assertEquals("合金弹头2", names["mslug2"])
        assertEquals(3, names.size)
    }

    /** `ignore-files:` is a different key and must not leak into the table. */
    @Test
    fun ignoresOtherIndentedBlocks() {
        val names = MediaLibrary.parsePegasus(
            sequenceOf(
                "ignore-files: ",
                "  neogeo.zip",
                "game: 街头霸王2",
                "file: sf2.zip",
            ),
        )
        assertEquals("街头霸王2", names["sf2"])
        assertTrue(names["neogeo"] == null)
    }

    /** Repeated romsets keep the first readable name. */
    @Test
    fun firstGameNameWins() {
        val names = MediaLibrary.parsePegasus(
            sequenceOf("game: 第一个名字", "file: shared.zip", "game: 第二个名字", "file: shared.zip"),
        )
        assertEquals("第一个名字", names["shared"])
    }

    @Test
    fun missingMetadataIsEmptyAndCached() {
        val missing = File(temporaryFolder.root, "metadata.pegasus.txt")
        assertTrue(MediaLibrary.pegasusNames(missing).isEmpty())

        missing.writeText("game: 重装机兵\nfile: 重装机兵.zip\n")
        assertEquals("重装机兵", MediaLibrary.pegasusNames(missing)["重装机兵"])
    }

    /** ES-DE 与天马G 对同一台机器的写法不同，折叠成同一个键后再查表。 */
    @Test
    fun platformKeysFoldEsdeSpellings() {
        assertEquals("fc", MediaLibrary.platformKey("NES"))
        assertEquals("sfc", MediaLibrary.platformKey("Snes"))
        assertEquals("md", MediaLibrary.platformKey("Mega Drive"))
        assertEquals("gba", MediaLibrary.platformKey("GBA"))
        assertEquals("gba hack", MediaLibrary.platformKey("GBA hack"))
    }

    /** 同名 rom 在两张表里指向不同游戏时按 clip 自己的平台取名，不串台（IDEAS ID-036）。 */
    @Test
    fun sharedZipNameUsesTheClipsOwnPlatform() {
        file(tianmaRoot, "Arcade/metadata.pegasus.txt").writeText("game: 街机版1943\nfile: 1943.zip\n")
        file(tianmaRoot, "GBA/metadata.pegasus.txt").writeText("game: GBA版1943\nfile: 1943.zip\n")
        file(esdeRoot, "gba/covers/1943.png")

        val clip = MediaLibrary.scanAll(esdeRoot, tianmaRoot).single { it.system == "gba" }

        assertEquals("GBA版1943", clip.displayTitle)
    }

    /** 自己的平台没有这条时只接受「全库唯一」的名字；两个平台各说各的就不翻。 */
    @Test
    fun ambiguousNameIsNotGuessed() {
        file(tianmaRoot, "Arcade/metadata.pegasus.txt").writeText("game: 街机版1943\nfile: 1943.zip\n")
        file(tianmaRoot, "FC/metadata.pegasus.txt").writeText("game: FC版1943\nfile: 1943.zip\n")
        file(esdeRoot, "snes/covers/1943.png")

        val clip = MediaLibrary.scanAll(esdeRoot, tianmaRoot).single { it.system == "snes" }

        assertEquals("", clip.displayTitle)
    }

    /** nes → FC 折叠后照样拿得到中文名。 */
    @Test
    fun fallsBackToTheFoldedPlatformTable() {
        file(tianmaRoot, "FC/metadata.pegasus.txt").writeText("game: 重装机兵\nfile: 重装机兵.zip\n")
        file(esdeRoot, "nes/covers/重装机兵.png")

        val clip = MediaLibrary.scanAll(esdeRoot, tianmaRoot).single { it.system == "nes" }

        assertEquals("重装机兵", clip.displayTitle)
    }
}
