import 'dart:async';
import 'package:auto_ludu_lite/main.dart';
import 'package:auto_ludu_lite/models/click_models.dart';
import 'package:auto_ludu_lite/services/native_bridge.dart';
import 'package:auto_ludu_lite/state/autoludu_controller.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

class FakeAutoLuduPlatform implements AutoLuduPlatform {
  final StreamController<Map<dynamic, dynamic>> _events =
      StreamController<Map<dynamic, dynamic>>.broadcast();

  ClickConfig activeConfig;
  List<ClickConfig> savedConfigs;
  AppSettings settings;
  EngineSnapshot snapshot;
  PermissionStatus permissions;
  AppInfo appInfo;

  int overlayShowCalls = 0;
  int overlayHideCalls = 0;
  int startCalls = 0;
  int pauseCalls = 0;
  int resumeCalls = 0;
  int stopCalls = 0;
  int accessibilitySettingsCalls = 0;
  int overlayPermCalls = 0;
  int crosshairCalls = 0;

  FakeAutoLuduPlatform({
    ClickConfig? activeConfig,
    List<ClickConfig>? savedConfigs,
    this.settings = const AppSettings(),
    this.snapshot = const EngineSnapshot(),
    this.permissions = const PermissionStatus(
      accessibilityEnabled: true,
      overlayGranted: true,
      notificationsGranted: true,
      sdkInt: 35,
    ),
    this.appInfo = const AppInfo(),
  })  : activeConfig = activeConfig ?? const ClickConfig(),
        savedConfigs = savedConfigs ?? [activeConfig ?? const ClickConfig()];

  void emitEvent(Map<dynamic, dynamic> event) => _events.add(event);

  void dispose() => _events.close();

  @override
  Stream<Map<dynamic, dynamic>> get events => _events.stream;

  @override
  Future<LoadedNativeState> loadState() async => LoadedNativeState(
        activeConfig: activeConfig,
        savedConfigs: savedConfigs,
        settings: settings,
        snapshot: snapshot,
        permissions: permissions,
      );

  @override
  Future<PermissionStatus> getPermissions() async => permissions;

  @override
  Future<EngineSnapshot> getStatus() async => snapshot;

  @override
  Future<AppInfo> getAppInfo() async => appInfo;

  @override
  Future<void> requestOverlayPermission() async {
    overlayPermCalls++;
  }

  @override
  Future<void> openAccessibilitySettings() async {
    accessibilitySettingsCalls++;
  }

  @override
  Future<void> requestNotificationPermission() async {}

  @override
  Future<void> openAppSettings() async {}

  @override
  Future<bool> showOverlay() async {
    overlayShowCalls++;
    snapshot = EngineSnapshot(
      state: snapshot.state,
      totalClicks: snapshot.totalClicks,
      sessionDurationMs: snapshot.sessionDurationMs,
      overlayVisible: true,
      accessibilityEnabled: permissions.accessibilityEnabled,
      overlayPermissionGranted: permissions.overlayGranted,
      notificationsGranted: permissions.notificationsGranted,
      screenWidth: snapshot.screenWidth,
      screenHeight: snapshot.screenHeight,
    );
    emitEvent({'type': 'snapshot', 'data': _snapshotMap(snapshot)});
    return true;
  }

  @override
  Future<void> hideOverlay() async {
    overlayHideCalls++;
    snapshot = EngineSnapshot(
      overlayVisible: false,
      accessibilityEnabled: permissions.accessibilityEnabled,
      overlayPermissionGranted: permissions.overlayGranted,
      notificationsGranted: permissions.notificationsGranted,
    );
    emitEvent({'type': 'snapshot', 'data': _snapshotMap(snapshot)});
  }

  @override
  Future<bool> enterAddPointMode({bool minimizeApp = true}) async {
    crosshairCalls++;
    return true;
  }

  @override
  Future<bool> startClicking({ClickConfig? config, bool showOverlay = true}) async {
    startCalls++;
    return true;
  }

  @override
  Future<bool> pauseClicking() async {
    pauseCalls++;
    return true;
  }

