import 'dart:async';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import '../models/click_models.dart';
import '../services/native_bridge.dart';

/// Minimal state manager for AutoLudu Lite's single-screen launcher UI.
class AutoLuduController extends ChangeNotifier {
  final AutoLuduPlatform platform;

  EngineSnapshot _snapshot = const EngineSnapshot();
  PermissionStatus _permissions = const PermissionStatus();
  AppInfo _appInfo = const AppInfo();

  bool _loading = true;
  String? _lastNotice;
  bool _lastNoticeIsError = false;

  StreamSubscription<Map<dynamic, dynamic>>? _eventSub;

  AutoLuduController(this.platform);

  EngineSnapshot get snapshot => _snapshot;
  PermissionStatus get permissions => _permissions;
  AppInfo get appInfo => _appInfo;
  bool get loading => _loading;
  String? get lastNotice => _lastNotice;
  bool get lastNoticeIsError => _lastNoticeIsError;

  Future<void> initialize() async {
    try {
      final loaded = await platform.loadState();
      _snapshot = loaded.snapshot;
      _permissions = loaded.permissions;
      _appInfo = await platform.getAppInfo();
    } on MissingPluginException {
      _setNotice('Android native service is unavailable in this preview.', isError: true);
    } on PlatformException catch (e) {
      _setNotice(e.message ?? 'Could not initialize service.', isError: true);
    } finally {
      _loading = false;
      notifyListeners();
    }

    _eventSub?.cancel();
    _eventSub = platform.events.listen(
      _handleNativeEvent,
      onError: (Object error) {
        _setNotice('Service stream error: $error', isError: true);
      },
    );
  }

  @override
  void dispose() {
    _eventSub?.cancel();
    super.dispose();
  }

  void clearNotice() {
    if (_lastNotice != null) {
      _lastNotice = null;
      notifyListeners();
    }
  }

  Future<void> refreshPermissionsAndStatus() async {
    try {
      _permissions = await platform.getPermissions();
      _snapshot = await platform.getStatus();
      notifyListeners();
    } on PlatformException catch (e) {
      _setNotice(e.message ?? 'Failed to refresh status.', isError: true);
    } on MissingPluginException {
      // Ignore outside Android runtime.
    }
  }

  Future<void> openAccessibilitySettings() async {
    await platform.openAccessibilitySettings();
  }

  Future<void> requestOverlayPermission() async {
    await platform.requestOverlayPermission();
  }

  Future<void> openAppSettings() async {
    await platform.openAppSettings();
  }

  Future<bool> toggleOverlay() async {
    try {
      if (_snapshot.overlayVisible) {
        await platform.hideOverlay();
        return false;
      } else {
        return await platform.showOverlay();
      }
    } on PlatformException catch (e) {
      _setNotice(e.message ?? 'Unable to open floating bar.', isError: true);
      return false;
    }
  }

  void _handleNativeEvent(Map<dynamic, dynamic> event) {
    final type = event['type']?.toString();
    switch (type) {
      case 'snapshot':
        final data = event['data'];
        if (data is Map) {
          _snapshot = EngineSnapshot.fromMap(data);
          _permissions = PermissionStatus(
            accessibilityEnabled: _snapshot.accessibilityEnabled,
            overlayGranted: _snapshot.overlayPermissionGranted,
            notificationsGranted: _snapshot.notificationsGranted,
            sdkInt: _permissions.sdkInt,
          );
          notifyListeners();
        }
      case 'permissionsChanged':
        final data = event['data'];
        if (data is Map) {
          _permissions = PermissionStatus.fromMap(data);
          notifyListeners();
        }
      case 'error':
        final msg = event['message']?.toString();
        if (msg != null && msg.isNotEmpty) {
          _setNotice(msg, isError: true);
        }
    }
  }

  void _setNotice(String message, {bool isError = false}) {
    _lastNotice = message;
    _lastNoticeIsError = isError;
    notifyListeners();
  }
}
