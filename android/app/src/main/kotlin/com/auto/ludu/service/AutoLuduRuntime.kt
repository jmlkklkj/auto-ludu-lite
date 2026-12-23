package com.auto.ludu.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
import com.auto.ludu.storage.NativeConfigStore
import com.auto.ludu.util.FeedbackHelper
import com.auto.ludu.util.PermissionHelper
import com.auto.ludu.util.ScreenMetricsHelper
import java.util.concurrent.CopyOnWriteArraySet

interface RuntimeObserver {
    fun onSnapshot(snapshot: EngineSnapshot) {}
    fun onConfigUpdated(config: ClickConfig, savedConfigs: List<ClickConfig>) {}
    fun onSettingsUpdated(settings: AppSettings) {}
    fun onPermissionsChanged(permissions: Map<String, Any>) {}
    fun onError(message: String) {}
    fun onPointTapped(pointIndex: Int, totalClicks: Long) {}
    fun onOpenRoute(route: String) {}
    fun onConfigurationChanged() {}
}

/**
 * Process-scoped coordinator uniting NativeConfigStore, ClickEngine,
 * AutoLuduAccessibilityService, OverlayForegroundService, and Flutter NativeBridge.
 */
class AutoLuduRuntime private constructor(context: Context) {

    val appContext: Context = context.applicationContext
    val store: NativeConfigStore = NativeConfigStore(appContext)
    val feedback: FeedbackHelper = FeedbackHelper(appContext)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val observers = CopyOnWriteArraySet<RuntimeObserver>()

    @Volatile
    private var dispatcherRef: GestureDispatcher? = null

    @Volatile
    var overlayVisible: Boolean = false
        private set

    private val delegatingDispatcher = object : GestureDispatcher {
        override fun isReady(): Boolean {
            val active = dispatcherRef ?: AutoLuduAccessibilityService.getInstance()
            return active?.isReady() == true
        }

        override fun dispatchTap(
            x: Float,
            y: Float,
            durationMs: Long,
            onResult: (completed: Boolean) -> Unit,
        ): Boolean {
            val active = dispatcherRef ?: AutoLuduAccessibilityService.getInstance() ?: return false
            return active.dispatchTap(x, y, durationMs, onResult)
        }
    }

    private val handlerScheduler = object : EngineScheduler {
        private val activeRunnables = mutableSetOf<Runnable>()

        override fun postDelayed(delayMs: Long, action: () -> Unit): Cancellable {
            lateinit var runnable: Runnable
            runnable = Runnable {
                activeRunnables.remove(runnable)
                action()
            }
            activeRunnables.add(runnable)
            mainHandler.postDelayed(runnable, delayMs.coerceAtLeast(0L))
            return object : Cancellable {
                override fun cancel() {
                    activeRunnables.remove(runnable)
                    mainHandler.removeCallbacks(runnable)
                }
            }
        }

        override fun cancelAll() {
            activeRunnables.forEach { mainHandler.removeCallbacks(it) }
            activeRunnables.clear()
        }
    }

    private val systemClock = object : EngineClock {
        override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
    }

    val engine: ClickEngine = ClickEngine(
        dispatcher = delegatingDispatcher,
        scheduler = handlerScheduler,
        clock = systemClock,
        screenSizeProvider = {
            val sz = ScreenMetricsHelper.getRealScreenSize(appContext)
            Pair(sz.width, sz.height)
        },
        listener = object : EngineListener {
            override fun onSnapshotChanged(snapshot: EngineSnapshot) {
                val enriched = enrichSnapshot(snapshot)
                observers.forEach { it.onSnapshot(enriched) }
            }

            override fun onPointTapped(pointIndexInConfig: Int, point: ClickPoint, totalClicks: Long) {
                val settings = store.loadSettings()
                if (settings.soundFeedback) {
                    feedback.performClickSound()
                }
                observers.forEach { it.onPointTapped(pointIndexInConfig, totalClicks) }
            }

            override fun onSessionError(message: String) {
                observers.forEach { it.onError(message) }
            }

            override fun onSessionCompleted(totalClicks: Long, durationMs: Long) {
                val settings = store.loadSettings()
                if (settings.hapticFeedback) {
                    feedback.performHaptic(30L)
                }
            }
        },
    )

