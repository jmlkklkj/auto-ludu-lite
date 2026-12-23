import 'dart:convert';

enum EngineState {
  idle,
  countdown,
  running,
  paused,
  stopping;

  static EngineState fromWire(String? value) {
    return switch (value) {
      'countdown' => EngineState.countdown,
      'running' => EngineState.running,
      'paused' => EngineState.paused,
      'stopping' => EngineState.stopping,
      _ => EngineState.idle,
    };
  }

  String get displayLabel {
    return switch (this) {
      EngineState.idle => 'Idle',
      EngineState.countdown => 'Countdown',
      EngineState.running => 'Clicking',
      EngineState.paused => 'Paused',
      EngineState.stopping => 'Stopping',
    };
  }

  bool get isBusy => this == EngineState.running || this == EngineState.countdown;
}

class ClickPoint {
  final String id;
  final String label;
  final double x;
  final double y;
  final double normalizedX;
  final double normalizedY;
  final bool enabled;
  final int delayAfterMs;
  final int holdDurationMs;
  final int screenWidth;
  final int screenHeight;

  const ClickPoint({
    required this.id,
    required this.label,
    required this.x,
    required this.y,
    required this.normalizedX,
    required this.normalizedY,
    this.enabled = true,
    this.delayAfterMs = 1000,
    this.holdDurationMs = 40,
    this.screenWidth = 1080,
    this.screenHeight = 2400,
  });

  ClickPoint copyWith({
    String? id,
    String? label,
    double? x,
    double? y,
    double? normalizedX,
    double? normalizedY,
    bool? enabled,
    int? delayAfterMs,
    int? holdDurationMs,
    int? screenWidth,
    int? screenHeight,
  }) {
    return ClickPoint(
      id: id ?? this.id,
      label: label ?? this.label,
      x: x ?? this.x,
      y: y ?? this.y,
      normalizedX: normalizedX ?? this.normalizedX,
      normalizedY: normalizedY ?? this.normalizedY,
      enabled: enabled ?? this.enabled,
      delayAfterMs: delayAfterMs ?? this.delayAfterMs,
      holdDurationMs: holdDurationMs ?? this.holdDurationMs,
      screenWidth: screenWidth ?? this.screenWidth,
      screenHeight: screenHeight ?? this.screenHeight,
    );
  }

  Map<String, dynamic> toJson() => {
        'id': id,
        'label': label,
        'x': x,
        'y': y,
        'normalizedX': normalizedX,
        'normalizedY': normalizedY,
        'enabled': enabled,
        'delayAfterMs': delayAfterMs,
        'holdDurationMs': holdDurationMs,
        'screenWidth': screenWidth,
        'screenHeight': screenHeight,
      };

  factory ClickPoint.fromMap(Map<dynamic, dynamic> map) {
    final sw = _asInt(map['screenWidth'], 1080).clamp(1, 20000);
    final sh = _asInt(map['screenHeight'], 2400).clamp(1, 20000);
    final x = _asDouble(map['x'], sw / 2);
    final y = _asDouble(map['y'], sh / 2);
    return ClickPoint(
      id: map['id']?.toString() ?? 'pt_${DateTime.now().microsecondsSinceEpoch}',
      label: map['label']?.toString() ?? 'Point',
      x: x,
      y: y,
      normalizedX: _asDouble(map['normalizedX'], x / sw).clamp(0.0, 1.0),
      normalizedY: _asDouble(map['normalizedY'], y / sh).clamp(0.0, 1.0),
      enabled: map['enabled'] as bool? ?? true,
      delayAfterMs: _asInt(map['delayAfterMs'], 1000).clamp(0, ClickConfig.maxIntervalMs),
      holdDurationMs: _asInt(map['holdDurationMs'], 40).clamp(10, 2000),
      screenWidth: sw,
      screenHeight: sh,
    );
  }
}

class ClickConfig {
  static const int minIntervalMs = 20;
  static const int maxIntervalMs = 3600000;

  final String id;
  final String name;
  final List<ClickPoint> points;
  final int intervalMs;
  final int repeatCount;
  final bool infinite;
  final int startDelayMs;
  final int pointHoldMs;

  const ClickConfig({
    this.id = 'default',
    this.name = 'Default Profile',
    this.points = const [],
    this.intervalMs = 1000,
    this.repeatCount = 10,
    this.infinite = true,
    this.startDelayMs = 0,
    this.pointHoldMs = 40,
  });

  int get enabledPointCount => points.where((p) => p.enabled).length;

  ClickConfig copyWith({
    String? id,
    String? name,
    List<ClickPoint>? points,
    int? intervalMs,
    int? repeatCount,
    bool? infinite,
    int? startDelayMs,
    int? pointHoldMs,
  }) {
    return ClickConfig(
      id: id ?? this.id,
      name: name ?? this.name,
      points: points ?? this.points,
      intervalMs: (intervalMs ?? this.intervalMs).clamp(minIntervalMs, maxIntervalMs),
      repeatCount: (repeatCount ?? this.repeatCount).clamp(1, 1000000),
      infinite: infinite ?? this.infinite,
      startDelayMs: (startDelayMs ?? this.startDelayMs).clamp(0, 60000),
      pointHoldMs: (pointHoldMs ?? this.pointHoldMs).clamp(10, 2000),
    );
  }

