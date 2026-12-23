import 'dart:async';
import 'dart:convert';
import 'package:flutter/services.dart';
import '../models/click_models.dart';

class LoadedNativeState {
  final ClickConfig activeConfig;
  final List<ClickConfig> savedConfigs;
  final AppSettings settings;
  final EngineSnapshot snapshot;
  final PermissionStatus permissions;

  const LoadedNativeState({
    required this.activeConfig,
    required this.savedConfigs,
    required this.settings,
    required this.snapshot,
    required this.permissions,
  });
}

/// Abstract platform contract enabling deterministic unit and widget testing.
abstract class AutoLuduPlatform {
  Stream<Map<dynamic, dynamic>> get events;
  Future<LoadedNativeState> loadState();
  Future<PermissionStatus> getPermissions();
  Future<EngineSnapshot> getStatus();
  Future<AppInfo> getAppInfo();
  Future<void> requestOverlayPermission();
  Future<void> openAccessibilitySettings();
  Future<void> requestNotificationPermission();
  Future<void> openAppSettings();
  Future<bool> showOverlay();
  Future<void> hideOverlay();
  Future<bool> enterAddPointMode({bool minimizeApp = true});
  Future<bool> startClicking({ClickConfig? config, bool showOverlay = true});
  Future<bool> pauseClicking();
  Future<bool> resumeClicking();
  Future<void> stopClicking();
  Future<void> saveActiveConfig(ClickConfig config);
  Future<void> saveConfigs(List<ClickConfig> configs);
  Future<void> saveSettings(AppSettings settings);
  Future<AppSettings> resetSettings();
}

class MethodChannelAutoLuduPlatform implements AutoLuduPlatform {
  static const MethodChannel _control = MethodChannel('com.auto.ludu/control');
  static const EventChannel _eventChannel = EventChannel('com.auto.ludu/events');

  Stream<Map<dynamic, dynamic>>? _cachedStream;

  @override
  Stream<Map<dynamic, dynamic>> get events {
    _cachedStream ??= _eventChannel.receiveBroadcastStream().map((event) {
      if (event is Map) return event;
      return const <dynamic, dynamic>{};
    }).asBroadcastStream();
    return _cachedStream!;
  }

  @override
  Future<LoadedNativeState> loadState() async {
    final raw = await _control.invokeMapMethod<dynamic, dynamic>('loadState') ?? {};
    final activeMap = raw['activeConfig'] as Map<dynamic, dynamic>? ?? {};
    final settingsMap = raw['settings'] as Map<dynamic, dynamic>? ?? {};
    final snapshotMap = raw['snapshot'] as Map<dynamic, dynamic>? ?? {};
    final permMap = raw['permissions'] as Map<dynamic, dynamic>? ?? {};
    final rawSaved = raw['savedConfigs'];
    final active = ClickConfig.fromMap(activeMap);
    final saved = <ClickConfig>[];
    if (rawSaved is List) {
      for (final item in rawSaved) {
        if (item is Map) saved.add(ClickConfig.fromMap(item));
      }
    }
    if (saved.isEmpty) saved.add(active);
    return LoadedNativeState(
      activeConfig: active,
      savedConfigs: saved,
      settings: AppSettings.fromMap(settingsMap),
      snapshot: EngineSnapshot.fromMap(snapshotMap),
      permissions: PermissionStatus.fromMap(permMap),
    );
  }

  @override
  Future<PermissionStatus> getPermissions() async {
    final raw = await _control.invokeMapMethod<dynamic, dynamic>('getPermissions') ?? {};
    return PermissionStatus.fromMap(raw);
  }

  @override
  Future<EngineSnapshot> getStatus() async {
    final raw = await _control.invokeMapMethod<dynamic, dynamic>('getStatus') ?? {};
    return EngineSnapshot.fromMap(raw);
  }

  @override
  Future<AppInfo> getAppInfo() async {
    final raw = await _control.invokeMapMethod<dynamic, dynamic>('getAppInfo') ?? {};
    return AppInfo.fromMap(raw);
  }

  @override
  Future<void> requestOverlayPermission() async {
    await _control.invokeMethod<bool>('requestOverlayPermission');
  }

  @override
  Future<void> openAccessibilitySettings() async {
    await _control.invokeMethod<bool>('openAccessibilitySettings');
  }

  @override
  Future<void> requestNotificationPermission() async {
    await _control.invokeMethod<bool>('requestNotificationPermission');
  }

  @override
  Future<void> openAppSettings() async {
    await _control.invokeMethod<bool>('openAppSettings');
  }

  @override
  Future<bool> showOverlay() async {
    return await _control.invokeMethod<bool>('showOverlay') ?? false;
  }

  @override
  Future<void> hideOverlay() async {
    await _control.invokeMethod<bool>('hideOverlay');
  }

  @override
  Future<bool> enterAddPointMode({bool minimizeApp = true}) async {
    return await _control.invokeMethod<bool>('enterAddPointMode', {
          'minimizeApp': minimizeApp,
        }) ??
        false;
  }

  @override
  Future<bool> startClicking({ClickConfig? config, bool showOverlay = true}) async {
    return await _control.invokeMethod<bool>('startClicking', {
          if (config != null) 'configJson': config.toJsonString(),
          'showOverlay': showOverlay,
        }) ??
        false;
  }

  @override
  Future<bool> pauseClicking() async {
    return await _control.invokeMethod<bool>('pauseClicking') ?? false;
  }

  @override
  Future<bool> resumeClicking() async {
    return await _control.invokeMethod<bool>('resumeClicking') ?? false;
  }

  @override
  Future<void> stopClicking() async {
    await _control.invokeMethod<bool>('stopClicking');
  }

  @override
  Future<void> saveActiveConfig(ClickConfig config) async {
    await _control.invokeMethod<bool>('saveActiveConfig', {
      'json': config.toJsonString(),
    });
  }

  @override
  Future<void> saveConfigs(List<ClickConfig> configs) async {
    await _control.invokeMethod<bool>('saveConfigs', {
      'json': jsonEncode(configs.map((c) => c.toJson()).toList()),
    });
  }

  @override
  Future<void> saveSettings(AppSettings settings) async {
    await _control.invokeMethod<bool>('saveSettings', {
      'json': settings.toJsonString(),
    });
  }

  @override
  Future<AppSettings> resetSettings() async {
    final raw = await _control.invokeMapMethod<dynamic, dynamic>('resetSettings') ?? {};
    return AppSettings.fromMap(raw);
  }
}
