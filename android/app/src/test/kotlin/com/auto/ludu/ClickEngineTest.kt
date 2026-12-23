package com.auto.ludu

import com.auto.ludu.engine.Cancellable
import com.auto.ludu.engine.ClickEngine
import com.auto.ludu.engine.CoordinateMapper
import com.auto.ludu.engine.EngineClock
import com.auto.ludu.engine.EngineListener
import com.auto.ludu.engine.EngineScheduler
import com.auto.ludu.engine.GestureDispatcher
import com.auto.ludu.model.AppSettings
import com.auto.ludu.model.ClickConfig
import com.auto.ludu.model.ClickPoint
import com.auto.ludu.model.EngineSnapshot
import com.auto.ludu.model.EngineState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.PriorityQueue

class ClickEngineTest {

    private class FakeClock : EngineClock {
        var nowMs: Long = 1_000L
        override fun elapsedRealtimeMs(): Long = nowMs
    }

    private class FakeTask(
        val id: Long,
        val runAtMs: Long,
        val action: () -> Unit,
        var cancelled: Boolean = false,
    ) : Cancellable {
        override fun cancel() {
            cancelled = true
        }
    }

    private class FakeScheduler(private val clock: FakeClock) : EngineScheduler {
        private var nextId = 0L
        private val queue = PriorityQueue<FakeTask>(compareBy<FakeTask> { it.runAtMs }.thenBy { it.id })

        override fun postDelayed(delayMs: Long, action: () -> Unit): Cancellable {
            val task = FakeTask(nextId++, clock.nowMs + delayMs.coerceAtLeast(0L), action)
            queue.add(task)
            return task
        }

        override fun cancelAll() {
            queue.forEach { it.cancelled = true }
            queue.clear()
        }

        fun runDue(): Int {
            var count = 0
            while (queue.isNotEmpty() && queue.peek()!!.runAtMs <= clock.nowMs) {
                val task = queue.poll()!!
                if (!task.cancelled) {
                    task.action()
                    count++
                }
            }
            return count
        }

        fun advanceBy(ms: Long) {
            val target = clock.nowMs + ms
            while (true) {
                while (queue.isNotEmpty() && queue.peek()!!.cancelled) {
                    queue.poll()
                }
                val next = queue.peek() ?: break
                if (next.runAtMs > target) break
                clock.nowMs = next.runAtMs
                queue.poll()
                if (!next.cancelled) next.action()
            }
            clock.nowMs = target
        }

        fun pendingCount(): Int = queue.count { !it.cancelled }
    }

    private data class RecordedTap(
        val x: Float,
        val y: Float,
        val holdMs: Long,
        val timeMs: Long,
        val callback: (Boolean) -> Unit,
    )

    private class FakeDispatcher(
        private val clock: FakeClock,
        var ready: Boolean = true,
        var autoComplete: Boolean = true,
        var autoResult: Boolean = true,
        var returnDispatched: Boolean = true,
    ) : GestureDispatcher {
        val taps = mutableListOf<RecordedTap>()

        override fun isReady(): Boolean = ready

        override fun dispatchTap(
            x: Float,
            y: Float,
            durationMs: Long,
            onResult: (completed: Boolean) -> Unit,
        ): Boolean {
            if (!ready || !returnDispatched) return false
            val rec = RecordedTap(x, y, durationMs, clock.nowMs, onResult)
            taps.add(rec)
            if (autoComplete) {
                onResult(autoResult)
            }
            return true
        }
    }

    private class TestEnv(
        var screenWidth: Int = 1080,
        var screenHeight: Int = 2400,
    ) {
        val clock = FakeClock()
        val scheduler = FakeScheduler(clock)
        val dispatcher = FakeDispatcher(clock)
        val snapshots = mutableListOf<EngineSnapshot>()
        val errors = mutableListOf<String>()
        var completedCount: Int = 0
        var lastCompletedClicks: Long = 0

        val engine = ClickEngine(
            dispatcher = dispatcher,
            scheduler = scheduler,
            clock = clock,
            screenSizeProvider = { Pair(screenWidth, screenHeight) },
            listener = object : EngineListener {
                override fun onSnapshotChanged(snapshot: EngineSnapshot) {
                    snapshots.add(snapshot)
                }

                override fun onSessionError(message: String) {
                    errors.add(message)
                }

                override fun onSessionCompleted(totalClicks: Long, durationMs: Long) {
                    completedCount++
                    lastCompletedClicks = totalClicks
                }
            },
            minEmitIntervalMs = 0L,
        )
    }

