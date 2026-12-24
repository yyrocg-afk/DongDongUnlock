package com.dongdong.unlock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.7.1 (010): the quiet window decides whether the footage plays at 视频音量 or is muted, so the
 * boundaries and the midnight wrap have to be exact — an off-by-one mutes an hour early.
 */
class MediaQuietHoursTest {

    private fun settings(
        enabled: Boolean = true,
        start: Int = 22 * 60,
        end: Int = 8 * 60,
    ) = MediaScreensaverSettings(
        enabled = true,
        coverSeconds = 3,
        startDelaySeconds = 3,
        keepScreenOn = false,
        blurBackground = true,
        scanlines = false,
        volumePercent = 30,
        quietHoursEnabled = enabled,
        quietStartMinutes = start,
        quietEndMinutes = end,
        playbackMode = MediaPlaybackMode.VIDEOS,
        fitVideo = true,
        coverFadeMs = 300,
        autoOffSeconds = 60,
        cornerTopLeft = MediaCornerItem.INFO,
        cornerTopRight = MediaCornerItem.LOGO,
        cornerBottomLeft = MediaCornerItem.BOX_3D,
        cornerBottomRight = MediaCornerItem.CART,
        platformFilter = emptySet(),
    )

    @Test
    fun defaultWindowWrapsMidnight() {
        val s = settings()
        assertTrue(s.isQuietAt(22 * 60))
        assertTrue(s.isQuietAt(23 * 60 + 59))
        assertTrue(s.isQuietAt(0))
        assertTrue(s.isQuietAt(7 * 60 + 59))
        assertFalse(s.isQuietAt(8 * 60))
        assertFalse(s.isQuietAt(12 * 60))
        assertFalse(s.isQuietAt(21 * 60 + 59))
    }

    @Test
    fun daytimeWindowIsInclusiveOfStartOnly() {
        val s = settings(start = 13 * 60, end = 15 * 60)
        assertFalse(s.isQuietAt(12 * 60 + 59))
        assertTrue(s.isQuietAt(13 * 60))
        assertTrue(s.isQuietAt(14 * 60 + 59))
        assertFalse(s.isQuietAt(15 * 60))
    }

    @Test
    fun switchOffMeansNoWindow() {
        assertFalse(settings(enabled = false).isQuietAt(23 * 60))
    }

    @Test
    fun equalBoundsAreTreatedAsNoWindow() {
        val s = settings(start = 10 * 60, end = 10 * 60)
        assertFalse(s.isQuietAt(10 * 60))
        assertFalse(s.isQuietAt(3 * 60))
    }
}
