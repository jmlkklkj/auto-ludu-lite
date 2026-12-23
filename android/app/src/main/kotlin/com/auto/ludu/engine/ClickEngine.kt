package com.auto.ludu.engine

import com.auto.ludu.model.ClickConfig
import com.auto.ludu.model.ClickPoint
import com.auto.ludu.model.EngineSnapshot
import com.auto.ludu.model.EngineState
import kotlin.math.max

interface Cancellable {
    fun cancel()
}

interface EngineScheduler {
    fun postDelayed(delayMs: Long, action: () -> Unit): Cancellable
    fun cancelAll()
}

interface EngineClock {
    fun elapsedRealtimeMs(): Long
}

interface GestureDispatcher {
    fun isReady(): Boolean
    fun dispatchTap(
        x: Float,
        y: Float,
        durationMs: Long,
        onResult: (completed: Boolean) -> Unit,
    ): Boolean
}

interface EngineListener {
    fun onSnapshotChanged(snapshot: EngineSnapshot)
    fun onPointTapped(pointIndexInConfig: Int, point: ClickPoint, totalClicks: Long) {}
    fun onSessionError(message: String) {}
    fun onSessionCompleted(totalClicks: Long, durationMs: Long) {}
}

/**
 * Deterministic, testable auto-click state machine.
 *
 * Uses a monotonic generation counter so Stop / Pause / Permission Revocation
 * immediately invalidate every queued runnable and in-flight gesture callback.
 */
