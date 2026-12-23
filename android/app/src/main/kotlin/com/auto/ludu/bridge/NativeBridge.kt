package com.auto.ludu.bridge

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import androidx.core.app.ActivityCompat
import com.auto.ludu.model.AppSettings
import com.auto.ludu.model.ClickConfig
import com.auto.ludu.model.EngineSnapshot
import com.auto.ludu.service.AutoLuduRuntime
import com.auto.ludu.service.OverlayForegroundService
import com.auto.ludu.service.RuntimeObserver
import com.auto.ludu.util.PermissionHelper
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import org.json.JSONArray
import org.json.JSONObject

/**
 * MethodChannel + EventChannel bridge connecting Flutter UI to AutoLuduRuntime.
 */
class NativeBridge(
    private val activity: Activity,
    messenger: BinaryMessenger,
) : MethodChannel.MethodCallHandler, EventChannel.StreamHandler, RuntimeObserver {

    private val runtime = AutoLuduRuntime.get(activity.applicationContext)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val methodChannel = MethodChannel(messenger, CONTROL_CHANNEL)
    private val eventChannel = EventChannel(messenger, EVENT_CHANNEL)
    private var eventSink: EventChannel.EventSink? = null

    init {
        methodChannel.setMethodCallHandler(this)
        eventChannel.setStreamHandler(this)
        runtime.addObserver(this)
        applyKeepScreenAwake(runtime.store.loadSettings().keepScreenAwake)
    }

    fun dispose() {
        runtime.removeObserver(this)
        methodChannel.setMethodCallHandler(null)
        eventChannel.setStreamHandler(null)
        eventSink = null
    }

    fun onHostResume() {
        runtime.notifyPermissionsChanged()
        applyKeepScreenAwake(runtime.store.loadSettings().keepScreenAwake)
    }

    fun onRequestRoute(route: String) {
        emitEvent(mapOf("type" to "openRoute", "route" to route))
    }

    override fun onListen(arguments: Any?, events: EventChannel.EventSink?) {
        eventSink = events
        emitEvent(
            mapOf(
                "type" to "snapshot",
                "data" to runtime.currentSnapshot().toMap(),
            )
        )
    }

    override fun onCancel(arguments: Any?) {
        eventSink = null
    }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "getStatus" -> result.success(runtime.currentSnapshot().toMap())
            "getPermissions" -> result.success(PermissionHelper.getPermissionMap(activity))
            "requestOverlayPermission" -> {
                openOverlayPermissionSettings()
                result.success(true)
            }
            "openAccessibilitySettings" -> {
                openAccessibilitySettings()
                result.success(true)
            }
            "requestNotificationPermission" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ActivityCompat.requestPermissions(
                        activity,
                        arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                        REQUEST_NOTIFICATIONS,
                    )
                }
                result.success(true)
            }
            "openAppSettings" -> {
                openAppDetailsSettings()
                result.success(true)
            }
            "showOverlay" -> {
                if (!PermissionHelper.isOverlayPermissionGranted(activity)) {
                    result.error(
                        "OVERLAY_PERMISSION_DENIED",
                        "Grant Display Over Other Apps permission first.",
                        null,
                    )
                    return
                }
                OverlayForegroundService.startAction(activity, OverlayForegroundService.ACTION_SHOW)
                result.success(true)
            }
            "hideOverlay" -> {
                if (OverlayForegroundService.isServiceRunning) {
                    OverlayForegroundService.startAction(activity, OverlayForegroundService.ACTION_HIDE)
                }
                result.success(true)
            }
            "enterAddPointMode" -> {
                if (!PermissionHelper.isOverlayPermissionGranted(activity)) {
                    result.error(
                        "OVERLAY_PERMISSION_DENIED",
                        "Grant Display Over Other Apps permission before adding points with the crosshair.",
                        null,
                    )
                    return
                }
                OverlayForegroundService.startAction(activity, OverlayForegroundService.ACTION_ADD_POINT)
                // Send user back to previous app/home so crosshair sits directly over target screen
                if (call.argument<Boolean>("minimizeApp") == true) {
                    activity.moveTaskToBack(true)
                }
                result.success(true)
            }
            "startClicking" -> {
                val configJson = call.argument<String>("configJson")
                val override = configJson?.let {
                    runCatching { ClickConfig.fromJson(JSONObject(it)) }.getOrNull()
                }
                val showOverlay = call.argument<Boolean>("showOverlay") ?: true
                if (showOverlay && PermissionHelper.isOverlayPermissionGranted(activity) && !runtime.overlayVisible) {
                    OverlayForegroundService.startAction(activity, OverlayForegroundService.ACTION_SHOW)
                }
                val started = runtime.startClicking(override)
                result.success(started)
            }
            "pauseClicking" -> {
                result.success(runtime.engine.pause())
            }
            "resumeClicking" -> {
                result.success(runtime.engine.resume())
            }
            "stopClicking" -> {
                runtime.stopClicking()
                result.success(true)
            }
            "loadState" -> {
                val active = runtime.store.loadActiveConfig()
                val saved = runtime.store.loadSavedConfigs()
                val settings = runtime.store.loadSettings()
                result.success(
                    mapOf(
                        "activeConfig" to active.toMap(),
                        "savedConfigs" to saved.map { it.toMap() },
                        "settings" to settings.toMap(),
                        "snapshot" to runtime.currentSnapshot().toMap(),
                        "permissions" to PermissionHelper.getPermissionMap(activity),
                    )
                )
            }
            "saveActiveConfig" -> {
                val json = call.argument<String>("json")
                if (json == null) {
                    result.error("INVALID_ARG", "Missing config json.", null)
                    return
                }
                val config = runCatching { ClickConfig.fromJson(JSONObject(json)) }.getOrNull()
                if (config == null) {
                    result.error("INVALID_JSON", "Could not parse config json.", null)
                    return
                }
                runtime.saveActiveConfig(config)
                result.success(true)
            }
            "saveConfigs" -> {
                val json = call.argument<String>("json")
                if (json == null) {
                    result.error("INVALID_ARG", "Missing configs json.", null)
                    return
                }
                val parsed = runCatching {
                    val arr = JSONArray(json)
                    buildList {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { add(ClickConfig.fromJson(it)) }
                        }
                    }
                }.getOrNull()
                if (parsed == null) {
                    result.error("INVALID_JSON", "Could not parse configs array.", null)
                    return
                }
                runtime.saveConfigs(parsed)
                result.success(true)
            }
            "saveSettings" -> {
                val json = call.argument<String>("json")
                if (json == null) {
                    result.error("INVALID_ARG", "Missing settings json.", null)
                    return
                }
                val settings = runCatching { AppSettings.fromJson(JSONObject(json)) }.getOrNull()
                if (settings == null) {
                    result.error("INVALID_JSON", "Could not parse settings json.", null)
                    return
                }
                runtime.saveSettings(settings)
                applyKeepScreenAwake(settings.keepScreenAwake)
                result.success(true)
            }
            "resetSettings" -> {
                val defaults = runtime.resetSettings()
                applyKeepScreenAwake(defaults.keepScreenAwake)
                result.success(defaults.toMap())
            }
            "getAppInfo" -> {
                val pkgInfo = runCatching {
                    activity.packageManager.getPackageInfo(activity.packageName, 0)
                }.getOrNull()
                val versionCode = if (pkgInfo != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        pkgInfo.longVersionCode
                    } else {
                        @Suppress("DEPRECATION")
                        pkgInfo.versionCode.toLong()
                    }
                } else {
                    1L
                }
                result.success(
                    mapOf(
                        "appName" to "AutoLudu Lite",
                        "packageName" to activity.packageName,
                        "versionName" to (pkgInfo?.versionName ?: "1.0.0"),
                        "versionCode" to versionCode,
                        "sdkInt" to Build.VERSION.SDK_INT,
                    )
                )
            }
            else -> result.notImplemented()
        }
    }

    override fun onSnapshot(snapshot: EngineSnapshot) {
        emitEvent(mapOf("type" to "snapshot", "data" to snapshot.toMap()))
    }

    override fun onConfigUpdated(config: ClickConfig, savedConfigs: List<ClickConfig>) {
        emitEvent(
            mapOf(
                "type" to "configUpdated",
                "activeConfig" to config.toMap(),
                "savedConfigs" to savedConfigs.map { it.toMap() },
            )
        )
    }

    override fun onSettingsUpdated(settings: AppSettings) {
        emitEvent(mapOf("type" to "settingsUpdated", "settings" to settings.toMap()))
    }

    override fun onPermissionsChanged(permissions: Map<String, Any>) {
        emitEvent(mapOf("type" to "permissionsChanged", "data" to permissions))
    }

    override fun onError(message: String) {
        emitEvent(mapOf("type" to "error", "message" to message))
    }

    override fun onOpenRoute(route: String) {
        emitEvent(mapOf("type" to "openRoute", "route" to route))
    }

    private fun emitEvent(payload: Map<String, Any?>) {
        mainHandler.post {
            runCatching { eventSink?.success(payload) }
        }
    }

    private fun applyKeepScreenAwake(enabled: Boolean) {
        mainHandler.post {
            if (enabled) {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    private fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${activity.packageName}"),
        )
        runCatching { activity.startActivity(intent) }.onFailure {
            openAppDetailsSettings()
        }
    }

    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        runCatching { activity.startActivity(intent) }
    }

    private fun openAppDetailsSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${activity.packageName}"),
        )
        runCatching { activity.startActivity(intent) }
    }

    companion object {
        const val CONTROL_CHANNEL = "com.auto.ludu/control"
        const val EVENT_CHANNEL = "com.auto.ludu/events"
        const val REQUEST_NOTIFICATIONS = 4108
    }
}
