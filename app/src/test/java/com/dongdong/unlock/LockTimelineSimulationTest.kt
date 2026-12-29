package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.PriorityQueue

/**
 * ID-144：锁屏服务时序的纯逻辑 JVM 模拟。
 *
 * 选型 a（纯逻辑模型）：`UnlockAccessibilityService` 依赖 View / WindowManager / Handler /
 * SharedPreferences，面无桩成本高；这里用虚拟时钟驱动一个与 `UnlockAccessibilityService`
 * 同构的状态机（服务连接、SCREEN_OFF/ON、三击解锁 150ms 延迟 + 150ms 淡出、260ms 黑场保持、
 * 220ms 内容淡入、450ms 幕布开启、图标帧预建），复用生产纯逻辑 `LockCycleState`、
 * `UnlockFadeGuard`、`TriplePressCounter` 与同一组时间常量。不依赖真实时间，纯 JVM、毫秒级。
 *
 * 每个时间步都检查「无可见泄露不变量」：当面板点亮且服务已连接、屏幕应保持锁屏时，
 * 屏幕顶层必须是不透明黑幕，或（幕布开启过程中）内容已完整不透明，或（淡出进行中）带不透明底的
 * 正常解锁淡出，或（已完成用户解锁后）合法的底层页面；任何「窗口可透视且无压顶黑底」都会记入
 * violations。
 *
 * 局限：模拟不能替代真机逐帧（Android View/WindowManager/SurfaceFlinger 实际时序由
 * tests/flashmatrix.sh 覆盖），两者互补。
 *
 * WO-07 增补：淡出拆「可中止段 100ms（1.0→0.5）+ 提交后收尾段 50ms（0.5→0）」（合计观感
 * 不变）；迟到 SCREEN_OFF（面板已亮）跳过、已稳定锁屏上的重复 SCREEN_ON 跳过；三击进行中
 * 延迟强制揭盖；连接时屏幕已亮且键卫在显则抢先布防。背景图退避重试状态机见
 * BackgroundLoadRetryPolicyTest（纯逻辑 JVM 测试）。
 */
class LockTimelineSimulationTest {

    @Test
    fun fadePhaseMatrix_crossedWithSleepAndWake_hasNoVisibleLeak() {
        var offset = 0L
        while (offset <= 600L) {
            val sim = settledLockedSim()
            val third = sim.pressTriple()
            sim.runTo(third + offset)
            sim.sleepNow()
            sim.runTo(third + offset + 20)
            // WO-07 4.2：淡出拆成可中止段（1.0→FLOOR，100ms）与提交后收尾段（FLOOR→0，50ms），
            // 解锁提交点随之移到可中止段末尾（旧版是整段 150ms 淡出结束）。提交前遭遇休眠仍必须
            // 中止回锁；提交后的收尾段属「finish 先于 sleep」，下方完整不变量照常检查。
            if (offset < FADE_DELAY_MS + FADE_ABORT_MS) {
                assertFalse("offset=$offset 暗态期间不得完成解锁", sim.unlockedByUser)
                assertTrue("offset=$offset 暗态期间仍应锁定", sim.cycle.isLocked)
                assertTrue("offset=$offset 暗态期间不应再 pending", !sim.unlockPending)
            }
            sim.runTo(third + offset + 500)
            sim.wakeNow()
            sim.runTo(sim.now + 1300)
            assertTrue("offset=$offset violations=${sim.violations}", sim.violations.isEmpty())
            sim.assertLockVisibleOnScreen("d=$offset 后休眠 0.5s 再唤醒")
            offset += 20
        }
    }

    @Test
    fun shortOffDuringFadeMatrix_hasNoVisibleLeak() {
        for (off in longArrayOf(5L, 20L, 60L)) {
            var offset = 0L
            while (offset <= 600L) {
                val sim = settledLockedSim()
                val third = sim.pressTriple()
                sim.runTo(third + offset)
                sim.sleepNow()
                sim.runTo(third + offset + off)
                sim.wakeNow()
                sim.runTo(sim.now + 1300)
                assertTrue("off=$off offset=$offset violations=${sim.violations}", sim.violations.isEmpty())
                sim.assertLockVisibleOnScreen("off=${off}ms d=$offset")
                offset += 20
            }
        }
    }

    @Test
    fun resleepWithinHalfSecondAfterWake_hasNoVisibleLeak() {
        for (x in longArrayOf(0L, 50L, 100L, 150L, 200L, 250L, 300L, 350L, 400L, 450L, 500L)) {
            val sim = settledLockedSim()
            sim.sleepNow()
            sim.runTo(sim.now + 300)
            sim.wakeNow()
            sim.runTo(sim.now + x)
            sim.sleepNow()
            sim.runTo(sim.now + 500)
            sim.wakeNow()
            sim.runTo(sim.now + 1300)
            assertTrue("x=$x violations=${sim.violations}", sim.violations.isEmpty())
            sim.assertLockVisibleOnScreen("唤醒后 ${x}ms 再休眠")
        }
    }

    @Test
    fun repeatedWakeupsAndRevealInterruptions_hasNoVisibleLeak() {
        // 6 连发 WAKEUP（重复 SCREEN_ON 去重：只有最后一个 reveal 生效）
        val a = settledLockedSim()
        a.sleepNow()
        a.runTo(a.now + 300)
        a.wakeNow()
        repeat(5) {
            a.runTo(a.now + 10)
            a.broadcastScreenOn()
        }
        a.runTo(a.now + 1300)
        // 入场一次（settledLockedSim）+ 本次唤醒一次；6 连发不重启入场
        assertEquals(2, a.revealStarts)
        assertTrue(a.violations.toString(), a.violations.isEmpty())
        a.assertLockVisibleOnScreen("6 连发 WAKEUP")

        // 入场打断：内容淡入期 / 幕布开启期再来 SCREEN_ON，必须重新压黑再入场
        val b = settledLockedSim()
        b.sleepNow()
        b.runTo(b.now + 300)
        b.wakeNow()
        b.runTo(b.now + 150)
        repeat(3) {
            b.runTo(b.now + 15)
            b.broadcastScreenOn()
        }
        b.runTo(b.now + 300)
        repeat(2) {
            b.runTo(b.now + 15)
            b.broadcastScreenOn()
        }
        b.runTo(b.now + 1500)
        assertTrue(b.violations.toString(), b.violations.isEmpty())
        b.assertLockVisibleOnScreen("入场打断后")
        // 首轮 + 6 连发后 1 次 + 打断后 1 次
        assertEquals(3, b.revealStarts)
    }

    @Test
    fun lateServiceBind_andDarkEnable_hasNoVisibleLeak() {
        // SCREEN_OFF / SCREEN_ON 早于服务连接（接收器未注册，事件丢失）；连接发生在亮屏态：
        // WO-02 阶段 A 起无键卫的亮屏绑定同样立刻走 connect_awake 抢先布防（S5 场景一
        // off0.005/off0.15 同型：连接时屏幕刚亮、系统 ON 广播还没送到），不再等迟到的广播
        val a = LockTimelineSim()
        a.panelOn()
        a.broadcastScreenOff()
        a.broadcastScreenOn()
        a.runTo(100)
        a.connect()
        assertTrue("亮屏连接应立即布防（无键卫）", a.cycle.isLocked)
        assertTrue("连接后的首轮布防应标记 coldWake", a.coldWakeObserved)
        a.runTo(a.now + 1300)
        assertTrue(a.violations.toString(), a.violations.isEmpty())
        a.assertLockVisibleOnScreen("亮屏连接 connect_awake 后")
        a.sleepNow()
        a.runTo(a.now + 300)
        a.wakeNow()
        a.runTo(a.now + 1300)
        assertTrue(a.violations.toString(), a.violations.isEmpty())
        a.assertLockVisibleOnScreen("亮屏连接后下一轮休眠唤醒")

        // 熄屏期启用（暗态绑定）：连接发生在熄屏期；SCREEN_OFF 广播可能已错过或连接后才到
        for (broadcastOffAfterConnect in booleanArrayOf(false, true)) {
            val b = LockTimelineSim()
            b.panelOff()
            b.broadcastScreenOff()
            b.connect()
            b.runTo(b.now + 50)
            if (broadcastOffAfterConnect) {
                b.broadcastScreenOff()
                assertTrue(b.cycle.isLocked)
                assertTrue(b.iconPreparedForWake)
            }
            b.runTo(b.now + 700)
            b.wakeNow()
            b.runTo(b.now + 1300)
            assertTrue("dark offBroadcast=$broadcastOffAfterConnect ${b.violations}", b.violations.isEmpty())
            b.assertLockVisibleOnScreen("熄屏期启用（暗态补广播=$broadcastOffAfterConnect）")
        }
    }

    @Test
    fun coldBindMatrix_dxOff_hasNoVisibleLeak() {
        val ds = longArrayOf(0, 50, 100, 200, 400, 800)
        val offs = longArrayOf(50, 150, 300, 1000)
        for (d in ds) {
            for (off in offs) {
                val sim = LockTimelineSim()
                sim.panelOn()
                sim.connect()
                sim.runTo(d)
                sim.sleepNow()
                sim.runTo(sim.now + off)
                sim.wakeNow()
                sim.runTo(sim.now + 1300)
                assertTrue("d=$d off=$off violations=${sim.violations}", sim.violations.isEmpty())
                sim.assertLockVisibleOnScreen("冷进程 d=$d off=$off")
            }
        }

        // 绑定晚于唤醒（WO-02 阶段 A 的 S5 off0.005/off0.15 同型：连接时屏幕刚亮、ON 广播
        // 还没送到）：无键卫也立刻 connect_awake 抢先布防，不再等迟到的 ON 广播
        val late = LockTimelineSim()
        late.panelOn()
        late.runTo(50)
        late.sleepNow()
        late.runTo(late.now + 80)
        late.wakeNow()
        late.connect()
        assertTrue("亮屏 connect 应立即布防", late.cycle.isLocked)
        late.runTo(late.now + 1300)
        assertTrue(late.violations.toString(), late.violations.isEmpty())
        late.assertLockVisibleOnScreen("唤醒后绑定的 connect_awake")
        late.sleepNow()
        late.runTo(late.now + 300)
        late.wakeNow()
        late.runTo(late.now + 1300)
        assertTrue(late.violations.toString(), late.violations.isEmpty())
        late.assertLockVisibleOnScreen("唤醒后绑定再真休眠唤醒")
    }

    @Test
    fun cancelMidFade_doesNotFinishOrHide_andRestoresOpaqueLock() {
        val sim = settledLockedSim()
        val third = sim.pressTriple()
        sim.runTo(third + FADE_DELAY_MS + 60)
        assertTrue(sim.fadeActive)
        assertTrue("淡出中窗口应已开始透明", sim.windowAlpha < 1f)
        sim.cancelPendingUnlock()
        assertEquals("取消回调不得触发 finishUnlock", 0, sim.finishUnlockCount)
        assertEquals("取消回调不得 hide", 0, sim.hideLockOverlayCount)
        assertEquals("取消后必须恢复不透明", 1f, sim.windowAlpha, 0f)
        assertTrue(sim.cycle.isLocked)
        assertTrue(sim.contentReady)
        sim.runTo(sim.now + 600)
        assertEquals("旧动画的代际回调不得在之后触发 finish", 0, sim.finishUnlockCount)
        assertEquals(0, sim.hideLockOverlayCount)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("取消淡出后")
    }

