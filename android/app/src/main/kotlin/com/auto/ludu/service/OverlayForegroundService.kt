package com.auto.ludu.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.auto.ludu.MainActivity
import com.auto.ludu.R
import com.auto.ludu.model.AppSettings
import com.auto.ludu.model.ClickConfig
import com.auto.ludu.model.EngineSnapshot
import com.auto.ludu.model.EngineState
import com.auto.ludu.overlay.OverlayManager
import com.auto.ludu.util.PermissionHelper

/**
 * Foreground service hosting the persistent notification and OverlayManager.
 * Prevents duplicate instances and routes notification actions cleanly into AutoLuduRuntime.
 */
class OverlayForegroundService : Service(), RuntimeObserver {

    private lateinit var runtime: AutoLuduRuntime
    private lateinit var overlayManager: OverlayManager
    private var notificationManager: NotificationManager? = null
    private var foregroundStarted = false

    override fun onCreate() {
        super.onCreate()
        runtime = AutoLuduRuntime.get(applicationContext)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        ensureNotificationChannel()

        overlayManager = OverlayManager(
            context = this,
            runtime = runtime,
            onRequestCloseOverlay = {
                stopOverlayAndSelf()
            },
        )
        runtime.addObserver(this)
        isServiceRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafely(runtime.currentSnapshot())

        when (intent?.action) {
            ACTION_HIDE -> {
                stopOverlayAndSelf()
                return START_NOT_STICKY
            }
            ACTION_ADD_POINT -> {
                if (!PermissionHelper.isOverlayPermissionGranted(this)) {
                    stopOverlayAndSelf()
                    return START_NOT_STICKY
                }
                overlayManager.enterAddPointMode()
            }
            ACTION_START_CLICKING -> {
                if (PermissionHelper.isOverlayPermissionGranted(this)) {
                    overlayManager.show()
                }
                runtime.startClicking()
            }
            ACTION_PAUSE_RESUME -> {
                runtime.pauseOrResumeClicking()
            }
            ACTION_STOP_CLICKING -> {
                runtime.stopClicking()
            }
            ACTION_SHOW, null -> {
                if (!PermissionHelper.isOverlayPermissionGranted(this)) {
                    runtime.notifyPermissionsChanged()
                    stopOverlayAndSelf()
                    return START_NOT_STICKY
                }
                val ok = overlayManager.show()
                if (!ok) {
                    stopOverlayAndSelf()
                    return START_NOT_STICKY
                }
            }
        }
        updateNotification(runtime.currentSnapshot())
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isServiceRunning = false
        runtime.removeObserver(this)
        runtime.stopClicking()
        overlayManager.hide()
        super.onDestroy()
    }

    override fun onSnapshot(snapshot: EngineSnapshot) {
        overlayManager.renderSnapshot(snapshot)
        updateNotification(snapshot)
    }

    override fun onConfigUpdated(config: ClickConfig, savedConfigs: List<ClickConfig>) {
        overlayManager.syncMarkers(config)
    }

    override fun onSettingsUpdated(settings: AppSettings) {
        overlayManager.applySettings(settings)
    }

    override fun onPointTapped(pointIndex: Int, totalClicks: Long) {
        overlayManager.onPointTapped(pointIndex)
    }

    override fun onConfigurationChanged() {
        overlayManager.onConfigurationChanged()
    }

    private fun stopOverlayAndSelf() {
        runtime.stopClicking()
        overlayManager.hide()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun startForegroundSafely(snapshot: EngineSnapshot) {
        if (foregroundStarted) return
        val notif = buildNotification(snapshot)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }
        foregroundStarted = true
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            notificationManager?.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(snapshot: EngineSnapshot) {
        if (!foregroundStarted) return
        runCatching {
            notificationManager?.notify(NOTIFICATION_ID, buildNotification(snapshot))
        }
    }

    private fun buildNotification(snapshot: EngineSnapshot): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val isRunning = snapshot.state == EngineState.RUNNING
        val isCountdown = snapshot.state == EngineState.COUNTDOWN
        val isPaused = snapshot.state == EngineState.PAUSED

        val title = when (snapshot.state) {
            EngineState.RUNNING -> "AutoLudu Lite • Clicking"
            EngineState.COUNTDOWN -> "AutoLudu Lite • Starting..."
            EngineState.PAUSED -> "AutoLudu Lite • Paused"
            else -> "AutoLudu Lite • Controls Active"
        }

        val secs = snapshot.sessionDurationMs / 1000L
        val detail = when (snapshot.state) {
            EngineState.RUNNING -> "${snapshot.totalClicks} clicks • ${formatDuration(secs)}"
            EngineState.COUNTDOWN -> "Starts in ${((snapshot.countdownRemainingMs + 999) / 1000).coerceAtLeast(1)}s"
            EngineState.PAUSED -> "${snapshot.totalClicks} clicks • Ready to resume"
            else -> "Tap floating controls to start • ${snapshot.configName}"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_autoludu)
            .setContentTitle(title)
            .setContentText(detail)
            .setContentIntent(contentPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setColor(0xFF00D4FF.toInt())

        if (isRunning || isCountdown) {
            builder.addAction(
                0,
                "Pause",
                servicePendingIntent(ACTION_PAUSE_RESUME, 1),
            )
            builder.addAction(
                0,
                "Stop",
                servicePendingIntent(ACTION_STOP_CLICKING, 2),
            )
        } else if (isPaused) {
            builder.addAction(
                0,
                "Resume",
                servicePendingIntent(ACTION_PAUSE_RESUME, 1),
            )
            builder.addAction(
                0,
                "Stop",
                servicePendingIntent(ACTION_STOP_CLICKING, 2),
            )
        } else {
            builder.addAction(
                0,
                "Start",
                servicePendingIntent(ACTION_START_CLICKING, 3),
            )
        }

        builder.addAction(
            0,
            "Hide",
            servicePendingIntent(ACTION_HIDE, 4),
        )

        return builder.build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, OverlayForegroundService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun formatDuration(totalSec: Long): String {
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
    }

    companion object {
        const val CHANNEL_ID = "autoludu_overlay_channel"
        const val NOTIFICATION_ID = 4107

        const val ACTION_SHOW = "com.auto.ludu.action.SHOW_OVERLAY"
        const val ACTION_HIDE = "com.auto.ludu.action.HIDE_OVERLAY"
        const val ACTION_ADD_POINT = "com.auto.ludu.action.ADD_POINT"
        const val ACTION_START_CLICKING = "com.auto.ludu.action.START_CLICKING"
        const val ACTION_PAUSE_RESUME = "com.auto.ludu.action.PAUSE_RESUME"
        const val ACTION_STOP_CLICKING = "com.auto.ludu.action.STOP_CLICKING"

        @Volatile
        var isServiceRunning: Boolean = false
            private set

        fun startAction(context: Context, action: String) {
            val intent = Intent(context, OverlayForegroundService::class.java).apply {
                this.action = action
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