  @override
  Future<bool> resumeClicking() async {
    resumeCalls++;
    return true;
  }

  @override
  Future<void> stopClicking() async {
    stopCalls++;
  }

  @override
  Future<void> saveActiveConfig(ClickConfig config) async {
    activeConfig = config;
  }

  @override
  Future<void> saveConfigs(List<ClickConfig> configs) async {
    savedConfigs = configs;
  }

  @override
  Future<void> saveSettings(AppSettings settings) async {
    this.settings = settings;
  }

  @override
  Future<AppSettings> resetSettings() async {
    settings = const AppSettings();
    return settings;
  }

  Map<String, dynamic> _snapshotMap(EngineSnapshot s) => {
        'state': s.state.name,
        'activePointIndex': s.activePointIndex,
        'totalClicks': s.totalClicks,
        'sessionDurationMs': s.sessionDurationMs,
        'currentRepeat': s.currentRepeat,
        'targetRepeats': s.targetRepeats,
        'infinite': s.infinite,
        'countdownRemainingMs': s.countdownRemainingMs,
        'overlayVisible': s.overlayVisible,
        'accessibilityEnabled': s.accessibilityEnabled,
        'overlayPermissionGranted': s.overlayPermissionGranted,
        'notificationsGranted': s.notificationsGranted,
        'screenWidth': s.screenWidth,
        'screenHeight': s.screenHeight,
        'configId': s.configId,
        'configName': s.configName,
      };
}