    @Test
    fun wakeDuringFade_cancelsStaleFade_andResetsBeforeReveal() {
        val sim = settledLockedSim()
        val third = sim.pressTriple()
        sim.runTo(third + FADE_DELAY_MS + 60)
        assertTrue(sim.fadeActive)
        sim.panelOff()
        sim.runTo(sim.now + 20)
        val opStart = sim.opLog.size
        sim.wakeNow()
        sim.runTo(sim.now + 1300)
        assertEquals("唤醒打断淡出不得完成解锁", 0, sim.finishUnlockCount)
        assertEquals(0, sim.hideLockOverlayCount)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("唤醒打断淡出后")
        val ops = sim.opLog.subList(opStart, sim.opLog.size).map { it.substringAfter(':') }
        val iHide = ops.indexOfFirst { it == "reset_hide_window" }
        val iBlack = ops.indexOfFirst { it == "blackout_frame" }
        val iShow = ops.indexOfFirst { it == "reset_show_window" }
        val iCover = ops.indexOfFirst { it == "reset_cover_black" }
        val iReveal = ops.indexOfFirst { it == "reveal_after_black" }
        assertTrue(
            "复位必须先于可见：ops=$ops",
            iHide >= 0 && iBlack > iHide && iShow > iBlack && iCover > iShow && iReveal > iCover,
        )
    }

    @Test
    fun normalUnlock_keepsOpaqueBackdropUntilHide_andReleasesCoverAfterWindowTransparent() {
        val sim = settledLockedSim()
        val third = sim.pressTriple()
        sim.runTo(third + FADE_DELAY_MS + FADE_MS + 100)
        assertTrue(sim.unlockedByUser)
        assertFalse(sim.cycle.isLocked)
        assertEquals(1, sim.finishUnlockCount)
        assertEquals(1, sim.hideLockOverlayCount)
        assertEquals(Cover.NONE, sim.cover)
        assertEquals(0f, sim.windowAlpha, 0f)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        assertFalse(sim.violations.any { it.contains("fade_without_opaque_backdrop") })
        // 「不透明底保持到窗口移除」：先让窗口透明、再释放压顶遮盖
        val lastHideWindow = sim.opLog.indexOfLast { it.endsWith(":hide_window_alpha_0") }
        val releaseCover = sim.opLog.indexOfFirst { it.endsWith(":hide_release_cover") }
        assertTrue("lastHideWindow=$lastHideWindow releaseCover=$releaseCover", lastHideWindow in 0 until releaseCover)
        // hide 后无残留 / 重复 hide
        sim.runTo(sim.now + 800)
        assertEquals(1, sim.hideLockOverlayCount)
        assertEquals(Cover.NONE, sim.cover)
    }

    @Test
    fun newGenerationAfterCancel_isIndependent_andOldEndIsIgnored() {
        val sim = settledLockedSim()
        val first = sim.pressTriple()
        sim.runTo(first + FADE_DELAY_MS + 40)
        sim.cancelPendingUnlock()
        assertEquals(0, sim.finishUnlockCount)
        sim.runTo(sim.now + 30)
        val second = sim.pressTriple()
        sim.runTo(second + FADE_DELAY_MS + FADE_MS + 100)
        assertEquals("只应完成一次解锁", 1, sim.finishUnlockCount)
        assertEquals(1, sim.hideLockOverlayCount)
        assertTrue(sim.unlockedByUser)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
    }

    @Test
    fun unsafeVariantsAreDetectedByTheInvariants() {
        // A. 淡出一开始就把不透明底拿掉（Kpalock 式「浮层还在但可透视」）
        val a = settledLockedSim()
        a.buggyDropBackdropOnFade = true
        val ta = a.pressTriple()
        a.runTo(ta + FADE_DELAY_MS + FADE_MS + 100)
        assertTrue(
            "应检出 fade_without_opaque_backdrop：${a.violations}",
            a.violations.any { it.contains("fade_without_opaque_backdrop") },
        )

        // B. 取消/作废旧代际的结束回调仍触发 finishUnlock / hide
        val b = settledLockedSim()
        b.buggyStaleCancelFinishesUnlock = true
        val tb = b.pressTriple()
        b.runTo(tb + FADE_DELAY_MS + 60)
        b.cancelPendingUnlock()
        assertTrue("旧回调触发的 finishUnlock 应被计数检出", b.finishUnlockCount > 0)

        // C. 内容还没淡入完就把幕布打开（开在不完整画面上）
        val c = LockTimelineSim()
        c.panelOn()
        c.connect()
        c.runTo(20)
        c.sleepNow()
        c.runTo(320)
        c.buggyRevealIncompleteContent = true
        c.wakeNow()
        c.runTo(c.now + 1200)
        assertTrue(
            "应检出 cover_open_over_incomplete_content：${c.violations}",
            c.violations.any { it.contains("cover_open_over_incomplete_content") },
        )
    }

    // ---- WO-04 缺口1：淡出结束时 interactive=true，但解锁窗口内曾断过电（S2b d=0.12/0.38 类） ----

    @Test
    fun panelDarkDuringFadeAndRelitAtFadeEnd_abortsUnlockAndKeepsOpaqueLock() {
        val sim = settledLockedSim()
        val third = sim.pressTriple()
        // 淡出进行到一半（面板仍亮）→ 物理断电，但 ACTION_SCREEN_OFF 广播迟到未投递
        sim.runTo(third + FADE_DELAY_MS + 60)
        assertTrue(sim.fadeActive)
        assertEquals(1, sim.fadeStarts)
        assertTrue("淡出中窗口 alpha 应已下降: ${sim.windowAlpha}", sim.windowAlpha < 1f)
        sim.panelOff()
        sim.runTo(sim.now + 12)
        // 快速回亮：淡出结束当刻 isScreenInteractive() == true，但解锁窗口内断过电
        sim.panelOn()
        sim.runTo(third + FADE_DELAY_MS + FADE_MS + 40)
        assertTrue(sim.interactive)
        assertEquals("断电过的解锁不得完成正常解锁", 0, sim.finishUnlockCount)
        assertEquals("应走中断分支", 1, sim.finishInterruptedCount)
        assertTrue("不得调 lockCycleState.unlock()", sim.cycle.isLocked)
        assertFalse("不得标记用户解锁", sim.unlockedByUser)
        assertEquals("不得 hideLockOverlay", 0, sim.hideLockOverlayCount)
        assertEquals("必须恢复不透明窗口", 1f, sim.windowAlpha, 0f)
        assertEquals("封面必须压顶保持黑色", Cover.BLACK, sim.cover)
        assertTrue("必须布防 icon-only 垫帧", sim.iconPreparedForWake)
        assertTrue("应记录中断而非正常 finish", sim.opLog.any { it.endsWith(":unlock_interrupted") })
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())

