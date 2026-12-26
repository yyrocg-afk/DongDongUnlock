package com.dongdong.unlock

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.0.0 (ID-139): backup extras merge rules — old zips keep current, bad values never throw. */
class SettingsBackupExtrasTest {

    private fun current(): BackupExtras = BackupExtras(
        input = BackupInput(
            onboardingDone = true,
            swapAb = false,
            keys = KeyMapping.rawKeys(mapOf(KeyMapping.ROLE_CONFIRM to KeyEvent.KEYCODE_BUTTON_1)),
        ),
        language = "zh",
        theme = "dark",
        diagnosticsLogEnabled = true,
        favorites = listOf("esde|gba|Mario"),
    )

    @Test
    fun oldBackupWithoutExtrasKeepsEverything() {
        val cur = current()
        assertEquals(cur, SettingsBackupExtras.merge(cur, BackupExtras()))
        assertEquals(cur, SettingsBackupExtras.merge(cur, null))
    }

    @Test
    fun completeBackupRestoresEveryExtra() {
        val keys = KeyMapping.rawKeys(
            mapOf(
                KeyMapping.ROLE_CONFIRM to KeyEvent.KEYCODE_BUTTON_Y,
                KeyMapping.ROLE_START to KeyEvent.KEYCODE_BUTTON_2,
            ),
        )
        val backup = BackupExtras(
            input = BackupInput(onboardingDone = false, swapAb = true, keys = keys),
            language = "en",
            theme = "light",
            diagnosticsLogEnabled = false,
            favorites = listOf("esde|gba|Zelda", "tianma|nes|Contra"),
        )
        assertEquals(backup, SettingsBackupExtras.merge(current(), backup))
    }

    @Test
    fun swapBackupKeepsRawKeysAndDoesNotSwapTwice() {
        val raw = KeyMapping.rawKeys(
            mapOf(
                KeyMapping.ROLE_CONFIRM to KeyEvent.KEYCODE_BUTTON_X,
                KeyMapping.ROLE_CANCEL to KeyEvent.KEYCODE_BUTTON_Y,
            ),
        )
        val before = KeyMapping.resolve(raw, swap = true)
        val cur = BackupExtras(input = BackupInput(false, false, KeyMapping.rawKeys(emptyMap())))
        val merged = SettingsBackupExtras.merge(
            cur,
            BackupExtras(input = BackupInput(onboardingDone = true, swapAb = true, keys = raw)),
        )
        val input = merged.input!!
        assertEquals(raw, input.keys)
        assertTrue(input.swapAb == true)
        assertEquals(before, KeyMapping.resolve(input.keys!!, input.swapAb!!))
        assertEquals(KeyEvent.KEYCODE_BUTTON_Y, before[KeyMapping.ROLE_CONFIRM])
    }

    @Test
    fun favoritesMissingKeepsCurrentButEmptyArrayClears() {
        val cur = current()
        assertEquals(cur.favorites, SettingsBackupExtras.merge(cur, BackupExtras(input = BackupInput())).favorites)
        assertEquals(emptyList<String>(), SettingsBackupExtras.merge(cur, BackupExtras(favorites = emptyList())).favorites)
    }

    @Test
    fun invalidValuesKeepCurrentOrDefaults() {
        val cur = current()
        val merged = SettingsBackupExtras.merge(
            cur,
            BackupExtras(
                input = BackupInput(
                    onboardingDone = null,
                    swapAb = null,
                    keys = mapOf(
                        "bogus_role" to 7,
                        KeyMapping.ROLE_CONFIRM to 0,
                        KeyMapping.ROLE_CANCEL to KeyEvent.KEYCODE_BUTTON_8,
                    ),
                ),
                language = "fr",
                theme = "blue",
                diagnosticsLogEnabled = null,
                favorites = null,
            ),
        )
        assertEquals(true, merged.input!!.onboardingDone)
        assertEquals(false, merged.input!!.swapAb)
        val keys = merged.input!!.keys!!
        assertFalse(keys.containsKey("bogus_role"))
        assertEquals(cur.input!!.keys!![KeyMapping.ROLE_CONFIRM], keys[KeyMapping.ROLE_CONFIRM])
        assertEquals(KeyEvent.KEYCODE_BUTTON_8, keys[KeyMapping.ROLE_CANCEL])
        assertEquals(KeyMapping.roles.size, keys.size)
        assertEquals("zh", merged.language)
        assertEquals("dark", merged.theme)
        assertEquals(true, merged.diagnosticsLogEnabled)
        assertEquals(cur.favorites, merged.favorites)
    }

    @Test
    fun partialInputKeepsUnspecifiedKeys() {
        val cur = current()
        val merged = SettingsBackupExtras.merge(
            cur,
            BackupExtras(input = BackupInput(keys = mapOf(KeyMapping.ROLE_X to KeyEvent.KEYCODE_BUTTON_7))),
        )
        val keys = merged.input!!.keys!!
        assertEquals(KeyEvent.KEYCODE_BUTTON_7, keys[KeyMapping.ROLE_X])
        assertEquals(cur.input!!.keys!![KeyMapping.ROLE_CONFIRM], keys[KeyMapping.ROLE_CONFIRM])
        assertEquals(cur.input!!.keys!![KeyMapping.ROLE_CANCEL], keys[KeyMapping.ROLE_CANCEL])
        assertEquals(KeyMapping.roles.size, keys.size)
    }

    @Test
    fun languageAndThemeOnlyAcceptKnownStoredValues() {
        assertEquals("system", SettingsBackupExtras.normalizeLanguage("system"))
        assertEquals("zh", SettingsBackupExtras.normalizeLanguage("zh"))
        assertEquals("en", SettingsBackupExtras.normalizeLanguage("en"))
        assertNull(SettingsBackupExtras.normalizeLanguage("fr"))
        assertNull(SettingsBackupExtras.normalizeLanguage(null))
        assertEquals("system", SettingsBackupExtras.normalizeTheme("system"))
        assertEquals("light", SettingsBackupExtras.normalizeTheme("light"))
        assertEquals("dark", SettingsBackupExtras.normalizeTheme("dark"))
        assertNull(SettingsBackupExtras.normalizeTheme("blue"))
    }
}
