package com.dongdong.unlock

internal class TriplePressCounter(
    private val requiredPresses: Int,
    private val defaultMaximumGapMillis: Long,
) {
    var count: Int = 0
        private set
    private var keyCode = 0
    private var lastPressAt = 0L

    init {
        require(requiredPresses > 0) { "requiredPresses must be positive" }
        require(defaultMaximumGapMillis >= 0L) { "maximumGapMillis must not be negative" }
    }

    fun recordPress(
        pressedKeyCode: Int,
        elapsedRealtimeMillis: Long,
        maximumGapMillis: Long = defaultMaximumGapMillis,
    ): Boolean {
        count = if (
            count == 0 ||
            pressedKeyCode != keyCode ||
            elapsedRealtimeMillis - lastPressAt > maximumGapMillis
        ) {
            1
        } else {
            count + 1
        }
        keyCode = pressedKeyCode
        lastPressAt = elapsedRealtimeMillis
        return count >= requiredPresses
    }

    /** 1.9.7 (059): the Konami fork needs to know which key the first presses were. */
    val lastKeyCode: Int
        get() = keyCode

    fun reset() {
        count = 0
        keyCode = 0
        lastPressAt = 0L
    }
}