    init {
        engine.updateConfig(store.loadActiveConfig())
    }

    fun addObserver(observer: RuntimeObserver) {
        observers.add(observer)
    }

    fun removeObserver(observer: RuntimeObserver) {
        observers.remove(observer)
    }

    fun currentSnapshot(): EngineSnapshot = enrichSnapshot(engine.snapshot())

    private fun enrichSnapshot(base: EngineSnapshot): EngineSnapshot {
        val sz = ScreenMetricsHelper.getRealScreenSize(appContext)
        return base.copy(
            overlayVisible = overlayVisible,
            accessibilityEnabled = PermissionHelper.isAccessibilityServiceEnabled(appContext),
            overlayPermissionGranted = PermissionHelper.isOverlayPermissionGranted(appContext),
            notificationsGranted = PermissionHelper.isNotificationPermissionGranted(appContext),
            screenWidth = sz.width,
            screenHeight = sz.height,
        )
    }

    fun setOverlayVisible(visible: Boolean) {
        overlayVisible = visible
        val snap = currentSnapshot()
        observers.forEach { it.onSnapshot(snap) }
    }

    fun notifyPermissionsChanged() {
        val perms = PermissionHelper.getPermissionMap(appContext)
        observers.forEach { it.onPermissionsChanged(perms) }
        val snap = currentSnapshot()
        observers.forEach { it.onSnapshot(snap) }
    }

    fun onAccessibilityConnected(service: AutoLuduAccessibilityService) {
        dispatcherRef = service
        notifyPermissionsChanged()
    }

    fun onAccessibilityDisconnected() {
        dispatcherRef = null
        engine.onServiceDisconnected()
        notifyPermissionsChanged()
    }

    fun onAccessibilityInterrupted() {
        engine.onServiceInterrupted()
    }

    fun onScreenLocked() {
        engine.onScreenLocked()
    }

    fun onConfigurationChanged() {
        observers.forEach { it.onConfigurationChanged() }
        val snap = currentSnapshot()
        observers.forEach { it.onSnapshot(snap) }
    }

    fun saveActiveConfig(config: ClickConfig) {
        store.saveActiveConfig(config)
        engine.updateConfig(config)
        val saved = store.loadSavedConfigs()
        observers.forEach { it.onConfigUpdated(config, saved) }
    }

    fun saveConfigs(configs: List<ClickConfig>) {
        store.saveConfigs(configs)
        val active = store.loadActiveConfig()
        val matched = configs.firstOrNull { it.id == active.id }
        if (matched != null) {
            store.saveActiveConfig(matched)
            engine.updateConfig(matched)
        }
        observers.forEach { it.onConfigUpdated(store.loadActiveConfig(), configs) }
    }

    fun addPointAtScreenCoords(x: Float, y: Float, label: String? = null, delayAfterMs: Long = 1000L): ClickPoint {
        val sz = ScreenMetricsHelper.getRealScreenSize(appContext)
        val safeX = x.coerceIn(0f, (sz.width - 1).toFloat())
        val safeY = y.coerceIn(0f, (sz.height - 1).toFloat())
        val (nx, ny) = CoordinateMapper.normalize(safeX, safeY, sz.width, sz.height)
        val current = store.loadActiveConfig()
        val nextNumber = current.points.size + 1
        val point = ClickPoint(
            id = "pt_${System.currentTimeMillis()}_$nextNumber",
            label = label ?: "Point $nextNumber",
            x = safeX,
            y = safeY,
            normalizedX = nx,
            normalizedY = ny,
            enabled = true,
            delayAfterMs = delayAfterMs.coerceIn(ClickConfig.MIN_INTERVAL_MS, ClickConfig.MAX_INTERVAL_MS),
            holdDurationMs = current.pointHoldMs,
            screenWidth = sz.width,
            screenHeight = sz.height,
        )
        val updated = current.copy(points = current.points + point)
        saveActiveConfig(updated)
        return point
    }