    private fun point(
        id: String,
        x: Float,
        y: Float,
        enabled: Boolean = true,
        delayAfterMs: Long = 0L,
        holdMs: Long = 40L,
        sw: Int = 1080,
        sh: Int = 2400,
    ) = ClickPoint(
        id = id,
        label = id,
        x = x,
        y = y,
        normalizedX = x / (sw - 1),
        normalizedY = y / (sh - 1),
        enabled = enabled,
        delayAfterMs = delayAfterMs,
        holdDurationMs = holdMs,
        screenWidth = sw,
        screenHeight = sh,
    )

    @Test
    fun singlePointClickingDispatchesAtConfiguredCoordinatesAndInterval() {
        val env = TestEnv()
        val cfg = ClickConfig(
            points = listOf(point("p1", 540f, 1200f, holdMs = 35L)),
            intervalMs = 200L,
            repeatCount = 4,
            infinite = false,
        )

        assertTrue(env.engine.start(cfg))
        assertEquals(EngineState.RUNNING, env.engine.currentState())

        env.scheduler.advanceBy(1_000L)

        assertEquals(4, env.dispatcher.taps.size)
        assertEquals(1, env.completedCount)
        assertEquals(4L, env.lastCompletedClicks)
        assertEquals(EngineState.IDLE, env.engine.currentState())
        // Verify exact coordinates, hold duration, and 200ms spacing
        env.dispatcher.taps.forEach {
            assertEquals(540f, it.x, 0.01f)
            assertEquals(1200f, it.y, 0.01f)
            assertEquals(35L, it.holdMs)
        }
        assertEquals(200L, env.dispatcher.taps[1].timeMs - env.dispatcher.taps[0].timeMs)
        assertEquals(200L, env.dispatcher.taps[2].timeMs - env.dispatcher.taps[1].timeMs)
        assertEquals(200L, env.dispatcher.taps[3].timeMs - env.dispatcher.taps[2].timeMs)
    }

    @Test
    fun multiPointSequentialClickingSkipsDisabledPointsAndAppliesExtraDelay() {
        val env = TestEnv()
        val cfg = ClickConfig(
            points = listOf(
                point("p1", 100f, 200f, enabled = true, delayAfterMs = 100L),
                point("p2", 300f, 400f, enabled = false),
                point("p3", 500f, 600f, enabled = true, delayAfterMs = 0L),
            ),
            intervalMs = 150L,
            repeatCount = 2,
            infinite = false,
        )

        assertTrue(env.engine.start(cfg))
        env.scheduler.advanceBy(2_000L)

        assertEquals(4, env.dispatcher.taps.size)
        assertEquals(100f, env.dispatcher.taps[0].x, 0.01f)
        assertEquals(500f, env.dispatcher.taps[1].x, 0.01f)
        assertEquals(100f, env.dispatcher.taps[2].x, 0.01f)
        assertEquals(500f, env.dispatcher.taps[3].x, 0.01f)

        // p1 has delayAfterMs = 100ms -> exact 100ms before p3
        assertEquals(100L, env.dispatcher.taps[1].timeMs - env.dispatcher.taps[0].timeMs)
        // p3 has delayAfterMs = 0ms -> falls back to intervalMs = 150ms before p1 cycle 2
        assertEquals(150L, env.dispatcher.taps[2].timeMs - env.dispatcher.taps[1].timeMs)
    }

    @Test
    fun infiniteModeRunsLongSessionWithoutStopping() {
        val env = TestEnv()
        val cfg = ClickConfig(
            points = listOf(point("p1", 400f, 800f)),
            intervalMs = 100L,
            infinite = true,
        )

        assertTrue(env.engine.start(cfg))
        env.scheduler.advanceBy(50_000L) // 50 seconds at 10 Hz => 501 taps

        assertEquals(EngineState.RUNNING, env.engine.currentState())
        assertTrue("Expected >= 500 taps, got ${env.dispatcher.taps.size}", env.dispatcher.taps.size >= 500)
        assertEquals(0, env.completedCount)
    }

