package com.auto.ludu.util

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.auto.ludu.service.AutoLuduAccessibilityService

object PermissionHelper {

    fun isOverlayPermissionGranted(context: Context): Boolean {
        return Settings.canDrawOverlays(context)
    }

    fun isNotificationPermissionGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        if (AutoLuduAccessibilityService.isConnected()) return true

        val expectedComponent = ComponentName(context, AutoLuduAccessibilityService::class.java)
        val expectedFlat = expectedComponent.flattenToString()
        val expectedShort = expectedComponent.flattenToShortString()

        // Check AccessibilityManager first
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        if (am != null) {
            val enabledServices = am.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK
            )
            for (service in enabledServices) {
                val info = service.resolveInfo?.serviceInfo ?: continue
                if (info.packageName == context.packageName &&
                    info.name == AutoLuduAccessibilityService::class.java.name
                ) {
                    return true
                }
            }
        }

        // Fallback to Settings.Secure string check
        val enabledSetting = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        }.getOrNull() ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledSetting)
        while (splitter.hasNext()) {
            val item = splitter.next()
            if (item.equals(expectedFlat, ignoreCase = true) ||
                item.equals(expectedShort, ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    fun getPermissionMap(context: Context): Map<String, Any> = mapOf(
        "accessibilityEnabled" to isAccessibilityServiceEnabled(context),
        "accessibilityConnected" to AutoLuduAccessibilityService.isConnected(),
        "overlayGranted" to isOverlayPermissionGranted(context),
        "notificationsGranted" to isNotificationPermissionGranted(context),
        "sdkInt" to Build.VERSION.SDK_INT,
    )
}
