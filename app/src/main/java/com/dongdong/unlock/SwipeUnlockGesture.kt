package com.dongdong.unlock

/**
 * 1.8.8 (066): the swipe now reports how far the finger has travelled, so the three dots can
 * light up one by one while the finger is still down.
 *
 * The progress callback fires on the UI thread from ACTION_MOVE. It is rate limited to whole
 * percent steps and never allocates, because MOVE can arrive 60+ times a second on the lock
 * screen overlay.
 */
internal class SwipeUnlockGesture(
    minimumDistance: Float,
    private val onProgress: ((Float) -> Unit)? = null,
) {
    private val minimumDistanceSquared: Float
    private var startX = 0f
    private var startY = 0f
    private var tracking = false
    private var lastReported = -1

    init {
        require(minimumDistance > 0f) { "minimumDistance must be positive" }
        minimumDistanceSquared = minimumDistance * minimumDistance
    }

    fun start(x: Float, y: Float) {
        startX = x
        startY = y
        tracking = true
        lastReported = -1
        report(0f)
    }

    /** Called from ACTION_MOVE; a no-op until [start] was seen. */
    fun move(x: Float, y: Float) {
        if (!tracking) return
        val deltaX = x - startX
        val deltaY = y - startY
        val distanceSquared = deltaX * deltaX + deltaY * deltaY
        val fraction = if (minimumDistanceSquared <= 0f) 1f else {
            (distanceSquared / minimumDistanceSquared).coerceIn(0f, 1f)
        }
        report(fraction)
    }

    fun finish(x: Float, y: Float): Boolean {
        if (!tracking) return false
        tracking = false
        report(0f)
        val deltaX = x - startX
        val deltaY = y - startY
        return deltaX * deltaX + deltaY * deltaY >= minimumDistanceSquared
    }

    fun cancel() {
        tracking = false
        report(0f)
    }

    private fun report(fraction: Float) {
        val callback = onProgress ?: return
        val percent = (fraction * 100f).toInt()
        if (percent == lastReported) return
        lastReported = percent
        callback(fraction)
    }
}
