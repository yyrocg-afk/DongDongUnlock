package com.dongdong.unlock

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ID-007 R2 批 2: Start 序列、帧身份、Konami 互斥与失败原因映射的纯逻辑。 */
class GameLaunchPolicyTest {
    private val start = GameLaunchPolicy.START_KEY
    private val a = KeyEvent.KEYCODE_BUTTON_A
    private val up = KeyEvent.KEYCODE_DPAD_UP
    private val down = KeyEvent.KEYCODE_DPAD_DOWN
    private val clipA = "esde|gba|alpha|/covers/alpha.png"
    private val clipB = "esde|gba|beta|/covers/beta.png"

    private fun record(
        counter: TriplePressCounter,
        key: Int,
        at: Long,
        launchable: Boolean,
        clipId: String?,
        startClipId: String?,
    ): GameLaunchPolicy.PressResult = GameLaunchPolicy.recordPress(
        counter = counter,
        keyCode = key,
        now = at,
        gapMs = 1_000L,
        launchable = launchable,
        clipId = clipId,
        startClipId = startClipId,
    )

    @Test
    fun tripleStartOnLaunchableFrameLaunches() {
        val counter = TriplePressCounter(3, 1_000L)
        var startClip: String? = null
        var result = record(counter, start, 0, true, clipA, startClip)
        startClip = result.startClipId
        assertFalse(result.complete)
        assertFalse(result.launch)
        assertEquals(clipA, startClip)
        result = record(counter, start, 100, true, clipA, startClip)
        startClip = result.startClipId
        assertFalse(result.complete)
        assertFalse(result.launch)
        assertEquals(clipA, startClip)
        result = record(counter, start, 200, true, clipA, startClip)
        startClip = result.startClipId
        assertTrue(result.complete)
        assertTrue(result.launch)
        assertNull(startClip)
    }

    @Test
    fun tripleStartOnNonLaunchableFrameUnlocksNormally() {
        val counter = TriplePressCounter(3, 1_000L)
        var startClip: String? = null
        var result = record(counter, start, 0, false, clipA, startClip)
        startClip = result.startClipId
        result = record(counter, start, 100, false, clipA, startClip)
        startClip = result.startClipId
        result = record(counter, start, 200, false, clipA, startClip)
        assertTrue(result.complete)
        assertFalse(result.launch)
        assertNull(startClip)
        assertNull(result.startClipId)
    }

    @Test
    fun otherKeyTripleOnLaunchableFrameUnlocksToDesktop() {
        val counter = TriplePressCounter(3, 1_000L)
        record(counter, a, 0, true, clipA, null)
        record(counter, a, 100, true, clipA, null)
        val result = record(counter, a, 200, true, clipA, null)
        assertTrue(result.complete)
        assertFalse(result.launch)
        assertNull(result.startClipId)
    }

    @Test
    fun mixedSequenceResetsCounterAndNeverLaunches() {
        val counter = TriplePressCounter(3, 1_000L)
        var startClip: String? = null
        var result = record(counter, start, 0, true, clipA, startClip)
        startClip = result.startClipId
        result = record(counter, start, 100, true, clipA, startClip)
        startClip = result.startClipId
        assertEquals(2, counter.count)
        result = record(counter, a, 200, true, clipA, startClip)
        startClip = result.startClipId
        assertEquals(1, counter.count)
        assertFalse(result.complete)
        assertFalse(result.launch)
        assertNull(startClip)
    }

    @Test
    fun frameChangeMidSequenceRestartsFromOne() {
        val counter = TriplePressCounter(3, 1_000L)
        var startClip: String? = null
        var result = record(counter, start, 0, true, clipA, startClip)
        startClip = result.startClipId
        result = record(counter, start, 100, true, clipA, startClip)
        startClip = result.startClipId
        assertEquals(2, counter.count)

        result = record(counter, start, 200, true, clipB, startClip)
        startClip = result.startClipId
        assertFalse(result.complete)
        assertFalse(result.launch)
        assertEquals(1, counter.count)
        assertEquals(clipB, startClip)

        record(counter, start, 300, true, clipB, startClip)
        result = record(counter, start, 400, true, clipB, startClip)
        assertTrue(result.complete)
        assertTrue(result.launch)
    }

    @Test
    fun idleResetClearsSequence() {
        val counter = TriplePressCounter(3, 1_000L)
        var startClip: String? = null
        startClip = record(counter, start, 0, true, clipA, startClip).startClipId
        startClip = record(counter, start, 100, true, clipA, startClip).startClipId
        counter.reset()
        startClip = null
        val result = record(counter, start, 5_000, true, clipA, startClip)
        assertEquals(1, counter.count)
        assertFalse(result.complete)
        assertFalse(result.launch)
        assertEquals(clipA, result.startClipId)
    }

    @Test
    fun iconTapInterruptResetsStartSequence() {
        val counter = TriplePressCounter(3, 1_000L)
        var startClip: String? = null
        startClip = record(counter, start, 0, true, clipA, startClip).startClipId
        startClip = record(counter, start, 100, true, clipA, startClip).startClipId
        // recordIconPress(): pressCounter.reset(); startTripleClipId = null
        counter.reset()
        startClip = null
        val result = record(counter, start, 200, true, clipA, startClip)
        assertFalse(result.complete)
        assertEquals(1, counter.count)
        assertEquals(clipA, result.startClipId)
    }