  Map<String, dynamic> toJson() => {
        'id': id,
        'name': name,
        'points': points.map((p) => p.toJson()).toList(),
        'intervalMs': intervalMs.clamp(minIntervalMs, maxIntervalMs),
        'repeatCount': repeatCount.clamp(1, 1000000),
        'infinite': infinite,
        'startDelayMs': startDelayMs.clamp(0, 60000),
        'pointHoldMs': pointHoldMs.clamp(10, 2000),
      };

  String toJsonString() => jsonEncode(toJson());

  factory ClickConfig.fromMap(Map<dynamic, dynamic> map) {
    final rawPts = map['points'];
    final points = <ClickPoint>[];
    if (rawPts is List) {
      for (final item in rawPts) {
        if (item is Map) {
          points.add(ClickPoint.fromMap(item));
        }
      }
    }
    return ClickConfig(
      id: map['id']?.toString() ?? 'default',
      name: map['name']?.toString() ?? 'Default Profile',
      points: points,
      intervalMs: _asInt(map['intervalMs'], 200).clamp(minIntervalMs, maxIntervalMs),
      repeatCount: _asInt(map['repeatCount'], 10).clamp(1, 1000000),
      infinite: map['infinite'] as bool? ?? true,
      startDelayMs: _asInt(map['startDelayMs'], 0).clamp(0, 60000),
      pointHoldMs: _asInt(map['pointHoldMs'], 40).clamp(10, 2000),
    );
  }
}

class AppSettings {
  final int defaultIntervalMs;
  final double overlayOpacity;
  final double overlayScale;
  final bool hapticFeedback;
  final bool soundFeedback;
  final int startCountdownSec;
  final bool keepScreenAwake;
  final int panelX;
  final int panelY;
  final bool panelMinimized;

  const AppSettings({
    this.defaultIntervalMs = 200,
    this.overlayOpacity = 0.92,
    this.overlayScale = 1.0,
    this.hapticFeedback = true,
    this.soundFeedback = false,
    this.startCountdownSec = 0,
    this.keepScreenAwake = false,
    this.panelX = -1,
    this.panelY = -1,
    this.panelMinimized = false,
  });

  AppSettings copyWith({
    int? defaultIntervalMs,
    double? overlayOpacity,
    double? overlayScale,
    bool? hapticFeedback,
    bool? soundFeedback,
    int? startCountdownSec,
    bool? keepScreenAwake,
    int? panelX,
    int? panelY,
    bool? panelMinimized,
  }) {
    return AppSettings(
      defaultIntervalMs: (defaultIntervalMs ?? this.defaultIntervalMs)
          .clamp(ClickConfig.minIntervalMs, ClickConfig.maxIntervalMs),
      overlayOpacity: (overlayOpacity ?? this.overlayOpacity).clamp(0.40, 1.0),
      overlayScale: (overlayScale ?? this.overlayScale).clamp(0.75, 1.35),
      hapticFeedback: hapticFeedback ?? this.hapticFeedback,
      soundFeedback: soundFeedback ?? this.soundFeedback,
      startCountdownSec: (startCountdownSec ?? this.startCountdownSec).clamp(0, 30),
      keepScreenAwake: keepScreenAwake ?? this.keepScreenAwake,
      panelX: panelX ?? this.panelX,
      panelY: panelY ?? this.panelY,
      panelMinimized: panelMinimized ?? this.panelMinimized,
    );
  }

  Map<String, dynamic> toJson() => {
        'defaultIntervalMs': defaultIntervalMs,
        'overlayOpacity': overlayOpacity,
        'overlayScale': overlayScale,
        'hapticFeedback': hapticFeedback,
        'soundFeedback': soundFeedback,
        'startCountdownSec': startCountdownSec,
        'keepScreenAwake': keepScreenAwake,
        'panelX': panelX,
        'panelY': panelY,
        'panelMinimized': panelMinimized,
      };

  String toJsonString() => jsonEncode(toJson());

  factory AppSettings.fromMap(Map<dynamic, dynamic> map) {
    return AppSettings(
      defaultIntervalMs: _asInt(map['defaultIntervalMs'], 200)
          .clamp(ClickConfig.minIntervalMs, ClickConfig.maxIntervalMs),
      overlayOpacity: _asDouble(map['overlayOpacity'], 0.92).clamp(0.40, 1.0),
      overlayScale: _asDouble(map['overlayScale'], 1.0).clamp(0.75, 1.35),
      hapticFeedback: map['hapticFeedback'] as bool? ?? true,
      soundFeedback: map['soundFeedback'] as bool? ?? false,
      startCountdownSec: _asInt(map['startCountdownSec'], 0).clamp(0, 30),
      keepScreenAwake: map['keepScreenAwake'] as bool? ?? false,
      panelX: _asInt(map['panelX'], -1),
      panelY: _asInt(map['panelY'], -1),
      panelMinimized: map['panelMinimized'] as bool? ?? false,
    );
  }
}