        // 迟到的 ACTION_SCREEN_OFF / ACTION_SCREEN_ON 随后到达：重新布防并干净揭屏
        sim.broadcastScreenOff()
        sim.runTo(sim.now + 80)
        sim.broadcastScreenOn()
        sim.runTo(sim.now + 1300)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("淡出期断电回亮后迟到广播")
        assertEquals("全程不得完成正常解锁", 0, sim.finishUnlockCount)
    }

    @Test
    fun panelAlreadyDarkAtFadeBegin_abortsBeforeFading() {
        val sim = settledLockedSim()
        val third = sim.pressTriple()
        // 解锁延迟内就断电（广播更晚才到）：淡出不得开始，窗口不得变透明
        sim.runTo(third + FADE_DELAY_MS - 40)
        sim.panelOff()
        sim.runTo(third + FADE_DELAY_MS + 60)
        assertEquals("不得进入淡出", 0, sim.fadeStarts)
        assertEquals("不得完成正常解锁", 0, sim.finishUnlockCount)
        assertEquals("应走中断分支", 1, sim.finishInterruptedCount)
        assertTrue(sim.cycle.isLocked)
        assertFalse(sim.unlockedByUser)
        assertEquals(0, sim.hideLockOverlayCount)
        assertEquals("窗口全程不得变透明", 1f, sim.windowAlpha, 0f)
        assertEquals(Cover.BLACK, sim.cover)
        assertTrue(sim.iconPreparedForWake)
        assertTrue(sim.opLog.any { it.endsWith(":unlock_fade_aborted") })
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.panelOn()
        sim.runTo(sim.now + 40)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
    }

    @Test
    fun negativeVariant_ignoringPanelDark_wouldUnlockAndHide() {
        val sim = settledLockedSim()
        sim.buggyIgnorePanelDark = true
        val third = sim.pressTriple()
        sim.runTo(third + FADE_DELAY_MS + 60)
        sim.panelOff()
        sim.runTo(sim.now + 12)
        sim.panelOn()
        sim.runTo(third + FADE_DELAY_MS + FADE_MS + 40)
        // 无守卫（旧代码）在淡出结束以 interactive=true 正常解锁并隐藏浮层——正是 S2b 泄露形态
        assertEquals("旧行为会完成正常解锁", 1, sim.finishUnlockCount)
        assertEquals(0, sim.finishInterruptedCount)
        assertFalse(sim.cycle.isLocked)
        assertTrue(sim.unlockedByUser)
        assertEquals(1, sim.hideLockOverlayCount)
        assertEquals(Cover.NONE, sim.cover)
        assertEquals(0f, sim.windowAlpha, 0f)
    }

    // ---- WO-07 4.1：迟到的 ACTION_SCREEN_OFF 族（S4b-t9/t10、S5 off0.05、S2a-T4 r2） ----

    @Test
    fun lateScreenOffWhileAwake_isSkipped_noHoldBlackNoCoverSwap() {
        val sim = settledLockedSim()
        val before = sim.opLog.size
        sim.broadcastScreenOff() // 面板已亮（interactive=true）时送达的迟到 OFF
        val ops = sim.opLog.subList(before, sim.opLog.size)
        assertTrue("迟到 OFF 应被跳过：$ops", ops.any { it.contains("screen_off_stale_skip") })
        assertFalse("迟到 OFF 不得压黑封面", ops.any { it.endsWith("hold_cover_black") })
        assertFalse("迟到 OFF 不得重新压黑/清内容", ops.any { it.endsWith("blackout_frame") })
        assertEquals("封面应保持已开启", Cover.OPEN, sim.cover)
        assertEquals("窗口不得变透明", 1f, sim.windowAlpha, 0f)
        assertTrue("内容应保持完整", sim.contentReady)
        assertTrue(sim.cycle.isLocked)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("迟到 OFF 被忽略后")

        // 已稳定显示的锁屏上的重复 ON（S5 off0.15/off0.30 亮屏 1s 后才到）同样忽略，不重新压黑
        val beforeDup = sim.opLog.size
        sim.broadcastScreenOn()
        val dupOps = sim.opLog.subList(beforeDup, sim.opLog.size)
        assertTrue("重复 ON 应被跳过：$dupOps", dupOps.any { it.contains("screen_on_dup_skip settled") })
        assertFalse(dupOps.any { it.endsWith("blackout_frame") })
        assertEquals(Cover.OPEN, sim.cover)
        assertTrue(sim.contentReady)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())

        // 真休眠仍照旧压黑布防，唤醒正常揭幕
        sim.sleepNow()
        sim.runTo(sim.now + 300)
        sim.wakeNow()
        sim.runTo(sim.now + 1300)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("迟到 OFF/重复 ON 之后真休眠再唤醒")
    }

    @Test
    fun lateScreenOffWhileUnlockPending_doesNotInterruptPendingFade() {
        // S2a-T4 r2：迟到 OFF 落在解锁淡出中（面板仍 interactve）不得压黑/取消淡出流程
        val sim = settledLockedSim()
        val third = sim.pressTriple()
        sim.runTo(third + FADE_DELAY_MS + 30)
        assertTrue(sim.fadeActive)
        val alphaBefore = sim.windowAlpha
        sim.broadcastScreenOff()
        assertTrue(sim.opLog.any { it.contains("screen_off_stale_skip locked=true pending=true") })
        assertEquals(Cover.OPEN, sim.cover)
        assertTrue("淡出应继续", sim.fadeActive && sim.unlockPending)
        assertTrue(sim.windowAlpha <= alphaBefore + 0.001f)
        sim.runTo(third + FADE_DELAY_MS + FADE_MS + 40)
        assertTrue(sim.unlockedByUser)
        assertEquals(1, sim.finishUnlockCount)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
    }

    // ---- WO-07 4.2：淡出末段被休眠打断（S2b-d0.38、S2c r2） ----

    @Test
    fun abortableFade_neverDropsBelowFloor_forAnySleepOffsetAndRestoresOpaqueLock() {
        for (offset in longArrayOf(0L, 20L, 40L, 60L, 74L)) {
            val sim = settledLockedSim()
            val third = sim.pressTriple()
            sim.runTo(third + FADE_DELAY_MS + offset)
            assertTrue("offset=$offset 应处于可中止淡出段", sim.fadeActive && sim.unlockPending)
            assertTrue(
                "offset=$offset alpha=${sim.windowAlpha} 不得低于地板 $FADE_FLOOR",
                sim.windowAlpha >= FADE_FLOOR - 0.001f,
            )
            sim.sleepNow()
            assertFalse("offset=$offset 提交前断电不得完成解锁", sim.unlockedByUser)
            assertTrue("offset=$offset 断电后必须回锁", sim.cycle.isLocked)
            assertFalse("offset=$offset 断电后不得残留 pending", sim.unlockPending)
            assertEquals("offset=$offset 断电后窗口必须恢复不透明", 1f, sim.windowAlpha, 0f)
            assertEquals("offset=$offset 封面必须压顶黑色", Cover.BLACK, sim.cover)
            assertEquals("offset=$offset 不得 hide", 0, sim.hideLockOverlayCount)
            sim.runTo(sim.now + 200)
            sim.wakeNow()
            sim.runTo(sim.now + 1300)
            assertTrue("offset=$offset violations=${sim.violations}", sim.violations.isEmpty())
            sim.assertLockVisibleOnScreen("可中止淡出中 offset=$offset 断电再唤醒")
            assertEquals("offset=$offset 全程不得完成解锁", 0, sim.finishUnlockCount)
        }
    }

    @Test
    fun sleepDuringFadeTail_afterCommit_doesNotFlipBackOrLeakOnRewake() {
        // 提交点（可中止段末尾）之后进入收尾段：此时休眠属「finish 先于 sleep」，允许完成解锁；
        // OFF 广播到达后仍须回锁并压不透明垫帧，下次唤醒干净
        val sim = settledLockedSim()
        val third = sim.pressTriple()
        val commitAt = third + FADE_DELAY_MS + FADE_ABORT_MS
        sim.runTo(commitAt + 10)
        assertTrue("应已提交解锁", sim.unlockedByUser && sim.finishUnlockCount == 1)
        assertTrue("应在收尾段（窗口 alpha 低于地板）", sim.fadeActive && sim.windowAlpha < FADE_FLOOR)
        assertEquals("提交后尚未 hide", 0, sim.hideLockOverlayCount)
        sim.sleepNow()
        assertTrue("OFF 后必须回锁", sim.cycle.isLocked)
        assertEquals(1f, sim.windowAlpha, 0f)
        assertEquals(Cover.BLACK, sim.cover)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.runTo(sim.now + 300)
        sim.wakeNow()
        sim.runTo(sim.now + 1300)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("收尾段休眠再唤醒")
    }

    @Test
    fun negativeVariant_oldSinglePhaseFadeBelowFloor_isDetected() {
        val sim = settledLockedSim()
        sim.buggyNoFadeFloor = true
        val third = sim.pressTriple()
        sim.runTo(third + FADE_DELAY_MS + 100) // 旧 150ms 单段淡出的 2/3 处，alpha < 0.5 且未提交
        assertTrue("旧实现停在可中止区以下", sim.windowAlpha < FADE_FLOOR)
        assertTrue(
            "应检出 fade_below_abort_floor：${sim.violations}",
            sim.violations.any { it.contains("fade_below_abort_floor") },
        )
    }

    // ---- WO-07 4.3：三击进行中强制揭盖抢跑（S2a-T2 r3 cover_open_forced 抢跑 → 判 JUMP） ----

    @Test
    fun triplePressInProgress_defersForcedCoverOpen_untilContentReady() {
        val sim = settledLockedSim()
        sim.sleepNow()
        sim.runTo(sim.now + 300)
        sim.contentStallMs = 300L // 内容淡入滞后：揭幕起 220+300=520ms 才就绪
        sim.wakeNow()
        val revealAt = sim.now + WAKE_BLACK_HOLD_MS
        sim.runTo(revealAt + 300)
        sim.pressA()
        sim.runTo(revealAt + 350)
        sim.pressA() // 两下已计，第三下未到（三击进行中）
        sim.runTo(revealAt + WAKE_COVER_CONTENT_MAX_MS + 60)
        // 内容预算（400ms）已过，但三击进行中：不得强制揭盖
        assertTrue(
            "应记录按三击延迟：${sim.opLog}",
            sim.opLog.any { it.contains("cover_open_deferred_press") },
        )
        assertFalse("三击进行中不得强制揭盖", sim.opLog.any { it.contains("cover_open_forced") })
        assertEquals("封面应保持黑色", Cover.BLACK, sim.cover)
        sim.runTo(revealAt + 1300)
        assertFalse("三击未完成不得误解锁", sim.unlockedByUser)
        assertTrue(sim.cycle.isLocked)
        assertTrue(sim.opLog.any { it.contains("cover_open_start") })
        assertTrue("三击期间不得强制开在未完成内容上", !sim.forcedOpenWithPressInProgress)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("三击窗口期内等待内容就绪后正常揭幕")
    }

    @Test
    fun triplePressTimeoutAfterContentStall_forcesCoverOpenCleanly() {
        val sim = settledLockedSim()
        sim.sleepNow()
        sim.runTo(sim.now + 300)
        // 内容就绪被拖到按键超时（第二下 +1000ms reset）之后一点点
        sim.contentStallMs = 1150L // 揭幕起 220+1150=1370ms 就绪
        sim.wakeNow()
        val revealAt = sim.now + WAKE_BLACK_HOLD_MS
        sim.runTo(revealAt + 300)
        sim.pressA()
        sim.runTo(revealAt + 350)
        sim.pressA()
        sim.runTo(revealAt + WAKE_COVER_CONTENT_MAX_MS + 60)
        assertTrue("三击进行中先延迟", sim.opLog.any { it.contains("cover_open_deferred_press") })
        assertFalse("超时前不得强制揭盖", sim.opLog.any { it.contains("cover_open_forced") })
        val timeoutAt = revealAt + 350 + MAX_PRESS_GAP_MS
        sim.runTo(timeoutAt + 40)
        assertTrue("按键超时后应放行强制揭盖", sim.opLog.any { it.contains("cover_open_forced") })
        val forcedOp = sim.opLog.indexOfFirst { it.contains("cover_open_forced") }
        val timeoutOp = sim.opLog.indexOfFirst { it.endsWith(":press_timeout") }
        assertTrue("强制揭盖必须在按键超时之后：$timeoutOp -> $forcedOp", timeoutOp >= 0 && forcedOp > timeoutOp)
        assertFalse("超时放行不应算三击进行中抢跑", sim.forcedOpenWithPressInProgress)
        sim.runTo(revealAt + 1900)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("三击超时后正常揭幕")
    }

    @Test
    fun negativeVariant_forcedCoverOpenDuringPress_isFlagged() {
        val sim = settledLockedSim()
        sim.sleepNow()
        sim.runTo(sim.now + 300)
        sim.contentStallMs = 300L
        sim.buggyIgnorePressDefer = true // 旧逻辑：不看三击进行中，400ms 到点就强开
        sim.wakeNow()
        val revealAt = sim.now + WAKE_BLACK_HOLD_MS
        sim.runTo(revealAt + 300)
        sim.pressA()
        sim.runTo(revealAt + 350)
        sim.pressA()
        sim.runTo(revealAt + WAKE_COVER_CONTENT_MAX_MS + 30)
        assertTrue("旧逻辑应在三击进行中强制揭盖", sim.opLog.any { it.contains("cover_open_forced") })
        assertTrue("应标记三击进行中抢跑", sim.forcedOpenWithPressInProgress)
    }

    // ---- WO-07 4.5：连接时屏幕已亮且键卫在显 → 抢先布防 ----

    @Test
    fun connectAwakeWithKeyguard_armsWakeImmediately_andIgnoresLateScreenOn() {
        val sim = LockTimelineSim()
        sim.panelOn()
        sim.keyguardShowing = true
        sim.runTo(100)
        val connectLogStart = sim.opLog.size
        sim.connect()
        assertTrue("连接即锁定布防", sim.cycle.isLocked)
        assertTrue(sim.opLog.drop(connectLogStart).any { it.endsWith("connect_awake_wake") })
        val afterConnectOps = sim.opLog.size
        // 迟到的 ON 广播属于同一次亮屏：忽略，不重新压黑
        sim.runTo(sim.now + 20)
        sim.broadcastScreenOn()
        val dupOps = sim.opLog.subList(afterConnectOps, sim.opLog.size)
        assertTrue("迟到 ON 应被忽略：$dupOps", dupOps.any { it.contains("screen_on_dup_skip connect_wake") })
        assertFalse(dupOps.any { it.endsWith("blackout_frame") })
        sim.runTo(sim.now + 1200)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("亮屏键卫下连接抢先揭幕")
        // 真熄屏后所有权复位：正常的熄屏→唤醒照旧布防揭幕
        sim.sleepNow()
        sim.runTo(sim.now + 300)
        sim.wakeNow()
        sim.runTo(sim.now + 1300)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("抢先唤醒后真休眠再唤醒")
    }

    @Test
    fun connectAwakeThenUnlock_rapidOffOnWithLateOff_recoversImmediatelyAndLateOnIsSkipped() {
        // WO-07 4.5 细化 + WO-11 4.1（S2b-d0.46/d0.50、r3 S2c-d0.50-g1.20 同族）：connect-awake
        // 布防后被用户解锁，紧接着快速关开。解锁提交结束抢先唤醒所有权；迟到的 OFF 广播落在
        // 已解锁、面板已亮的空档（没有任何不透明层遮屏，随后那条 ON 还要 40–709ms 才到）。
        // 旧行为把这条 OFF 当「迟到」跳过，面板在 ON 到达前一直露着桌面/键卫（S2b-d0.46
        // 132ms、p1 d0.50 787ms leak）。现在：迟到 OFF 立刻走一次亮屏布防（压黑+黑封面+揭幕）
        // 并重新握有所有权 → 随后的迟到 ON 被 connect_wake 跳过、不再二次压黑。
        val sim = LockTimelineSim()
        sim.panelOn()
        sim.keyguardShowing = true
        sim.connect()
        sim.runTo(sim.now + 1300)
        sim.assertLockVisibleOnScreen("connect-awake 锁屏")
        val third = sim.pressTriple()
        sim.runTo(third + FADE_DELAY_MS + FADE_MS + 300)
        assertTrue("应先正常解锁", sim.unlockedByUser && !sim.cycle.isLocked)
        assertEquals(Cover.NONE, sim.cover)
        val opsBefore = sim.opLog.size
        sim.panelOff()
        sim.runTo(sim.now + 200)
        sim.panelOn() // 极短关开：屏幕已亮回来
        sim.broadcastScreenOff() // 迟到 OFF：已解锁、未布防 → 立刻 recover 布防
        val recoverOps = sim.opLog.subList(opsBefore, sim.opLog.size)
        assertTrue("迟到 OFF 应立刻走 recover：$recoverOps", recoverOps.any { it.contains("screen_off_recover locked=false") })
        assertTrue(
            "recover 应走亮屏布防序列：$recoverOps",
            recoverOps.any { it.contains("screen_on_broadcast") && it.contains("source=late_screen_off") },
        )
        assertTrue("recover 后应重新锁定", sim.cycle.isLocked)
        assertTrue("recover 后窗口应不透明：${sim.windowAlpha}", sim.windowAlpha >= 0.999f)
        assertEquals("recover 后封面应压黑", Cover.BLACK, sim.cover)
        assertTrue("recover 后应握有本次亮屏所有权", sim.connectWakeOwnsDisplay)
        val afterRecover = sim.opLog.size
        sim.broadcastScreenOn() // 同一次亮屏的迟到 ON：被所有权跳过、不再二次压黑
        val dupOps = sim.opLog.subList(afterRecover, sim.opLog.size)
        assertTrue("迟到 ON 应被 connect_wake 跳过：$dupOps", dupOps.any { it.contains("screen_on_dup_skip connect_wake") })
        assertFalse("不得二次进入唤醒布防：$dupOps", dupOps.any { it.contains("screen_on_broadcast") })
        sim.runTo(sim.now + 1300)
        // 入场 1 次 + recover 1 次；迟到 ON 没有再揭幕
        assertEquals("只应有入场与 recover 两次揭幕", 2, sim.revealStarts)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("解锁后快速关开：迟到 OFF 布防、迟到 ON 忽略")
    }

    @Test
    fun staleScreenOffBetweenConnectAwakeAndLateScreenOn_keepsOwnership_noDuplicateWake() {
        // WO-07 4.5 细化（真机 S5 off0.30 实测暴露）：connect-awake 抢先布防后，同一次极短
        // 关开里的 OFF 广播迟到到亮屏之后才送达（被 4.1 跳过）。若这条被跳过的 OFF 清了
        // connectWakeOwnsDisplay，随后那条属于同一次唤醒的 ON 就会被当新唤醒再压黑揭幕
        // 一遍，flash 探针判 WALLPAPER_EARLY。旧行为（在 OFF 入口处无条件清标志）会被本测试抓到。
        val sim = LockTimelineSim()
        sim.panelOn()
        sim.keyguardShowing = true
        sim.connect() // connect_awake：设所有权并开始黑盖→揭幕
        sim.runTo(sim.now + 120)
        sim.broadcastScreenOff() // 迟到 OFF（面板仍亮）：被跳过，但不得清所有权
        assertTrue(
            sim.opLog.toString(),
            sim.opLog.any { it.contains("screen_off_stale_skip") },
        )
        assertTrue("跳过 OFF 后所有权应仍在", sim.connectWakeOwnsDisplay)
        val opsAfterOff = sim.opLog.size
        sim.broadcastScreenOn() // 同一次唤醒的 ON：必须仍被所有权忽略
        val dupOps = sim.opLog.subList(opsAfterOff, sim.opLog.size)
        assertTrue("ON 应被 connect_wake 所有权忽略：$dupOps", dupOps.any { it.contains("screen_on_dup_skip connect_wake") })
        assertFalse("不得二次进入唤醒布防（不得再压黑/再揭幕）：$dupOps", dupOps.any { it.contains("screen_on_broadcast") })
        sim.runTo(sim.now + 1400)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("迟到 OFF 后同次 ON 被忽略、单次揭幕")
        assertEquals("只应有一次揭幕", 1, sim.revealStarts)
    }

    // ---- WO-11 4.1：迟到 OFF 在「已解锁 / 冷绑定未布防」时立刻布防（S4b-t10、S2b-d0.46/d0.50） ----

    @Test
    fun lateScreenOffWhileUncovered_recoversFrontAndBlackImmediately_lateOnSkipped() {
        // (a) 冷绑定 interactive 空档（S4b-t10）：WO-02 阶段 A 起亮屏连接（无键卫）已立刻
        // connect_awake 布防，不再是「未布防空档」——迟到 OFF 走「已布防」跳过，迟到 ON 归
        // connect_wake 忽略，全程只揭幕一次、无泄露。
        val cold = LockTimelineSim()
        cold.panelOn()
        cold.keyguardShowing = false
        cold.connect()
        cold.runTo(cold.now + 90)
        assertTrue("亮屏连接应立即锁定布防", cold.cycle.isLocked)
        assertTrue("窗口应立即不透明：${cold.windowAlpha}", cold.windowAlpha >= 0.999f)
        assertEquals("封面应压黑", Cover.BLACK, cold.cover)
        val opsBefore = cold.opLog.size
        cold.broadcastScreenOff()
        val recoverOps = cold.opLog.subList(opsBefore, cold.opLog.size)
        assertTrue("已布防的迟到 OFF 应跳过：$recoverOps", recoverOps.any { it.contains("screen_off_stale_skip") })
        assertFalse("已布防后不得再走 recover：$recoverOps", recoverOps.any { it.contains("screen_off_recover") })
        assertTrue("迟到 OFF 被跳过不得清所有权", cold.connectWakeOwnsDisplay)
        cold.runTo(cold.now + 55) // 迟到 ON 约 55ms 后到
        val opsAfterRecover = cold.opLog.size
        cold.broadcastScreenOn()
        val onOps = cold.opLog.subList(opsAfterRecover, cold.opLog.size)
        assertTrue("迟到 ON 应被所有权跳过：$onOps", onOps.any { it.contains("screen_on_dup_skip connect_wake") })
        assertFalse("迟到 ON 不得二次压黑：$onOps", onOps.any { it.contains("screen_on_broadcast") })
        cold.runTo(cold.now + 1300)
        assertEquals("只应揭幕一次", 1, cold.revealStarts)
        assertTrue(cold.violations.toString(), cold.violations.isEmpty())
        cold.assertLockVisibleOnScreen("冷绑定连接已布防、迟到广播全忽略")
        assertTrue("不得重新 attach 窗口（不换窗）", cold.overlayAttached)

        // (b) 已解锁后（S2b-d0.50 p1：迟到 ON 晚到 709ms）：recover 已开始揭幕，ON 到时所有权仍在，
        // 直接跳过；不得二次压黑。
        val unlocked = settledLockedSim()
        val third = unlocked.pressTriple()
        unlocked.runTo(third + FADE_DELAY_MS + FADE_MS + 100)
        assertTrue(unlocked.unlockedByUser && !unlocked.cycle.isLocked)
        assertEquals(Cover.NONE, unlocked.cover)
        val before = unlocked.opLog.size
        unlocked.panelOff()
        unlocked.runTo(unlocked.now + 60)
        unlocked.panelOn()
        unlocked.broadcastScreenOff() // 迟到 OFF（已解锁、窗口透明）
        val ops = unlocked.opLog.subList(before, unlocked.opLog.size)
        assertTrue("已解锁态迟到 OFF 应 recover：$ops", ops.any { it.contains("screen_off_recover locked=false") })
        assertTrue(unlocked.cycle.isLocked && unlocked.windowAlpha >= 0.999f && unlocked.cover == Cover.BLACK)
        unlocked.runTo(unlocked.now + 709) // 迟到 ON 709ms 后才到（期间已在揭幕/开盖）
        val beforeOn = unlocked.opLog.size
        unlocked.broadcastScreenOn()
        val lateOn = unlocked.opLog.subList(beforeOn, unlocked.opLog.size)
        assertTrue("晚到的 ON 应被所有权跳过：$lateOn", lateOn.any { it.contains("screen_on_dup_skip connect_wake") })
        assertFalse("晚到的 ON 不得二次压黑：$lateOn", lateOn.any { it.contains("screen_on_broadcast") })
        unlocked.runTo(unlocked.now + 1300)
        assertTrue(unlocked.violations.toString(), unlocked.violations.isEmpty())
        unlocked.assertLockVisibleOnScreen("已解锁后延时 709ms 的迟到 ON")
    }

    @Test
    fun lateScreenOff_whileSettledOrOwnedOrUnlocking_stillSkips() {
        // ② WO-11 4.1 细分：三种「本次亮屏已布防」状态下的迟到 OFF 仍必须跳过——
        // 稳定锁屏（S5 off0.30）、connect-awake 所有权在握、解锁淡出进行中（S2a-T4 r2）。
        val settled = settledLockedSim()
        val s0 = settled.opLog.size
        settled.broadcastScreenOff()
        val settledOps = settled.opLog.subList(s0, settled.opLog.size)
        assertTrue("稳定锁屏应跳过：$settledOps", settledOps.any { it.contains("screen_off_stale_skip locked=true") })
        assertFalse(settledOps.any { it.contains("screen_off_recover") })
        assertEquals(Cover.OPEN, settled.cover)
        assertTrue(settled.contentReady)

        val owned = LockTimelineSim()
        owned.panelOn()
        owned.keyguardShowing = true
        owned.connect()
        owned.runTo(owned.now + 120)
        val o0 = owned.opLog.size
        owned.broadcastScreenOff()
        val ownedOps = owned.opLog.subList(o0, owned.opLog.size)
        assertTrue("connect-awake 所有权在握应跳过：$ownedOps", ownedOps.any { it.contains("screen_off_stale_skip") })
        assertFalse(ownedOps.any { it.contains("screen_off_recover") })
        assertTrue("跳过不得清所有权（S5 off0.30）", owned.connectWakeOwnsDisplay)
        val o1 = owned.opLog.size
        owned.broadcastScreenOn()
        val dupOps = owned.opLog.subList(o1, owned.opLog.size)
        assertTrue("同次 ON 仍被所有权跳过：$dupOps", dupOps.any { it.contains("screen_on_dup_skip connect_wake") })

        val pending = settledLockedSim()
        val third = pending.pressTriple()
        pending.runTo(third + FADE_DELAY_MS + 30)
        assertTrue(pending.fadeActive && pending.unlockPending)
        val p0 = pending.opLog.size
        pending.broadcastScreenOff()
        val pendingOps = pending.opLog.subList(p0, pending.opLog.size)
        assertTrue(
            "解锁淡出中应跳过：$pendingOps",
            pendingOps.any { it.contains("screen_off_stale_skip locked=true pending=true") },
        )
        assertFalse(pendingOps.any { it.contains("screen_off_recover") })
        pending.runTo(third + FADE_DELAY_MS + FADE_MS + 40)
        assertTrue(pending.unlockedByUser)
        assertTrue(pending.violations.toString(), pending.violations.isEmpty())
        assertTrue(settled.violations.toString(), settled.violations.isEmpty())
        settled.runTo(settled.now + 1300)
        settled.assertLockVisibleOnScreen("稳定锁屏跳过迟到 OFF 后")
        owned.runTo(owned.now + 1400)
        assertTrue(owned.violations.toString(), owned.violations.isEmpty())
        owned.assertLockVisibleOnScreen("所有权在握跳过迟到 OFF 后")
    }

    // ---- WO-11 4.2：揭幕被三击打断（S2a-T2：content 停在 0.05、scrim=0 → GAP） ----

    @Test
    fun triplePressDuringReveal_snapsCompleteLockUnderClosedCover_noGap() {
        // (a) S2a-T2 同刻（唤醒后 ~320ms，reveal 起 60ms）：早于黑场保持+120ms，只拉齐内容、
        // 不抬 bg——content=1 已使 GAP（max≤0.25）不成立，bg 不抬也不触发 WALLPAPER_EARLY。
        val sim = settledLockedSim()
        sim.sleepNow()
        sim.runTo(sim.now + 300)
        sim.wakeNow()
        sim.runTo(sim.now + WAKE_BLACK_HOLD_MS + 40) // 揭幕起 40ms：content≈0.18
        assertTrue("揭幕应在进行中", sim.revealAnimActive)
        assertTrue("内容应尚未就绪", !sim.contentReady && sim.contentAlpha < 0.5f)
        assertEquals("黑封面应仍整幅闭合", Cover.BLACK, sim.cover)
        sim.pressTriple(secondGap = 10L, thirdGap = 10L)
        val ops = sim.opLog.map { it.substringAfter(':') }
        assertTrue("应记录盖后拉齐：${ops.takeLast(8)}", ops.any { it.contains("unlock_complete_reveal_under_cover") })
        assertTrue("拉齐后内容应完整", sim.contentReady && sim.contentAlpha >= 0.99f)
        assertTrue("窗口应不透明", sim.windowAlpha >= 0.999f)
        sim.runTo(sim.now + 500)
        assertTrue("解锁应完成", sim.unlockedByUser && !sim.cycle.isLocked)
        assertEquals(Cover.NONE, sim.cover)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        // 之后正常休眠/唤醒还能干净起锁
        sim.sleepNow()
        sim.runTo(sim.now + 300)
        sim.wakeNow()
        sim.runTo(sim.now + 1300)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("揭幕被打断解锁后再次唤醒")

        // (b) 黑场保持已过（唤醒后 ~460ms）：拉齐内容同时抬 bg=1 也无 WALLPAPER_EARLY
        val late = settledLockedSim()
        late.sleepNow()
        late.runTo(late.now + 300)
        late.wakeNow()
        late.runTo(late.now + WAKE_BLACK_HOLD_MS + 160) // 揭幕起 160ms：content≈0.73
        assertTrue("揭幕应在进行中且未就绪", late.revealAnimActive && !late.contentReady)
        late.pressTriple(secondGap = 10L, thirdGap = 10L)
        assertTrue("过黑场后拉齐应同时抬内容与底图", late.contentReady && late.contentAlpha >= 0.99f && late.bgAlpha >= 0.99f)
        late.runTo(late.now + 500)
        assertTrue("解锁应完成", late.unlockedByUser && !late.cycle.isLocked)
        assertTrue(late.violations.toString(), late.violations.isEmpty())

        // 负向变体：不拉齐（旧行为）→ 淡出期间内容停在 0.05、不变量应报出
        val bad = settledLockedSim()
        bad.sleepNow()
        bad.runTo(bad.now + 300)
        bad.wakeNow()
        bad.runTo(bad.now + WAKE_BLACK_HOLD_MS + 40)
        bad.buggyNoRevealSnapOnUnlock = true
        bad.pressTriple(secondGap = 10L, thirdGap = 10L)
        bad.runTo(bad.now + 500)
        assertTrue(
            "旧行为应检出 fade_without_opaque_backdrop：${bad.violations}",
            bad.violations.any { it.contains("fade_without_opaque_backdrop") },
        )
    }

    // ---- WO-11 4.3：强制揭盖前把揭幕收口成不透明锁屏（cover_open_forced 时内容仍 ~0.05） ----

    @Test
    fun forcedCoverOpen_settlesRevealToOpaqueLockBeforeOpening() {
        val sim = settledLockedSim()
        sim.sleepNow()
        sim.runTo(sim.now + 300)
        sim.contentStallMs = 300L // 揭幕起 520ms 才就绪：400ms 预算到点内容仍只有 ~0.77
        sim.wakeNow()
        val revealAt = sim.now + WAKE_BLACK_HOLD_MS
        sim.runTo(revealAt + WAKE_COVER_CONTENT_MAX_MS + 40)
        val ops = sim.opLog.map { it.substringAfter(':') }
        val iForced = ops.indexOfLast { it.startsWith("cover_open_forced") }
        val iSettle = ops.indexOfLast { it.startsWith("cover_open_settle") }
        val iOpen = ops.indexOfLast { it.startsWith("cover_open_start") }
        assertTrue("应走到强制揭盖：${ops.takeLast(10)}", iForced >= 0)
        assertTrue("强制揭盖前必须先收口不透明锁屏：forced=$iForced settle=$iSettle open=$iOpen", iSettle > iForced && iOpen > iSettle)
        assertTrue("收口后内容/底图应完整不透明", sim.contentReady && sim.bgAlpha >= 0.99f && sim.contentAlpha >= 0.99f)
        assertTrue("收口后窗口应不透明", sim.windowAlpha >= 0.999f)
        assertEquals("收口后已进入开盖", Cover.OPENING, sim.cover)
        sim.runTo(revealAt + 1500)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("强制揭盖收口后")

        // 负向变体：强制揭盖前不收口（旧行为）→ 开在不完整内容上，不变量应报出
        val bad = settledLockedSim()
        bad.sleepNow()
        bad.runTo(bad.now + 300)
        bad.contentStallMs = 300L
        bad.buggyForcedOpenWithoutSettle = true
        bad.wakeNow()
        bad.runTo(bad.now + WAKE_BLACK_HOLD_MS + WAKE_COVER_CONTENT_MAX_MS + 60)
        assertTrue(
            "旧行为应检出 cover_open_over_incomplete_content：${bad.violations}",
            bad.violations.any { it.contains("cover_open_over_incomplete_content") },
        )
    }

    // ---- WO-11 4.4：S3-resleep-0.05 r3——残余揭幕动画在下一轮黑场里推高 bg → WALLPAPER_EARLY ----

    @Test
    fun resleepWake_withResidualRevealFromPreviousOn_doesNotRaiseBgDuringBlackHold() {
        // 第一条 ON 的 deferredWakeReveal 起了揭幕，267ms 后第二条 ON 进来；残余揭幕动画在
        // 新黑场保持里继续把 bg/content 推到 0.93（被 scrim=1 盖着）→ flash 守卫判
        // WALLPAPER_EARLY（ear=11）。修复：handleWakeFromScreenOn 先取消上一轮揭幕动画。
        val sim = settledLockedSim()
        sim.sleepNow()
        sim.runTo(sim.now + 300)
        val wake1 = sim.now
        sim.panelOn()
        sim.runTo(wake1 + 108)
        sim.panelOff() // 醒来 108ms 又睡
        sim.runTo(wake1 + 407)
        sim.broadcastScreenOn() // 第一条迟到 ON
        sim.runTo(wake1 + 654)
        sim.panelOn() // 第二次 Waking up（第一条 ON 的揭幕定时到点）
        sim.runTo(wake1 + 667)
        assertEquals("幕布应仍闭合", Cover.BLACK, sim.cover)
        assertTrue("第一条 ON 的揭幕动画应已在跑", sim.revealAnimActive)
        sim.runTo(wake1 + 767)
        assertTrue("第二条 ON 时应处于残余动画中段: bg=${sim.bgAlpha}", sim.bgAlpha > 0.2f)
        sim.broadcastScreenOn() // 第二条 ON：真正亮屏
        sim.runTo(wake1 + 767 + 120) // 第二次 ON 后 120ms（<380ms 窗口）
        assertTrue("黑场里 bg 不得被残余动画推高: bg=${sim.bgAlpha}", sim.bgAlpha < 0.05f)
        assertFalse("残余动画应已被取消", sim.revealAnimActive)
        sim.runTo(wake1 + 767 + 1300)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("残余揭幕后再次亮屏")

        // 负向变体：不取消残余动画（旧行为）→ WALLPAPER_EARLY
        val bad = settledLockedSim()
        bad.sleepNow()
        bad.runTo(bad.now + 300)
        val w1 = bad.now
        bad.panelOn()
        bad.runTo(w1 + 108)
        bad.panelOff()
        bad.runTo(w1 + 407)
        bad.broadcastScreenOn()
        bad.runTo(w1 + 654)
        bad.panelOn()
        bad.runTo(w1 + 670)
        bad.buggyKeepStaleReveal = true
        bad.runTo(w1 + 767)
        bad.broadcastScreenOn()
        bad.runTo(w1 + 767 + 130)
        assertTrue(
            "旧行为应检出 wallpaper_early：${bad.violations}",
            bad.violations.any { it.contains("wallpaper_early") },
        )
    }

    // ---- WO-02 阶段 A：亮屏连接（无键卫）的 connect_awake 与开机存储未挂载例外 ----

    @Test
    fun connectAwakeWithoutKeyguard_armsImmediately_andLateScreenOnIgnored() {
        // desk 口径（locksettings=true，无系统键卫）S5 场景一：服务冷启时屏幕已亮（刚醒/刚亮），
        // 外部存储已挂载 → 不等迟到的 ON 广播立刻 connect_awake；迟到的 ON 被所有权忽略，
        // 只揭幕一次
        val sim = LockTimelineSim()
        sim.panelOn()
        sim.keyguardShowing = false
        sim.storageMounted = true
        sim.connect()
        assertTrue("亮屏连接应立即锁定布防", sim.cycle.isLocked)
        assertTrue("窗口应立即不透明：${sim.windowAlpha}", sim.windowAlpha >= 0.999f)
        assertEquals(Cover.BLACK, sim.cover)
        assertTrue(sim.connectWakeOwnsDisplay)
        assertTrue(
            sim.opLog.toString(),
            sim.opLog.any { it.endsWith("connect_awake_wake") },
        )
        val afterConnect = sim.opLog.size
        sim.runTo(sim.now + 20)
        sim.broadcastScreenOn()
        val dupOps = sim.opLog.subList(afterConnect, sim.opLog.size)
        assertTrue("迟到 ON 应被忽略：$dupOps", dupOps.any { it.contains("screen_on_dup_skip connect_wake") })
        assertFalse(dupOps.any { it.endsWith("blackout_frame") })
        // 同一次亮屏里的迟到 OFF（面板已亮、已布防）跳过且不清所有权
        val beforeOff = sim.opLog.size
        sim.broadcastScreenOff()
        val offOps = sim.opLog.subList(beforeOff, sim.opLog.size)
        assertTrue("迟到 OFF 应跳过：$offOps", offOps.any { it.contains("screen_off_stale_skip") })
        sim.runTo(sim.now + 1200)
        assertEquals("只应揭幕一次", 1, sim.revealStarts)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("desk 亮屏 connect_awake")
        // 真熄屏后正常的熄屏→唤醒照旧
        sim.sleepNow()
        sim.runTo(sim.now + 300)
        sim.wakeNow()
        sim.runTo(sim.now + 1300)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("desk connect_awake 后真休眠再唤醒")
    }

    @Test
    fun connectWhileLitBeforeStorageReadyWithoutKeyguard_doesNotLock() {
        // 开机自动绑定（desk 口径）：屏幕已亮但外置存储尚未挂载（ID-191 bg| load_failed 特征）
        // → 不抢盖，保留「开机停在桌面」既有行为；下一轮休眠→唤醒照常起锁
        val sim = LockTimelineSim()
        sim.panelOn()
        sim.keyguardShowing = false
        sim.storageMounted = false
        sim.connect()
        assertFalse("开机存储未就绪时不得抢盖", sim.cycle.isLocked)
        assertEquals(Cover.NONE, sim.cover)
        assertFalse(sim.connectWakeOwnsDisplay)
        sim.runTo(sim.now + 400)
        assertFalse(sim.cycle.isLocked)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.sleepNow()
        sim.runTo(sim.now + 300)
        sim.wakeNow()
        sim.runTo(sim.now + 1300)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("开机停在桌面后首次休眠唤醒")
    }

    @Test
    fun connectAwakeThenQuickRealSleepBeforeReveal_recoversOnLateOff() {
        // WO-02 阶段 A 回归（flashmatrix S4b d=0.10–0.40）：亮屏连接 connect_awake 后 70ms
        // 就 223 真熄屏、OFF 广播晚到（亮回来后）、随后迟到 ON。黑场里观察到非交互必须记下来，
        // 迟到 OFF 走重布防（不是 4.5 跳过），否则 ON 被 connect_wake 吞掉、锁屏整轮不出现。
        val sim = LockTimelineSim()
        sim.panelOn()
        sim.keyguardShowing = false
        sim.storageMounted = true
        sim.connect()
        assertTrue(sim.connectWakeOwnsDisplay)
        assertTrue(sim.opLog.any { it.endsWith("connect_awake_wake") })
        sim.runTo(sim.now + 70)
        sim.panelOff()
        sim.runTo(sim.now + 300)
        sim.panelOn()
        sim.runTo(sim.now + 260)
        assertTrue("黑场里看到非交互应置位：${sim.opLog}", sim.connectWakeSleepObserved)
        sim.broadcastScreenOff()
        assertTrue(
            "迟到 OFF 应走 connect_slept 重布防：${sim.opLog}",
            sim.opLog.any { it.contains("screen_off_recover_connect_slept") },
        )
        assertFalse(
            "已真睡过不得按 4.5 跳过：${sim.opLog}",
            sim.opLog.any { it.contains("screen_off_stale_skip") },
        )
        val beforeOn = sim.opLog.size
        sim.broadcastScreenOn()
        val onOps = sim.opLog.subList(beforeOn, sim.opLog.size)
        assertTrue("迟到 ON 仍由 connect_wake 跳过：$onOps", onOps.any { it.contains("screen_on_dup_skip connect_wake") })
        sim.runTo(sim.now + 1300)
        assertTrue(sim.violations.toString(), sim.violations.isEmpty())
        sim.assertLockVisibleOnScreen("connect_awake 后立刻真熄屏再唤醒")
    }
}

