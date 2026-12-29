package com.dongdong.unlock

import android.os.SystemClock
import android.view.View
import android.widget.TextView
import com.dongdong.unlock.UnlockAccessibilityService.Companion.LAUNCH_SETTLE_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.LAUNCH_UNLOCK_DELAY_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.LOCK_NOTICE_FADE_IN_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.LOCK_NOTICE_FADE_OUT_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.LOCK_NOTICE_HOLD_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.MEDIA_DOTS_FADE_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.START_HINT_FADE_IN_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.START_HINT_FADE_OUT_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.START_HINT_HIDDEN_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.START_HINT_RETRY_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.START_HINT_VISIBLE_MS
import java.io.File

/** 游戏启动（失败提示 / 可启动判定 / START 提示周期 / preflight 与启动）；状态仍在服务里（纯搬家）。 */
internal class GameLaunchController(private val host: UnlockAccessibilityService) {
    private val TAG get() = UnlockAccessibilityService.TAG
    private val mainHandler get() = host.mainHandler
    private val lockCycleState get() = host.lockCycleState
    private val pressCounter get() = host.pressCounter
    private val lockHintView: TextView? get() = host.lockHintView
    private val lockSwipeHintView: TextView? get() = host.lockSwipeHintView
    private val lockNoticeViews: Array<TextView?> get() = host.lockNoticeViews
    private val lockNoticeHide get() = host.lockNoticeHide
    private val romIndex: RomIndex get() = host.romIndex
    private val progressView: DotProgressView? get() = host.progressView
    private val startHintView: TextView? get() = host.startHintView
    private val gameLaunchEnabledCache: Boolean get() = host.gameLaunchEnabledCache
    private val resetPresses get() = host.resetPresses
    private val launchSettleEnd get() = host.launchSettleEnd
    private val launchConfirmRun get() = host.launchConfirmRun
    private val resumeMediaRotation get() = host.resumeMediaRotation
    private val mediaDotsStep get() = host.mediaDotsStep
    private val dimMediaScreensaver get() = host.dimMediaScreensaver
    private val autoOffMediaScreensaver get() = host.autoOffMediaScreensaver
    private val mediaSleepTick get() = host.mediaSleepTick

    private var presentedClip: MediaClip?
        get() = host.presentedClip
        set(value) { host.presentedClip = value }
    private var startTripleClipId: String?
        get() = host.startTripleClipId
        set(value) { host.startTripleClipId = value }
    private var launchSettleUntil: Long
        get() = host.launchSettleUntil
        set(value) { host.launchSettleUntil = value }
    private var launchHoldPending: Boolean
        get() = host.launchHoldPending
        set(value) { host.launchHoldPending = value }
    private var pendingLaunchClip: MediaClip?
        get() = host.pendingLaunchClip
        set(value) { host.pendingLaunchClip = value }
    private var startHintCycleRunning: Boolean
        get() = host.startHintCycleRunning
        set(value) { host.startHintCycleRunning = value }
    private var mediaActive: Boolean
        get() = host.mediaActive
        set(value) { host.mediaActive = value }
    private var mediaPresentationStarted: Boolean
        get() = host.mediaPresentationStarted
        set(value) { host.mediaPresentationStarted = value }
    private var mediaAutoOffScheduled: Boolean
        get() = host.mediaAutoOffScheduled
        set(value) { host.mediaAutoOffScheduled = value }
    private var mediaDotsCount: Int
        get() = host.mediaDotsCount
        set(value) { host.mediaDotsCount = value }
    private var mediaDotsShown: Boolean
        get() = host.mediaDotsShown
        set(value) { host.mediaDotsShown = value }

    private fun cancelAdvance() = host.cancelAdvance()
    private fun fadeMediaDotsOut() = host.fadeMediaDotsOut()
    private fun updateProgress() = host.updateProgress()
    private fun unlock(hapticFeedback: Boolean, delayMillis: Long = 0L) = host.unlock(hapticFeedback, delayMillis)

