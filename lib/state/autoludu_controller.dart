import 'dart:async';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import '../models/click_models.dart';
import '../services/native_bridge.dart';

class AutoLuduController extends ChangeNotifier {
  final AutoLuduPlatform platform;

  ClickConfig _activeConfig = const ClickConfig();
  List<ClickConfig> _savedConfigs = const [ClickConfig()];
  AppSettings _settings = const AppSettings();
  EngineSnapshot _snapshot = const EngineSnapshot();
  PermissionStatus _permissions = const PermissionStatus();
  AppInfo _appInfo = const AppInfo();

  bool _loading = true;
  String? _lastNotice;
  bool _lastNoticeIsError = false;
  int _selectedTabIndex = 0;

  StreamSubscription<Map<dynamic, dynamic>>? _eventSub;

  AutoLuduController(this.platform);

  ClickConfig get activeConfig => _activeConfig;
  List<ClickConfig> get savedConfigs => _savedConfigs;
  AppSettings get settings => _settings;
  EngineSnapshot get snapshot => _snapshot;
  PermissionStatus get permissions => _permissions;
  AppInfo get appInfo => _appInfo;
  bool get loading => _loading;
  String? get lastNotice => _lastNotice;
  bool get lastNoticeIsError => _lastNoticeIsError;
  int get selectedTabIndex => _selectedTabIndex;

  Future<void> initialize() async {
    try {
      final loaded = await platform.loadState();
      _activeConfig = loaded.activeConfig;
      _savedConfigs = loaded.savedConfigs;
      _settings = loaded.settings;
      _snapshot = loaded.snapshot;
      _permissions = loaded.permissions;
      _appInfo = await platform.getAppInfo();
    } on MissingPluginException {
      _setNotice('Native Android bridge unavailable in this preview environment.', isError: true);
    } on PlatformException catch (e) {
      _setNotice(e.message ?? 'Could not initialize native engine.', isError: true);
    } finally {
      _loading = false;
      notifyListeners();
    }

    _eventSub?.cancel();
    _eventSub = platform.events.listen(
      _handleNativeEvent,
      onError: (Object error) {
        _setNotice('Event stream error: $error', isError: true);
      },
    );
  }

  @override
  void dispose() {
    _eventSub?.cancel();
    super.dispose();
  }