// ---------------------------------------------------------------------------
// 模拟器与辅助（测试专用，全部私有）
// ---------------------------------------------------------------------------

private const val KEYCODE_A = 96
private const val MAX_PRESS_GAP_MS = 1_000L  // TriplePressCounter 的单次超时
private const val FADE_DELAY_MS = 150L      // THIRD_DOT_DISPLAY_MS：解锁延迟
private const val FADE_MS = 150L            // UNLOCK_FADE_OUT_MS（两段合计）
private const val FADE_ABORT_MS = 100L      // WO-07 4.2 可中止段：1.0→FLOOR，到点提交
private const val FADE_TAIL_MS = FADE_MS - FADE_ABORT_MS // 提交后收尾段（50ms）：FLOOR→0
private const val FADE_FLOOR = 0.5f
private const val FADE_TICK_MS = 10L        // ValueAnimator 帧步进
private const val REVEAL_FADE_TICK_MS = 10L // WO-11：揭幕淡入动画帧步进（模拟 ValueAnimator）
private const val WAKE_BLACK_HOLD_MS = 260L // WAKE_BLACK_HOLD_MS
private const val REVEAL_CONTENT_MS = 220L  // STANDARD_REVEAL_FADE_MS
private const val COVER_OPEN_MS = 450L      // 幕布开启
private const val UNLOCK_WATCHDOG_EXTRA_MS = 400L
private const val WAKE_COVER_CONTENT_MAX_MS = 400L   // 内容预算：超时进入强制揭盖判断
private const val WAKE_COVER_CONTENT_POLL_MS = 16L   // 揭幕轮询步长
private const val WAKE_COVER_PRESS_DEFER_MAX_MS = 1_500L // WO-07 4.3 三击延迟上限