    internal fun lockNoticeRes(index: Int): Int = when (index) {
        0 -> R.string.game_start_rom_missing
        1 -> R.string.game_start_emulator_missing
        else -> R.string.game_start_failed
    }

    private fun lockNoticeIndex(resId: Int): Int = when (resId) {
        R.string.game_start_rom_missing -> 0
        R.string.game_start_emulator_missing -> 1
        else -> 2
    }

    private fun showLockNotice(resId: Int) {
        val index = lockNoticeIndex(resId)
        Diag.i(TAG, "launch| notice=" + host.getString(resId))
        mainHandler.removeCallbacks(lockNoticeHide)
        lockNoticeViews.forEachIndexed { i, view ->
            if (view == null) return@forEachIndexed
            view.animate().cancel()
            if (i == index) {
                view.animate().alpha(1f).setDuration(LOCK_NOTICE_FADE_IN_MS).start()
            } else if (view.alpha > 0f) {
                view.animate().alpha(0f).setDuration(LOCK_NOTICE_FADE_OUT_MS).start()
            }
        }
        if (lockNoticeViews[index] != null) {
            mainHandler.postDelayed(lockNoticeHide, LOCK_NOTICE_FADE_IN_MS + LOCK_NOTICE_HOLD_MS)
        }
    }

    internal fun hideLockNotice() {
        mainHandler.removeCallbacks(lockNoticeHide)
        lockNoticeViews.forEach { view ->
            if (view != null) {
                view.animate().cancel()
                view.alpha = 0f
            }
        }
    }

    /** ID-007 R2: 当前呈现帧是否具备启动资格（开关开 / 媒体呈现中 / 索引有唯一映射）。 */
    internal fun isLaunchablePresented(): Boolean {
        val clip = presentedClip ?: return false
        if (!lockCycleState.isLocked || !mediaActive || !mediaPresentationStarted) return false
        if (!gameLaunchEnabledCache) return false
        return romIndex.launchPlanFor(clip) != null
    }

    /** ID-019: 帧切换/索引变化/设置变化后同步 ▶ 启动态与「按 START 启动」提示（只动绘制态与 alpha）。 */
    internal fun refreshLaunchVisual() {
        val launchable = isLaunchablePresented()
        val dots = progressView
        if (dots != null) {
            // ID-127：只有可启动帧上按的是 START（且计数未清零）第三位才画 ▶。
            val launchGlyph = GameLaunchPolicy.launchGlyphVisible(
                launchable = launchable,
                pressCount = pressCounter.count,
                lastKeyCode = pressCounter.lastKeyCode,
            )
            dots.setLaunchMode(launchGlyph, UiPalette.GAME_LAUNCH_ACCENT)
            if (!launchable) dots.cancelPulse()
        }
        updateStartHint(launchable)
    }

    private val startHintReveal: Runnable = Runnable {
        if (!isLaunchablePresented()) return@Runnable
        if (lockPromptStillVisible()) {
            mainHandler.postDelayed(startHintReveal, START_HINT_RETRY_MS)
            return@Runnable
        }
        beginStartHintCycle()
    }

    // 用户 2026-12-25：提示贴下沿并低频忽隐忽现；只跑一个 TextView 的 alpha，停时不占线程。
    private val startHintFadeOut: Runnable = Runnable {
        if (!startHintCycleRunning) return@Runnable
        if (!isLaunchablePresented()) {
            stopStartHintCycle()
            return@Runnable
        }
        val hint = startHintView ?: return@Runnable
        hint.animate().cancel()
        hint.animate().alpha(0f).setDuration(START_HINT_FADE_OUT_MS).start()
        mainHandler.removeCallbacks(startHintFadeIn)
        mainHandler.postDelayed(
            startHintFadeIn,
            START_HINT_FADE_OUT_MS + START_HINT_HIDDEN_MS,
        )
    }

