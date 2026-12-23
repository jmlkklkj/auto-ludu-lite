package com.auto.ludu.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * Represents a single tap target on screen.
 * Stores both exact pixel coordinates and normalized [0..1] ratios
 * so positions adapt safely across screen rotations and resolutions.
 */
data class ClickPoint(
    val id: String,
    val label: String,
    val x: Float,
    val y: Float,
    val normalizedX: Float,
    val normalizedY: Float,
    val enabled: Boolean = true,
    val delayAfterMs: Long = 1000L,
    val holdDurationMs: Long = 40L,
    val screenWidth: Int = 1080,
    val screenHeight: Int = 2400,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("x", x.toDouble())
        put("y", y.toDouble())
        put("normalizedX", normalizedX.toDouble())
        put("normalizedY", normalizedY.toDouble())
        put("enabled", enabled)
        put("delayAfterMs", delayAfterMs.coerceIn(0L, ClickConfig.MAX_INTERVAL_MS))
        put("holdDurationMs", holdDurationMs.coerceIn(10L, 2000L))
        put("screenWidth", screenWidth.coerceAtLeast(1))
        put("screenHeight", screenHeight.coerceAtLeast(1))
    }

    fun toMap(): Map<String, Any> = mapOf(
        "id" to id,
        "label" to label,
        "x" to x.toDouble(),
        "y" to y.toDouble(),
        "normalizedX" to normalizedX.toDouble(),
        "normalizedY" to normalizedY.toDouble(),
        "enabled" to enabled,
        "delayAfterMs" to delayAfterMs.coerceIn(0L, ClickConfig.MAX_INTERVAL_MS),
        "holdDurationMs" to holdDurationMs.coerceIn(10L, 2000L),
        "screenWidth" to screenWidth.coerceAtLeast(1),
        "screenHeight" to screenHeight.coerceAtLeast(1),
    )

    companion object {
        fun fromJson(obj: JSONObject): ClickPoint {
            val sw = obj.optInt("screenWidth", 1080).coerceAtLeast(1)
            val sh = obj.optInt("screenHeight", 2400).coerceAtLeast(1)
            val x = obj.optDouble("x", sw / 2.0).toFloat()
            val y = obj.optDouble("y", sh / 2.0).toFloat()
            val nx = obj.optDouble("normalizedX", (x / sw.toFloat()).toDouble()).toFloat().coerceIn(0f, 1f)
            val ny = obj.optDouble("normalizedY", (y / sh.toFloat()).toDouble()).toFloat().coerceIn(0f, 1f)
            return ClickPoint(
                id = obj.optString("id", "pt_${System.currentTimeMillis()}"),
                label = obj.optString("label", "Point"),
                x = x,
                y = y,
                normalizedX = nx,
                normalizedY = ny,
                enabled = obj.optBoolean("enabled", true),
                delayAfterMs = obj.optLong("delayAfterMs", 1000L).coerceIn(0L, ClickConfig.MAX_INTERVAL_MS),
                holdDurationMs = obj.optLong("holdDurationMs", 40L).coerceIn(10L, 2000L),
                screenWidth = sw,
                screenHeight = sh,
            )
        }
    }
}

/**
 * Complete clicking configuration (preset).
 */
data class ClickConfig(
    val id: String = "default",
    val name: String = "Default Profile",
    val points: List<ClickPoint> = emptyList(),
    val intervalMs: Long = 1000L,
    val repeatCount: Int = 10,
    val infinite: Boolean = true,
    val startDelayMs: Long = 0L,
    val pointHoldMs: Long = 40L,
) {
    fun enabledPoints(): List<ClickPoint> = points.filter { it.enabled }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        val arr = JSONArray()
        points.forEach { arr.put(it.toJson()) }
        put("points", arr)
        put("intervalMs", intervalMs.coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS))
        put("repeatCount", repeatCount.coerceIn(1, 1_000_000))
        put("infinite", infinite)
        put("startDelayMs", startDelayMs.coerceIn(0L, 60_000L))
        put("pointHoldMs", pointHoldMs.coerceIn(10L, 2000L))
    }

    fun toMap(): Map<String, Any> = mapOf(
        "id" to id,
        "name" to name,
        "points" to points.map { it.toMap() },
        "intervalMs" to intervalMs.coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS),
        "repeatCount" to repeatCount.coerceIn(1, 1_000_000),
        "infinite" to infinite,
        "startDelayMs" to startDelayMs.coerceIn(0L, 60_000L),
        "pointHoldMs" to pointHoldMs.coerceIn(10L, 2000L),
    )

    companion object {
        const val MIN_INTERVAL_MS = 20L
        const val MAX_INTERVAL_MS = 3_600_000L

        fun fromJson(obj: JSONObject): ClickConfig {
            val pts = mutableListOf<ClickPoint>()
            val arr = obj.optJSONArray("points")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    pts.add(ClickPoint.fromJson(item))
                }
            }
            return ClickConfig(
                id = obj.optString("id", "default"),
                name = obj.optString("name", "Default Profile"),
                points = pts,
                intervalMs = obj.optLong("intervalMs", 200L).coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS),
                repeatCount = obj.optInt("repeatCount", 10).coerceIn(1, 1_000_000),
                infinite = obj.optBoolean("infinite", true),
                startDelayMs = obj.optLong("startDelayMs", 0L).coerceIn(0L, 60_000L),
                pointHoldMs = obj.optLong("pointHoldMs", 40L).coerceIn(10L, 2000L),
            )
        }
    }
}

