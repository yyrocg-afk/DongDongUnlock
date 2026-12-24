package com.dongdong.unlock

import android.content.Context
import android.graphics.Bitmap

/**
 * Keeps the lock-screen background decoded in memory so a recreated or reused overlay can draw
 * the selected image on its very first frame instead of briefly showing the default background.
 */
internal object LockBackgroundImageCache {
    private val lock = Any()

    @Volatile
    private var cachedUri: String? = null

    @Volatile
    private var cachedBitmap: Bitmap? = null

    private var loadingUri: String? = null
    private val pending = HashMap<String, MutableList<(Bitmap?) -> Unit>>()

    fun get(uri: String): Bitmap? {
        val bitmap = cachedBitmap ?: return null
        return if (cachedUri == uri && !bitmap.isRecycled) bitmap else null
    }

    fun put(uri: String, bitmap: Bitmap) {
        synchronized(lock) {
            cachedUri = uri
            cachedBitmap = bitmap
            if (loadingUri == uri) loadingUri = null
        }
    }

    /**
     * Decodes the image ahead of the next overlay creation. Safe to call repeatedly; a newer URI
     * supersedes an in-flight request, and only the image for the latest selection is cached.
     * [onLoaded] is invoked on the loader thread for background work and may be called with null
     * when the request is superseded or the image cannot be decoded; callers post UI work to main.
     */
    fun preload(
        context: Context,
        uri: String,
        targetWidth: Int,
        targetHeight: Int,
        blocking: Boolean = false,
        onLoaded: ((Bitmap?) -> Unit)? = null,
    ) {
        var cached: Bitmap? = null
        var superseded: List<(Bitmap?) -> Unit> = emptyList()
        var start = false
        var alreadyLoading = false
        synchronized(lock) {
            val ready = cachedBitmap
            if (ready != null && cachedUri == uri && !ready.isRecycled) {
                cached = ready
            } else if (loadingUri == uri) {
                if (onLoaded != null) pending.getOrPut(uri) { ArrayList() }.add(onLoaded)
                alreadyLoading = true
            } else {
                loadingUri?.let { running ->
                    if (running != uri) superseded = pending.remove(running) ?: emptyList()
                }
                loadingUri = uri
                if (onLoaded != null) pending.getOrPut(uri) { ArrayList() }.add(onLoaded)
                start = true
            }
        }
        superseded.forEach { it(null) }
        if (cached != null) {
            onLoaded?.invoke(cached)
            return
        }
        if (alreadyLoading || !start) return

        val load = Runnable {
            val bitmap = LockBackgroundImageLoader.load(
                context.applicationContext,
                uri,
                targetWidth,
                targetHeight,
            )
            var result: Bitmap? = null
            var callbacks: List<(Bitmap?) -> Unit> = emptyList()
            synchronized(lock) {
                if (loadingUri == uri) {
                    callbacks = pending.remove(uri) ?: emptyList()
                    if (bitmap != null) {
                        cachedUri = uri
                        cachedBitmap = bitmap
                        result = bitmap
                    }
                    loadingUri = null
                } else {
                    callbacks = pending.remove(uri) ?: emptyList()
                    result = null
                }
            }
            callbacks.forEach { it(result) }
        }

        if (blocking) {
            load.run()
        } else {
            Thread(load, "LockBackgroundPreload").start()
        }
    }
}
