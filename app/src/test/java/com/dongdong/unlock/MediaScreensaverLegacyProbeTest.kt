package com.dongdong.unlock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-25 性能：`MediaScreensaverSettingsStore.load()` 的旧版单根迁移探测会扫两棵目录树；
 * 同一条路径必须只探测一次，根目录改写失效后才重新探测。
 */
class MediaScreensaverLegacyProbeTest {

    @Test
    fun sameCandidateIsProbedOnlyOnce() {
        val cache = LegacyTianmaProbeCache()
        var probes = 0
        val probe: (String) -> Boolean = {
            probes++
            false
        }
        assertFalse(cache.shouldMigrate("/sdcard/ES-DE/downloaded_media", probe))
        assertFalse(cache.shouldMigrate("/sdcard/ES-DE/downloaded_media", probe))
        assertFalse(cache.shouldMigrate("/sdcard/ES-DE/downloaded_media", probe))
        assertTrue("probe must be cached for the same path", probes == 1)
    }

    @Test
    fun migrationVerdictIsCachedToo() {
        val cache = LegacyTianmaProbeCache()
        var probes = 0
        val probe: (String) -> Boolean = {
            probes++
            true
        }
        assertTrue(cache.shouldMigrate("/sdcard/Roms", probe))
        assertTrue(cache.shouldMigrate("/sdcard/Roms", probe))
        assertTrue(probes == 1)
    }

    @Test
    fun differentCandidateIsProbedAgain() {
        val cache = LegacyTianmaProbeCache()
        var probes = 0
        val probe: (String) -> Boolean = {
            probes++
            it.endsWith("Roms")
        }
        assertFalse(cache.shouldMigrate("/sdcard/ES-DE/downloaded_media", probe))
        assertTrue(cache.shouldMigrate("/sdcard/Roms", probe))
        assertTrue(probes == 2)
    }

    @Test
    fun invalidateForcesReprobe() {
        val cache = LegacyTianmaProbeCache()
        var probes = 0
        val probe: (String) -> Boolean = {
            probes++
            probes >= 2
        }
        assertFalse(cache.shouldMigrate("/sdcard/Roms", probe))
        cache.invalidate()
        assertTrue(cache.shouldMigrate("/sdcard/Roms", probe))
        assertTrue(probes == 2)
    }
}