class PermissionStatus {
  final bool accessibilityEnabled;
  final bool overlayGranted;
  final bool notificationsGranted;
  final int sdkInt;

  const PermissionStatus({
    this.accessibilityEnabled = false,
    this.overlayGranted = false,
    this.notificationsGranted = true,
    this.sdkInt = 34,
  });

  bool get allRequiredGranted => accessibilityEnabled && overlayGranted;

  factory PermissionStatus.fromMap(Map<dynamic, dynamic> map) {
    return PermissionStatus(
      accessibilityEnabled: map['accessibilityEnabled'] as bool? ?? false,
      overlayGranted: map['overlayGranted'] as bool? ?? false,
      notificationsGranted: map['notificationsGranted'] as bool? ?? true,
      sdkInt: _asInt(map['sdkInt'], 34),
    );
  }
}

class EngineSnapshot {
  final EngineState state;
  final int activePointIndex;
  final int totalClicks;
  final int sessionDurationMs;
  final int currentRepeat;
  final int targetRepeats;
  final bool infinite;
  final int countdownRemainingMs;
  final bool overlayVisible;
  final bool accessibilityEnabled;
  final bool overlayPermissionGranted;
  final bool notificationsGranted;
  final String? lastError;
  final int screenWidth;
  final int screenHeight;
  final String configId;
  final String configName;

  const EngineSnapshot({
    this.state = EngineState.idle,
    this.activePointIndex = -1,
    this.totalClicks = 0,
    this.sessionDurationMs = 0,
    this.currentRepeat = 0,
    this.targetRepeats = 10,
    this.infinite = true,
    this.countdownRemainingMs = 0,
    this.overlayVisible = false,
    this.accessibilityEnabled = false,
    this.overlayPermissionGranted = false,
    this.notificationsGranted = true,
    this.lastError,
    this.screenWidth = 1080,
    this.screenHeight = 2400,
    this.configId = 'default',
    this.configName = 'Default Profile',
  });

  factory EngineSnapshot.fromMap(Map<dynamic, dynamic> map) {
    return EngineSnapshot(
      state: EngineState.fromWire(map['state']?.toString()),
      activePointIndex: _asInt(map['activePointIndex'], -1),
      totalClicks: _asInt(map['totalClicks'], 0),
      sessionDurationMs: _asInt(map['sessionDurationMs'], 0),
      currentRepeat: _asInt(map['currentRepeat'], 0),
      targetRepeats: _asInt(map['targetRepeats'], 10),
      infinite: map['infinite'] as bool? ?? true,
      countdownRemainingMs: _asInt(map['countdownRemainingMs'], 0),
      overlayVisible: map['overlayVisible'] as bool? ?? false,
      accessibilityEnabled: map['accessibilityEnabled'] as bool? ?? false,
      overlayPermissionGranted: map['overlayPermissionGranted'] as bool? ?? false,
      notificationsGranted: map['notificationsGranted'] as bool? ?? true,
      lastError: map['lastError']?.toString(),
      screenWidth: _asInt(map['screenWidth'], 1080).clamp(1, 20000),
      screenHeight: _asInt(map['screenHeight'], 2400).clamp(1, 20000),
      configId: map['configId']?.toString() ?? 'default',
      configName: map['configName']?.toString() ?? 'Default Profile',
    );
  }
}

class AppInfo {
  final String appName;
  final String packageName;
  final String versionName;
  final int versionCode;
  final int sdkInt;

  const AppInfo({
    this.appName = 'AutoLudu Lite',
    this.packageName = 'com.auto.ludu',
    this.versionName = '1.0.0',
    this.versionCode = 1,
    this.sdkInt = 34,
  });

  factory AppInfo.fromMap(Map<dynamic, dynamic> map) {
    return AppInfo(
      appName: map['appName']?.toString() ?? 'AutoLudu Lite',
      packageName: map['packageName']?.toString() ?? 'com.auto.ludu',
      versionName: map['versionName']?.toString() ?? '1.0.0',
      versionCode: _asInt(map['versionCode'], 1),
      sdkInt: _asInt(map['sdkInt'], 34),
    );
  }
}

int _asInt(dynamic value, int fallback) {
  if (value is int) return value;
  if (value is double) return value.round();
  if (value is String) return int.tryParse(value) ?? fallback;
  return fallback;
}

double _asDouble(dynamic value, double fallback) {
  if (value is double) return value;
  if (value is int) return value.toDouble();
  if (value is String) return double.tryParse(value) ?? fallback;
  return fallback;
}
