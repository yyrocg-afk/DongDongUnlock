package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** ID-085 第 2 步：ES-DE gamelist.xml 中文游戏名接入媒体扫描与增量补名。 */
class MediaLibraryGamelistTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun image(root: File, relative: String): File {
        val file = File(root, relative)
        file.parentFile?.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3))
        return file
    }

    private fun gamelist(appData: File, system: String, body: String): File {
        val file = File(appData, "gamelists/$system/gamelist.xml")
        file.parentFile?.mkdirs()
        file.writeText(
            "<?xml version=\"1.0\"?>\n<gameList>\n$body\n</gameList>\n",
            Charsets.UTF_8,
        )
        return file
    }

    private fun text(file: File, value: String): File {
        file.parentFile?.mkdirs()
        file.writeText(value, Charsets.UTF_8)
        return file
    }

    @Test
    fun scanFillsDisplayTitleFromGamelistAndIgnoresFoldersAndNamelessGames() {
        val appData = File(temporaryFolder.root, "ES-DE")
        val media = File(appData, "downloaded_media")
        image(media, "gba/screenshots/Pokemon (USA).png")
        image(media, "gba/screenshots/NoName.png")
        image(media, "gba/screenshots/FolderOnly.png")
        gamelist(
            appData,
            "gba",
            """
            <folder><path>./FolderOnly.zip</path><name>文件夹名</name></folder>
            <game><path>./Pokemon (USA).zip</path><name>宝可梦</name></game>
            <game><path>./NoName.zip</path></game>
            """.trimIndent(),
        )

        val clips = MediaLibrary.scan(media).associateBy { it.title }

        assertEquals("宝可梦", clips.getValue("Pokemon (USA)").displayTitle)
        assertEquals("", clips.getValue("NoName").displayTitle)
        assertEquals("", clips.getValue("FolderOnly").displayTitle)
    }

    @Test
    fun scanMatchesCoverFilenameWithDotsAndCaseDifferences() {
        val appData = File(temporaryFolder.root, "ES-DE")
        val media = File(appData, "downloaded_media")
        image(media, "gba/covers/Super.Metroid.PNG")
        gamelist(
            appData,
            "gba",
            "<game><path>./super.metroid.zip</path><name>超级银河战士</name></game>",
        )

        val clip = MediaLibrary.scan(media).single()

        assertEquals("Super.Metroid", clip.title)
        assertEquals("超级银河战士", clip.displayTitle)
    }

    @Test
    fun scanFindsGamelistForPickedParentAndExternalSdLayouts() {
        val parentBase = File(temporaryFolder.root, "parent")
        val parentEsde = File(parentBase, "ES-DE")
        image(parentEsde, "downloaded_media/gba/covers/Game.png")
        gamelist(
            parentEsde,
            "gba",
            "<game><path>./Game.zip</path><name>父目录形态</name></game>",
        )
        assertEquals(
            "父目录形态",
            MediaLibrary.scan(parentEsde).single().displayTitle,
        )
        assertEquals(
            "父目录形态",
            MediaLibrary.scan(File(parentEsde, "downloaded_media")).single().displayTitle,
        )

        val sdBase = File(temporaryFolder.root, "8074-D693")
        val sdEsde = File(sdBase, "ES-DE")
        image(sdEsde, "downloaded_media/gba/covers/Game.png")
        gamelist(
            sdEsde,
            "gba",
            "<game><path>./Game.zip</path><name>外置卷形态</name></game>",
        )
        assertEquals(
            "外置卷形态",
            MediaLibrary.scan(File(sdEsde, "downloaded_media")).single().displayTitle,
        )
        assertEquals(
            "外置卷形态",
            MediaLibrary.scan(sdEsde).single().displayTitle,
        )
    }

    @Test
    fun scanWithoutGamelistStillReturnsClipsWithEmptyDisplayTitle() {
        val appData = File(temporaryFolder.root, "ES-DE")
        File(appData, "settings").mkdirs()
        val media = File(appData, "downloaded_media")
        image(media, "gba/covers/Game.png")

        val clip = MediaLibrary.scan(media).single()

        assertEquals("Game", clip.title)
        assertEquals("", clip.displayTitle)
    }

    @Test
    fun malformedGamelistDoesNotBreakScan() {
        val appData = File(temporaryFolder.root, "ES-DE")
        val media = File(appData, "downloaded_media")
        image(media, "gba/covers/Game.png")
        val broken = File(appData, "gamelists/gba/gamelist.xml")
        text(broken, "<gameList><game><path>./Game.zip</path>")

        val clips = MediaLibrary.scan(media)

        assertEquals(1, clips.size)
        assertEquals("Game", clips.single().title)
        assertEquals("", clips.single().displayTitle)
    }

    @Test
    fun scanAllReusedEsdeClipsGetAndRefreshGamelistNames() {
        val appData = File(temporaryFolder.root, "ES-DE")
        val media = File(appData, "downloaded_media")
        image(media, "gba/covers/Game.png")
        val tianma = File(temporaryFolder.root, "Roms")
        val file = gamelist(
            appData,
            "gba",
            "<game><path>./Game.zip</path><name>旧名</name></game>",
        )

        val first = MediaLibrary.scanAll(media, tianma)
        assertEquals("旧名", first.single().displayTitle)

        val emptySnapshot = first.map { it.copy(displayTitle = "") }
        val reused = MediaLibrary.scanAll(
            root = media,
            tianma = tianma,
            reuse = emptySnapshot,
            unchanged = setOf(MediaScanManifest.KEY_ESDE),
        )
        assertEquals("旧名", reused.single().displayTitle)

        text(
            file,
            "<?xml version=\"1.0\"?>\n<gameList><game><path>./Game.zip</path>" +
                "<name>新名</name></game></gameList>",
        )
        file.setLastModified(file.lastModified() + 2_000L)
        val staleSnapshot = reused.map { it.copy(displayTitle = "快照旧名") }
        val refreshed = MediaLibrary.scanAll(
            root = media,
            tianma = tianma,
            reuse = staleSnapshot,
            unchanged = setOf(MediaScanManifest.KEY_ESDE),
        )

        assertEquals("新名", refreshed.single().displayTitle)
        assertEquals("Game", refreshed.single().title)
    }

    @Test
    fun gamelistNameBeatsTianmaFallbackAndTianmaStillBackfillsWhenMissing() {
        val appData = File(temporaryFolder.root, "ES-DE")
        val media = File(appData, "downloaded_media")
        image(media, "gba/covers/1943.png")
        image(media, "gba/covers/兜底.png")
        gamelist(
            appData,
            "gba",
            "<game><path>./1943.zip</path><name>ES-DE版1943</name></game>",
        )
        val tianma = File(temporaryFolder.root, "Roms")
        image(tianma, "GBA/media/1943/boxfront.png")
        text(
            File(tianma, "GBA/metadata.pegasus.txt"),
            """
            game: 天马版1943
            file: 1943.zip
            game: 天马兜底
            file: 兜底.zip
            """.trimIndent(),
        )

        val all = MediaLibrary.scanAll(media, tianma)
        val esde = all.filter { it.library == MediaLibrary.LIBRARY_ESDE }.associateBy { it.title }
        val tianmaClips = all.filter { it.library == MediaLibrary.LIBRARY_TIANMA }.associateBy { it.title }

        assertEquals("ES-DE版1943", esde.getValue("1943").displayTitle)
        assertEquals("天马兜底", esde.getValue("兜底").displayTitle)
        assertEquals("天马版1943", tianmaClips.getValue("1943").displayTitle)
        assertTrue(esde.size == 2)
    }
}