/**
 * Persistent application & floating overlay preferences.
 */
data class AppSettings(
    val defaultIntervalMs: Long = 200L,
    val overlayOpacity: Float = 0.92f,
    val overlayScale: Float = 1.0f,
    val hapticFeedback: Boolean = true,
    val soundFeedback: Boolean = false,
    val startCountdownSec: Int = 0,
    val keepScreenAwake: Boolean = false,
    val panelX: Int = -1,
    val panelY: Int = -1,
    val panelMinimized: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("defaultIntervalMs", defaultIntervalMs.coerceIn(ClickConfig.MIN_INTERVAL_MS, ClickConfig.MAX_INTERVAL_MS))
        put("overlayOpacity", overlayOpacity.coerceIn(0.40f, 1.0f).toDouble())
        put("overlayScale", overlayScale.coerceIn(0.75f, 1.35f).toDouble())
        put("hapticFeedback", hapticFeedback)
        put("soundFeedback", soundFeedback)
        put("startCountdownSec", startCountdownSec.coerceIn(0, 30))
        put("keepScreenAwake", keepScreenAwake)
        put("panelX", panelX)
        put("panelY", panelY)
        put("panelMinimized", panelMinimized)
    }

    fun toMap(): Map<String, Any> = mapOf(
        "defaultIntervalMs" to defaultIntervalMs.coerceIn(ClickConfig.MIN_INTERVAL_MS, ClickConfig.MAX_INTERVAL_MS),
        "overlayOpacity" to overlayOpacity.coerceIn(0.40f, 1.0f).toDouble(),
        "overlayScale" to overlayScale.coerceIn(0.75f, 1.35f).toDouble(),
        "hapticFeedback" to hapticFeedback,
        "soundFeedback" to soundFeedback,
        "startCountdownSec" to startCountdownSec.coerceIn(0, 30),
        "keepScreenAwake" to keepScreenAwake,
        "panelX" to panelX,
        "panelY" to panelY,
        "panelMinimized" to panelMinimized,
    )

    companion object {
        fun fromJson(obj: JSONObject): AppSettings = AppSettings(
            defaultIntervalMs = obj.optLong("defaultIntervalMs", 200L)
                .coerceIn(ClickConfig.MIN_INTERVAL_MS, ClickConfig.MAX_INTERVAL_MS),
            overlayOpacity = obj.optDouble("overlayOpacity", 0.92).toFloat().coerceIn(0.40f, 1.0f),
            overlayScale = obj.optDouble("overlayScale", 1.0).toFloat().coerceIn(0.75f, 1.35f),
            hapticFeedback = obj.optBoolean("hapticFeedback", true),
            soundFeedback = obj.optBoolean("soundFeedback", false),
            startCountdownSec = obj.optInt("startCountdownSec", 0).coerceIn(0, 30),
            keepScreenAwake = obj.optBoolean("keepScreenAwake", false),
            panelX = obj.optInt("panelX", -1),
            panelY = obj.optInt("panelY", -1),
            panelMinimized = obj.optBoolean("panelMinimized", false),
        )
    }
}

enum class EngineState(val wireName: String) {
    IDLE("idle"),
    COUNTDOWN("countdown"),
    RUNNING("running"),
    PAUSED("paused"),
    STOPPING("stopping");
}

/**
 * Snapshot sent to Flutter over EventChannel and MethodChannel.
 */
data class EngineSnapshot(
    val state: EngineState = EngineState.IDLE,
    val activePointIndex: Int = -1,
    val totalClicks: Long = 0L,
    val sessionDurationMs: Long = 0L,
    val currentRepeat: Int = 0,
    val targetRepeats: Int = 10,
    val infinite: Boolean = true,
    val countdownRemainingMs: Long = 0L,
    val overlayVisible: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val overlayPermissionGranted: Boolean = false,
    val notificationsGranted: Boolean = true,
    val lastError: String? = null,
    val screenWidth: Int = 1080,
    val screenHeight: Int = 2400,
    val configId: String = "default",
    val configName: String = "Default Profile",
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "state" to state.wireName,
        "activePointIndex" to activePointIndex,
        "totalClicks" to totalClicks,
        "sessionDurationMs" to sessionDurationMs,
        "currentRepeat" to currentRepeat,
        "targetRepeats" to targetRepeats,
        "infinite" to infinite,
        "countdownRemainingMs" to countdownRemainingMs,
        "overlayVisible" to overlayVisible,
        "accessibilityEnabled" to accessibilityEnabled,
        "overlayPermissionGranted" to overlayPermissionGranted,
        "notificationsGranted" to notificationsGranted,
        "lastError" to lastError,
        "screenWidth" to screenWidth,
        "screenHeight" to screenHeight,
        "configId" to configId,
        "configName" to configName,
    )
}
