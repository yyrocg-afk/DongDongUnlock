package com.dongdong.unlock

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.database.ContentObserver
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import java.io.File
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.RelativeSizeSpan
import android.text.style.TypefaceSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.roundToInt

class UnlockAccessibilityService : AccessibilityService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pressCounter = TriplePressCounter(TRIPLE_PRESS_REQUIRED, MAX_PRESS_GAP_MS)
    // 1.8.8 (065 / Q1=B): tapping the centre icon runs its own three-tap counter. The two sets
    // clear each other, so a mixed tap-tap-key sequence never unlocks by accident.
    private val iconPressCounter = TriplePressCounter(TRIPLE_PRESS_REQUIRED, MAX_PRESS_GAP_MS)
    // WO-07 4.3：三击进行中（第 1–2 下已计且未超 MAX_PRESS_GAP_MS）时不让强制揭盖抢跑
    // （S2a-T2 第三下迟到时 cover_open_forced 先开盖、一帧后解锁收尾重置图层 → flash JUMP）。
    // TriplePressCounter 不暴露 lastPressAt，这里另记最近一下的 elapsedRealtime 与推迟起点。
    private var pressProgressAt = 0L
    private var iconPressProgressAt = 0L
    private var coverPressDeferStartedAt = 0L
    private var swipeLit = 0
    private var swipeFraction = 0f
    private val lockCycleState = LockCycleState()
    private var windowManager: WindowManager? = null
    private var powerManager: PowerManager? = null
    private var batteryManager: BatteryManager? = null
    private var lockOverlay: View? = null
    private var lockContentView: FrameLayout? = null
    private var lockDetailView: FrameLayout? = null
    private var lockHintView: TextView? = null
    private var lockSwipeHintView: TextView? = null
    private var lockStatusBarView: View? = null
    private var lockBackgroundImageView: ImageView? = null
    // WO-04 缺口2：背景图解码可能早于视图首次 attach（冷启动建树到首帧 traversal 之间约 91ms），
    // 旧回调在 isAttachedToWindow=false 时直接丢弃且不再重试。暂存待应用的位图，attach 时
    // 校验视图身份与 URI 后 setImageBitmap + fadeInLockBackground()。
    private var pendingBackgroundView: ImageView? = null
    private var pendingBackgroundUri: String? = null
    private var pendingBackgroundBitmap: Bitmap? = null
    // WO-07 4.4（ID-190）：重启后首次绑定常早于外置存储挂载，解码失败（返回 null）旧代码直接
    // 丢弃且永不重试，预建浮层整场停在黑底。记在途请求 + 退避重试，失败自动重试，存储就绪/
    // 亮熄屏事件再触发。
    private var backgroundLoadInFlightUri: String? = null
    private var backgroundLoadInFlightView: ImageView? = null
    private val backgroundLoadRetry = BackgroundLoadRetryPolicy()
    private val backgroundLoadRetryRunnable = Runnable { retryBackgroundLoad() }
    // 1.9.8 follow-up: solid colour background is its own layer above the always-black root, so
    // the slow reveal can keep the panel black through the icon/hint stages and fade the chosen
    // colour in on the same wallpaper stage a background photo uses.
    private var lockSolidBackgroundView: View? = null
    private var mediaContainer: FrameLayout? = null
    // Two backdrop layers cross faded by view alpha. A single view driven by
    // TransitionDrawable snapped to the new blur in one frame under the RenderEffect, which
    // read as a flash on every cover change.
    private var mediaBackdropViews: Array<ImageView>? = null
    private var activeBackdropIndex = 0
    private var backdropBlurInstalled = false
    // Two cover layers cross faded by view alpha. TransitionDrawable reported the intrinsic
    // size of its first layer, so a cover change between two aspect ratios could be drawn at
    // the previous image's ratio until the next relayout (the "wrong proportions" glitch).
    private var mediaCoverViews: Array<ImageView>? = null
    private var box3dArt: CornerArt? = null
    private var physicalArt: CornerArt? = null
    private var activeCoverIndex = 0
    private var mediaInfoViews: Array<TextView>? = null
    // 1.8.9 (083): the clip whose info line is on screen, so a heart tap knows what it toggles.
    private var infoClip: MediaClip? = null
    private var activeInfoIndex = 0
    // 1.7.1 (046): the logo slot draws against its corner instead of a hard-coded FIT_END.
    private var mediaLogoViews: Array<CornerArtView>? = null
    private var activeLogoIndex = 0
    private var mediaScanlineView: View? = null
    private var lockHomeIconView: HomeIconView? = null

    // 1.9.7 (059): the code itself, plus the flag that keeps the celebration from unlocking twice.
    private val konamiGate = KonamiGate()
    private var konamiPlaying = false
    private var konamiBearView: android.widget.ImageView? = null
    private val konamiRipples = arrayOfNulls<TapRippleView>(2)
    private var volumeHudView: VolumeHudView? = null
    // ID-007 R2 批 2: 三种失败提示各预建一个 TextView（建树时 setText），显示期只动 alpha。
    private val lockNoticeViews = arrayOfNulls<TextView>(LOCK_NOTICE_COUNT)
    // 实际呈现在面板上的条目（showMediaCover().present() 赋值）与 START 三击钉住的帧身份。
    private var presentedClip: MediaClip? = null
    private var startTripleClipId: String? = null
    // 启动成功后的短吞键窗，避免模拟器冷启动期间按键落到桌面。
    private var launchSettleUntil = 0L
    // 启动过渡垫：保持锁屏原画面不透明，等 RetroArch 真实首帧出来再让 unlock() 淡出。
    private var launchHoldPending = false
    // ID-019 第三下 150ms 确认态：先让三点全亮/▶ 高亮与重震走完，再进入 preflight/启动。
    private var pendingLaunchClip: MediaClip? = null
    // 1.7.1 (006): volume keys never reach onKeyEvent on this ROM (the system consumes them and
    // only the level changes), so the HUD is driven by the persisted volume setting instead.
    private val volumeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            if (lockCycleState.isLocked) showVolumeHud()
        }
    }
    private var volumeObserverRegistered = false
    // The lock window has focus, so it sees the volume keys even though the accessibility key
    // filter does not. The system applies the change first; the HUD reads the level shortly after.
    private val volumeKeyHud = Runnable { showVolumeHud() }
    // Explicit type: a Runnable field that references itself fails Kotlin type inference.
    private val volumeHudHide: Runnable = Runnable {
        volumeHudView?.animate()?.cancel()
        volumeHudView?.animate()?.alpha(0f)?.setDuration(VOLUME_HUD_FADE_MS)?.start()
    }
    private val lockNoticeHide = Runnable {
        lockNoticeViews.forEach { view ->
            if (view != null && view.alpha > 0f) {
                view.animate().cancel()
                view.animate().alpha(0f).setDuration(LOCK_NOTICE_FADE_OUT_MS).start()
            }
        }
    }
    private val launchSettleEnd = Runnable {
        launchSettleUntil = 0L
        Diag.i(TAG, "launch| settle_end")
    }
    private val launchConfirmRun = Runnable {
        val clip = pendingLaunchClip ?: return@Runnable
        pendingLaunchClip = null
        attemptGameLaunch(clip)
    }
    private var mediaClips: List<MediaClip> = emptyList()
    private var mediaClipIndex = 0
    // 1.8.8 (058): the carousel used to restart at clip 0 on every lock, so with 2 700 clips the
    // first bucket replayed forever. The cursor now lives for the whole service session, is only
    // rebuilt when the source list changes identity, and a finished lap reshuffles the runs.
    private var rotationOrder: List<MediaClip>? = null
    private var rotationOrderSource: List<MediaClip>? = null
    private var rotationCursor = 0
    private var currentClip: MediaClip? = null
    // 1.5.19: VIDEOS mode rotates only clips that really carry footage, so a still can never be
    // cut in between two videos (that cut is what flashed). Rebuilt when the clip list changes.
    private var footageClips: List<MediaClip>? = null
    private var footageClipsSource: List<MediaClip>? = null

    // 1.7.3 (027): stills are played in same-aspect-ratio runs. The order is only rebuilt when the
    // filtered source list changes identity, so a repaint does not reshuffle the carousel.
    private var bucketClips: List<MediaClip>? = null
    private var bucketClipsSource: List<MediaClip>? = null
    private var mediaActive = false
    private var mediaPresentationStarted = false
    private var mediaAutoOffScheduled = false
    private var mediaSleepAnchorAt = 0L
    private var mediaDimApplied = false
    private var mediaDecodeGeneration = 0
    private val mediaDecoder = Executors.newSingleThreadExecutor()
    // The scan must not share mediaDecoder: a 2700-folder walk takes 7-38 s, and while it runs
    // the first clamp's cover decode would queue behind it, which is exactly the first-lock
    // media the disk snapshot is meant to restore.
    // 2026-12-25: 扫描/建索引是纯后台活，线程降到 background 优先级，避免与前台设置页 / 锁屏抢 CPU。
    private val mediaScanExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, "media-scan")
    }
    // 扫描结果提前在媒体线程上算好。天马G + ES-DE 一共 2700 条，这台机器上主线程扫一次要
    // 4.4 s，而唯一的调用点就在唤醒路径上，这段时间锁屏纯黑（判卷量的是遮黑层，所以还报 OK）。
    // 服务一连接就先扫；唤醒时缓存没命中就跳过本轮媒体，扫完自己补上开场。
    // 1.5.19: restoreMediaClipsFromDisk() now fills these two from the scan thread, while the main
    // thread reads them in startMediaPlayback(), so they have to be volatile.
    @Volatile private var mediaClipsCacheRoot: String? = null
    @Volatile private var mediaClipsCache: List<MediaClip>? = null
    private var mediaClipsScanning = false
    // false when the cache came from disk: usable right away, but still due for a re-scan.
    private var mediaClipsCacheFresh = false
    // ID-007 R2 批 1: 媒体条目 → ROM 精确映射索引。扫描线程整体替换，主线程只读引用；
    // 批 1 只构建/落盘/打日志，不改按键行为。
    @Volatile private var romIndex: RomIndex = RomIndex.EMPTY
    // 1.9.8: an auto scan is a once-per-service-session startup action, not a page-entry action.
    private var autoScanStarted = false
    /** 1.6 平台过滤的派生列表，跟着 [mediaClips] 与过滤集合一起失效。 */
    private var platformClips: List<MediaClip>? = null
    private var platformClipsSource: List<MediaClip>? = null
    private var platformClipsFilter: Set<String>? = null
    // Video part of the carousel (1.4.0). One player lives for the whole lock session: building
    // a fresh ExoPlayer per clip cost a visible re-buffer and an audio focus grab every time.
    private var mediaVideoView: android.view.TextureView? = null
    private var mediaPlayer: androidx.media3.exoplayer.ExoPlayer? = null
    // While a video plays it owns the advance timer: the carousel moves on when the clip ends,
    // not after coverSeconds.
    private var mediaVideoPlaying = false
    // Set when the TextureView got a new SurfaceTexture (a wake recreates it) so the next clip
    // re-binds the player instead of decoding into the dead surface it was handed before.
    private var mediaVideoSurfaceDirty = true
    // Held while the first clip after a wake decodes behind the still lock screen. The lambda
    // presents that clip with the footage already inside the layer, so no poster is ever shown.
    private var pendingClipPresentation: (() -> Unit)? = null
    // A screen-off cuts the clip: fade its audio out, release only once the panel is dark.
    private var deferMediaVideoRelease = false
    private var mediaVolumeAnimator: ValueAnimator? = null
    // 1.7.2b (ID-056): the letterbox matrix is a pure function of (view size, video size,
    // fitVideo). Rapid rotation posted several recomputes that raced each other, so the last one
    // could win with a stale view size. Remember what was applied and skip unchanged calls.
    private var videoScaleWidth = -1
    private var videoScaleHeight = -1
    private var videoScaleSourceWidth = -1
    private var videoScaleSourceHeight = -1
    private var videoScaleFit = false
    /**
     * A SurfaceTexture that dies mid-clip (screen off) leaves ExoPlayer decoding audio into a dead
     * surface: nothing paints, the sound keeps going and nothing else notices. Drop the clip and
     * let the carousel move to the next one.
     */
    private val mediaVideoFirstFrameWatchdog: Runnable = Runnable {
        if (!mediaVideoPlaying) return@Runnable
        val view = mediaVideoView
        Diag.w(TAG, "media| video no_frame avail=" + (view != null && view.isAvailable) + " skip")
        pendingClipPresentation = null
        mediaVideoPlaying = false
        if (view != null) {
            view.animate().cancel()
            view.animate().alpha(0f).setDuration(MEDIA_VIDEO_FADE_MS).start()
        }
        mediaPlayer?.pause()
        scheduleAdvance(0L)
    }
    // TEMP (1.5b 闪屏专项): per-frame trace of the composed lock layers. screenrecord runs at
    // ~36 fps and cannot catch a 33 ms black gap, so the service itself records what it put on
    // screen every frame. Removed once the "few black frames in the middle of a wake" is fixed.
    private var frameTraceToken = 0
    private fun traceAlpha(view: android.view.View?): String {
        if (view == null) return "-"
        return ((view.alpha * 100f).toInt() / 100f).toString()
    }

    private fun startFrameTrace(tag: String, durationMs: Long = 3_400L) {
        if (!FRAME_TRACE_ENABLED) return
        frameTraceToken++
        val token = frameTraceToken
        val startedAt = SystemClock.uptimeMillis()
        val choreographer = android.view.Choreographer.getInstance()
        var frame = 0
        val callback = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (token != frameTraceToken) return
                val elapsed = SystemClock.uptimeMillis() - startedAt
                val container = mediaContainer
                val cover = mediaCoverViews
                val line = StringBuilder(180)
                    .append("trace| ").append(tag)
                    .append(" f=").append(frame)
                    .append(" t=").append(elapsed)
                    .append(" win=").append(traceAlpha(lockOverlay))
                    .append(" bright=")
                    .append(currentWakeBrightnessOverride())
                    .append(" shown=").append(lockOverlay?.isShown)
                    .append(" scrim=").append(traceAlpha(lockScrimView))
                    .append(" bg=").append(traceAlpha(backgroundLayerView()))
                    .append(" content=").append(traceAlpha(lockContentView))
                    .append(" icon=").append(traceAlpha(lockHomeIconView))
                    .append(" media=").append(if (container == null) "-" else container.visibility.toString())
                    .append("/").append(traceAlpha(container))
                    .append(" cover=").append(if (cover == null) "-" else traceAlpha(cover[activeCoverIndex]))
                    .append(" video=").append(traceAlpha(mediaVideoView))
                    .append(" wake=").append(wakeCoverView?.progress)
                    .append("/").append(traceAlpha(wakeCoverView))
                Diag.i(TAG, line.toString())
                frame++
                if (elapsed < durationMs) choreographer.postFrameCallback(this)
            }
        }
        choreographer.postFrameCallback(callback)
    }

    private val flashGuardTokens = HashMap<String, Int>()
    private var flashCycleIndex = 0

    private fun flashNum(value: Float): String = ((value * 100f).toInt() / 100f).toString()

    private fun dumpFlashHistory(history: ArrayDeque<String>) {
        for (line in history) Diag.i(TAG, line)
    }

    /** Keeps the last verdicts on disk. The user hand-tests the build with no adb attached, and the
     *  log ring buffer rotates long before he reports back; shared_prefs/flash_diag.xml survives, so
     *  the next session can read what his real presses scored. Text only - no layer is touched. */
    private fun recordFlashVerdict(line: String) {
        // 1.9.7 (087): the user asked for the persisted diagnostics to follow the same switch.
        if (!Diag.enabled) return
        val prefs = getSharedPreferences("flash_diag", MODE_PRIVATE)
        val kept = prefs.getString("cycles", "")?.split(';')?.filter { it.isNotBlank() } ?: emptyList()
        val next = (kept + line).takeLast(30)
        prefs.edit().putString("cycles", next.joinToString(";")).apply()
    }

    /** Last wakes in frame-level detail (about 40 coarse samples each). 1.5.10 keeps a ring of five
     *  so a second and third bad wake do not overwrite the one the user just saw; the timeline is
     *  what lets a reported flash be placed on the reveal curve after the fact. Text only - no layer
     *  is touched. */
    private fun recordFlashTrace(payload: String) {
        if (!Diag.enabled) return
        val prefs = getSharedPreferences("flash_trace", MODE_PRIVATE)
        val kept = prefs.getString("last", "")
            ?.split(FLASH_TRACE_SEPARATOR)
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        val next = (kept + payload).takeLast(FLASH_TRACE_KEEP)
        prefs.edit().putString("last", next.joinToString(FLASH_TRACE_SEPARATOR)).apply()
    }

    /** "i:<title>" for a still, "v:<title>" for a clip that has a video, so a trace line says what
     *  the panel was showing. Sanitised because ; and | are the field / entry separators. */
    private fun traceClipLabel(): String {
        val clip = currentClip ?: return "-"
        val kind = if (clip.video != null) "v:" else "i:"
        return kind + clip.title.replace(' ', '_').replace(';', '_').replace('|', '_').take(20)
    }

    /** What the panel can show: the black film and the CRT cover are on top, so they multiply
     *  whatever is committed underneath. Zero means the panel would look black.
     *  [crtBlack] is the AREA the cover still paints black, never its layer alpha: the cover keeps
     *  alpha 1.0 while its hole opens, so alpha alone calls the whole open "black" and then reads
     *  the final frame as a full-screen flash. That false positive failed all 50 cycles of the
     *  first 1.5b baseline, which is why the geometry is shared with the view below. */
    private fun flashPainted(
        bg: Float, content: Float, media: Float, video: Float, scrim: Float, crtBlack: Float,
    ): Float = maxOf(bg, content, media, video) *
        (1f - scrim.coerceIn(0f, 1f)) * (1f - crtBlack.coerceIn(0f, 1f))

    /**
     * Scores one wake / media window frame by frame and prints a pass or fail verdict, so a flash
     * is caught by the build instead of by the user's hand. Hand testing cannot see a 33 ms frame;
     * this can. Failures:
     *   INSTANT  the complete lock screen was already up less than 350 ms after screen-on
     *   JUMP     the painted surface became 0.34 more opaque in one frame (a cut, not a fade)
     *   DROP     it lost 0.34 in one frame (a layer vanished before its replacement was up)
     *   GAP      panel lit, cover open, black film gone, and nothing painted (a dark screen)
     * On the first failure the last 40 frames are dumped, so the log alone says what the panel
     * showed. Each cycle ends with flash| cycle=... verdict=OK|FAIL for the test scripts.
     */
    private fun startFlashGuard(
        tag: String,
        durationMs: Long = FLASH_GUARD_MS,
        coldWake: Boolean = false,
        overlayExistedAtWake: Boolean = false,
        brightnessHeldAtWake: Boolean = false,
    ) {
        if (!FLASH_GUARD_ENABLED) return
        val token = (flashGuardTokens[tag] ?: 0) + 1
        flashGuardTokens[tag] = token
        val coldFields = if (tag == "wake") {
            " cold=" + coldWake + " ov_existed=" + overlayExistedAtWake +
                " bright_held=" + brightnessHeldAtWake
        } else {
            ""
        }
        flashCycleIndex++
        val cycle = flashCycleIndex
        val startedAt = SystemClock.uptimeMillis()
        val choreographer = android.view.Choreographer.getInstance()
        val history = ArrayDeque<String>()
        var frame = 0
        var previousBare = -1f
        var previousAt = 0L
        var previousScrim = -1f
        var previousCrtMask = -1f
        var jumps = 0
        var drops = 0
        var gaps = 0
        var earlies = 0
        var preFrames = 0
        var visibleAt = -1L
        // First frame of this cycle that had our own window composed (alpha 1), i.e. the first
        // frame that could put anything at all on the panel.
        var firstComposedAt = -1L
        var dumped = false

        // Coarse timeline of the wake, persisted at the end of the cycle. The verdict alone says
        // "something flashed"; this says when each layer reached the panel, which is what is
        // needed to place defect 3 (wallpaper plus the complete lock screen, visible for a long
        // time) on the reveal timeline without a cable attached.
        val timeline = ArrayList<String>()
        // 1.5.10: what the carousel was showing during this window. The verdict only proves the
        // alpha timeline was clean; "a picture I have never seen" is a content question, so the
        // trace has to name the clip and whether the media layer was the visible one.
        val clipLabel = if (tag == "wake") traceClipLabel() else "-"
        val callback = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if ((flashGuardTokens[tag] ?: 0) != token) return
                val elapsed = SystemClock.uptimeMillis() - startedAt
                val container = mediaContainer
                val coverViews = mediaCoverViews
                val crt = wakeCoverView
                val bg = backgroundLayerAlpha()
                val content = lockContentView?.alpha ?: 0f
                val scrim = lockScrimView?.alpha ?: 0f
                val media = container?.alpha ?: 0f
                val mediaCover = if (coverViews == null) 0f else coverViews[activeCoverIndex].alpha
                val video = mediaVideoView?.alpha ?: 0f
                val crtProgress = crt?.progress ?: 1f
                val crtAlpha = crt?.alpha ?: 0f
                val crtMask = crt?.blackFraction() ?: 0f
                val window = lockOverlay?.alpha ?: 0f
                // Frames before our own window is composed cannot show anything we draw; the
                // system may still be showing the previous framebuffer there. Counted, not judged.
                if (window < 0.99f) preFrames++
                if (window >= 0.99f && firstComposedAt < 0L) firstComposedAt = elapsed
                val bright = currentWakeBrightnessOverride()
                val painted = flashPainted(bg, content, media, video, scrim, crtMask)
                val sample = "flash| " + tag + " cycle=" + cycle + " f=" + frame + " t=" + elapsed +
                    " vis=" + flashNum(painted) + " bg=" + flashNum(bg) +
                    " content=" + flashNum(content) + " scrim=" + flashNum(scrim) +
                    " media=" + flashNum(media) + " cover=" + flashNum(mediaCover) +
                    " video=" + flashNum(video) + " crt=" + flashNum(crtProgress) +
                    "/" + flashNum(crtAlpha) + " mask=" + flashNum(crtMask) +
                    " win=" + flashNum(window) +
                    " bright=" + bright.toInt()
                history.addLast(sample)
                while (history.size > 40) history.removeFirst()
                if (tag == "wake" && timeline.size < 40 &&
                    (frame < 3 || frame % 6 == 0 || (visibleAt < 0L && painted >= 0.9f))
                ) {
                    timeline.add(
                        "t=" + elapsed + " f=" + frame + " vis=" + flashNum(painted) +
                            " bg=" + flashNum(bg) + " content=" + flashNum(content) +
                            " scrim=" + flashNum(scrim) + " media=" + flashNum(media) +
                            " cover=" + flashNum(mediaCover) + " crt=" + flashNum(crtMask) +
                            " win=" + flashNum(window) + " mvis=" + (container?.visibility ?: -1) +
                            " ct=" + (if (currentClip?.video != null) "v" else "i") +
                            " mi=" + mediaClipIndex,
                    )
                }
                if (painted >= 0.9f && visibleAt < 0L) visibleAt = elapsed

                // Rate, not raw delta: a stalled frame (the panel can skip one while it wakes)
                // moves several frames worth of alpha at once and must not read as a cut.
                val frameMs = if (previousAt > 0L) (elapsed - previousAt).coerceAtLeast(1L) else 16L
                // 1.5.17: judge the layers, not the CRT wipe. The wipe's black mask legitimately
                // shrinks 0.75 -> 0.33 within one 12 ms frame while every layer behind it is
                // unchanged; scoring the composed value read that as a cut in 2 of 40 cycles.
                val bare = maxOf(bg, content, media, video) * (1f - scrim.coerceIn(0f, 1f))
                val rise = if (previousBare < 0f) 0f else
                    (bare - previousBare) * 16.67f / frameMs
                // Two callbacks inside 10 ms mean the Choreographer collapsed/queued frames and
                // the ms clock cannot resolve the real interval; dividing by it invents a spike.
                val rateJudgeable = previousBare >= 0f && frameMs >= 10L
                // Layers torn down behind an opaque black film (screen off, CRT closed, scrim at
                // 1) are invisible; that teardown must not read as a cut. Only judge a change
                // whose both ends were actually on screen.
                val blackNow = scrim >= 0.99f || crtMask >= 0.99f
                val blackPrev = previousScrim >= 0.99f || previousCrtMask >= 0.99f
                val visibleTransition = !blackNow && !blackPrev
                // Defect 3 ("a flash of wallpaper plus the complete lock screen, and it stays a
                // long time"): the reveal must never show the wallpaper before the black hold has
                // elapsed. blackoutPreparedFrame() zeroes it and resetLockRevealLayersForWake()
                // zeroes it again, so any wallpaper this early is a real anomaly.
                // With animation switched off the deferred reveal deliberately shows the finished
                // lock screen (background included) right after the black hold, so the early
                // wallpaper check only applies while an animated reveal is expected.
                val wallpaperEarly = tag == "wake" && lockAnimationEnabled &&
                    elapsed < WAKE_BLACK_HOLD_MS + 120L && bg >= 0.90f
                val failure = when {
                    wallpaperEarly ->
                        "WALLPAPER_EARLY bg=" + flashNum(bg) + " t=" + elapsed
                    rateJudgeable && visibleTransition && rise > FLASH_JUMP_DELTA ->
                        "JUMP rise=" + flashNum(rise)
                    rateJudgeable && visibleTransition && -rise > FLASH_JUMP_DELTA ->
                        "DROP drop=" + flashNum(-rise)
                    elapsed > 420L && window >= 0.99f && scrim <= 0.10f && crtAlpha <= 0.10f &&
                        maxOf(bg, content, media, video) <= 0.25f ->
                        "GAP painted=" + flashNum(painted)
                    else -> null
                }
                if (failure != null) {
                    when {
                        failure.startsWith("JUMP") -> jumps++
                        failure.startsWith("DROP") -> drops++
                        failure.startsWith("WALLPAPER_EARLY") -> earlies++
                        else -> gaps++
                    }
                    if (!dumped) {
                        dumped = true
                        Diag.w(TAG, "flash| FAIL kind=" + failure + " " + sample)
                        dumpFlashHistory(history)
                    }
                }
                previousBare = bare
                previousAt = elapsed
                previousScrim = scrim
                previousCrtMask = crtMask
                frame++
                if (elapsed < durationMs) {
                    choreographer.postFrameCallback(this)
                    return
                }
                // Only the wake starts from black. A media run begins on a lit wallpaper, so
                // "visible within 8 ms" is the normal state there, not a flash. With the reveal
                // animation switched off the finished lock screen is meant to appear at once,
                // so the early-complete-lock-screen check applies only while animation is on.
                val instant = tag == "wake" && lockAnimationEnabled && visibleAt in 0L until 350L
                if (instant) Diag.w(TAG, "flash| FAIL kind=INSTANT visible_at=" + visibleAt +
                    " cycle=" + cycle)
                // Every frame arrived before our window was composed: nothing was measured, so the
                // cycle must not report OK. (A stale accessibility window token after a reinstall
                // makes "Unable to add lock overlay" spam and exactly this shape.)
                val blank = frame > 60 && preFrames >= frame
                if (blank) Diag.w(TAG, "flash| UNMEASURED cycle=" + cycle + " tag=" + tag +
                    " frames=" + frame + " pre=" + preFrames + " (window never composed)")
                val verdict = when {
                    blank -> "UNMEASURED"
                    jumps + drops + gaps + earlies > 0 || instant -> "FAIL"
                    else -> "OK"
                }
                // lit = ms from the guard start to the moment the brightness ramp handed the
                // panel back; first = ms to the first frame that had our window composed. lit <
                // first means the panel was already brightening while nothing of ours had reached
                // it yet, i.e. the stale framebuffer had a window to show (defect 3).
                val litAt = if (wakeBrightnessRampAt >= startedAt) wakeBrightnessRampAt - startedAt else -1L
                Diag.i(TAG, "flash| cycle=" + cycle + " tag=" + tag + " frames=" + frame +
                    " jumps=" + jumps + " drops=" + drops + " gaps=" + gaps +
                    " ear=" + earlies + " pre=" + preFrames + " visible_at=" + visibleAt +
                    " lit=" + litAt + " first=" + firstComposedAt +
                    coldFields + " verdict=" + verdict)
                if (tag == "wake") {
                    recordFlashTrace(
                        "cycle=" + cycle + " at=" + System.currentTimeMillis() +
                            " clip=" + clipLabel + " frames=" + frame +
                            " visible_at=" + visibleAt + " verdict=" + verdict +
                            " ear=" + earlies + " pre=" + preFrames +
                            " lit=" + litAt + " first=" + firstComposedAt +
                            coldFields +
                            ";" + timeline.joinToString(";"),
                    )
                }
                if (tag == "wake" || verdict == "FAIL" || verdict == "UNMEASURED") {
                    recordFlashVerdict(
                        "cycle=" + cycle + " tag=" + tag + " frames=" + frame +
                            " jumps=" + jumps + " drops=" + drops + " gaps=" + gaps +
                            " ear=" + earlies + " pre=" + preFrames + " visible_at=" + visibleAt +
                            " lit=" + litAt + " first=" + firstComposedAt +
                            coldFields + " verdict=" + verdict + " at=" + System.currentTimeMillis(),
                    )
                }
                flashGuardTokens[tag] = -1
            }
        }
        choreographer.postFrameCallback(callback)
    }

    /** Hides the wallpaper once the media layer is opaque, never during the cross fade. */
    private val hideWallpaperUnderMedia = Runnable {
        lockBackgroundImageView?.apply {
            animate().cancel()
            alpha = 0f
        }
    }

    /**
     * Fades the still lock screen's wallpaper out from under the carousel over [durationMs], in
     * step with the media container fading in. Both alphas run on the same duration and the same
     * interpolator, so wallpaper + container add up to one for the whole fade: nothing shows
     * through to the root background and the wallpaper cannot disappear in a single frame at the
     * end of the fade. The delayed hard hide stays as a net for an animation that never finished.
     */
    private fun crossFadeWallpaperOut(durationMs: Long) {
        mainHandler.removeCallbacks(hideWallpaperUnderMedia)
        val wallpaper = lockBackgroundImageView ?: return
        wallpaper.animate().cancel()
        wallpaper.alpha = 1f
        wallpaper.animate().alpha(0f).setDuration(durationMs).start()
        mainHandler.postDelayed(hideWallpaperUnderMedia, durationMs + 120L)
    }
    /** Presents the clip that was held back while its first frame decoded. */
    private fun presentPendingClip(): Boolean {
        val pending = pendingClipPresentation ?: return false
        pendingClipPresentation = null
        pending()
        return true
    }

    /** Releases the player after a screen-off interrupted it, once the panel is really dark. */
    private val releaseMediaVideoLater = Runnable {
        deferMediaVideoRelease = false
        Diag.i(TAG, "media| video release_after_off")
        stopMediaVideo()
    }
    private var mediaAdvanceArmed = false
    private var appliedAppearance: LockAppearance? = null
    private var unlockFadeAnimator: ValueAnimator? = null
    // WO-07 4.2：本次淡出的起始窗口 alpha（收尾段沿同一条 AccDecel 曲线续接到 0）。
    private var unlockFadeStartAlpha = 1f
    // WO-07 4.5：连接时屏幕已亮且键卫在显 → 已抢先布防本次唤醒；在真正熄屏之前到达的
    // ACTION_SCREEN_ON 广播都属于同一次亮屏，忽略以免把刚启动的揭幕重新压黑。
    private var connectWakeOwnsDisplay = false
    private val unlockFadeInterpolator = AccelerateDecelerateInterpolator()
    /** ID-176：解锁淡出 / 自动息屏淡黑各自的动画代际守卫（取消后的结束回调必须失效）。 */
    private val unlockFadeGuard = UnlockFadeGuard()
    private val autoOffFadeGuard = UnlockFadeGuard()
    // WO-04 缺口1：解锁窗口（延迟 + 淡出）内面板是否曾非交互。finishUnlock() 只采样当刻
    // isScreenInteractive() 会漏掉「断电后又被快速点亮、ACTION_SCREEN_OFF 广播迟到」（S2b d=0.12/0.38）：
    // 当刻又亮回来就误走正常解锁 + hideLockOverlay，把系统锁屏/桌面露在亮屏上。淡出帧回调采样 +
    // 后台 20ms 采样（主线程卡顿时帧回调不跑）共同置位；一旦置位本次解锁中止，恢复不透明锁屏。
    @Volatile
    private var unlockPanelWentDark = false
    @Volatile
    private var unlockPanelWatchGeneration = 0
    private val unlockPanelWatchExecutor = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "UnlockPanelWatch").apply { isDaemon = true }
    }
    private val interruptUnlockOnPanelDark = Runnable {
        if (unlockPending) finishUnlock()
    }
    private var revealTimelineAnimator: ValueAnimator? = null
    private var progressView: DotProgressView? = null
    // ID-019: 媒体帧可启动时的「按 START 启动」小字（建树预建，显示期只动 alpha）。
    private var startHintView: TextView? = null
    private var startHintCycleRunning = false
    private var statusTimeView: TextView? = null
    private var statusBatteryView: TextView? = null
    private var statusBatteryIconView: BatteryIconView? = null
    private var lastDpadSignalKey = KeyEvent.KEYCODE_UNKNOWN
    private var lastDpadSignalAt = 0L
    private var lastDpadSignalFromHat = false
    private var screenReceiverRegistered = false
    private var batteryReceiverRegistered = false
    private var storageReceiverRegistered = false
    private var batteryPercent: Int? = null
    private var batteryCharging = false
    private var batteryFull = false
    private var lockAnimationEnabled = LockBehaviorSettings.DEFAULT_ANIMATION_ENABLED
    private var revealPace = LockBehaviorSettings.DEFAULT_REVEAL_PACE
    private var hapticTiersEnabled = LockBehaviorSettings.DEFAULT_HAPTIC_TIERS_ENABLED
    private var hapticTierMs: List<Int> = LockBehaviorSettings.DEFAULT_HAPTIC_TIER_MS

    /**
     * 1.5.10: one-shots replace HapticFeedbackConstants, which this panel renders as a single
     * identical buzz (no amplitude steps in VibratorInfo). Resolved lazily because the service is
     * created before the lock window and the vibrator is only needed on the first press.
     */
    private val vibrator: Vibrator? by lazy { getSystemService(Vibrator::class.java) }

    /** 1.5c: the settings screen writes the tier map; pick it up without restarting the service. */
    private val behaviorPreferenceListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refreshLockBehavior() }

    /**
     * 1.9.8 follow-up: appearance changes must be applied to the hidden prebuilt overlay before
     * the next wake, never by tearing windows down inside ACTION_SCREEN_ON. The settings screen
     * writes several keys in a row, so the rebuild is posted once on the main looper.
     */
    private val appearanceRebuildRunnable = Runnable { rebuildHiddenLockOverlayIfNeeded() }
    private val appearancePreferenceListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            mainHandler.removeCallbacks(appearanceRebuildRunnable)
            mainHandler.post(appearanceRebuildRunnable)
        }

    /**
     * 2026-12-25 性能：锁屏热路径（每次按键、提示淡入淡出周期）不再调用
     * MediaScreensaverSettingsStore.load；启动时读一次 game_launch_enabled，之后由偏好监听同步。
     */
    @Volatile
    private var gameLaunchEnabledCache = MediaScreensaverSettingsStore.DEFAULT_GAME_LAUNCH_ENABLED
    private var mediaPreferences: SharedPreferences? = null
    private val mediaPreferenceListener =
        SharedPreferences.OnSharedPreferenceChangeListener { preferences, key ->
            if (MediaScreensaverSettingsStore.isGameLaunchKey(key)) {
                gameLaunchEnabledCache =
                    MediaScreensaverSettingsStore.isGameLaunchEnabled(preferences)
            }
        }

    private var dotShakeAnimator: ValueAnimator? = null
    private var screenOffTimeoutMs =
        LockBehaviorSettings.DEFAULT_SCREEN_OFF_SECONDS * 1000L
    private var screenOffFadePending = false
    private var unlockPending = false
    // 1.7.6 (ID-060): uptime of the current unlock. A pending flag older than its budget was
    // lost (cancelled animator, swapped window) and must not swallow the user's next press.
    private var unlockStartedAt = 0L
    private var iconPreparedForWake = false
    private var screenOffAfterUnlock = false
    private var lockRevealInProgress = false
    // Per-wake budget for re-adding the lock window after a stale-token failure, and the number
    // of times the CRT open has been postponed because there was nothing to open onto.
    private var lockOverlayAddRetries = 0
    private var coverOpenDefers = 0
    // 1.7.6 (ID-061): uptime of the "open the CRT when content is ready" wait, capped by
    // WAKE_COVER_CONTENT_MAX_MS.
    private var coverOpenWaitStartedAt = 0L
    private var powerSleepPending = false
    private var wakeBrightnessHeld = false
    // 1.9.8 cold-start: true until the first ACTION_SCREEN_ON after onServiceConnected().
    private var firstWakeAfterConnect = true
    // ID-177 首帧指标（仅日志）：onServiceConnected / ACTION_SCREEN_ON 的 uptime 锚点。
    private var serviceConnectUptime = 0L
    private var wakeScreenOnUptime = 0L
    private var firstOpaqueProbeToken = 0
    // Number of ready Choreographer frames already waited after the lock layers became laid out.
    private var wakeRampReadyFrames = 0
    // Uptime at which the wake brightness ramp starts handing the panel back. Compared with the
    // first composed frame of the same wake: if the panel brightens before anything we draw has
    // been submitted, the panel can still be showing the stale framebuffer (defect 3).
    private var wakeBrightnessRampAt = 0L
    // Last brightness this service wrote to the overlay window. The window params themselves
    // read back -1 ("follow the system") after a wake, which is useless as a ramp origin.
    // While the carousel runs the dim is a black film instead of a window brightness change.
    // Every brightness write is a window update and the coarse ramp read as two visible
    // steps; view alpha is interpolated per frame and cannot step the panel.
    private var mediaDimmed = false
    /**
     * Opaque black film above every lock layer. It carries the wake fade-in and the sleep
     * fade-out instead of the panel brightness, so the wallpaper can never show through in the
     * frame where the panel jumps between levels.
     */
    private var lockScrimView: View? = null

    /**
     * Full-screen black window kept above the lock overlay. It is the only surface that can hide a
     * stale framebuffer on wake while the lock overlay itself is hidden (after an unlock), and it
     * carries the CRT-style open animation that masks the reveal.
     */
    private var wakeCoverView: CrtWakeCoverView? = null
    private var wakeCoverParams: WindowManager.LayoutParams? = null
    private var wakeCoverNeedsRaise = false
    private var wakeCoverAnimator: ValueAnimator? = null
    // 1.9.8 follow-up: the CRT open is stepped by delivered frames instead of a time-based
    // ValueAnimator. If the main thread stalls for longer than the whole opening, ValueAnimator
    // jumps straight to progress=1 and the CRT animation is never seen; a fixed step per frame
    // only delays the remaining steps instead of skipping them.
    private var wakeCoverOpenActive = false
    private var wakeCoverOpenStep = 1f / WAKE_COVER_OPEN_FRAMES
    private val wakeCoverOpenFrame = object : Runnable {
        override fun run() {
            if (!wakeCoverOpenActive) return
            val cover = wakeCoverView
            if (cover == null) {
                wakeCoverOpenActive = false
                return
            }
            val next = cover.progress + wakeCoverOpenStep
            if (next >= 1f) {
                wakeCoverOpenActive = false
                cover.progress = 1f
                cover.alpha = 0f
                Diag.i(TAG, "cover| open_end uptime=" + SystemClock.uptimeMillis())
            } else {
                cover.progress = next
                mainHandler.postDelayed(this, WAKE_COVER_OPEN_FRAME_MS)
            }
        }
    }
    private var mediaDimAnimator: ValueAnimator? = null
    private var mediaFadeToOffPending = false
    // The dots are a display-only copy of the press counter while the carousel runs: the real
    // counter resets on its own schedule, the dots step down one at a time after it.
    private var mediaDotsCount = 0
    private var mediaDotsShown = false
    // 1.5.11: the wallpaper screen gets the same stepping dots as the carousel. Before this the
    // row lit up per press but went dark all at once when the key idle window expired.
    private var pressDotsCount = 0
    private var pressDotsShown = false

    /** True while a dots row is animating on its own schedule, carousel or wallpaper. */
    private val dotsOwnSchedule: Boolean
        get() = mediaDotsShown || pressDotsShown
    private var mediaStateLogAt = 0L

    private val resetPresses = Runnable(::resetPressProgress)
    // 1.8.8 (065): the icon taps have their own idle window, same length as a key press.
    private val resetIconPresses = Runnable(::resetIconPressProgress)
    private val autoScreenOff = Runnable(::requestSystemScreenOff)
    private val startUnlockFade = Runnable(::fadeOutAndFinishUnlock)
    /**
     * 1.7.6 (ID-060): the last-resort closer for an unlock whose fade never reported back. Every
     * earlier exit from the pending state is conditional; this one only needs the flag itself.
     */
    private val unlockWatchdog = Runnable {
        if (!unlockPending) return@Runnable
        Diag.w(TAG, "unlock| watchdog forced finish locked=" + lockCycleState.isLocked)
        if (lockCycleState.isLocked) {
            finishUnlock()
        } else {
            clearPendingUnlock()
        }
    }
    private val powerSleep = Runnable {
        if (!powerSleepPending) return@Runnable
        powerSleepPending = false
        if (!performSystemScreenOff()) {
            Diag.w(TAG, "Power-key sleep was rejected")
            // The black frame stayed on screen because the sleep request was refused.
            lockScrimView?.animate()?.cancel()
            lockScrimView?.alpha = 0f
            showCompleteLockContent()
        }
    }
    private val releaseWakeBrightness = Runnable(::easeWakeBrightnessUp)
    private val clearWakeBrightness = Runnable(::clearWakeBrightnessHold)

    /**
     * Runs once the black hold after ACTION_SCREEN_ON has elapsed. The panel is still at zero
     * brightness, so the reveal animation underneath cannot be spoiled by a stale frame.
     */
    private val reportWakeState = Runnable {
        val cover = wakeCoverView
        Diag.i(TAG, "wake| state bright=" + currentWakeBrightnessOverride() +
            " held=" + wakeBrightnessHeld + " cover=" + cover?.progress + "/" + cover?.alpha +
            " content=" + lockContentView?.alpha + " scrim=" + lockScrimView?.alpha +
            " media=" + mediaActive +
            " mc=" + mediaContainer?.visibility + "/" + mediaContainer?.alpha +
            " vv=" + (mediaVideoView?.let { "" + it.width + "x" + it.height + " a=" + it.alpha + " avail=" + it.isAvailable }))
    }

    /**
     * ID-177 首帧指标（仅日志、低开销）：屏幕亮起或熄屏期绑定布防后，挂一个 Choreographer
     * 探针，直到首帧「不透明」画面（黑封面整幅盖住，或窗口+黑幕已不透明）提交前一刻打一条
     * `wake| first_frame opaque` 后自行停止；超时也只打一条 deadline 就停。
     */
    private fun opaqueFrameVisible(): Boolean {
        val cover = wakeCoverView
        if (cover != null && cover.isAttachedToWindow && cover.isLaidOut &&
            cover.width > 0 && cover.height > 0 &&
            cover.alpha >= 0.99f && cover.blackFraction() >= 0.99f
        ) {
            return true
        }
        val overlay = lockOverlay ?: return false
        val params = overlay.layoutParams as? WindowManager.LayoutParams ?: return false
        return overlay.isAttachedToWindow && overlay.isLaidOut &&
            params.alpha >= 0.99f && overlay.alpha >= 0.99f &&
            (lockScrimView?.alpha ?: 0f) >= 0.99f
    }

    private fun startFirstOpaqueFrameProbe(source: String) {
        val token = ++firstOpaqueProbeToken
        val choreographer = android.view.Choreographer.getInstance()
        val startedAt = SystemClock.uptimeMillis()
        val callback = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (token != firstOpaqueProbeToken) return
                val now = SystemClock.uptimeMillis()
                if (opaqueFrameVisible()) {
                    val fromScreenOn =
                        if (wakeScreenOnUptime > 0L) now - wakeScreenOnUptime else -1L
                    val fromConnect =
                        if (serviceConnectUptime > 0L) now - serviceConnectUptime else -1L
                    Diag.i(TAG, "wake| first_frame opaque source=" + source +
                        " from_screen_on=" + fromScreenOn + " from_connect=" + fromConnect +
                        " uptime=" + now)
                    return
                }
                if (now - startedAt >= FIRST_FRAME_PROBE_MAX_MS) {
                    Diag.w(TAG, "wake| first_frame deadline source=" + source +
                        " waited=" + (now - startedAt))
                    return
                }
                choreographer.postFrameCallback(this)
            }
        }
        choreographer.postFrameCallback(callback)
    }

    private val deferredWakeReveal = Runnable {
        if (!lockCycleState.isLocked || !isScreenInteractive()) return@Runnable
        Diag.i(TAG, "wake| reveal_after_black")
        lockOverlayAddRetries = 0
        coverOpenDefers = 0
        coverPressDeferStartedAt = 0L
        showLockOverlay(wakeUp = true)
        // The CRT must open onto a finished lock screen. While the cover is closed the overlay fades
        // its content in underneath, so the raster can never reveal a half-built frame (icon only, or
        // a stale carousel bitmap) — that is what flashed through the opening seam.
        mainHandler.removeCallbacks(openWakeCoverWhenReady)
        mainHandler.removeCallbacks(openWakeCoverAfterContent)
        mainHandler.removeCallbacks(forceOpenCoverWatchdog)
        coverOpenWaitStartedAt = SystemClock.elapsedRealtime()
        mainHandler.post(openWakeCoverWhenReady)
        mainHandler.postDelayed(forceOpenCoverWatchdog, WAKE_COVER_FORCE_MS)
        // showLockOverlay may have created the window, so re-apply the hold before the ramp.
        holdWakeBrightness()
        mainHandler.removeCallbacks(releaseWakeBrightness)
        releaseWakeBrightnessAfterFirstFrame()
        scheduleAutoScreenOff()
        mainHandler.removeCallbacks(reportWakeState)
        mainHandler.postDelayed(reportWakeState, 900L)
    }
    /**
     * 1.7.6 (ID-061): waits for the content behind the CRT to be composed and opens the cover on
     * that same wake-up. The old fixed WAKE_CONTENT_SETTLE_MS (240 ms) left only 20 ms of margin
     * for the 220 ms fade, so a slow pace opened the cover onto a half-revealed frame. The poll
     * costs one main-thread message per 16 ms and is capped by WAKE_COVER_CONTENT_MAX_MS.
     */
    private val openWakeCoverWhenReady: Runnable = object : Runnable {
        override fun run() {
            if (!lockCycleState.isLocked) return
            if (unlockPending) {
                // WO-04 缺口3: 解锁延迟/淡出进行中不揭盖，让位给解锁流程。提前强开会先开盖露出
                // 内容 0.01，随后淡出收尾一帧内重置图层并放盖，flash 守卫判 JUMP（S2a-T2 实测
                // rise=0.74）。保持黑封面直到解锁收尾；若解锁被中断，由下一次唤醒重新布防。
                mainHandler.removeCallbacks(this)
                mainHandler.postDelayed(this, WAKE_COVER_CONTENT_POLL_MS)
                return
            }
            val waited = SystemClock.elapsedRealtime() - coverOpenWaitStartedAt
            if (!isScreenInteractive()) {
                // Do not strand the cover closed on a transient interactive=false during a wake.
                // The SCREEN_OFF receiver cancels these callbacks once the panel really sleeps.
                if (waited < WAKE_COVER_INACTIVE_MAX_MS) {
                    mainHandler.postDelayed(this, WAKE_COVER_CONTENT_POLL_MS)
                } else {
                    Diag.w(TAG, "wake| cover_open_abandoned inactive waited=" + waited)
                }
                return
            }
            val contentReady = (lockContentView?.alpha ?: 0f) >= 0.99f
            if (!contentReady && waited < WAKE_COVER_CONTENT_MAX_MS) {
                mainHandler.postDelayed(this, WAKE_COVER_CONTENT_POLL_MS)
                return
            }
            if (!contentReady) {
                // WO-07 4.3: 三击进行中（前两下已计、第三下未到）先不强制揭盖。否则开盖后
                // 内容刚以 0.01 露出就被接踵而至的第三下解锁收尾重置图层（S2a-T2 r3
                // cover_open_forced 7862.056 → unlock start 7862.065，flash 判 JUMP）。
                if (shouldDeferCoverOpenForPress()) {
                    mainHandler.postDelayed(this, WAKE_COVER_CONTENT_POLL_MS)
                    return
                }
                Diag.w(TAG, "wake| cover_open_forced waited=" + waited +
                    " content=" + (lockContentView?.alpha ?: 0f) +
                    " bg=" + backgroundLayerAlpha() +
                    " windowAlpha=" + ((lockOverlay?.layoutParams as? WindowManager.LayoutParams)?.alpha))
            }
            openWakeCoverAfterContent.run()
        }
    }

    /**
     * WO-07 4.3：三击进行中（任一计数器 1–2 且最后一下在 MAX_PRESS_GAP_MS 内）返回 true 并
     * 要求调用方稍后再试；从首次推迟起最多拖 WAKE_COVER_PRESS_DEFER_MAX_MS，超时不再拖
     * （按键超时被 reset 后也自动放行）。只影响已超时的强制揭盖，内容就绪的正常揭盖不走这里。
     */
    private fun shouldDeferCoverOpenForPress(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (!triplePressInProgress(now)) {
            coverPressDeferStartedAt = 0L
            return false
        }
        if (coverPressDeferStartedAt == 0L) {
            coverPressDeferStartedAt = now
            Diag.i(TAG, "wake| cover_open_deferred press key=" + pressCounter.count +
                "/" + iconPressCounter.count)
        }
        return now - coverPressDeferStartedAt < WAKE_COVER_PRESS_DEFER_MAX_MS
    }

    private fun triplePressInProgress(now: Long): Boolean {
        val keyInProgress = pressCounter.count in 1 until TRIPLE_PRESS_REQUIRED &&
            pressProgressAt > 0L && now - pressProgressAt <= MAX_PRESS_GAP_MS
        val iconInProgress = iconPressCounter.count in 1 until TRIPLE_PRESS_REQUIRED &&
            iconPressProgressAt > 0L && now - iconPressProgressAt <= MAX_PRESS_GAP_MS
        return keyInProgress || iconInProgress
    }
    private val openWakeCoverAfterContent: Runnable = Runnable {
        if (!lockCycleState.isLocked) return@Runnable
        // WO-04 缺口3: 同 openWakeCoverWhenReady —— 解锁延迟/淡出进行中不揭盖。
        if (unlockPending) return@Runnable
        if (!isScreenInteractive()) {
            val waited = SystemClock.elapsedRealtime() - coverOpenWaitStartedAt
            if (waited < WAKE_COVER_INACTIVE_MAX_MS) {
                mainHandler.removeCallbacks(openWakeCoverAfterContent)
                mainHandler.postDelayed(openWakeCoverAfterContent, WAKE_COVER_CONTENT_POLL_MS)
            } else {
                Diag.w(TAG, "wake| cover_open_abandoned inactive waited=" + waited)
            }
            return@Runnable
        }
        if (lockOverlay == null) {
            // Opening the CRT onto a missing lock window reveals the desktop, which is the worst
            // outcome of this class of failure. Hold black and let retryLockOverlayAdd add the
            // window; only give up after the bounded number of deferrals.
            if (coverOpenDefers < COVER_OPEN_DEFER_MAX) {
                coverOpenDefers++
                Diag.w(TAG, "wake| cover_open_deferred reason=no_lock_window n=" + coverOpenDefers)
                mainHandler.removeCallbacks(openWakeCoverWhenReady)
                mainHandler.removeCallbacks(openWakeCoverAfterContent)
                mainHandler.removeCallbacks(forceOpenCoverWatchdog)
                mainHandler.postDelayed(openWakeCoverAfterContent, COVER_OPEN_DEFER_MS)
                return@Runnable
            }
            Diag.w(TAG, "wake| cover_open_uncovered reason=no_lock_window")
        }
        // WO-11 4.3: 走到开盖而内容还没拉齐（强制揭盖/看门狗；主线程卡顿让 220ms 淡入
        // 还没跑出首帧）时，在闭合的黑封面后把揭幕收口成完整不透明锁屏再开盖。
        finishRevealForForcedCoverOpen()
        Diag.i(TAG, "wake| cover_open")
        openWakeCover()
    }

    /**
     * WO-11 4.3：强制揭盖（内容过 400ms 预算或 1200ms 看门狗）时，若内容还没拉齐（S4b-t4/
     * t5/t6、S2c-d0.30-g0.50、S2b-d0.18/d0.30、p1 S2b-d0.50：主线程卡顿 550–1000ms，淡入的
     * 首帧还没 tick），封面此刻仍整幅闭合——在盖后把揭幕直接收口：取消残余动画，窗口/视图
     * alpha=1、根布局黑底、scrim=0、content/bg=1，开盖不会以 0.05 残影开场，也不会被残余
     * 动画帧写回小值。只改 alpha/颜色，不换窗、不增删视图。
     */
    private fun finishRevealForForcedCoverOpen() {
        if ((lockContentView?.alpha ?: 0f) >= 0.99f) return
        val overlay = lockOverlay ?: return
        Diag.i(TAG, "wake| cover_open_settle content=" + (lockContentView?.alpha ?: 0f) +
            " bg=" + backgroundLayerAlpha() + " revealInProgress=" + lockRevealInProgress)
        cancelLockRevealAnimations()
        overlay.alpha = 1f
        overlay.setBackgroundColor(Color.BLACK)
        setLockOverlayWindowAlpha(1f)
        setLockOverlayTouchable(true)
        setLockOverlayFocusable(true)
        lockScrimView?.animate()?.cancel()
        lockScrimView?.alpha = 0f
        lockContentView?.alpha = 1f
        composeCompleteLockLayers()
        setBackgroundLayerAlpha(1f)
    }
    /**
     * Last-resort net for a cover left closed while the lock screen is actually up (for example a
     * transient non-interactive reading swallowed the open polling runnable). Never restarts an
     * open already in flight; it only nudges a closed, idle cover into opening.
     */
    private val forceOpenCoverWatchdog: Runnable = Runnable {
        // WO-04 缺口3: 解锁延迟/淡出进行中不催开（让位给解锁流程收尾）。
        if (!lockCycleState.isLocked || !isScreenInteractive() || unlockPending ||
            lockOverlay == null
        ) return@Runnable
        val cover = wakeCoverView ?: return@Runnable
        if (cover.alpha >= 0.5f && wakeCoverAnimator == null && !wakeCoverOpenActive) {
            if (shouldDeferCoverOpenForPress()) {
                // WO-07 4.3: 同 openWakeCoverWhenReady，三击进行中不催开。
                mainHandler.removeCallbacks(forceOpenCoverWatchdog)
                mainHandler.postDelayed(forceOpenCoverWatchdog, WAKE_COVER_CONTENT_POLL_MS)
                return@Runnable
            }
            Diag.w(TAG, "wake| cover_open_watchdog progress=" + cover.progress +
                " alpha=" + cover.alpha)
            openWakeCoverAfterContent.run()
        }
    }
    private val retryLockOverlayAdd = Runnable {
        if (lockOverlay != null) return@Runnable
        if (!lockCycleState.isLocked || !isScreenInteractive()) return@Runnable
        Diag.w(TAG, "wake| add_lock_retry attempt=" + lockOverlayAddRetries)
        showLockOverlay(wakeUp = true)
    }

    private val finishLockReveal = Runnable { lockRevealInProgress = false }
    private val startMediaScreensaver = Runnable { startMediaPlayback() }
    private val mediaStartWatchdog = Runnable {
        if (!mediaActive && lockCycleState.isLocked && !unlockPending && isScreenInteractive()) {
            startMediaPlayback()
        }
    }
    private val advanceMediaCover = Runnable {
        mediaAdvanceArmed = false
        if (mediaActive && !mediaVideoPlaying) {
            showNextMediaClip(MediaScreensaverSettingsStore.load(this))
        }
    }
    // One timer owns the still-frame rotation; every arm and cancel goes through these two so the
    // watchdog can tell "nothing will move this frame" apart from "a clip is playing".
    private fun scheduleAdvance(delayMs: Long) {
        mainHandler.removeCallbacks(advanceMediaCover)
        mediaAdvanceArmed = true
        mainHandler.postDelayed(advanceMediaCover, delayMs.coerceAtLeast(0L))
    }
    private fun cancelAdvance() {
        mainHandler.removeCallbacks(advanceMediaCover)
        mediaAdvanceArmed = false
    }
    // The carousel once froze on a still frame until the handheld was restarted (user report
    // 2026-11-15): the timer had been cancelled but never re-armed after a sleep/wake cycle.
    // Re-arm it instead of leaving the panel on one image forever.
    private val mediaRotationWatchdog: Runnable = Runnable {
        if (!mediaActive) return@Runnable
        if (!mediaVideoPlaying && !mediaAdvanceArmed && mediaPresentationStarted) {
            Diag.w(TAG, "media| watchdog re-arm")
            scheduleAdvance(MediaScreensaverSettingsStore.load(this).coverSeconds * 1000L)
        }
        watchMediaComposition()
        mainHandler.postDelayed(mediaRotationWatchdog, MEDIA_ROTATION_WATCHDOG_MS)
    }
    /**
     * Media can run while nothing of it reaches the panel: the container left GONE, or the sleep
     * film stalled at full black over a playing clip. Both read as "pure black with sound" — the
     * user hit that on 2026-11-15 — so the composition is snapshotted and repaired here.
     */
    private fun watchMediaComposition() {
        val container = mediaContainer
        val scrim = lockScrimView
        val video = mediaVideoView
        val covers = mediaCoverViews
        val now = SystemClock.uptimeMillis()
        if (now - mediaStateLogAt >= MEDIA_STATE_LOG_INTERVAL_MS) {
            mediaStateLogAt = now
            Diag.i(TAG, "media| state clip=" + currentClip?.title +
                " mc=" + container?.visibility + "/" + container?.alpha +
                " started=" + mediaPresentationStarted +
                " playing=" + mediaVideoPlaying +
                " vv=" + (video?.let { "" + it.width + "x" + it.height + " a=" + it.alpha + " avail=" + it.isAvailable }) +
                " cv=" + (covers?.joinToString(",") { "" + it.alpha }) +
                " bg=" + backgroundLayerAlpha() +
                " scrim=" + scrim?.alpha +
                " win=" + lockOverlay?.alpha +
                " cover=" + wakeCoverView?.alpha + "/" + wakeCoverView?.progress +
                " pending=" + mediaFadeToOffPending +
                " dimmed=" + mediaDimmed)
        }
        if (container != null && mediaPresentationStarted &&
            (container.visibility != View.VISIBLE || container.alpha < 0.99f)
        ) {
            Diag.w(TAG, "media| heal container vis=" + container.visibility + " alpha=" + container.alpha)
            container.animate().cancel()
            container.visibility = View.VISIBLE
            container.alpha = 1f
        }
        // The wake cover is a separate black window above everything: left closed it hides a
        // perfectly good clip behind a black panel.
        val cover = wakeCoverView
        if (cover != null && cover.alpha > 0.5f && mediaPresentationStarted) {
            Diag.w(TAG, "media| heal cover alpha=" + cover.alpha + " progress=" + cover.progress)
            releaseWakeCover()
        }
        // The sleep fade owns the film once it starts. Any other full-black film over a running
        // clip is a stalled fade, and the panel must not be left black.
        if (scrim != null && !mediaFadeToOffPending && scrim.alpha > 0.9f) {
            Diag.w(TAG, "media| heal scrim alpha=" + scrim.alpha)
            scrim.animate().cancel()
            scrim.animate().alpha(0f).setDuration(MEDIA_VIDEO_FADE_MS).start()
            mediaDimmed = false
        }
    }
    private val resumeMediaRotation = Runnable {
        if (!mediaActive) return@Runnable
        mediaDotsShown = false
        mediaDotsCount = 0
        pressCounter.reset()
        startTripleClipId = null
        refreshLaunchVisual()
        fadeMediaDotsOut()
        val settings = MediaScreensaverSettingsStore.load(this)
        // A playing video keeps its own end-of-clip trigger; re-arming here would cut it short.
        if (!mediaVideoPlaying) scheduleAdvance(settings.coverSeconds * 1000L)
    }
    // Wallpaper counterpart of mediaDotsStep: same 280 ms cadence, but the row stays visible
    // (it belongs to the lock screen) instead of fading out with the carousel.
    private val pressDotsStep: Runnable = Runnable {
        if (unlockPending) return@Runnable
        if (pressDotsCount > 0) {
            pressDotsCount -= 1
            renderMediaDots(pressDotsCount)
            mainHandler.postDelayed(pressDotsStep, MEDIA_DOTS_STEP_MS)
        } else {
            pressDotsShown = false
            pressCounter.reset()
            refreshLaunchVisual()
        }
    }

    // Steps the lit dots down one at a time (three, two, one, none) instead of letting the
    // whole counter disappear when the key idle window expires.
    private val mediaDotsStep: Runnable = Runnable {
        if (!mediaActive || unlockPending) return@Runnable
        if (mediaDotsCount > 0) {
            mediaDotsCount -= 1
            renderMediaDots(mediaDotsCount)
            mainHandler.postDelayed(mediaDotsStep, MEDIA_DOTS_STEP_MS)
        } else {
            // The count is spent once the dots start leaving, so a press during the fade
            // starts a fresh run at one instead of resurrecting the old three.
            pressCounter.reset()
            startTripleClipId = null
            refreshLaunchVisual()
            fadeMediaDotsOut()
            mainHandler.postDelayed(resumeMediaRotation, MEDIA_DOTS_FADE_MS)
        }
    }
    private val dimMediaScreensaver = Runnable {
        if (!mediaActive) return@Runnable
        val scrim = lockScrimView ?: return@Runnable
        // Dim with the black film, not with a window brightness change. A brightness override
        // jumps to its new value in one frame, and the coarse ramp read as two steps on the
        // panel ("只有两段，不平滑"). View alpha is interpolated per frame instead.
        mediaDimmed = true
        scrim.animate().cancel()
        scrim.animate().alpha(MEDIA_DIM_SCRIM_ALPHA).setDuration(MEDIA_DIM_FADE_MS).start()
    }
    private val autoOffMediaScreensaver = Runnable {
        // Dim to black first and sleep at the end of that ramp. Asking the system to lock the
        // screen while the window is still bright cuts the picture to black in one frame.
        if (mediaActive) fadeMediaToBlackThenOff()
    }
    // One clock for both stages. Chaining two postDelayed calls made the second stage depend on
    // whichever callback survived the last re-arm: a key press could leave the sleep timer alive
    // but lose the dim timer, and the screen then went from full brightness straight to sleep.
    private val mediaSleepTick: Runnable = Runnable {
        if (!mediaActive || mediaSleepAnchorAt == 0L) return@Runnable
        val settings = MediaScreensaverSettingsStore.load(this)
        if (settings.keepScreenOn) {
            mediaSleepAnchorAt = 0L
            mediaAutoOffScheduled = false
            return@Runnable
        }
        val totalMs = settings.autoOffSeconds * 1000L
        val elapsed = SystemClock.uptimeMillis() - mediaSleepAnchorAt
        if (elapsed >= totalMs) {
            Diag.i(TAG, "media| sleep elapsed=" + elapsed + "ms")
            mediaSleepAnchorAt = 0L
            mediaAutoOffScheduled = false
            if (mediaActive) fadeMediaToBlackThenOff()
            return@Runnable
        }
        val dimAt = (totalMs * MEDIA_DIM_FRACTION).toLong()
        if (elapsed >= dimAt && !mediaDimApplied) {
            mediaDimApplied = true
            Diag.i(TAG, "media| dim elapsed=" + elapsed + "ms")
            dimMediaScreensaver.run()
        }
        mainHandler.postDelayed(mediaSleepTick, MEDIA_SLEEP_TICK_MS)
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    if (isScreenInteractive()) {
                        // WO-07 4.1：极短关开或主线程卡顿时，OFF 广播会迟到到屏幕已亮回来之后
                        // 才送达（S4b-t9/t10 40/19ms、S5 off0.05 47ms、S2a-T4 r2 91ms 残留）。
                        // 面板此刻没黑：不得压黑封面、更不得 remove/add 换窗（亮屏上换窗的
                        // 1–2 帧空隙会露出键卫/底层），也不动进行中的揭幕/解锁。
                        // WO-07 4.5 细化（S5 off0.30 实测）：这条被跳过的迟到 OFF 不得清
                        // connect-awake 所有权——它和随后的 ON 属于同一次亮屏（先关后开、OFF
                        // 广播晚到），清了会把那条 ON 当新唤醒再压黑揭幕一遍（WALLPAPER_EARLY）。
                        val windowAlpha =
                            (lockOverlay?.layoutParams as? WindowManager.LayoutParams)?.alpha ?: 0f
                        // WO-11 4.1: 只有「本次亮屏已布防」才配继续跳过——所有权在握、解锁淡出
                        // 进行中（S2a-T4 r2）、或锁屏已不透明盖住屏幕（已 prepared 垫帧或窗口
                        // alpha=1）。其余（已解锁 !isLocked，或冷绑定 interactive 空档里锁屏还
                        // 没布防：windowAlpha<0.99 且未 prepared，S4b-t10/S2b-d0.46/d0.50、
                        // S2c-d0.40、S2b-d0.38）面板此刻亮着桌面/键卫，随后的 ON 还可能要
                        // 46–709ms 才到：不能再等。
                        val lockedCovered = lockCycleState.isLocked &&
                            (iconPreparedForWake || windowAlpha >= 0.99f)
                        if (connectWakeOwnsDisplay || unlockPending || lockedCovered) {
                            Diag.i(TAG, "wake| screen_off skip=already_awake locked=" + lockCycleState.isLocked +
                                " pending=" + unlockPending + " prepared=" + iconPreparedForWake +
                                " windowAlpha=" + windowAlpha)
                            return
                        }
                        // WO-11 4.1: 未布防的亮屏遇到迟到 OFF——不换窗、不增删视图、不 raise
                        // 封面，立刻走一次与亮屏广播相同的安全布防（锁周期→压黑→黑封面→
                        // 260ms 后揭幕），并记下本次亮屏所有权：随后那条迟到的 ON 命中
                        // connect_wake 被跳过，不再二次压黑。
                        Diag.i(TAG, "wake| screen_off recover=uncovered locked=" + lockCycleState.isLocked +
                            " pending=" + unlockPending + " prepared=" + iconPreparedForWake +
                            " windowAlpha=" + windowAlpha)
                        connectWakeOwnsDisplay = true
                        handleWakeFromScreenOn("late_screen_off")
                        return
                    }
                    // WO-07 4.5：面板确已不交互（真熄屏）才结束 connect-awake 的同次所有权；
                    // 解锁提交（finishUnlock）与重新连接也会结束它，所有权不跨过真实关开/解锁。
                    connectWakeOwnsDisplay = false
                    Diag.i(TAG, "wake| screen_off locked=" + lockCycleState.isLocked +
                        " pending=" + unlockPending + " prepared=" + iconPreparedForWake +
                        " windowAlpha=" + ((lockOverlay?.layoutParams as? WindowManager.LayoutParams)?.alpha))
                    // Stop any reveal still running from this wake. Otherwise a paused/stalled
                    // standard reveal could leave lockRevealInProgress=true and make the next
                    // showLockOverlay(wakeUp=true) skip animateLockOverlayIn() entirely.
                    cancelLockRevealAnimations()
                    if (mediaPlayer != null) {
                        // Pause at once for silence; the codec release waits until the panel is dark.
                        deferMediaVideoRelease = true
                    }
                    stopMediaScreensaver(restoreContent = false)
                    // The panel is dark now; the next media run must not inherit the ramp.
                    mediaFadeToOffPending = false
                    cancelAutoScreenOff()
                    // A colour/picture change made while the lock UI was showing is applied here,
                    // while the panel is already dark, before the next wake arms its black frame.
                    rebuildHiddenLockOverlayIfNeeded()
                    // The cover is a separate window, so it keeps hiding the stale framebuffer even
                    // when the lock overlay is invisible (the post-unlock case).
                    holdWakeCoverBlack()
                    raiseWakeCoverToTop("screen_off")
                    // 1.5b safety net: if this overlay predates the prebuild (or the first build
                    // failed), build the media layer now that the panel is already black.
                    ensureMediaViews()
                    mainHandler.removeCallbacks(deferredWakeReveal)
                    mainHandler.removeCallbacks(openWakeCoverWhenReady)
                    mainHandler.removeCallbacks(openWakeCoverAfterContent)
                    mainHandler.removeCallbacks(forceOpenCoverWatchdog)
                    mainHandler.removeCallbacks(releaseWakeBrightness)
                    cancelWakeRampOnFrame()
                    mainHandler.removeCallbacks(powerSleep)
                    powerSleepPending = false
                    val unlockedAtScreenOff = !lockCycleState.isLocked || unlockPending
                    screenOffAfterUnlock = unlockedAtScreenOff
                    if (lockCycleState.isLocked) {
                        if (iconPreparedForWake) {
                            // The power-key path already showed the icon-only frame while the
                            // panel was still on. Keep that frame as the last submitted buffer.
                            screenOffAfterUnlock = true
                            lockOverlay?.alpha = 1f
                            if (revealPace == RevealPace.STANDARD) {
                                blackoutPreparedFrame()
                            }
                            holdWakeBrightness()
                        } else if (unlockPending) {
                            // The user pressed power while the unlock fade was starting. Keep
                            // the lock cycle and prepare the icon frame for the next wake.
                            screenOffAfterUnlock = true
                            prepareIconOnlyForWake()
                        } else {
                            screenOffAfterUnlock = false
                            lockOverlay?.alpha = 1f
                            setLockOverlayWindowAlpha(1f)
                            setLockOverlayTouchable(true)
                            setLockOverlayFocusable(true)
                            // The panel stays lit for a few frames after this broadcast. Calling
                            // showCompleteLockContent() here put the wallpaper back on screen for
                            // exactly those frames, which is the flash the user saw right before
                            // the panel went dark. Keep the black film up instead, and keep the
                            // brightness at zero until the next screen-on releases it.
                            blackoutForSleep()
                            iconPreparedForWake = false
                            holdWakeBrightness()
                        }
                    } else {
                        // After unlocking, the overlay is normally hidden. Keep an icon-only
                        // lock frame attached and visible while the panel is off, so the first
                        // frame after wake cannot expose the desktop or the old wallpaper.
                        screenOffAfterUnlock = true
                        prepareIconOnlyForWake()
                    }
                    statusBatteryIconView?.setChargingAnimationEnabled(false)
                    preloadBackgroundImage()
                    ensureBackgroundLoaded()
                    armForNextScreenOn()
                }

                Intent.ACTION_SCREEN_ON -> {
                    if (connectWakeOwnsDisplay) {
                        // WO-07 4.5：本次亮屏已在 onServiceConnected 里抢先布防过（屏幕自那以后
                        // 没真正熄过），这条迟到的 ON 广播属于同一次唤醒：忽略，不重新压黑揭幕。
                        // 所有权到此消费完毕；所有权不得跨过真实关开被带进下一轮。
                        connectWakeOwnsDisplay = false
                        Diag.i(TAG, "wake| screen_on skip=connect_wake locked=" + lockCycleState.isLocked)
                        return
                    }
                    if (lockScreenSettledAwake()) {
                        // WO-07 4.1：迟到的重复 ON 广播（S5 off0.15/off0.30 实测亮屏 1s 后才到）
                        // 落到已稳定显示的锁屏上；再走一遍黑盖 + 揭幕只会把锁屏重新压黑闪一遍。
                        Diag.i(TAG, "wake| screen_on skip=settled windowAlpha=" +
                            ((lockOverlay?.layoutParams as? WindowManager.LayoutParams)?.alpha))
                        return
                    }
                    handleWakeFromScreenOn("broadcast")
                }
            }
        }
    }

    /**
     * WO-07 4.1：仅当锁屏已完整稳定显示（已解锁态、无揭幕在跑、窗口/内容全不透明、
     * 黑幕已退、封面已开）才认定迟到的 ON 广播是重复投递；其余一律照常处理。
     */
    private fun lockScreenSettledAwake(): Boolean {
        if (!isScreenInteractive()) return false
        if (!lockCycleState.isLocked || unlockPending || iconPreparedForWake) return false
        if (lockRevealInProgress) return false
        val overlay = lockOverlay ?: return false
        val params = overlay.layoutParams as? WindowManager.LayoutParams ?: return false
        if (params.alpha < 0.99f || overlay.alpha < 0.99f) return false
        if ((lockContentView?.alpha ?: 0f) < 0.99f) return false
        if ((lockScrimView?.alpha ?: 0f) > 0.01f) return false
        val cover = wakeCoverView ?: return false
        return cover.progress >= 0.995f && cover.alpha <= 0.01f
    }

    /**
     * WO-07 4.5：ACTION_SCREEN_ON 处理体独立成函数，两处共用——真正的亮屏广播，以及服务
     * 连接时屏幕已亮且系统键卫在显（重启后首次启用 / 亮屏绑定）的抢先布防。两处同一套
     * 安全序列：只改 alpha/亮度/内容，不增删窗口、不换窗（红线 1）。
     */
    private fun handleWakeFromScreenOn(source: String) {
        val screenOnAt = SystemClock.uptimeMillis()
        wakeScreenOnUptime = screenOnAt
        Diag.i(TAG, "wake| first_frame screen_on uptime=" + screenOnAt +
            if (source == "connect") " source=connect_awake" else "")
        val coldWake = firstWakeAfterConnect
        firstWakeAfterConnect = false
        val overlayExistedAtWake = lockOverlay != null
        Diag.i(TAG, "wake| screen_on locked=" + lockCycleState.isLocked +
            " pending=" + unlockPending + " prepared=" + iconPreparedForWake +
            " cold=" + coldWake + " ov_existed=" + overlayExistedAtWake +
            " windowAlpha=" + ((lockOverlay?.layoutParams as? WindowManager.LayoutParams)?.alpha) +
            " source=" + source)
        // TEMP: log every composed frame of this wake (1.5b black-frame hunt).
        startFrameTrace("wake")
        mainHandler.removeCallbacks(powerSleep)
        powerSleepPending = false
        // Every screen-on must be a locked screen. If a previous unlock finished
        // after the panel went dark, lockCycleState may still be unlocked; recover
        // here instead of leaving the hidden overlay transparent over the desktop.
        if (!lockCycleState.isLocked) lockCycleState.lockNow()
        val pendingUnlockAtWake = unlockPending
        clearPendingUnlock()
        if (pendingUnlockAtWake) {
            // A power cycle interrupted an unlock. Hide the persistent window and
            // let showLockOverlay() reset every layer before revealing it again.
            setLockOverlayWindowAlpha(0f)
            iconPreparedForWake = false
        }
        // WO-11 4.4: 上一轮揭幕若还在跑（S3-resleep-0.05 r3：先一条迟到 ON 的 deferredWakeReveal
        // 在 713.936 起了 startStandardReveal，267ms 后下一次 ON 进来时它仍在 220ms 淡入中），
        // 它的帧回调会在本次黑场保持里继续把 content/bg 推到 0.93（虽被 scrim=1 盖住），
        // flash 守卫按 elapsed<380ms && bg>=0.90 判 WALLPAPER_EARLY。黑场前先取消它：
        // blackoutPreparedFrame 把层归零，随后 deferredWakeReveal → showLockOverlay 因
        // lockRevealInProgress=false 重新起一次干净的揭幕。
        cancelLockRevealAnimations()
        // Do not call prepareIconOnlyForWake() here. It makes the persistent
        // window visible immediately, which can composite its previous buffer
        // before this handler has reset the child layers. showLockOverlay() and
        // animateLockOverlayIn() reset those layers while the window is hidden.
        statusBatteryIconView?.setChargingAnimationEnabled(true)
        // Hold a black frame for a fixed delay after the panel starts to light up,
        // and reveal only after it. The display can present its old buffer (the
        // wallpaper, or a carousel frame) for tens of milliseconds before our first
        // frame is committed, and no layer alpha can hide that; only a dark panel
        // can. The user accepted this delay over a flash.
        holdWakeBrightness()
        lockScrimView?.animate()?.cancel()
        lockScrimView?.alpha = 1f
        blackoutPreparedFrame()
        setLockOverlayWindowAlpha(1f)
        holdWakeCoverBlack()
        // Never remove/re-add the cover while the panel is lighting up: SurfaceFlinger
        // drops the old surface and the window underneath is exposed until the new
        // one draws. A dark panel plus the persistent layers is the only safe hold.
        startFlashGuard(
            tag = "wake",
            coldWake = coldWake,
            overlayExistedAtWake = overlayExistedAtWake,
            brightnessHeldAtWake = hasActiveBrightnessHold(),
        )
        mainHandler.removeCallbacks(deferredWakeReveal)
        mainHandler.removeCallbacks(openWakeCoverWhenReady)
        mainHandler.removeCallbacks(openWakeCoverAfterContent)
        mainHandler.removeCallbacks(forceOpenCoverWatchdog)
        mainHandler.postDelayed(deferredWakeReveal, WAKE_BLACK_HOLD_MS)
        startFirstOpaqueFrameProbe("wake")
        ensureBackgroundLoaded()
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                applyBatteryState(intent)
            }
        }
    }

    // WO-07 4.4（ID-190）：重启后首次绑定常早于外置存储挂载。用户解锁（direct-boot 后的
    // USER_UNLOCKED）或存储卷就绪（MEDIA_MOUNTED, file）都是新的触发点：重开退避预算并补载。
    private val storageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action ?: return
            Diag.i(TAG, "bg| storage_ready action=" + action)
            backgroundLoadRetry.onTrigger()
            ensureBackgroundLoaded()
        }
    }

    // 1.8.4 (086): the overlay strings (lock prompt, swipe prompt, media hints) must follow the
    // language picked in settings; the service is bound again after a change, which re-applies it.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        // 1.9.7 (087): read the diagnostics switch before anything else can log, then keep
        // watching it so the advanced page takes effect without rebinding the service.
        Diag.install(this)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Diag.install(this)
        serviceConnectUptime = SystemClock.uptimeMillis()
        Diag.i(TAG, "wake| first_frame connect uptime=" + serviceConnectUptime)
        connectedInstance = WeakReference(this)
        lockCycleState.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        powerManager = getSystemService(POWER_SERVICE) as PowerManager
        batteryManager = getSystemService(BATTERY_SERVICE) as BatteryManager

        serviceInfo?.let { info ->
            info.eventTypes = 0
            info.flags = info.flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
            serviceInfo = info
        }

        // Register the screen receiver before any startup work. A missed ACTION_SCREEN_OFF used to
        // leave the first ACTION_SCREEN_ON with no lock window and no brightness hold at all.
        val screenFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, screenFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, screenFilter)
        }
        screenReceiverRegistered = true
        registerBatteryReceiver()
        registerStorageReceiver()
        registerVolumeObserver()

        refreshLockBehavior()
        LockBehaviorSettings.preferences(this)
            .registerOnSharedPreferenceChangeListener(behaviorPreferenceListener)
        LockAppearanceSettings.preferences(this)
            .registerOnSharedPreferenceChangeListener(appearancePreferenceListener)
        MediaScreensaverSettingsStore.preferences(this).also { preferences ->
            gameLaunchEnabledCache = MediaScreensaverSettingsStore.isGameLaunchEnabled(preferences)
            preferences.registerOnSharedPreferenceChangeListener(mediaPreferenceListener)
            mediaPreferences = preferences
        }

        // 1.8.6 follow-up: both libraries have their own folder, so the snapshot cache is keyed
        // by the pair, not by the ES-DE folder alone. 1.5.19: decoding the 1.2 MB snapshot is
        // ~300 ms of pure IO/parsing; run it on the media thread, never inline here.
        // ID-177: reading the media settings (and the one-time legacy-root probe) is only needed
        // by the background scan; keep it on the media thread so service binding returns without
        // main-thread preference / directory I/O before the opaque first frame.
        mediaScanExecutor.execute {
            val mediaSettings = MediaScreensaverSettingsStore.load(this)
            restoreMediaClipsFromDisk(mediaSettings)
            val indexRestored = restoreRomIndexFromDisk(mediaSettings)
            val usable = mediaClipsCache != null && mediaClipsCacheRoot == mediaSettings.mediaRootKey
            val autoScan = mediaSettings.autoScan
            // Scan once per app launch when the user asked for it; without that, only a
            // missing/incompatible snapshot forces a scan. The settings page's scan button
            // is the only other trigger, so tab switches never walk the media tree.
            if (!autoScanStarted) {
                autoScanStarted = true
                if (autoScan || !usable) {
                    prewarmMediaClips(mediaSettings, force = !usable)
                } else {
                    Diag.i(TAG, "media| scan skipped auto=false " + clipSummary(mediaClipsCache!!))
                    if (!indexRestored) rebuildRomIndex(mediaSettings)
                }
            } else if (!usable) {
                prewarmMediaClips(mediaSettings, force = true)
            } else if (!indexRestored) {
                rebuildRomIndex(mediaSettings)
            }
        }

        // Warm the background decoder off the main thread. createLockOverlay() joins the same
        // in-flight cache request, so the bitmap is decoded once, not once per caller.
        preloadBackgroundImage()

        // Cold-start hold (ID-101): build the hidden black lock overlay now, during service
        // startup, then attach the wake cover after it so the cover is already topmost. The
        // first ACTION_SCREEN_ON no longer has to add/remove windows while the panel lights up.
        prebuildLockOverlay()
        ensureWakeCover()
        firstWakeAfterConnect = true
        connectWakeOwnsDisplay = false
        // ID-177: bound while the panel is dark (boot auto-bind, or enabled from a dark screen):
        // leave the same opaque black cover + prepared icon frame that ACTION_SCREEN_OFF leaves,
        // so the first frames of the next wake cannot show the stale framebuffer or the desktop.
        if (!isScreenInteractive()) {
            holdWakeCoverBlack()
            prepareIconOnlyForWake()
            armForNextScreenOn()
            val armedAt = SystemClock.uptimeMillis()
            Diag.i(TAG, "wake| first_frame connect_armed uptime=" + armedAt +
                " from_connect=" + (armedAt - serviceConnectUptime) +
                " overlay=" + (lockOverlay != null) + " cover=" + (wakeCoverView != null))
            startFirstOpaqueFrameProbe("connect_off")
        } else if (isKeyguardShowing()) {
            // WO-07 4.5：重启后首次启用/亮屏绑定常发生在屏幕已亮、系统键卫在显时；旧逻辑
            // 只预建不布防，要等系统迟到的 ACTION_SCREEN_ON 广播（S5 实测 connect 后
            // 380ms 才送达）才开始黑盖→揭幕。这里立即走同一套安全序列抢先出首帧不透明，
            // 随后迟到的 ON 广播由 connectWakeOwnsDisplay 忽略（不重新压黑）。
            connectWakeOwnsDisplay = true
            Diag.i(TAG, "wake| connect_awake keyguard=true from_connect=0")
            handleWakeFromScreenOn("connect")
        }
    }

    /** WO-07 4.5：系统键卫是否在显（含无密码的滑动键卫）。 */
    private fun isKeyguardShowing(): Boolean =
        (getSystemService(KEYGUARD_SERVICE) as? KeyguardManager)?.isKeyguardLocked == true

    /** 1.7.1 (006): the six persisted music levels are the only reliable wake-up for a volume change. */
    private fun registerVolumeObserver() {
        if (volumeObserverRegistered) return
        val names = arrayOf(
            "volume_music",
            "volume_music_speaker",
            "volume_music_headset",
            "volume_music_usb_headset",
            "volume_music_bt_a2dp",
            "volume_bluetooth_sco",
        )
        try {
            names.forEach {
                contentResolver.registerContentObserver(Settings.System.getUriFor(it), false, volumeObserver)
            }
            volumeObserverRegistered = true
        } catch (exception: Exception) {
            Diag.w(TAG, "hud| volume observer registration failed", exception)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // Intentionally empty. This service never inspects application windows.
    }

    override fun onInterrupt() {
        resetPressProgress()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        // The power key is normally consumed by the system before any accessibility filter sees
        // it; this log is the only way to tell "the key never arrived" from "the handler is wrong".
        if (event.action == KeyEvent.ACTION_DOWN) {
            Diag.i(TAG, "key| code=" + keyCode + " repeat=" + event.repeatCount +
                " locked=" + lockCycleState.isLocked)
        }
        if (isPowerControlKey(keyCode)) {
            return handlePowerKey(event)
        }
        // 1.9.7 (059): while the celebration plays, the pad must not queue a second unlock.
        if (konamiPlaying) return true
        // ID-007 R2: 启动成功后的短静默窗（此时浮层已让出）；吞掉冷启动期间误按的键。
        if (SystemClock.uptimeMillis() < launchSettleUntil) return true
        if (!lockCycleState.isLocked) return false

        // 1.7.1 (006): volume keys are passed through to the system (the panel it opens is behind
        // this window), and the HUD reports the level the system just applied.
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
        ) {
            if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
                showVolumeHud()
            }
            return false
        }

        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val unlockKey = canonicalUnlockButton(keyCode)
            if (unlockKey != KeyEvent.KEYCODE_UNKNOWN) {
                recordUnlockPress(unlockKey)
            } else {
                resetPressProgress()
            }
        }

        // Consume both DOWN and UP so no input leaks into the launcher underneath.
        return true
    }

    private fun showVolumeHud() {
        val hud = volumeHudView ?: return
        val audio = getSystemService(AUDIO_SERVICE) as? android.media.AudioManager ?: return
        val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        val percent = (current * 100 / max).coerceIn(0, 100)
        hud.setLevel(percent)
        hud.animate().cancel()
        hud.alpha = 1f
        mainHandler.removeCallbacks(volumeHudHide)
        mainHandler.postDelayed(volumeHudHide, VOLUME_HUD_HOLD_MS)
        Diag.i(TAG, "hud| volume " + percent + "% (" + current + "/" + max + ")")
    }

    private fun handlePowerKey(event: KeyEvent): Boolean {
        if (!isScreenInteractive()) return false
        if (lockCycleState.isLocked) {
            // Letting the system handle this key made the carousel (or the wallpaper) the
            // last frame in the display buffer, and it flashed for a moment on the next
            // wake. Cover the screen while the panel is still lit, then sleep ourselves.
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                Diag.i(TAG, "wake| power_key_sleep locked=true media=" + mediaActive)
                powerSleepPending = true
                mainHandler.removeCallbacks(powerSleep)
                // Put an old-TV collapse in front of the sleep: the panel is still lit, so the
                // raster can close onto the black frame instead of vanishing between two vsyncs.
                // The sleep request is only sent once the cover is fully closed.
                beginSleepCollapse {
                    blackoutForSleep()
                    mainHandler.postDelayed(powerSleep, POWER_SLEEP_DELAY_MS)
                }
            }
            return true
        }

        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            // No lock screen is up, yet the panel is lit: collapse the cover here as well, so the
            // frame that survives into the dark is the same black frame the locked path leaves
            // behind instead of the desktop or the carousel running underneath.
            Diag.i(TAG, "wake| power_key_sleep locked=false media=" + mediaActive)
            powerSleepPending = true
            mainHandler.removeCallbacks(powerSleep)
            beginSleepCollapse {
                // Prepare the icon-only frame while the panel is still on, then turn the panel
                // off ourselves so this frame is the last one submitted before sleep.
                prepareIconOnlyForWake()
                mainHandler.postDelayed(powerSleep, POWER_SLEEP_DELAY_MS)
            }
        }
        return true
    }

    override fun onUnbind(intent: Intent): Boolean {
        if (connectedService() === this) connectedInstance = WeakReference(null)
        removeLockOverlay()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (connectedService() === this) connectedInstance = WeakReference(null)
        if (screenReceiverRegistered) {
            unregisterReceiver(screenReceiver)
            screenReceiverRegistered = false
        }
        if (batteryReceiverRegistered) {
            unregisterReceiver(batteryReceiver)
            batteryReceiverRegistered = false
        }
        if (storageReceiverRegistered) {
            unregisterReceiver(storageReceiver)
            storageReceiverRegistered = false
        }
        if (volumeObserverRegistered) {
            contentResolver.unregisterContentObserver(volumeObserver)
            volumeObserverRegistered = false
        }
        LockBehaviorSettings.preferences(this)
            .unregisterOnSharedPreferenceChangeListener(behaviorPreferenceListener)
        LockAppearanceSettings.preferences(this)
            .unregisterOnSharedPreferenceChangeListener(appearancePreferenceListener)
        mediaPreferences?.unregisterOnSharedPreferenceChangeListener(mediaPreferenceListener)
        mediaPreferences = null
        mainHandler.removeCallbacksAndMessages(null)
        unlockPanelWatchExecutor.shutdownNow()
        removeLockOverlay()
        super.onDestroy()
    }

    private fun armForNextScreenOn() {
        cancelPendingUnlock()
        lockCycleState.onScreenOff()
        resetPressProgress()
        konamiGate.clearCycle()
        (lockOverlay as? LockOverlayView)?.resetControllerState()
    }

    private fun armLock() {
        cancelPendingUnlock()
        lockCycleState.lockNow()
        resetPressProgress()
        showLockOverlay()
        scheduleAutoScreenOff()
    }

    /**
     * 1.9.7 (059): bear up, two taps on the glass, the three dots become stars, the centre glyph
     * spins, then the ordinary [unlock] runs. The unlock sits on a fixed deadline rather than on
     * an animator callback, so a stalled animation can never leave the panel locked.
     */
    private fun playKonamiCelebration() {
        if (konamiPlaying) return
        konamiPlaying = true
        Diag.i(TAG, "egg| konami start")
        val bear = konamiBearView
        val bearMs = if (bear != null) KonamiTiming.BEAR_HOLD_MS else 0L
        val icon = lockHomeIconView
        val dots = progressView
        val dotsBefore = dots?.currentAppearance()
        // ID-019: 庆祝期间三点都保持星形；结束 restore 后按当前帧重新套用启动态。
        dots?.setLaunchMode(false, UiPalette.GAME_LAUNCH_ACCENT)
        dots?.cancelPulse()
        updateStartHint(false)
        if (bear != null) {
            bear.visibility = View.VISIBLE
            bear.translationY = bear.height.toFloat().coerceAtLeast(320f)
            bear.animate().translationY(0f).setDuration(KonamiTiming.BEAR_SLIDE_MS).start()
        }
        mainHandler.postDelayed({ glassTap(0) }, bearMs + KonamiTiming.TAP_FIRST_DELAY_MS)
        mainHandler.postDelayed({ glassTap(1) }, bearMs + KonamiTiming.TAP_SECOND_DELAY_MS)
        mainHandler.postDelayed({
            dots?.setAppearance(DotProgressView.Shape.STAR, 0xFFFFFFFF.toInt(), true, 1f)
            icon?.animate()
                ?.rotation(360f)
                ?.setDuration(KonamiTiming.SPIN_MS)
                ?.withEndAction { icon.rotation = 0f }
                ?.start()
        }, bearMs + KonamiTiming.STAR_DELAY_MS)
        // A fixed deadline, never an animator callback: a stalled animation must not keep the
        // panel locked.
        mainHandler.postDelayed({
            konamiPlaying = false
            bear?.visibility = View.INVISIBLE
            konamiRipples.forEach { ring -> ring?.visibility = View.INVISIBLE }
            if (dots != null && dotsBefore != null) dots.restoreAppearance(dotsBefore)
            refreshLaunchVisual()
            unlock(false)
            Diag.i(TAG, "egg| konami unlock")
        }, KonamiTiming.totalMs(bear != null))
    }

    private fun glassTap(index: Int) {
        val root = lockOverlay as? android.view.ViewGroup ?: return
        vibrateOnce(LockBehaviorSettings.HAPTIC_MS_FLAT)
        Diag.i(TAG, "egg| glassTap index=$index")
        root.animate().cancel()
        root.animate().scaleX(0.986f).scaleY(0.986f).setDuration(70L).withEndAction {
            root.animate().scaleX(1f).scaleY(1f).setDuration(90L).start()
        }.start()
        val ring = konamiRipples.getOrNull(index) ?: return
        ring.visibility = View.VISIBLE
        ring.setProgress(0f)
        val animator = ValueAnimator.ofFloat(0f, 1f)
        animator.duration = 320L
        animator.addUpdateListener { ring.setProgress(it.animatedValue as Float) }
        animator.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                ring.visibility = View.INVISIBLE
            }
        })
        animator.start()
    }

    private fun unlock(hapticFeedback: Boolean, delayMillis: Long = 0L) {
        if (!lockCycleState.isLocked || unlockPending) return

        unlockPending = true
        unlockStartedAt = SystemClock.elapsedRealtime()
        Diag.i(TAG, "unlock| start delay=" + delayMillis)
        unlockPanelWentDark = false
        startUnlockPanelWatch()
        fadeOutMediaForUnlock()
        // WO-11 4.2: 三击/解锁打断未完成的揭幕时（S2a-T2：主线程卡顿把内容淡入拖到只在
        // content=bg=0.05 处被 unlock 定格；scrim 已被 startStandardReveal 清零），若黑封面
        // 仍整幅遮住屏幕，先在盖后把完整锁屏层拉齐再走淡出，否则收尾段判 GAP。封面已开或
        // 半开时不拉齐（会直接可见跳变）。
        completeRevealUnderClosedCoverForUnlock()
        // Stop the six-stage reveal immediately. Otherwise its delayed animators can keep
        // changing child alphas after this unlock has hidden the overlay.
        cancelLockRevealAnimations()
        if (hapticFeedback) {
            lockOverlay?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
        cancelAutoScreenOff()
        hideLockNotice()
        updateStartHint(false)
        mainHandler.removeCallbacks(resetPresses)
        setLockOverlayFocusable(false)
        mainHandler.removeCallbacks(unlockWatchdog)
        mainHandler.postDelayed(startUnlockFade, delayMillis)
        // The fade is 150 ms; the extra 400 ms covers a stalled animator without racing a
        // normal unlock. If this fires, the pending flag would otherwise live until screen-on.
        mainHandler.postDelayed(unlockWatchdog, delayMillis + UNLOCK_FADE_OUT_MS + 400L)
    }

    private fun fadeOutAndFinishUnlock() {
        if (!unlockPending) return
        if (!lockCycleState.isLocked) {
            // The lock cycle was reset while the fade was queued. Returning here used to keep
            // the pending flag true for the rest of the session (ID-060).
            Diag.w(TAG, "unlock| fade_dropped reason=not_locked")
            clearPendingUnlock()
            return
        }
        Diag.i(TAG, "unlock| fade_begin")
        // WO-04 缺口1: 淡出开始前面板已断电（或解锁窗口内曾断电）就不再往下淡：继续把窗口
        // 淡到透明只会露出系统锁屏/桌面，直接恢复不透明的 icon-only 垫帧等待下一次唤醒。
        if (unlockPanelWentDark || !isScreenInteractive()) {
            unlockPanelWentDark = true
            Diag.i(TAG, "unlock| fade_aborted reason=panel_dark")
            finishUnlock()
            return
        }

        val overlay = lockOverlay
        if (overlay == null) {
            finishUnlock()
            return
        }

        val manager = windowManager
        val params = overlay.layoutParams as? WindowManager.LayoutParams
        if (manager == null || params == null) {
            finishUnlock()
            return
        }

        unlockFadeGuard.cancel()
        unlockFadeAnimator?.cancel()
        val fadeToken = unlockFadeGuard.begin()
        val fadeStartAlpha = params.alpha
        unlockFadeStartAlpha = fadeStartAlpha
        // WO-07 4.2：可中止段只淡到 UNLOCK_FADE_FLOOR（100ms，AccDecel 曲线 fraction
        // 0→0.5）；到点提交解锁后由 startUnlockFadeTail() 以同曲线 fraction 0.5→1 续完
        // 收尾段（50ms），整套淡出仍共 150ms 从全不透明到全透明。面板在淡出中变暗只能
        // 停在 ≥0.5：合成器在变暗期会冻住最后一帧，α<0.34 时键卫就成为主体（S2b-d0.38、
        // S2c r2 实测露键卫）。
        val animator = ValueAnimator.ofFloat(0f, UNLOCK_FADE_ABORT_FRACTION).apply {
            duration = UNLOCK_FADE_ABORT_MS
            interpolator = LinearInterpolator()
            addUpdateListener { animation ->
                if (!unlockFadeGuard.isCurrent(fadeToken)) return@addUpdateListener
                if (lockOverlay !== overlay) return@addUpdateListener
                if (unlockPanelWentDark || !isScreenInteractive()) {
                    // WO-04 缺口1: 淡出期间面板断电即中止（不再继续把窗口淡到透明）；
                    // 下一条主线程消息里 finishUnlock() 走中断分支恢复不透明锁屏。
                    if (!unlockPanelWentDark) {
                        unlockPanelWentDark = true
                        Diag.i(TAG, "unlock| panel_dark mid_fade")
                    }
                    mainHandler.removeCallbacks(interruptUnlockOnPanelDark)
                    mainHandler.post(interruptUnlockOnPanelDark)
                    return@addUpdateListener
                }
                val fadeFraction = animation.animatedValue as Float
                params.alpha = unlockFadeAlphaAt(
                    fadeStartAlpha,
                    unlockFadeInterpolator.getInterpolation(fadeFraction),
                )
                try {
                    manager.updateViewLayout(overlay, params)
                } catch (exception: RuntimeException) {
                    Diag.w(TAG, "Unable to animate lock overlay alpha", exception)
                }
            }
            addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (unlockFadeAnimator === animation) unlockFadeAnimator = null
                        // ID-060: the pending flag is the only precondition that matters.
                        // finishUnlock() hides whatever overlay is current, so a replaced
                        // window must not leave the unlock half-finished.
                        Diag.i(TAG, "unlock| fade_end same_overlay=" + (lockOverlay === overlay))
                        // ID-176: a cancelled or superseded fade still reaches onAnimationEnd
                        // (ValueAnimator.cancel runs end listeners); only the live generation
                        // may finish the unlock.
                        if (!unlockFadeGuard.isCurrent(fadeToken)) return
                        unlockFadeGuard.cancel()
                        if (unlockPending) finishUnlock()
                    }
                },
            )
        }
        unlockFadeAnimator = animator
        animator.start()
    }

    private fun unlockFadeAlphaAt(startAlpha: Float, curveFraction: Float): Float =
        (startAlpha * (1f - unlockFadeInterpolator.getInterpolation(curveFraction)))
            .coerceIn(0f, 1f)

    /**
     * WO-07 4.2：解锁提交后的收尾淡出（UNLOCK_FADE_FLOOR→0，UNLOCK_FADE_TAIL_MS）。窗口
     * alpha 接续同一条 AccDecel 曲线的后半段，整套淡出观感与旧单段 150ms 相同；提交后再
     * 遇休眠属「finish 在 sleep 之前」，不再有露键卫风险。若黑封面此刻还盖着（抢在黑盖/
     * 揭幕之前解锁），封面 alpha 同步淡到 0，让键卫经 DARK/OTHER 过渡淡入，而不是 BLACK
     * 一帧硬切 UNDER（S2a-T4 r2 的 hard_black）。被 clearPendingUnlock()/新唤醒取消时守卫
     * 代际失效：既不 hide，也不留半透明窗口（随后的 ON 布防/中断路径会重置）。
     */
    private fun startUnlockFadeTail() {
        val overlay = lockOverlay
        val manager = windowManager
        val params = overlay?.layoutParams as? WindowManager.LayoutParams
        if (overlay == null || manager == null || params == null) {
            hideLockOverlay()
            return
        }
        unlockFadeGuard.cancel()
        unlockFadeAnimator?.cancel()
        val tailToken = unlockFadeGuard.begin()
        val fadeStartAlpha = unlockFadeStartAlpha
        val cover = wakeCoverView
        val coverStartAlpha = if (cover != null && cover.alpha > 0.01f) cover.alpha else 0f
        val animator = ValueAnimator.ofFloat(UNLOCK_FADE_TAIL_START_FRACTION, 1f).apply {
            duration = UNLOCK_FADE_TAIL_MS
            interpolator = LinearInterpolator()
            addUpdateListener { animation ->
                if (!unlockFadeGuard.isCurrent(tailToken)) return@addUpdateListener
                if (lockOverlay !== overlay) return@addUpdateListener
                val fadeFraction = animation.animatedValue as Float
                val inverse = 1f - unlockFadeInterpolator.getInterpolation(fadeFraction)
                params.alpha = (fadeStartAlpha * inverse).coerceIn(0f, 1f)
                if (coverStartAlpha > 0f && wakeCoverView === cover) {
                    cover?.alpha = (coverStartAlpha * (inverse / UNLOCK_FADE_FLOOR))
                        .coerceIn(0f, 1f)
                }
                try {
                    manager.updateViewLayout(overlay, params)
                } catch (exception: RuntimeException) {
                    Diag.w(TAG, "Unable to animate lock overlay alpha", exception)
                }
            }
            addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (unlockFadeAnimator === animation) unlockFadeAnimator = null
                        if (!unlockFadeGuard.isCurrent(tailToken)) return
                        unlockFadeGuard.cancel()
                        Diag.i(TAG, "unlock| fade_tail_end same_overlay=" + (lockOverlay === overlay))
                        hideLockOverlay()
                    }
                },
            )
        }
        unlockFadeAnimator = animator
        animator.start()
    }

    private fun finishUnlock() {
        if (!unlockPending) return

        unlockPending = false
        launchHoldPending = false
        mainHandler.removeCallbacks(unlockWatchdog)
        mainHandler.removeCallbacks(interruptUnlockOnPanelDark)
        stopUnlockPanelWatch()
        val interactive = isScreenInteractive()
        val wentDark = unlockPanelWentDark
        unlockPanelWentDark = false
        if (!lockCycleState.isLocked) {
            // Nothing left to unlock: the cycle was reset behind our back. Hide the half-faded
            // overlay instead of returning with the pending flag set (ID-060).
            Diag.i(TAG, "unlock| finish locked=false interactive=" + interactive)
            resetPressProgress()
            hideLockOverlay()
            return
        }
        if (wentDark || !interactive) {
            // WO-04 缺口1: 面板在解锁窗口内断过电（哪怕淡出结束当刻又亮回来——休眠后快速点亮、
            // ACTION_SCREEN_OFF 广播迟到）。此时完成解锁会让窗口透明露出系统锁屏/桌面；中止本次
            // 解锁，保持锁周期、压顶黑封面与不透明的 icon-only 垫帧，等下一次唤醒重新布防揭屏。
            Diag.i(TAG, "unlock| interrupted dark=" + wentDark + " interactive=" + interactive)
            lockCycleState.lockNow()
            resetPressProgress()
            holdWakeCoverBlack()
            prepareIconOnlyForWake()
            return
        }
        Diag.i(TAG, "unlock| finish locked=true interactive=" + interactive)
        // WO-07 4.5：用户已解锁，抢先唤醒的所有权到此结束；之后任何 ON（哪怕快速关开后迟到）
        // 都是新一轮亮屏，必须正常布防重锁。
        connectWakeOwnsDisplay = false
        lockCycleState.unlock()
        iconPreparedForWake = false
        resetPressProgress()
        // WO-07 4.2: 已提交。淡出后半段与隐藏分离，见 startUnlockFadeTail()。
        startUnlockFadeTail()
    }

    private fun startUnlockPanelWatch() {
        val generation = ++unlockPanelWatchGeneration
        scheduleUnlockPanelWatch(generation)
    }

    private fun stopUnlockPanelWatch() {
        unlockPanelWatchGeneration++
    }

    /**
     * WO-04 缺口1：解锁窗口内每 20ms 在后台线程采一次 isScreenInteractive()。主线程卡顿时
     * （跳帧）淡出帧回调不运行，只有这里能记录「期间面板断过电」；代际不符立即停。
     */
    private fun scheduleUnlockPanelWatch(generation: Int) {
        if (generation != unlockPanelWatchGeneration) return
        val task = Runnable {
            if (generation != unlockPanelWatchGeneration) return@Runnable
            if (!isScreenInteractive()) unlockPanelWentDark = true
            scheduleUnlockPanelWatch(generation)
        }
        try {
            unlockPanelWatchExecutor.schedule(task, UNLOCK_PANEL_WATCH_POLL_MS, TimeUnit.MILLISECONDS)
        } catch (exception: RuntimeException) {
            // Service torn down: the pending unlock is cancelled together with it.
        }
    }

    private fun clearPendingUnlock() {
        unlockPending = false
        launchHoldPending = false
        unlockPanelWentDark = false
        stopUnlockPanelWatch()
        mainHandler.removeCallbacks(unlockWatchdog)
        mainHandler.removeCallbacks(startUnlockFade)
        mainHandler.removeCallbacks(interruptUnlockOnPanelDark)
        // ID-176: invalidate the generation before cancel(); cancel() runs the end listener
        // synchronously, and a stale end must not reach finishUnlock / hideLockOverlay.
        unlockFadeGuard.cancel()
        unlockFadeAnimator?.cancel()
        unlockFadeAnimator = null
        unlockFadeStartAlpha = 1f
    }

    private fun cancelPendingUnlock() {
        val restoreOverlay = unlockPending
        clearPendingUnlock()
        if (restoreOverlay) {
            lockOverlay?.animate()?.cancel()
            lockOverlay?.alpha = 1f
            setLockOverlayWindowAlpha(1f)
            setLockOverlayFocusable(true)
        }
    }

    private fun setLockOverlayWindowAlpha(alpha: Float) {
        val overlay = lockOverlay ?: return
        val manager = windowManager ?: return
        val params = overlay.layoutParams as? WindowManager.LayoutParams ?: return
        if (params.alpha == alpha) return

        params.alpha = alpha
        Diag.i(TAG, "wake| window_alpha=" + alpha)
        try {
            manager.updateViewLayout(overlay, params)
        } catch (exception: RuntimeException) {
            Diag.w(TAG, "Unable to restore lock overlay alpha", exception)
        }
    }

    private fun setLockOverlayScreenBrightness(brightness: Float) {
        val overlay = lockOverlay ?: return
        val manager = windowManager ?: return
        val params = overlay.layoutParams as? WindowManager.LayoutParams ?: return
        if (params.screenBrightness == brightness) return

        params.screenBrightness = brightness
        try {
            manager.updateViewLayout(overlay, params)
        } catch (exception: RuntimeException) {
            Diag.w(TAG, "Unable to update lock overlay brightness", exception)
        }
    }

    /**
     * 1.9.8 cold-start: the persistent wake cover is the window that exists even when the lock
     * overlay has not been added yet. Brightness is display-wide, so holding zero here works on
     * the first ACTION_SCREEN_ON exactly like on later wakes. The cover stays attached for the
     * whole session; clearWakeBrightnessHold() drops this override with the overlay's one.
     */
    private fun setWakeCoverScreenBrightness(brightness: Float) {
        val cover = wakeCoverView ?: return
        val manager = windowManager ?: return
        val params = wakeCoverParams ?: return
        if (params.screenBrightness == brightness) return

        params.screenBrightness = brightness
        try {
            manager.updateViewLayout(cover, params)
        } catch (exception: RuntimeException) {
            Diag.w(TAG, "Unable to update wake cover brightness", exception)
        }
    }

    private fun setWakeWindowsBrightness(brightness: Float) {
        setLockOverlayScreenBrightness(brightness)
        setWakeCoverScreenBrightness(brightness)
    }

    /** Effective brightness override for logs: the cover sits above the overlay when it exists. */
    private fun currentWakeBrightnessOverride(): Float {
        val cover = wakeCoverView
        val coverParams = wakeCoverParams
        if (cover != null && coverParams != null &&
            coverParams.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        ) {
            return coverParams.screenBrightness
        }
        return (lockOverlay?.layoutParams as? WindowManager.LayoutParams)?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }

    private fun hasActiveBrightnessHold(): Boolean {
        if (wakeCoverView != null && wakeCoverParams?.screenBrightness == 0f) return true
        val params = lockOverlay?.layoutParams as? WindowManager.LayoutParams
        return params?.screenBrightness == 0f
    }

    private fun holdWakeBrightness() {
        mainHandler.removeCallbacks(releaseWakeBrightness)
        wakeBrightnessHeld = true
        // The cover is created during service startup; keep the ensure here for the recovery
        // paths that can reach a wake before that prebuild has run.
        ensureWakeCover()
        setWakeWindowsBrightness(0f)
    }

    private fun releaseWakeBrightnessSoon() {
        if (!wakeBrightnessHeld) return
        mainHandler.removeCallbacks(releaseWakeBrightness)
        mainHandler.postDelayed(releaseWakeBrightness, WAKE_BRIGHTNESS_HOLD_MS)
    }

    /**
     * Ends the wake brightness hold with a short ramp instead of handing the panel straight
     * back to the system level. The hold is what hides the stale framebuffer the display
     * presents before our first frame lands, so a slightly longer hold reads as a deliberate
     * fade-in rather than a flash of the previous picture.
     */
    // The stale framebuffer is hidden only while the panel is held at zero brightness. Releasing
    // the hold on a fixed delay races the first composed frame: on a cold start that frame can
    // land after the ramp has already brightened the panel, and an old picture shows through
    // (defect 3). Run the ramp from the first frame we actually submit, with a deadline so a
    // stalled pipeline can never leave the panel black.
    private var wakeRampPending = false
    private val wakeRampOnFrame: android.view.Choreographer.FrameCallback =
        object : android.view.Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!wakeRampPending) return
                // ID-061: one composed frame is not enough by itself - the panel must not be
                // handed back before the lock screen under the closed cover is fully drawn,
                // otherwise the release lands on the icon-only prepared frame.
                if (!wakeContentReadyForBrightness()) {
                    wakeRampReadyFrames = 0
                    android.view.Choreographer.getInstance().postFrameCallback(this)
                    return
                }
                // requireIsLaidOut in doFrame runs before this frame's traversal. Give the
                // compositor one more full frame so the finished layer can actually be submitted.
                if (wakeRampReadyFrames < WAKE_RAMP_READY_FRAMES) {
                    wakeRampReadyFrames++
                    android.view.Choreographer.getInstance().postFrameCallback(this)
                    return
                }
                wakeRampPending = false
                wakeRampReadyFrames = 0
                mainHandler.removeCallbacks(wakeRampDeadline)
                easeWakeBrightnessUp()
            }
        }
    private val wakeRampDeadline = Runnable {
        if (!wakeRampPending) return@Runnable
        wakeRampPending = false
        wakeRampReadyFrames = 0
        android.view.Choreographer.getInstance().removeFrameCallback(wakeRampOnFrame)
        Diag.w(TAG, "wake| brightness_ramp_deadline no_frame")
        easeWakeBrightnessUp()
    }

    /**
     * True when the frame about to be presented is the finished lock screen: content fully
     * opaque, the overlay actually attached/laid out, and the wake cover laid out and either
     * still opaque or already fully open. Checking only view alpha let a cold start release the
     * panel brightness before the first layout/draw pass had committed anything.
     */
    private fun wakeContentReadyForBrightness(): Boolean {
        if ((lockContentView?.alpha ?: 0f) < 0.99f) return false
        val overlay = lockOverlay ?: return false
        if (!overlay.isAttachedToWindow || !overlay.isLaidOut ||
            overlay.width <= 0 || overlay.height <= 0
        ) {
            return false
        }
        val cover = wakeCoverView ?: return false
        if (!cover.isAttachedToWindow || !cover.isLaidOut ||
            cover.width <= 0 || cover.height <= 0
        ) {
            return false
        }
        // With animation switched off the cover is already fully open (alpha 0); during the CRT
        // open it stays at 1 while progress grows, and a held black cover is alpha 1 as well.
        return cover.alpha >= 0.99f || cover.alpha <= 0.01f
    }

    private fun releaseWakeBrightnessAfterFirstFrame() {
        if (!wakeBrightnessHeld) return
        wakeRampPending = true
        wakeRampReadyFrames = 0
        val choreographer = android.view.Choreographer.getInstance()
        choreographer.removeFrameCallback(wakeRampOnFrame)
        choreographer.postFrameCallback(wakeRampOnFrame)
        mainHandler.removeCallbacks(wakeRampDeadline)
        mainHandler.postDelayed(wakeRampDeadline, WAKE_BRIGHTNESS_FIRST_FRAME_MAX_MS)
    }

    private fun cancelWakeRampOnFrame() {
        wakeRampPending = false
        wakeRampReadyFrames = 0
        android.view.Choreographer.getInstance().removeFrameCallback(wakeRampOnFrame)
        mainHandler.removeCallbacks(wakeRampDeadline)
    }

    private fun easeWakeBrightnessUp() {
        if (!wakeBrightnessHeld) return
        wakeBrightnessRampAt = SystemClock.uptimeMillis()
        mainHandler.removeCallbacks(releaseWakeBrightness)
        rampOverlayBrightness(0f, estimatePanelBrightness(), WAKE_BRIGHTNESS_RAMP_MS)
        mainHandler.removeCallbacks(clearWakeBrightness)
        mainHandler.postDelayed(clearWakeBrightness, WAKE_BRIGHTNESS_RAMP_MS + 32L)
    }

    private fun clearWakeBrightnessHold() {
        mainHandler.removeCallbacks(releaseWakeBrightness)
        cancelWakeRampOnFrame()
        mainHandler.removeCallbacks(clearWakeBrightness)
        wakeBrightnessHeld = false
        mediaDimAnimator?.cancel()
        mediaDimAnimator = null
        setWakeWindowsBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
    }

    /**
     * Starts the black film at full opacity and eases it away. Called while the window is still
     * hidden, so the first composed frame of a wake is black rather than the previous wallpaper.
     */
    private fun playWakeScrim() {
        val scrim = lockScrimView ?: return
        scrim.animate().cancel()
        scrim.alpha = 1f
        scrim.animate().alpha(0f).setDuration(WAKE_SCRIM_FADE_MS).start()
    }

    /**
     * Coarse steps for the window brightness. Every change is a window update, so a smooth
     * per-frame value would issue sixty layout requests a second for an imperceptible gain.
     */
    private fun quantizedBrightness(value: Float): Float =
        (value.coerceIn(0f, 1f) * BRIGHTNESS_RAMP_STEPS).roundToInt() / BRIGHTNESS_RAMP_STEPS

    private fun estimatePanelBrightness(): Float {
        // A window override reads back as "none" after a wake, so at that point the panel is
        // showing the system level. Ramping up from that estimate avoids the visible step to
        // full brightness when the wake hold is released.
        val raw = runCatching {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        }.getOrDefault(128)
        return (raw / 255f).coerceIn(0.05f, 1f)
    }

    private fun rampOverlayBrightness(from: Float, to: Float, durationMs: Long) {
        mediaDimAnimator?.cancel()
        mediaDimAnimator = ValueAnimator.ofFloat(from, to).apply {
            duration = durationMs
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { animation ->
                setWakeWindowsBrightness(quantizedBrightness(animation.animatedValue as Float))
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    mediaDimAnimator = null
                }
            })
            start()
        }
    }

    /**
     * Sleep fade done entirely with the black film. The panel brightness is left alone: driving
     * it to zero in coarse steps is what made the last second read as two hard levels, and the
     * system sleep that follows would then drop an already black panel anyway.
     */
    private fun fadeMediaToBlackThenOff() {
        if (mediaFadeToOffPending) return
        val scrim = lockScrimView ?: return
        mediaFadeToOffPending = true
        mediaDimmed = true
        mediaDimAnimator?.cancel()
        val animator = ValueAnimator.ofFloat(scrim.alpha, 1f).apply {
            duration = MEDIA_FADE_TO_OFF_MS
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { animation ->
                scrim.alpha = animation.animatedValue as Float
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (mediaDimAnimator !== animation) return
                    mediaDimAnimator = null
                    if (!mediaActive) {
                        mediaFadeToOffPending = false
                        return
                    }
                    requestSystemScreenOff()
                }
            })
        }
        mediaDimAnimator = animator
        animator.start()
    }

    private fun setLockOverlayFocusable(focusable: Boolean) {
        val overlay = lockOverlay ?: return
        val manager = windowManager ?: return
        val params = overlay.layoutParams as? WindowManager.LayoutParams ?: return
        val updatedFlags = if (focusable) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (params.flags == updatedFlags) return

        params.flags = updatedFlags
        try {
            manager.updateViewLayout(overlay, params)
            if (focusable) overlay.requestFocus()
        } catch (exception: RuntimeException) {
            Diag.w(TAG, "Unable to update lock overlay focusability", exception)
        }
    }

    private fun hideLockOverlay() {
        val overlay = lockOverlay ?: return
        mainHandler.removeCallbacks(deferredWakeReveal)
        mainHandler.removeCallbacks(openWakeCoverWhenReady)
        mainHandler.removeCallbacks(openWakeCoverAfterContent)
        mainHandler.removeCallbacks(forceOpenCoverWatchdog)
        clearPendingUnlock()
        // ID-176: make the lock window transparent while the wake cover is still up, then reset
        // the layers, and release the opaque cover last. Releasing the cover before the window
        // became transparent exposed a still-translucent window (stalled/cancelled fade) over
        // the desktop for a frame.
        setLockOverlayWindowAlpha(0f)
        setLockOverlayTouchable(false)
        setLockOverlayFocusable(false)
        overlay.clearFocus()
        stopMediaScreensaver(restoreContent = false, restoreIcon = false)
        resetLockRevealLayersForWake()
        startHintView?.animate()?.cancel()
        startHintView?.alpha = 0f
        clearWakeBrightnessHold()
        releaseWakeCover()
    }

    private fun setLockOverlayTouchable(touchable: Boolean) {
        val overlay = lockOverlay ?: return
        val manager = windowManager ?: return
        val params = overlay.layoutParams as? WindowManager.LayoutParams ?: return
        val updatedFlags = if (touchable) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        if (params.flags == updatedFlags) return

        params.flags = updatedFlags
        try {
            manager.updateViewLayout(overlay, params)
        } catch (exception: RuntimeException) {
            Diag.w(TAG, "Unable to update lock overlay touchability", exception)
        }
    }

    private fun recordUnlockPress(keyCode: Int, fromHatAxis: Boolean = false) {
        if (unlockPending) {
            // ID-060 self-heal: the flag only lives for one fade. If it outlived that budget the
            // fade was lost; age it out on the very press the user expects to unlock.
            val age = SystemClock.elapsedRealtime() - unlockStartedAt
            if (age <= UNLOCK_PENDING_MAX_MS) return
            Diag.w(TAG, "unlock| pending self_heal age=" + age)
            cancelPendingUnlock()
        }

        val now = SystemClock.elapsedRealtime()
        // A hat axis and the key event for the same physical press arrive a few ms apart; the code
        // below must only see one of them or every Down would cancel itself. This has to run before
        // the gate: while the code is matching, a duplicate signal must not be counted as the next
        // key or it shifts the whole sequence and abandons it.
        if (isDpadKey(keyCode) &&
            keyCode == lastDpadSignalKey &&
            fromHatAxis != lastDpadSignalFromHat &&
            now - lastDpadSignalAt <= DUPLICATE_DPAD_SIGNAL_MS
        ) {
            return
        }
        if (isDpadKey(keyCode)) {
            lastDpadSignalKey = keyCode
            lastDpadSignalAt = now
            lastDpadSignalFromHat = fromHatAxis
        }
        // 1.9.7 (059): the third press is the only fork. Two UPs and then DOWN open the code and
        // the rest of the sequence is swallowed; every other press keeps the triple-press
        // semantics exactly as they were.
        when (
            konamiGate.onPress(
                keyCode,
                now,
                pressCounter.count,
                pressCounter.lastKeyCode,
                KonamiTiming.MAX_GAP_MS,
            )
        ) {
            KonamiGate.Action.START_MATCH,
            KonamiGate.Action.PROGRESS,
            -> {
                // ID-185: 匹配期每进一键给一次轻震；第 1、2 下 ↑ 已走三击震动。
                playKonamiMatchHaptic()
                return
            }

            KonamiGate.Action.TRIGGER -> {
                if (CelebrationSettings.isEnabled(this)) {
                    resetPressProgress()
                    playKonamiCelebration()
                    return
                }
                // A2: with the egg switched off the Start is not swallowed; it falls through
                // and takes part in the ordinary press logic like any other key.
                Diag.i(TAG, "egg| disabled")
            }

            KonamiGate.Action.ABANDON,
            KonamiGate.Action.PASS,
            -> Unit
        }
        // ID-007 R2: 本下按键的可启动资格与帧身份（纯内存查询；模拟器解析留到第三下 preflight）。
        val clip = presentedClip
        val launchable = isLaunchablePresented()
        val clipId = clip?.let(GameLaunchPolicy::clipIdentity)
        // While the carousel owns the dots they accumulate for as long as they are on screen:
        // the slow triple press the user performs on a pad must not be split into singles by
        // the one second gap rule. The idle timer, not the gap, clears that count.
        val pressResult = GameLaunchPolicy.recordPress(
            counter = pressCounter,
            keyCode = keyCode,
            now = now,
            gapMs = if (dotsOwnSchedule) Long.MAX_VALUE else MAX_PRESS_GAP_MS,
            launchable = launchable,
            clipId = clipId,
            startClipId = startTripleClipId,
        )
        startTripleClipId = pressResult.startClipId
        val complete = pressResult.complete
        // WO-07 4.3: 记录三击进度时间，供强制揭盖延迟判断（完成即清）。
        pressProgressAt = if (complete) 0L else now

        cancelAutoScreenOff()
        // While the carousel runs the media timer owns dim and sleep. Re-arming the lock
        // screen's own timeout here slept the panel ten seconds after a key press, straight
        // from full brightness, so the second dim never happened.
        if (!mediaActive) scheduleAutoScreenOff()
        mainHandler.removeCallbacks(resetPresses)
        // 1.8.8 (065 / Q1=B): a key press cancels whatever the icon had accumulated.
        mainHandler.removeCallbacks(resetIconPresses)
        iconPressCounter.reset()
        updateProgress()
        // ID-127：按键序列/末键变了，同步第三位 ▶ 条件（常量级，只动绘制态）。
        refreshLaunchVisual()
        // A press before the carousel starts restarts its countdown, so the first wallpaper
        // never rotates out from under the dots (user report 2026-11-15 #3).
        if (mediaActive) {
            noteMediaKeyPress()
        } else {
            postponeMediaStart()
            noteWallpaperKeyPress()
        }
        // 1.5b §⑥: one feedback per press, stepping up light - medium - confirm, plus a nudge of
        // the dot row so the press is visible and not only felt.
        playUnlockPressHaptic(pressCounter.count)
        playDotShake(heavy = complete)
        if (launchable && keyCode == GameLaunchPolicy.START_KEY) {
            // ID-019: 可启动帧上按 START 时当前点放大 + 渐隐外环脉冲一次；第 3 下给 ▶ 高亮确认。
            val dotIndex = if (complete) 2 else (pressCounter.count - 1).coerceIn(0, 1)
            progressView?.pulseDot(dotIndex)
        }

        if (complete) {
            if (pressResult.launch && clip != null) {
                // ID-007 R2 唯一分叉：可启动帧三击 START → 保留 150ms 确认态再启动；否则普通解锁。
                startTripleClipId = null
                pendingLaunchClip = clip
                launchSettleUntil = SystemClock.uptimeMillis() + THIRD_DOT_DISPLAY_MS
                mainHandler.removeCallbacks(launchSettleEnd)
                mainHandler.removeCallbacks(launchConfirmRun)
                mainHandler.postDelayed(launchConfirmRun, THIRD_DOT_DISPLAY_MS)
            } else {
                // The third dot already fired the confirm haptic; the old LONG_PRESS inside unlock()
                // would double-fire within the same key event.
                unlock(!hapticTiersEnabled, THIRD_DOT_DISPLAY_MS)
            }
        } else if (!dotsOwnSchedule) {
            // While a dots row steps down on its own schedule a one second reset would blank
            // the count while the user is still deciding to press again.
            mainHandler.postDelayed(resetPresses, MAX_PRESS_GAP_MS)
        }
    }

    /**
     * Press feedback for the dots. 1.5.10 vibrates for a set number of milliseconds instead of
     * asking for a HapticFeedbackConstants effect: the panel has no amplitude control, so every
     * constant felt the same. With the tiers switched off this is the single flat tap of 1.4.x.
     */
    private fun playUnlockPressHaptic(count: Int) {
        val tier = count.coerceIn(1, 3) - 1
        val ms = if (hapticTiersEnabled) {
            hapticTierMs.getOrNull(tier) ?: LockBehaviorSettings.DEFAULT_HAPTIC_TIER_MS[tier]
        } else {
            LockBehaviorSettings.HAPTIC_MS_FLAT
        }
        Diag.i(
            TAG,
            "haptic| press=" + count + " ms=" + ms +
                " src=" + (if (hapticTiersEnabled) "custom" else "flat") +
                " dots=" + pressCounter.count,
        )
        vibrateOnce(ms)
    }

    /** ID-185: Konami 匹配期（第 3–10 键）轻震，时长取「轻」档；不改三击分档。 */
    private fun playKonamiMatchHaptic() {
        val ms = LockBehaviorSettings.HAPTIC_MS_LIGHT
        Diag.i(TAG, "haptic| konami match ms=" + ms)
        vibrateOnce(ms)
    }

    /**
     * One pulse, no pattern: the triple press is counted by the hand, and a two-part buzz would
     * read as two presses. `ms <= 0` is the "no vibration" tier.
     */
    private fun vibrateOnce(ms: Int) {
        if (ms <= 0) return
        val device = vibrator ?: return
        if (!device.hasVibrator()) return
        runCatching {
            device.vibrate(
                VibrationEffect.createOneShot(ms.toLong(), VibrationEffect.DEFAULT_AMPLITUDE),
            )
        }.onFailure { Diag.w(TAG, "haptic| vibrate failed ms=" + ms + " err=" + it) }
    }

    /**
     * Shakes the dot row on the existing TextView: translation and scale only, so no new layer
     * enters the compositor and the sleep/wake masks cannot be disturbed (§0.6).
     */
    private fun playDotShake(heavy: Boolean) {
        val dots = progressView ?: return
        if (!lockAnimationEnabled) return
        Diag.i(TAG, "haptic| dots_shake heavy=" + heavy)
        dotShakeAnimator?.cancel()
        val distance = dp(if (heavy) 4 else 2).toFloat()
        val peakScale = if (heavy) 1.28f else 1.15f
        val duration = if (heavy) 280L else 160L
        dotShakeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            interpolator = DecelerateInterpolator()
            addUpdateListener { animation ->
                val t = animation.animatedFraction
                // Damped wobble: three half swings with a shrinking amplitude, zero at t = 1.
                val wave = Math.sin((t * Math.PI * 3.0)).toFloat() * (1f - t)
                dots.translationX = wave * distance
                val scale = 1f + (peakScale - 1f) * (1f - t) * (1f - t)
                dots.scaleX = scale
                dots.scaleY = scale
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (dotShakeAnimator !== animation) return
                    dotShakeAnimator = null
                    dots.translationX = 0f
                    dots.scaleX = 1f
                    dots.scaleY = 1f
                }
            })
            start()
        }
    }

    private fun resetPressProgress() {
        if (unlockPending) return

        mainHandler.removeCallbacks(resetPresses)
        mainHandler.removeCallbacks(pressDotsStep)
        pressDotsShown = false
        pressDotsCount = 0
        pressCounter.reset()
        pressProgressAt = 0L
        startTripleClipId = null
        pendingLaunchClip = null
        mainHandler.removeCallbacks(launchConfirmRun)
        lastDpadSignalKey = KeyEvent.KEYCODE_UNKNOWN
        lastDpadSignalAt = 0L
        lastDpadSignalFromHat = false
        updateProgress()
        refreshLaunchVisual()
    }

    /**
     * 1.8.8 (065 / Q1=B): a tap on the centre icon counts exactly like a key press, but on its own
     * counter. Either counter clears the other first, so a tap-tap-key sequence never completes a
     * triple press across two input methods.
     */
    private fun recordIconPress() {
        if (unlockPending) {
            val age = SystemClock.elapsedRealtime() - unlockStartedAt
            if (age <= UNLOCK_PENDING_MAX_MS) return
            Diag.w(TAG, "unlock| pending self_heal age=" + age)
            cancelPendingUnlock()
        }
        if (pendingLaunchClip != null) return
        mainHandler.removeCallbacks(resetPresses)
        mainHandler.removeCallbacks(resetIconPresses)
        pressCounter.reset()
        startTripleClipId = null
        refreshLaunchVisual()
        val iconNow = SystemClock.elapsedRealtime()
        val complete = iconPressCounter.recordPress(ICON_PRESS_KEY, iconNow)
        iconPressProgressAt = if (complete) 0L else iconNow
        cancelAutoScreenOff()
        if (!mediaActive) scheduleAutoScreenOff()
        updateProgress()
        if (mediaActive) {
            noteMediaKeyPress()
        } else {
            postponeMediaStart()
            noteWallpaperKeyPress()
        }
        val count = iconPressCounter.count
        Diag.i(TAG, "press| src=icon count=" + count)
        playUnlockPressHaptic(count)
        playDotShake(heavy = complete)
        lockHomeIconView?.playPress()
        if (complete) {
            unlock(!hapticTiersEnabled, THIRD_DOT_DISPLAY_MS)
        } else {
            mainHandler.postDelayed(resetIconPresses, MAX_PRESS_GAP_MS)
        }
    }

    private fun lockNoticeRes(index: Int): Int = when (index) {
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
        Diag.i(TAG, "launch| notice=" + getString(resId))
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

    private fun hideLockNotice() {
        mainHandler.removeCallbacks(lockNoticeHide)
        lockNoticeViews.forEach { view ->
            if (view != null) {
                view.animate().cancel()
                view.alpha = 0f
            }
        }
    }

    /** ID-007 R2: 当前呈现帧是否具备启动资格（开关开 / 媒体呈现中 / 索引有唯一映射）。 */
    private fun isLaunchablePresented(): Boolean {
        val clip = presentedClip ?: return false
        if (!lockCycleState.isLocked || !mediaActive || !mediaPresentationStarted) return false
        if (!gameLaunchEnabledCache) return false
        return romIndex.launchPlanFor(clip) != null
    }

    /** ID-019: 帧切换/索引变化/设置变化后同步 ▶ 启动态与「按 START 启动」提示（只动绘制态与 alpha）。 */
    private fun refreshLaunchVisual() {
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

    private fun cancelStartHintCycle() {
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

    private fun updateStartHint(show: Boolean) {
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
    private fun attemptGameLaunch(clip: MediaClip) {
        val settings = MediaScreensaverSettingsStore.load(this)
        val current = presentedClip
        val sameClip = current != null &&
            GameLaunchPolicy.clipIdentity(current) == GameLaunchPolicy.clipIdentity(clip)
        val plan = if (sameClip) romIndex.launchPlanFor(clip) else null
        val romFile = plan?.let { File(it.romPath) }
        val romReadable = romFile != null && romFile.isFile && romFile.canRead()
        val packageName = if (romReadable) GameLauncher.resolvePackage(this) else null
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
        val failure = runCatching { startActivity(GameLauncher.buildIntent(launchArgs)) }.exceptionOrNull()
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

    private fun resetIconPressProgress() {
        if (unlockPending) return
        mainHandler.removeCallbacks(resetIconPresses)
        iconPressCounter.reset()
        iconPressProgressAt = 0L
        updateProgress()
        refreshLaunchVisual()
    }

    /** 1.8.8 (066): the finger position drives the row while it is down. */
    private fun onSwipeProgress(fraction: Float) {
        val view = progressView ?: return
        swipeFraction = fraction
        val scaled = fraction * 3f
        var lit = scaled.toInt().coerceIn(0, 3)
        var partial = scaled - lit
        if (lit >= 3) {
            lit = 3
            partial = 0f
        }
        if (lit > swipeLit) {
            // One tick per dot reached, so the hand feels the same stepping as a key press.
            for (step in (swipeLit + 1)..lit) playUnlockPressHaptic(step)
            playDotShake(heavy = lit >= 3)
        }
        swipeLit = lit
        view.setProgress(lit, partial)
    }

    /** 1.8.8 (066): a released or cancelled swipe hands the row back to the press counters. */
    private fun onSwipeEnded() {
        if (unlockPending) return
        swipeLit = 0
        swipeFraction = 0f
        if (dotsOwnSchedule) return
        renderMediaDots(maxOf(pressCounter.count, iconPressCounter.count))
    }

    /** Raw screen coordinates: the overlay covers the panel, so the icon rect decides the hit. */
    /**
     * 1.8.9 (083): true when the touch ended on the heart at the end of the game-info line.
     * Both info layers are checked because the one fading out is still tappable; only the glyph
     * itself counts, so a tap on the name never toggles anything.
     */
    private fun isFavoriteTap(rawX: Float, rawY: Float): Boolean {
        val views = mediaInfoViews ?: return false
        val location = IntArray(2)
        for (view in views) {
            if (view.alpha < 0.6f) continue
            view.getLocationOnScreen(location)
            val x = rawX - location[0]
            val y = rawY - location[1]
            if (x < 0f || y < 0f || x > view.width || y > view.height) continue
            val layout = view.layout ?: continue
            val text = view.text ?: continue
            if (text.isEmpty()) continue
            val heart = text.length - 1
            if (text[heart] != '\u2665' && text[heart] != '\u2661') continue
            val line = layout.getLineForVertical(y.toInt())
            if (line != layout.lineCount - 1) continue
            if (layout.getOffsetForHorizontal(line, x) >= heart) return true
        }
        return false
    }

    /** 1.8.9 (083): flip the favourite and cross-fade the info line to the new glyph. */
    private fun toggleFavorite() {
        val clip = infoClip ?: return
        MediaFavorites.toggle(this, clip)
        showMediaInfo(MediaScreensaverSettingsStore.load(this), clip, FAVORITE_TOGGLE_FADE_MS)
        scheduleAutoScreenOff()
    }

    private fun isIconHit(x: Float, y: Float): Boolean {
        val icon = lockHomeIconView ?: return false
        if (icon.width == 0 || icon.height == 0) return false
        val location = IntArray(2)
        icon.getLocationOnScreen(location)
        return x >= location[0] && x <= location[0] + icon.width &&
            y >= location[1] && y <= location[1] + icon.height
    }

    private fun updateProgress() {
        // While the carousel owns the dots they show their own stepping count; a reset of the
        // press counter must not blank them mid step-down.
        if (dotsOwnSchedule) return
        // 1.8.8 (065 / Q4=A): one row serves both inputs; the two counters never hold a count at
        // the same time, so the larger one is the live one.
        renderMediaDots(maxOf(pressCounter.count, iconPressCounter.count))
    }

    private fun renderMediaDots(count: Int) {
        val view = progressView ?: return
        // 1.8.8 (066): DotProgressView paints the three dots, so a press count is a redraw, not a
        // TextView relayout. Which glyph means "done" is still the 074 ① setting, applied when the
        // overlay is built.
        view.setProgress(count, 0f)
    }

    private fun scheduleAutoScreenOff() {
        mainHandler.removeCallbacks(autoScreenOff)
        if (!lockCycleState.isLocked || !isScreenInteractive() || screenOffFadePending) return
        mainHandler.postDelayed(autoScreenOff, screenOffTimeoutMs)
    }

    private fun cancelAutoScreenOff() {
        mainHandler.removeCallbacks(autoScreenOff)
        if (screenOffFadePending) {
            screenOffFadePending = false
            // ID-176: cancel() runs the ViewPropertyAnimator end action too; invalidate the
            // generation first and drop the black film so an interrupted fade never sleeps.
            autoOffFadeGuard.cancel()
            lockScrimView?.animate()?.cancel()
            lockScrimView?.alpha = 0f
            lockContentView?.animate()?.cancel()
            lockContentView?.alpha = 1f
        }
    }

    private fun requestSystemScreenOff() {
        if (!lockCycleState.isLocked || !isScreenInteractive()) return
        if (unlockPending || screenOffFadePending) return
        val mediaWasActive = mediaActive
        stopMediaScreensaver(restoreContent = false, restoreIcon = !mediaWasActive)

        val scrim = lockScrimView
        if (!lockAnimationEnabled || scrim == null) {
            // The cover owns the last committed frame, so the panel cannot come back with a stale one.
            holdWakeCoverBlack()
            if (!performSystemScreenOff()) releaseWakeCover()
            return
        }

        // Cover the screen with the black film instead of fading the content out. Fading the
        // content exposed the wallpaper for one frame right before the panel went dark.
        screenOffFadePending = true
        autoOffFadeGuard.cancel()
        scrim.animate().cancel()
        val fadeToken = autoOffFadeGuard.begin()
        scrim.animate()
            .alpha(1f)
            .setDuration(FADE_OUT_MS)
            .withEndAction {
                // ID-176: ViewPropertyAnimator runs the end action on cancel as well; only the
                // live fade generation may take the panel to sleep.
                if (!screenOffFadePending || !autoOffFadeGuard.isCurrent(fadeToken)) {
                    return@withEndAction
                }
                autoOffFadeGuard.cancel()
                screenOffFadePending = false
                if (!lockCycleState.isLocked || !isScreenInteractive()) return@withEndAction
                // Switch the cover on only once the fade has finished, so the fade stays visible and
                // the frame that survives into the dark is a full black surface.
                beginSleepCollapse {
                    holdWakeCoverBlack()
                    if (!lockCycleState.isLocked || !isScreenInteractive()) return@beginSleepCollapse
                    if (!performSystemScreenOff()) {
                        // The system kept the panel awake: drop the cover, or the screen stays black.
                        releaseWakeCover()
                        scrim.animate().cancel()
                        scrim.animate().alpha(0f).setDuration(FADE_OUT_MS).start()
                        lockHomeIconView?.alpha = 1f
                        scheduleAutoScreenOff()
                    }
                }
            }
            .start()
    }

    private fun performSystemScreenOff(): Boolean {
        val accepted =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        if (!accepted) {
            Diag.w(TAG, "System rejected the accessibility lock-screen action")
        }
        return accepted
    }

    private fun isScreenInteractive(): Boolean = powerManager?.isInteractive == true

    private fun refreshLockBehavior() {
        val behavior = LockBehaviorSettings.load(this)
        lockAnimationEnabled = behavior.animationEnabled
        revealPace = behavior.revealPace
        hapticTiersEnabled = behavior.hapticTiersEnabled
        hapticTierMs = behavior.hapticTierMs
        screenOffTimeoutMs = behavior.screenOffSeconds * 1000L
    }

    private fun registerBatteryReceiver() {
        if (batteryReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val stickyIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(batteryReceiver, filter)
        }
        batteryReceiverRegistered = true
        if (stickyIntent != null) {
            applyBatteryState(stickyIntent)
        } else {
            batteryCharging = batteryManager?.isCharging == true
        }
    }

    /**
     * WO-07 4.4：USER_UNLOCKED 不带 data，MEDIA_MOUNTED 按 file 方案匹配，必须分两个
     * IntentFilter 注册（带 data 规则的 filter 匹配不到无 data 的广播）。
     */
    private fun registerStorageReceiver() {
        if (storageReceiverRegistered) return
        val unlockedFilter = IntentFilter(Intent.ACTION_USER_UNLOCKED)
        val mountedFilter = IntentFilter(Intent.ACTION_MEDIA_MOUNTED).apply { addDataScheme("file") }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(storageReceiver, unlockedFilter, Context.RECEIVER_NOT_EXPORTED)
                registerReceiver(storageReceiver, mountedFilter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(storageReceiver, unlockedFilter)
                registerReceiver(storageReceiver, mountedFilter)
            }
            storageReceiverRegistered = true
        } catch (exception: RuntimeException) {
            Diag.w(TAG, "bg| storage_receiver_failed", exception)
        }
    }

    private fun applyBatteryState(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level >= 0 && scale > 0) {
            batteryPercent = (level * 100f / scale).roundToInt().coerceIn(0, 100)
        }

        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        batteryCharging =
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL ||
                (plugged != 0 && status != BatteryManager.BATTERY_STATUS_DISCHARGING)
        batteryFull =
            status == BatteryManager.BATTERY_STATUS_FULL ||
                (batteryPercent == 100 && (batteryCharging || plugged != 0))

        updateLockStatus()
    }

    private fun lockOverlayWindowParams(hidden: Boolean): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.FILL
            setTitle("咚咚解锁")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (hidden) {
                alpha = 0f
                flags = flags or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            }
        }

    /**
     * 1.9.8 cold-start (ID-101): create the lock window hidden while the service starts, before
     * the first ACTION_SCREEN_ON. The window is alpha 0 and keeps its layers black, so turning
     * the service on during normal use covers nothing; the first wake only has to update the
     * alpha/brightness of a window that already exists instead of adding one while lit.
     */
    private fun prebuildLockOverlay() {
        if (lockOverlay != null) return
        val manager = windowManager ?: return
        val overlay = createLockOverlay()
        try {
            manager.addView(overlay, lockOverlayWindowParams(hidden = true))
            lockOverlay = overlay
            lockOverlayAddRetries = 0
            coverOpenDefers = 0
            Diag.i(TAG, "wake| prebuild_overlay hidden=true")
        } catch (exception: RuntimeException) {
            resetOverlayViewRefs(includeMedia = true)
            Diag.w(TAG, "Unable to prebuild lock overlay", exception)
        }
    }

    /**
     * 1.9.8 follow-up: rebuild the hidden prebuilt overlay for a changed appearance only while it
     * cannot be seen: panel off, or screen on but unlocked with the overlay hidden. Rebuilding
     * inside ACTION_SCREEN_ON used to remove the wake cover and drop the brightness hold mid-wake,
     * which is what made the slow reveal lose its black-to-colour animation after picking a
     * background colour. If the lock UI is showing, the change is deferred to the next screen-off.
     */
    private fun rebuildHiddenLockOverlayIfNeeded() {
        val current = LockAppearanceSettings.load(this)
        val applied = appliedAppearance
        if (applied == null || applied == current) return
        val oldOverlay = lockOverlay
        val windowAlpha =
            (oldOverlay?.layoutParams as? WindowManager.LayoutParams)?.alpha ?: 0f
        val panelDark = !isScreenInteractive()
        val hiddenAwake = !lockCycleState.isLocked && windowAlpha < 0.01f
        if (!panelDark && !hiddenAwake) {
            Diag.i(TAG, "wake| appearance_rebuild deferred locked=" + lockCycleState.isLocked)
            return
        }
        if (oldOverlay == null && wakeCoverView == null) return
        Diag.i(TAG, "wake| appearance_rebuild dark=" + panelDark + " locked=" + lockCycleState.isLocked +
            " windowAlpha=" + windowAlpha)
        resetRevealAnimationState()
        clearWakeBrightnessHold()
        mainHandler.removeCallbacks(retryLockOverlayAdd)
        mainHandler.removeCallbacks(forceOpenCoverWatchdog)
        removeWakeCover()
        lockOverlay = null
        resetOverlayViewRefs(includeMedia = false)
        iconPreparedForWake = false
        screenOffAfterUnlock = false
        val manager = windowManager
        if (oldOverlay != null && manager != null) {
            try {
                manager.removeViewImmediate(oldOverlay)
            } catch (exception: RuntimeException) {
                Diag.w(TAG, "Unable to remove lock overlay for appearance rebuild", exception)
            }
        }
        // Same order as service startup: hidden black overlay first, then the wake cover above it.
        prebuildLockOverlay()
        ensureWakeCover()
    }

    private fun showLockOverlay(wakeUp: Boolean = false) {
        refreshLockBehavior()
        ensureBackgroundLoaded()
        Diag.i(TAG, "wake| show_lock wakeUp=" + wakeUp + " exists=" + (lockOverlay != null) +
            " prepared=" + iconPreparedForWake +
            " windowAlpha=" + ((lockOverlay?.layoutParams as? WindowManager.LayoutParams)?.alpha))
        if (lockOverlay != null && appliedAppearance != LockAppearanceSettings.load(this)) {
            val staleWindowAlpha =
                (lockOverlay?.layoutParams as? WindowManager.LayoutParams)?.alpha ?: 0f
            if (!isScreenInteractive() || (!lockCycleState.isLocked && staleWindowAlpha < 0.01f)) {
                rebuildHiddenLockOverlayIfNeeded()
            } else {
                // Never tear the overlay and wake cover down in the middle of a reveal. Keep the
                // old appearance for this wake; ACTION_SCREEN_OFF rebuilds before the next one.
                Diag.w(TAG, "wake| appearance_stale_deferred locked=" + lockCycleState.isLocked)
            }
        }
        if (lockOverlay != null) {
            updateLockStatus()
            if (wakeUp && lockRevealInProgress) {
                // A second screen-on callback can arrive for the same wake. Restarting the
                // reveal resets the already-visible layers to alpha 0 and produces a short
                // black/gray blink, so ignore the duplicate for every pace.
                return
            }
            val windowAlpha = (lockOverlay?.layoutParams as? WindowManager.LayoutParams)?.alpha ?: 0f
            if (wakeUp && iconPreparedForWake) {
                // The icon frame is already visible in the persistent window. Start the
                // six-stage reveal without restoring the previous full lock content first.
                iconPreparedForWake = false
                screenOffAfterUnlock = false
                animateLockOverlayIn()
            } else {
                // Every wake goes through the reveal now: showing the complete content at once
                // made the centre icon pop up out of the black hold, which reads as a flash.
                iconPreparedForWake = false
                screenOffAfterUnlock = false
                animateLockOverlayIn()
            }
            return
        }
        val manager = windowManager ?: return

        val overlay = createLockOverlay()
        try {
            manager.addView(overlay, lockOverlayWindowParams(hidden = false))
            lockOverlay = overlay
            lockOverlayAddRetries = 0
            coverOpenDefers = 0
            overlay.requestFocus()
            // Added after the overlay so it stays above it; it is moved out of the way with alpha,
            // never by removing the view, because a remove/add pair re-lays out and flashes.
            ensureWakeCover()
            raiseWakeCoverIfNeeded()
            updateProgress()
            updateLockStatus()
            screenOffAfterUnlock = false
            animateLockOverlayIn()
        } catch (exception: RuntimeException) {
            resetOverlayViewRefs(includeMedia = true)
            Diag.e(TAG, "Unable to add lock overlay", exception)
            // A stale accessibility window token (seen for a while after `install -r`, and
            // whenever the service is re-created) rejects addView even though the service itself
            // is alive. Retrying costs nothing while the wake cover is still closed, and it is the
            // only way to get the lock back without asking the user to re-register the service.
            if (wakeUp && isScreenInteractive() && lockOverlayAddRetries < LOCK_OVERLAY_ADD_RETRY_MAX) {
                lockOverlayAddRetries++
                mainHandler.removeCallbacks(retryLockOverlayAdd)
                mainHandler.postDelayed(
                    retryLockOverlayAdd,
                    LOCK_OVERLAY_ADD_RETRY_MS * lockOverlayAddRetries,
                )
            }
        }
    }

    private fun cancelLockRevealAnimations() {
        lockRevealInProgress = false
        mainHandler.removeCallbacks(finishLockReveal)
        val animator = revealTimelineAnimator
        revealTimelineAnimator = null
        animator?.cancel()
        lockContentView?.animate()?.cancel()
        lockDetailView?.animate()?.cancel()
        lockHintView?.animate()?.cancel()
        lockSwipeHintView?.animate()?.cancel()
        progressView?.animate()?.cancel()
        startHintView?.animate()?.cancel()
        lockStatusBarView?.animate()?.cancel()
        cancelBackgroundLayerAnimations()
    }

    private fun resetLockRevealLayersForWake() {
        cancelLockRevealAnimations()
        cancelStartHintCycle()
        lockContentView?.alpha = 1f
        lockDetailView?.alpha = 1f
        lockHintView?.alpha = 0f
        lockSwipeHintView?.alpha = 0f
        progressView?.alpha = 0f
        startHintView?.animate()?.cancel()
        startHintView?.alpha = 0f
        progressView?.cancelPulse()
        progressView?.setLaunchMode(false, UiPalette.GAME_LAUNCH_ACCENT)
        mainHandler.removeCallbacks(pressDotsStep)
        pressDotsShown = false
        pressDotsCount = 0
        lockStatusBarView?.alpha = 0f
        setBackgroundLayerAlpha(0f)
    }

    private fun showCompleteLockContent() {
        restoreOverlayBackgroundColor()
        resetRevealAnimationState()
        lockContentView?.alpha = 1f
        composeCompleteLockLayers()
        setBackgroundLayerAlpha(1f)
    }

    /**
     * WO-11 4.2：解锁打断未完成的揭幕时，若黑封面仍整幅遮盖（alpha≈1 且 blackFraction≈1），
     * 在封面后把 content/bg/scrim 直接拉齐为完整锁屏——帧在盖后不可见，不产生可见 JUMP；
     * 随后 startUnlockFadeTail 放盖/淡出的是完整锁屏，不再出现「scrim=0 且 content≈0.05」
     * 的 GAP。封面已开或半开时不动（拉齐会可见跳变）。
     */
    private fun completeRevealUnderClosedCoverForUnlock() {
        if (!lockRevealInProgress) return
        val cover = wakeCoverView ?: return
        if (cover.alpha < 0.99f || cover.blackFraction() < 0.99f) return
        // flash 守卫的 WALLPAPER_EARLY 只看 bg≥0.90 与唤醒后 elapsed<380ms：本次唤醒还不到
        // 黑场保持结束+120ms 时（极早的三击打断揭幕）只拉齐内容、不抬背景——内容=1 已使
        // GAP（max≤0.25）不成立，背景保持原值也不会读出「提前壁纸」。
        val wakeElapsed = SystemClock.uptimeMillis() - wakeScreenOnUptime
        val raiseBackground = wakeScreenOnUptime <= 0L || wakeElapsed >= WAKE_BLACK_HOLD_MS + 140L
        Diag.i(TAG, "unlock| complete_reveal_under_cover content=" + (lockContentView?.alpha ?: 0f) +
            " bg=" + backgroundLayerAlpha() + " cover=" + cover.progress +
            " raise_bg=" + raiseBackground + " wake_elapsed=" + wakeElapsed)
        lockScrimView?.animate()?.cancel()
        lockScrimView?.alpha = 0f
        lockContentView?.alpha = 1f
        composeCompleteLockLayers()
        if (raiseBackground) setBackgroundLayerAlpha(1f)
    }

    private fun resetRevealAnimationState() {
        lockRevealInProgress = false
        mainHandler.removeCallbacks(finishLockReveal)
        val animator = revealTimelineAnimator
        revealTimelineAnimator = null
        animator?.cancel()
        lockContentView?.animate()?.cancel()
        lockDetailView?.animate()?.cancel()
        lockHintView?.animate()?.cancel()
        lockSwipeHintView?.animate()?.cancel()
        progressView?.animate()?.cancel()
        lockStatusBarView?.animate()?.cancel()
        cancelBackgroundLayerAnimations()
    }

    private fun composeCompleteLockLayers() {
        if (!mediaActive) lockHomeIconView?.alpha = 1f
        lockDetailView?.alpha = 1f
        lockHintView?.alpha = 1f
        lockSwipeHintView?.alpha = 1f
        progressView?.alpha = 1f
        lockStatusBarView?.alpha = 1f
    }

    private fun prepareIconOnlyForWake() {
        if (!lockCycleState.isLocked) lockCycleState.lockNow()
        if (lockOverlay == null) {
            showLockOverlay()
        }
        if (lockOverlay == null) return

        clearPendingUnlock()
        resetLockRevealLayersForWake()
        // ID-061: black first, window params last. resetLockRevealLayersForWake() sets the
        // content and the centre icon to 1, and holdWakeBrightness() below is a window update:
        // the compositor therefore submitted one fully drawn lock screen while the panel was
        // still lit, which is the centre-icon flash. Zero the layers and black out the root so
        // the frame that updateViewLayout() commits is already black.
        lockHomeIconView?.alpha = 0f
        lockScrimView?.alpha = 1f
        lockOverlay?.alpha = 1f
        blackoutPreparedFrame()
        // Set the brightness override before the window is made visible. Setting it after
        // the alpha update can let one frame be composed at the normal panel brightness.
        holdWakeBrightness()
        // Last: show the (already black) frame, then relax the input flags.
        setLockOverlayWindowAlpha(1f)
        setLockOverlayTouchable(true)
        setLockOverlayFocusable(true)
        iconPreparedForWake = true
        screenOffAfterUnlock = true
        Diag.i(TAG, "wake| prepared_icon_frame pace=" + revealPace)
        // The frame left behind here is what the panel presents for the first frames after the
        // next wake, before the CRT cover has been composed. Keep it black for every pace: the
        // icon-only frame used to survive the slow pace only, which is exactly where the centre
        // icon was seen flashing - and the flash sat on the CRT dot that appears at the same
        // spot, which is why it read as the animation itself blinking. The CRT open now reveals
        // a fully composed lock screen instead of an icon-only frame.
        blackoutPreparedFrame()
    }

    /**
     * Makes black the last submitted frame while the panel is still on. The display can
     * present the previous buffer (wallpaper, carousel frame) for a few frames after the
     * panel lights up again and before the lock screen's first frame is committed.
     */
    private fun blackoutForSleep() {
        mainHandler.removeCallbacks(deferredWakeReveal)
        mainHandler.removeCallbacks(openWakeCoverWhenReady)
        mainHandler.removeCallbacks(openWakeCoverAfterContent)
        mainHandler.removeCallbacks(forceOpenCoverWatchdog)
        cancelLockRevealAnimations()
        holdWakeCoverBlack()
        lockScrimView?.animate()?.cancel()
        lockScrimView?.alpha = 1f
        blackoutPreparedFrame()
    }

    private fun blackoutPreparedFrame() {
        // The centre icon is a child of its own; zeroing the container alpha alone left it
        // visible in the prepared frame (ID-061).
        lockHomeIconView?.alpha = 0f
        lockContentView?.alpha = 0f
        lockDetailView?.alpha = 0f
        setBackgroundLayerAlpha(0f)
        // The root stays black behind both a photo and a solid colour layer, so zeroing the
        // children can never leave a bright backdrop in the prepared frame.
        lockOverlay?.setBackgroundColor(Color.BLACK)
    }

    /**
     * The root is always black; the chosen photo or solid colour is a separate full-screen layer
     * whose alpha is animated by the reveal. This keeps the icon/hint stages on black for slow
     * reveal even when the appearance is a solid colour (previously the root colour showed at once).
     */
    private fun restoreOverlayBackgroundColor() {
        lockOverlay?.setBackgroundColor(Color.BLACK)
    }

    private fun backgroundLayerView(): View? = lockBackgroundImageView ?: lockSolidBackgroundView

    private fun backgroundLayerAlpha(): Float =
        lockBackgroundImageView?.alpha ?: lockSolidBackgroundView?.alpha ?: 0f

    private fun setBackgroundLayerAlpha(alpha: Float) {
        lockBackgroundImageView?.alpha = alpha
        lockSolidBackgroundView?.alpha = alpha
    }

    private fun cancelBackgroundLayerAnimations() {
        lockBackgroundImageView?.animate()?.cancel()
        lockSolidBackgroundView?.animate()?.cancel()
    }

    /**
     * Attaches the black cover window once, above the lock overlay. Adding or removing a window
     * forces a relayout and can flash, so the cover is created a single time; only its alpha and
     * its progress are animated afterwards.
     */
    private fun ensureWakeCover() {
        if (wakeCoverView != null) return
        val manager = windowManager ?: return
        val cover = CrtWakeCoverView()
        cover.progress = 1f
        cover.alpha = 0f
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
            // TRANSLUCENT is required: CrtWakeCoverView paints black bands around a transparent
            // hole, and that hole has to let the already-composed lock screen show through.
            // OPAQUE would turn the CRT opening into a black panel instead.
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.FILL
            setTitle("咚咚解锁 · 唤醒封面")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        try {
            manager.addView(cover, params)
            wakeCoverView = cover
            wakeCoverParams = params
            // The wake path may create the cover while the lock overlay does not exist yet; the
            // overlay is then added later and would sit above the cover, hiding the CRT open.
            if (lockOverlay == null) wakeCoverNeedsRaise = true
        } catch (exception: RuntimeException) {
            Diag.w(TAG, "Unable to add wake cover window", exception)
        }
    }

    /**
     * The cover has to be the topmost window. When it was created first (ACTION_SCREEN_ON runs
     * before the lock overlay exists) the overlay is added above it, so the cover is re-added once.
     * This only happens while the panel is still black, so the remove/add pair cannot be seen.
     */
    private fun raiseWakeCoverIfNeeded() {
        if (!wakeCoverNeedsRaise) return
        val cover = wakeCoverView ?: return
        val coverParams = wakeCoverParams ?: return
        val manager = windowManager ?: return
        wakeCoverNeedsRaise = false
        try {
            manager.removeViewImmediate(cover)
            manager.addView(cover, coverParams)
            Diag.i(TAG, "wake| cover_raise progress=" + cover.progress + " alpha=" + cover.alpha)
        } catch (exception: RuntimeException) {
            Diag.w(TAG, "Unable to raise wake cover window", exception)
        }
    }

    /**
     * Puts the cover back on top. During sleep the system can raise its own windows over it (the
     * emergency dialog after several power presses, the shade, the launcher), and whichever window
     * ends up on top is what the next wake shows for the first frames. The panel is dark or fully
     * blacked out when this runs, so the remove/add pair cannot be seen.
     */
    private fun raiseWakeCoverToTop(reason: String) {
        ensureWakeCover()
        val cover = wakeCoverView ?: return
        val coverParams = wakeCoverParams ?: return
        val manager = windowManager ?: return
        try {
            manager.removeViewImmediate(cover)
            manager.addView(cover, coverParams)
            Diag.i(TAG, "cover| raise_to_top reason=" + reason + " progress=" + cover.progress +
                " alpha=" + cover.alpha)
        } catch (exception: RuntimeException) {
            Diag.w(TAG, "Unable to raise wake cover window", exception)
        }
    }

    private fun holdWakeCoverBlack() {
        ensureWakeCover()
        val cover = wakeCoverView ?: return
        cancelCoverAnimator()
        // No animation into black: the panel is about to go dark, and a ramp would only spend the
        // frames that are still lit.
        cover.progress = 0f
        // Without the reveal animation nothing will ever open this cover into a picture, so the
        // pinhole it draws at progress 0 would just sit in the middle of a black screen.
        cover.solidBlack = !lockAnimationEnabled
        cover.alpha = 1f
        Diag.i(TAG, "cover| black uptime=" + SystemClock.uptimeMillis())
    }

    /**
     * Closes the CRT over the live screen before the panel sleeps: the raster narrows to a line,
     * the line shrinks to the middle and the cover ends fully black. The completion runs after the
     * last black frame has been handed to the compositor, so the sleep request cannot leave a lit
     * frame behind.
     */
    private fun beginSleepCollapse(onClosed: () -> Unit) {
        // Start the audio ramp together with the collapse. It used to wait for ACTION_SCREEN_OFF,
        // which is 380 ms of collapse plus the screen-off latency after the key press - the user
        // heard the music at full volume for that whole stretch before it began to drop.
        fadeOutMediaAudio(SLEEP_COVER_CLOSE_MS + 220L)
        val cover = wakeCoverView
        if (!lockAnimationEnabled || cover == null) {
            onClosed()
            return
        }
        cancelCoverAnimator()
        cover.progress = 1f
        cover.alpha = 1f
        Diag.i(TAG, "cover| collapse_start uptime=" + SystemClock.uptimeMillis())
        val animator = ValueAnimator.ofFloat(1f, 0f)
        animator.duration = SLEEP_COVER_CLOSE_MS
        animator.interpolator = AccelerateDecelerateInterpolator()
        animator.addUpdateListener { animation -> cover.progress = animation.animatedValue as Float }
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (wakeCoverAnimator !== animation) return
                wakeCoverAnimator = null
                cover.progress = 0f
                cover.alpha = 1f
                Diag.i(TAG, "cover| collapse_end uptime=" + SystemClock.uptimeMillis())
                onClosed()
            }
        })
        wakeCoverAnimator = animator
        animator.start()
    }

    private fun cancelCoverAnimator() {
        val animator = wakeCoverAnimator
        // Detach first: a cancelled animator still runs its end listener, and that listener must
        // not close or open the cover behind the caller's back.
        wakeCoverAnimator = null
        animator?.cancel()
        wakeCoverOpenActive = false
        mainHandler.removeCallbacks(wakeCoverOpenFrame)
    }

    private fun openWakeCover() {
        val cover = wakeCoverView ?: return
        cancelCoverAnimator()
        cover.solidBlack = false
        cover.alpha = 1f
        // Start every CRT open from the closed pinhole frame. At progress=1 the view draws
        // nothing, so a skipped first frame could skip the CRT animation entirely.
        cover.progress = 0f
        cover.invalidate()
        Diag.i(TAG, "cover| open_start uptime=" + SystemClock.uptimeMillis())
        if (!lockAnimationEnabled) {
            cover.progress = 1f
            cover.alpha = 0f
            return
        }
        val scale = runCatching {
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        if (scale <= 0.01f) {
            cover.progress = 1f
            cover.alpha = 0f
            Diag.i(TAG, "cover| open_end uptime=" + SystemClock.uptimeMillis())
            return
        }
        val frames = (WAKE_COVER_OPEN_FRAMES * scale).roundToInt().coerceAtLeast(1)
        wakeCoverOpenStep = 1f / frames
        wakeCoverOpenActive = true
        mainHandler.postDelayed(wakeCoverOpenFrame, WAKE_COVER_OPEN_FRAME_MS)
    }

    private fun releaseWakeCover() {
        cancelCoverAnimator()
        wakeCoverView?.let {
            it.progress = 1f
            it.solidBlack = false
            it.alpha = 0f
        }
    }

    private fun removeWakeCover() {
        cancelCoverAnimator()
        val cover = wakeCoverView
        wakeCoverView = null
        wakeCoverParams = null
        wakeCoverNeedsRaise = false
        val manager = windowManager
        if (cover != null && manager != null) {
            try {
                manager.removeViewImmediate(cover)
            } catch (exception: RuntimeException) {
                Diag.w(TAG, "Unable to remove wake cover window", exception)
            }
        }
    }

    /**
     * Black bands above and below an opening gap, with a glowing seam. At progress 1 it draws
     * nothing at all, so it can stay attached for the whole session.
     */
    private inner class CrtWakeCoverView : View(this@UnlockAccessibilityService) {
        private val blackPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x59FFFFFF
            style = Paint.Style.FILL
        }
        private val seamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            style = Paint.Style.FILL
        }
        private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            style = Paint.Style.FILL
        }
        private val dotGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val starPath = Path()

        var progress = 1f
            set(value) {
                val clamped = value.coerceIn(0f, 1f)
                if (field == clamped) return
                field = clamped
                invalidate()
            }

        // 1.5.11: with the reveal animation switched off the cover has to stay a plain black
        // surface. progress = 0 paints the CRT pinhole in the centre, which is exactly the dot
        // the user still saw after disabling the animation.
        var solidBlack = false

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (solidBlack) {
                canvas.drawColor(Color.BLACK)
                return
            }
            val p = progress
            if (p >= 0.995f) return
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w * 0.5f
            val cy = h * 0.5f
            // Real CRT power-on, in the order the user described: a round dot appears in the middle
            // and flares into a four-point star, the star stretches sideways into a thin line, and
            // only then does the line open up and down into the raster.
            val dotEnd = 0.16f
            val stretchEnd = 0.26f
            val thinHalf = dp(2).toFloat()
            if (p < dotEnd) {
                canvas.drawColor(Color.BLACK)
                val t = p / dotEnd
                // The core stays round; only the halo and the four spikes grow with it.
                val core = dp(4).toFloat() + dp(6).toFloat() * (t * t)
                val spikeX = dp(12).toFloat() + dp(76).toFloat() * t
                val spikeY = dp(9).toFloat() + dp(26).toFloat() * t
                starPaint.alpha = (255f * (0.32f + 0.68f * t)).toInt()
                // Four tapered arms, not bars: a bar reads as a rectangle, which the user rejected.
                val armW = dp(3).toFloat()
                starPath.reset()
                starPath.moveTo(cx - spikeX, cy)
                starPath.lineTo(cx, cy - armW)
                starPath.lineTo(cx + spikeX, cy)
                starPath.lineTo(cx, cy + armW)
                starPath.close()
                canvas.drawPath(starPath, starPaint)
                starPath.reset()
                starPath.moveTo(cx, cy - spikeY)
                starPath.lineTo(cx + armW, cy)
                starPath.lineTo(cx, cy + spikeY)
                starPath.lineTo(cx - armW, cy)
                starPath.close()
                canvas.drawPath(starPath, starPaint)
                val glowRadius = core * 6f
                dotGlowPaint.shader = RadialGradient(
                    cx,
                    cy,
                    glowRadius,
                    intArrayOf(0xCCFFFFFF.toInt(), 0x44FFFFFF, 0x00FFFFFF),
                    floatArrayOf(0f, 0.35f, 1f),
                    Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(cx, cy, glowRadius, dotGlowPaint)
                canvas.drawCircle(cx, cy, core, seamPaint)
                return
            }
            val halfWidth: Float
            val halfGap: Float
            if (p < stretchEnd) {
                // The star's horizontal arm wins: the beam widens to the full panel while it is
                // still only a few dp tall.
                val t = (p - dotEnd) / (stretchEnd - dotEnd)
                halfWidth = lerp(dp(24).toFloat(), w * 0.5f, t * t)
                halfGap = lerp(dp(7).toFloat(), thinHalf * 1.6f, t)
            } else {
                halfWidth = w * 0.5f
                val open = ((p - stretchEnd) / (1f - stretchEnd)).coerceIn(0f, 1f)
                halfGap = if (open < 0.22f) {
                    lerp(thinHalf * 1.6f, thinHalf, open / 0.22f)
                } else {
                    val t = (open - 0.22f) / 0.78f
                    lerp(thinHalf, h * 0.5f, t * t * (3f - 2f * t))
                }
            }
            val top = cy - halfGap
            val bottom = cy + halfGap
            // Everything outside the beam stays black; the beam is a hole that lets the already
            // composed lock screen through.
            canvas.drawRect(0f, 0f, w, top, blackPaint)
            canvas.drawRect(0f, bottom, w, h, blackPaint)
            val lineHalf = dp(1).toFloat()
            if (halfGap <= thinHalf * 2f) {
                // Thin phase: one solid white beam with a soft halo.
                val glowY = dp(9).toFloat()
                canvas.drawRect(cx - halfWidth, top - glowY, cx + halfWidth, bottom + glowY, glowPaint)
                canvas.drawRect(cx - halfWidth, top, cx + halfWidth, bottom, seamPaint)
            } else {
                // Raster phase: the beam becomes a hole, only its two opening edges stay bright.
                val glowY = dp(7).toFloat()
                canvas.drawRect(0f, top - glowY, w, top + glowY, glowPaint)
                canvas.drawRect(0f, bottom - glowY, w, bottom + glowY, glowPaint)
                canvas.drawRect(0f, top - lineHalf, w, top + lineHalf, seamPaint)
                canvas.drawRect(0f, bottom - lineHalf, w, bottom + lineHalf, seamPaint)
            }
        }

        /**
         * Fraction of the panel this mask paints black right now. The guard needs it because the
         * layer alpha stays 1.0 for the whole open: only the hole grows. Same geometry as onDraw,
         * so the two can never drift apart. 1 = fully black, 0 = nothing covered.
         */
        fun blackFraction(): Float {
            if (solidBlack) return 1f
            val p = progress
            if (p >= 0.995f) return 0f
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return 1f
            val dotEnd = 0.16f
            val stretchEnd = 0.26f
            val thinHalf = dp(2).toFloat()
            val halfWidth: Float
            val halfGap: Float
            if (p < dotEnd) {
                // Full black plus the star; the star is a few dp wide, so treat it as black.
                return 1f
            } else if (p < stretchEnd) {
                val t = (p - dotEnd) / (stretchEnd - dotEnd)
                halfWidth = lerp(dp(24).toFloat(), w * 0.5f, t * t)
                halfGap = lerp(dp(7).toFloat(), thinHalf * 1.6f, t)
            } else {
                halfWidth = w * 0.5f
                val open = ((p - stretchEnd) / (1f - stretchEnd)).coerceIn(0f, 1f)
                halfGap = if (open < 0.22f) {
                    lerp(thinHalf * 1.6f, thinHalf, open / 0.22f)
                } else {
                    val t = (open - 0.22f) / 0.78f
                    lerp(thinHalf, h * 0.5f, t * t * (3f - 2f * t))
                }
            }
            val hole = (4f * halfWidth * halfGap) / (w * h)
            return (1f - hole).coerceIn(0f, 1f)
        }

        private fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * t
    }

    private fun startStandardReveal() {
        val content = lockContentView ?: return
        iconPreparedForWake = false
        screenOffAfterUnlock = false
        // Hide the content/background before composing the full layers. Calling
        // showCompleteLockContent() first would make the icon and wallpaper visible for one
        // frame before this method resets them to alpha 0.
        resetRevealAnimationState()
        content.alpha = 0f
        setBackgroundLayerAlpha(0f)
        composeCompleteLockLayers()
        playWakeScrim()
        lockOverlay?.alpha = 1f
        setLockOverlayWindowAlpha(1f)
        setLockOverlayTouchable(true)
        setLockOverlayFocusable(true)
        lockRevealInProgress = true
        // Fade the wallpaper and the text/icon layers together. Animating only the content
        // container made the wallpaper appear instantly and made a short fade easy to miss.
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = STANDARD_REVEAL_START_DELAY_MS
            duration = STANDARD_REVEAL_FADE_MS
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { animation ->
                if (!lockRevealInProgress) return@addUpdateListener
                val alpha = animation.animatedValue as Float
                content.alpha = alpha
                setBackgroundLayerAlpha(alpha)
            }
            addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (revealTimelineAnimator !== animation || !lockRevealInProgress) {
                            return
                        }
                        content.alpha = 1f
                        setBackgroundLayerAlpha(1f)
                        lockRevealInProgress = false
                        revealTimelineAnimator = null
                    }
                },
            )
        }
        revealTimelineAnimator = animator
        animator.start()
        scheduleMediaScreensaver()
    }

    private fun animateLockOverlayIn() {
        Diag.i(TAG, "wake| reveal_start pace=" + revealPace + " animation=" + lockAnimationEnabled)
        restoreOverlayBackgroundColor()
        val content = lockContentView ?: return
        if (unlockPending) return

        val details = lockDetailView
        val hint = lockHintView
        val swipeHint = lockSwipeHintView
        val dots = progressView
        val status = lockStatusBarView
        if (!lockAnimationEnabled) {
            content.alpha = 1f
            details?.alpha = 1f
            hint?.alpha = 1f
            swipeHint?.alpha = 1f
            dots?.alpha = 1f
            status?.alpha = 1f
            setBackgroundLayerAlpha(1f)
            // 1.9.8: createLockOverlay() starts every layer hidden behind an opaque black scrim,
            // so the no-animation path has to restore the centre icon and drop that scrim itself.
            if (!mediaActive) lockHomeIconView?.alpha = 1f
            lockScrimView?.animate()?.cancel()
            lockScrimView?.alpha = 0f
            lockOverlay?.alpha = 1f
            setLockOverlayWindowAlpha(1f)
            setLockOverlayTouchable(true)
            setLockOverlayFocusable(true)
            lockRevealInProgress = false
            mainHandler.removeCallbacks(finishLockReveal)
            scheduleMediaScreensaver()
            return
        }

        if (revealPace == RevealPace.STANDARD) {
            startStandardReveal()
            return
        }

        screenOffFadePending = false
        autoOffFadeGuard.cancel()
        val previousAnimator = revealTimelineAnimator
        revealTimelineAnimator = null
        previousAnimator?.cancel()
        lockRevealInProgress = true
        mainHandler.removeCallbacks(finishLockReveal)
        content.animate().cancel()
        // Fade the icon block in instead of popping it: the wake path holds the panel black and
        // then opens the cover, so a hard jump here is exactly the "icon flash" the user reports.
        content.alpha = 0f
        content.animate()
            .alpha(1f)
            .setDuration(REVEAL_CONTENT_FADE_MS)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .start()
        details?.animate()?.cancel()
        details?.alpha = 1f
        // The centre icon is not part of the fade timeline; restore it here because the overlay
        // now starts every layer hidden (see createLockOverlay()).
        if (!mediaActive) lockHomeIconView?.alpha = 1f

        hint?.animate()?.cancel()
        hint?.alpha = 0f
        swipeHint?.animate()?.cancel()
        swipeHint?.alpha = 0f
        dots?.animate()?.cancel()
        dots?.alpha = 0f
        status?.animate()?.cancel()
        status?.alpha = 0f
        cancelBackgroundLayerAnimations()
        setBackgroundLayerAlpha(0f)

        // Make the window visible only after the first frame has been prepared, otherwise a
        // persistent overlay can briefly show the previous wallpaper at full opacity.
        playWakeScrim()
        lockOverlay?.alpha = 1f
        setLockOverlayWindowAlpha(1f)
        setLockOverlayTouchable(true)
        setLockOverlayFocusable(true)

        // Drive the whole reveal from one ValueAnimator. Six independent
        // ViewPropertyAnimators with start delays each schedule their own frame callbacks;
        // after a long screen-off the first frame can be delayed, making the sequence feel
        // inconsistent. One timeline keeps every stage on the same time base.
        val timing = SLOW_REVEAL_TIMING
        val totalMs = timing.iconHoldMs + timing.hintMs + timing.swipeHintMs +
            timing.dotsMs + timing.statusMs + timing.wallpaperMs
        val stageInterpolator = AccelerateDecelerateInterpolator()
        val animator = ValueAnimator.ofFloat(0f, totalMs.toFloat()).apply {
            duration = totalMs
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { animation ->
                if (!lockRevealInProgress) return@addUpdateListener
                val elapsed = animation.animatedValue as Float
                hint?.alpha = stageAlpha(
                    elapsed, timing.iconHoldMs, timing.hintMs, stageInterpolator,
                )
                swipeHint?.alpha = stageAlpha(
                    elapsed, timing.iconHoldMs + timing.hintMs, timing.swipeHintMs,
                    stageInterpolator,
                )
                dots?.alpha = stageAlpha(
                    elapsed, timing.iconHoldMs + timing.hintMs + timing.swipeHintMs,
                    timing.dotsMs, stageInterpolator,
                )
                status?.alpha = stageAlpha(
                    elapsed,
                    timing.iconHoldMs + timing.hintMs + timing.swipeHintMs + timing.dotsMs,
                    timing.statusMs,
                    stageInterpolator,
                )
                setBackgroundLayerAlpha(
                    stageAlpha(
                        elapsed,
                        timing.iconHoldMs + timing.hintMs + timing.swipeHintMs +
                            timing.dotsMs + timing.statusMs,
                        timing.wallpaperMs,
                        stageInterpolator,
                    ),
                )
            }
            addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (!lockRevealInProgress || revealTimelineAnimator !== animation) return
                        revealTimelineAnimator = null
                        lockRevealInProgress = false
                        hint?.alpha = 1f
                        swipeHint?.alpha = 1f
                        dots?.alpha = 1f
                        status?.alpha = 1f
                        setBackgroundLayerAlpha(1f)
                    }
                },
            )
        }
        revealTimelineAnimator = animator
        // Start after the window has been made visible for one frame. Otherwise the first
        // frame after a deep sleep can consume part of the icon hold before the panel lights.
        lockOverlay?.post {
            if (revealTimelineAnimator === animator && lockRevealInProgress) {
                animator.start()
            } else {
                animator.cancel()
            }
        }
        scheduleMediaScreensaver()
    }

    private fun scheduleMediaScreensaver() {
        mainHandler.removeCallbacks(startMediaScreensaver)
        mainHandler.removeCallbacks(mediaStartWatchdog)
        stopMediaScreensaver(restoreContent = false)
        val settings = MediaScreensaverSettingsStore.load(this)
        if (!settings.enabled || !lockCycleState.isLocked || unlockPending) return
        if (!MediaStorageAccess.hasAccess(this)) return
        val delayMs = mediaStartDelayMs(settings)
        mainHandler.postDelayed(startMediaScreensaver, delayMs)
        mainHandler.postDelayed(mediaStartWatchdog, delayMs + 1_500L)
    }

    /**
     * Presses made while the lock screen is up but the carousel has not started push the start
     * back by one key-idle window: the user pressed the dots slowly on the very first wallpaper
     * and had it swapped away mid press.
     */
    private fun postponeMediaStart() {
        if (!lockCycleState.isLocked || mediaActive || unlockPending) return
        mainHandler.removeCallbacks(startMediaScreensaver)
        mainHandler.removeCallbacks(mediaStartWatchdog)
        val settings = MediaScreensaverSettingsStore.load(this)
        if (!settings.enabled || !MediaStorageAccess.hasAccess(this)) return
        val delayMs = mediaStartDelayMs(settings) + MEDIA_KEY_IDLE_MS
        mainHandler.postDelayed(startMediaScreensaver, delayMs)
        mainHandler.postDelayed(mediaStartWatchdog, delayMs + 1_500L)
    }

    private fun mediaStartDelayMs(settings: MediaScreensaverSettings): Long {
        val behavior = LockBehaviorSettings.load(this)
        val revealMs = when {
            !behavior.animationEnabled -> 0L
            behavior.revealPace == RevealPace.STANDARD -> STANDARD_REVEAL_FADE_MS
            else -> {
                val timing = SLOW_REVEAL_TIMING
                timing.iconHoldMs + timing.hintMs + timing.swipeHintMs +
                    timing.dotsMs + timing.statusMs + timing.wallpaperMs
            }
        }
        return revealMs + settings.startDelaySeconds * 1000L
    }

    /**
     * Two cross faded image layers for one bottom corner prop. Boxes and cartridges change
     * with the game, so they use the same alpha-only timeline as the cover; when a game has
     * no art for that corner the previous one fades out instead of disappearing.
     */
    private class CornerArt(val views: Array<ImageView>) {
        var activeIndex = 0

        fun reset() {
            views.forEach { view ->
                view.animate().cancel()
                view.setImageDrawable(null)
                view.alpha = 0f
            }
            activeIndex = 0
        }

        fun show(bitmap: Bitmap?, firstClip: Boolean, fadeMs: Int) {
            if (bitmap == null) {
                if (firstClip) {
                    reset()
                } else {
                    views.forEach { view ->
                        if (view.alpha > 0f) {
                            view.animate().alpha(0f).setDuration(fadeMs.toLong()).start()
                        }
                    }
                }
                return
            }
            if (firstClip) {
                views.forEach { view ->
                    view.animate().cancel()
                    view.setImageDrawable(null)
                    view.alpha = 0f
                }
                val current = views[activeIndex]
                current.setImageBitmap(bitmap)
                current.alpha = 1f
                return
            }
            val nextIndex = 1 - activeIndex
            val next = views[nextIndex]
            val current = views[activeIndex]
            next.animate().cancel()
            next.setImageBitmap(bitmap)
            next.alpha = 0f
            next.animate().alpha(1f).setDuration(fadeMs.toLong()).start()
            current.animate().cancel()
            current.animate().alpha(0f).setDuration(fadeMs.toLong()).start()
            activeIndex = nextIndex
        }
    }

    private fun ensureMediaViews(): Boolean {
        val content = lockContentView ?: return false
        val existing = mediaContainer
        if (existing != null) {
            // 1.5b: an overlay rebuild detaches the old content view but leaves the container
            // parented to it; a plain "parent == null" check would then never re-attach, and the
            // media layer would silently stop appearing after any rebuild.
            if (existing.parent !== content) {
                (existing.parent as? ViewGroup)?.removeView(existing)
                content.addView(existing, 0, mediaLayoutParams())
            }
            // A container built before the corner props existed (older overlay kept alive
            // across a rebuild) would otherwise never get them.
            ensureCornerViews(existing)
            // 1.6.1: the overlay is rebuilt per lock, which is when a changed corner assignment
            // is applied. Nothing is moved once the layer is visible.
            applyCornerLayouts(MediaScreensaverSettingsStore.load(this))
            return true
        }

        val container = FrameLayout(this).apply {
            // 1.5b: the media layer is now prebuilt while the overlay is still being assembled.
            // It must never start GONE: a GONE -> VISIBLE flip when the first clip starts would
            // relayout the lock overlay while it is on screen (§0.6). INVISIBLE stays out of the
            // compositor and shows without a layout pass.
            visibility = View.INVISIBLE
            alpha = 0f
            setBackgroundColor(Color.BLACK)
            isFocusable = false
            isFocusableInTouchMode = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        val backdropViews = Array(2) {
            ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                alpha = 0f
                // Kept VISIBLE from creation: toggling visibility mid rotation would relayout
                // the whole media layer and risk a white frame.
                visibility = View.VISIBLE
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                isFocusable = false
            }
        }
        backdropViews.forEach { view -> container.addView(view, mediaLayoutParams()) }
        // Two cover layers, cross faded by alpha, for the same reason as the backdrop: a
        // TransitionDrawable keeps reporting its first layer's intrinsic size, so a switch
        // between two aspect ratios could be drawn at the previous ratio until the next
        // relayout (the "wrong proportions until the screen was re-locked" glitch).
        val coverViews = Array(2) {
            ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                visibility = View.VISIBLE
                alpha = 0f
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                isFocusable = false
            }
        }
        coverViews.forEach { view -> container.addView(view, mediaLayoutParams()) }
        // Video layer: above the two cover layers (so the cover works as its poster frame) and
        // below scanlines/text/logo, so the overlays stay on top of moving footage.
        val videoLayer = android.view.TextureView(this).apply {
            visibility = View.VISIBLE
            alpha = 0f
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        videoLayer.surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(
                surface: android.graphics.SurfaceTexture,
                width: Int,
                height: Int,
            ) {
                Diag.i(TAG, "media| video surface " + width + "x" + height)
                mediaVideoSurfaceDirty = true
                mediaPlayer?.let { player -> player.setVideoTextureView(videoLayer) }
                mediaVideoSurfaceDirty = false
                // 1.7.1 (017): the posted surface can arrive after the first frame callback, so
                // the letterbox matrix is recomputed once the view has a real size.
                mainHandler.post { applyVideoScale(videoLayer) }
            }

            override fun onSurfaceTextureSizeChanged(
                surface: android.graphics.SurfaceTexture,
                width: Int,
                height: Int,
            ) {
                // 1.7.1 (017): the letterbox matrix is derived from the view size; a rotation or
                // a window resize used to leave the old matrix in place and squash the footage.
                mainHandler.post { applyVideoScale(videoLayer) }
            }

            override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean {
                Diag.i(TAG, "media| video surface destroyed")
                mediaVideoSurfaceDirty = true
                mediaPlayer?.clearVideoTextureView(videoLayer)
                // 1.7.2b (ID-056): the matrix belongs to the dead surface; a fresh one must not
                // inherit it, so drop it and force the next clip to recompute.
                videoLayer.setTransform(null)
                resetVideoScaleCache()
                return true
            }

            override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) = Unit
        }
        // 1.7.2b (ID-056): the surface callbacks can fire while the view still reports its
        // pre-rotation size. A real layout pass always follows a rotation, so recompute there.
        videoLayer.addOnLayoutChangeListener { v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                applyVideoScale(v as android.view.TextureView)
            }
        }
        container.addView(videoLayer, mediaLayoutParams())
        mediaVideoView = videoLayer
        val scanlines = ScanlineOverlayView(this).apply {
            visibility = View.GONE
        }
        container.addView(scanlines, mediaLayoutParams())
        // Two interchangeable text layers so a new game can cross fade in while the previous
        // one fades out on the same timeline as the cover. Both stay VISIBLE from creation:
        // toggling visibility mid rotation would force a relayout and risk a white frame.
        val infoViews = Array(2) {
            TextView(this).apply {
                setTextColor(Color.WHITE)
                textSize = 16f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                // No backing plate: a soft shadow keeps the text readable over any artwork.
                // The platform line is drawn 1.5x and bold; its shadow has to grow with it or
                // the glyphs read as washed out next to the smaller game name.
                // Glyph shadows are clipped at the view bounds. With no padding the 10dp blur
                // is cut off right under the text, showing as a hard-edged rectangle on light
                // artwork; the inset buys the blur room to fade out.
                setPadding(dp(16), dp(16), dp(16), dp(14))
                setShadowLayer(dp(10).toFloat(), 0f, dp(4).toFloat(), 0xD9000000.toInt())
                maxWidth = (resources.displayMetrics.widthPixels * 0.55f).toInt()
                visibility = View.VISIBLE
                alpha = 0f
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        }
        infoViews.forEach { view ->
            container.addView(
                view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    leftMargin = dp(12)
                    // Puts the second (game name) line on the logo's centre line, so the two
                    // blocks read as one row even though the logo image is bottom aligned.
                    // Both insets are 16dp smaller than the visible 28/24 because the text view
                    // now carries a 16dp padding that only exists to give the shadow room.
                    topMargin = dp(8)
                },
            )
        }
        // Fixed-size logo boxes, one per layer. Sizing the view from the drawable (the old
        // adjustViewBounds approach) changed the layout every time a logo with a different
        // aspect arrived, and the swap itself read as a hard cut instead of a cross fade.
        val logoViews = Array(2) {
            CornerArtView(this).apply {
                visibility = View.VISIBLE
                alpha = 0f
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        }
        logoViews.forEach { view ->
            container.addView(
                view,
                FrameLayout.LayoutParams(dp(268), dp(88)).apply {
                    gravity = Gravity.TOP or Gravity.END
                    topMargin = dp(16)
                    rightMargin = dp(28)
                },
            )
        }
        // Corner props: box art and cartridge, each seated where the user put it (1.6.1).
        ensureCornerViews(container)
        // Keep the media layer below the lock prompt and progress dots.
        content.addView(container, 0, mediaLayoutParams())
        mediaContainer = container
        mediaBackdropViews = backdropViews
        mediaCoverViews = coverViews
        mediaScanlineView = scanlines
        mediaInfoViews = infoViews
        mediaLogoViews = logoViews
        applyCornerLayouts(MediaScreensaverSettingsStore.load(this))
        return true
    }

    /**
     * 1.6.1: seats each props in the corner the user picked. Only runs while the overlay is being
     * assembled — moving a view on a visible lockscreen would relayout it (§0.6 red line), so a
     * settings change takes effect on the next lock and never mid-rotation.
     */
    private fun applyCornerLayouts(settings: MediaScreensaverSettings) {
        if (mediaPresentationStarted) return

        fun place(views: Array<out View>?, item: MediaCornerItem, horizontal: Int, top: Int, bottom: Int) {
            if (views.isNullOrEmpty()) return
            val corner = MediaCorner.values().firstOrNull { settings.cornerOf(it) == item } ?: return
            val gravity = when (corner) {
                MediaCorner.TOP_LEFT -> Gravity.TOP or Gravity.START
                MediaCorner.TOP_RIGHT -> Gravity.TOP or Gravity.END
                MediaCorner.BOTTOM_LEFT -> Gravity.BOTTOM or Gravity.START
                MediaCorner.BOTTOM_RIGHT -> Gravity.BOTTOM or Gravity.END
            }
            views.forEach { view ->
                val params = view.layoutParams as? FrameLayout.LayoutParams ?: return@forEach
                params.gravity = gravity
                params.leftMargin = dp(horizontal)
                params.rightMargin = dp(horizontal)
                params.topMargin = dp(top)
                params.bottomMargin = dp(bottom)
                // 1.7.1 (046): a left corner must paint against its left edge, a right corner
                // against its right edge; the slot box itself never moves.
                (view as? CornerArtView)?.setCornerAlignment(gravity)
                view.layoutParams = params
            }
        }

        // 1.7.5 (004): three sliders scale the props. Sizes are re-applied on every assembly —
        // an overlay kept alive across locks still picks up a changed slider without a relayout of
        // a visible frame.
        val metrics = resources.displayMetrics
        val propsWidth = (metrics.widthPixels * 0.18f).toInt()
        val propsHeight = (metrics.heightPixels * 0.20f).toInt()
        fun scale(views: Array<out View>?, baseWidth: Int, baseHeight: Int, percent: Int) {
            if (views.isNullOrEmpty()) return
            val factor = percent / 100f
            views.forEach { view ->
                val params = view.layoutParams as? FrameLayout.LayoutParams ?: return@forEach
                val width = (baseWidth * factor).toInt().coerceAtLeast(1)
                val height = (baseHeight * factor).toInt().coerceAtLeast(1)
                if (params.width == width && params.height == height) return@forEach
                params.width = width
                params.height = height
                view.layoutParams = params
            }
        }
        scale(mediaLogoViews, dp(268), dp(88), settings.scaleOf(MediaCornerItem.LOGO))
        // ID-121：3D 盒（ES-DE 3dboxes）是宽画幅，同基准框下比卡带显得小；单独放大基准框。
        scale(
            box3dArt?.views,
            (propsWidth * BOX3D_BASE_SCALE).toInt(),
            (propsHeight * BOX3D_BASE_SCALE).toInt(),
            settings.scaleOf(MediaCornerItem.BOX_3D),
        )
        scale(physicalArt?.views, propsWidth, propsHeight, settings.scaleOf(MediaCornerItem.CART))

        place(mediaInfoViews, MediaCornerItem.INFO, horizontal = 12, top = 8, bottom = 8)
        place(mediaLogoViews, MediaCornerItem.LOGO, horizontal = 28, top = 16, bottom = 16)
        place(box3dArt?.views, MediaCornerItem.BOX_3D, horizontal = 24, top = 24, bottom = 40)
        place(physicalArt?.views, MediaCornerItem.CART, horizontal = 24, top = 24, bottom = 40)
    }

    private fun baseCornerParams(width: Int, height: Int, gravity: Int): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(width, height).apply {
            this.gravity = gravity
            leftMargin = dp(24)
            rightMargin = dp(24)
            bottomMargin = dp(40)
        }

    /**
     * Attaches the two corner props if they are not there yet. Sized from the screen so they
     * read as objects on the same shelf as the cover, never as a second full-screen image:
     * height 20% of the screen, width capped at 18%.
     */
    private fun ensureCornerViews(container: FrameLayout) {
        if (box3dArt != null && physicalArt != null) return
        val metrics = resources.displayMetrics
        val artHeight = (metrics.heightPixels * 0.20f).toInt()
        val artWidth = (metrics.widthPixels * 0.18f).toInt()
        fun newViews(): Array<ImageView> = Array(2) {
            ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                visibility = View.VISIBLE
                alpha = 0f
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        }
        if (box3dArt == null) {
            val views = newViews()
            val params = baseCornerParams(
                (artWidth * BOX3D_BASE_SCALE).toInt(),
                (artHeight * BOX3D_BASE_SCALE).toInt(),
                Gravity.BOTTOM or Gravity.START,
            )
            views.forEach { view -> container.addView(view, params) }
            box3dArt = CornerArt(views)
        }
        if (physicalArt == null) {
            val views = newViews()
            val params = baseCornerParams(artWidth, artHeight, Gravity.BOTTOM or Gravity.END)
            views.forEach { view -> container.addView(view, params) }
            physicalArt = CornerArt(views)
        }
    }

    /** "tianma=2221 esde=484 total=2705"，日志和判卷都认这个格式。 */
    private fun clipSummary(clips: List<MediaClip>): String =
        clips.groupingBy { it.library }.eachCount()
            .entries.joinToString(" ") { "${it.key}=${it.value}" } + " total=${clips.size}"

    private fun mediaClipsCacheFile(): File = File(filesDir, MediaClipStore.SNAPSHOT_FILE_NAME)

    /**
     * Writes the snapshot through a temp file + rename: a concurrent reader (another service
     * instance reconnecting while this scan finishes) must never see a half-written list —
     * observed once on device as `media| disk_cache miss` caused by a truncated read.
     */
    private fun persistMediaClips(rootKey: String, clips: List<MediaClip>) {
        val target = mediaClipsCacheFile()
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.writeText(MediaClipStore.encode(rootKey, clips))
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    /**
     * Loads the snapshot written by [prewarmMediaClips]. Called from onServiceConnected, before the
     * scan, so the first lock after a reboot has media to show. A snapshot for another root folder,
     * or a truncated one, is discarded and the scan rebuilds it.
     */
    private fun restoreMediaClipsFromDisk(settings: MediaScreensaverSettings) {
        val file = mediaClipsCacheFile()
        if (!file.isFile) return
        val started = SystemClock.uptimeMillis()
        val clips = try {
            MediaClipStore.decode(file.readText(), settings.mediaRootKey)
        } catch (error: Throwable) {
            Diag.w(TAG, "media| disk_cache read failed", error)
            null
        }
        if (clips == null) {
            Diag.i(TAG, "media| disk_cache miss")
            return
        }
        mediaClipsCacheRoot = settings.mediaRootKey
        mediaClipsCache = clips
        mediaClipsCacheFresh = false
        Diag.i(TAG, "media| disk_cache " + clipSummary(clips) +
            " took=" + (SystemClock.uptimeMillis() - started) + "ms size=" + file.length())
    }

    /**
     * ID-007 R2 批 1: 从 `rom_index.tsv` 恢复启动索引。header 版本或 rootKey（媒体根 / ROM 根 /
     * ES-DE 应用数据目录）不匹配、文件缺失时返回 false，由调用方在后台线程重建。
     */
    private fun restoreRomIndexFromDisk(settings: MediaScreensaverSettings): Boolean {
        if (!MediaStorageAccess.hasAccess(this)) {
            romIndex = RomIndex.EMPTY
            Diag.i(TAG, "launch| index skip=no_access plans=0")
            return true
        }
        val file = RomIndexStore.file(filesDir)
        if (!file.isFile) return false
        val roots = RomIndexBuilder.resolveRoots(settings.rootDirectory, settings.tianmaRootDirectory)
        val started = SystemClock.uptimeMillis()
        val index = try {
            RomIndexStore.decode(file.readText(), roots.key)
        } catch (error: Throwable) {
            Diag.w(TAG, "launch| index cache read failed", error)
            null
        }
        if (index == null) {
            Diag.i(TAG, "launch| index cache miss")
            return false
        }
        romIndex = index
        mainHandler.post { refreshLaunchVisual() }
        Diag.i(TAG, "launch| index restored plans=" + index.size +
            " took=" + (SystemClock.uptimeMillis() - started) + "ms size=" + file.length())
        return true
    }

    /**
     * ID-007 R2 批 1: 在媒体扫描线程重建 GBA 精确映射索引并落盘。首版只解析 ES-DE
     * `gamelists/gba/gamelist.xml` 与天马 `Roms/GBA/metadata.pegasus.txt`；权限缺失给空索引。
     */
    private fun rebuildRomIndex(settings: MediaScreensaverSettings) {
        if (!MediaStorageAccess.hasAccess(this)) {
            romIndex = RomIndex.EMPTY
            Diag.i(TAG, "launch| index skip=no_access plans=0")
            return
        }
        val started = SystemClock.uptimeMillis()
        val result = try {
            RomIndexBuilder.buildAndResolve(
                settings.rootDirectory,
                settings.tianmaRootDirectory,
                hasStorageAccess = true,
            )
        } catch (error: Throwable) {
            Diag.w(TAG, "launch| index build failed", error)
            return
        }
        romIndex = result.index
        mainHandler.post { refreshLaunchVisual() }
        if (!RomIndexStore.persist(filesDir, result.roots.key, result.index)) {
            Diag.w(TAG, "launch| index write failed")
        }
        Diag.i(TAG, "launch| index " + result.index.stats.summary() +
            " took=" + (SystemClock.uptimeMillis() - started) + "ms")
    }

    private fun prewarmMediaClips(settings: MediaScreensaverSettings, force: Boolean = false) {
        val key = settings.mediaRootKey
        if (mediaClipsScanning) return
        if (!force && mediaClipsCacheRoot == key && mediaClipsCache != null && mediaClipsCacheFresh) {
            return
        }
        mediaClipsCacheRoot = key
        mediaClipsScanning = true
        mediaScanExecutor.execute { scanMediaClips(settings, key) }
    }

    /**
     * 1.7.3 (025): incremental walk. Platforms whose folder tree still matches the manifest are
     * copied from the previous snapshot, so a run with nothing changed touches no media folder and
     * no game directory. The result refreshes both the snapshot and the manifest.
     */
    private fun scanMediaClips(settings: MediaScreensaverSettings, key: String) {
        val started = SystemClock.uptimeMillis()
        val rootDir = settings.rootDirectory
        val tianma = settings.tianmaRootDirectory
        val manifestFile = MediaScanManifest.file(filesDir)
        val previous = mediaClipsCache
        val unchanged = if (previous.isNullOrEmpty()) {
            emptySet()
        } else {
            MediaScanManifest.unchanged(rootDir, tianma, MediaScanManifest.load(manifestFile))
        }
        val scanned = try {
            MediaLibrary.scanAll(rootDir, tianma, emptySet(), previous, unchanged)
        } catch (cancelled: java.util.concurrent.CancellationException) {
            Diag.i(TAG, "media| prewarm cancelled")
            mainHandler.post { mediaClipsScanning = false }
            return
        } catch (error: RuntimeException) {
            Diag.w(TAG, "media| prewarm failed", error)
            mainHandler.post { mediaClipsScanning = false }
            return
        }
        if (scanned.isNotEmpty()) {
            try {
                persistMediaClips(key, scanned)
                MediaScanManifest.save(
                    manifestFile,
                    MediaScanManifest.entriesFor(rootDir, tianma, scanned, System.currentTimeMillis()),
                )
            } catch (error: Throwable) {
                Diag.w(TAG, "media| disk_cache write failed", error)
            }
        }
        rebuildRomIndex(settings)
        mainHandler.post {
            mediaClipsScanning = false
            mediaClipsCache = scanned
            mediaClipsCacheFresh = true
            Diag.i(TAG, "media| sources prewarm " + clipSummary(scanned) +
                " took=" + (SystemClock.uptimeMillis() - started) + "ms unchanged=" + unchanged.size)
            // 扫完了而锁屏还亮着（冷启后第一次锁屏）：直接补上媒体开场，不用等下一次唤醒。
            if (scanned.isNotEmpty() && !mediaActive && lockCycleState.isLocked &&
                !unlockPending && isScreenInteractive()
            ) {
                startMediaPlayback()
            }
        }
    }

    private fun mediaLayoutParams(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )

    private fun startMediaPlayback() {
        Diag.i(TAG, "media| start active=" + mediaActive + " locked=" + lockCycleState.isLocked +
            " pending=" + unlockPending + " interactive=" + isScreenInteractive())
        if (mediaActive) return
        if (!lockCycleState.isLocked || unlockPending || !isScreenInteractive()) return
        val settings = MediaScreensaverSettingsStore.load(this)
        if (!settings.enabled || !MediaStorageAccess.hasAccess(this)) {
            Diag.i(TAG, "media| start blocked enabled=" + settings.enabled +
                " access=" + MediaStorageAccess.hasAccess(this))
            return
        }
        if (!ensureMediaViews()) return
        if (mediaFadeToOffPending) {
            // A previous auto-off ramp left the black film up; clear it so the carousel does
            // not start on a black panel.
            mediaFadeToOffPending = false
            mediaDimAnimator?.cancel()
            mediaDimAnimator = null
            lockScrimView?.animate()?.cancel()
            lockScrimView?.alpha = 0f
            setWakeWindowsBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        }
        mediaDimmed = false
        if (mediaClips.isEmpty()) {
            // Both libraries merged (ES-DE + 天马G): the pre-laid seam for 1.6 multi-source.
            val cached = mediaClipsCache
            if (cached != null && mediaClipsCacheRoot == settings.mediaRootKey) {
                mediaClips = cached
                // 1.8.8 (058): no cursor reset here — a warm cache must continue where the last
                // lock stopped. A different cache (new scan / filter) changes the source identity
                // and nextRotationClip() rebuilds the order on its own.
                Diag.i(TAG, "media| sources cache " + clipSummary(mediaClips))
            } else {
                // 不在这里扫：2705 个目录 4.4 s，全花在唤醒前的黑屏里。锁屏照常出来，后台扫完再开场。
                prewarmMediaClips(settings)
                Diag.i(TAG, "media| cold_scan_skipped")
                return
            }
        }
        if (mediaClips.isEmpty()) return

        mediaActive = true
        mediaPresentationStarted = false
        mediaAutoOffScheduled = false
        mediaContainer?.apply {
            animate().cancel()
            // 1.5b: INVISIBLE, not GONE - see ensureMediaViews().
            visibility = View.INVISIBLE
            alpha = 0f
        }
        showNextMediaClip(settings)
        mainHandler.removeCallbacks(mediaRotationWatchdog)
        mainHandler.postDelayed(mediaRotationWatchdog, MEDIA_ROTATION_WATCHDOG_MS)
    }

    private fun showNextMediaClip(settings: MediaScreensaverSettings) {
        if (!mediaActive) return
        val rotation = mediaRotation(settings)
        if (rotation.isEmpty()) return
        cancelAdvance()
        // Keep the last frame of the outgoing video on screen while the next cover decodes;
        // clearing it here left a black hole between two clips.
        pauseMediaVideo()
        startFrameTrace("clip", 2_600L)
        val clip = nextRotationClip(rotation) ?: return
        currentClip = clip
        val generation = ++mediaDecodeGeneration
        mediaDecoder.execute {
            val bitmap = try {
                decodeSampledBitmap(clip.cover.absolutePath)
            } catch (error: Throwable) {
                null
            }
            val logo = clip.logo?.let { file ->
                try {
                    decodeSampledBitmap(file.absolutePath, maxDimension = dp(240))?.let { decoded ->
                        MediaArtwork.withDropShadow(decoded, dp(6), dp(3), 0x99)
                    }
                } catch (error: Throwable) {
                    null
                }
            }
            // Corner props are decoded at the same time as the cover so they can cross fade
            // on the same timeline. A missing render just yields null, which hides the corner.
            val boxArtBitmap = clip.box3d?.let { file ->
                try {
                    decodeSampledBitmap(file.absolutePath, maxDimension = dp(360))
                } catch (error: Throwable) {
                    null
                }
            }
            val physicalBitmap = clip.physical?.let { file ->
                try {
                    decodeSampledBitmap(file.absolutePath, maxDimension = dp(360))
                } catch (error: Throwable) {
                    null
                }
            }
            mainHandler.post {
                if (!mediaActive || generation != mediaDecodeGeneration) {
                    return@post
                }
                if (bitmap == null) {
                    // A corrupt or unsupported cover must not hide the home icon.
                    scheduleAdvance(500L)
                    return@post
                }
                showMediaCover(settings, clip, bitmap, logo, boxArtBitmap, physicalBitmap)
            }
        }
    }

    /**
     * 1.5.19: the carousel plays either stills or footage. In VIDEOS mode only clips that ship a
     * usable file take part; if the library has no footage at all, fall back to every clip rather
     * than leaving the screen empty.
     */
    private fun mediaRotation(settings: MediaScreensaverSettings): List<MediaClip> {
        val byPlatform = platformFiltered(settings.platformFilter)
        if (settings.playbackMode != MediaPlaybackMode.VIDEOS) return bucketRotation(byPlatform)
        val source = byPlatform
        // 1.8.8 (058): footage used to be played in plain scan order, which is why the same few
        // videos kept coming back. It now goes through the same aspect-ratio runs as stills.
        footageClips?.let { cached -> if (footageClipsSource === source) return bucketRotation(cached) }
        val filtered = source.filter { it.video?.isFile == true }
        if (filtered.isEmpty()) return bucketRotation(source)
        footageClips = filtered
        footageClipsSource = source
        return bucketRotation(filtered)
    }

    /**
     * 1.7.3 (027): stills play one aspect ratio at a time.
     *
     * The library mixes 4:3 console captures, 16:9 arcade art and the occasional square box cover;
     * playing it in scan order made every second step re-letterbox the screen. [MediaBuckets]
     * clusters the clips and hands back a run order, cached until the source list changes.
     */
    private fun bucketRotation(source: List<MediaClip>, fresh: Boolean = false): List<MediaClip> {
        if (source.isEmpty()) return source
        if (!fresh) bucketClips?.let { cached -> if (bucketClipsSource === source) return cached }
        val ordered = MediaBuckets.order(source)
        bucketClips = ordered
        bucketClipsSource = source
        Diag.i(
            TAG,
            "media| bucket order clips=" + ordered.size +
                " ratios=" + MediaBuckets.bucketsSummary(ordered) +
                if (fresh) " shuffled=1" else "",
        )
        return ordered
    }

    /**
     * 1.8.8 (058): the next clip of the session-long rotation.
     *
     * The order is rebuilt only when the source list changes identity (new scan, different
     * platform filter, switched playback mode); otherwise the cursor just keeps walking, so a
     * 2 700-clip library lasts many locks instead of replaying the first bucket each time. When a
     * lap finishes the same source is re-bucketed, which reshuffles the runs, so the next lap is
     * not a carbon copy of the previous one.
     */
    private fun nextRotationClip(base: List<MediaClip>): MediaClip? {
        // showNextMediaClip already passes the ordered rotation, so the first lock only records the
        // identity; an unchanged source keeps walking instead of re-bucketing every lock.
        if (rotationOrderSource !== base) {
            rotationOrderSource = base
            rotationOrder = base
            rotationCursor = 0
        }
        var order = rotationOrder ?: base
        if (order.isEmpty()) return null
        if (rotationCursor >= order.size) {
            order = bucketRotation(base, fresh = true)
            rotationOrder = order
            rotationCursor = 0
            Diag.i(TAG, "media| rotation wrap clips=" + order.size)
        }
        val clip = order[rotationCursor]
        rotationCursor += 1
        mediaClipIndex = rotationCursor
        return clip
    }

    /**
     * 1.6 平台过滤 applies to the already scanned library rather than to the scan itself: the
     * snapshot on disk stays complete, so toggling a platform costs a list filter instead of
     * another 5 s pass over 2705 folders. An empty selection means every platform; a selection
     * that matches nothing is honoured as "nothing to show" (1.8.6, 079 / Q1=B) — the lock screen
     * keeps its own UI instead of rotating, so the user never gets a black frame.
     */
    private fun platformFiltered(filter: Set<String>): List<MediaClip> {
        val source = mediaClips
        if (filter.isEmpty()) return source
        if (platformClipsSource === source && platformClipsFilter == filter) {
            return platformClips ?: source
        }
        val filtered = source.filter { MediaLibrary.matchesFilter(it, filter) }
        // 1.8.6 (079, Q1=B): an empty result is a real answer, not a reason to fall back. The
        // carousel simply does not open; the lock screen keeps its clock, hint and dots, so the
        // user sees the normal lock screen instead of a black frame.
        platformClips = filtered
        platformClipsSource = source
        platformClipsFilter = filter
        Diag.i(TAG, "media| platform_filter " + filter + " clips=" + filtered.size)
        return filtered
    }

    private fun showMediaCover(
        settings: MediaScreensaverSettings,
        clip: MediaClip,
        bitmap: Bitmap,
        logo: Bitmap?,
        boxArtBitmap: Bitmap?,
        physicalBitmap: Bitmap?,
    ) {
        Diag.i(TAG, "media| clip bucket=" + MediaBuckets.label(clip) + " " + clip.title)
        val fadeMs = settings.coverFadeMs.coerceAtLeast(1)
        // The whole layer is revealed by fading the container in, so the very first clip must
        // already sit inside it at full alpha. Fading the cover in as well would double the
        // duration and leave a visible dark gap where the home icon used to be.
        val firstClip = !mediaPresentationStarted
        // One decision, made once per clip: with the images-only switch on (or with no video in
        // the clip) this is a still, otherwise it is footage. There is no "still, then video"
        // flavour any more — the poster is never shown for a video clip.
        val video = clip.video?.takeIf {
            settings.playbackMode == MediaPlaybackMode.VIDEOS && it.isFile
        }

        fun present(showCover: Boolean) {
            // ID-007 R2: presentedClip 只在真正呈现时赋值，避免把解码中/失败的条目当成当前帧。
            presentedClip = clip
            beginMediaPresentation(settings, fadeMs)
            refreshLaunchVisual()
            showMediaBackdrop(bitmap, settings.blurBackground, firstClip, fadeMs)
            if (showCover) showMediaCoverBitmap(bitmap, firstClip, fadeMs)
            showMediaInfo(settings, clip, fadeMs)
            showMediaLogo(settings.showLogo, logo, fadeMs)
            // Corner props fade on the cover's timeline so the whole frame changes as one image.
            // 1.5.11: they are switchable; switching them off only parks both layers at alpha 0.
            // 1.6.1: on/off follows the assignment, wherever that corner happens to be now.
            if (settings.showBoxArt) {
                box3dArt?.show(boxArtBitmap, firstClip, fadeMs)
            } else {
                box3dArt?.reset()
            }
            if (settings.showCartArt) {
                physicalArt?.show(physicalBitmap, firstClip, fadeMs)
            } else {
                physicalArt?.reset()
            }
            if (firstClip || (boxArtBitmap == null && physicalBitmap == null)) {
                Diag.i(
                    TAG,
                    "media| corners box=" + (boxArtBitmap != null) +
                        " phys=" + (physicalBitmap != null) +
                        " views=" + (box3dArt != null) + "/" + (physicalArt != null) +
                        " seats=" + settings.corners().entries.joinToString(",") { (corner, item) ->
                            corner.name + "=" + item.name
                        } +
                        " clip=" + clip.title,
                )
            }
        }

        // Scanlines are parked: the slideshow only shows stills, so the effect added nothing
        // but a visible texture. The view stays attached and hidden so it can be revived.
        if (video != null) {
            // Footage: keep the layer attached but invisible so the TextureView has a surface,
            // decode the first frame while the still lock screen is what the panel shows, then
            // reveal the layer with the picture already inside it. Nothing else is presented for
            // this clip, so no poster can flash by on the way in (user report 2026-11-15).
            // 1.5b: only the FIRST clip of a presentation parks the layer at alpha 0. Doing it
            // for every clip hid the whole composition for as long as the next player prepared
            // and nothing brought it back until the 2 s watchdog healed it — the "few black frames
            // between two videos". From the second clip on the layer stays visible and keeps the
            // outgoing frame, so the new first frame replaces it in one cut, as 1.4.3 did.
            val mediaLayer = mediaContainer
            if (!mediaPresentationStarted) {
                mediaLayer?.apply {
                    animate().cancel()
                    alpha = 0f
                    visibility = View.VISIBLE
                }
            } else if (mediaLayer != null &&
                (mediaLayer.visibility != View.VISIBLE || mediaLayer.alpha < 1f)
            ) {
                mediaLayer.animate().cancel()
                mediaLayer.visibility = View.VISIBLE
                mediaLayer.alpha = 1f
            }
            pendingClipPresentation = { present(showCover = false) }
            if (playMediaVideo(video, settings)) return
            pendingClipPresentation = null
        }

        present(showCover = true)
        // The video layer sits above the covers, so a still clip has to take it away: otherwise
        // the frozen last frame of the outgoing video stays on top of the cover that is fading in
        // and the carousel looks stuck (a still after a video never showed up). Fading it out on
        // the cover's own timeline also keeps video → still from cutting.
        if (video != null || (mediaVideoView?.alpha ?: 0f) > 0f) {
            fadeOutMediaVideo(fadeMs.toLong())
        }
        if (video != null) {
            // The clip has a video the player could not open: fall back to its still, but cross
            // fade the outgoing footage instead of cutting to black.
            scheduleAdvance(settings.coverSeconds * 1000L)
        }
    }

    private fun showMediaCoverBitmap(
        bitmap: Bitmap,
        firstClip: Boolean,
        fadeMs: Int,
    ) {
        val views = mediaCoverViews ?: return
        if (firstClip) {
            views.forEach { view ->
                view.animate().cancel()
                view.alpha = 0f
            }
            val current = views[activeCoverIndex]
            current.setImageBitmap(bitmap)
            current.alpha = 1f
            return
        }
        val nextIndex = 1 - activeCoverIndex
        val next = views[nextIndex]
        val current = views[activeCoverIndex]
        // Fill the hidden layer before fading it in: making it visible first would flash the
        // previous cover for one frame.
        next.animate().cancel()
        next.setImageBitmap(bitmap)
        next.alpha = 0f
        next.animate().alpha(1f).setDuration(fadeMs.toLong()).start()
        current.animate().cancel()
        current.animate().alpha(0f).setDuration(fadeMs.toLong()).start()
        activeCoverIndex = nextIndex
    }

    private fun beginMediaPresentation(settings: MediaScreensaverSettings, fadeMs: Int) {
        Diag.i(TAG, "media| begin started=" + mediaPresentationStarted +
            " container=" + mediaContainer?.visibility + "/" + mediaContainer?.alpha +
            " video=" + (mediaVideoView?.let { "" + it.width + "x" + it.height }))
        if (mediaPresentationStarted) return
        mediaPresentationStarted = true
        startFrameTrace("media", 1_800L)
        startFlashGuard("media", 2_400L)
        // Cross fade the home icon out while the media layer fades in. Cutting the icon to 0
        // first leaves one or two nearly black frames before the cover reaches the screen,
        // which reads as a blink on the real device.
        val durationMs = fadeMs.toLong()
        lockHomeIconView?.apply {
            animate().cancel()
            animate().alpha(0f).setDuration(durationMs).start()
        }
        mediaContainer?.apply {
            animate().cancel()
            visibility = View.VISIBLE
            alpha = 0f
            animate().alpha(1f).setDuration(durationMs).start()
        }
        setMediaDetailScrim(true)
        settleRevealForMedia()
        // The wallpaper stays underneath until the media layer is opaque. Cutting it to 0 here
        // left the near-black root background as the only composited layer for the first frames
        // of the fade, which reads as "a few black frames" in the middle of the wake (1.5b).
        // 1.5b: fading it out on the container's own timeline turns the wake into one cross fade
        // (no lit-panel-to-dark step at the end, no dark rim parked under the artwork).
        crossFadeWallpaperOut(durationMs)
        val centerFade = fadeMs.toLong()
        lockHintView?.apply {
            animate().cancel()
            animate().alpha(0f).setDuration(centerFade).start()
        }
        lockSwipeHintView?.apply {
            animate().cancel()
            animate().alpha(0f).setDuration(centerFade).start()
        }
        progressView?.apply {
            animate().cancel()
            animate().alpha(0f).setDuration(centerFade).start()
        }
        // The clock and battery at the top would collide with the artwork labels, so the media
        // layer owns the top edge while the carousel runs.
        lockStatusBarView?.apply {
            animate().cancel()
            animate().alpha(0f).setDuration(centerFade).start()
        }
        cancelAutoScreenOff()
        scheduleMediaAutoOff(settings)
    }

    /**
     * (Re)arms the dim and sleep timers. Re-arming after an interaction keeps the countdown
     * honest: a key press buys a full cycle of bright screen again.
     */
    private fun scheduleMediaAutoOff(settings: MediaScreensaverSettings) {
        mainHandler.removeCallbacks(mediaSleepTick)
        mainHandler.removeCallbacks(dimMediaScreensaver)
        mainHandler.removeCallbacks(autoOffMediaScreensaver)
        mediaAutoOffScheduled = false
        mediaDimApplied = false
        if (settings.keepScreenOn) {
            mediaSleepAnchorAt = 0L
            return
        }
        mediaAutoOffScheduled = true
        mediaSleepAnchorAt = SystemClock.uptimeMillis()
        Diag.i(TAG, "media| sleep_armed total=" + settings.autoOffSeconds + "s")
        mainHandler.postDelayed(mediaSleepTick, MEDIA_SLEEP_TICK_MS)
    }

    private fun showMediaInfo(
        settings: MediaScreensaverSettings,
        clip: MediaClip,
        fadeMs: Int,
    ) {
        val views = mediaInfoViews ?: return
        infoClip = clip
        if (!settings.showGameInfo) {
            views.forEach { view ->
                view.animate().cancel()
                view.animate().alpha(0f).setDuration(fadeMs.toLong()).start()
            }
            return
        }
        val nextIndex = 1 - activeInfoIndex
        val next = views[nextIndex]
        val current = views[activeInfoIndex]
        next.animate().cancel()
        next.text = buildMediaInfoText(settings, clip)
        next.alpha = 0f
        next.animate().alpha(1f).setDuration(fadeMs.toLong()).start()
        current.animate().cancel()
        current.animate().alpha(0f).setDuration(fadeMs.toLong()).start()
        activeInfoIndex = nextIndex
    }

    /**
     * Platform label on top, game name underneath. The label is the larger of the two lines so
     * it reads as a caption for the screen; a bigger game name above a smaller label made the
     * two lines look like one wrapped title.
     */
    private fun buildMediaInfoText(
        settings: MediaScreensaverSettings,
        clip: MediaClip,
    ): CharSequence {
        // 1.6: 平台名与游戏名都优先用中文（天马G metadata.pegasus.txt 与内置映射）；
        // 没收录的平台名此前是原样大写，这里保持同样观感。
        val builder = SpannableStringBuilder(MediaLibrary.platformLabel(this, clip.system).uppercase(Locale.US))
        val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        // A real condensed-bold face instead of a synthetic bold on the regular one: the fake
        // weight smeared the thin strokes and made the line look grey at 1.5x. The Typeface
        // constructor needs API 28; older devices keep the string family plus a fake bold.
        val platformEnd = builder.length
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setSpan(
                TypefaceSpan(Typeface.create("sans-serif-condensed", Typeface.BOLD)),
                0,
                platformEnd,
                flags,
            )
        } else {
            builder.setSpan(TypefaceSpan("sans-serif-condensed"), 0, platformEnd, flags)
            builder.setSpan(StyleSpan(Typeface.BOLD), 0, platformEnd, flags)
        }
        builder.setSpan(RelativeSizeSpan(1.5f), 0, builder.length, flags)
        builder.setSpan(ForegroundColorSpan(Color.WHITE), 0, builder.length, flags)
        builder.append("\n")
        builder.append(clip.displayTitle.ifEmpty { clip.title }.uppercase(Locale.US))
        // 1.8.9 (083): the heart is the last glyph of the last line, so the tap hit test only has
        // to look at the final character. Hollow means "not favourited yet"; both glyphs keep the
        // same advance width, so toggling never shifts the name.
        if (settings.favoriteEnabled) {
            builder.append("  ")
            val heartStart = builder.length
            builder.append(if (MediaFavorites.isFavorite(this, clip)) "\u2665" else "\u2661")
            builder.setSpan(
                ForegroundColorSpan(FAVORITE_HEART_COLOR),
                heartStart,
                builder.length,
                flags,
            )
            builder.setSpan(RelativeSizeSpan(1.15f), heartStart, builder.length, flags)
        }
        return builder
    }

    private fun showMediaLogo(show: Boolean, logo: Bitmap?, fadeMs: Int) {
        val views = mediaLogoViews ?: return
        val durationMs = fadeMs.toLong()
        if (!show || logo == null) {
            views.forEach { view ->
                view.animate().cancel()
                view.animate().alpha(0f).setDuration(durationMs).start()
            }
            return
        }
        val nextIndex = 1 - activeLogoIndex
        val next = views[nextIndex]
        val current = views[activeLogoIndex]
        next.animate().cancel()
        next.setArtwork(logo)
        next.alpha = 0f
        next.animate().alpha(1f).setDuration(durationMs).start()
        current.animate().cancel()
        current.animate().alpha(0f).setDuration(durationMs).start()
        activeLogoIndex = nextIndex
    }

    /**
     * Swaps the blurred backdrop through two fixed layers. Both layers exist before the first
     * cover is shown and only their alpha moves, so a swap never relayouts or repaints the
     * layer at full opacity in one frame.
     */
    private fun showMediaBackdrop(
        bitmap: Bitmap,
        blur: Boolean,
        firstClip: Boolean,
        fadeMs: Int,
    ) {
        val views = mediaBackdropViews ?: return
        val durationMs = fadeMs.toLong()
        if (!blur) {
            views.forEach { view ->
                view.animate().cancel()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    view.setRenderEffect(null)
                }
                view.animate().alpha(0f).setDuration(durationMs).start()
            }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            blur != backdropBlurInstalled
        ) {
            // Install the blur once per layer. Rebuilding the effect on every cover change
            // recreated the render node and contributed to the flash on each swap.
            views.forEach { view ->
                view.setRenderEffect(
                    if (blur) {
                        RenderEffect.createBlurEffect(60f, 60f, Shader.TileMode.CLAMP)
                    } else {
                        null
                    },
                )
            }
            backdropBlurInstalled = blur
        }
        if (firstClip) {
            val view = views[activeBackdropIndex]
            view.animate().cancel()
            view.setImageBitmap(bitmap)
            view.alpha = 0f
            view.animate().alpha(MEDIA_BACKDROP_ALPHA).setDuration(MEDIA_BACKDROP_FADE_MS).start()
            views[1 - activeBackdropIndex].alpha = 0f
            return
        }
        val nextIndex = 1 - activeBackdropIndex
        val next = views[nextIndex]
        val current = views[activeBackdropIndex]
        next.animate().cancel()
        next.setImageBitmap(bitmap)
        next.alpha = 0f
        next.animate().alpha(MEDIA_BACKDROP_ALPHA).setDuration(durationMs).start()
        current.animate().cancel()
        current.animate().alpha(0f).setDuration(durationMs).start()
        activeBackdropIndex = nextIndex
    }

    private fun decodeSampledBitmap(path: String, maxDimension: Int = 1280): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        // Sample on the longest edge: media art is rarely square, and requiring both edges to
        // exceed the limit (the old rule) over decoded wide marquees and 3D boxes.
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (longest / (sample * 2) >= maxDimension) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return runCatching { BitmapFactory.decodeFile(path, options) }.getOrNull()
    }

    private fun noteMediaKeyPress() {
        // The centre of the screen is empty while the carousel runs, so the dots are shown on
        // demand instead of following every press. The rotation pauses at the same time so a
        // cover change cannot land in the middle of a triple press.
        brightenMediaForInteraction()
        val dots = progressView ?: return
        mediaDotsShown = true
        mediaDotsCount = pressCounter.count
        renderMediaDots(mediaDotsCount)
        dots.animate().cancel()
        dots.animate().alpha(1f).setDuration(MEDIA_DOTS_FADE_MS).start()
        mainHandler.removeCallbacks(resumeMediaRotation)
        mainHandler.removeCallbacks(mediaDotsStep)
        cancelAdvance()
        mainHandler.postDelayed(mediaDotsStep, MEDIA_KEY_IDLE_MS)
    }

    /**
     * 1.5.11: wallpaper presses animate the dots on the same schedule the carousel uses. The row
     * already lit up one dot per press, but the idle window then blanked it in one step, which
     * read as the stepping feedback being broken outside the carousel.
     */
    private fun noteWallpaperKeyPress() {
        val dots = progressView ?: return
        pressDotsShown = true
        pressDotsCount = pressCounter.count
        renderMediaDots(pressDotsCount)
        dots.animate().cancel()
        dots.animate().alpha(1f).setDuration(MEDIA_DOTS_FADE_MS).start()
        mainHandler.removeCallbacks(pressDotsStep)
        mainHandler.postDelayed(pressDotsStep, MEDIA_KEY_IDLE_MS)
    }

    /**
     * A dimmed panel has to come back as soon as a key is pressed. The dots are the only feedback
     * a press gets, and drawing them on a 6% panel is the same as not showing them at all.
     */
    private fun brightenMediaForInteraction() {
        if (!mediaActive) return
        val scrim = lockScrimView ?: return
        val dimmed = mediaDimmed || mediaFadeToOffPending || scrim.alpha > 0.01f
        if (dimmed) {
            mediaDimmed = false
            mediaFadeToOffPending = false
            mediaDimAnimator?.cancel()
            mediaDimAnimator = null
            scrim.animate().cancel()
            scrim.animate().alpha(0f).setDuration(MEDIA_BRIGHTEN_MS).start()
        }
        // Every press buys a full cycle again, dimmed or not: the countdown belongs to the
        // user's last interaction, not to when the carousel started.
        scheduleMediaAutoOff(MediaScreensaverSettingsStore.load(this))
    }

    private fun fadeMediaDotsOut() {
        val dots = progressView ?: return
        dots.animate().cancel()
        dots.animate().alpha(0f).setDuration(MEDIA_DOTS_FADE_MS).start()
    }

    private fun settleRevealForMedia() {
        // The reveal timeline rewrites the alpha of the hint, swipe hint and dots on every
        // frame. With a start delay of 0 the carousel begins inside that window, so the
        // timeline has to be stopped before the centre can fade out; otherwise the two
        // animations overwrite each other and the text flickers.
        lockRevealInProgress = false
        mainHandler.removeCallbacks(finishLockReveal)
        revealTimelineAnimator?.cancel()
        revealTimelineAnimator = null
        lockContentView?.alpha = 1f
        lockDetailView?.alpha = 1f
        lockStatusBarView?.alpha = 1f
        setBackgroundLayerAlpha(1f)
    }

    private fun setMediaDetailScrim(enabled: Boolean) {
        if (!enabled) {
            lockDetailView?.background = null
            return
        }
        lockDetailView?.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x99000000.toInt(), 0x00000000, 0x00000000, 0x99000000.toInt()),
        )
    }

    private fun fadeOutMediaForUnlock() {
        // 启动过渡垫期间保持锁屏原画面不透明；媒体清理交给 finishUnlock -> hideLockOverlay。
        if (launchHoldPending) return
        if (!mediaActive && !mediaPresentationStarted) return
        mediaActive = false
        if (mediaFadeToOffPending) {
            mediaFadeToOffPending = false
            mediaDimAnimator?.cancel()
            mediaDimAnimator = null
            setWakeWindowsBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        }
        // The dim film belongs to the carousel; leaving it up would keep the static lock
        // screen dark after an unlock.
        lockScrimView?.animate()?.cancel()
        lockScrimView?.alpha = 0f
        mediaDimmed = false
        mediaDecodeGeneration++
        cancelAdvance()
        stopMediaVideo()
        mainHandler.removeCallbacks(mediaSleepTick)
        mainHandler.removeCallbacks(dimMediaScreensaver)
        mainHandler.removeCallbacks(autoOffMediaScreensaver)
        mediaAutoOffScheduled = false
        val container = mediaContainer
        if (container == null || container.visibility != View.VISIBLE) {
            stopMediaScreensaver(restoreContent = false)
            return
        }
        container.animate().cancel()
        container.animate()
            .alpha(0f)
            .setDuration(UNLOCK_MEDIA_FADE_MS)
            .withEndAction {
                stopMediaScreensaver(restoreContent = false, restoreIcon = false)
            }
            .start()
        // The reverse of the same cross fade: the wallpaper comes back on the container's
        // timeline, so an unlock never shows a frame of bare root background in between. Any
        // pending hard hide has to be dropped first or it fires in the middle of the fade back in.
        mainHandler.removeCallbacks(hideWallpaperUnderMedia)
        lockBackgroundImageView?.apply {
            animate().cancel()
            animate().alpha(1f).setDuration(UNLOCK_MEDIA_FADE_MS).start()
        }
    }

    /** Forgets the matrix that was last applied, so the next [applyVideoScale] recomputes. */
    private fun resetVideoScaleCache() {
        videoScaleWidth = -1
        videoScaleHeight = -1
        videoScaleSourceWidth = -1
        videoScaleSourceHeight = -1
        videoScaleFit = false
    }

    /**
     * Plays [file] in the video layer and returns whether the clip is now driving the carousel.
     *
     * The cover of the same clip stays underneath until the first video frame is rendered: the
     * other order left a black flash where the artwork had just been. A clip without a usable
     * video (or a codec the device cannot decode) returns false and the caller keeps the still
     * cover plus the normal timer, so one bad file never stalls the rotation.
     */
    /**
     * Letterboxes the footage when the user keeps the original aspect ratio: a 4:3 GB game
     * stretched across this 3:2 panel reads as squashed (user report 2026-11-15). The matrix acts
     * on the drawn buffer, so no relayout (and no extra surface) is involved.
     */
    private fun applyVideoScale(view: android.view.TextureView) {
        val player = mediaPlayer ?: return
        val video = player.videoSize
        val width = view.width
        val height = view.height
        if (video.width <= 0 || video.height <= 0 || width <= 0 || height <= 0) return
        val fit = MediaScreensaverSettingsStore.load(this).fitVideo
        // 1.7.2b (ID-056): identical inputs produce an identical matrix, so a repeat call is a
        // no-op. Rotation used to queue several recomputes; without this the last one could win
        // with the pre-rotation view size and squash the footage.
        if (width == videoScaleWidth && height == videoScaleHeight &&
            video.width == videoScaleSourceWidth && video.height == videoScaleSourceHeight &&
            fit == videoScaleFit
        ) {
            return
        }
        videoScaleWidth = width
        videoScaleHeight = height
        videoScaleSourceWidth = video.width
        videoScaleSourceHeight = video.height
        videoScaleFit = fit
        if (!fit) {
            view.setTransform(null)
            Diag.i(TAG, "media| scale " + width + "x" + height + " video " + video.width + "x" +
                video.height + " fit=false identity")
            return
        }
        val scale = minOf(width.toFloat() / video.width, height.toFloat() / video.height)
        val matrix = android.graphics.Matrix()
        matrix.setScale(
            scale * video.width / width,
            scale * video.height / height,
            width / 2f,
            height / 2f,
        )
        view.setTransform(matrix)
        Diag.i(TAG, "media| scale " + width + "x" + height + " video " + video.width + "x" +
            video.height + " fit=true")
    }

    private fun playMediaVideo(file: java.io.File, settings: MediaScreensaverSettings): Boolean {
        val view = mediaVideoView ?: return false
        if (!file.isFile) return false
        // A release deferred by an interrupted screen-off must not kill the player we reuse here.
        mainHandler.removeCallbacks(releaseMediaVideoLater)
        deferMediaVideoRelease = false
        val player = mediaPlayer ?: run {
            val created = androidx.media3.exoplayer.ExoPlayer.Builder(this).build()
            mediaPlayer = created
            created.repeatMode = androidx.media3.common.Player.REPEAT_MODE_OFF
            created.addListener(object : androidx.media3.common.Player.Listener {
                override fun onRenderedFirstFrame() {
                    mainHandler.removeCallbacks(mediaVideoFirstFrameWatchdog)
                    Diag.i(TAG, "media| first_frame " + view.width + "x" + view.height +
                        " alpha=" + view.alpha + " avail=" + view.isAvailable +
                        " container=" + mediaContainer?.visibility + "/" + mediaContainer?.alpha)
                    if (mediaPlayer !== created) return
                    // A frame reported by a player whose surface is already gone is not on screen:
                    // fading the poster out for it turned the whole panel black while the audio
                    // kept playing (user report 2026-11-15). Keep the poster and move on.
                    if (!view.isAvailable || view.visibility != View.VISIBLE) {
                        Diag.w(TAG, "media| first_frame stale avail=" + view.isAvailable +
                            " vis=" + view.visibility + " skip")
                        pendingClipPresentation = null
                        mediaVideoPlaying = false
                        view.alpha = 0f
                        mediaPlayer?.pause()
                        scheduleAdvance(0L)
                        return
                    }
                    mediaVideoPlaying = true
                    view.animate().cancel()
                    applyVideoScale(view)
                    if (pendingClipPresentation != null) {
                        // First clip after a wake: the footage sits in a layer that is still at
                        // alpha 0 behind the lock screen. Reveal it with the picture already on
                        // screen, so nothing appears between the wallpaper and the video.
                        // Later clips reuse this one TextureView: a frozen video frame has nothing
                        // to cross fade against, so that cut is kept (the 1.4.3 look), while a clip
                        // that follows a still fades in over the poster instead of jumping in.
                        if (!mediaPresentationStarted || view.alpha >= 1f) {
                            view.alpha = 1f
                        } else {
                            view.animate().alpha(1f).setDuration(MEDIA_VIDEO_FADE_MS).start()
                        }
                        mediaCoverViews?.forEach { cover ->
                            cover.animate().cancel()
                            cover.animate().alpha(0f).setDuration(MEDIA_VIDEO_FADE_MS).start()
                        }
                        presentPendingClip()
                        return
                    }
                    view.animate().alpha(1f).setDuration(MEDIA_VIDEO_FADE_MS).start()
                    // The posters step aside so the footage is dimmed and blurred like a cover.
                    mediaCoverViews?.forEach { cover ->
                        cover.animate().cancel()
                        cover.animate().alpha(0f).setDuration(MEDIA_VIDEO_FADE_MS).start()
                    }
                }

                override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                    if (mediaPlayer !== created) return
                    // 1.7.2b (ID-056): a clip whose size arrives after the first frame (or a new
                    // clip reusing this player) needs the matrix recomputed, not left at the old one.
                    Diag.i(TAG, "media| video size " + videoSize.width + "x" + videoSize.height)
                    mainHandler.post { applyVideoScale(view) }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (mediaPlayer !== created) return
                    if (playbackState == androidx.media3.common.Player.STATE_ENDED) {
                        mediaVideoPlaying = false
                        Diag.i(TAG, "media| video end")
                        // The clip is the unit now: the next one starts the moment this ends.
                        scheduleAdvance(0L)
                    }
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    Diag.e(TAG, "media| video error " + error.errorCodeName + " " + error.message)
                    if (mediaPlayer !== created) return
                    mediaVideoPlaying = false
                    view.animate().cancel()
                    view.alpha = 0f
                    // Keep the still cover and let the normal timer move on.
                    scheduleAdvance(
                        MediaScreensaverSettingsStore.load(this@UnlockAccessibilityService).coverSeconds * 1000L,
                    )
                }
            })
            created
        }
        val volumePercent = settings.volumePercent.coerceIn(0, 100)
        mediaVolumeAnimator?.cancel()
        mediaVolumeAnimator = null
        // 1.7.1 (010): 视频音量 outside the quiet window, 0 inside it — the picture keeps rolling.
        val volume = mediaVolumeRatio(settings)
        player.volume = volume
        scheduleQuietHoursRecheck()
        // Bind on every clip, not just when the player is built: the SurfaceTexture is recreated by
        // the wake, and a player still holding the dead one plays audio into a black panel.
        if (view.isAvailable) {
            player.setVideoTextureView(view)
            mediaVideoSurfaceDirty = false
        }
        mediaVideoPlaying = true
        try {
            player.setMediaItem(androidx.media3.common.MediaItem.fromUri(android.net.Uri.fromFile(file)))
            player.prepare()
            player.play()
        } catch (error: Throwable) {
            Diag.w(TAG, "media| video open failed " + file.name, error)
            mediaVideoPlaying = false
            return false
        }
        mainHandler.removeCallbacks(mediaVideoFirstFrameWatchdog)
        mainHandler.postDelayed(mediaVideoFirstFrameWatchdog, MEDIA_VIDEO_FIRST_FRAME_TIMEOUT_MS)
        Diag.i(TAG, "media| video " + file.name + " vol=" + volumePercent + "%" +
            " quiet=" + flashNum(volume))
        return true
    }

    /**
     * Ramps the clip's audio to silence instead of cutting it. Runs on the screen-off path, so the
     * fade is already in flight while the panel is still going dark; the codec is released a moment
     * later, well after the volume has reached zero.
     */
    private fun fadeOutMediaAudio(durationMs: Long = MEDIA_VIDEO_FADE_OUT_MS) {
        val player = mediaPlayer ?: return
        val from = player.volume
        if (from <= 0.01f) return
        // stopMediaScreensaver() tears the video down twice (container + player); only one fade.
        if (mediaVolumeAnimator?.isRunning == true) return
        mediaVolumeAnimator?.cancel()
        val animator = ValueAnimator.ofFloat(from, 0f)
        animator.duration = durationMs.coerceAtLeast(1L)
        // The default AccelerateDecelerate spends the first third of the ramp almost flat, which
        // is exactly what "the volume only starts dropping after a while" sounds like. Decelerate
        // drops hard on the first frame and eases into silence.
        animator.interpolator = DecelerateInterpolator(1.8f)
        animator.addUpdateListener { value ->
            player.volume = (value.animatedValue as Float).coerceIn(0f, 1f)
        }
        mediaVolumeAnimator = animator
        animator.start()
        Diag.i(TAG, "media| video audio_fade " + durationMs + "ms from=" + from)
        mainHandler.postDelayed({
            Diag.i(TAG, "media| video audio_probe100 vol=" +
                flashNum(mediaPlayer?.volume ?: -1f))
        }, 100L)
    }

    /**
     * 1.7.1 (010): the clip's playback volume. [MediaScreensaverSettings.volumePercent] applies
     * outside the quiet window; inside it the footage is muted while the picture keeps rolling.
     * A wired / USB / Bluetooth headset exempts the window (checklist 1.7.1 Q5-B) — the panel is
     * then not the only listener, so the user's own percentage still applies.
     */
    private fun mediaVolumeRatio(settings: MediaScreensaverSettings): Float {
        val percent = settings.volumePercent.coerceIn(0, 100) / 100f
        if (!settings.quietHoursEnabled) return percent
        if (settings.headphonesSkipQuiet && hasHeadphonesConnected()) return percent
        return if (settings.isQuietAt(minutesOfDayNow())) 0f else percent
    }

    private fun minutesOfDayNow(): Int {
        val calendar = java.util.Calendar.getInstance()
        return calendar.get(java.util.Calendar.HOUR_OF_DAY) * 60 +
            calendar.get(java.util.Calendar.MINUTE)
    }

    /** Outputs that play into someone's ears rather than into the room. */
    private fun hasHeadphonesConnected(): Boolean {
        val audio = getSystemService(AUDIO_SERVICE) as? android.media.AudioManager ?: return false
        return try {
            audio.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).any { device ->
                device.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    device.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    device.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET ||
                    device.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
            }
        } catch (error: Throwable) {
            Diag.w(TAG, "media| audio_devices unavailable", error)
            false
        }
    }

    /**
     * 1.7.1 (010): clips rotate every few seconds, so the next clip would pick up the window on its
     * own. This wakes up exactly at the boundary for the clip that is already playing.
     */
    private fun scheduleQuietHoursRecheck() {
        mainHandler.removeCallbacks(quietHoursRecheck)
        val settings = MediaScreensaverSettingsStore.load(this)
        if (!settings.quietHoursEnabled) return
        val minutes = minutesOfDayNow()
        val boundary = if (settings.isQuietAt(minutes)) {
            settings.quietEndMinutes
        } else {
            settings.quietStartMinutes
        }
        var delta = boundary - minutes
        if (delta <= 0) delta += 24 * 60
        mainHandler.postDelayed(quietHoursRecheck, delta * 60_000L + 500L)
    }

    private val quietHoursRecheck = Runnable {
        if (!mediaVideoPlaying) return@Runnable
        val settings = MediaScreensaverSettingsStore.load(this)
        val volume = mediaVolumeRatio(settings)
        mediaVolumeAnimator?.cancel()
        mediaVolumeAnimator = null
        mediaPlayer?.volume = volume
        Diag.i(TAG, "media| video quiet_recheck vol=" + flashNum(volume))
        scheduleQuietHoursRecheck()
    }

    /**
     * Holds the last rendered frame while the next clip decodes. Releasing the player here would
     * show the black background for the whole decode, right between two clips.
     */
    private fun pauseMediaVideo() {
        mediaVideoPlaying = false
        mediaPlayer?.pause()
    }

    /** Fades the frozen video frame out under the incoming cover, then releases the player. */
    private fun fadeOutMediaVideo(fadeMs: Long) {
        val view = mediaVideoView ?: return
        if (mediaPlayer == null) return
        view.animate().cancel()
        view.animate()
            .alpha(0f)
            .setDuration(fadeMs.coerceAtLeast(1L))
            .withEndAction { stopMediaVideo() }
            .start()
    }

    private fun stopMediaVideo() {
        mediaVideoPlaying = false
        mainHandler.removeCallbacks(mediaVideoFirstFrameWatchdog)
        val view = mediaVideoView
        if (deferMediaVideoRelease && mediaPlayer != null) {
            // The panel just went dark. Fade the audio out over the release delay instead of
            // cutting it, and leave the codec alone: stopping and releasing it here was the hitch
            // the user heard on half of the sleep runs (1.4.2), and the panel is already black by
            // the time the teardown runs (1.4.3).
            fadeOutMediaAudio()
            view?.animate()?.cancel()
            view?.alpha = 0f
            Diag.i(TAG, "media| video defer_release " + MEDIA_VIDEO_SCREEN_OFF_RELEASE_MS + "ms")
            mainHandler.removeCallbacks(releaseMediaVideoLater)
            mainHandler.postDelayed(releaseMediaVideoLater, MEDIA_VIDEO_SCREEN_OFF_RELEASE_MS)
            return
        }
        mediaVolumeAnimator?.cancel()
        mediaVolumeAnimator = null
        val player = mediaPlayer
        mediaPlayer = null
        if (player != null) {
            try {
                player.stop()
                player.clearVideoTextureView(view)
                player.release()
            } catch (error: Throwable) {
                Diag.w(TAG, "media| video release failed", error)
            }
        }
        view?.animate()?.cancel()
        view?.alpha = 0f
    }

    private fun stopMediaScreensaver(
        restoreContent: Boolean,
        restoreIcon: Boolean = true,
    ) {
        mainHandler.removeCallbacks(startMediaScreensaver)
        mainHandler.removeCallbacks(mediaStartWatchdog)
        mainHandler.removeCallbacks(mediaRotationWatchdog)
        cancelAdvance()
        mainHandler.removeCallbacks(mediaSleepTick)
        mainHandler.removeCallbacks(dimMediaScreensaver)
        mainHandler.removeCallbacks(autoOffMediaScreensaver)
        mainHandler.removeCallbacks(resumeMediaRotation)
        mainHandler.removeCallbacks(mediaDotsStep)
        mediaActive = false
        mediaPresentationStarted = false
        presentedClip = null
        startTripleClipId = null
        pendingLaunchClip = null
        mainHandler.removeCallbacks(launchConfirmRun)
        mainHandler.removeCallbacks(launchSettleEnd)
        launchSettleUntil = 0L
        hideLockNotice()
        progressView?.cancelPulse()
        progressView?.setLaunchMode(false, UiPalette.GAME_LAUNCH_ACCENT)
        updateStartHint(false)
        mediaAutoOffScheduled = false
        mediaDotsShown = false
        mediaDotsCount = 0
        mediaDimAnimator?.cancel()
        mediaDimAnimator = null
        mediaDecodeGeneration++
        pendingClipPresentation = null
        mainHandler.removeCallbacks(releaseMediaVideoLater)
        mainHandler.removeCallbacks(hideWallpaperUnderMedia)
        mainHandler.removeCallbacks(quietHoursRecheck)
        stopMediaVideo()
        val scrim = lockScrimView
        if (scrim != null) {
            scrim.animate().cancel()
            // While the sleep fade is in flight the film has to stay: dropping it here would
            // show the last cover for a frame right before the panel goes dark.
            scrim.alpha = if (mediaFadeToOffPending) 1f else 0f
        }
        mediaDimmed = false
        if (!wakeBrightnessHeld && !mediaFadeToOffPending) {
            setWakeWindowsBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        }
        mediaContainer?.apply {
            animate().cancel()
            // 1.5b: INVISIBLE, not GONE - see ensureMediaViews().
            visibility = View.INVISIBLE
            alpha = 0f
        }
        mediaBackdropViews?.forEach { view ->
            view.animate().cancel()
            view.setImageDrawable(null)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                view.setRenderEffect(null)
            }
            view.alpha = 0f
        }
        activeBackdropIndex = 0
        backdropBlurInstalled = false
        mediaCoverViews?.forEach { view ->
            view.animate().cancel()
            view.setImageDrawable(null)
            view.alpha = 0f
        }
        activeCoverIndex = 0
        stopMediaVideo()
        mediaInfoViews?.forEach { view ->
            view.animate().cancel()
            view.text = null
            view.alpha = 0f
        }
        activeInfoIndex = 0
        mediaLogoViews?.forEach { view ->
            view.animate().cancel()
            view.setArtwork(null)
            view.alpha = 0f
        }
        activeLogoIndex = 0
        box3dArt?.reset()
        physicalArt?.reset()
        mediaScanlineView?.visibility = View.GONE
        if (restoreIcon) lockHomeIconView?.alpha = 1f
        setMediaDetailScrim(false)
        if (restoreContent && lockCycleState.isLocked && isScreenInteractive()) {
            lockContentView?.alpha = 1f
            setBackgroundLayerAlpha(1f)
            // The centre was faded out for the carousel; restore it for the static lock screen.
            lockHintView?.alpha = 1f
            lockSwipeHintView?.alpha = 1f
            progressView?.alpha = 1f
            lockStatusBarView?.alpha = 1f
        }
    }

    private fun stageAlpha(
        elapsedMs: Float,
        startMs: Long,
        durationMs: Long,
        interpolator: TimeInterpolator,
    ): Float {
        if (durationMs <= 0L) return if (elapsedMs >= startMs) 1f else 0f
        val progress = ((elapsedMs - startMs) / durationMs.toFloat()).coerceIn(0f, 1f)
        return interpolator.getInterpolation(progress)
    }

    private fun fadeInLockBackground() {
        val image = lockBackgroundImageView ?: return
        if (image.drawable == null) return
        image.animate().cancel()
        val windowHidden =
            ((lockOverlay?.layoutParams as? WindowManager.LayoutParams)?.alpha ?: 0f) < 0.99f
        // WO-07 4.5/4.4：亮屏黑压场（scrim 不透明）期间迟到的解码不得把背景层提前顶到 α=1。
        // 重启首启 connect-awake 冷进程实测：背景图在黑压场第 63ms 解码完成，背景层变 1.0，
        // 虽被黑幕盖住看不见，flash 判据仍记 WALLPAPER_EARLY → verdict=FAIL。背景层交给随后的
        // 揭幕动画从 0 拉起。
        val scrimUp = (lockScrimView?.alpha ?: 0f) >= 0.99f
        if (windowHidden || !isScreenInteractive() || iconPreparedForWake || scrimUp) {
            // A late decode while the overlay is still hidden (prebuilt during service startup)
            // or the icon-only wake frame is prepared must not commit a bright wallpaper buffer.
            image.alpha = 0f
            return
        }
        if (!lockAnimationEnabled) {
            image.alpha = 1f
            return
        }
        if (lockRevealInProgress) {
            // The main reveal timeline owns this layer. Starting a second wallpaper fade
            // here would make the same wake look slower when the bitmap decodes late.
            return
        }
        image.alpha = 1f
    }

    private fun createLockOverlay(): View {
        val appearance = LockAppearanceSettings.load(this)
        appliedAppearance = appearance
        val iconColor = withOpacity(appearance.iconColor, appearance.iconOpacity)
        val textColor = withOpacity(appearance.textColor, appearance.textOpacity)
        val textScale = appearance.textScale
        val root = LockOverlayView().apply {
            isClickable = true
            isFocusable = true
            isFocusableInTouchMode = true
            keepScreenOn = false
            systemUiVisibility =
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            // The root is always black. The configured photo / solid colour is a separate
            // full-screen layer with its own alpha, so slow reveal stays black through the
            // icon/hint stages and fades the backdrop in on the wallpaper stage.
            setBackgroundColor(Color.BLACK)
        }

        // 1.9.7 (059): the easter egg's actors are part of the tree from the first frame and stay
        // invisible. The celebration only flips visibility, so a lit panel never gains a view.
        val bear = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ice_bear)
            scaleType = android.widget.ImageView.ScaleType.FIT_END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = View.INVISIBLE
        }
        val density = resources.displayMetrics.density
        root.addView(
            bear,
            FrameLayout.LayoutParams((116 * density).toInt(), (202 * density).toInt()).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                bottomMargin = (8 * density).toInt()
            },
        )
        konamiBearView = bear
        for (index in konamiRipples.indices) {
            val ring = TapRippleView(this).apply { visibility = View.INVISIBLE }
            val side = (150 * density).toInt()
            root.addView(ring, FrameLayout.LayoutParams(side, side, Gravity.CENTER))
            konamiRipples[index] = ring
        }

        val backgroundParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        val backgroundUri = appearance.backgroundImageUri
        if (backgroundUri != null) {
            clearPendingBackground()
            val backgroundImage = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                alpha = 0f
            }
            // WO-04 缺口2: 解码回调若早于视图 attach，先暂存；首次 traversal 挂上窗口时
            // 校验身份与 URI 后上屏，不再把位图丢掉。
            backgroundImage.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {
                    applyPendingBackground(view as ImageView)
                }

                override fun onViewDetachedFromWindow(view: View) {}
            })
            root.addView(backgroundImage, backgroundParams)
            lockBackgroundImageView = backgroundImage
            val cached = LockBackgroundImageCache.get(backgroundUri)
            if (cached != null) {
                backgroundImage.setImageBitmap(cached)
            } else {
                loadBackgroundImageAsync(backgroundUri, backgroundImage)
            }
        } else {
            clearPendingBackground()
            // Solid colour sits in the same layer slot a background photo uses, so the slow
            // reveal has a real backdrop layer to fade in at the wallpaper stage. Root stays black.
            val solidBackground = View(this).apply {
                setBackgroundColor(appearance.backgroundColor)
                alpha = 0f
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            root.addView(solidBackground, backgroundParams)
            lockSolidBackgroundView = solidBackground
        }

        val content = FrameLayout(this).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            alpha = 0f
        }
        lockContentView = content
        root.addView(
            content,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        val details = FrameLayout(this).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            alpha = 0f
        }
        lockDetailView = details
        content.addView(
            details,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        val status = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        lockStatusBarView = status
        status.alpha = 0f

        val timeGroup = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        val time = lockText("", 20, textColor, textScale).apply {
            setSingleLine()
            includeFontPadding = false
            fontFeatureSettings = "tnum"
        }
        statusTimeView = time
        timeGroup.addView(
            time,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        status.addView(
            timeGroup,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        status.addView(
            Space(this),
            LinearLayout.LayoutParams(0, 1, 1f),
        )

        val batteryGroup = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        val battery = lockText("", 20, textColor, textScale).apply {
            setSingleLine()
            includeFontPadding = false
            fontFeatureSettings = "tnum"
        }
        statusBatteryView = battery
        // 1.8.3 (073): the percentage digits can be hidden, the glyph stays. Decided once, while
        // the layer is built — the overlay must never change its view tree while it is on screen.
        battery.visibility =
            if (LockAppearanceSettings.load(this).showBatteryPercent) View.VISIBLE else View.GONE
        batteryGroup.addView(
            battery,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        val batteryIcon = BatteryIconView(textColor)
        statusBatteryIconView = batteryIcon
        batteryGroup.addView(
            batteryIcon,
            LinearLayout.LayoutParams(
                scaledDp(30, textScale),
                scaledDp(16, textScale),
            ).apply {
                marginStart = scaledDp(8, textScale)
            },
        )
        status.addView(
            batteryGroup,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        details.addView(
            status,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            ).apply {
                topMargin = dp(22)
                marginStart = dp(28)
                marginEnd = dp(28)
            },
        )

        val homeIcon = HomeIconView(this, iconColor)
        // 1.9.7 (057): the lock screen and the settings preview must pick the same ink pair.
        homeIcon.setColorMode(appearance.iconColorMode)
        // Debug-only: the advanced-page switch compares the old house with the current star.
        homeIcon.setIconShape(appearance.iconShape)
        // 1.5b §⑤: the switch decides this while the panel is black, at build time. Toggling
        // visibility afterwards would change the layer tree while the lock screen is up, which
        // is the one thing §0.6 forbids; the overlay is rebuilt on every lock, so the switch
        // takes effect on the next wake.
        homeIcon.visibility = if (appearance.showHomeIcon) View.VISIBLE else View.INVISIBLE
        homeIcon.alpha = 0f
        val homeSize = scaledDp(124, appearance.iconScale)
        val homeParams = FrameLayout.LayoutParams(homeSize, homeSize, Gravity.CENTER).apply {
            bottomMargin = dp(18)
        }
        content.addView(homeIcon, homeParams)
        lockHomeIconView = homeIcon

        val unlockPrompt = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }

        val hint = lockText(
            getString(R.string.lock_prompt),
            20,
            textColor,
            textScale,
            shadow = true,
        ).apply {
            maxLines = 2
            alpha = 0f
        }
        lockHintView = hint
        // 1.9.8: 中央两行提示文字可关（外观页「显示中央文字」）；关掉时只留三击进度圆点。
        if (!appearance.showHomeText) hint.visibility = View.INVISIBLE
        unlockPrompt.addView(
            hint,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        val swipeHint = lockText(
            getString(R.string.swipe_prompt),
            13,
            withAlpha(textColor, 0xBF),
            textScale,
            shadow = true,
        ).apply {
            setSingleLine()
            alpha = 0f
        }
        lockSwipeHintView = swipeHint
        if (!appearance.showHomeText) swipeHint.visibility = View.INVISIBLE
        // Shadow padding grows each text view's box; the margins subtract exactly that growth
        // in pixels so the visible gaps (4dp / 8dp) and every glyph position stay where they were.
        unlockPrompt.addView(
            swipeHint,
            centeredTopMarginPx(
                dp(4) - dp(LOCK_TEXT_SHADOW_PAD_TOP_DP) - dp(LOCK_TEXT_SHADOW_PAD_BOTTOM_DP),
            ),
        )

        // 1.8.8 (066 / 074②): the dots are painted, not text. Shape and colour come from the
        // appearance settings; the fill direction (074 ①) still decides which glyph reads as done.
        val progress = DotProgressView(this).apply {
            setAppearance(
                shape = appearance.dotShape.toViewShape(),
                color = appearance.dotColorOr(textColor),
                filledIsDone = appearance.dotStyle == DotStyle.HOLLOW_FILL,
                scale = textScale / 100f,
            )
            alpha = 0f
        }
        progressView = progress
        unlockPrompt.addView(
            progress,
            centeredTopMarginPx(dp(8) - dp(LOCK_TEXT_SHADOW_PAD_BOTTOM_DP)),
        )

        // ID-007 R2: 三种失败提示在建树时各预建一个 TextView（setText 只做这一次），显示期只动
        // alpha；放在 unlockPrompt 上方同一中心列，随文本缩放一起上移，不压三点行。
        val notices = Array(LOCK_NOTICE_COUNT) { index ->
            lockText(
                getString(lockNoticeRes(index)),
                14,
                Color.WHITE,
                textScale,
                shadow = true,
            ).apply {
                alpha = 0f
                maxLines = 2
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }.also { lockNoticeViews[index] = it }
        }
        val promptColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        notices.forEach { notice ->
            promptColumn.addView(
                notice,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        promptColumn.addView(
            unlockPrompt,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        val promptParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM,
        ).apply {
            leftMargin = dp(24)
            rightMargin = dp(24)
            bottomMargin = dp(40)
        }
        details.addView(promptColumn, promptParams)

        // ID-019: 可启动帧的「按 START 启动」小字，建树时预建；位于三点行正上方、不占布局流，
        // 仅 alpha 淡入淡出；不压四角道具与左侧信息。
        val startHint = lockText(
            getString(R.string.game_start_hint),
            12,
            Color.WHITE,
            textScale,
            shadow = true,
        ).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            alpha = 0f
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        startHintView = startHint
        details.addView(
            startHint,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM,
            ).apply {
                leftMargin = dp(24)
                rightMargin = dp(24)
                // 贴屏幕下沿：文字视图底部留 2dp，阴影内边距自带 9dp，可见字形距底约 11dp；
                // 三点行在 40dp 之上，150% 字号下也不与提示重叠。
                bottomMargin = dp(2)
            },
        )

        // Last child so it covers every layer, including the media carousel. Created once and
        // only ever moved by alpha: adding or removing it at wake would relayout the window.
        val scrim = View(this).apply {
            setBackgroundColor(Color.BLACK)
            // 1.9.8 cold-start: the film starts opaque so the newly added/prebuilt window is
            // pure black from its first frame; every reveal fades it away or clears it.
            alpha = 1f
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root.addView(
            scrim,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        lockScrimView = scrim

        // 1.7.1 (006): the system volume panel is drawn behind this window, so the lock screen has
        // to show the level itself. Added above the scrim at build time and only ever moved by
        // alpha — no add/remove and no LayoutParams change while the lock screen is up (§0.6).
        val volumeHud = VolumeHudView(this).apply {
            alpha = 0f
            isClickable = false
        }
        root.addView(
            volumeHud,
            // 1.7.1 (006, checklist Q1-B): the pill now sits in the gap between the centre icon
            // and the 「按同一按键 3 次解锁」line. 132 dp from the bottom clears the icon above and
            // the hint block below, and the narrower width leaves the artwork visible around it.
            FrameLayout.LayoutParams(dp(180), dp(36), Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM).apply {
                bottomMargin = dp(132)
            },
        )
        volumeHudView = volumeHud

        // 1.5b: build the media layer while the overlay is still assembled, so the first clip no
        // longer calls addView on a lock screen that is already visible (§0.6).
        ensureMediaViews()

        // The easter egg actors were created first so they belong to the tree from the first
        // frame. Raise them above the layers assembled afterwards (background image, content,
        // scrim, media); otherwise the celebration plays underneath an opaque wallpaper or video.
        konamiBearView?.bringToFront()
        konamiRipples.forEach { it?.bringToFront() }

        return root
    }

    private fun updateLockStatus() {
        statusTimeView?.text = formatLockTime(Date())

        val percent = batteryPercent
            ?: batteryManager
                ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                ?.takeIf { it in 0..100 }
        statusBatteryView?.text = percent?.let { "$it%" } ?: "--%"
        statusBatteryIconView?.setBatteryLevel(percent ?: 0)
        statusBatteryIconView?.setCharging(batteryCharging)
        statusBatteryIconView?.setFull(batteryFull)
    }

    private fun formatLockTime(now: Date): String {
        val calendar = Calendar.getInstance().apply { time = now }
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val minute = calendar.get(Calendar.MINUTE)
        if (LockAppearanceSettings.load(this).time24Hour) {
            return String.format(Locale.US, "%02d:%02d", hour, minute)
        }
        val displayHour = if (hour % 12 == 0) 12 else hour % 12
        val meridiem = if (hour < 12) "AM" else "PM"
        return String.format(Locale.US, "%d:%02d %s", displayHour, minute, meridiem)
    }

    private fun clearLockStatusViews() {
        statusTimeView = null
        statusBatteryView = null
        statusBatteryIconView = null
    }

    private fun loadBackgroundImageAsync(uri: String, imageView: ImageView) {
        if (backgroundLoadInFlightUri == uri && backgroundLoadInFlightView === imageView) return
        backgroundLoadInFlightUri = uri
        backgroundLoadInFlightView = imageView
        backgroundLoadRetry.beginAttempt(uri)
        val metrics = resources.displayMetrics
        // 1.9.8 cold-start: share the cache's in-flight request instead of starting a second
        // decode thread. The service's startup preload and this overlay rebuild call the same URI.
        LockBackgroundImageCache.preload(
            this,
            uri,
            metrics.widthPixels,
            metrics.heightPixels,
            blocking = false,
        ) { bitmap ->
            mainHandler.post {
                if (backgroundLoadInFlightUri == uri && backgroundLoadInFlightView === imageView) {
                    backgroundLoadInFlightUri = null
                    backgroundLoadInFlightView = null
                }
                if (bitmap == null) {
                    // WO-07 4.4（ID-190）：失败不能再静默丢弃（重启首启时外置存储未挂载）。
                    onBackgroundLoadFailed(uri, imageView)
                    return@post
                }
                if (lockBackgroundImageView !== imageView) return@post
                val selectedUri = LockAppearanceSettings.load(this).backgroundImageUri
                if (selectedUri != uri) return@post
                if (imageView.isAttachedToWindow) {
                    imageView.setImageBitmap(bitmap)
                    fadeInLockBackground()
                    onBackgroundLoadApplied(attached = true)
                } else {
                    // WO-04 缺口2: 冷启动解码可能先于首次 traversal 完成。旧代码在
                    // isAttachedToWindow=false 时把结果丢掉且不重试，整次唤醒只剩黑底
                    // （S4b 冷绑定 lock_frames=0）。暂存，等 attach 回调校验后再上屏。
                    pendingBackgroundView = imageView
                    pendingBackgroundUri = uri
                    pendingBackgroundBitmap = bitmap
                    onBackgroundLoadApplied(attached = false)
                    Diag.i(TAG, "bg| pending_deferred attached=false")
                }
            }
        }
    }

    /**
     * WO-07 4.4（ID-190）：背景图解码失败（典型为重启后首次绑定早于外置存储挂载）按退避
     * 自动重试；预算耗尽后停手，下一次亮/熄屏、存储就绪事件或新 URI 都会重新获得预算。
     */
    private fun onBackgroundLoadFailed(uri: String, imageView: ImageView) {
        if (lockBackgroundImageView !== imageView) return
        if (LockAppearanceSettings.load(this).backgroundImageUri != uri) return
        val delay = backgroundLoadRetry.nextRetryDelayMs()
        if (delay < 0L) {
            Diag.w(TAG, "bg| load_failed attempt=" + backgroundLoadRetry.attempt + " give_up=true")
            return
        }
        Diag.w(TAG, "bg| load_failed attempt=" + backgroundLoadRetry.attempt + " retry_in=" + delay)
        mainHandler.removeCallbacks(backgroundLoadRetryRunnable)
        mainHandler.postDelayed(backgroundLoadRetryRunnable, delay)
    }

    private fun onBackgroundLoadApplied(attached: Boolean) {
        val attempt = backgroundLoadRetry.attempt
        backgroundLoadRetry.onSuccess()
        mainHandler.removeCallbacks(backgroundLoadRetryRunnable)
        Diag.i(TAG, "bg| loaded attached=" + attached + " attempt=" + attempt)
    }

    private fun retryBackgroundLoad() {
        val uri = LockAppearanceSettings.load(this).backgroundImageUri ?: return
        val view = lockBackgroundImageView ?: return
        if (view.drawable != null) return
        if (backgroundLoadInFlightUri == uri && backgroundLoadInFlightView === view) return
        Diag.i(TAG, "bg| retry attempt=" + backgroundLoadRetry.attempt)
        loadBackgroundImageAsync(uri, view)
    }

    /**
     * WO-07 4.4：背景图未上屏时补一次加载（亮/熄屏、揭幕、存储就绪时调用）。已有图、
     * 已暂存或请求在途都直接返回；可反复调用，不会叠请求。
     */
    private fun ensureBackgroundLoaded() {
        val uri = LockAppearanceSettings.load(this).backgroundImageUri ?: return
        val view = lockBackgroundImageView ?: return
        if (view.drawable != null) return
        if (pendingBackgroundView === view &&
            pendingBackgroundUri == uri &&
            pendingBackgroundBitmap != null
        ) {
            return
        }
        if (backgroundLoadInFlightUri == uri && backgroundLoadInFlightView === view) return
        loadBackgroundImageAsync(uri, view)
    }

    /** WO-04 缺口2：视图挂上窗口后应用暂存的背景位图（视图身份 / URI 任一不符即丢弃）。 */
    private fun applyPendingBackground(view: ImageView) {
        val bitmap = pendingBackgroundBitmap ?: return
        val uri = pendingBackgroundUri ?: return
        if (pendingBackgroundView !== view) return
        clearPendingBackground()
        if (lockBackgroundImageView !== view) return
        val selectedUri = LockAppearanceSettings.load(this).backgroundImageUri
        if (selectedUri != uri) {
            Diag.i(TAG, "bg| pending_discarded reason=uri_changed")
            return
        }
        view.setImageBitmap(bitmap)
        fadeInLockBackground()
        Diag.i(TAG, "bg| pending_applied attached=" + view.isAttachedToWindow)
    }

    private fun clearPendingBackground() {
        pendingBackgroundView = null
        pendingBackgroundUri = null
        pendingBackgroundBitmap = null
    }

    private fun preloadBackgroundImage(blocking: Boolean = false) {
        val uri = LockAppearanceSettings.load(this).backgroundImageUri ?: return
        val metrics = resources.displayMetrics
        LockBackgroundImageCache.preload(
            this,
            uri,
            metrics.widthPixels,
            metrics.heightPixels,
            blocking,
        )
    }

    /**
     * Clears every reference to the lock overlay's view tree. Media views are deliberately kept
     * by removeLockOverlay() (ensureMediaViews re-parents and reuses them across overlay rebuilds);
     * the failure path passes includeMedia = true because those views belong to the failed root.
     */
    private fun resetOverlayViewRefs(includeMedia: Boolean) {
        lockContentView = null
        lockDetailView = null
        lockHintView = null
        lockSwipeHintView = null
        lockStatusBarView = null
        lockBackgroundImageView = null
        lockSolidBackgroundView = null
        clearPendingBackground()
        progressView = null
        startHintView = null
        lockScrimView = null
        lockHomeIconView = null
        volumeHudView = null
        mainHandler.removeCallbacks(lockNoticeHide)
        lockNoticeViews.fill(null)
        konamiBearView = null
        konamiRipples.fill(null)
        clearLockStatusViews()
        appliedAppearance = null
        if (includeMedia) {
            mediaContainer = null
            mediaBackdropViews = null
            activeBackdropIndex = 0
            backdropBlurInstalled = false
            mediaCoverViews = null
            activeCoverIndex = 0
            mediaInfoViews = null
            activeInfoIndex = 0
            mediaLogoViews = null
            activeLogoIndex = 0
            box3dArt = null
            physicalArt = null
            mediaScanlineView = null
            mediaVideoView = null
        }
    }

    private fun removeLockOverlay() {
        removeWakeCover()
        stopMediaScreensaver(restoreContent = false)
        cancelPendingUnlock()
        iconPreparedForWake = false
        clearWakeBrightnessHold()
        val overlay = lockOverlay
        lockOverlay = null
        resetOverlayViewRefs(includeMedia = false)
        cancelAutoScreenOff()
        val manager = windowManager
        if (overlay != null && manager != null) {
            try {
                manager.removeViewImmediate(overlay)
            } catch (exception: RuntimeException) {
                Diag.w(TAG, "Unable to remove lock overlay", exception)
            }
        }
    }

    private fun isPowerControlKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_POWER ||
            keyCode == KeyEvent.KEYCODE_SLEEP ||
            keyCode == KeyEvent.KEYCODE_WAKEUP

    private fun canonicalUnlockButton(keyCode: Int): Int = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_BUTTON_B,
        KeyEvent.KEYCODE_BUTTON_X,
        KeyEvent.KEYCODE_BUTTON_Y,
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_BUTTON_R1,
        KeyEvent.KEYCODE_BUTTON_R2,
        KeyEvent.KEYCODE_BUTTON_L1,
        KeyEvent.KEYCODE_BUTTON_L2,
        KeyEvent.KEYCODE_BUTTON_SELECT,
        KeyEvent.KEYCODE_BUTTON_START,
        -> keyCode

        KeyEvent.KEYCODE_SYSTEM_NAVIGATION_UP -> KeyEvent.KEYCODE_DPAD_UP
        KeyEvent.KEYCODE_SYSTEM_NAVIGATION_DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
        KeyEvent.KEYCODE_SYSTEM_NAVIGATION_LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
        KeyEvent.KEYCODE_SYSTEM_NAVIGATION_RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
        else -> KeyEvent.KEYCODE_UNKNOWN
    }

    private fun isDpadKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_DPAD_UP ||
            keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
            keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
            keyCode == KeyEvent.KEYCODE_DPAD_RIGHT

    private fun lockText(
        value: String,
        baseSizeSp: Int,
        color: Int,
        scalePercent: Int = 100,
        shadow: Boolean = false,
    ): TextView = TextView(this).apply {
        text = value
        textSize = baseSizeSp * scalePercent / 100f
        setTextColor(color)
        gravity = Gravity.CENTER
        if (shadow) {
            // 1.7.1 (018): the two hint lines sit on the cover art, and a bright cover swallowed
            // them (user report). A drop shadow plus padding keeps them legible without adding a
            // view or a background layer, so §0.6's layer rules are untouched.
            // Blur radius + dy need room inside the view bounds, otherwise the blur is clipped
            // into a hard-edged rectangle under the text (visible on 477V, ID-122).
            setShadowLayer(
                dp(LOCK_TEXT_SHADOW_BLUR_DP).toFloat(),
                0f,
                dp(LOCK_TEXT_SHADOW_DY_DP).toFloat(),
                0xB3000000.toInt(),
            )
            setPadding(
                dp(LOCK_TEXT_SHADOW_PAD_H_DP),
                dp(LOCK_TEXT_SHADOW_PAD_TOP_DP),
                dp(LOCK_TEXT_SHADOW_PAD_H_DP),
                dp(LOCK_TEXT_SHADOW_PAD_BOTTOM_DP),
            )
        }
    }

    private fun withOpacity(color: Int, opacityPercent: Int): Int {
        val alpha = (Color.alpha(color) * opacityPercent / 100f).roundToInt()
        return Color.argb(
            alpha.coerceIn(0, 255),
            Color.red(color),
            Color.green(color),
            Color.blue(color),
        )
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        withOpacity(color, (alpha * 100f / 255f).roundToInt())

    private fun scaledDp(baseDp: Int, scalePercent: Int): Int =
        (baseDp * scalePercent / 100f * resources.displayMetrics.density).roundToInt()

    private fun centeredTopMarginPx(marginPx: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = marginPx
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private inner class LockOverlayView : FrameLayout(this@UnlockAccessibilityService) {
        // 1.8.8 (066): the gesture reports its fraction so the dots can step with the finger.
        private val swipeGesture = SwipeUnlockGesture(dp(SWIPE_UNLOCK_DISTANCE_DP).toFloat()) {
            fraction -> onSwipeProgress(fraction)
        }
        private val dpadHatTracker = DpadHatTracker()
        private val tapSlop = dp(8).toFloat()
        private var downX = 0f
        private var downY = 0f
        private var iconTapCandidate = false
        private var favoriteTapCandidate = false

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (event.pointerCount != 1) return true
                    downX = event.rawX
                    downY = event.rawY
                    // 1.8.8 (065): a tap that starts on the house icon is not a failed swipe.
                    iconTapCandidate = isIconHit(event.rawX, event.rawY)
                    favoriteTapCandidate = isFavoriteTap(event.rawX, event.rawY)
                    swipeGesture.start(event.rawX, event.rawY)
                    cancelAutoScreenOff()
                }

                MotionEvent.ACTION_MOVE -> swipeGesture.move(event.rawX, event.rawY)

                MotionEvent.ACTION_POINTER_DOWN -> {
                    iconTapCandidate = false
                    favoriteTapCandidate = false
                    swipeGesture.cancel()
                }

                MotionEvent.ACTION_UP -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    val withinSlop = dx * dx + dy * dy <= tapSlop * tapSlop
                    // 1.8.9 (083): the heart is tested first — it sits inside the info line, and a
                    // tap on it must never fall through to the icon or to a failed swipe.
                    if (favoriteTapCandidate && withinSlop) {
                        favoriteTapCandidate = false
                        iconTapCandidate = false
                        swipeGesture.cancel()
                        performClick()
                        toggleFavorite()
                        return true
                    }
                    favoriteTapCandidate = false
                    val tapped = iconTapCandidate && withinSlop
                    iconTapCandidate = false
                    if (tapped) {
                        swipeGesture.cancel()
                        performClick()
                        recordIconPress()
                        return true
                    }
                    val shouldUnlock = swipeGesture.finish(event.rawX, event.rawY)
                    performClick()
                    if (shouldUnlock) unlock(true) else scheduleAutoScreenOff()
                }

                MotionEvent.ACTION_CANCEL -> {
                    iconTapCandidate = false
                    favoriteTapCandidate = false
                    swipeGesture.cancel()
                    scheduleAutoScreenOff()
                }
            }
            return true
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP,
                KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_VOLUME_MUTE,
                -> if (event.action == KeyEvent.ACTION_DOWN) {
                    mainHandler.removeCallbacks(volumeKeyHud)
                    mainHandler.postDelayed(volumeKeyHud, VOLUME_HUD_KEY_DELAY_MS)
                }
            }
            return super.dispatchKeyEvent(event)
        }

        fun resetControllerState() {
            dpadHatTracker.reset()
        }

        override fun onGenericMotionEvent(event: MotionEvent): Boolean {
            val source = event.source
            val isGameController =
                source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
                    source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK ||
                    source and InputDevice.SOURCE_DPAD == InputDevice.SOURCE_DPAD
            if (!isGameController) return true

            var horizontal = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            var vertical = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
            if (
                horizontal == 0f &&
                vertical == 0f &&
                source and InputDevice.SOURCE_DPAD == InputDevice.SOURCE_DPAD
            ) {
                horizontal = event.getAxisValue(MotionEvent.AXIS_X)
                vertical = event.getAxisValue(MotionEvent.AXIS_Y)
            }

            when (dpadHatTracker.update(horizontal, vertical)) {
                DpadHatTracker.UP -> recordUnlockPress(KeyEvent.KEYCODE_DPAD_UP, true)
                DpadHatTracker.DOWN -> recordUnlockPress(KeyEvent.KEYCODE_DPAD_DOWN, true)
                DpadHatTracker.LEFT -> recordUnlockPress(KeyEvent.KEYCODE_DPAD_LEFT, true)
                DpadHatTracker.RIGHT -> recordUnlockPress(KeyEvent.KEYCODE_DPAD_RIGHT, true)
            }
            return true
        }
    }

    private inner class BatteryIconView(private val iconColor: Int) :
        View(this@UnlockAccessibilityService) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bounds = RectF()
        private val boltPath = Path()
        private var batteryLevel = 0
        private var isCharging = false
        private var isFull = false
        private var chargingAnimationEnabled = true
        private var chargePulse = 1f
        private var chargingAnimator: ValueAnimator? = null

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        fun setBatteryLevel(level: Int) {
            batteryLevel = level.coerceIn(0, 100)
            invalidate()
        }

        fun setCharging(charging: Boolean) {
            if (isCharging != charging) {
                isCharging = charging
                invalidate()
            }
            updateChargingAnimation()
        }

        fun setFull(full: Boolean) {
            if (isFull != full) {
                isFull = full
                invalidate()
            }
        }

        fun setChargingAnimationEnabled(enabled: Boolean) {
            if (chargingAnimationEnabled == enabled) return
            chargingAnimationEnabled = enabled
            updateChargingAnimation()
        }

        private fun updateChargingAnimation() {
            if (isCharging && chargingAnimationEnabled && isAttachedToWindow) {
                startChargingAnimation()
            } else {
                stopChargingAnimation()
            }
        }

        private fun startChargingAnimation() {
            if (chargingAnimator?.isRunning == true) return
            chargingAnimator = ValueAnimator.ofFloat(0.4f, 1f).apply {
                duration = CHARGING_PULSE_DURATION_MS
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                addUpdateListener { animation ->
                    chargePulse = animation.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        private fun stopChargingAnimation() {
            chargingAnimator?.cancel()
            chargingAnimator = null
            chargePulse = 1f
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            updateChargingAnimation()
        }

        override fun onDetachedFromWindow() {
            stopChargingAnimation()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val viewWidth = width.toFloat()
            val viewHeight = height.toFloat()
            if (viewWidth <= 0f || viewHeight <= 0f) return

            val strokeWidth = viewHeight * 0.1f
            val terminalWidth = viewHeight * 0.13f
            val terminalGap = viewHeight * 0.06f
            val bodyRight = viewWidth - terminalWidth - terminalGap

            paint.color = iconColor
            paint.strokeWidth = strokeWidth
            paint.style = Paint.Style.STROKE
            bounds.set(
                strokeWidth / 2f,
                strokeWidth / 2f,
                bodyRight - strokeWidth / 2f,
                viewHeight - strokeWidth / 2f,
            )
            val bodyRadius = viewHeight * 0.14f
            canvas.drawRoundRect(bounds, bodyRadius, bodyRadius, paint)

            paint.style = Paint.Style.FILL
            bounds.set(
                bodyRight + terminalGap,
                viewHeight * 0.31f,
                viewWidth,
                viewHeight * 0.69f,
            )
            val terminalRadius = viewHeight * 0.06f
            canvas.drawRoundRect(bounds, terminalRadius, terminalRadius, paint)

            val fillInset = strokeWidth * 2.35f
            val fillLeft = fillInset
            val fillRightLimit = bodyRight - fillInset
            val fillRight = fillLeft +
                (fillRightLimit - fillLeft) * (batteryLevel / 100f)
            if (fillRight > fillLeft) {
                paint.color = when {
                    isFull -> FULL_FILL_COLOR
                    isCharging -> CHARGING_FILL_COLOR
                    else -> iconColor
                }
                bounds.set(
                    fillLeft,
                    fillInset,
                    fillRight,
                    viewHeight - fillInset,
                )
                val fillRadius = viewHeight * 0.06f
                canvas.drawRoundRect(bounds, fillRadius, fillRadius, paint)
            }

            if (isCharging) {
                paint.color = withAlpha(iconColor, (chargePulse * 255).roundToInt())
                paint.style = Paint.Style.FILL
                drawChargingBolt(canvas, bodyRight, fillInset, viewHeight)
            }
        }

        private fun drawChargingBolt(
            canvas: Canvas,
            bodyRight: Float,
            fillInset: Float,
            viewHeight: Float,
        ) {
            val innerLeft = fillInset
            val innerRight = bodyRight - fillInset
            val innerTop = fillInset
            val innerBottom = viewHeight - fillInset
            val innerWidth = innerRight - innerLeft
            val innerHeight = innerBottom - innerTop
            if (innerWidth <= 0f || innerHeight <= 0f) return

            // 1.7.1 (012): the bolt now runs along the battery instead of standing in it — a
            // vertical bolt inside a 30x16 dp body barely read at this size (user report).
            val boltWidth = innerWidth * 0.66f
            val boltHeight = min(boltWidth * 0.62f, innerHeight * 0.80f)
            val x = (innerLeft + innerRight) / 2f - boltWidth / 2f
            val y = (innerTop + innerBottom) / 2f - boltHeight / 2f
            val w = boltWidth
            val h = boltHeight

            boltPath.reset()
            boltPath.moveTo(x, y + 0.58f * h)
            boltPath.lineTo(x + 0.54f * w, y + 0.14f * h)
            boltPath.lineTo(x + 0.54f * w, y + 0.44f * h)
            boltPath.lineTo(x + w, y + 0.32f * h)
            boltPath.lineTo(x + 0.43f * w, y + 0.86f * h)
            boltPath.lineTo(x + 0.43f * w, y + 0.55f * h)
            boltPath.lineTo(x, y + 0.70f * h)
            boltPath.close()
            paint.style = Paint.Style.FILL_AND_STROKE
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeWidth = (viewHeight * 0.06f).coerceAtLeast(1f)
            canvas.drawPath(boltPath, paint)
        }
    }

    private inner class ScanlineOverlayView(context: Context) : View(context) {
        private val linePaint = Paint().apply {
            color = 0x22FFFFFF
            strokeWidth = 1f
        }

        init {
            isFocusable = false
            isClickable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val step = dp(3).coerceAtLeast(2)
            var y = 0f
            while (y < height) {
                canvas.drawLine(0f, y, width.toFloat(), y, linePaint)
                y += step
            }
        }
    }

    private data class RevealTiming(
        val iconHoldMs: Long,
        val hintMs: Long,
        val swipeHintMs: Long,
        val dotsMs: Long,
        val statusMs: Long,
        val wallpaperMs: Long,
    )

    companion object {
        private const val TAG = "TripleUnlock"
        private const val MAX_PRESS_GAP_MS = 1_000L
        private const val TRIPLE_PRESS_REQUIRED = 3
        private const val REVEAL_CONTENT_FADE_MS = 600L
    private val SLOW_REVEAL_TIMING = RevealTiming(600L, 450L, 400L, 400L, 500L, 1500L)
        // 1.9.9 (ID-122): lockText(shadow = true) reserves enough padding inside the text view
        // for the blur (radius 6dp, dy 2dp) plus 1dp so the shadow is never clipped at the bounds.
        private const val LOCK_TEXT_SHADOW_BLUR_DP = 6
        private const val LOCK_TEXT_SHADOW_DY_DP = 2
        private const val LOCK_TEXT_SHADOW_PAD_H_DP = 8
        private const val LOCK_TEXT_SHADOW_PAD_TOP_DP =
            LOCK_TEXT_SHADOW_BLUR_DP - LOCK_TEXT_SHADOW_DY_DP + 1
        private const val LOCK_TEXT_SHADOW_PAD_BOTTOM_DP =
            LOCK_TEXT_SHADOW_BLUR_DP + LOCK_TEXT_SHADOW_DY_DP + 1
        private const val FADE_OUT_MS = 260L
        /** 1.7.1 (006): how long the volume read-out stays after the last key press. */
        private const val VOLUME_HUD_HOLD_MS = 1_600L
        private const val VOLUME_HUD_KEY_DELAY_MS = 120L
        private const val VOLUME_HUD_FADE_MS = 240L
        private const val THIRD_DOT_DISPLAY_MS = 150L
        // ID-007 R2: 失败提示约 2 秒后淡出；启动成功后的短吞键窗。
        private const val LOCK_NOTICE_COUNT = 3
        private const val LOCK_NOTICE_HOLD_MS = 2_000L
        private const val LOCK_NOTICE_FADE_IN_MS = 100L
        private const val LOCK_NOTICE_FADE_OUT_MS = 220L
        private const val START_HINT_FADE_IN_MS = 500L
        private const val START_HINT_FADE_OUT_MS = 500L
        private const val START_HINT_VISIBLE_MS = 2_200L
        private const val START_HINT_HIDDEN_MS = 1_500L
        private const val START_HINT_RETRY_MS = 40L
        private const val LAUNCH_SETTLE_MS = 400L
        // R2 §8.4 过渡垫：保持锁屏原画面直到 RetroArch 真实首帧出来，再开始 150ms 淡出。
        private const val LAUNCH_UNLOCK_DELAY_MS = 1_100L
        private const val UNLOCK_FADE_OUT_MS = 150L
        // WO-07 4.2：总淡出时长仍是 UNLOCK_FADE_OUT_MS，拆成「可中止段」（100ms，曲线
        // fraction 0→0.5，窗口 alpha 1.0→UNLOCK_FADE_FLOOR 即提交解锁）与「收尾段」（50ms，
        // fraction 0.5→1，淡到 0）。两段各取同一条 AccDecel 曲线的一半，合计仍是 150ms 从
        // 全不透明淡到全透明。可中止段守住 ≥0.5：面板在淡出中变暗时合成器会冻住最后一帧，
        // α 掉到键卫占优区（≲0.34）即露键卫（S2b-d0.38、S2c r2）。
        private const val UNLOCK_FADE_FLOOR = 0.5f
        private const val UNLOCK_FADE_ABORT_FRACTION = 0.5f
        private const val UNLOCK_FADE_TAIL_START_FRACTION = 0.5f
        private const val UNLOCK_FADE_ABORT_MS = 100L
        private const val UNLOCK_FADE_TAIL_MS = UNLOCK_FADE_OUT_MS - UNLOCK_FADE_ABORT_MS
        // WO-04 缺口1：解锁窗口内后台采样面板交互态的间隔（只覆盖 pending 期间）。
        private const val UNLOCK_PANEL_WATCH_POLL_MS = 20L
        // 1.7.6 (ID-060): a pending unlock older than this lost its fade; the next press ages it
        // out instead of being swallowed.
        private const val UNLOCK_PENDING_MAX_MS = 3_000L
        private const val POWER_SLEEP_DELAY_MS = 60L
        /** Long enough to swallow the stale framebuffer shown before our first frame lands. */
        private const val WAKE_BRIGHTNESS_HOLD_MS = 520L
        private const val WAKE_BRIGHTNESS_RAMP_MS = 260L
    // Deadline for the first-frame gate on the ramp. Past this the panel is released anyway: a
    // black screen is worse than a possible stale frame, and the guard reports the case.
    private const val WAKE_BRIGHTNESS_FIRST_FRAME_MAX_MS = 640L
        // ID-177：首帧指标探针的上限；到点未出现不透明画面就打一条 deadline 后停止。
        private const val FIRST_FRAME_PROBE_MAX_MS = 3_000L
        // 1.9.8 cold-start: 2 full Choreographer frames (callback runs before traversal) once the
        // overlay is attached/laid out before handing the panel brightness back.
        private const val WAKE_RAMP_READY_FRAMES = 2
        private const val STANDARD_REVEAL_FADE_MS = 220L
        private const val STANDARD_REVEAL_START_DELAY_MS = 0L
        private const val UNLOCK_MEDIA_FADE_MS = 320L
        /** Black film opacity at the dim stage; view alpha, not a window brightness override. */
        // 0.94 read as "almost black" on the device; the point of the dim is only to make the
        // panel obviously idle, not to hide the artwork.
        private const val MEDIA_DIM_SCRIM_ALPHA = 0.74f
        private const val MEDIA_DOTS_FADE_MS = 200L

// 1.4.0: a video owns the rotation while it plays; the watchdog only re-arms a lost still timer.
private const val MEDIA_ROTATION_WATCHDOG_MS = 2_000L

// Snapshot of the media composition in logcat; often enough to catch a black panel, rare enough
// to stay readable.
private const val MEDIA_STATE_LOG_INTERVAL_MS = 10_000L

// Video cross fades in over its own cover poster frame once the first frame is ready.
private const val MEDIA_VIDEO_FADE_MS = 220L

// A clip that has not produced a frame by now is decoding into a dead surface (or a codec the
// device cannot handle). Drop back to the still cover instead of leaving the panel black.
private const val MEDIA_VIDEO_FIRST_FRAME_TIMEOUT_MS = 2_500L

// How long the teardown of a clip interrupted by a screen-off waits for the panel to go dark.
private const val MEDIA_VIDEO_SCREEN_OFF_RELEASE_MS = 600L

// Per-frame trace of the lock layers (trace| lines). Off in normal builds; flip it to true to hunt
// a flash frame by frame. screenrecord runs at ~36 fps and misses 33 ms gaps, this does not.
private const val FRAME_TRACE_ENABLED = false
private const val MEDIA_VIDEO_FADE_OUT_MS = 340L

// Automatic flash verdict (1.5b). ON in delivered builds, unlike the trace above: every wake scores
// itself and the last 30 verdicts persist in shared_prefs/flash_diag.xml, so the user's hand test
// leaves evidence even after the log buffer rotates. It only logs and writes that file; it never
// touches a layer. Cheap - one Choreographer callback per frame for the first seconds of a wake.
private const val FLASH_GUARD_ENABLED = true
// The slow pace is six stages: 600 + 450 + 400 + 400 + 500 + 1500 = 3850 ms. The window has to
// cover the last stage too, otherwise the wallpaper fade-in is never sampled.
private const val FLASH_GUARD_MS = 4_200L
// A layer that becomes this much more opaque within a single 16 ms frame is a cut, not a fade.
private const val FLASH_JUMP_DELTA = 0.34f

// 1.5.10: keep the last five wakes, not just one, so a hand test that hits two bad wakes can be
// read back in order. Entries are joined with "||" because a single entry already uses ";".
private const val FLASH_TRACE_KEEP = 5
private const val FLASH_TRACE_SEPARATOR = "||"
        private const val MEDIA_DOTS_STEP_MS = 280L
        // 1.5.10 曾压到 0.18「让背景不要抢主体」；2026-12-26（ID-134）用户反馈过黑、要求提亮一版。
        private const val MEDIA_BACKDROP_ALPHA = 0.32f
        // ID-121：3D 盒基准框系数（相对卡带/封面的 propsWidth × propsHeight）。
        private const val BOX3D_BASE_SCALE = 1.35f
        // 1.5.10: the first backdrop used to appear at full alpha in one frame, a visible cut.
        private const val MEDIA_BACKDROP_FADE_MS = 220L
        private const val MEDIA_KEY_IDLE_MS = 3_000L
        private const val MEDIA_DIM_FRACTION = 0.5f
        private const val MEDIA_DIM_FADE_MS = 900L
    private const val MEDIA_SLEEP_TICK_MS = 250L
    /** Waking a dimmed panel on a key press: quick enough that the dots seem to bring it back. */
    private const val MEDIA_BRIGHTEN_MS = 220L
        private const val MEDIA_FADE_TO_OFF_MS = 1_200L
        private const val WAKE_SCRIM_FADE_MS = 450L
        // Time the panel stays black after ACTION_SCREEN_ON before the reveal starts.
        // Short on purpose: the cover layer is always present now, so this is only the grace period
        // for the panel's first frames; the CRT open does the rest of the concealment.
        private const val WAKE_BLACK_HOLD_MS = 260L
        // Content fades in behind the closed cover; the CRT opens once it is fully composed.
        private const val WAKE_CONTENT_SETTLE_MS = 240L
        // 1.7.6 (ID-061): the CRT opens as soon as the content behind it is composed (polled),
        // and never later than this. Supersedes the fixed settle wait above.
        private const val WAKE_COVER_CONTENT_MAX_MS = 400L
        private const val WAKE_COVER_CONTENT_POLL_MS = 16L
        // A wake's cover-open wait is abandoned only when the screen stays non-interactive this
        // long without the SCREEN_OFF receiver cancelling it.
        private const val WAKE_COVER_INACTIVE_MAX_MS = 2_000L
        private const val WAKE_COVER_FORCE_MS = 1_200L
        // WO-07 4.3：三击进行中把己超时的强制揭盖最多再拖这么久（按键超时 reset 会自动放行）。
        private const val WAKE_COVER_PRESS_DEFER_MAX_MS = 1_500L
        // Stale-token heal: up to six re-adds per wake (120/240/.../720 ms), and at most twelve
        // 220 ms postponements of the CRT open (≈2.6 s) before the cover is opened regardless.
        private const val LOCK_OVERLAY_ADD_RETRY_MAX = 6
        private const val LOCK_OVERLAY_ADD_RETRY_MS = 120L
        private const val COVER_OPEN_DEFER_MAX = 12
        private const val COVER_OPEN_DEFER_MS = 220L
        // CRT-style open of the wake cover: the black bands retreat from the middle of the panel,
        // so the user reads the delay as an animation instead of a missing frame.
        // 26 delivered frames x 16 ms ~= the old 420 ms opening, but a stalled main thread only
        // stretches the animation instead of skipping it.
        private const val WAKE_COVER_OPEN_FRAMES = 26
        private const val WAKE_COVER_OPEN_FRAME_MS = 16L
        // Old-TV power-off: raster closes onto a line, the line shrinks to the middle, then the
        // panel is asked to sleep. The animation happens while the panel is still lit.
        private const val SLEEP_COVER_CLOSE_MS = 380L
        // Fine enough that the wake ramp has no visible steps; the animator caps the rate at
        // one update per frame anyway.
        private const val BRIGHTNESS_RAMP_STEPS = 128f

        private const val CHARGING_FILL_COLOR = 0xFFFF9F1C.toInt()
        private const val FULL_FILL_COLOR = 0xFF34C759.toInt()
        private const val DUPLICATE_DPAD_SIGNAL_MS = 120L
        private const val SWIPE_UNLOCK_DISTANCE_DP = 120
        // 1.8.9 (083): the favourite heart on the game-info line.
        private const val FAVORITE_HEART_COLOR = 0xFFFF4D5F.toInt()
        private const val FAVORITE_TOGGLE_FADE_MS = 120

    /** 1.8.8 (065): sentinel key code, so icon taps never merge with a real key's count. */
    private const val ICON_PRESS_KEY = -1000
        private const val CHARGING_PULSE_DURATION_MS = 620L
        @Volatile
        private var connectedInstance = WeakReference<UnlockAccessibilityService>(null)

        fun lockNow(): Boolean {
            val service = connectedService() ?: return false
            service.armLock()
            return true
        }

        /** P0-6: the reset button must turn the panel off immediately. */
        fun screenOffNow(): Boolean = connectedService()?.performSystemScreenOff() == true

        private fun connectedService(): UnlockAccessibilityService? = connectedInstance.get()
    }
}