    fun updatePointDelay(pointId: String, delayAfterMs: Long) {
        val safeDelay = delayAfterMs.coerceIn(ClickConfig.MIN_INTERVAL_MS, ClickConfig.MAX_INTERVAL_MS)
        val current = store.loadActiveConfig()
        val updatedPts = current.points.map { pt ->
            if (pt.id == pointId) pt.copy(delayAfterMs = safeDelay) else pt
        }
        saveActiveConfig(current.copy(points = updatedPts))
    }

    fun removeLastPoint(): Boolean {
        val current = store.loadActiveConfig()
        if (current.points.isEmpty()) return false
        saveActiveConfig(current.copy(points = current.points.dropLast(1)))
        return true
    }

    fun updatePointPosition(pointId: String, x: Float, y: Float) {
        val sz = ScreenMetricsHelper.getRealScreenSize(appContext)
        val safeX = x.coerceIn(0f, (sz.width - 1).toFloat())
        val safeY = y.coerceIn(0f, (sz.height - 1).toFloat())
        val (nx, ny) = CoordinateMapper.normalize(safeX, safeY, sz.width, sz.height)
        val current = store.loadActiveConfig()
        val updatedPts = current.points.map { pt ->
            if (pt.id == pointId) {
                pt.copy(
                    x = safeX,
                    y = safeY,
                    normalizedX = nx,
                    normalizedY = ny,
                    screenWidth = sz.width,
                    screenHeight = sz.height,
                )
            } else {
                pt
            }
        }
        saveActiveConfig(current.copy(points = updatedPts))
    }

    fun togglePointEnabled(pointId: String) {
        val current = store.loadActiveConfig()
        val updatedPts = current.points.map { pt ->
            if (pt.id == pointId) pt.copy(enabled = !pt.enabled) else pt
        }
        saveActiveConfig(current.copy(points = updatedPts))
    }

    fun deletePoint(pointId: String) {
        val current = store.loadActiveConfig()
        val updatedPts = current.points.filterNot { it.id == pointId }
        saveActiveConfig(current.copy(points = updatedPts))
    }

    fun saveSettings(settings: AppSettings) {
        store.saveSettings(settings)
        observers.forEach { it.onSettingsUpdated(settings) }
    }

    fun resetSettings(): AppSettings {
        val defaults = store.resetSettings()
        observers.forEach { it.onSettingsUpdated(defaults) }
        return defaults
    }

    fun startClicking(configOverride: ClickConfig? = null): Boolean {
        val settings = store.loadSettings()
        if (configOverride != null) {
            saveActiveConfig(configOverride)
        }
        val active = store.loadActiveConfig()
        val ok = engine.start(active, defaultStartDelayMs = settings.startCountdownSec * 1000L)
        if (ok && settings.hapticFeedback) {
            feedback.performHaptic(22L)
        }
        return ok
    }

    fun pauseOrResumeClicking(): Boolean {
        val settings = store.loadSettings()
        val ok = when (engine.currentState()) {
            com.auto.ludu.model.EngineState.RUNNING,
            com.auto.ludu.model.EngineState.COUNTDOWN -> engine.pause()
            com.auto.ludu.model.EngineState.PAUSED -> engine.resume()
            else -> false
        }
        if (ok && settings.hapticFeedback) {
            feedback.performHaptic(16L)
        }
        return ok
    }

    fun stopClicking() {
        val settings = store.loadSettings()
        engine.stop()
        if (settings.hapticFeedback) {
            feedback.performHaptic(24L)
        }
    }

    fun requestOpenRoute(route: String) {
        observers.forEach { it.onOpenRoute(route) }
    }

    companion object {
        @Volatile
        private var instance: AutoLuduRuntime? = null

        fun get(context: Context): AutoLuduRuntime {
            return instance ?: synchronized(this) {
                instance ?: AutoLuduRuntime(context).also { instance = it }
            }
        }
    }
}
