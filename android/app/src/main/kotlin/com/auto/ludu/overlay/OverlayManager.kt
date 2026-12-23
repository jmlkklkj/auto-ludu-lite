package com.auto.ludu.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.auto.ludu.MainActivity
import com.auto.ludu.engine.CoordinateMapper
import com.auto.ludu.model.AppSettings
import com.auto.ludu.model.ClickConfig
import com.auto.ludu.model.ClickPoint
import com.auto.ludu.model.EngineSnapshot
import com.auto.ludu.model.EngineState
import com.auto.ludu.service.AutoLuduRuntime
import com.auto.ludu.util.PermissionHelper
import com.auto.ludu.util.ScreenMetricsHelper
import kotlin.math.abs

/**
 * Lightweight native WindowManager overlay system hosting:
 * 1. Draggable floating control panel (Expanded + Compact modes)
 * 2. Numbered floating click markers (draggable when idle/paused, pass-through while running)
 * 3. Movable floating crosshair picker with Confirm/Cancel + live X/Y readout
 * 4. Quick-action inline popup for marker enable/disable/delete
 */
class OverlayManager(
    private val context: Context,
    private val runtime: AutoLuduRuntime,
    private val onRequestCloseOverlay: () -> Unit,
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var controlView: LinearLayout? = null
    private var controlParams: WindowManager.LayoutParams? = null
    private var statusDotView: View? = null
    private var counterTextView: TextView? = null
    private var startBtnView: TextView? = null
    private var pauseBtnView: TextView? = null
    private var stopBtnView: TextView? = null
    private var expandBtnView: TextView? = null
    private var expandedRow: LinearLayout? = null
    private var compactBadgeRow: LinearLayout? = null
    private var minimized: Boolean = false

    private val markerViews = mutableMapOf<String, View>()
    private val markerParams = mutableMapOf<String, WindowManager.LayoutParams>()
    private var quickMenuView: View? = null

    private var crosshairView: View? = null
    private var crosshairParams: WindowManager.LayoutParams? = null
    private var crosshairCoordLabel: TextView? = null

    private var currentSettings: AppSettings = runtime.store.loadSettings()
    private var currentConfig: ClickConfig = runtime.store.loadActiveConfig()
    private var currentSnapshot: EngineSnapshot = runtime.currentSnapshot()
    private var isShown = false

    private val overlayWindowType: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    fun show(): Boolean {
        if (!PermissionHelper.isOverlayPermissionGranted(context)) {
            runtime.requestOpenRoute("permissions")
            return false
        }
        if (isShown) {
            applySettings(runtime.store.loadSettings())
            renderSnapshot(runtime.currentSnapshot())
            syncMarkers(runtime.store.loadActiveConfig())
            return true
        }

        currentSettings = runtime.store.loadSettings()
        currentConfig = runtime.store.loadActiveConfig()
        currentSnapshot = runtime.currentSnapshot()
        minimized = currentSettings.panelMinimized

        val created = buildAndAttachControlPanel()
        if (!created) return false

        isShown = true
        syncMarkers(currentConfig)
        renderSnapshot(currentSnapshot)
        runtime.setOverlayVisible(true)
        return true
    }

    fun hide() {
        hideCrosshair()
        hideQuickMenu()
        removeAllMarkers()
        controlView?.let { safeRemoveView(it) }
        controlView = null
        controlParams = null
        statusDotView = null
        counterTextView = null
        startBtnView = null
        pauseBtnView = null
        stopBtnView = null
        expandBtnView = null
        expandedRow = null
        compactBadgeRow = null
        isShown = false
        runtime.setOverlayVisible(false)
    }

    fun isOverlayShowing(): Boolean = isShown

    fun applySettings(settings: AppSettings) {
        currentSettings = settings
        if (!isShown) return
        mainHandler.post {
            controlView?.let { view ->
                view.alpha = settings.overlayOpacity.coerceIn(0.40f, 1.0f)
                val scale = settings.overlayScale.coerceIn(0.75f, 1.35f)
                view.scaleX = scale
                view.scaleY = scale
                updateKeepScreenAwakeFlag(view)
            }
            clampControlPanelInsideScreen()
        }
    }

    fun renderSnapshot(snapshot: EngineSnapshot) {
        currentSnapshot = snapshot
        if (!isShown) return
        mainHandler.post {
            val isRunning = snapshot.state == EngineState.RUNNING
            val isCountdown = snapshot.state == EngineState.COUNTDOWN
            val isPaused = snapshot.state == EngineState.PAUSED
            val isBusy = isRunning || isCountdown

            if (isBusy && crosshairView != null) {
                hideCrosshair()
            }
            if (isBusy) {
                hideQuickMenu()
            }

            // Status dot color
            val dotColor = when (snapshot.state) {
                EngineState.RUNNING -> COLOR_EMERALD
                EngineState.COUNTDOWN -> COLOR_CYAN
                EngineState.PAUSED -> COLOR_AMBER
                else -> COLOR_MUTED
            }
            statusDotView?.background = circleDrawable(dotColor)

            // Counter / Countdown readout
            val labelText = when {
                isCountdown -> {
                    val secs = ((snapshot.countdownRemainingMs + 999) / 1000).coerceAtLeast(1)
                    "${secs}s"
                }
                snapshot.totalClicks > 0L -> formatClicks(snapshot.totalClicks)
                else -> "READY"
            }
            counterTextView?.text = labelText
            counterTextView?.setTextColor(
                when {
                    isCountdown -> COLOR_CYAN
                    isRunning -> COLOR_EMERALD
                    isPaused -> COLOR_AMBER
                    else -> COLOR_TEXT_SECONDARY
                }
            )

            // Update Start / Pause buttons visually
            startBtnView?.let { btn ->
                btn.alpha = if (isBusy) 0.45f else 1.0f
                btn.text = "▶"
                btn.contentDescription = if (isPaused) "Resume" else "Start"
            }
            pauseBtnView?.let { btn ->
                btn.text = if (isPaused) "▶" else "⏸"
                btn.setTextColor(if (isPaused) COLOR_CYAN else Color.WHITE)
                btn.background = roundedDrawable(
                    if (isPaused) Color.argb(65, 0, 212, 255) else Color.argb(45, 255, 255, 255),
                    dp(10).toFloat(),
                    if (isPaused) COLOR_CYAN else Color.TRANSPARENT,
                    dp(1),
                )
                btn.alpha = if (isBusy || isPaused) 1.0f else 0.55f
            }
            stopBtnView?.let { btn ->
                btn.alpha = if (isBusy || isPaused) 1.0f else 0.60f
            }

            // Update keep screen awake flag dynamically
            controlView?.let { updateKeepScreenAwakeFlag(it) }

            // Switch markers between draggable (idle/paused) and pass-through (running/countdown)
            updateMarkerTouchability(passThrough = isBusy)
        }
    }

    fun onPointTapped(pointIndex: Int) {
        if (!isShown) return
        val pt = currentConfig.points.getOrNull(pointIndex) ?: return
        mainHandler.post {
            val view = markerViews[pt.id] ?: return@post
            view.animate().cancel()
            view.scaleX = 1.24f
            view.scaleY = 1.24f
            view.animate()
                .scaleX(1.0f)
                .scaleY(1.0f)
                .setDuration(140L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    fun syncMarkers(config: ClickConfig) {
        currentConfig = config
        if (!isShown) return
        mainHandler.post {
            val sz = ScreenMetricsHelper.getRealScreenSize(context)
            val validIds = config.points.map { it.id }.toSet()

            // Remove stale markers
            val toRemove = markerViews.keys.filterNot { it in validIds }
            toRemove.forEach { id ->
                markerViews.remove(id)?.let { safeRemoveView(it) }
                markerParams.remove(id)
            }

            val isBusy = currentSnapshot.state == EngineState.RUNNING ||
                currentSnapshot.state == EngineState.COUNTDOWN
            val markerSize = dp(MARKER_SIZE_DP)

            config.points.forEachIndexed { index, pt ->
                val resolved = CoordinateMapper.resolve(pt, sz.width, sz.height)
                val targetX = (resolved.x - markerSize / 2f).toInt()
                val targetY = (resolved.y - markerSize / 2f).toInt()

                val existing = markerViews[pt.id]
                if (existing != null) {
                    val lp = markerParams[pt.id]
                    if (lp != null) {
                        lp.x = targetX
                        lp.y = targetY
                        applyMarkerFlags(lp, isBusy)
                        safeUpdateViewLayout(existing, lp)
                    }
                    styleMarkerView(existing as TextView, index + 1, pt.enabled, isBusy)
                } else {
                    val mv = createMarkerView(index + 1, pt, isBusy)
                    val lp = baseOverlayParams(markerSize, markerSize).apply {
                        x = targetX
                        y = targetY
                        applyMarkerFlags(this, isBusy)
                    }
                    if (safeAddView(mv, lp)) {
                        markerViews[pt.id] = mv
                        markerParams[pt.id] = lp
                    }
                }
            }
        }
    }

    fun onConfigurationChanged() {
        if (!isShown) return
        mainHandler.post {
            clampControlPanelInsideScreen()
            syncMarkers(runtime.store.loadActiveConfig())
            crosshairView?.let { cv ->
                val sz = ScreenMetricsHelper.getRealScreenSize(context)
                val lp = crosshairParams ?: return@let
                lp.x = ((sz.width - dp(CROSSHAIR_WIDTH_DP)) / 2).coerceAtLeast(0)
                lp.y = ((sz.height - dp(CROSSHAIR_HEIGHT_DP)) / 2).coerceAtLeast(0)
                safeUpdateViewLayout(cv, lp)
                updateCrosshairReadout()
            }
        }
    }

    fun enterAddPointMode() {
        if (!isShown && !show()) return
        if (currentSnapshot.state == EngineState.RUNNING ||
            currentSnapshot.state == EngineState.COUNTDOWN
        ) {
            runtime.stopClicking()
        }
        mainHandler.post {
            hideQuickMenu()
            if (crosshairView != null) {
                return@post
            }
            showCrosshairPicker()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildAndAttachControlPanel(): Boolean {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedDrawable(COLOR_PANEL_BG, dp(16).toFloat(), COLOR_BORDER, dp(1))
            setPadding(dp(6), dp(6), dp(6), dp(6))
            alpha = currentSettings.overlayOpacity.coerceIn(0.40f, 1.0f)
            scaleX = currentSettings.overlayScale.coerceIn(0.75f, 1.35f)
            scaleY = currentSettings.overlayScale.coerceIn(0.75f, 1.35f)
            elevation = dp(10).toFloat()
        }

        // Top drag / status row (always visible in both compact and expanded modes)
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }

        val dot = View(context).apply {
            background = circleDrawable(COLOR_MUTED)
        }
        statusDotView = dot
        headerRow.addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)).apply {
            marginEnd = dp(5)
        })

        val counterTv = TextView(context).apply {
            text = "READY"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTextColor(COLOR_TEXT_SECONDARY)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            maxLines = 1
        }
        counterTextView = counterTv
        headerRow.addView(counterTv, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            marginEnd = dp(4)
        })

        // Compact quick controls shown only when minimized
        val miniRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = if (minimized) View.VISIBLE else View.GONE
        }
        miniRow.addView(makePanelButton("▶", "Start", COLOR_CYAN, 28, 12) {
            handleStartAction()
        }, miniBtnParams())
        miniRow.addView(makePanelButton("⏹", "Stop", COLOR_CORAL, 28, 12) {
            handleStopAction()
        }, miniBtnParams())
        compactBadgeRow = miniRow
        headerRow.addView(miniRow)

        val expandBtn = makePanelButton(
            label = if (minimized) "⤢" else "—",
            desc = if (minimized) "Expand panel" else "Minimize panel",
            tint = COLOR_TEXT_SECONDARY,
            sizeDp = 26,
            textSp = 12,
        ) {
            toggleMinimized()
        }
        expandBtnView = expandBtn
        headerRow.addView(expandBtn, LinearLayout.LayoutParams(dp(26), dp(26)).apply {
            marginStart = dp(2)
        })

        root.addView(headerRow)

        // Expanded controls container
        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = if (minimized) View.GONE else View.VISIBLE
            setPadding(dp(2), dp(6), dp(2), dp(2))
        }

        val btnRow1 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val startBtn = makeActionChip("▶", "Start", COLOR_EMERALD) {
            handleStartAction()
        }
        startBtnView = startBtn
        btnRow1.addView(startBtn, chipParams())

        val pauseBtn = makeActionChip("⏸", "Pause or Resume", Color.WHITE) {
            handlePauseResumeAction()
        }
        pauseBtnView = pauseBtn
        btnRow1.addView(pauseBtn, chipParams())

        val stopBtn = makeActionChip("⏹", "Stop", COLOR_CORAL) {
            handleStopAction()
        }
        stopBtnView = stopBtn
        btnRow1.addView(stopBtn, chipParams(endMarginDp = 0))

        controls.addView(btnRow1)

        val btnRow2 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        btnRow2.addView(makeActionChip("+", "Add Point", COLOR_CYAN) {
            enterAddPointMode()
        }, chipParams())
        btnRow2.addView(makeActionChip("⚙", "Settings", COLOR_PURPLE) {
            openMainAppSettings()
        }, chipParams())
        btnRow2.addView(makeActionChip("✕", "Close overlay", COLOR_TEXT_SECONDARY) {
            handleCloseOverlay()
        }, chipParams(endMarginDp = 0))

        controls.addView(btnRow2, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            topMargin = dp(5)
        })

        expandedRow = controls
        root.addView(controls)

        // Make header and root background draggable while preserving child button taps
        attachDragListener(headerRow, root, savePosition = true)
        attachDragListener(root, root, savePosition = true)

        val sz = ScreenMetricsHelper.getRealScreenSize(context)
        val lp = baseOverlayParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            x = if (currentSettings.panelX >= 0) currentSettings.panelX else sz.width - dp(156)
            y = if (currentSettings.panelY >= 0) currentSettings.panelY else (sz.height * 0.32f).toInt()
            if (currentSettings.keepScreenAwake) {
                flags = flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            }
        }

        if (!safeAddView(root, lp)) return false
        controlView = root
        controlParams = lp
        root.post { clampControlPanelInsideScreen() }
        return true
    }

    private fun toggleMinimized() {
        minimized = !minimized
        val root = controlView ?: return
        root.animate().cancel()
        root.animate()
            .scaleX(currentSettings.overlayScale * 0.90f)
            .scaleY(currentSettings.overlayScale * 0.90f)
            .setDuration(90L)
            .withEndAction {
                expandedRow?.visibility = if (minimized) View.GONE else View.VISIBLE
                compactBadgeRow?.visibility = if (minimized) View.VISIBLE else View.GONE
                expandBtnView?.text = if (minimized) "⤢" else "—"
                expandBtnView?.contentDescription = if (minimized) "Expand panel" else "Minimize panel"
                root.animate()
                    .scaleX(currentSettings.overlayScale)
                    .scaleY(currentSettings.overlayScale)
                    .setDuration(120L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
                root.post { clampControlPanelInsideScreen() }
            }
            .start()
        val lp = controlParams
        if (lp != null) {
            runtime.store.updatePanelPosition(lp.x, lp.y, minimized)
        }
        tapFeedback()
    }

    private fun handleStartAction() {
        tapFeedback()
        runtime.startClicking()
    }

    private fun handlePauseResumeAction() {
        tapFeedback()
        runtime.pauseOrResumeClicking()
    }

    private fun handleStopAction() {
        tapFeedback()
        runtime.stopClicking()
    }

    private fun handleCloseOverlay() {
        tapFeedback()
        runtime.stopClicking()
        onRequestCloseOverlay()
    }

    private fun openMainAppSettings() {
        tapFeedback()
        runtime.requestOpenRoute("settings")
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_route", "settings")
        }
        runCatching { context.startActivity(intent) }
    }

    private fun tapFeedback() {
        if (runtime.store.loadSettings().hapticFeedback) {
            runtime.feedback.performHaptic(12L)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showCrosshairPicker() {
        val sz = ScreenMetricsHelper.getRealScreenSize(context)
        val containerW = dp(CROSSHAIR_WIDTH_DP)
        val containerH = dp(CROSSHAIR_HEIGHT_DP)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val reticle = ReticleView(context)
        root.addView(reticle, LinearLayout.LayoutParams(dp(76), dp(76)))

        val coordLabel = TextView(context).apply {
            text = "0, 0"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(COLOR_CYAN)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(dp(10), dp(3), dp(10), dp(3))
            background = roundedDrawable(COLOR_PANEL_BG, dp(10).toFloat(), COLOR_CYAN, dp(1))
        }
        crosshairCoordLabel = coordLabel
        root.addView(coordLabel, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            topMargin = dp(4)
        })

        val actionBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(5), dp(6), dp(5))
            background = roundedDrawable(COLOR_PANEL_BG, dp(14).toFloat(), COLOR_BORDER, dp(1))
        }
        val confirmBtn = TextView(context).apply {
            text = "✓ Save"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.BLACK)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = roundedDrawable(COLOR_CYAN, dp(10).toFloat(), Color.TRANSPARENT, 0)
            setOnClickListener {
                val loc = IntArray(2)
                reticle.getLocationOnScreen(loc)
                val centerX = loc[0] + reticle.width / 2f
                val centerY = loc[1] + reticle.height / 2f
                hideCrosshair()
                runtime.addPointAtScreenCoords(centerX, centerY)
                tapFeedback()
            }
        }
        val cancelBtn = TextView(context).apply {
            text = "✕"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(COLOR_TEXT_SECONDARY)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = roundedDrawable(Color.argb(55, 255, 255, 255), dp(10).toFloat(), Color.TRANSPARENT, 0)
            setOnClickListener {
                hideCrosshair()
                tapFeedback()
            }
        }
        actionBar.addView(confirmBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            marginEnd = dp(6)
        })
        actionBar.addView(cancelBtn)
        root.addView(actionBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            topMargin = dp(6)
        })

        val reticleSizeDp = 76
        val sideInsetPx = (containerW - dp(reticleSizeDp)) / 2
        var startRawX = 0f
        var startRawY = 0f
        var startX = 0
        var startY = 0
        val dragListener = View.OnTouchListener { _, event ->
            val lp = crosshairParams ?: return@OnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val liveSize = ScreenMetricsHelper.getRealScreenSize(context)
                    val reticleHalf = dp(reticleSizeDp) / 2
                    val minLpX = -sideInsetPx - reticleHalf
                    val maxLpX = liveSize.width - sideInsetPx - reticleHalf
                    val minLpY = -reticleHalf
                    val maxLpY = liveSize.height - reticleHalf
                    lp.x = (startX + (event.rawX - startRawX).toInt()).coerceIn(minLpX, maxLpX)
                    lp.y = (startY + (event.rawY - startRawY).toInt()).coerceIn(minLpY, maxLpY)
                    safeUpdateViewLayout(root, lp)
                    // Flip action bar above reticle when near bottom edge without shifting reticle center
                    val isCurrentlyFlipped = root.getChildAt(0) === actionBar
                    val flipShift = (actionBar.height + coordLabel.height + dp(10)).coerceAtLeast(dp(64))
                    val unflippedTopY = if (isCurrentlyFlipped) lp.y + flipShift else lp.y
                    val nearBottom = (unflippedTopY + dp(CROSSHAIR_HEIGHT_DP)) > liveSize.height - dp(24)
                    if (nearBottom && !isCurrentlyFlipped) {
                        root.removeView(actionBar)
                        root.removeView(coordLabel)
                        root.addView(actionBar, 0)
                        root.addView(coordLabel, 1)
                        lp.y = (lp.y - flipShift).coerceAtLeast(minLpY - flipShift)
                        startY -= flipShift
                        safeUpdateViewLayout(root, lp)
                    } else if (!nearBottom && isCurrentlyFlipped) {
                        root.removeView(actionBar)
                        root.removeView(coordLabel)
                        root.addView(coordLabel, 1)
                        root.addView(actionBar, 2)
                        lp.y = (lp.y + flipShift).coerceAtMost(maxLpY)
                        startY += flipShift
                        safeUpdateViewLayout(root, lp)
                    }
                    updateCrosshairReadout(reticle)
                    true
                }
                else -> false
            }
        }
        reticle.setOnTouchListener(dragListener)
        coordLabel.setOnTouchListener(dragListener)

        val lp = baseOverlayParams(containerW, containerH).apply {
            x = ((sz.width - containerW) / 2).coerceAtLeast(0)
            y = ((sz.height - containerH) / 2).coerceAtLeast(0)
        }
        if (safeAddView(root, lp)) {
            crosshairView = root
            crosshairParams = lp
            root.post { updateCrosshairReadout(reticle) }
        }
    }

    private fun updateCrosshairReadout(reticle: View? = null) {
        val label = crosshairCoordLabel ?: return
        val cv = crosshairView as? ViewGroup ?: return
        val target = reticle ?: (0 until cv.childCount)
            .map { cv.getChildAt(it) }
            .firstOrNull { it is ReticleView }
            ?: return
        val loc = IntArray(2)
        target.getLocationOnScreen(loc)
        val cx = (loc[0] + target.width / 2f).toInt().coerceAtLeast(0)
        val cy = (loc[1] + target.height / 2f).toInt().coerceAtLeast(0)
        label.text = "$cx, $cy"
    }

    private fun hideCrosshair() {
        crosshairView?.let { safeRemoveView(it) }
        crosshairView = null
        crosshairParams = null
        crosshairCoordLabel = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createMarkerView(number: Int, point: ClickPoint, passThrough: Boolean): TextView {
        val size = dp(MARKER_SIZE_DP)
        val tv = TextView(context).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            width = size
            height = size
            elevation = dp(6).toFloat()
        }
        styleMarkerView(tv, number, point.enabled, passThrough)

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        tv.setOnTouchListener { _, event ->
            val lp = markerParams[point.id] ?: return@setOnTouchListener false
            if (currentSnapshot.state == EngineState.RUNNING ||
                currentSnapshot.state == EngineState.COUNTDOWN
            ) {
                return@setOnTouchListener false
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    hideQuickMenu()
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (abs(dx) > 6f || abs(dy) > 6f) moved = true
                    val sz = ScreenMetricsHelper.getRealScreenSize(context)
                    val clamped = CoordinateMapper.clampPanelPosition(
                        startX + dx.toInt(),
                        startY + dy.toInt(),
                        size,
                        size,
                        sz.width,
                        sz.height,
                    )
                    lp.x = clamped.first
                    lp.y = clamped.second
                    safeUpdateViewLayout(tv, lp)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        val centerX = lp.x + size / 2f
                        val centerY = lp.y + size / 2f
                        runtime.updatePointPosition(point.id, centerX, centerY)
                    } else {
                        showMarkerQuickMenu(point.id, lp.x, lp.y)
                    }
                    true
                }
                else -> false
            }
        }
        return tv
    }

    private fun styleMarkerView(tv: TextView, number: Int, enabled: Boolean, passThrough: Boolean) {
        tv.text = number.toString()
        val fill = if (enabled) Color.argb(180, 0, 212, 255) else Color.argb(145, 71, 85, 105)
        val stroke = if (enabled) COLOR_PURPLE else Color.argb(180, 148, 163, 184)
        tv.background = circleDrawable(fill, stroke, dp(2))
        tv.setTextColor(if (enabled) Color.WHITE else Color.argb(200, 226, 232, 240))
        // Keep opacity safely under Android 12+ untrusted-touch threshold when pass-through
        tv.alpha = if (passThrough) 0.68f else if (enabled) 0.92f else 0.65f
    }

    private fun updateMarkerTouchability(passThrough: Boolean) {
        currentConfig.points.forEachIndexed { idx, pt ->
            val view = markerViews[pt.id] as? TextView ?: return@forEachIndexed
            val lp = markerParams[pt.id] ?: return@forEachIndexed
            applyMarkerFlags(lp, passThrough)
            styleMarkerView(view, idx + 1, pt.enabled, passThrough)
            safeUpdateViewLayout(view, lp)
        }
    }

    private fun applyMarkerFlags(lp: WindowManager.LayoutParams, passThrough: Boolean) {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (passThrough) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        lp.flags = flags
    }

    private fun showMarkerQuickMenu(pointId: String, markerX: Int, markerY: Int) {
        hideQuickMenu()
        val point = currentConfig.points.firstOrNull { it.id == pointId } ?: return
        val sz = ScreenMetricsHelper.getRealScreenSize(context)

        val menu = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = roundedDrawable(COLOR_PANEL_BG, dp(12).toFloat(), COLOR_BORDER, dp(1))
            elevation = dp(12).toFloat()
        }

        val toggleBtn = TextView(context).apply {
            text = if (point.enabled) "Disable" else "Enable"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(if (point.enabled) COLOR_AMBER else COLOR_EMERALD)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener {
                runtime.togglePointEnabled(pointId)
                hideQuickMenu()
                tapFeedback()
            }
        }
        val deleteBtn = TextView(context).apply {
            text = "Delete"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(COLOR_CORAL)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener {
                runtime.deletePoint(pointId)
                hideQuickMenu()
                tapFeedback()
            }
        }
        val closeBtn = TextView(context).apply {
            text = "✕"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(COLOR_TEXT_SECONDARY)
            setPadding(dp(6), dp(4), dp(6), dp(4))
            setOnClickListener { hideQuickMenu() }
        }
        menu.addView(toggleBtn)
        menu.addView(deleteBtn)
        menu.addView(closeBtn)

        val lp = baseOverlayParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            val menuY = if (markerY > dp(60)) markerY - dp(46) else markerY + dp(MARKER_SIZE_DP + 6)
            x = markerX.coerceIn(dp(8), (sz.width - dp(160)).coerceAtLeast(dp(8)))
            y = menuY.coerceIn(dp(8), (sz.height - dp(56)).coerceAtLeast(dp(8)))
        }
        if (safeAddView(menu, lp)) {
            quickMenuView = menu
        }
    }

    private fun hideQuickMenu() {
        quickMenuView?.let { safeRemoveView(it) }
        quickMenuView = null
    }

    private fun removeAllMarkers() {
        markerViews.values.forEach { safeRemoveView(it) }
        markerViews.clear()
        markerParams.clear()
    }

    private fun updateKeepScreenAwakeFlag(view: View) {
        val lp = controlParams ?: return
        val shouldKeepAwake = currentSettings.keepScreenAwake &&
            (currentSnapshot.state == EngineState.RUNNING ||
                currentSnapshot.state == EngineState.COUNTDOWN)
        val newFlags = if (shouldKeepAwake) {
            lp.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        } else {
            lp.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
        }
        if (newFlags != lp.flags) {
            lp.flags = newFlags
            safeUpdateViewLayout(view, lp)
        }
    }

    private fun clampControlPanelInsideScreen() {
        val view = controlView ?: return
        val lp = controlParams ?: return
        val sz = ScreenMetricsHelper.getRealScreenSize(context)
        val w = view.width.takeIf { it > 0 } ?: dp(140)
        val h = view.height.takeIf { it > 0 } ?: dp(96)
        val clamped = CoordinateMapper.clampPanelPosition(lp.x, lp.y, w, h, sz.width, sz.height)
        if (clamped.first != lp.x || clamped.second != lp.y) {
            lp.x = clamped.first
            lp.y = clamped.second
            safeUpdateViewLayout(view, lp)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragListener(handle: View, target: View, savePosition: Boolean) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        handle.setOnTouchListener { _, event ->
            val lp = controlParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (abs(dx) > 4f || abs(dy) > 4f) moved = true
                    val sz = ScreenMetricsHelper.getRealScreenSize(context)
                    val w = target.width.takeIf { it > 0 } ?: dp(120)
                    val h = target.height.takeIf { it > 0 } ?: dp(80)
                    val clamped = CoordinateMapper.clampPanelPosition(
                        startX + dx.toInt(),
                        startY + dy.toInt(),
                        w,
                        h,
                        sz.width,
                        sz.height,
                    )
                    lp.x = clamped.first
                    lp.y = clamped.second
                    safeUpdateViewLayout(target, lp)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved && savePosition) {
                        runtime.store.updatePanelPosition(lp.x, lp.y, minimized)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun baseOverlayParams(width: Int, height: Int): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            width,
            height,
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun safeAddView(view: View, params: WindowManager.LayoutParams): Boolean {
        return try {
            wm.addView(view, params)
            true
        } catch (_: SecurityException) {
            runtime.notifyPermissionsChanged()
            false
        } catch (_: WindowManager.BadTokenException) {
            false
        } catch (_: IllegalStateException) {
            false
        }
    }

    private fun safeUpdateViewLayout(view: View, params: WindowManager.LayoutParams) {
        if (!view.isAttachedToWindow) return
        runCatching { wm.updateViewLayout(view, params) }
    }

    private fun safeRemoveView(view: View) {
        runCatching {
            if (view.isAttachedToWindow) {
                wm.removeViewImmediate(view)
            }
        }
    }

    private fun makePanelButton(
        label: String,
        desc: String,
        tint: Int,
        sizeDp: Int,
        textSp: Int,
        onClick: () -> Unit,
    ): TextView {
        return TextView(context).apply {
            text = label
            contentDescription = desc
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp.toFloat())
            setTextColor(tint)
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            background = roundedDrawable(Color.argb(40, 255, 255, 255), dp(8).toFloat(), Color.TRANSPARENT, 0)
            setOnClickListener { onClick() }
        }
    }

    private fun makeActionChip(
        symbol: String,
        desc: String,
        accent: Int,
        onClick: () -> Unit,
    ): TextView {
        return TextView(context).apply {
            text = symbol
            contentDescription = desc
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(accent)
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            background = roundedDrawable(Color.argb(42, 255, 255, 255), dp(10).toFloat(), Color.TRANSPARENT, 0)
            setOnClickListener {
                animate().scaleX(0.88f).scaleY(0.88f).setDuration(60L)
                    .withEndAction { animate().scaleX(1f).scaleY(1f).setDuration(80L).start() }
                    .start()
                onClick()
            }
        }
    }

    private fun chipParams(endMarginDp: Int = 5) = LinearLayout.LayoutParams(dp(38), dp(34)).apply {
        marginEnd = dp(endMarginDp)
    }

    private fun miniBtnParams() = LinearLayout.LayoutParams(dp(28), dp(26)).apply {
        marginStart = dp(4)
    }

    private fun roundedDrawable(
        fillColor: Int,
        radiusPx: Float,
        strokeColor: Int,
        strokeWidthPx: Int,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx
        setColor(fillColor)
        if (strokeWidthPx > 0) setStroke(strokeWidthPx, strokeColor)
    }

    private fun circleDrawable(
        fillColor: Int,
        strokeColor: Int = Color.TRANSPARENT,
        strokeWidthPx: Int = 0,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fillColor)
        if (strokeWidthPx > 0) setStroke(strokeWidthPx, strokeColor)
    }

    private fun formatClicks(count: Long): String {
        return when {
            count >= 1_000_000L -> String.format("%.1fM", count / 1_000_000f)
            count >= 10_000L -> String.format("%.1fK", count / 1_000f)
            else -> count.toString()
        }
    }

    private fun dp(value: Int): Int = ScreenMetricsHelper.dpToPx(context, value.toFloat())

    /**
     * Crisp custom-drawn target reticle with cyan outer ring, crosshairs, and glowing core dot.
     */
    private class ReticleView(context: Context) : View(context) {
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_CYAN
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        private val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 139, 92, 246)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(55, 0, 212, 255)
            style = Paint.Style.FILL
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_CYAN
            style = Paint.Style.FILL
        }
        private var pulse = 1f
        private val animator = ValueAnimator.ofFloat(0.86f, 1.0f).apply {
            duration = 900L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener {
                pulse = it.animatedValue as Float
                invalidate()
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            animator.start()
        }

        override fun onDetachedFromWindow() {
            animator.cancel()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val r = (minOf(width, height) / 2f) - 6f

            canvas.drawCircle(cx, cy, r * pulse, outerPaint)
            canvas.drawCircle(cx, cy, r * 0.68f, fillPaint)
            canvas.drawCircle(cx, cy, r * 0.68f, ringPaint)

            // Crosshair ticks
            canvas.drawLine(cx, 2f, cx, cy - r * 0.28f, ringPaint)
            canvas.drawLine(cx, cy + r * 0.28f, cx, height - 2f, ringPaint)
            canvas.drawLine(2f, cy, cx - r * 0.28f, cy, ringPaint)
            canvas.drawLine(cx + r * 0.28f, cy, width - 2f, cy, ringPaint)

            canvas.drawCircle(cx, cy, 5f, dotPaint)
        }
    }

    companion object {
        private const val MARKER_SIZE_DP = 36
        private const val CROSSHAIR_WIDTH_DP = 176
        private const val CROSSHAIR_HEIGHT_DP = 166

        private val COLOR_PANEL_BG = Color.argb(232, 13, 18, 30)
        private val COLOR_BORDER = Color.argb(140, 0, 212, 255)
        private val COLOR_CYAN = Color.parseColor("#00D4FF")
        private val COLOR_PURPLE = Color.parseColor("#8B5CF6")
        private val COLOR_EMERALD = Color.parseColor("#10B981")
        private val COLOR_AMBER = Color.parseColor("#F59E0B")
        private val COLOR_CORAL = Color.parseColor("#EF4444")
        private val COLOR_MUTED = Color.parseColor("#64748B")
        private val COLOR_TEXT_SECONDARY = Color.parseColor("#CBD5E1")
    }
}
