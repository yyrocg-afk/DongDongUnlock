package com.dongdong.unlock

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.view.View
import android.view.ViewGroup
import android.animation.ValueAnimator
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.dongdong.unlock.UnlockAccessibilityService.Companion.MEDIA_ROTATION_WATCHDOG_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.MEDIA_VIDEO_FADE_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.MEDIA_VIDEO_FIRST_FRAME_TIMEOUT_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.MEDIA_VIDEO_SCREEN_OFF_RELEASE_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.MEDIA_VIDEO_FADE_OUT_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.FAVORITE_HEART_COLOR
import com.dongdong.unlock.UnlockAccessibilityService.Companion.MEDIA_BACKDROP_ALPHA
import com.dongdong.unlock.UnlockAccessibilityService.Companion.MEDIA_BACKDROP_FADE_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.MEDIA_BRIGHTEN_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.MEDIA_DOTS_FADE_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.MEDIA_KEY_IDLE_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.MEDIA_SLEEP_TICK_MS
import com.dongdong.unlock.UnlockAccessibilityService.Companion.UNLOCK_MEDIA_FADE_MS
import java.util.Calendar
import java.util.Locale

/** 媒体屏保（轮播 / 封面 / Logo / 背景 / ExoPlayer / 安静时段 / 停机清理）；状态与 Handler 仍在服务里（纯搬家）。 */
internal class MediaScreensaverController(private val host: UnlockAccessibilityService) {
    private val TAG get() = UnlockAccessibilityService.TAG
    private val mainHandler get() = host.mainHandler
    private val lockCycleState get() = host.lockCycleState
    private val pressCounter get() = host.pressCounter
    private val unlockPending get() = host.unlockPending
    private val mediaDecoder get() = host.mediaDecoder
    private val mediaSleepTick get() = host.mediaSleepTick
    private val mediaVideoFirstFrameWatchdog get() = host.mediaVideoFirstFrameWatchdog
    private val releaseMediaVideoLater get() = host.releaseMediaVideoLater
    private val autoOffMediaScreensaver get() = host.autoOffMediaScreensaver
    private val dimMediaScreensaver get() = host.dimMediaScreensaver
    private val mediaDotsStep get() = host.mediaDotsStep
    private val mediaRotationWatchdog get() = host.mediaRotationWatchdog
    private val hideWallpaperUnderMedia get() = host.hideWallpaperUnderMedia
    private val pressDotsStep get() = host.pressDotsStep
    private val resumeMediaRotation get() = host.resumeMediaRotation
    private val finishLockReveal get() = host.finishLockReveal
    private val launchConfirmRun get() = host.launchConfirmRun
    private val launchSettleEnd get() = host.launchSettleEnd
    private val startMediaScreensaver get() = host.startMediaScreensaver
    private val mediaStartWatchdog get() = host.mediaStartWatchdog

