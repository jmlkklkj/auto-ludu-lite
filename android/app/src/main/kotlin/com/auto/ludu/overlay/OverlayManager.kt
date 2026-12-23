package com.auto.ludu.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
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
 * Simple vertical floating control bar (Play/Pause, +, -, X),
 * draggable numbered blue-ring target circles, and tap-to-edit delay dialog.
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
    private var playPauseBtn: TextView? = null

    private val markerViews = mutableMapOf<String, View>()
    private val markerParams = mutableMapOf<String, WindowManager.LayoutParams>()
    private var delayDialogView: View? = null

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
            syncMarkers(runtime.store.loadActiveConfig())
            renderSnapshot(runtime.currentSnapshot())
            return true
        }

        currentSettings = runtime.store.loadSettings()
        currentConfig = runtime.store.loadActiveConfig()
        currentSnapshot = runtime.currentSnapshot()

        // Ensure at least target "1" appears immediately when the floating bar opens.
        if (currentConfig.points.isEmpty()) {
            val sz = ScreenMetricsHelper.getRealScreenSize(context)
            runtime.addPointAtScreenCoords(sz.width * 0.48f, sz.height * 0.45f, delayAfterMs = 1000L)
            currentConfig = runtime.store.loadActiveConfig()
        }

        if (!buildAndAttachControlBar()) return false

        isShown = true
        syncMarkers(currentConfig)
        renderSnapshot(currentSnapshot)
        runtime.setOverlayVisible(true)
        return true
    }

    fun hide() {
        hideDelayDialog()
        removeAllMarkers()
        controlView?.let { safeRemoveView(it) }
        controlView = null
        controlParams = null
        playPauseBtn = null
        isShown = false
        runtime.setOverlayVisible(false)
    }

    fun isOverlayShowing(): Boolean = isShown

    fun applySettings(settings: AppSettings) {
        currentSettings = settings
        if (!isShown) return
        mainHandler.post {
            controlView?.let { view ->
                view.alpha = settings.overlayOpacity.coerceIn(0.50f, 1.0f)
                updateKeepScreenAwakeFlag(view)
            }
            clampControlBarInsideScreen()
        }
    }

    fun renderSnapshot(snapshot: EngineSnapshot) {
        currentSnapshot = snapshot
        if (!isShown) return
        mainHandler.post {
            val isBusy = snapshot.state == EngineState.RUNNING ||
                snapshot.state == EngineState.COUNTDOWN
            if (isBusy) {
                hideDelayDialog()
            }

            playPauseBtn?.let { btn ->
                btn.text = if (isBusy) "⏸" else "▶"
                btn.setTextColor(if (isBusy) COLOR_AMBER else COLOR_BLUE)
                btn.contentDescription = if (isBusy) "Pause" else "Start"
            }

            controlView?.let { updateKeepScreenAwakeFlag(it) }
            updateMarkerTouchability(passThrough = isBusy)
        }
    }

    fun onPointTapped(pointIndex: Int) {
        if (!isShown) return
        val pt = currentConfig.points.getOrNull(pointIndex) ?: return
        mainHandler.post {
            val view = markerViews[pt.id] ?: return@post
            view.animate().cancel()
            view.scaleX = 1.22f
            view.scaleY = 1.22f
            view.animate()
                .scaleX(1.0f)
                .scaleY(1.0f)
                .setDuration(120L)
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
                    styleMarkerView(existing as TextView, index + 1, isBusy)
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
            clampControlBarInsideScreen()
            syncMarkers(runtime.store.loadActiveConfig())
        }
    }

    fun enterAddPointMode() {
        if (!isShown && !show()) return
        mainHandler.post { addNextTarget() }
    }

    private fun addNextTarget() {
        if (currentSnapshot.state == EngineState.RUNNING ||
            currentSnapshot.state == EngineState.COUNTDOWN
        ) {
            runtime.stopClicking()
        }
        val sz = ScreenMetricsHelper.getRealScreenSize(context)
        val count = runtime.store.loadActiveConfig().points.size
        val offset = ((count % 5) - 2) * dp(28)
        val x = (sz.width * 0.48f + offset).coerceIn(dp(30).toFloat(), (sz.width - dp(30)).toFloat())
        val y = (sz.height * 0.45f + (count / 5) * dp(44) + offset * 0.4f)
            .coerceIn(dp(80).toFloat(), (sz.height - dp(80)).toFloat())
        runtime.addPointAtScreenCoords(x, y, delayAfterMs = 1000L)
        tapFeedback()
    }

    private fun removeLastTarget() {
        if (currentSnapshot.state == EngineState.RUNNING ||
            currentSnapshot.state == EngineState.COUNTDOWN
        ) {
            runtime.stopClicking()
        }
        hideDelayDialog()
        runtime.removeLastPoint()
        tapFeedback()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildAndAttachControlBar(): Boolean {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedDrawable(COLOR_BAR_BG, dp(16).toFloat(), COLOR_BAR_BORDER, dp(1))
            setPadding(dp(4), dp(10), dp(4), dp(8))
            elevation = dp(10).toFloat()
        }

        // Top drag handle pill (like Screenshot 2)
        val handle = View(context).apply {
            background = roundedDrawable(COLOR_HANDLE, dp(3).toFloat(), Color.TRANSPARENT, 0)
        }
        val handleWrap = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(2), dp(4), dp(8))
            addView(handle, LinearLayout.LayoutParams(dp(20), dp(4)))
        }
        bar.addView(handleWrap, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ))

        // Play / Pause button (blue play arrow)
        val playBtn = makeBarIcon("▶", "Start", COLOR_BLUE, 21f) {
            tapFeedback()
            val state = currentSnapshot.state
            if (state == EngineState.RUNNING || state == EngineState.COUNTDOWN) {
                runtime.pauseOrResumeClicking()
            } else {
                runtime.startClicking()
            }
        }
        playPauseBtn = playBtn
        bar.addView(playBtn, barBtnParams())

        // + Add target button (green)
        val addBtn = makeBarIcon("+", "Add point", COLOR_GREEN, 25f) {
            addNextTarget()
        }
        bar.addView(addBtn, barBtnParams())

        // - Remove last target button (red)
        val minusBtn = makeBarIcon("−", "Remove last point", COLOR_RED, 25f) {
            removeLastTarget()
        }
        bar.addView(minusBtn, barBtnParams())

        // X Close floating bar button (red)
        val closeBtn = makeBarIcon("✕", "Close floating bar", COLOR_RED_DARK, 19f) {
            tapFeedback()
            runtime.stopClicking()
            onRequestCloseOverlay()
        }
        bar.addView(closeBtn, barBtnParams(bottomMarginDp = 0))

        attachDragListener(handleWrap, bar)
        attachDragListener(bar, bar)

        val sz = ScreenMetricsHelper.getRealScreenSize(context)
        val lp = baseOverlayParams(
            dp(BAR_WIDTH_DP),
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            x = if (currentSettings.panelX >= 0) currentSettings.panelX else dp(6)
            y = if (currentSettings.panelY >= 0) currentSettings.panelY else (sz.height * 0.28f).toInt()
        }

        if (!safeAddView(bar, lp)) return false
        controlView = bar
        controlParams = lp
        bar.post { clampControlBarInsideScreen() }
        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createMarkerView(number: Int, point: ClickPoint, passThrough: Boolean): TextView {
        val size = dp(MARKER_SIZE_DP)
        val tv = TextView(context).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            width = size
            height = size
        }
        styleMarkerView(tv, number, passThrough)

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
                        val latestIndex = currentConfig.points.indexOfFirst { it.id == point.id }
                        val latestPoint = currentConfig.points.getOrNull(latestIndex) ?: point
                        showDelayDialog(latestIndex + 1, latestPoint)
                    }
                    true
                }
                else -> false
            }
        }
        return tv
    }

    private fun styleMarkerView(tv: TextView, number: Int, passThrough: Boolean) {
        tv.text = number.toString()
        tv.background = circleDrawable(COLOR_MARKER_FILL, COLOR_BLUE, dp(3))
        tv.setTextColor(COLOR_AMBER)
        // Stay under Android 12+ untrusted touch threshold while pass-through is active
        tv.alpha = if (passThrough) 0.65f else 1.0f
    }

    private fun updateMarkerTouchability(passThrough: Boolean) {
        currentConfig.points.forEachIndexed { idx, pt ->
            val view = markerViews[pt.id] as? TextView ?: return@forEachIndexed
            val lp = markerParams[pt.id] ?: return@forEachIndexed
            applyMarkerFlags(lp, passThrough)
            styleMarkerView(view, idx + 1, passThrough)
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

    /**
     * Exact Screenshot 3 dialog: white/blue numbered circle badge,
     * "The delay time before performing the next action", numeric box + unit picker, CANCEL / OK.
     */
    private fun showDelayDialog(number: Int, point: ClickPoint) {
        hideDelayDialog()

        val initialMs = if (point.delayAfterMs > 0L) point.delayAfterMs else currentConfig.intervalMs
        val units = listOf("Millisecond(s)" to 1L, "Second(s)" to 1000L, "Minute(s)" to 60_000L)
        var unitIdx = when {
            initialMs >= 60_000L && initialMs % 60_000L == 0L -> 2
            initialMs >= 1000L && initialMs % 1000L == 0L -> 1
            else -> 0
        }
        val initialValue = (initialMs / units[unitIdx].second).coerceAtLeast(1L)

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(COLOR_DIALOG_BG, dp(10).toFloat(), Color.TRANSPARENT, 0)
            setPadding(dp(20), dp(18), dp(20), dp(14))
            elevation = dp(16).toFloat()
        }

        // Numbered white badge with blue ring
        val badge = TextView(context).apply {
            text = number.toString()
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(COLOR_AMBER)
            background = circleDrawable(Color.WHITE, COLOR_BLUE, dp(2))
        }
        card.addView(badge, LinearLayout.LayoutParams(dp(34), dp(34)).apply {
            bottomMargin = dp(12)
        })

        // Prompt title
        val title = TextView(context).apply {
            text = "The delay time before performing the next action"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(dp(2).toFloat(), 1.0f)
        }
        card.addView(title, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            bottomMargin = dp(14)
        })

        // Numeric input + Unit selector row
        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val input = EditText(context).apply {
            setText(initialValue.toString())
            setSelection(text.length)
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_ACTION_DONE
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = roundedDrawable(COLOR_DIALOG_BG, dp(4).toFloat(), Color.parseColor("#B0B3B8"), dp(1))
        }
        inputRow.addView(input, LinearLayout.LayoutParams(0, dp(46), 0.9f).apply {
            marginEnd = dp(12)
        })

        val unitBox = TextView(context).apply {
            text = units[unitIdx].first
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = roundedDrawable(Color.parseColor("#47494C"), dp(4).toFloat(), Color.TRANSPARENT, 0)
        }
        inputRow.addView(unitBox, LinearLayout.LayoutParams(0, dp(46), 1.4f))

        // Inline unit options row (avoids Spinner BadTokenException inside WindowManager overlays)
        val unitPickerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }
        units.forEachIndexed { idx, pair ->
            val chip = TextView(context).apply {
                text = pair.first
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(if (idx == unitIdx) Color.BLACK else Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(6), dp(8), dp(6))
                background = roundedDrawable(
                    if (idx == unitIdx) COLOR_BLUE else Color.parseColor("#47494C"),
                    dp(6).toFloat(),
                    Color.TRANSPARENT,
                    0,
                )
                setOnClickListener {
                    unitIdx = idx
                    unitBox.text = pair.first
                    unitPickerRow.visibility = View.GONE
                    // Update chip highlights
                    for (c in 0 until unitPickerRow.childCount) {
                        val child = unitPickerRow.getChildAt(c) as? TextView ?: continue
                        val sel = c == unitIdx
                        child.setTextColor(if (sel) Color.BLACK else Color.WHITE)
                        child.background = roundedDrawable(
                            if (sel) COLOR_BLUE else Color.parseColor("#47494C"),
                            dp(6).toFloat(),
                            Color.TRANSPARENT,
                            0,
                        )
                    }
                }
            }
            unitPickerRow.addView(chip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx < units.lastIndex) marginEnd = dp(6)
            })
        }
        unitBox.setOnClickListener {
            unitPickerRow.visibility =
                if (unitPickerRow.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        card.addView(inputRow)
        card.addView(unitPickerRow)

        // CANCEL / OK row
        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(18), 0, 0)
        }
        val cancelBtn = TextView(context).apply {
            text = "CANCEL"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(COLOR_BLUE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener {
                hideDelayDialog()
                tapFeedback()
            }
        }
        val okBtn = TextView(context).apply {
            text = "OK"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(COLOR_OK_GREEN)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(8), dp(8), dp(8))
            setOnClickListener {
                val rawNum = input.text.toString().trim().toLongOrNull() ?: 1L
                val safeNum = rawNum.coerceAtLeast(1L)
                val delayMs = (safeNum * units[unitIdx].second)
                    .coerceIn(ClickConfig.MIN_INTERVAL_MS, ClickConfig.MAX_INTERVAL_MS)
                runtime.updatePointDelay(point.id, delayMs)
                hideDelayDialog()
                tapFeedback()
            }
        }
        btnRow.addView(cancelBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            marginEnd = dp(8)
        })
        btnRow.addView(okBtn)
        card.addView(btnRow)

        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                okBtn.performClick()
                true
            } else {
                false
            }
        }

        val sz = ScreenMetricsHelper.getRealScreenSize(context)
        val dialogWidth = (sz.width * 0.84f).toInt().coerceAtMost(dp(340))
        val lp = WindowManager.LayoutParams(
            dialogWidth,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
            dimAmount = 0.55f
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }

        if (safeAddView(card, lp)) {
            delayDialogView = card
            card.post {
                input.requestFocus()
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    private fun hideDelayDialog() {
        delayDialogView?.let { v ->
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(v.windowToken, 0)
            safeRemoveView(v)
        }
        delayDialogView = null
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

    private fun clampControlBarInsideScreen() {
        val view = controlView ?: return
        val lp = controlParams ?: return
        val sz = ScreenMetricsHelper.getRealScreenSize(context)
        val w = view.width.takeIf { it > 0 } ?: dp(BAR_WIDTH_DP)
        val h = view.height.takeIf { it > 0 } ?: dp(210)
        val clamped = CoordinateMapper.clampPanelPosition(lp.x, lp.y, w, h, sz.width, sz.height)
        if (clamped.first != lp.x || clamped.second != lp.y) {
            lp.x = clamped.first
            lp.y = clamped.second
            safeUpdateViewLayout(view, lp)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragListener(handle: View, target: View) {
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
                    val w = target.width.takeIf { it > 0 } ?: dp(BAR_WIDTH_DP)
                    val h = target.height.takeIf { it > 0 } ?: dp(210)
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
                    if (moved) {
                        runtime.store.updatePanelPosition(lp.x, lp.y, false)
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

    private fun makeBarIcon(
        symbol: String,
        desc: String,
        color: Int,
        textSp: Float,
        onClick: () -> Unit,
    ): TextView {
        return TextView(context).apply {
            text = symbol
            contentDescription = desc
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
            setTextColor(color)
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                animate().scaleX(0.84f).scaleY(0.84f).setDuration(60L)
                    .withEndAction { animate().scaleX(1f).scaleY(1f).setDuration(80L).start() }
                    .start()
                onClick()
            }
        }
    }

    private fun barBtnParams(bottomMarginDp: Int = 4) =
        LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            bottomMargin = dp(bottomMarginDp)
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

    private fun tapFeedback() {
        if (runtime.store.loadSettings().hapticFeedback) {
            runtime.feedback.performHaptic(12L)
        }
    }

    private fun dp(value: Int): Int = ScreenMetricsHelper.dpToPx(context, value.toFloat())

    companion object {
        private const val BAR_WIDTH_DP = 48
        private const val MARKER_SIZE_DP = 46

        private val COLOR_BAR_BG = Color.argb(232, 30, 32, 35)
        private val COLOR_BAR_BORDER = Color.argb(120, 120, 126, 134)
        private val COLOR_HANDLE = Color.parseColor("#8A8F98")
        private val COLOR_DIALOG_BG = Color.parseColor("#2B2D30")
        private val COLOR_MARKER_FILL = Color.argb(95, 0, 0, 0)
        private val COLOR_BLUE = Color.parseColor("#009DFF")
        private val COLOR_GREEN = Color.parseColor("#00C853")
        private val COLOR_OK_GREEN = Color.parseColor("#00E676")
        private val COLOR_AMBER = Color.parseColor("#FFA000")
        private val COLOR_RED = Color.parseColor("#F44336")
        private val COLOR_RED_DARK = Color.parseColor("#E53935")
    }
}
