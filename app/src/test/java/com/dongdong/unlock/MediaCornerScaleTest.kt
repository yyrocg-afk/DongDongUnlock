package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Test

/** 1.7.5 (004): the three props scale 70–130 % and a bad pref must never leave them invisible. */
class MediaCornerScaleTest {
    @Test
    fun clampKeepsTheSliderBounds() {
        assertEquals(70, MediaScreensaverSettingsStore.clampCornerScale(0))
        assertEquals(70, MediaScreensaverSettingsStore.clampCornerScale(69))
        assertEquals(100, MediaScreensaverSettingsStore.clampCornerScale(100))
        assertEquals(130, MediaScreensaverSettingsStore.clampCornerScale(130))
        assertEquals(130, MediaScreensaverSettingsStore.clampCornerScale(999))
    }

    @Test
    fun everyPropHasItsOwnGetter() {
        val settings = MediaScreensaverSettings(
            enabled = true,
            coverSeconds = 2,
            startDelaySeconds = 3,
            keepScreenOn = false,
            blurBackground = false,
            scanlines = false,
            volumePercent = 0,
            playbackMode = MediaPlaybackMode.IMAGES,
            fitVideo = false,
            coverFadeMs = 900,
            autoOffSeconds = 60,
            cornerTopLeft = MediaCornerItem.INFO,
            cornerTopRight = MediaCornerItem.LOGO,
            cornerBottomLeft = MediaCornerItem.BOX_3D,
            cornerBottomRight = MediaCornerItem.CART,
            platformFilter = emptySet(),
            logoScalePercent = 80,
            boxArtScalePercent = 90,
            cartArtScalePercent = 110,
        )
        assertEquals(80, settings.scaleOf(MediaCornerItem.LOGO))
        assertEquals(90, settings.scaleOf(MediaCornerItem.BOX_3D))
        assertEquals(110, settings.scaleOf(MediaCornerItem.CART))
        assertEquals(100, settings.scaleOf(MediaCornerItem.INFO))
        assertEquals(100, settings.scaleOf(MediaCornerItem.NONE))
    }
}
