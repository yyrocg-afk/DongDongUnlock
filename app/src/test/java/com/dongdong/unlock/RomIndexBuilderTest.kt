package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** ID-007 R2 批 1: ES-DE gamelist + 天马G metadata 精确映射。 */
class RomIndexBuilderTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun write(file: File) {
        file.parentFile?.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3))
    }

    private fun esdeWorld(
        romDirectory: String? = null,
        systemDirName: String = "GBA",
    ): Triple<File, File, File> {
        val base = temporaryFolder.root
        val esde = File(base, "ES-DE")
        val mediaRoot = File(esde, "downloaded_media")
        File(mediaRoot, "gba/covers").mkdirs()
        File(esde, "gamelists/gba").mkdirs()
        File(esde, "settings").mkdirs()
        val romRoot = File(base, "ROMs")
        val systemDir = File(romRoot, systemDirName)
        systemDir.mkdirs()
        val configured = romDirectory ?: romRoot.absolutePath
        File(esde, "settings/es_settings.xml").writeText(
            "<?xml version=\"1.0\"?><config><string name=\"ROMDirectory\" value=\"$configured\" /></config>",
        )
        return Triple(mediaRoot, romRoot, systemDir)
    }

    private fun writeGamelist(esdeMediaRoot: File, body: String) {
        val file = File(esdeMediaRoot.parentFile, "gamelists/gba/gamelist.xml")
        file.parentFile?.mkdirs()
        file.writeText("<?xml version=\"1.0\"?>\n<gameList>\n$body\n</gameList>\n", Charsets.UTF_8)
    }

    private fun roots(esdeMediaRoot: File, tianmaRoot: File, defaultRomRoot: File): RomIndexBuilder.Roots =
        RomIndexBuilder.resolveRoots(
            esdeRoot = esdeMediaRoot,
            tianmaRoot = tianmaRoot,
            defaultAppData = File(temporaryFolder.root, "no-default-app"),
            defaultRomRoot = defaultRomRoot,
        )

    @Test
    fun esdeMapsPathBasenamesNotDisplayNames() {
        val (mediaRoot, romRoot, systemDir) = esdeWorld()
        write(File(systemDir, "口袋妖怪 叶绿.zip"))
        write(File(systemDir, "RPG制造.zip"))
        writeGamelist(
            mediaRoot,
            """
            <game><path>./口袋妖怪 叶绿.zip</path><name>宝可梦 叶绿</name></game>
            <game><path>./RPG制造.zip</path></game>
            <folder><path>./SomeFolder</path><name>文件夹</name></folder>
            """.trimIndent(),
        )
        val index = RomIndexBuilder.build(roots(mediaRoot, File(temporaryFolder.root, "Roms"), romRoot))

        assertNotNull(index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "口袋妖怪 叶绿"))
        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "宝可梦 叶绿"))
        assertNotNull(index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "rpg制造"))
        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "SomeFolder"))
        assertEquals(2, index.stats.esdeMapped)
        assertEquals(2, index.stats.esdeTotal)
    }

    @Test
    fun esdeResolvesSystemDirCaseInsensitively() {
        val (mediaRoot, romRoot, systemDir) = esdeWorld(systemDirName = "GBA")
        write(File(systemDir, "Game.zip"))
        writeGamelist(mediaRoot, "<game><path>./Game.zip</path><name>Game</name></game>")
        val index = RomIndexBuilder.build(roots(mediaRoot, File(temporaryFolder.root, "Roms"), romRoot))

        val plan = index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "Game")
        assertEquals(File(systemDir, "Game.zip").canonicalPath, plan?.romPath)
    }

    @Test
    fun esdeFallsBackToDefaultRomRootWhenConfiguredIsWindowsPath() {
        val (mediaRoot, _, _) = esdeWorld(romDirectory = "Z:\\Games\\整合包\\Roms")
        val defaultRoot = File(temporaryFolder.root, "default-ROMs")
        val systemDir = File(defaultRoot, "gba")
        systemDir.mkdirs()
        write(File(systemDir, "Fallback.zip"))
        writeGamelist(mediaRoot, "<game><path>./Fallback.zip</path></game>")

        val index = RomIndexBuilder.build(roots(mediaRoot, File(temporaryFolder.root, "Roms"), defaultRoot))
        assertNotNull(index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "Fallback"))
    }

    @Test
    fun esdeResolvesFromExternalSdRomsWithWindowsSetting() {
        val (mediaRoot, _, _) = esdeWorld(romDirectory = "G:\\ES-DE\\ROMs\\")
        val storage = File(temporaryFolder.root, "storage")
        File(storage, "emulated/0/ROMs").mkdirs()
        val sdSystemDir = File(storage, "8074-D693/Roms/gba").apply { mkdirs() }
        write(File(sdSystemDir, "高级战争1.zip"))
        writeGamelist(mediaRoot, "<game><path>./高级战争1.zip</path><name>高级战争1</name></game>")

        val roots = RomIndexBuilder.resolveRoots(
            esdeRoot = mediaRoot,
            tianmaRoot = File(temporaryFolder.root, "Roms"),
            defaultAppData = File(temporaryFolder.root, "no-default-app"),
            defaultRomRoot = File(storage, "emulated/0/ROMs"),
            storageRoot = storage,
        )
        val index = RomIndexBuilder.build(roots)

        val plan = index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "高级战争1")
        assertEquals(File(sdSystemDir, "高级战争1.zip").canonicalPath, plan?.romPath)
        assertEquals(1, index.stats.esdeMapped)
    }

    @Test
    fun esdeAmbiguousSameNameDifferentFilesIsNotLaunchable() {
        val (mediaRoot, romRoot, systemDir) = esdeWorld()
        write(File(systemDir, "A/Same.zip"))
        write(File(systemDir, "B/Same.zip"))
        write(File(systemDir, "Dup.zip"))
        writeGamelist(
            mediaRoot,
            """
            <game><path>./A/Same.zip</path></game>
            <game><path>./B/Same.zip</path></game>
            <game><path>./Dup.zip</path></game>
            <game><path>././Dup.zip</path></game>
            """.trimIndent(),
        )
        val index = RomIndexBuilder.build(roots(mediaRoot, File(temporaryFolder.root, "Roms"), romRoot))

        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "Same"))
        assertNotNull(index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "Dup"))
        assertEquals(1, index.stats.esdeAmbiguous)
        assertEquals(1, index.stats.esdeMapped)
    }

    @Test
    fun esdeMissingFileCountsMissingAndFolderIsNotFile() {
        val (mediaRoot, romRoot, systemDir) = esdeWorld()
        File(systemDir, "Folder.zip").mkdirs()
        writeGamelist(
            mediaRoot,
            """
            <game><path>./Gone.zip</path></game>
            <game><path>./Folder.zip</path></game>
            """.trimIndent(),
        )
        val index = RomIndexBuilder.build(roots(mediaRoot, File(temporaryFolder.root, "Roms"), romRoot))

        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "Gone"))
        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "Folder"))
        assertEquals(0, index.stats.esdeMapped)
        assertEquals(2, index.stats.esdeMissing)
    }

    @Test
    fun esdeRejectsUnsafeAndEscapingPaths() {
        val (mediaRoot, romRoot, systemDir) = esdeWorld()
        write(File(systemDir, "Inside.zip"))
        write(File(romRoot, "Outside.zip"))
        write(File(systemDir, "Windows.zip"))
        writeGamelist(
            mediaRoot,
            """
            <game><path>content://media/external/roms/x.zip</path></game>
            <game><path>file:///storage/emulated/0/ROMs/x.zip</path></game>
            <game><path>../Outside.zip</path></game>
            <game><path>${File(romRoot, "Outside.zip").absolutePath}</path></game>
            <game><path>.\\Windows.zip</path></game>
            <game><path>${File(systemDir, "Inside.zip").absolutePath.replace('\\', '/')}</path></game>
            """.trimIndent(),
        )
        val index = RomIndexBuilder.build(roots(mediaRoot, File(temporaryFolder.root, "Roms"), romRoot))

        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "x"))
        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "Outside"))
        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "Windows"))
        assertNotNull(index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "Inside"))
        assertEquals(1, index.stats.esdeMapped)
    }

    @Test
    fun esdeBrokenOrMissingGamelistYieldsEmptyIndex() {
        val base = temporaryFolder.root
        val esde = File(base, "ES-DE")
        val mediaRoot = File(esde, "downloaded_media")
        File(esde, "settings").mkdirs()
        File(esde, "gamelists/gba").mkdirs()
        File(esde, "settings/es_settings.xml").writeText("<config/>")
        val romRoot = File(base, "ROMs")
        File(romRoot, "GBA").mkdirs()
        File(romRoot, "GBA/x.zip").writeBytes(byteArrayOf(1))
        val gamelist = File(esde, "gamelists/gba/gamelist.xml")
        gamelist.writeText("<gameList><game><path>./x.zip</path>")

        val index = RomIndexBuilder.build(roots(mediaRoot, File(base, "Roms"), romRoot))
        assertTrue(index.size == 0)
        assertEquals(0, index.stats.esdeTotal)
    }

    @Test
    fun tianmaKeysByGameNameAndHandlesMissingAndAmbiguous() {
        val base = temporaryFolder.root
        val tianma = File(base, "Roms")
        val platform = File(tianma, "GBA")
        platform.mkdirs()
        write(File(platform, "口袋棒球6.zip"))
        write(File(platform, "口袋妖怪 红宝石 [2]美版汉化.zip"))
        write(File(platform, "世界传说 换装迷宫2.zip"))
        write(File(platform, "a.zip"))
        write(File(platform, "b.zip"))
        File(platform, "metadata.pegasus.txt").writeText(
            """
            game: 口袋棒球6
            file: 口袋棒球6.zip
            game: 古墓丽影 初代移植版
            file: 古墓丽影 初代移植版.zip
            game: 口袋妖怪 红宝石
            files:
              口袋妖怪 红宝石 [1]日版汉化.zip
              口袋妖怪 红宝石 [2]美版汉化.zip
            game: 世界传说 换装迷宫2
            files:
              世界传说 换装迷宫2 [1].zip
              世界传说 换装迷宫2.zip
            game: 同名多文件
            files:
              a.zip
              b.zip
            ignore-files:
              neogeo.zip
            """.trimIndent(),
            Charsets.UTF_8,
        )
        val mediaRoot = File(base, "ES-DE/downloaded_media").apply { mkdirs() }
        val index = RomIndexBuilder.build(roots(mediaRoot, tianma, File(base, "none")))

        assertEquals(3, index.stats.tianmaMapped)
        assertEquals(1, index.stats.tianmaMissing)
        assertEquals(1, index.stats.tianmaAmbiguous)
        assertNotNull(index.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", "口袋棒球6"))
        assertNotNull(index.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", "口袋妖怪 红宝石"))
        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", "口袋妖怪 红宝石 [2]美版汉化"))
        assertNotNull(index.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", "世界传说 换装迷宫2"))
        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", "古墓丽影 初代移植版"))
        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", "同名多文件"))
        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", "neogeo"))
        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", "古墓丽影"))
        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", "口袋棒球"))
    }

    @Test
    fun tianmaPerformsExactNormalizedMatchOnly() {
        val base = temporaryFolder.root
        val tianma = File(base, "Roms")
        val platform = File(tianma, "GBA")
        platform.mkdirs()
        write(File(platform, "street.zip"))
        File(platform, "metadata.pegasus.txt").writeText(
            "game: 街霸\nfile: street.zip\n",
            Charsets.UTF_8,
        )
        val mediaRoot = File(base, "ES-DE/downloaded_media").apply { mkdirs() }
        val index = RomIndexBuilder.build(roots(mediaRoot, tianma, File(base, "none")))

        assertNotNull(index.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", " 街霸 "))
        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", "街霸2"))
    }

    @Test
    fun tianmaGroupLayoutPrefersGroupThenFallsBackToPlatform() {
        val base = temporaryFolder.root
        val tianma = File(base, "Roms")
        val platform = File(tianma, "GBA")
        val group = File(platform, "Group1")
        group.mkdirs()
        write(File(group, "g1.zip"))
        write(File(platform, "g2.zip"))
        // 平台目录也放一份 g1.zip：分组优先，不应因此判歧义。
        write(File(platform, "g1.zip"))
        File(group, "metadata.pegasus.txt").writeText(
            "game: 组内游戏\nfile: g1.zip\ngame: 回退游戏\nfile: g2.zip\n",
            Charsets.UTF_8,
        )
        val mediaRoot = File(base, "ES-DE/downloaded_media").apply { mkdirs() }
        val index = RomIndexBuilder.build(roots(mediaRoot, tianma, File(base, "none")))

        val groupPlan = index.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", "组内游戏")
        val fallbackPlan = index.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", "回退游戏")
        assertEquals(File(group, "g1.zip").canonicalPath, groupPlan?.romPath)
        assertEquals(File(platform, "g2.zip").canonicalPath, fallbackPlan?.romPath)
        assertEquals(2, index.stats.tianmaMapped)
    }

    @Test
    fun tianmaWithoutMetadataIsEmpty() {
        val base = temporaryFolder.root
        val tianma = File(base, "Roms")
        File(tianma, "GBA").mkdirs()
        write(File(tianma, "GBA/Game.zip"))
        val index = RomIndexBuilder.build(
            roots(File(base, "ES-DE/downloaded_media"), tianma, File(base, "none")),
        )
        assertTrue(index.size == 0)
        assertEquals(0, index.stats.tianmaTotal)
    }

    @Test
    fun permissionMissingYieldsEmptyIndex() {
        val base = temporaryFolder.root
        val (mediaRoot, romRoot, systemDir) = esdeWorld()
        write(File(systemDir, "Game.zip"))
        writeGamelist(mediaRoot, "<game><path>./Game.zip</path></game>")
        val roots = roots(mediaRoot, File(base, "Roms"), romRoot)

        val index = RomIndexBuilder.build(roots, hasStorageAccess = false)
        assertEquals(0, index.size)
        assertEquals(RomIndex.EMPTY, index)
    }

    @Test
    fun librariesDoNotShareKeys() {
        val (mediaRoot, romRoot, systemDir) = esdeWorld()
        write(File(systemDir, "Same.zip"))
        writeGamelist(mediaRoot, "<game><path>./Same.zip</path></game>")
        val tianma = File(temporaryFolder.root, "Roms")
        val platform = File(tianma, "GBA")
        platform.mkdirs()
        write(File(platform, "other.zip"))
        File(platform, "metadata.pegasus.txt").writeText("game: Same\nfile: other.zip\n", Charsets.UTF_8)

        val index = RomIndexBuilder.build(roots(mediaRoot, tianma, romRoot))
        val esdePlan = index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "gba", "Same")
        val tianmaPlan = index.launchPlanFor(MediaLibrary.LIBRARY_TIANMA, "GBA", "Same")
        assertNotNull(esdePlan)
        assertNotNull(tianmaPlan)
        assertTrue(esdePlan!!.romPath != tianmaPlan!!.romPath)
        assertNull(index.launchPlanFor(MediaLibrary.LIBRARY_ESDE, "GBA", "Same"))
    }

    @Test
    fun launchPlanForClipUsesLibrarySystemAndTitle() {
        val (mediaRoot, romRoot, systemDir) = esdeWorld()
        write(File(systemDir, "RPG制造.zip"))
        writeGamelist(mediaRoot, "<game><path>./RPG制造.zip</path></game>")
        val index = RomIndexBuilder.build(roots(mediaRoot, File(temporaryFolder.root, "Roms"), romRoot))
        val clip = MediaClip(
            title = "RPG制造",
            system = "gba",
            cover = File(temporaryFolder.root, "cover.png"),
            logo = null,
            source = MediaLibrary.SOURCE_COVERS,
        )
        val plan = index.launchPlanFor(clip)
        assertNotNull(plan)
        assertEquals(File(systemDir, "RPG制造.zip").canonicalPath, plan!!.romPath)
    }

    @Test
    fun normalizationRules() {
        assertEquals(
            RomIndex.normalizeTitle("Café"),
            RomIndex.normalizeTitle("  Cafe\u0301  "),
        )
        assertEquals("100%", RomIndex.normalizeTitle(" 100% "))
        assertEquals("a.b", RomIndex.stripExtension("a.b.zip"))
        assertEquals("noext", RomIndex.stripExtension("noext"))
        assertEquals("x.y", RomIndex.titleKeyOfFile("dir/x.y.GBA"))
        // 不折叠全角，不删括号/空格/标点。
        assertTrue(RomIndex.normalizeTitle("ＡＢＣ") != RomIndex.normalizeTitle("ABC"))
        assertTrue(RomIndex.normalizeTitle("Game [2]") != RomIndex.normalizeTitle("Game 2"))
    }

    @Test
    fun parsePegasusEntriesKeepsGameNamesAndDeclaredFiles() {
        val entries = MediaLibrary.parsePegasusEntries(
            sequenceOf(
                "game: 拳皇95 超级混合版",
                "file: kof95sr3.zip",
                "game: 拳皇94",
                "files: ",
                "  kof94.zip",
                "  kof94br.zip",
                "ignore-files: ",
                "  neogeo.zip",
                "sort-by: 1001",
                "game: 合金弹头2",
                "file: mslug2.zip",
            ),
        )
        assertEquals(3, entries.size)
        assertEquals(MediaLibrary.PegasusEntry("拳皇95 超级混合版", listOf("kof95sr3.zip")), entries[0])
        assertEquals(
            MediaLibrary.PegasusEntry("拳皇94", listOf("kof94.zip", "kof94br.zip")),
            entries[1],
        )
        assertEquals(MediaLibrary.PegasusEntry("合金弹头2", listOf("mslug2.zip")), entries[2])
    }

    @Test
    fun pegasusEntriesCacheFollowsMissingAndMtime() {
        val file = File(temporaryFolder.root, "metadata.pegasus.txt")
        assertTrue(MediaLibrary.pegasusEntries(file).isEmpty())
        file.writeText("game: 重装机兵\nfile: 重装机兵.zip\n", Charsets.UTF_8)
        assertEquals(1, MediaLibrary.pegasusEntries(file).size)
        assertEquals("重装机兵", MediaLibrary.pegasusEntries(file).single().name)
    }
}
