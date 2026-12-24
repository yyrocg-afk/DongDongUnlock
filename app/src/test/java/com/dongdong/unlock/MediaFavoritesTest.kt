package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1.8.9 (083): a favourite has to survive a re-scrape, so identity never touches the cover path. */
class MediaFavoritesTest {

    private fun clip(
        title: String = "Mario",
        system: String = "gba",
        cover: String = "/sdcard/ES-DE/downloaded_media/gba/covers/Mario.png",
        library: String = MediaLibrary.LIBRARY_ESDE,
    ) = MediaClip(
        title = title,
        system = system,
        cover = File(cover),
        logo = null,
        source = MediaLibrary.SOURCE_COVERS,
        library = library,
    )

    @Test
    fun identityIsLibrarySystemTitle() {
        assertEquals("esde|gba|Mario", MediaFavorites.idOf(clip()))
    }

    @Test
    fun identityIgnoresTheCoverPath() {
        val first = MediaFavorites.idOf(clip(cover = "/a/covers/Mario.png"))
        val rescraped = MediaFavorites.idOf(clip(cover = "/b/3dboxes/Mario.png"))
        assertEquals(first, rescraped)
    }

    @Test
    fun librariesDoNotShareAFavourite() {
        val esde = MediaFavorites.idOf(clip())
        val tianma = MediaFavorites.idOf(clip(library = MediaLibrary.LIBRARY_TIANMA))
        assertTrue(esde != tianma)
    }
}
