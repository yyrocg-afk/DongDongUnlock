package com.dongdong.unlock.compose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposeLayoutSpecTest {

    @Test
    fun squarePhoneStaysMobileAndUsesOneColumn() {
        val spec = computeLayoutSpec(screenWidthDp = 480)
        assertTrue(spec.mobile)
        assertEquals(0, spec.railDp)
        assertEquals(1, spec.columns)
        assertFalse(spec.sidePreview)
    }

    @Test
    fun kpa640By426UsesTwoColumnsWithRail() {
        val spec = computeLayoutSpec(screenWidthDp = 640)
        assertFalse(spec.mobile)
        assertEquals(96, spec.railDp)
        assertEquals(2, spec.columns)
        assertFalse(spec.sidePreview)
    }

    @Test
    fun wideLandscapeUsesThreeColumnsAndNoSidePreview() {
        val spec = computeLayoutSpec(screenWidthDp = 960)
        assertFalse(spec.mobile)
        assertEquals(96, spec.railDp)
        assertEquals(3, spec.columns)
        assertFalse(spec.sidePreview)
    }

    @Test
    fun kpa640By480KeepsTwoColumns() {
        val spec = computeLayoutSpec(screenWidthDp = 640)
        assertEquals(2, spec.columns)
    }

    @Test
    fun physical960By640At240DpiIsTwoColumns() {
        // 960 px at 240 dpi == 640 dp; the logic layer only sees dp.
        val widthDp = 960 * 160 / 240
        val spec = computeLayoutSpec(screenWidthDp = widthDp)
        assertEquals(640, widthDp)
        assertEquals(2, spec.columns)
        assertFalse(spec.mobile)
        assertFalse(spec.sidePreview)
    }
}