    private val startHintFadeIn: Runnable = Runnable {
        if (!startHintCycleRunning) return@Runnable
        if (!isLaunchablePresented()) {
            stopStartHintCycle()
            return@Runnable
        }
        val hint = startHintView ?: return@Runnable
        hint.animate().cancel()
        hint.animate().alpha(1f).setDuration(START_HINT_FADE_IN_MS).start()
        mainHandler.removeCallbacks(startHintFadeOut)
        mainHandler.postDelayed(
            startHintFadeOut,
            START_HINT_FADE_IN_MS + START_HINT_VISIBLE_MS,
        )
    }

    private fun beginStartHintCycle() {
        val hint = startHintView ?: return
        if (startHintCycleRunning) return
        startHintCycleRunning = true
        mainHandler.removeCallbacks(startHintFadeOut)
        mainHandler.removeCallbacks(startHintFadeIn)
        hint.animate().cancel()
        hint.animate().alpha(1f).setDuration(START_HINT_FADE_IN_MS).start()
        mainHandler.postDelayed(
            startHintFadeOut,
            START_HINT_FADE_IN_MS + START_HINT_VISIBLE_MS,
        )
    }

    internal fun cancelStartHintCycle() {
        startHintCycleRunning = false
        mainHandler.removeCallbacks(startHintReveal)
        mainHandler.removeCallbacks(startHintFadeOut)
        mainHandler.removeCallbacks(startHintFadeIn)
    }

    private fun stopStartHintCycle() {
        cancelStartHintCycle()
        val hint = startHintView ?: return
        hint.animate().cancel()
        if (hint.alpha > 0.01f) {
            hint.animate().alpha(0f).setDuration(START_HINT_FADE_OUT_MS).start()
        } else {
            hint.alpha = 0f
        }
    }

    /** 默认外观的「按同一按键3次解锁 / 或滑动屏幕解锁」还在淡出时，先不叠「按 START 启动」。 */
    private fun lockPromptStillVisible(): Boolean {
        val hintVisible = lockHintView?.let {
            it.visibility == View.VISIBLE && it.alpha > 0.01f
        } ?: false
        val swipeVisible = lockSwipeHintView?.let {
            it.visibility == View.VISIBLE && it.alpha > 0.01f
        } ?: false
        return hintVisible || swipeVisible
    }

    internal fun updateStartHint(show: Boolean) {
        val hint = startHintView ?: return
        if (show) {
            if (startHintCycleRunning) return
            mainHandler.removeCallbacks(startHintReveal)
            if (!lockPromptStillVisible()) {
                beginStartHintCycle()
            } else {
                hint.animate().cancel()
                hint.alpha = 0f
                mainHandler.postDelayed(startHintReveal, START_HINT_RETRY_MS)
            }
        } else {
            stopStartHintCycle()
        }
    }

