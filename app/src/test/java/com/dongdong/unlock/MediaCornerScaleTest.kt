package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Test

/** 2026-12-26 WO-01（ID-129/131/132/133/134/121）：预设值与滑杆边界的契约。 */
class MediaCornerScaleTest {
    @Test
    fun clampKeepsTheSliderBounds() {
        assertEquals(50, MediaScreensaverSettingsStore.clampCornerScale(0))
        assertEquals(50, MediaScreensaverSettingsStore.clampCornerScale(49))
        assertEquals(50, MediaScreensaverSettingsStore.clampCornerScale(50))
        assertEquals(100, MediaScreensaverSettingsStore.clampCornerScale(100))
        assertEquals(200, MediaScreensaverSettingsStore.clampCornerScale(200))
        assertEquals(200, MediaScreensaverSettingsStore.clampCornerScale(999))
    }

    @Test
    fun sliderBoundsAreFiftyToTwoHundred() {
        assertEquals(50, MediaScreensaverSettingsStore.MIN_CORNER_SCALE_PERCENT)
        assertEquals(200, MediaScreensaverSettingsStore.MAX_CORNER_SCALE_PERCENT)
        assertEquals(100, MediaScreensaverSettingsStore.DEFAULT_CORNER_SCALE_PERCENT)
    }

    @Test
    fun presetDefaultsFollowThe20261226Request() {
        assertEquals(MediaPlaybackMode.VIDEOS, MediaScreensaverSettingsStore.DEFAULT_PLAYBACK_MODE)
        assertEquals(5, MediaScreensaverSettingsStore.DEFAULT_COVER_SECONDS)
        assertEquals(5, MediaScreensaverSettingsStore.DEFAULT_START_DELAY_SECONDS)
        assertEquals(true, MediaScreensaverSettingsStore.DEFAULT_BLUR_BACKGROUND)
        assertEquals(false, MediaScreensaverSettingsStore.DEFAULT_SHOW_BOTTOM_LEFT_ART)
        assertEquals(false, MediaScreensaverSettingsStore.DEFAULT_SHOW_BOTTOM_RIGHT_ART)
        assertEquals(RevealPace.STANDARD, LockBehaviorSettings.DEFAULT_REVEAL_PACE)
        assertEquals(25, MediaScreensaverSettingsStore.DEFAULT_VOLUME_PERCENT)
        assertEquals(true, MediaScreensaverSettingsStore.DEFAULT_FIT_VIDEO)
    }

    @Test
    fun defaultCornersKeepOnlyTheTopRow() {
        fun fallback(corner: MediaCorner): MediaCornerItem = defaultCornerItem(
            corner,
            showGameInfo = MediaScreensaverSettingsStore.DEFAULT_SHOW_GAME_INFO,
            showLogo = MediaScreensaverSettingsStore.DEFAULT_SHOW_LOGO,
            showBox3d = MediaScreensaverSettingsStore.DEFAULT_SHOW_BOTTOM_LEFT_ART,
            showCart = MediaScreensaverSettingsStore.DEFAULT_SHOW_BOTTOM_RIGHT_ART,
        )
        assertEquals(MediaCornerItem.INFO, fallback(MediaCorner.TOP_LEFT))
        assertEquals(MediaCornerItem.LOGO, fallback(MediaCorner.TOP_RIGHT))
        assertEquals(MediaCornerItem.NONE, fallback(MediaCorner.BOTTOM_LEFT))
        assertEquals(MediaCornerItem.NONE, fallback(MediaCorner.BOTTOM_RIGHT))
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
