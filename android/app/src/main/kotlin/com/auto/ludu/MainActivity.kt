package com.auto.ludu

import android.content.Intent
import com.auto.ludu.bridge.NativeBridge
import com.auto.ludu.service.AutoLuduRuntime
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine

class MainActivity : FlutterActivity() {

    private var nativeBridge: NativeBridge? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        nativeBridge = NativeBridge(this, flutterEngine.dartExecutor.binaryMessenger)
    }

    override fun onResume() {
        super.onResume()
        nativeBridge?.onHostResume()
        handleRouteIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleRouteIntent(intent)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == NativeBridge.REQUEST_NOTIFICATIONS) {
            AutoLuduRuntime.get(applicationContext).notifyPermissionsChanged()
        }
    }

    override fun onDestroy() {
        nativeBridge?.dispose()
        nativeBridge = null
        super.onDestroy()
    }

    private fun handleRouteIntent(intent: Intent?) {
        val route = intent?.getStringExtra("open_route") ?: return
        intent.removeExtra("open_route")
        nativeBridge?.onRequestRoute(route)
    }
}