private enum class Cover { NONE, BLACK, OPENING, OPEN }

private class VirtualScheduler {
    var now: Long = 0L
        private set

    class Entry(val at: Long, val order: Long) : Comparable<Entry> {
        var cancelled: Boolean = false
        var action: () -> Unit = {}
        override fun compareTo(other: Entry): Int =
            if (at != other.at) at.compareTo(other.at) else order.compareTo(other.order)
    }

    class Handle(private val entry: Entry) {
        fun cancel() {
            entry.cancelled = true
        }
    }

    private val queue = PriorityQueue<Entry>()
    private var order = 0L

    fun postDelayed(delayMs: Long, action: () -> Unit): Handle {
        val entry = Entry(now + delayMs.coerceAtLeast(0L), order++)
        entry.action = action
        queue.add(entry)
        return Handle(entry)
    }

    fun advanceTo(target: Long, onStep: () -> Unit) {
        while (true) {
            val entry = queue.peek() ?: break
            if (entry.at > target) break
            queue.poll()
            if (entry.cancelled) continue
            now = entry.at
            entry.action()
            onStep()
        }
        if (target > now) now = target
        onStep()
    }
}

private class LockTimelineSim {
    val sched = VirtualScheduler()
    val cycle = LockCycleState()
    val fadeGuard = UnlockFadeGuard()
    val presses = TriplePressCounter(requiredPresses = 3, defaultMaximumGapMillis = 1000L)