    /**
     * ID-007 R2: 第三下 START 的唯一启动入口。所有 preflight 失败都不调用 unlock()：
     * 提示一句、重置计数并恢复轮播/息屏计时，留在当前锁屏可重试。
     */
    internal fun attemptGameLaunch(clip: MediaClip) {
        val settings = MediaScreensaverSettingsStore.load(host)
        val current = presentedClip
        val sameClip = current != null &&
            GameLaunchPolicy.clipIdentity(current) == GameLaunchPolicy.clipIdentity(clip)
        val plan = if (sameClip) romIndex.launchPlanFor(clip) else null
        val romFile = plan?.let { File(it.romPath) }
        val romReadable = romFile != null && romFile.isFile && romFile.canRead()
        val packageName = if (romReadable) GameLauncher.resolvePackage(host) else null
        val args = if (packageName != null && romFile != null) {
            GameLauncher.launchArgs(clip.library, clip.system, packageName, romFile.absolutePath)
        } else {
            null
        }
        val outcome = GameLaunchPolicy.preflightOutcome(
            settingEnabled = settings.gameLaunchEnabled,
            sameClip = sameClip,
            hasPlan = plan != null,
            romReadable = romReadable,
            emulatorResolved = args != null,
        )
        val identity = GameLaunchPolicy.clipIdentity(clip)
        when (outcome) {
            GameLaunchOutcome.OK -> Unit
            GameLaunchOutcome.ABORTED -> {
                Diag.i(
                    TAG,
                    "launch| abort clip=" + identity + " enabled=" + settings.gameLaunchEnabled +
                        " same_clip=" + sameClip + " plan=" + (plan != null),
                )
                resetLaunchAttempt()
                return
            }
            GameLaunchOutcome.ROM_MISSING -> {
                Diag.w(TAG, "launch| rom_missing clip=" + identity + " rom=" + (plan?.romPath ?: ""))
                showLockNotice(R.string.game_start_rom_missing)
                resetLaunchAttempt()
                return
            }
            GameLaunchOutcome.EMULATOR_MISSING -> {
                Diag.w(TAG, "launch| emulator_missing clip=" + identity)
                showLockNotice(R.string.game_start_emulator_missing)
                resetLaunchAttempt()
                return
            }
            GameLaunchOutcome.LAUNCH_ERROR -> Unit
        }
        val launchArgs = args ?: return
        Diag.i(
            TAG,
            "launch| attempt clip=" + identity + " pkg=" + launchArgs.packageName +
                " core=" + launchArgs.libretroPath + " rom=" + launchArgs.romPath,
        )
        val failure = runCatching { host.startActivity(GameLauncher.buildIntent(launchArgs)) }.exceptionOrNull()
        if (GameLaunchPolicy.startActivityOutcome(failure == null) != GameLaunchOutcome.OK) {
            Diag.w(TAG, "launch| start_failed clip=" + identity + " pkg=" + launchArgs.packageName, failure)
            showLockNotice(R.string.game_start_failed)
            resetLaunchAttempt()
            return
        }
        launchSettleUntil = SystemClock.uptimeMillis() + LAUNCH_SETTLE_MS
        mainHandler.removeCallbacks(launchSettleEnd)
        mainHandler.postDelayed(launchSettleEnd, LAUNCH_SETTLE_MS)
        Diag.i(
            TAG,
            "launch| started clip=" + identity + " pkg=" + launchArgs.packageName +
                " settle=" + LAUNCH_SETTLE_MS + "ms",
        )
        // 必须先 startActivity 再 unlock()：复用现有淡出/隐藏浮层收尾，让 RetroArch 显示出来。
        // 录屏/日志实测 RA 启动过渡约 0.75s、真实首帧约 1.0-1.2s；期间必须保持锁屏不透明，
        // 否则会露出底层桌面/启动器过渡截图。只延迟淡出起点并跳过媒体淡出，不改窗口尺寸/层级。
        launchHoldPending = true
        cancelAdvance()
        mainHandler.removeCallbacks(mediaSleepTick)
        mainHandler.removeCallbacks(dimMediaScreensaver)
        mainHandler.removeCallbacks(autoOffMediaScreensaver)
        mediaAutoOffScheduled = false
        unlock(false, LAUNCH_UNLOCK_DELAY_MS)
    }

    private fun resetLaunchAttempt() {
        startTripleClipId = null
        pendingLaunchClip = null
        mainHandler.removeCallbacks(launchConfirmRun)
        mainHandler.removeCallbacks(launchSettleEnd)
        launchSettleUntil = 0L
        mainHandler.removeCallbacks(resetPresses)
        mainHandler.removeCallbacks(mediaDotsStep)
        pressCounter.reset()
        progressView?.cancelPulse()
        if (mediaActive) {
            mediaDotsShown = false
            mediaDotsCount = 0
            fadeMediaDotsOut()
            updateProgress()
            mainHandler.removeCallbacks(resumeMediaRotation)
            mainHandler.postDelayed(resumeMediaRotation, MEDIA_DOTS_FADE_MS)
        } else {
            updateProgress()
        }
        refreshLaunchVisual()
    }
}
