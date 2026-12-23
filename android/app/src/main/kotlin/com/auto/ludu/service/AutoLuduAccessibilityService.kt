package com.auto.ludu.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import com.auto.ludu.engine.GestureDispatcher
import java.lang.ref.WeakReference

/**
 * Real Android AccessibilityService that dispatches user-configured tap gestures
 * via GestureDescription and AccessibilityService.dispatchGesture.
 *
 * Privacy guarantee: canRetrieveWindowContent="false"; this service does not
 * inspect or read UI text from any other app.
 */
class AutoLuduAccessibilityService : AccessibilityService(), GestureDispatcher {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var receiverRegistered = false

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    AutoLuduRuntime.get(applicationContext).onScreenLocked()
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        registerScreenReceiver()
        AutoLuduRuntime.get(applicationContext).onAccessibilityConnected(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Deliberately unused: AutoLudu Lite only dispatches user-configured taps.
    }

    override fun onInterrupt() {
        AutoLuduRuntime.get(applicationContext).onAccessibilityInterrupted()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AutoLuduRuntime.get(applicationContext).onConfigurationChanged()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        unregisterScreenReceiver()
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        AutoLuduRuntime.get(applicationContext).onAccessibilityDisconnected()
    }

    override fun isReady(): Boolean = instanceRef?.get() === this

    override fun dispatchTap(
        x: Float,
        y: Float,
        durationMs: Long,
        onResult: (completed: Boolean) -> Unit,
    ): Boolean {
        if (!isReady()) return false
        val safeX = x.coerceAtLeast(0f)
        val safeY = y.coerceAtLeast(0f)
        val safeDuration = durationMs.coerceIn(1L, 5_000L)

        val path = Path().apply {
            moveTo(safeX, safeY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, safeDuration)
        val gesture = GestureDescription.Builder()
            .addStroke(stroke)
            .build()

        return try {
            dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        onResult(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        onResult(false)
                    }
                },
                mainHandler,
            )
        } catch (_: Throwable) {
            false
        }
    }

    private fun registerScreenReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(systemReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(systemReceiver, filter)
        }
        receiverRegistered = true
    }

    private fun unregisterScreenReceiver() {
        if (!receiverRegistered) return
        runCatching { unregisterReceiver(systemReceiver) }
        receiverRegistered = false
    }

    companion object {
        @Volatile
        private var instanceRef: WeakReference<AutoLuduAccessibilityService>? = null

        fun getInstance(): AutoLuduAccessibilityService? = instanceRef?.get()

        fun isConnected(): Boolean = instanceRef?.get() != null
    }
}
