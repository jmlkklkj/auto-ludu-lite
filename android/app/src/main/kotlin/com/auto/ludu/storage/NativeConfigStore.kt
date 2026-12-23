package com.auto.ludu.storage

import android.content.Context
import android.content.SharedPreferences
import com.auto.ludu.model.AppSettings
import com.auto.ludu.model.ClickConfig
import org.json.JSONArray
import org.json.JSONObject

/**
 * Single offline source of truth shared between the Flutter UI, floating overlay,
 * and AccessibilityService. Uses SharedPreferences for zero-latency persistence.
 */
class NativeConfigStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun loadActiveConfig(): ClickConfig {
        val raw = prefs.getString(KEY_ACTIVE_CONFIG, null) ?: return ClickConfig()
        return runCatching { ClickConfig.fromJson(JSONObject(raw)) }
            .getOrElse { ClickConfig() }
    }

    @Synchronized
    fun saveActiveConfig(config: ClickConfig) {
        prefs.edit().putString(KEY_ACTIVE_CONFIG, config.toJson().toString()).apply()
        // Keep matching preset in saved list synchronized if present.
        val presets = loadSavedConfigs().toMutableList()
        val idx = presets.indexOfFirst { it.id == config.id }
        if (idx >= 0) {
            presets[idx] = config
            saveConfigsInternal(presets)
        } else if (presets.isEmpty()) {
            presets.add(config)
            saveConfigsInternal(presets)
        }
    }

    @Synchronized
    fun loadSavedConfigs(): List<ClickConfig> {
        val raw = prefs.getString(KEY_SAVED_CONFIGS, null) ?: return listOf(loadActiveConfig())
        return runCatching {
            val arr = JSONArray(raw)
            val result = mutableListOf<ClickConfig>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                result.add(ClickConfig.fromJson(obj))
            }
            if (result.isEmpty()) listOf(loadActiveConfig()) else result
        }.getOrElse { listOf(loadActiveConfig()) }
    }

    @Synchronized
    fun saveConfigs(configs: List<ClickConfig>) {
        saveConfigsInternal(configs)
    }

    private fun saveConfigsInternal(configs: List<ClickConfig>) {
        val arr = JSONArray()
        configs.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_SAVED_CONFIGS, arr.toString()).apply()
    }

    @Synchronized
    fun loadSettings(): AppSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return AppSettings()
        return runCatching { AppSettings.fromJson(JSONObject(raw)) }
            .getOrElse { AppSettings() }
    }

    @Synchronized
    fun saveSettings(settings: AppSettings) {
        prefs.edit().putString(KEY_SETTINGS, settings.toJson().toString()).apply()
    }

    @Synchronized
    fun updatePanelPosition(x: Int, y: Int, minimized: Boolean) {
        val current = loadSettings()
        saveSettings(current.copy(panelX = x, panelY = y, panelMinimized = minimized))
    }

    @Synchronized
    fun resetSettings(): AppSettings {
        val defaults = AppSettings()
        saveSettings(defaults)
        return defaults
    }

    companion object {
        private const val PREFS_NAME = "autoludu_native_prefs"
        private const val KEY_ACTIVE_CONFIG = "active_config_json"
        private const val KEY_SAVED_CONFIGS = "saved_configs_json"
        private const val KEY_SETTINGS = "app_settings_json"
    }
}