  void setTabIndex(int index) {
    final safe = index.clamp(0, 2);
    if (_selectedTabIndex != safe) {
      _selectedTabIndex = safe;
      notifyListeners();
    }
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

  Future<void> requestOverlayPermission() async {
    await platform.requestOverlayPermission();
  }

  Future<void> openAccessibilitySettings() async {
    await platform.openAccessibilitySettings();
  }

  Future<void> requestNotificationPermission() async {
    await platform.requestNotificationPermission();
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
        final ok = await platform.showOverlay();
        if (ok) {
          _setNotice('Floating controls launched.');
        }
        return ok;
      }
    } on PlatformException catch (e) {
      _setNotice(e.message ?? 'Unable to open floating controls.', isError: true);
      return false;
    }
  }

  Future<bool> launchFloatingCrosshair({bool minimizeApp = true}) async {
    try {
      return await platform.enterAddPointMode(minimizeApp: minimizeApp);
    } on PlatformException catch (e) {
      _setNotice(e.message ?? 'Overlay permission required for crosshair.', isError: true);
      return false;
    }
  }

  Future<bool> startClicking() async {
    try {
      return await platform.startClicking(config: _activeConfig, showOverlay: true);
    } on PlatformException catch (e) {
      _setNotice(e.message ?? 'Failed to start clicking.', isError: true);
      return false;
    }
  }

  Future<void> pauseOrResume() async {
    try {
      if (_snapshot.state == EngineState.paused) {
        await platform.resumeClicking();
      } else if (_snapshot.state.isBusy) {
        await platform.pauseClicking();
      }
    } on PlatformException catch (e) {
      _setNotice(e.message ?? 'Failed to toggle pause.', isError: true);
    }
  }

  Future<void> stopClicking() async {
    try {
      await platform.stopClicking();
    } on PlatformException catch (e) {
      _setNotice(e.message ?? 'Failed to stop clicking.', isError: true);
    }
  }

  Future<void> updateActiveConfig(ClickConfig config) async {
    _activeConfig = config;
    final list = _savedConfigs.toList();
    final idx = list.indexWhere((c) => c.id == config.id);
    if (idx >= 0) {
      list[idx] = config;
      _savedConfigs = list;
    }
    notifyListeners();
    try {
      await platform.saveActiveConfig(config);
    } on PlatformException catch (e) {
      _setNotice(e.message ?? 'Failed to save configuration.', isError: true);
    }
  }

  Future<void> addManualPoint({
    required double x,
    required double y,
    String? label,
    int delayAfterMs = 0,
    int? holdDurationMs,
  }) async {
    final sw = _snapshot.screenWidth.clamp(1, 20000);
    final sh = _snapshot.screenHeight.clamp(1, 20000);
    final safeX = x.clamp(0.0, (sw - 1).toDouble());
    final safeY = y.clamp(0.0, (sh - 1).toDouble());
    final nextNum = _activeConfig.points.length + 1;
    final pt = ClickPoint(
      id: 'pt_${DateTime.now().microsecondsSinceEpoch}_$nextNum',
      label: (label == null || label.trim().isEmpty) ? 'Point $nextNum' : label.trim(),
      x: safeX,
      y: safeY,
      normalizedX: (safeX / (sw > 1 ? sw - 1 : 1)).clamp(0.0, 1.0),
      normalizedY: (safeY / (sh > 1 ? sh - 1 : 1)).clamp(0.0, 1.0),
      enabled: true,
      delayAfterMs: delayAfterMs.clamp(0, 60000),
      holdDurationMs: (holdDurationMs ?? _activeConfig.pointHoldMs).clamp(10, 2000),
      screenWidth: sw,
      screenHeight: sh,
    );
    await updateActiveConfig(
      _activeConfig.copyWith(points: [..._activeConfig.points, pt]),
    );
    _setNotice('Added ${pt.label} at (${safeX.round()}, ${safeY.round()}).');
  }

  Future<void> updatePoint(ClickPoint updated) async {
    final sw = updated.screenWidth.clamp(1, 20000);
    final sh = updated.screenHeight.clamp(1, 20000);
    final safeX = updated.x.clamp(0.0, (sw - 1).toDouble());
    final safeY = updated.y.clamp(0.0, (sh - 1).toDouble());
    final normalized = updated.copyWith(
      x: safeX,
      y: safeY,
      normalizedX: (safeX / (sw > 1 ? sw - 1 : 1)).clamp(0.0, 1.0),
      normalizedY: (safeY / (sh > 1 ? sh - 1 : 1)).clamp(0.0, 1.0),
    );
    final next = _activeConfig.points
        .map((pt) => pt.id == normalized.id ? normalized : pt)
        .toList();
    await updateActiveConfig(_activeConfig.copyWith(points: next));
  }

  Future<void> togglePointEnabled(String pointId) async {
    final next = _activeConfig.points
        .map((pt) => pt.id == pointId ? pt.copyWith(enabled: !pt.enabled) : pt)
        .toList();
    await updateActiveConfig(_activeConfig.copyWith(points: next));
  }

  Future<void> deletePoint(String pointId) async {
    final next = _activeConfig.points.where((pt) => pt.id != pointId).toList();
    await updateActiveConfig(_activeConfig.copyWith(points: next));
  }

  Future<void> movePoint(int oldIndex, int newIndex) async {
    if (oldIndex < 0 || oldIndex >= _activeConfig.points.length) return;
    if (newIndex < 0 || newIndex >= _activeConfig.points.length) return;
    if (oldIndex == newIndex) return;
    final list = _activeConfig.points.toList();
    final item = list.removeAt(oldIndex);
    list.insert(newIndex, item);
    await updateActiveConfig(_activeConfig.copyWith(points: list));
  }

  Future<void> selectPreset(String id) async {
    final found = _savedConfigs.where((c) => c.id == id);
    if (found.isEmpty) return;
    await updateActiveConfig(found.first);
    _setNotice('Switched to "${found.first.name}".');
  }

  Future<void> createPreset(String name) async {
    final trimmed = name.trim();
    if (trimmed.isEmpty) return;
    final preset = ClickConfig(
      id: 'cfg_${DateTime.now().microsecondsSinceEpoch}',
      name: trimmed,
      points: const [],
      intervalMs: _settings.defaultIntervalMs,
      repeatCount: 10,
      infinite: true,
      startDelayMs: _settings.startCountdownSec * 1000,
    );
    final updatedList = [..._savedConfigs, preset];
    _savedConfigs = updatedList;
    _activeConfig = preset;
    notifyListeners();
    await platform.saveConfigs(updatedList);
    await platform.saveActiveConfig(preset);
    _setNotice('Created profile "$trimmed".');
  }

  Future<void> duplicateActivePreset(String name) async {
    final trimmed = name.trim();
    if (trimmed.isEmpty) return;
    final copy = _activeConfig.copyWith(
      id: 'cfg_${DateTime.now().microsecondsSinceEpoch}',
      name: trimmed,
    );
    final updatedList = [..._savedConfigs, copy];
    _savedConfigs = updatedList;
    _activeConfig = copy;
    notifyListeners();
    await platform.saveConfigs(updatedList);
    await platform.saveActiveConfig(copy);
    _setNotice('Duplicated profile as "$trimmed".');
  }

  Future<void> renameActivePreset(String newName) async {
    final trimmed = newName.trim();
    if (trimmed.isEmpty) return;
    await updateActiveConfig(_activeConfig.copyWith(name: trimmed));
    await platform.saveConfigs(_savedConfigs);
  }

  Future<void> deletePreset(String id) async {
    if (_savedConfigs.length <= 1) {
      _setNotice('At least one profile must remain.', isError: true);
      return;
    }
    final remaining = _savedConfigs.where((c) => c.id != id).toList();
    _savedConfigs = remaining;
    if (_activeConfig.id == id) {
      _activeConfig = remaining.first;
      await platform.saveActiveConfig(_activeConfig);
    }
    await platform.saveConfigs(remaining);
    notifyListeners();
    _setNotice('Profile deleted.');
  }

  Future<void> updateSettings(AppSettings updated) async {
    _settings = updated;
    notifyListeners();
    try {
      await platform.saveSettings(updated);
    } on PlatformException catch (e) {
      _setNotice(e.message ?? 'Failed to save settings.', isError: true);
    }
  }

  Future<void> resetSettings() async {
    try {
      _settings = await platform.resetSettings();
      notifyListeners();
      _setNotice('Settings restored to defaults.');
    } on PlatformException catch (e) {
      _setNotice(e.message ?? 'Failed to reset settings.', isError: true);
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
      case 'configUpdated':
        final activeMap = event['activeConfig'];
        if (activeMap is Map) {
          _activeConfig = ClickConfig.fromMap(activeMap);
        }
        final saved = event['savedConfigs'];
        if (saved is List) {
          _savedConfigs = saved.whereType<Map>().map(ClickConfig.fromMap).toList();
        }
        notifyListeners();
      case 'settingsUpdated':
        final map = event['settings'];
        if (map is Map) {
          _settings = AppSettings.fromMap(map);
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
      case 'openRoute':
        final route = event['route']?.toString();
        if (route == 'settings') {
          _selectedTabIndex = 2;
          notifyListeners();
        } else if (route == 'config') {
          _selectedTabIndex = 1;
          notifyListeners();
        } else if (route == 'permissions') {
          _selectedTabIndex = 0;
          notifyListeners();
        }
    }
  }

  void _setNotice(String message, {bool isError = false}) {
    _lastNotice = message;
    _lastNoticeIsError = isError;
    notifyListeners();
  }
}

String formatDuration(int durationMs) {
  final totalSec = durationMs ~/ 1000;
  final hours = totalSec ~/ 3600;
  final mins = (totalSec % 3600) ~/ 60;
  final secs = totalSec % 60;
  if (hours > 0) {
    return '${hours.toString().padLeft(2, '0')}:'
        '${mins.toString().padLeft(2, '0')}:'
        '${secs.toString().padLeft(2, '0')}';
  }
  return '${mins.toString().padLeft(2, '0')}:${secs.toString().padLeft(2, '0')}';
}

String formatCompactNumber(int value) {
  if (value >= 1000000) return '${(value / 1000000).toStringAsFixed(1)}M';
  if (value >= 10000) return '${(value / 1000).toStringAsFixed(1)}K';
  final s = value.toString();
  final buf = StringBuffer();
  for (var i = 0; i < s.length; i++) {
    final posFromRight = s.length - i;
    buf.write(s[i]);
    if (posFromRight > 1 && posFromRight % 3 == 1) {
      buf.write(',');
    }
  }
  return buf.toString();
}