    private var mediaPlayer: androidx.media3.exoplayer.ExoPlayer?
        get() = host.mediaPlayer
        set(value) { host.mediaPlayer = value }
    private var mediaActive: Boolean
        get() = host.mediaActive
        set(value) { host.mediaActive = value }
    private var mediaPresentationStarted: Boolean
        get() = host.mediaPresentationStarted
        set(value) { host.mediaPresentationStarted = value }
    private var mediaVideoPlaying: Boolean
        get() = host.mediaVideoPlaying
        set(value) { host.mediaVideoPlaying = value }
    private var mediaVolumeAnimator: android.animation.ValueAnimator?
        get() = host.mediaVolumeAnimator
        set(value) { host.mediaVolumeAnimator = value }
    private var mediaDimAnimator: android.animation.ValueAnimator?
        get() = host.mediaDimAnimator
        set(value) { host.mediaDimAnimator = value }
    private var mediaFadeToOffPending: Boolean
        get() = host.mediaFadeToOffPending
        set(value) { host.mediaFadeToOffPending = value }
    private var progressView: DotProgressView?
        get() = host.progressView
        set(value) { host.progressView = value }
    private var activeBackdropIndex: Int
        get() = host.activeBackdropIndex
        set(value) { host.activeBackdropIndex = value }
    private var rotationCursor: Int
        get() = host.rotationCursor
        set(value) { host.rotationCursor = value }
    private var mediaAutoOffScheduled: Boolean
        get() = host.mediaAutoOffScheduled
        set(value) { host.mediaAutoOffScheduled = value }
    private var mediaClips: List<MediaClip>
        get() = host.mediaClips
        set(value) { host.mediaClips = value }
    private var mediaDimmed: Boolean
        get() = host.mediaDimmed
        set(value) { host.mediaDimmed = value }
    private var pendingClipPresentation: (() -> Unit)?
        get() = host.pendingClipPresentation
        set(value) { host.pendingClipPresentation = value }
    private var activeInfoIndex: Int
        get() = host.activeInfoIndex
        set(value) { host.activeInfoIndex = value }
    private var activeLogoIndex: Int
        get() = host.activeLogoIndex
        set(value) { host.activeLogoIndex = value }
    private var box3dArt: CornerArt?
        get() = host.box3dArt
        set(value) { host.box3dArt = value }
    private var physicalArt: CornerArt?
        get() = host.physicalArt
        set(value) { host.physicalArt = value }
    private var mediaDecodeGeneration: Int
        get() = host.mediaDecodeGeneration
        set(value) { host.mediaDecodeGeneration = value }
    private var backdropBlurInstalled: Boolean
        get() = host.backdropBlurInstalled
        set(value) { host.backdropBlurInstalled = value }
    private var lockDetailView: FrameLayout?
        get() = host.lockDetailView
        set(value) { host.lockDetailView = value }
    private var lockStatusBarView: View?
        get() = host.lockStatusBarView
        set(value) { host.lockStatusBarView = value }
    private var mediaDotsCount: Int
        get() = host.mediaDotsCount
        set(value) { host.mediaDotsCount = value }
    private var mediaDotsShown: Boolean
        get() = host.mediaDotsShown
        set(value) { host.mediaDotsShown = value }
    private var pressDotsCount: Int
        get() = host.pressDotsCount
        set(value) { host.pressDotsCount = value }
    private var pressDotsShown: Boolean
        get() = host.pressDotsShown
        set(value) { host.pressDotsShown = value }
    private var presentedClip: MediaClip?
        get() = host.presentedClip
        set(value) { host.presentedClip = value }
    private var rotationOrder: List<MediaClip>?
        get() = host.rotationOrder
        set(value) { host.rotationOrder = value }
    private var rotationOrderSource: List<MediaClip>?
        get() = host.rotationOrderSource
        set(value) { host.rotationOrderSource = value }
    private var videoScaleFit: Boolean
        get() = host.videoScaleFit
        set(value) { host.videoScaleFit = value }
    private var videoScaleHeight: Int
        get() = host.videoScaleHeight
        set(value) { host.videoScaleHeight = value }
    private var videoScaleSourceHeight: Int
        get() = host.videoScaleSourceHeight
        set(value) { host.videoScaleSourceHeight = value }
    private var videoScaleSourceWidth: Int
        get() = host.videoScaleSourceWidth
        set(value) { host.videoScaleSourceWidth = value }
    private var videoScaleWidth: Int
        get() = host.videoScaleWidth
        set(value) { host.videoScaleWidth = value }
    private var bucketClips: List<MediaClip>?
        get() = host.bucketClips
        set(value) { host.bucketClips = value }
    private var bucketClipsSource: List<MediaClip>?
        get() = host.bucketClipsSource
        set(value) { host.bucketClipsSource = value }
    private var footageClips: List<MediaClip>?
        get() = host.footageClips
        set(value) { host.footageClips = value }
    private var footageClipsSource: List<MediaClip>?
        get() = host.footageClipsSource
        set(value) { host.footageClipsSource = value }
    private var deferMediaVideoRelease: Boolean
        get() = host.deferMediaVideoRelease
        set(value) { host.deferMediaVideoRelease = value }
    private var lockHintView: TextView?
        get() = host.lockHintView
        set(value) { host.lockHintView = value }
    private var lockSwipeHintView: TextView?
        get() = host.lockSwipeHintView
        set(value) { host.lockSwipeHintView = value }
    private var mediaBackdropViews: Array<ImageView>?
        get() = host.mediaBackdropViews
        set(value) { host.mediaBackdropViews = value }
    private var mediaInfoViews: Array<TextView>?
        get() = host.mediaInfoViews
        set(value) { host.mediaInfoViews = value }
    private var mediaLogoViews: Array<CornerArtView>?
        get() = host.mediaLogoViews
        set(value) { host.mediaLogoViews = value }
    private var mediaSleepAnchorAt: Long
        get() = host.mediaSleepAnchorAt
        set(value) { host.mediaSleepAnchorAt = value }
    private var mediaDimApplied: Boolean
        get() = host.mediaDimApplied
        set(value) { host.mediaDimApplied = value }
    private var mediaVideoSurfaceDirty: Boolean
        get() = host.mediaVideoSurfaceDirty
        set(value) { host.mediaVideoSurfaceDirty = value }
    private var platformClips: List<MediaClip>?
        get() = host.platformClips
        set(value) { host.platformClips = value }
    private var platformClipsFilter: Set<String>?
        get() = host.platformClipsFilter
        set(value) { host.platformClipsFilter = value }
    private var platformClipsSource: List<MediaClip>?
        get() = host.platformClipsSource
        set(value) { host.platformClipsSource = value }
    private var revealTimelineAnimator: android.animation.ValueAnimator?
        get() = host.revealTimelineAnimator
        set(value) { host.revealTimelineAnimator = value }
    private var lockBackgroundImageView: ImageView?
        get() = host.lockBackgroundImageView
        set(value) { host.lockBackgroundImageView = value }
    private var lockRevealInProgress: Boolean
        get() = host.lockRevealInProgress
        set(value) { host.lockRevealInProgress = value }
    private var mediaClipIndex: Int
        get() = host.mediaClipIndex
        set(value) { host.mediaClipIndex = value }
    private var mediaScanlineView: View?
        get() = host.mediaScanlineView
        set(value) { host.mediaScanlineView = value }
    private var pendingLaunchClip: MediaClip?
        get() = host.pendingLaunchClip
        set(value) { host.pendingLaunchClip = value }
    private var startTripleClipId: String?
        get() = host.startTripleClipId
        set(value) { host.startTripleClipId = value }
    private var wakeBrightnessHeld: Boolean
        get() = host.wakeBrightnessHeld
        set(value) { host.wakeBrightnessHeld = value }
    private var launchSettleUntil: Long
        get() = host.launchSettleUntil
        set(value) { host.launchSettleUntil = value }
    private var launchHoldPending: Boolean
        get() = host.launchHoldPending
        set(value) { host.launchHoldPending = value }
    private var infoClip: MediaClip?
        get() = host.infoClip
        set(value) { host.infoClip = value }
    private var currentClip: MediaClip?
        get() = host.currentClip
        set(value) { host.currentClip = value }
    private var mediaContainer: FrameLayout?
        get() = host.mediaContainer
        set(value) { host.mediaContainer = value }
    private var mediaCoverViews: Array<ImageView>?
        get() = host.mediaCoverViews
        set(value) { host.mediaCoverViews = value }
    private var activeCoverIndex: Int
        get() = host.activeCoverIndex
        set(value) { host.activeCoverIndex = value }
    private var mediaVideoView: android.view.TextureView?
        get() = host.mediaVideoView
        set(value) { host.mediaVideoView = value }
    private var lockScrimView: View?
        get() = host.lockScrimView
        set(value) { host.lockScrimView = value }
    private var lockContentView: FrameLayout?
        get() = host.lockContentView
        set(value) { host.lockContentView = value }
    private var lockHomeIconView: HomeIconView?
        get() = host.lockHomeIconView
        set(value) { host.lockHomeIconView = value }
    private var mediaClipsCache: List<MediaClip>?
        get() = host.mediaClipsCache
        set(value) { host.mediaClipsCache = value }
    private var mediaClipsCacheRoot: String?
        get() = host.mediaClipsCacheRoot
        set(value) { host.mediaClipsCacheRoot = value }

