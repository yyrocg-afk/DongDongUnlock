package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.6.1: the four lockscreen corners are now a single assignment, so old 1.5.x switches have to
 * migrate into positions and an element must never end up in two corners at once.
 */
class MediaCornerSettingsTest {

    private fun settings(
        topLeft: MediaCornerItem = MediaCornerItem.INFO,
        topRight: MediaCornerItem = MediaCornerItem.LOGO,
        bottomLeft: MediaCornerItem = MediaCornerItem.BOX_3D,
        bottomRight: MediaCornerItem = MediaCornerItem.CART,
    ) = MediaScreensaverSettings(
        enabled = true,
        coverSeconds = 3,
        startDelaySeconds = 3,
        keepScreenOn = false,
        blurBackground = true,
        scanlines = false,
        volumePercent = 30,
        playbackMode = MediaPlaybackMode.IMAGES,
        fitVideo = true,
        coverFadeMs = 300,
        autoOffSeconds = 60,
        cornerTopLeft = topLeft,
        cornerTopRight = topRight,
        cornerBottomLeft = bottomLeft,
        cornerBottomRight = bottomRight,
        platformFilter = emptySet(),
    )

    @Test
    fun parsesStoredItemsAndFallsBackOnUnknown() {
        assertEquals(MediaCornerItem.BOX_3D, cornerItemOf("BOX_3D", MediaCornerItem.NONE))
        assertEquals(MediaCornerItem.NONE, cornerItemOf(null, MediaCornerItem.NONE))
        assertEquals(MediaCornerItem.INFO, cornerItemOf("GARBAGE", MediaCornerItem.INFO))
    }

    @Test
    fun duplicateElementKeepsTheFirstCorner() {
        val normalized = normalizeCorners(
            listOf(
                MediaCornerItem.INFO,
                MediaCornerItem.LOGO,
                MediaCornerItem.INFO,
                MediaCornerItem.LOGO,
            ),
        )
        assertEquals(
            listOf(
                MediaCornerItem.INFO,
                MediaCornerItem.LOGO,
                MediaCornerItem.NONE,
                MediaCornerItem.NONE,
            ),
            normalized,
        )
    }

    @Test
    fun emptyCornersAreNotDeduplicated() {
        val normalized = normalizeCorners(
            listOf(MediaCornerItem.NONE, MediaCornerItem.NONE, MediaCornerItem.NONE, MediaCornerItem.NONE),
        )
        assertEquals(List(4) { MediaCornerItem.NONE }, normalized)
    }

    @Test
    fun oldSwitchesMigrateToTheirOriginalCorners() {
        assertEquals(
            MediaCornerItem.INFO,
            defaultCornerItem(MediaCorner.TOP_LEFT, showGameInfo = true, showLogo = false, showBox3d = false, showCart = false),
        )
        assertEquals(
            MediaCornerItem.NONE,
            defaultCornerItem(MediaCorner.TOP_LEFT, showGameInfo = false, showLogo = false, showBox3d = false, showCart = false),
        )
        assertEquals(
            MediaCornerItem.LOGO,
            defaultCornerItem(MediaCorner.TOP_RIGHT, showGameInfo = false, showLogo = true, showBox3d = false, showCart = false),
        )
        assertEquals(
            MediaCornerItem.BOX_3D,
            defaultCornerItem(MediaCorner.BOTTOM_LEFT, showGameInfo = false, showLogo = false, showBox3d = true, showCart = false),
        )
        assertEquals(
            MediaCornerItem.CART,
            defaultCornerItem(MediaCorner.BOTTOM_RIGHT, showGameInfo = false, showLogo = false, showBox3d = false, showCart = true),
        )
    }

    @Test
    fun derivedFlagsFollowTheAssignment() {
        val moved = settings(
            topLeft = MediaCornerItem.LOGO,
            topRight = MediaCornerItem.NONE,
            bottomLeft = MediaCornerItem.NONE,
            bottomRight = MediaCornerItem.NONE,
        )
        assertTrue(moved.showLogo)
        assertFalse(moved.showGameInfo)
        assertFalse(moved.showBoxArt)
        assertFalse(moved.showCartArt)
        // The defaults still report through the 1.5.x getters, so an old backup restores them.
        val legacy = settings()
        assertTrue(legacy.showBottomLeftArt)
        assertTrue(legacy.showBottomRightArt)
        // The 1.5.x getters only look at their original corner, so a moved element is not reported
        // there; that keeps an old backup from resurrecting a duplicate.
        assertFalse(moved.showBottomLeftArt)
        assertFalse(moved.showBottomRightArt)

    }

    @Test
    fun cornerLookupCoversEveryCorner() {
        val s = settings()
        assertEquals(MediaCornerItem.INFO, s.cornerOf(MediaCorner.TOP_LEFT))
        assertEquals(MediaCornerItem.LOGO, s.cornerOf(MediaCorner.TOP_RIGHT))
        assertEquals(MediaCornerItem.BOX_3D, s.cornerOf(MediaCorner.BOTTOM_LEFT))
        assertEquals(MediaCornerItem.CART, s.cornerOf(MediaCorner.BOTTOM_RIGHT))
        assertEquals(
            listOf(MediaCorner.TOP_LEFT, MediaCorner.TOP_RIGHT, MediaCorner.BOTTOM_LEFT, MediaCorner.BOTTOM_RIGHT),
            s.corners().keys.toList(),
        )
    }
}
