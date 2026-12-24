package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

/** 1.8.9 (085): the gamelist parser has to survive whatever ES-DE leaves on disk. */
class EsdeGamelistTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun gamelist(body: String, name: String = "gamelist.xml"): File {
        val file = File(temporaryFolder.root, name)
        file.writeText(
            "<?xml version=\"1.0\"?>\n<gameList>\n$body\n</gameList>\n",
            Charsets.UTF_8,
        )
        return file
    }

    @Test
    fun readsNamesForGames() {
        val file = gamelist(
            """
            <game>
              <path>./Super Metroid (Japan).zip</path>
              <name>超级银河战士</name>
            </game>
            <game>
              <path>./Contra (USA).zip</path>
              <name>魂斗罗</name>
            </game>
            """.trimIndent(),
        )
        assertEquals(
            mapOf("super metroid (japan)" to "超级银河战士", "contra (usa)" to "魂斗罗"),
            EsdeGamelist.names(file),
        )
    }

    @Test
    fun ignoresFolders() {
        val file = gamelist(
            """
            <folder>
              <path>./GBA</path>
              <name>Game Boy Advance</name>
            </folder>
            <game>
              <path>./GBA/Game.zip</path>
              <name>游戏</name>
            </game>
            """.trimIndent(),
        )
        assertEquals(mapOf("game" to "游戏"), EsdeGamelist.names(file))
    }

    @Test
    fun skipsEntriesWithoutName() {
        val file = gamelist(
            """
            <game>
              <path>./NoName.zip</path>
            </game>
            <game>
              <path>./EmptyName.zip</path>
              <name>   </name>
            </game>
            <game>
              <path>./Named.zip</path>
              <name>有名字</name>
            </game>
            """.trimIndent(),
        )
        assertEquals(mapOf("named" to "有名字"), EsdeGamelist.names(file))
    }

    @Test
    fun keysIgnorePathAndExtension() {
        val file = gamelist(
            """
            <game>
              <path>./Roms/GBA - hack/Pokemon (Hack).GBA</path>
              <name>口袋妖怪 改版</name>
            </game>
            """.trimIndent(),
        )
        assertEquals(mapOf("pokemon (hack)" to "口袋妖怪 改版"), EsdeGamelist.names(file))
    }

    @Test
    fun duplicateBasenamesKeepFirst() {
        val file = gamelist(
            """
            <game>
              <path>./A/Mario.zip</path>
              <name>第一个</name>
            </game>
            <game>
              <path>./B/Mario.zip</path>
              <name>第二个</name>
            </game>
            """.trimIndent(),
        )
        assertEquals(mapOf("mario" to "第一个"), EsdeGamelist.names(file))
    }

    @Test
    fun decodesEntities() {
        val file = gamelist(
            """
            <game>
              <path>./Sonic.zip</path>
              <name>Sonic &amp; Knuckles</name>
            </game>
            """.trimIndent(),
        )
        assertEquals(mapOf("sonic" to "Sonic & Knuckles"), EsdeGamelist.names(file))
    }

    @Test
    fun missingFileIsEmpty() {
        val missing = File(temporaryFolder.root, "nope/gamelist.xml")
        assertTrue(EsdeGamelist.names(missing).isEmpty())
    }

    @Test
    fun malformedXmlIsEmpty() {
        val file = File(temporaryFolder.root, "broken.xml")
        file.writeText("<gameList><game><path>./x.zip</path>")
        assertTrue(EsdeGamelist.names(file).isEmpty())
    }

    @Test
    fun emptyFileIsEmpty() {
        val file = File(temporaryFolder.root, "empty.xml")
        file.writeText("")
        assertTrue(EsdeGamelist.names(file).isEmpty())
    }

    @Test
    fun oversizedFileIsRejected() {
        val file = File(temporaryFolder.root, "huge.xml")
        RandomAccessFile(file, "rw").use { it.setLength(21L * 1024L * 1024L) }
        assertTrue(EsdeGamelist.names(file).isEmpty())
    }

    @Test
    fun cacheFollowsModificationTime() {
        val file = gamelist(
            """
            <game>
              <path>./Card.zip</path>
              <name>旧名字</name>
            </game>
            """.trimIndent(),
        )
        assertEquals(mapOf("card" to "旧名字"), EsdeGamelist.names(file))
        file.writeText(
            "<?xml version=\"1.0\"?>\n<gameList><game><path>./Card.zip</path>" +
                "<name>新名字</name></game></gameList>",
        )
        file.setLastModified(file.lastModified() + 2_000L)
        assertEquals(mapOf("card" to "新名字"), EsdeGamelist.names(file))
    }

    @Test
    fun keyMatchesRomNames() {
        assertEquals("game", EsdeGamelist.keyOf("./Roms/GBA/Game.zip"))
        assertEquals("game", EsdeGamelist.keyOf("Game.GBA"))
        assertEquals("gba - hack", EsdeGamelist.keyOf("./GBA - hack"))
    }
}
