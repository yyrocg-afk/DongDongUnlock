package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 1.7.4 (003): the SAF tree id -> path split is pure, so it is tested without a device. */
class MediaRootPickerTest {

    @Test
    fun primaryVolumeSplitsIntoRelativePath() {
        assertEquals(
            "primary" to "ES-DE/downloaded_media",
            MediaRootPicker.splitTreeId("primary:ES-DE/downloaded_media"),
        )
    }

    @Test
    fun sdCardVolumeKeepsItsId() {
        assertEquals("1A2B-3C4D" to "media", MediaRootPicker.splitTreeId("1A2B-3C4D:media"))
    }

    @Test
    fun storageRootAndMalformedIdsAreRejected() {
        assertNull(MediaRootPicker.splitTreeId("primary:"))
        assertNull(MediaRootPicker.splitTreeId("nocolon"))
        assertNull(MediaRootPicker.splitTreeId(":media"))
    }
}