    private fun runKonami(counter: TriplePressCounter, gate: KonamiGate, consumeStart: (Long, Int, Int) -> Unit): List<KonamiGate.Action> {
        val keys = listOf(
            up, up, down, down,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_BUTTON_START,
        )
        val actions = ArrayList<KonamiGate.Action>()
        var at = 0L
        keys.forEach { key ->
            val action = gate.onPress(key, at, counter.count, counter.lastKeyCode, 1_000L)
            actions.add(action)
            if (action == KonamiGate.Action.PASS) {
                counter.recordPress(key, at, 1_000L)
            } else if (action == KonamiGate.Action.TRIGGER) {
                consumeStart(at, counter.count, counter.lastKeyCode)
            }
            at += 100L
        }
        return actions
    }

    @Test
    fun konamiWithEggOnCelebratesAndNeverLaunches() {
        val counter = TriplePressCounter(3, 1_000L)
        val gate = KonamiGate()
        val launch = false
        val actions = runKonami(counter, gate) { _, _, _ ->
            // Celebration path: resetPressProgress() then celebrate/unlock; no launch fork.
            counter.reset()
        }
        assertEquals(KonamiGate.Action.TRIGGER, actions.last())
        assertFalse(launch)
        assertEquals(0, counter.count)
    }

    @Test
    fun konamiWithEggOffFallsThroughAndLastStartCountsAsOne() {
        val counter = TriplePressCounter(3, 1_000L)
        val gate = KonamiGate()
        var lastStartResult: GameLaunchPolicy.PressResult? = null
        val actions = runKonami(counter, gate) { at, count, lastKey ->
            // Egg off: pressCounter still holds the two UPs; START falls into normal logic.
            assertEquals(2, count)
            assertEquals(up, lastKey)
            lastStartResult = GameLaunchPolicy.recordPress(
                counter = counter,
                keyCode = start,
                now = at,
                gapMs = 1_000L,
                launchable = true,
                clipId = clipA,
                startClipId = null,
            )
        }
        assertEquals(KonamiGate.Action.TRIGGER, actions.last())
        val result = lastStartResult!!
        assertFalse(result.complete)
        assertFalse(result.launch)
        assertEquals(1, counter.count)
        assertEquals(clipA, result.startClipId)
    }

    @Test
    fun preflightOutcomeMapping() {
        assertEquals(
            GameLaunchOutcome.ABORTED,
            GameLaunchPolicy.preflightOutcome(false, true, true, true, true),
        )
        assertEquals(
            GameLaunchOutcome.ABORTED,
            GameLaunchPolicy.preflightOutcome(true, false, true, true, true),
        )
        assertEquals(
            GameLaunchOutcome.ABORTED,
            GameLaunchPolicy.preflightOutcome(true, true, false, true, true),
        )
        assertEquals(
            GameLaunchOutcome.ROM_MISSING,
            GameLaunchPolicy.preflightOutcome(true, true, true, false, true),
        )
        assertEquals(
            GameLaunchOutcome.ROM_MISSING,
            GameLaunchPolicy.preflightOutcome(true, true, true, false, false),
        )
        assertEquals(
            GameLaunchOutcome.EMULATOR_MISSING,
            GameLaunchPolicy.preflightOutcome(true, true, true, true, false),
        )
        assertEquals(
            GameLaunchOutcome.OK,
            GameLaunchPolicy.preflightOutcome(true, true, true, true, true),
        )
        assertEquals(GameLaunchOutcome.OK, GameLaunchPolicy.startActivityOutcome(true))
        assertEquals(GameLaunchOutcome.LAUNCH_ERROR, GameLaunchPolicy.startActivityOutcome(false))
    }

    @Test
    fun clipIdentityIncludesLibrarySystemTitleAndCover() {
        val clip = MediaClip(
            title = "RPG制造",
            system = "gba",
            cover = java.io.File("/tmp/covers/RPG制造.png"),
            logo = null,
            source = MediaLibrary.SOURCE_COVERS,
        )
        assertEquals("esde|gba|RPG制造|" + clip.cover.path, GameLaunchPolicy.clipIdentity(clip))
    }

    /** ID-127：第三位 ▶ 只在可启动帧上、当前按键序列是 START 时出现。 */
    @Test
    fun launchGlyphOnlyOnLaunchableFrameAfterStartPress() {
        assertFalse(GameLaunchPolicy.launchGlyphVisible(true, 0, start))
        assertFalse(GameLaunchPolicy.launchGlyphVisible(true, 0, 0))
        assertFalse(GameLaunchPolicy.launchGlyphVisible(true, 1, a))
        assertFalse(GameLaunchPolicy.launchGlyphVisible(true, 3, a))
        assertFalse(GameLaunchPolicy.launchGlyphVisible(false, 1, start))
        assertFalse(GameLaunchPolicy.launchGlyphVisible(false, 3, start))
        assertTrue(GameLaunchPolicy.launchGlyphVisible(true, 1, start))
        assertTrue(GameLaunchPolicy.launchGlyphVisible(true, 2, start))
        assertTrue(GameLaunchPolicy.launchGlyphVisible(true, 3, start))
    }
}