    @Test
    fun pauseAndResumePreserveCycleProgressAndTotalClicks() {
        val env = TestEnv()
        val cfg = ClickConfig(
            points = listOf(
                point("p1", 100f, 100f),
                point("p2", 200f, 200f),
            ),
            intervalMs = 100L,
            repeatCount = 2,
            infinite = false,
        )

        assertTrue(env.engine.start(cfg))
        env.scheduler.advanceBy(0L) // fires p1
        assertEquals(1, env.dispatcher.taps.size)

        assertTrue(env.engine.pause())
        assertEquals(EngineState.PAUSED, env.engine.currentState())
        env.scheduler.advanceBy(1_000L)
        assertEquals(1, env.dispatcher.taps.size) // no taps while paused

        assertTrue(env.engine.resume())
        assertEquals(EngineState.RUNNING, env.engine.currentState())
        env.scheduler.advanceBy(1_000L)

        // Should have fired p2, p1, p2 (total 4 taps across 2 cycles)
        assertEquals(4, env.dispatcher.taps.size)
        assertEquals(200f, env.dispatcher.taps[1].x, 0.01f)
        assertEquals(100f, env.dispatcher.taps[2].x, 0.01f)
        assertEquals(200f, env.dispatcher.taps[3].x, 0.01f)
        assertEquals(1, env.completedCount)
    }

    @Test
    fun immediateStopCancelsPendingWorkAndIgnoresLateGestureCallback() {
        val env = TestEnv()
        env.dispatcher.autoComplete = false
        val cfg = ClickConfig(
            points = listOf(point("p1", 250f, 250f)),
            intervalMs = 100L,
            infinite = true,
        )

        assertTrue(env.engine.start(cfg))
        env.scheduler.advanceBy(0L)
        assertEquals(1, env.dispatcher.taps.size)
        val staleCallback = env.dispatcher.taps[0].callback

        env.engine.stop()
        assertEquals(EngineState.IDLE, env.engine.currentState())
        assertEquals(0, env.scheduler.pendingCount())

        // Simulate stale OS callback firing AFTER stop
        staleCallback(true)
        env.scheduler.advanceBy(5_000L)
        assertEquals(1, env.dispatcher.taps.size)
        assertEquals(0L, env.engine.snapshot().totalClicks)
    }

    @Test
    fun startDelayCountdownPreventsEarlyTapsAndCancelsCleanly() {
        val env = TestEnv()
        val cfg = ClickConfig(
            points = listOf(point("p1", 100f, 100f)),
            intervalMs = 100L,
            startDelayMs = 2_000L,
            repeatCount = 1,
            infinite = false,
        )

        assertTrue(env.engine.start(cfg))
        assertEquals(EngineState.COUNTDOWN, env.engine.currentState())
        env.scheduler.advanceBy(1_500L)
        assertEquals(0, env.dispatcher.taps.size)

        // Stop during countdown should emit zero taps
        env.engine.stop()
        env.scheduler.advanceBy(2_000L)
        assertEquals(0, env.dispatcher.taps.size)

        // Fresh start completing countdown fires after 2000ms
        assertTrue(env.engine.start(cfg))
        env.scheduler.advanceBy(2_000L)
        assertEquals(1, env.dispatcher.taps.size)
        assertEquals(1, env.completedCount)
    }

    @Test
    fun preventsDuplicateSessionsWhenAlreadyRunning() {
        val env = TestEnv()
        val cfg = ClickConfig(points = listOf(point("p1", 50f, 50f)), intervalMs = 200L)

        assertTrue(env.engine.start(cfg))
        assertFalse(env.engine.start(cfg))
        assertEquals(EngineState.RUNNING, env.engine.currentState())
    }

    @Test
    fun handlesScreenLockAndServiceDisconnectionGracefully() {
        val env = TestEnv()
        val cfg = ClickConfig(points = listOf(point("p1", 50f, 50f)), intervalMs = 100L)

        assertTrue(env.engine.start(cfg))
        env.scheduler.advanceBy(100L)
        env.engine.onScreenLocked()
        assertEquals(EngineState.PAUSED, env.engine.currentState())
        assertTrue(env.errors.any { it.contains("locked", ignoreCase = true) })

        assertTrue(env.engine.resume())
        env.dispatcher.ready = false
        env.engine.onServiceDisconnected()
        assertEquals(EngineState.IDLE, env.engine.currentState())
        assertTrue(env.errors.any { it.contains("disconnected", ignoreCase = true) })
    }