    private fun dp(value: Int): Int = host.dp(value)
    private fun flashNum(value: Float): String = host.flashNum(value)
    private fun isScreenInteractive(): Boolean = host.isScreenInteractive()
    private fun scheduleAdvance(delayMs: Long) = host.scheduleAdvance(delayMs)
    private fun cancelAdvance() = host.cancelAdvance()
    private fun ensureMediaViews(): Boolean = host.ensureMediaViews()
    private fun setWakeWindowsBrightness(brightness: Float) = host.setWakeWindowsBrightness(brightness)
    private fun renderMediaDots(count: Int) = host.renderMediaDots(count)
    private fun setBackgroundLayerAlpha(alpha: Float) = host.setBackgroundLayerAlpha(alpha)
    private fun cancelAutoScreenOff() = host.cancelAutoScreenOff()
    private fun crossFadeWallpaperOut(durationMs: Long) = host.crossFadeWallpaperOut(durationMs)
    private fun hideLockNotice() = host.hideLockNotice()
    private fun presentPendingClip(): Boolean = host.presentPendingClip()
    private fun startFlashGuard(tag: String, durationMs: Long) = host.startFlashGuard(tag, durationMs)
    private fun startFrameTrace(tag: String, durationMs: Long) = host.startFrameTrace(tag, durationMs)
    private fun updateStartHint(show: Boolean) = host.updateStartHint(show)
    private fun refreshLaunchVisual() = host.refreshLaunchVisual()
    private fun clipSummary(clips: List<MediaClip>): String = host.clipSummary(clips)
    private fun prewarmMediaClips(settings: MediaScreensaverSettings) = host.prewarmMediaClips(settings)

