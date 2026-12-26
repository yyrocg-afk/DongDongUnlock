package com.dongdong.unlock

import android.content.Context

/**
 * 1.8.9 (083): the games the user tapped the heart on. Identity is `library|system|title` — the
 * cover path would break as soon as ES-DE re-scrapes and renames a file, while the platform and
 * title are what the info line actually shows. Deliberately kept out of
 * [MediaScreensaverSettings]: favourites are content, not appearance, and must survive
 * "restore defaults" on the lock-screen look.
 */
internal object MediaFavorites {

    private const val PREFERENCES_NAME = "media_favorites"
    private const val TAG = "TripleUnlock"

    fun idOf(clip: MediaClip): String = "${clip.library}|${clip.system}|${clip.title}"

    fun isFavorite(context: Context, clip: MediaClip): Boolean {
        val id = idOf(clip)
        return !id.endsWith("||") && all(context).contains(id)
    }

    /** Flips the favourite state and returns the new one. */
    fun toggle(context: Context, clip: MediaClip): Boolean {
        val id = idOf(clip)
        val current = all(context)
        val nowFavorite = !current.contains(id)
        val next = if (nowFavorite) current + id else current - id
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_IDS, next)
            .apply()
        runCatching {
            Diag.i(TAG, "media| fav ${if (nowFavorite) "on" else "off"} $id")
        }
        return nowFavorite
    }

    fun all(context: Context): Set<String> =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_IDS, emptySet())
            ?.toSet()
            .orEmpty()

    fun clear(context: Context) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE).edit().clear().apply()
    }

    /** 2.0.0 (ID-139): backup restore replaces the whole set; an empty set clears the favourites. */
    fun replaceAll(context: Context, ids: Set<String>) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_IDS, ids.toSet())
            .apply()
    }

    private const val KEY_IDS = "ids"
}