    @Test
    fun pausesAfterRepeatedGestureCancellations() {
        val env = TestEnv()
        env.dispatcher.autoResult = false
        val cfg = ClickConfig(points = listOf(point("p1", 50f, 50f)), intervalMs = 50L)

        assertTrue(env.engine.start(cfg))
        env.scheduler.advanceBy(1_000L)

        assertEquals(EngineState.PAUSED, env.engine.currentState())
        assertEquals(ClickEngine.MAX_CONSECUTIVE_FAILURES, env.dispatcher.taps.size)
        assertNotNull(env.errors.lastOrNull())
    }

    @Test
    fun rejectsStartWhenAccessibilityDisabledOrNoPointsEnabled() {
        val env = TestEnv()
        env.dispatcher.ready = false
        val cfg = ClickConfig(points = listOf(point("p1", 10f, 10f)))
        assertFalse(env.engine.start(cfg))
        assertEquals(EngineState.IDLE, env.engine.currentState())

        env.dispatcher.ready = true
        val emptyCfg = ClickConfig(points = listOf(point("p1", 10f, 10f, enabled = false)))
        assertFalse(env.engine.start(emptyCfg))
        assertEquals(EngineState.IDLE, env.engine.currentState())
    }

    @Test
    fun coordinateMapperScalesAcrossScreenSizesAndClampsBounds() {
        val p = point("p1", 540f, 1200f, sw = 1080, sh = 2400)

        // Exact same screen
        val same = CoordinateMapper.resolve(p, 1080, 2400)
        assertEquals(540f, same.x, 0.01f)
        assertEquals(1200f, same.y, 0.01f)

        // Rotated landscape 2400x1080 => proportional midpoint
        val landscape = CoordinateMapper.resolve(p, 2400, 1080)
        assertEquals(1200f, landscape.x, 2f)
        assertEquals(540f, landscape.y, 2f)

        // Compact 720x1600 screen
        val small = CoordinateMapper.resolve(p, 720, 1600)
        assertEquals(360f, small.x, 2f)
        assertEquals(800f, small.y, 2f)

        // Panel clamp keeps panel strictly inside screen
        val clamped = CoordinateMapper.clampPanelPosition(-50, 9999, 200, 120, 1080, 2400)
        assertEquals(0, clamped.first)
        assertEquals(2280, clamped.second)
    }

    @Test
    fun modelsRoundTripJsonWithClamping() {
        val original = ClickConfig(
            id = "cfg_1",
            name = "Gaming Profile",
            points = listOf(point("p1", 320f, 640f, delayAfterMs = 80L, holdMs = 55L)),
            intervalMs = 125L,
            repeatCount = 25,
            infinite = false,
            startDelayMs = 3_000L,
            pointHoldMs = 55L,
        )
        val restored = ClickConfig.fromJson(original.toJson())
        assertEquals(original, restored)

        val settings = AppSettings(
            defaultIntervalMs = 5L, // below min 20ms -> clamped
            overlayOpacity = 0.1f, // below min 0.4 -> clamped
            overlayScale = 3.0f, // above max 1.35 -> clamped
            hapticFeedback = false,
            soundFeedback = true,
            startCountdownSec = 4,
            keepScreenAwake = true,
            panelX = 120,
            panelY = 480,
            panelMinimized = true,
        )
        val restoredSettings = AppSettings.fromJson(settings.toJson())
        assertEquals(ClickConfig.MIN_INTERVAL_MS, restoredSettings.defaultIntervalMs)
        assertEquals(0.40f, restoredSettings.overlayOpacity, 0.001f)
        assertEquals(1.35f, restoredSettings.overlayScale, 0.001f)
        assertTrue(restoredSettings.soundFeedback)
        assertTrue(restoredSettings.keepScreenAwake)
        assertTrue(restoredSettings.panelMinimized)
        assertEquals(120, restoredSettings.panelX)
        assertEquals(480, restoredSettings.panelY)
    }
}
