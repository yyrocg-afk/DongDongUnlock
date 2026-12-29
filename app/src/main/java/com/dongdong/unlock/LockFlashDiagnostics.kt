package com.dongdong.unlock

import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView

// ID-177：首帧指标探针的上限；到点未出现不透明画面就打一条 deadline 后停止。
private const val FIRST_FRAME_PROBE_MAX_MS = 3_000L

// Per-frame trace of the lock layers (trace| lines). Off in normal builds; flip it to true to hunt
// a flash frame by frame. screenrecord runs at ~36 fps and misses 33 ms gaps, this does not.
private const val FRAME_TRACE_ENABLED = false

// 1.5.10: keep the last five wakes, not just one, so a hand test that hits two bad wakes can be
// read back in order. Entries are joined with "||" because a single entry already uses ";".
private const val FLASH_TRACE_KEEP = 5
private const val FLASH_TRACE_SEPARATOR = "||"

/** 闪屏诊断（纯日志 / 监视）：帧轨迹、verdict 落盘与首帧不透明探针；不碰防闪判据。 */
internal class LockFlashDiagnostics(private val host: UnlockAccessibilityService) {
    private val TAG get() = UnlockAccessibilityService.TAG

    private var firstOpaqueProbeToken = 0

    private val lockOverlay: View? get() = host.lockOverlay
    private val lockContentView: FrameLayout? get() = host.lockContentView
    private val lockScrimView: View? get() = host.lockScrimView
    private val lockHomeIconView: HomeIconView? get() = host.lockHomeIconView
    private val mediaContainer: FrameLayout? get() = host.mediaContainer
    private val mediaCoverViews: Array<ImageView>? get() = host.mediaCoverViews
    private val activeCoverIndex: Int get() = host.activeCoverIndex
    private val mediaVideoView: android.view.TextureView? get() = host.mediaVideoView
    private val wakeCoverView: UnlockAccessibilityService.CrtWakeCoverView? get() = host.wakeCoverView
    private val currentClip: MediaClip? get() = host.currentClip
    private val wakeScreenOnUptime: Long get() = host.wakeScreenOnUptime
    private val serviceConnectUptime: Long get() = host.serviceConnectUptime

    private fun currentWakeBrightnessOverride(): Float = host.currentWakeBrightnessOverride()
    private fun backgroundLayerView(): View? = host.backgroundLayerView()

    // TEMP (1.5b 闪屏专项): per-frame trace of the composed lock layers. screenrecord runs at
    // ~36 fps and cannot catch a 33 ms black gap, so the service itself records what it put on
    // screen every frame. Removed once the "few black frames in the middle of a wake" is fixed.
    private var frameTraceToken = 0
    private fun traceAlpha(view: android.view.View?): String {
        if (view == null) return "-"
        return ((view.alpha * 100f).toInt() / 100f).toString()
    }

    internal fun startFrameTrace(tag: String, durationMs: Long = 3_400L) {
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

    internal fun flashNum(value: Float): String = ((value * 100f).toInt() / 100f).toString()

    internal fun dumpFlashHistory(history: ArrayDeque<String>) {
        for (line in history) Diag.i(TAG, line)
    }

    /** Keeps the last verdicts on disk. The user hand-tests the build with no adb attached, and the
     *  log ring buffer rotates long before he reports back; shared_prefs/flash_diag.xml survives, so
     *  the next session can read what his real presses scored. Text only - no layer is touched. */
    internal fun recordFlashVerdict(line: String) {
        // 1.9.7 (087): the user asked for the persisted diagnostics to follow the same switch.
        if (!Diag.enabled) return
        val prefs = host.getSharedPreferences("flash_diag", android.content.Context.MODE_PRIVATE)
        val kept = prefs.getString("cycles", "")?.split(';')?.filter { it.isNotBlank() } ?: emptyList()
        val next = (kept + line).takeLast(30)
        prefs.edit().putString("cycles", next.joinToString(";")).apply()
    }

    /** Last wakes in frame-level detail (about 40 coarse samples each). 1.5.10 keeps a ring of five
     *  so a second and third bad wake do not overwrite the one the user just saw; the timeline is
     *  what lets a reported flash be placed on the reveal curve after the fact. Text only - no layer
     *  is touched. */
    internal fun recordFlashTrace(payload: String) {
        if (!Diag.enabled) return
        val prefs = host.getSharedPreferences("flash_trace", android.content.Context.MODE_PRIVATE)
        val kept = prefs.getString("last", "")
            ?.split(FLASH_TRACE_SEPARATOR)
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        val next = (kept + payload).takeLast(FLASH_TRACE_KEEP)
        prefs.edit().putString("last", next.joinToString(FLASH_TRACE_SEPARATOR)).apply()
    }

    /** "i:<title>" for a still, "v:<title>" for a clip that has a video, so a trace line says what
     *  the panel was showing. Sanitised because ; and | are the field / entry separators. */
    internal fun traceClipLabel(): String {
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
    internal fun flashPainted(
        bg: Float, content: Float, media: Float, video: Float, scrim: Float, crtBlack: Float,
    ): Float = maxOf(bg, content, media, video) *
        (1f - scrim.coerceIn(0f, 1f)) * (1f - crtBlack.coerceIn(0f, 1f))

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

    internal fun startFirstOpaqueFrameProbe(source: String) {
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

}
