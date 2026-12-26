package com.dongdong.unlock

import android.content.Context
import android.content.SharedPreferences

internal enum class RevealPace {
    STANDARD,
    SLOW,
}

internal data class LockBehavior(
    val animationEnabled: Boolean,
    val screenOffSeconds: Int,
    val revealPace: RevealPace,
    val hapticTiersEnabled: Boolean,
    /** 1.5.10: vibration length in ms for the first, second and third dot press. -1 = no vibration. */
    val hapticTierMs: List<Int>,
)

internal object LockBehaviorSettings {
    const val DEFAULT_ANIMATION_ENABLED = true
    const val MIN_SCREEN_OFF_SECONDS = 3
    const val MAX_SCREEN_OFF_SECONDS = 30
    const val DEFAULT_SCREEN_OFF_SECONDS = 10
    // 2026-12-26（ID-132）：用户要求「启动动画（亮屏过渡动画）」预设值调为标准。
    val DEFAULT_REVEAL_PACE = RevealPace.STANDARD
    const val DEFAULT_HAPTIC_TIERS_ENABLED = true

    /**
     * 1.5.10: the panel advertises no amplitude control (VibratorInfo mMaxAmplitudes count=0), so
     * HapticFeedbackConstants collapsed to one and the same buzz and the three tiers could not be
     * told apart. Length is the only dimension left, and a one-shot pulse of a known number of
     * milliseconds is also what a short tick sounds like at 18 ms versus 200 ms.
     */
    const val HAPTIC_OFF = -1
    const val HAPTIC_MS_VERY_LIGHT = 18
    const val HAPTIC_MS_LIGHT = 32
    const val HAPTIC_MS_MEDIUM = 50
    const val HAPTIC_MS_HEAVY = 80
    const val HAPTIC_MS_VERY_HEAVY = 130
    const val HAPTIC_MS_EXTREME = 200

    /** Used when the tiers are switched off: one flat tap for every press. */
    const val HAPTIC_MS_FLAT = HAPTIC_MS_LIGHT

    /**
     * 1.5.11: the user asked for 轻 / 中 / 很重 as the out-of-the-box ladder; with the old
     * 32/50/80 ms spread the third press was not clearly heavier than the second.
     */
    val DEFAULT_HAPTIC_TIER_MS: List<Int> = listOf(
        HAPTIC_MS_LIGHT,
        HAPTIC_MS_MEDIUM,
        HAPTIC_MS_VERY_HEAVY,
    )

    /** Lengths the settings screen may offer, weakest first. */
    val SUPPORTED_HAPTIC_MS: List<Int> = listOf(
        HAPTIC_MS_VERY_LIGHT,
        HAPTIC_MS_LIGHT,
        HAPTIC_MS_MEDIUM,
        HAPTIC_MS_HEAVY,
        HAPTIC_MS_VERY_HEAVY,
        HAPTIC_MS_EXTREME,
    )

    val HAPTIC_CHOICES: List<Int> = SUPPORTED_HAPTIC_MS + HAPTIC_OFF

    private const val PREFERENCES_NAME = "lock_behavior"
    private const val KEY_ANIMATION_ENABLED = "animation_enabled"
    private const val KEY_SCREEN_OFF_SECONDS = "screen_off_seconds"
    private const val KEY_REVEAL_PACE = "reveal_pace"
    private const val KEY_HAPTIC_TIERS_ENABLED = "haptic_tiers_enabled"
    // 1.5c stored HapticFeedbackConstants (0/1/3/4/16/17) under "haptic_tier_tick_N"; keeping a
    // new key name means an upgraded install cannot read those as milliseconds, and the check
    // below still guards hand-edited files and backups from another build.
    private const val KEY_HAPTIC_TIER_MS = "haptic_tier_ms"

    fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): LockBehavior {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val revealPace = runCatching {
            RevealPace.valueOf(
                preferences.getString(KEY_REVEAL_PACE, DEFAULT_REVEAL_PACE.name)
                    ?: DEFAULT_REVEAL_PACE.name,
            )
        }.getOrDefault(DEFAULT_REVEAL_PACE)
        return LockBehavior(
            animationEnabled = preferences.getBoolean(
                KEY_ANIMATION_ENABLED,
                DEFAULT_ANIMATION_ENABLED,
            ),
            screenOffSeconds = preferences.getInt(
                KEY_SCREEN_OFF_SECONDS,
                DEFAULT_SCREEN_OFF_SECONDS,
            ).coerceIn(MIN_SCREEN_OFF_SECONDS, MAX_SCREEN_OFF_SECONDS),
            revealPace = revealPace,
            hapticTiersEnabled = preferences.getBoolean(
                KEY_HAPTIC_TIERS_ENABLED,
                DEFAULT_HAPTIC_TIERS_ENABLED,
            ),
            hapticTierMs = loadHapticTierMs(preferences),
        )
    }

    /**
     * A stored value can come from a hand-edited preference file or from a backup made on a newer
     * build, so anything outside [SUPPORTED_HAPTIC_MS] (and not [HAPTIC_OFF]) falls back to the
     * default for that tier.
     */
    private fun loadHapticTierMs(preferences: SharedPreferences): List<Int> =
        (1..3).map { tier ->
            val fallback = DEFAULT_HAPTIC_TIER_MS[tier - 1]
            val stored = preferences.getInt(KEY_HAPTIC_TIER_MS + "_" + tier, fallback)
            if (stored in SUPPORTED_HAPTIC_MS || stored == HAPTIC_OFF) stored else fallback
        }

    fun setAnimationEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putBoolean(KEY_ANIMATION_ENABLED, enabled)
            .apply()
    }

    fun setScreenOffSeconds(context: Context, seconds: Int) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putInt(
                KEY_SCREEN_OFF_SECONDS,
                seconds.coerceIn(MIN_SCREEN_OFF_SECONDS, MAX_SCREEN_OFF_SECONDS),
            )
            .apply()
    }

    fun setRevealPace(context: Context, pace: RevealPace) {
        // Use commit() here. The service may be killed during a long screen-off; if the
        // preference write is still queued, the next start would fall back to SLOW and the
        // STANDARD animation would suddenly look slower.
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putString(KEY_REVEAL_PACE, pace.name)
            .commit()
    }

    /** 1.5b §⑥: light / medium / confirm haptics on the three dots, instead of one flat tap. */
    fun setHapticTiersEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .putBoolean(KEY_HAPTIC_TIERS_ENABLED, enabled)
            .commit()
    }

    /**
     * 1.5.10: per-press vibration length. commit() for the same reason as [setRevealPace] - the
     * lock screen may be asleep for hours and an apply() that never reached disk would silently
     * revert to the default feel.
     */
    fun setHapticTierMs(context: Context, lengths: List<Int>) {
        val editor = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE).previewSafeEdit()
        for (tier in 1..3) {
            val fallback = DEFAULT_HAPTIC_TIER_MS[tier - 1]
            val length = lengths.getOrNull(tier - 1) ?: fallback
            editor.putInt(
                KEY_HAPTIC_TIER_MS + "_" + tier,
                if (length in SUPPORTED_HAPTIC_MS || length == HAPTIC_OFF) length else fallback,
            )
        }
        editor.commit()
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .previewSafeEdit()
            .clear()
            .apply()
    }
}