    internal fun mediaLayoutParams(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )

    internal fun startMediaPlayback() {
        Diag.i(TAG, "media| start active=" + mediaActive + " locked=" + lockCycleState.isLocked +
            " pending=" + unlockPending + " interactive=" + isScreenInteractive())
        if (mediaActive) return
        if (!lockCycleState.isLocked || unlockPending || !isScreenInteractive()) return
        val settings = MediaScreensaverSettingsStore.load(host)
        if (!settings.enabled || !MediaStorageAccess.hasAccess(host)) {
            Diag.i(TAG, "media| start blocked enabled=" + settings.enabled +
                " access=" + MediaStorageAccess.hasAccess(host))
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

    internal fun showNextMediaClip(settings: MediaScreensaverSettings) {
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

    internal fun showMediaInfo(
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
        val builder = SpannableStringBuilder(MediaLibrary.platformLabel(host, clip.system).uppercase(Locale.US))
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
            builder.append(if (MediaFavorites.isFavorite(host, clip)) "\u2665" else "\u2661")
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

    internal fun noteMediaKeyPress() {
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
    internal fun noteWallpaperKeyPress() {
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
        scheduleMediaAutoOff(MediaScreensaverSettingsStore.load(host))
    }

    internal fun fadeMediaDotsOut() {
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

    internal fun fadeOutMediaForUnlock() {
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
    internal fun resetVideoScaleCache() {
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
    internal fun applyVideoScale(view: android.view.TextureView) {
        val player = mediaPlayer ?: return
        val video = player.videoSize
        val width = view.width
        val height = view.height
        if (video.width <= 0 || video.height <= 0 || width <= 0 || height <= 0) return
        val fit = MediaScreensaverSettingsStore.load(host).fitVideo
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
            val created = androidx.media3.exoplayer.ExoPlayer.Builder(host).build()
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
                        MediaScreensaverSettingsStore.load(host).coverSeconds * 1000L,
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
    internal fun fadeOutMediaAudio(durationMs: Long = MEDIA_VIDEO_FADE_OUT_MS) {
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
        val audio = host.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return false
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
        val settings = MediaScreensaverSettingsStore.load(host)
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
        val settings = MediaScreensaverSettingsStore.load(host)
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

    internal fun stopMediaVideo() {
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

    internal fun stopMediaScreensaver(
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

}
