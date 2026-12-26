package com.dongdong.unlock

import android.view.KeyEvent

/**
 * ID-007 R2 批 2：三击解码与启动 preflight 的纯逻辑（不碰 Service/View，可 JVM 单测）。
 *
 * pressCounter 仍是唯一计数器：可启动帧上的 START 序列就是「同键三击且键为 START」；
 * 这里只决定这一刻的完成/启动分叉并维护帧身份 startClipId。
 */
internal enum class GameLaunchOutcome {
    OK,
    ABORTED,
    ROM_MISSING,
    EMULATOR_MISSING,
    LAUNCH_ERROR,
}

internal object GameLaunchPolicy {
    const val START_KEY = KeyEvent.KEYCODE_BUTTON_START

    data class PressResult(
        val complete: Boolean,
        val launch: Boolean,
        val startClipId: String?,
    )

    /** R2 §3.6 伪代码：计数后、完成分支前钉帧；中途换帧则清零并以本下重新计 1。 */
    fun recordPress(
        counter: TriplePressCounter,
        keyCode: Int,
        now: Long,
        gapMs: Long,
        launchable: Boolean,
        clipId: String?,
        startClipId: String?,
    ): PressResult {
        var complete = counter.recordPress(keyCode, now, gapMs)
        var nextStart = startClipId
        if (keyCode == START_KEY && launchable && clipId != null) {
            if (counter.count == 1) {
                nextStart = clipId
            } else if (startClipId != clipId) {
                counter.reset()
                complete = counter.recordPress(keyCode, now, gapMs)
                nextStart = clipId
            }
        } else {
            nextStart = null
        }
        val launch = complete && keyCode == START_KEY && launchable &&
            clipId != null && nextStart == clipId
        if (launch) nextStart = null
        return PressResult(complete, launch, nextStart)
    }

    /** 帧身份：库|平台|标题|封面路径（R2 §3.6）。 */
    fun clipIdentity(clip: MediaClip): String =
        clip.library + "|" + clip.system + "|" + clip.title + "|" + clip.cover.path

    /**
     * 触发瞬间的 preflight 结果映射（R2 §5.4 / §6.1）：
     * 开关关 / 帧已变 / 无映射 → ABORTED（不提示，不算可启动帧）；
     * ROM 不可读 → ROM_MISSING；RA 解析不到 → EMULATOR_MISSING。
     */
    fun preflightOutcome(
        settingEnabled: Boolean,
        sameClip: Boolean,
        hasPlan: Boolean,
        romReadable: Boolean,
        emulatorResolved: Boolean,
    ): GameLaunchOutcome = when {
        !settingEnabled || !sameClip || !hasPlan -> GameLaunchOutcome.ABORTED
        !romReadable -> GameLaunchOutcome.ROM_MISSING
        !emulatorResolved -> GameLaunchOutcome.EMULATOR_MISSING
        else -> GameLaunchOutcome.OK
    }

    fun startActivityOutcome(success: Boolean): GameLaunchOutcome =
        if (success) GameLaunchOutcome.OK else GameLaunchOutcome.LAUNCH_ERROR

    /**
     * ID-127：进度点第三位画暖色 ▶ 的条件——可启动帧正在呈现，且当前按键序列按的是 START
     * （按其他键、未按键、超时重置后都保持普通三态点）。
     */
    fun launchGlyphVisible(launchable: Boolean, pressCount: Int, lastKeyCode: Int): Boolean =
        launchable && pressCount > 0 && lastKeyCode == START_KEY
}