    val violations = mutableListOf<String>()
    val opLog = mutableListOf<String>()

    // 负向变体开关：只用于证明不变量/断言有牙齿
    var buggyDropBackdropOnFade = false
    var buggyStaleCancelFinishesUnlock = false
    var buggyRevealIncompleteContent = false
    var buggyIgnorePanelDark = false
    // WO-07 负向变体
    var buggyNoFadeFloor = false        // 旧单段淡出 1.0→0：未提交就掉到地板以下
    var buggyIgnorePressDefer = false   // 4.3：三击进行中仍到点强制揭盖
    // WO-07 4.5：connect 时系统键卫是否在显（模型不区分密码键卫，只看是否在显）
    var keyguardShowing = false
    // WO-02 阶段 A：connect 时外置存储是否已挂载（开机自动绑定早于挂载 → 不抢盖）
    var storageMounted = true
    // WO-07 4.3：内容淡入滞后（>0 时内容就绪推迟到 220+stall ms，超过 400ms 预算走强制判断）
    var contentStallMs = 0L
    // WO-11 负向变体：分别关掉 4.2 / 4.3 / 4.4 的修复，证明新断言/不变量有牙齿
    var buggyNoRevealSnapOnUnlock = false    // 4.2：解锁打断未完成揭幕时不拉齐（S2a-T2 GAP）
    var buggyForcedOpenWithoutSettle = false // 4.3：强制揭盖前不把揭幕收口成不透明锁屏
    var buggyKeepStaleReveal = false         // 4.4：新唤醒黑场时不取消上一轮残余揭幕动画

    var connected = false
        private set
    var interactive = false
        private set
    var panelLit = false
        private set
    var firstWakeAfterConnect = false
        private set
    var coldWakeObserved = false
        private set
    var lockOwed = false
        private set
    // WO-07 4.5：连接抢先唤醒已接管本次亮屏，随后到达的 ON 广播忽略
    var connectWakeOwnsDisplay = false
        private set
    // WO-02 阶段 A：connect_awake 揭幕途中观察到屏幕转非交互（真熄屏打断），迟到 OFF 不得跳过
    var connectWakeSleepObserved = false
        private set

    var overlayAttached = false
        private set
    var windowAlpha = 0f
        private set
    var cover = Cover.NONE
        private set
    var contentReady = false
        private set
    var contentBlackout = false
        private set
    var iconPreparedForWake = false
        private set
    // WO-11 4.2/4.3/4.4：揭幕淡入动画写出的 bg/content alpha、动画是否在跑、本次唤醒周期
    // 起点（WALLPAPER_EARLY 口径：elapsed < WAKE_BLACK_HOLD_MS+120 且 bg>=0.90）与 4.3 收口标记
    var bgAlpha = 0f
        private set
    var contentAlpha = 0f
        private set
    var revealAnimActive = false
        private set
    var wakeCycleStartedAt = -1L
        private set
    var settledBeforeOpen = false
        private set

    var unlockPending = false
        private set
    // WO-04 缺口1：解锁窗口（延迟 + 淡出）内面板是否曾非交互。断电过就不得在淡出开始/结束
    // 以「当刻 interactive=true」完成解锁。生产由帧回调 + 后台采样置位；本模型在 panelOff()
    // 置位，只建模 fade_begin / finishUnlock 两处检查，逐帧提前中止由真机 S2b 覆盖。
    var panelWentDarkDuringUnlock = false
        private set
    var fadeActive = false
        private set
    var unlockedByUser = false
        private set
    // WO-07 4.3：强制揭盖发生在三击进行中（旧行为，负向变体/反例检出用）
    var forcedOpenWithPressInProgress = false
        private set
    // WO-07 4.3：本次揭幕的强制开盖已过 400ms 内容预算（模拟器不变量据此区分「提前开在不完整内容上」）
    var forcedOpenAfterBudget = false
        private set

    var finishUnlockCount = 0
        private set
    var finishInterruptedCount = 0
        private set
    var fadeStarts = 0
        private set
    var hideLockOverlayCount = 0
        private set
    var revealStarts = 0
        private set

    private var startFadeHandle: VirtualScheduler.Handle? = null
    private var watchdogHandle: VirtualScheduler.Handle? = null
    private var revealHandle: VirtualScheduler.Handle? = null
    private var revealAnimHandle: VirtualScheduler.Handle? = null
    private var revealAnimGen = 0
    private var revealAnimStartAt = 0L
    private var coverPollHandle: VirtualScheduler.Handle? = null
    private var coverOpenHandle: VirtualScheduler.Handle? = null
    private var resetPressHandle: VirtualScheduler.Handle? = null
    private var fadeRun: FadeRun? = null
    // WO-07 4.3：最近一下按键时间 + 三击延迟起点（与生产 pressProgressAt/coverPressDeferStartedAt 同构）
    private var pressProgressAt = 0L
    private var coverPressDeferStartedAt = 0L
    private var revealStartAt = 0L

    val now: Long
        get() = sched.now

    private fun logOp(text: String) {
        opLog.add("${sched.now}:$text")
    }

    private fun violation(text: String) {
        violations.add("t=${sched.now} $text")
    }

    fun runTo(target: Long) {
        require(target >= sched.now) { "virtual clock cannot move backwards" }
        sched.advanceTo(target) { checkInvariants() }
    }

    fun panelOn() {
        interactive = true
        panelLit = true
    }

    fun panelOff() {
        interactive = false
        panelLit = false
        // WO-04 缺口1: 解锁窗口内面板一旦断电就记下，哪怕结束前又亮回来。
        if (unlockPending) panelWentDarkDuringUnlock = true
    }

    fun sleepNow() {
        panelOff()
        broadcastScreenOff()
    }

    fun wakeNow() {
        panelOn()
        broadcastScreenOn()
    }

    // ---- 服务生命周期 ----

    fun connect() {
        if (connected) return
        connected = true
        logOp("connect")
        cycle.onServiceConnected()
        overlayAttached = true
        windowAlpha = 0f
        contentReady = false
        contentBlackout = false
        cover = Cover.NONE
        firstWakeAfterConnect = true
        lockOwed = false
        connectWakeOwnsDisplay = false // 重新绑定先清旧所有权（与生产 onServiceConnected 同构）
        connectWakeSleepObserved = false
        if (ConnectOcclusionPolicy.shouldArmConnectWake(interactive, keyguardShowing, storageMounted)) {
            // WO-07 4.5 + WO-02 阶段 A：键卫在显，或亮屏且存储已挂载（非开机自动绑定）→ 立即走
            // 同一套安全唤醒布防，不等系统迟到的 ACTION_SCREEN_ON 广播。
            connectWakeOwnsDisplay = true
            connectWakeSleepObserved = false
            logOp("connect_awake_wake")
            wakeFromScreenOn("connect")
        }
        checkInvariants()
    }

    // ---- 屏幕广播（服务侧） ----