class ClickEngine(
    private val dispatcher: GestureDispatcher,
    private val scheduler: EngineScheduler,
    private val clock: EngineClock,
    private val screenSizeProvider: () -> Pair<Int, Int>,
    private val listener: EngineListener,
    private val minEmitIntervalMs: Long = 50L,
) {
    private var state: EngineState = EngineState.IDLE
    private var activeConfig: ClickConfig = ClickConfig()
    private var activePointList: List<Pair<Int, ClickPoint>> = emptyList() // (originalIndex, point)

    private var sessionGeneration: Long = 0L
    private var nextEnabledIndex: Int = 0
    private var activeOriginalPointIndex: Int = -1
    private var currentRepeat: Int = 0
    private var totalClicks: Long = 0L
    private var accumulatedDurationMs: Long = 0L
    private var runSegmentStartMs: Long = 0L
    private var countdownEndMs: Long = 0L
    private var countdownRemainingMs: Long = 0L
    private var lastError: String? = null
    private var consecutiveFailures: Int = 0
    private var lastEmitMs: Long = -1L

    private var pendingStep: Cancellable? = null
    private var pendingTicker: Cancellable? = null
    private var pendingCountdown: Cancellable? = null

    fun currentState(): EngineState = state
    fun currentConfig(): ClickConfig = activeConfig

    fun snapshot(
        overlayVisible: Boolean = false,
        accessibilityEnabled: Boolean = dispatcher.isReady(),
        overlayPermissionGranted: Boolean = false,
        notificationsGranted: Boolean = true,
    ): EngineSnapshot {
        val (sw, sh) = screenSizeProvider()
        return EngineSnapshot(
            state = state,
            activePointIndex = activeOriginalPointIndex,
            totalClicks = totalClicks,
            sessionDurationMs = computeCurrentDurationMs(),
            currentRepeat = currentRepeat,
            targetRepeats = activeConfig.repeatCount,
            infinite = activeConfig.infinite,
            countdownRemainingMs = countdownRemainingMs,
            overlayVisible = overlayVisible,
            accessibilityEnabled = accessibilityEnabled,
            overlayPermissionGranted = overlayPermissionGranted,
            notificationsGranted = notificationsGranted,
            lastError = lastError,
            screenWidth = sw,
            screenHeight = sh,
            configId = activeConfig.id,
            configName = activeConfig.name,
        )
    }

    fun updateConfig(config: ClickConfig) {
        activeConfig = config
        if (state == EngineState.IDLE) {
            lastError = null
            emitSnapshot(force = true)
        } else {
            val updated = indexedEnabledPoints(config)
            if (updated.isEmpty()) {
                pause("All click points were disabled.")
                return
            }
            activePointList = updated
            if (nextEnabledIndex >= activePointList.size) {
                nextEnabledIndex = 0
            }
            emitSnapshot(force = true)
        }
    }

    /**
     * Starts a new clicking session, or resumes cleanly if currently PAUSED.
     * Prevents duplicate concurrent sessions.
     */
    fun start(config: ClickConfig = activeConfig, defaultStartDelayMs: Long = 0L): Boolean {
        if (state == EngineState.PAUSED) {
            return resume()
        }
        if (state == EngineState.RUNNING || state == EngineState.COUNTDOWN) {
            return false
        }

        if (!dispatcher.isReady()) {
            val msg = "Accessibility Service is not active. Enable AutoLudu Lite in Accessibility Settings."
            lastError = msg
            listener.onSessionError(msg)
            emitSnapshot(force = true)
            return false
        }

        val enabled = indexedEnabledPoints(config)
        if (enabled.isEmpty()) {
            val msg = "Add and enable at least one click point before starting."
            lastError = msg
            listener.onSessionError(msg)
            emitSnapshot(force = true)
            return false
        }

        activeConfig = config
        activePointList = enabled
        nextEnabledIndex = 0
        activeOriginalPointIndex = -1
        currentRepeat = 0
        totalClicks = 0L
        accumulatedDurationMs = 0L
        runSegmentStartMs = 0L
        lastError = null
        consecutiveFailures = 0

        cancelScheduledWork()
        sessionGeneration++
        val gen = sessionGeneration

        val effectiveDelayMs = if (config.startDelayMs > 0L) {
            config.startDelayMs
        } else {
            defaultStartDelayMs.coerceAtLeast(0L)
        }

        if (effectiveDelayMs > 0L) {
            state = EngineState.COUNTDOWN
            countdownEndMs = clock.elapsedRealtimeMs() + effectiveDelayMs
            countdownRemainingMs = effectiveDelayMs
            emitSnapshot(force = true)
            scheduleCountdownTick(gen)
        } else {
            beginRunning(gen)
        }
        return true
    }

    fun pause(reason: String? = null): Boolean {
        if (state != EngineState.RUNNING && state != EngineState.COUNTDOWN) {
            return false
        }
        sessionGeneration++
        cancelScheduledWork()

        if (state == EngineState.RUNNING && runSegmentStartMs > 0L) {
            accumulatedDurationMs += max(0L, clock.elapsedRealtimeMs() - runSegmentStartMs)
        }
        runSegmentStartMs = 0L
        countdownRemainingMs = 0L
        activeOriginalPointIndex = -1
        state = EngineState.PAUSED
        if (reason != null) {
            lastError = reason
            listener.onSessionError(reason)
        }
        emitSnapshot(force = true)
        return true
    }

    fun resume(): Boolean {
        if (state != EngineState.PAUSED) {
            return false
        }
        if (!dispatcher.isReady()) {
            val msg = "Accessibility Service is disconnected. Re-enable it to resume."
            lastError = msg
            listener.onSessionError(msg)
            emitSnapshot(force = true)
            return false
        }
        val enabled = indexedEnabledPoints(activeConfig)
        if (enabled.isEmpty()) {
            val msg = "No enabled click points available to resume."
            lastError = msg
            listener.onSessionError(msg)
            emitSnapshot(force = true)
            return false
        }
        activePointList = enabled
        if (nextEnabledIndex >= activePointList.size) {
            nextEnabledIndex = 0
        }
        lastError = null
        consecutiveFailures = 0
        cancelScheduledWork()
        sessionGeneration++
        beginRunning(sessionGeneration)
        return true
    }

    /**
     * Immediately stops clicking and cancels every queued runnable/callback.
     */
    fun stop(reason: String? = null) {
        if (state == EngineState.IDLE && pendingStep == null && pendingCountdown == null) {
            if (reason != null) {
                lastError = reason
                listener.onSessionError(reason)
                emitSnapshot(force = true)
            }
            return
        }
        state = EngineState.STOPPING
        sessionGeneration++
        cancelScheduledWork()

        if (runSegmentStartMs > 0L) {
            accumulatedDurationMs += max(0L, clock.elapsedRealtimeMs() - runSegmentStartMs)
        }
        runSegmentStartMs = 0L
        countdownRemainingMs = 0L
        activeOriginalPointIndex = -1
        nextEnabledIndex = 0
        consecutiveFailures = 0
        state = EngineState.IDLE
        lastError = reason
        if (reason != null) {
            listener.onSessionError(reason)
        }
        emitSnapshot(force = true)
    }

    fun onScreenLocked() {
        if (state == EngineState.RUNNING || state == EngineState.COUNTDOWN) {
            pause("Paused automatically because the screen was locked.")
        }
    }

    fun onServiceDisconnected() {
        if (state != EngineState.IDLE) {
            stop("Accessibility Service was disconnected. Clicking stopped.")
        }
    }

    fun onServiceInterrupted() {
        if (state == EngineState.RUNNING || state == EngineState.COUNTDOWN) {
            pause("Paused because the Accessibility Service was interrupted.")
        }
    }

    private fun beginRunning(gen: Long) {
        state = EngineState.RUNNING
        countdownRemainingMs = 0L
        runSegmentStartMs = clock.elapsedRealtimeMs()
        emitSnapshot(force = true)
        scheduleDurationTicker(gen)
        scheduleNextStep(gen, 0L)
    }

    private fun scheduleCountdownTick(gen: Long) {
        if (gen != sessionGeneration || state != EngineState.COUNTDOWN) return
        val remaining = countdownEndMs - clock.elapsedRealtimeMs()
        if (remaining <= 0L) {
            countdownRemainingMs = 0L
            beginRunning(gen)
            return
        }
        countdownRemainingMs = remaining
        emitSnapshot(force = true)
        val stepMs = remaining.coerceAtMost(200L)
        pendingCountdown = scheduler.postDelayed(stepMs) {
            scheduleCountdownTick(gen)
        }
    }

    private fun scheduleDurationTicker(gen: Long) {
        pendingTicker?.cancel()
        pendingTicker = scheduler.postDelayed(500L) {
            if (gen != sessionGeneration || state != EngineState.RUNNING) return@postDelayed
            emitSnapshot(force = false)
            scheduleDurationTicker(gen)
        }
    }

    private fun scheduleNextStep(gen: Long, delayMs: Long) {
        pendingStep?.cancel()
        pendingStep = scheduler.postDelayed(delayMs.coerceAtLeast(0L)) {
            executeStep(gen)
        }
    }

    private fun executeStep(gen: Long) {
        if (gen != sessionGeneration || state != EngineState.RUNNING) return

        if (!dispatcher.isReady()) {
            stop("Accessibility Service is no longer available. Clicking stopped.")
            return
        }

        if (activePointList.isEmpty()) {
            stop("No enabled click points left.")
            return
        }

        if (!activeConfig.infinite && currentRepeat >= activeConfig.repeatCount) {
            completeSession()
            return
        }

        val currentIdx = nextEnabledIndex.coerceIn(0, activePointList.lastIndex)
        val (originalIdx, point) = activePointList[currentIdx]
        val (sw, sh) = screenSizeProvider()
        val resolved = CoordinateMapper.resolve(point, sw, sh)
        val holdMs = point.holdDurationMs.coerceIn(10L, 2000L)
        val tapStartMs = clock.elapsedRealtimeMs()

        activeOriginalPointIndex = originalIdx

        var callbackHandled = false
        val dispatched = try {
            dispatcher.dispatchTap(resolved.x, resolved.y, holdMs) { completed ->
                if (callbackHandled) return@dispatchTap
                callbackHandled = true
                if (gen != sessionGeneration || state != EngineState.RUNNING) return@dispatchTap

                if (completed) {
                    consecutiveFailures = 0
                    totalClicks++
                    listener.onPointTapped(originalIdx, point, totalClicks)
                    advancePointAndSchedule(gen, tapStartMs, point)
                } else {
                    consecutiveFailures++
                    if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                        pause("Gesture dispatch was cancelled repeatedly. Check Accessibility Service or overlays.")
                    } else {
                        scheduleNextStep(gen, activeConfig.intervalMs.coerceAtLeast(MIN_POST_GESTURE_GAP_MS))
                    }
                }
            }
        } catch (_: Throwable) {
            false
        }

        if (!dispatched && !callbackHandled) {
            if (gen != sessionGeneration || state != EngineState.RUNNING) return
            consecutiveFailures++
            if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                stop("Failed to dispatch tap gestures. Re-enable Accessibility Service.")
            } else {
                scheduleNextStep(gen, RETRY_DELAY_MS)
            }
        }
    }

    private fun advancePointAndSchedule(gen: Long, tapStartMs: Long, executedPoint: ClickPoint) {
        val finishedCycle = nextEnabledIndex >= activePointList.lastIndex
        if (finishedCycle) {
            nextEnabledIndex = 0
            currentRepeat++
        } else {
            nextEnabledIndex++
        }

        if (!activeConfig.infinite && currentRepeat >= activeConfig.repeatCount) {
            completeSession()
            return
        }

        emitSnapshot(force = false)

        val targetCycleMs = if (executedPoint.delayAfterMs > 0L) {
            executedPoint.delayAfterMs.coerceIn(
                ClickConfig.MIN_INTERVAL_MS,
                ClickConfig.MAX_INTERVAL_MS,
            )
        } else {
            activeConfig.intervalMs.coerceIn(
                ClickConfig.MIN_INTERVAL_MS,
                ClickConfig.MAX_INTERVAL_MS,
            )
        }
        val elapsedMs = max(0L, clock.elapsedRealtimeMs() - tapStartMs)
        val remainingDelay = max(MIN_POST_GESTURE_GAP_MS, targetCycleMs - elapsedMs)
        scheduleNextStep(gen, remainingDelay)
    }

    private fun completeSession() {
        sessionGeneration++
        cancelScheduledWork()
        if (runSegmentStartMs > 0L) {
            accumulatedDurationMs += max(0L, clock.elapsedRealtimeMs() - runSegmentStartMs)
        }
        runSegmentStartMs = 0L
        countdownRemainingMs = 0L
        activeOriginalPointIndex = -1
        nextEnabledIndex = 0
        state = EngineState.IDLE
        emitSnapshot(force = true)
        listener.onSessionCompleted(totalClicks, accumulatedDurationMs)
    }

    private fun cancelScheduledWork() {
        pendingStep?.cancel()
        pendingStep = null
        pendingTicker?.cancel()
        pendingTicker = null
        pendingCountdown?.cancel()
        pendingCountdown = null
        scheduler.cancelAll()
    }

    private fun computeCurrentDurationMs(): Long {
        return if (state == EngineState.RUNNING && runSegmentStartMs > 0L) {
            accumulatedDurationMs + max(0L, clock.elapsedRealtimeMs() - runSegmentStartMs)
        } else {
            accumulatedDurationMs
        }
    }

    private fun emitSnapshot(force: Boolean) {
        val now = clock.elapsedRealtimeMs()
        if (!force && lastEmitMs >= 0L && (now - lastEmitMs) < minEmitIntervalMs) {
            return
        }
        lastEmitMs = now
        listener.onSnapshotChanged(snapshot())
    }

    private fun indexedEnabledPoints(config: ClickConfig): List<Pair<Int, ClickPoint>> {
        return config.points.mapIndexedNotNull { idx, pt ->
            if (pt.enabled) Pair(idx, pt) else null
        }
    }

    companion object {
        const val MIN_POST_GESTURE_GAP_MS = 10L
        const val RETRY_DELAY_MS = 120L
        const val MAX_CONSECUTIVE_FAILURES = 3
    }
}
