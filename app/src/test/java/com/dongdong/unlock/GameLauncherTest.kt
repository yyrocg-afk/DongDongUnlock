package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** ID-007 R2 批 2: RetroArch 显式 Intent 的参数、核心映射与包探测顺序（纯逻辑部分）。 */
class GameLauncherTest {

    @Test
    fun esdeGbaBuildsRetroArchArgs() {
        val args = GameLauncher.launchArgs(
            library = MediaLibrary.LIBRARY_ESDE,
            system = "gba",
            packageName = "com.retroarch.aarch64",
            romPath = "/storage/emulated/0/ROMs/GBA/口袋棒球6.zip",
        )
        assertNotNull(args)
        assertEquals("com.retroarch.aarch64", args!!.packageName)
        assertEquals("com.retroarch.browser.retroactivity.RetroActivityFuture", args.activity)
        assertEquals("/storage/emulated/0/ROMs/GBA/口袋棒球6.zip", args.romPath)
        assertEquals(
            "/data/data/com.retroarch.aarch64/cores/mgba_libretro_android.so",
            args.libretroPath,
        )
        assertEquals(
            "/storage/emulated/0/Android/data/com.retroarch.aarch64/files/retroarch.cfg",
            args.configPath,
        )
        assertEquals(0x14000000, args.flags)
        assertEquals(GameLauncher.FLAGS, args.flags)
    }

    @Test
    fun tianmaGbaUsesTheSameMgbaCore() {
        val args = GameLauncher.launchArgs(
            library = MediaLibrary.LIBRARY_TIANMA,
            system = "GBA",
            packageName = "com.retroarch",
            romPath = "/storage/emulated/0/Roms/GBA/地球冒险1+2 [2]英版汉化.zip",
        )
        assertNotNull(args)
        assertEquals("/data/data/com.retroarch/cores/mgba_libretro_android.so", args!!.libretroPath)
        assertEquals(
            "/storage/emulated/0/Android/data/com.retroarch/files/retroarch.cfg",
            args.configPath,
        )
    }

    @Test
    fun unsupportedPlatformsOrCaseMismatchReturnNull() {
        assertNull(GameLauncher.launchArgs(MediaLibrary.LIBRARY_ESDE, "snes", "com.retroarch", "/x.zip"))
        assertNull(GameLauncher.launchArgs(MediaLibrary.LIBRARY_TIANMA, "GBA hack", "com.retroarch", "/x.zip"))
        assertNull(GameLauncher.launchArgs(MediaLibrary.LIBRARY_TIANMA, "GBA vib", "com.retroarch", "/x.zip"))
        assertNull(GameLauncher.launchArgs(MediaLibrary.LIBRARY_ESDE, "GBA", "com.retroarch", "/x.zip"))
        assertNull(GameLauncher.launchArgs(MediaLibrary.LIBRARY_TIANMA, "gba", "com.retroarch", "/x.zip"))
        assertNull(GameLauncher.launchArgs(MediaLibrary.LIBRARY_ESDE, "gba", "", "/x.zip"))
        assertNull(GameLauncher.launchArgs(MediaLibrary.LIBRARY_ESDE, "gba", "com.retroarch", ""))
        assertNull(GameLauncher.coreFileFor("tianma", "snes"))
    }

    @Test
    fun packageProbeOrderIsNormalThenAarch64ThenRa32() {
        assertEquals("com.retroarch", GameLauncher.firstResolvable { true })
        assertEquals(
            "com.retroarch",
            GameLauncher.firstResolvable { it != "com.retroarch.ra32" },
        )
        assertEquals(
            "com.retroarch.aarch64",
            GameLauncher.firstResolvable { it != "com.retroarch" },
        )
        assertEquals(
            "com.retroarch.ra32",
            GameLauncher.firstResolvable { it == "com.retroarch.ra32" },
        )
        assertNull(GameLauncher.firstResolvable { false })
        assertEquals(
            listOf("com.retroarch", "com.retroarch.aarch64", "com.retroarch.ra32"),
            GameLauncher.RETROARCH_PACKAGES,
        )
    }
}