    fun broadcastScreenOff() {
        if (!connected) return
        if (interactive) {
            // WO-07 4.1：面板已亮时到达的迟到 OFF 广播：不压黑、不换窗、不动揭幕/淡出状态。
            // WO-07 4.5 细化：被跳过的迟到 OFF 不得清 connect-awake 所有权（与随后的 ON 同属
            // 一次亮屏）；只有真熄屏（panelOff 时送达）才结束所有权。
            // WO-11 4.1：只有「本次亮屏已布防」（所有权在握 / 解锁淡出中 / 锁屏不透明盖住屏幕）
            // 才继续跳过；已解锁或锁屏还没布防（冷绑定 interactive 空档）立刻走一次亮屏布防并
            // 记下所有权，随后的迟到 ON 被 connect_wake 跳过、不再二次压黑。
            val lockedCovered = cycle.isLocked && (iconPreparedForWake || windowAlpha >= 0.99f)
            if (connectWakeOwnsDisplay && connectWakeSleepObserved) {
                // WO-02 阶段 A：connect_awake 布防后屏幕真睡过一次，迟到 OFF 属于那次真熄屏，
                // 按 WO-11 4.1 同一套重布防，随后迟到的 ON 仍由 connect_wake 跳过。
                connectWakeSleepObserved = false
                logOp("screen_off_recover_connect_slept locked=${cycle.isLocked}")
                wakeFromScreenOn("late_screen_off")
                checkInvariants()
                return
            }
            if (connectWakeOwnsDisplay || unlockPending || lockedCovered) {
                logOp("screen_off_stale_skip locked=${cycle.isLocked} pending=$unlockPending prepared=$iconPreparedForWake")
                return
            }
            logOp("screen_off_recover locked=${cycle.isLocked} pending=$unlockPending prepared=$iconPreparedForWake windowAlpha=$windowAlpha")
            connectWakeOwnsDisplay = true
            connectWakeSleepObserved = false
            wakeFromScreenOn("late_screen_off")
            checkInvariants()
            return
        }
        connectWakeOwnsDisplay = false
        connectWakeSleepObserved = false
        logOp("screen_off_broadcast locked=${cycle.isLocked} pending=$unlockPending prepared=$iconPreparedForWake")
        cancelRevealCallbacks()
        cancelRevealAnimator()
        cover = Cover.BLACK
        logOp("hold_cover_black")
        if (cycle.isLocked) {
            if (iconPreparedForWake) {
                windowAlpha = 1f
                blackoutFrame()
            } else if (unlockPending) {
                prepareIconOnlyForWake()
            } else {
                windowAlpha = 1f
                blackoutForSleep()
                iconPreparedForWake = false
            }
        } else {
            prepareIconOnlyForWake()
        }
        armForNextScreenOn()
        checkInvariants()
    }

    fun broadcastScreenOn() {
        if (!connected) return
        if (connectWakeOwnsDisplay) {
            connectWakeOwnsDisplay = false
            connectWakeSleepObserved = false
            logOp("screen_on_dup_skip connect_wake")
            return
        }
        if (lockScreenSettledAwake()) {
            logOp("screen_on_dup_skip settled")
            return
        }
        wakeFromScreenOn("broadcast")
        checkInvariants()
    }

    /** WO-07 4.1：仅当锁屏已完整稳定显示才认定迟到的 ON 是重复投递（与生产判定同构）。 */
    private fun lockScreenSettledAwake(): Boolean {
        if (!interactive) return false
        if (!cycle.isLocked || unlockPending || iconPreparedForWake) return false
        if (!contentReady || contentBlackout) return false
        if (cover != Cover.OPEN) return false
        return overlayAttached && windowAlpha >= 0.999f
    }

    /** 与生产 handleWakeFromScreenOn 同构：连接抢先与亮屏广播共用。 */
    private fun wakeFromScreenOn(source: String) {
        val coldWake = firstWakeAfterConnect
        firstWakeAfterConnect = false
        coldWakeObserved = coldWake
        wakeCycleStartedAt = sched.now
        logOp("screen_on_broadcast cold=$coldWake pending=$unlockPending prepared=$iconPreparedForWake source=$source")
        val pendingUnlockAtWake = unlockPending
        if (!cycle.isLocked) cycle.lockNow()
        clearPendingUnlock()
        lockOwed = true
        if (pendingUnlockAtWake) {
            logOp("reset_hide_window")
            windowAlpha = 0f
            iconPreparedForWake = false
        }
        // WO-11 4.4：生产在 blackout 之前 cancelLockRevealAnimations()——上一轮残余揭幕动画
        // 不再写 bg/content。负向变体保留旧行为（不取消），让残余动画在本次黑场里继续涨。
        if (!buggyKeepStaleReveal) cancelRevealAnimator()
        blackoutFrame()
        windowAlpha = 1f
        logOp("reset_show_window")
        cover = Cover.BLACK
        logOp("reset_cover_black")
        cancelRevealCallbacks()
        revealHandle = sched.postDelayed(WAKE_BLACK_HOLD_MS) { deferredWakeReveal() }
    }

    private fun armForNextScreenOn() {
        cancelPendingUnlock()
        cycle.onScreenOff()
        resetPressesSim()
        lockOwed = true
    }

    private fun prepareIconOnlyForWake() {
        if (!cycle.isLocked) cycle.lockNow()
        overlayAttached = true
        clearPendingUnlock()
        cancelRevealAnimator()
        contentBlackout = false
        contentReady = false
        iconPreparedForWake = true
        blackoutFrame()
        windowAlpha = 1f
        logOp("window_alpha=1")
    }

    private fun blackoutForSleep() {
        cancelRevealCallbacks()
        cancelRevealAnimator()
        cover = Cover.BLACK
        blackoutFrame()
    }

    private fun blackoutFrame() {
        logOp("blackout_frame")
        contentReady = false
        contentBlackout = true
        bgAlpha = 0f
        contentAlpha = 0f
    }

    private fun cancelRevealCallbacks() {
        revealHandle?.cancel()
        revealHandle = null
        coverPollHandle?.cancel()
        coverPollHandle = null
        coverOpenHandle?.cancel()
        coverOpenHandle = null
        if (cover == Cover.OPENING) cover = Cover.BLACK
    }

    // WO-11：揭幕淡入动画（content/bg 0→1，REVEAL_CONTENT_MS + contentStallMs）。与生产
    // cancelLockRevealAnimations 对应，只有代际仍是当前的 tick 才写层；完成后置 contentReady。
    private fun cancelRevealAnimator() {
        revealAnimGen++
        revealAnimHandle?.cancel()
        revealAnimHandle = null
        revealAnimActive = false
    }