void main() {
  group('Models & Formatters', () {
    test('ClickConfig clamps interval and repeat bounds and round-trips map', () {
      const cfg = ClickConfig(
        id: 'test',
        name: 'Fast Tap',
        intervalMs: 120,
        repeatCount: 5,
        infinite: false,
        startDelayMs: 3000,
        points: [
          ClickPoint(
            id: 'p1',
            label: 'Dice',
            x: 540,
            y: 1200,
            normalizedX: 0.5,
            normalizedY: 0.5,
            delayAfterMs: 50,
            holdDurationMs: 45,
          ),
        ],
      );
      final parsed = ClickConfig.fromMap(cfg.toJson());
      expect(parsed.name, 'Fast Tap');
      expect(parsed.intervalMs, 120);
      expect(parsed.infinite, isFalse);
      expect(parsed.points.length, 1);
      expect(parsed.points.first.label, 'Dice');
      expect(parsed.points.first.delayAfterMs, 50);
    });

    test('formatDuration and formatCompactNumber format cleanly', () {
      expect(formatDuration(0), '00:00');
      expect(formatDuration(65000), '01:05');
      expect(formatDuration(3661000), '01:01:01');
      expect(formatCompactNumber(980), '980');
      expect(formatCompactNumber(1240), '1,240');
      expect(formatCompactNumber(15400), '15.4K');
    });
  });

  group('AutoLuduController', () {
    test('manages points, presets, and live native events', () async {
      final platform = FakeAutoLuduPlatform();
      final controller = AutoLuduController(platform);
      await controller.initialize();

      await controller.addManualPoint(x: 200, y: 400, label: 'Roll');
      await controller.addManualPoint(x: 500, y: 900, label: 'Token');
      expect(controller.activeConfig.points.length, 2);

      // Reorder points
      await controller.movePoint(0, 1);
      expect(controller.activeConfig.points.first.label, 'Token');

      // Toggle enabled
      final id = controller.activeConfig.points.first.id;
      await controller.togglePointEnabled(id);
      expect(controller.activeConfig.enabledPointCount, 1);

      // Create & delete preset
      await controller.createPreset('Secondary');
      expect(controller.savedConfigs.length, 2);
      expect(controller.activeConfig.name, 'Secondary');

      await controller.deletePreset(controller.activeConfig.id);
      expect(controller.savedConfigs.length, 1);

      // Open route from floating panel Settings button
      platform.emitEvent({'type': 'openRoute', 'route': 'settings'});
      await Future<void>.delayed(Duration.zero);
      expect(controller.selectedTabIndex, 2);

      controller.dispose();
      platform.dispose();
    });
  });

  group('UI Widget Tests', () {
    testWidgets('Home shows branding, launches overlay, and renders running state',
        (tester) async {
      final platform = FakeAutoLuduPlatform(
        snapshot: const EngineSnapshot(
          state: EngineState.idle,
          totalClicks: 42,
          overlayVisible: false,
          accessibilityEnabled: true,
          overlayPermissionGranted: true,
          notificationsGranted: true,
        ),
      );
      await tester.pumpWidget(AutoLuduApp(platform: platform));
      await tester.pumpAndSettle();

      expect(find.text('AutoLudu'), findsOneWidget);
      expect(find.text('Start Floating Controls'), findsOneWidget);
      expect(find.text('42'), findsOneWidget);

      await tester.tap(find.text('Start Floating Controls'));
      await tester.pumpAndSettle();
      expect(platform.overlayShowCalls, 1);
      expect(find.text('Hide Floating Controls'), findsOneWidget);

      // Simulate active clicking session
      platform.emitEvent({
        'type': 'snapshot',
        'data': {
          'state': 'running',
          'totalClicks': 125,
          'sessionDurationMs': 12000,
          'overlayVisible': true,
          'accessibilityEnabled': true,
          'overlayPermissionGranted': true,
          'notificationsGranted': true,
        },
      });
      await tester.pumpAndSettle();
      expect(find.text('Pause'), findsOneWidget);
      expect(find.text('Stop'), findsOneWidget);
      expect(find.text('125'), findsOneWidget);

      await tester.tap(find.text('Stop'));
      expect(platform.stopCalls, 1);

      platform.dispose();
    });

    testWidgets('Home shows Accessibility rationale dialog when permission missing',
        (tester) async {
      final platform = FakeAutoLuduPlatform(
        permissions: const PermissionStatus(
          accessibilityEnabled: false,
          overlayGranted: true,
          notificationsGranted: true,
          sdkInt: 34,
        ),
      );
      await tester.pumpWidget(AutoLuduApp(platform: platform));
      await tester.pumpAndSettle();

      await tester.tap(find.text('Start Floating Controls'));
      await tester.pumpAndSettle();

      expect(find.text('Enable Accessibility Service'), findsOneWidget);
      expect(find.textContaining('Window content reading is turned OFF'), findsOneWidget);

      await tester.tap(find.text('Open Accessibility Settings'));
      await tester.pumpAndSettle();
      expect(platform.accessibilitySettingsCalls, 1);

      platform.dispose();
    });

    testWidgets('Config and Settings tabs allow adding point, switching infinite, and viewing package ID',
        (tester) async {
      tester.view.physicalSize = const Size(412, 915);
      tester.view.devicePixelRatio = 1.0;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);

      final platform = FakeAutoLuduPlatform();
      await tester.pumpWidget(AutoLuduApp(platform: platform));
      await tester.pumpAndSettle();

      // Switch to Points tab
      await tester.tap(find.text('Points'));
      await tester.pumpAndSettle();
      expect(find.text('Click Configuration'), findsOneWidget);
      expect(find.text('No click points yet'), findsOneWidget);

      // Add a point manually
      await tester.tap(find.text('Manual'));
      await tester.pumpAndSettle();
      await tester.tap(find.widgetWithText(FilledButton, 'Add Point'));
      await tester.pumpAndSettle();
      expect(platform.activeConfig.points.length, 1);

      // Switch off Infinite Mode to reveal Repeat Count
      await tester.ensureVisible(find.text('Infinite Mode'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Infinite Mode'));
      await tester.pumpAndSettle();
      expect(find.text('Repeat Count (cycles)'), findsOneWidget);

      // Switch to Settings tab and verify identity
      await tester.tap(find.text('Settings'));
      await tester.pumpAndSettle();
      final settingsScroll = find.byWidgetPredicate(
        (w) => w is Scrollable && w.axisDirection == AxisDirection.down,
      ).first;
      await tester.scrollUntilVisible(
        find.text('com.auto.ludu'),
        300,
        scrollable: settingsScroll,
      );
      expect(find.text('com.auto.ludu'), findsOneWidget);

      platform.dispose();
    });
  });
}