    private fun startRevealAnimator() {
        cancelRevealAnimator()
        revealAnimActive = true
        revealAnimStartAt = sched.now
        val gen = revealAnimGen
        val totalMs = (REVEAL_CONTENT_MS + contentStallMs).coerceAtLeast(1L)
        fun tick() {
            if (gen != revealAnimGen) return
            val elapsed = sched.now - revealAnimStartAt
            val a = (elapsed.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
            bgAlpha = a
            contentAlpha = a
            if (elapsed >= totalMs) {
                contentReady = true
                revealAnimActive = false
            } else {
                revealAnimHandle = sched.postDelayed(REVEAL_FADE_TICK_MS) { tick() }
            }
        }
        revealAnimHandle = sched.postDelayed(REVEAL_FADE_TICK_MS) { tick() }
    }

    private fun deferredWakeReveal() {
        if (!cycle.isLocked) return
        if (!interactive) {
            if (connectWakeOwnsDisplay) connectWakeSleepObserved = true
            return
        }
        revealStarts++
        logOp("reveal_after_black")
        overlayAttached = true
        windowAlpha = 1f
        contentBlackout = false
        contentReady = false
        iconPreparedForWake = false
        revealStartAt = sched.now
        coverPressDeferStartedAt = 0L
        forcedOpenAfterBudget = false
        forcedOpenWithPressInProgress = false
        settledBeforeOpen = false
        if (buggyRevealIncompleteContent) {
            cover = Cover.OPENING
            coverOpenHandle = sched.postDelayed(COVER_OPEN_MS) {
                if (cover == Cover.OPENING) cover = Cover.OPEN
            }
            return
        }
        // 内容淡入（可叠加 contentStallMs 模拟卡顿）；开盖由轮询按内容就绪/强制预算决定（生产
        // openWakeCoverWhenReady + forceOpenCoverWatchdog + WO-07 4.3 三击延迟）。
        startRevealAnimator()
        scheduleCoverPoll()
    }

    private fun scheduleCoverPoll() {
        coverPollHandle?.cancel()
        coverPollHandle = sched.postDelayed(WAKE_COVER_CONTENT_POLL_MS) { coverPoll() }
    }

    private fun coverPoll() {
        if (!cycle.isLocked) return
        if (!interactive) {
            if (connectWakeOwnsDisplay) connectWakeSleepObserved = true
            return
        }
        if (unlockPending) {
            // 解锁进行中不揭盖（生产 openWakeCoverWhenReady 的 unlockPending 分支）
            scheduleCoverPoll()
            return
        }
        if (cover != Cover.BLACK) return
        if (contentReady) {
            openCoverNormal()
            return
        }
        val waited = sched.now - revealStartAt
        if (waited < WAKE_COVER_CONTENT_MAX_MS) {
            scheduleCoverPoll()
            return
        }
        // 已过内容预算：三击进行中先延迟（WO-07 4.3），超时/上限后才强制揭盖
        if (!buggyIgnorePressDefer && shouldDeferCoverOpenForPress()) {
            scheduleCoverPoll()
            return
        }
        if (triplePressInProgress()) forcedOpenWithPressInProgress = true
        logOp("cover_open_forced waited=$waited content=$contentAlpha")
        forcedOpenAfterBudget = true
        // WO-11 4.3：生产在开盖前 finishRevealForForcedCoverOpen()——内容未拉齐时在闭合的
        // 黑封面后把揭幕收口成完整不透明锁屏（content/bg=1、scrim=0、window/overlay=1）。
        if (!buggyForcedOpenWithoutSettle) {
            logOp("cover_open_settle content=$contentAlpha")
            cancelRevealAnimator()
            bgAlpha = 1f
            contentAlpha = 1f
            contentBlackout = false
            contentReady = true
            settledBeforeOpen = true
        }
        startCoverOpening()
    }

    private fun shouldDeferCoverOpenForPress(): Boolean {
        val now = sched.now
        if (!triplePressInProgress()) {
            coverPressDeferStartedAt = 0L
            return false
        }
        if (coverPressDeferStartedAt == 0L) {
            coverPressDeferStartedAt = now
            logOp("cover_open_deferred_press count=${presses.count}")
        }
        return now - coverPressDeferStartedAt < WAKE_COVER_PRESS_DEFER_MAX_MS
    }

    private fun triplePressInProgress(): Boolean =
        presses.count in 1 until 3 && pressProgressAt > 0L &&
            sched.now - pressProgressAt <= MAX_PRESS_GAP_MS

    private fun openCoverNormal() {
        if (cover != Cover.BLACK) return
        startCoverOpening()
    }

    private fun startCoverOpening() {
        if (cover != Cover.BLACK) return
        cover = Cover.OPENING
        logOp("cover_open_start")
        coverOpenHandle = sched.postDelayed(COVER_OPEN_MS) {
            if (cover == Cover.OPENING) {
                cover = Cover.OPEN
                logOp("cover_open_end")
            }
        }
    }

    // ---- 三击解锁 ----

    fun pressA() {
        if (!connected || !cycle.isLocked) return
        val now = sched.now
        val complete = presses.recordPress(KEYCODE_A, now)
        logOp("press count=${presses.count} complete=$complete")
        if (complete) {
            pressProgressAt = 0L
            triggerUnlock()
        } else {
            pressProgressAt = now
            resetPressHandle?.cancel()
            resetPressHandle = sched.postDelayed(MAX_PRESS_GAP_MS) {
                if (!unlockPending) {
                    logOp("press_timeout")
                    resetPressesSim()
                }
            }
        }
    }

    private fun resetPressesSim() {
        resetPressHandle?.cancel()
        resetPressHandle = null
        presses.reset()
        pressProgressAt = 0L
    }

    private fun triggerUnlock(delayMs: Long = FADE_DELAY_MS) {
        if (!cycle.isLocked || unlockPending) return
        unlockPending = true
        panelWentDarkDuringUnlock = false
        logOp("unlock_start")
        // WO-11 4.2：生产 unlock() 在 cancelLockRevealAnimations() 前调
        // completeRevealUnderClosedCoverForUnlock()——揭幕未完成且黑封面仍整幅闭合时，在盖后
        // 把内容拉齐成完整锁屏再淡出；封面已开时不拉齐。bg 只在唤醒后 ≥WAKE_BLACK_HOLD_MS+140
        // 时才抬到 1（否则 flash 守卫 WALLPAPER_EARLY 口径会按 bg≥0.90 误报）。
        // 负向变体跳过拉齐（S2a-T2 GAP）。
        if (revealAnimActive && cover == Cover.BLACK && !contentReady && !buggyNoRevealSnapOnUnlock) {
            val raiseBg = wakeCycleStartedAt < 0L ||
                sched.now - wakeCycleStartedAt >= WAKE_BLACK_HOLD_MS + 140L
            logOp("unlock_complete_reveal_under_cover content=$contentAlpha raise_bg=$raiseBg")
            contentAlpha = 1f
            contentBlackout = false
            contentReady = true
            if (raiseBg) bgAlpha = 1f
        }
        cancelRevealAnimator()
        resetPressesSim()
        startFadeHandle?.cancel()
        startFadeHandle = sched.postDelayed(delayMs) { fadeOutAndFinishUnlock() }
        watchdogHandle?.cancel()
        watchdogHandle = sched.postDelayed(delayMs + FADE_MS + UNLOCK_WATCHDOG_EXTRA_MS) {
            if (unlockPending) clearPendingUnlock()
        }
    }

    private fun fadeOutAndFinishUnlock() {
        if (!unlockPending) return
        if (!cycle.isLocked) {
            logOp("unlock_fade_dropped")
            clearPendingUnlock()
            return
        }
        logOp("unlock_fade_begin")
        if (!buggyIgnorePanelDark && (panelWentDarkDuringUnlock || !interactive)) {
            // WO-04 缺口1: 淡出开始前面板已断电/曾断电 → 不进入淡出，直接走中断分支恢复不透明锁屏
            logOp("unlock_fade_aborted")
            finishUnlock(force = false)
            return
        }
        fadeStarts++
        fadeGuard.cancel()
        fadeRun?.cancel()
        val token = fadeGuard.begin()
        fadeActive = true
        if (buggyDropBackdropOnFade) {
            // 负向变体：淡出一开始就把不透明底拿掉，浮层变成可透视
            contentReady = false
            contentBlackout = false
        }
        val run = FadeRun(token)
        fadeRun = run
        run.start()
    }

    /**
     * WO-07 4.2：两段淡出。可中止段（FADE_ABORT_MS，1.0→FLOOR）结束时提交解锁；
     * 提交后由 finishUnlock → startUnlockFadeTail 续跑收尾段（FLOOR→0），结束时才 hide。
     */
    private inner class FadeRun(startToken: Long) {
        private val startedAt = sched.now
        private var tickHandle: VirtualScheduler.Handle? = null
        private var token = startToken
        private var finished = false
        private var tailStartedAt = 0L
        var cancelled = false
            private set
        var committed = false
            private set

        fun start() {
            scheduleTick()
        }

        private fun scheduleTick() {
            tickHandle = sched.postDelayed(FADE_TICK_MS) { tick() }
        }

        private fun tick() {
            if (cancelled || finished) return
            if (!committed) {
                // buggyNoFadeFloor：旧单段淡出（150ms，1.0→0，未提交就低于地板）
                val abortMs = if (buggyNoFadeFloor) FADE_MS else FADE_ABORT_MS
                val floor = if (buggyNoFadeFloor) 0f else FADE_FLOOR
                val elapsed = sched.now - startedAt
                val fraction = (elapsed.toFloat() / abortMs.toFloat()).coerceIn(0f, 1f)
                if (fadeGuard.isCurrent(token)) {
                    windowAlpha = 1f - (1f - floor) * fraction
                }
                if (fraction >= 1f) {
                    onFadeEnd(token)
                } else {
                    scheduleTick()
                }
            } else {
                val elapsed = sched.now - tailStartedAt
                val fraction = (elapsed.toFloat() / FADE_TAIL_MS.toFloat()).coerceIn(0f, 1f)
                if (fadeGuard.isCurrent(token)) {
                    windowAlpha = FADE_FLOOR * (1f - fraction)
                }
                if (fraction >= 1f) {
                    finished = true
                    onFadeTailEnd(token)
                } else {
                    scheduleTick()
                }
            }
        }

        fun beginTail() {
            if (cancelled || finished) return
            committed = true
            token = fadeGuard.begin()
            tailStartedAt = sched.now
            scheduleTick()
        }

        fun markFinished() {
            finished = true
            tickHandle?.cancel()
        }

        fun cancel() {
            if (cancelled || finished) return
            cancelled = true
            tickHandle?.cancel()
            // Android ValueAnimator.cancel() 同样会同步跑结束监听
            if (committed) {
                onFadeTailEnd(token)
            } else {
                onFadeEnd(token)
            }
        }
    }

    private fun onFadeEnd(token: Long) {
        if (!fadeGuard.isCurrent(token)) {
            logOp("unlock_fade_end_stale")
            if (buggyStaleCancelFinishesUnlock) finishUnlock(force = true)
            return
        }
        logOp("unlock_fade_end")
        fadeGuard.cancel()
        if (unlockPending) finishUnlock(force = false)
        val run = fadeRun
        if (run != null && !run.committed && !run.cancelled) {
            // 未进入收尾段（中断/未锁定等）：淡出流程到此结束
            run.markFinished()
            fadeRun = null
            fadeActive = false
        }
    }

    private fun startUnlockFadeTail() {
        val run = fadeRun
        if (run == null || run.committed || run.cancelled) {
            hideLockOverlay()
            return
        }
        logOp("unlock_fade_tail_start alpha=$windowAlpha")
        run.beginTail()
    }

    private fun onFadeTailEnd(token: Long) {
        if (!fadeGuard.isCurrent(token)) {
            logOp("unlock_fade_tail_end_stale")
            return
        }
        fadeGuard.cancel()
        logOp("unlock_fade_tail_end")
        hideLockOverlay()
    }

    private fun finishUnlock(force: Boolean) {
        if (!unlockPending && !force) return
        unlockPending = false
        val interrupted = !buggyIgnorePanelDark && (panelWentDarkDuringUnlock || !interactive)
        panelWentDarkDuringUnlock = false
        logOp("unlock_finish locked=${cycle.isLocked} interactive=$interactive interrupted=$interrupted")
        if (!cycle.isLocked) {
            finishUnlockCount++
            resetPressesSim()
            hideLockOverlay()
            return
        }
        if (interrupted) {
            // WO-04 缺口1: 与生产 finishUnlock 中断分支同构 —— 不调 cycle.unlock()、不
            // hideLockOverlay()；锁周期保持、黑封面压顶、恢复不透明 icon-only 垫帧。
            finishInterruptedCount++
            logOp("unlock_interrupted")
            cycle.lockNow()
            resetPressesSim()
            cover = Cover.BLACK
            logOp("hold_cover_black")
            prepareIconOnlyForWake()
            return
        }
        finishUnlockCount++
        connectWakeOwnsDisplay = false // 解锁提交即结束抢先唤醒所有权（与生产 finishUnlock 同构）
        connectWakeSleepObserved = false
        cycle.unlock()
        unlockedByUser = true
        lockOwed = false
        iconPreparedForWake = false
        resetPressesSim()
        // WO-07 4.2: 提交；隐藏推迟到收尾段结束（无在途淡出时直接 hide）。
        startUnlockFadeTail()
    }

    fun cancelPendingUnlock() {
        val restore = unlockPending
        clearPendingUnlock()
        if (restore) {
            logOp("restore_overlay_opaque")
            windowAlpha = 1f
        }
    }

    private fun clearPendingUnlock() {
        unlockPending = false
        panelWentDarkDuringUnlock = false
        watchdogHandle?.cancel()
        watchdogHandle = null
        startFadeHandle?.cancel()
        startFadeHandle = null
        fadeGuard.cancel()
        fadeRun?.cancel()
        fadeRun = null
        fadeActive = false
    }

    private fun hideLockOverlay() {
        if (!overlayAttached) return
        cancelRevealCallbacks()
        cancelRevealAnimator()
        clearPendingUnlock()
        logOp("hide_window_alpha_0")
        windowAlpha = 0f
        contentReady = false
        contentBlackout = false
        bgAlpha = 0f
        contentAlpha = 0f
        logOp("hide_release_cover")
        cover = Cover.NONE
        hideLockOverlayCount++
    }

    // ---- 无可见泄露不变量 ----

    fun checkInvariants() {
        if (unlockPending && !connected) violation("pending_while_disconnected")
        if (unlockPending && !cycle.isLocked) violation("pending_while_unlocked")
        // WO-07 4.2：未提交（unlockPending）的淡出期间窗口 alpha 不得低于地板：合成器在面板
        // 变暗期会冻住最后一帧，α 掉到键卫占优区（≲0.34）就是 S2b/S2c 的露键卫。
        if (unlockPending && fadeActive && windowAlpha < FADE_FLOOR - 0.001f) {
            violation("fade_below_abort_floor alpha=$windowAlpha")
        }
        if (!connected || !panelLit) return
        // WO-11 4.4：flash 守卫 WALLPAPER_EARLY 口径——唤醒后 elapsed < WAKE_BLACK_HOLD_MS+120
        // 内 bg 已 ≥0.90（哪怕被 scrim=1 盖住：残余揭幕动画或提前淡入）。
        if (wakeCycleStartedAt >= 0L && bgAlpha >= 0.90f &&
            sched.now - wakeCycleStartedAt < WAKE_BLACK_HOLD_MS + 120L
        ) {
            violation("wallpaper_early elapsed=${sched.now - wakeCycleStartedAt} bg=$bgAlpha")
        }
        // WO-11 4.2：淡出已开始而内容未拉齐 = flash 守卫的 GAP 口径（S2a-T2：scrim=0、封面放盖
        // 后窗内只剩 content≈0.05 的残影）。不随 cover 状态放行：黑封面闭合时同样算；内容完整
        // 时淡出合法（与旧逻辑同口径直接返回）。
        if (fadeActive && windowAlpha > 0f) {
            if (!contentReady) violation("fade_without_opaque_backdrop")
            return
        }
        if (!lockOwed && !cycle.isLocked && !unlockPending) return
        when (cover) {
            Cover.BLACK -> return
            Cover.OPENING -> {
                // WO-11 4.3：进入开盖必须已是完整不透明内容——过 400ms 预算的强制揭盖会先在
                // 闭合的黑封面后收口（settledBeforeOpen）；没有收口就开在不完整内容上即违规
                // （WO-07 起 400ms 预算内的抢跑、WO-11 后强制路径漏收口都落在这里）。
                if (!contentReady) {
                    violation("cover_open_over_incomplete_content")
                }
                return
            }
            Cover.OPEN, Cover.NONE -> Unit
        }
        if (overlayAttached && windowAlpha >= 0.999f) {
            if (contentReady) return
            if (contentBlackout) {
                violation("black_frame_while_awake")
                return
            }
        }
        if (!cycle.isLocked && unlockedByUser) return
        violation(
            "underlay_visible_while_lock_owed alpha=$windowAlpha locked=${cycle.isLocked} " +
                "fade=$fadeActive pending=$unlockPending cover=$cover",
        )
    }

    fun pressTriple(secondGap: Long = 50L, thirdGap: Long = 50L): Long {
        pressA()
        runTo(now + secondGap)
        pressA()
        runTo(now + thirdGap)
        pressA()
        return now
    }

    fun assertLockVisibleOnScreen(context: String) {
        assertTrue("$context: 锁周期应为锁定", cycle.isLocked)
        assertFalse("$context: unlockPending 应已清", unlockPending)
        assertTrue("$context: 内容应完整不透明", contentReady)
        assertTrue("$context: 窗口 alpha 应为 1（实际 $windowAlpha）", windowAlpha >= 0.999f)
        assertEquals("$context: 幕布应已开启", Cover.OPEN, cover)
    }
}

private fun settledLockedSim(): LockTimelineSim {
    val sim = LockTimelineSim()
    sim.panelOn()
    sim.connect()
    sim.runTo(20)
    sim.sleepNow()
    sim.runTo(320)
    sim.wakeNow()
    sim.runTo(1500)
    sim.assertLockVisibleOnScreen("precondition")
    return sim
}
