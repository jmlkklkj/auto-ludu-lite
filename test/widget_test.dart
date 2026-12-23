import 'dart:async';
import 'package:auto_ludu_lite/main.dart';
import 'package:auto_ludu_lite/models/click_models.dart';
import 'package:auto_ludu_lite/services/native_bridge.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

class FakeAutoLuduPlatform implements AutoLuduPlatform {
  final StreamController<Map<dynamic, dynamic>> _events =
      StreamController<Map<dynamic, dynamic>>.broadcast();

  EngineSnapshot snapshot;
  PermissionStatus permissions;
  int overlayShowCalls = 0;
  int overlayHideCalls = 0;
  int accessibilitySettingsCalls = 0;
  int overlayPermCalls = 0;

  FakeAutoLuduPlatform({
    this.snapshot = const EngineSnapshot(),
    this.permissions = const PermissionStatus(
      accessibilityEnabled: true,
      overlayGranted: true,
      notificationsGranted: true,
      sdkInt: 35,
    ),
  });

  void emitEvent(Map<dynamic, dynamic> event) => _events.add(event);
  void dispose() => _events.close();

  @override
  Stream<Map<dynamic, dynamic>> get events => _events.stream;

  @override
  Future<LoadedNativeState> loadState() async => LoadedNativeState(
        activeConfig: const ClickConfig(),
        savedConfigs: const [ClickConfig()],
        settings: const AppSettings(),
        snapshot: snapshot,
        permissions: permissions,
      );

  @override
  Future<PermissionStatus> getPermissions() async => permissions;

  @override
  Future<EngineSnapshot> getStatus() async => snapshot;

  @override
  Future<AppInfo> getAppInfo() async => const AppInfo();

  @override
  Future<void> requestOverlayPermission() async => overlayPermCalls++;

  @override
  Future<void> openAccessibilitySettings() async => accessibilitySettingsCalls++;

  @override
  Future<void> requestNotificationPermission() async {}

  @override
  Future<void> openAppSettings() async {}

  @override
  Future<bool> showOverlay() async {
    overlayShowCalls++;
    snapshot = EngineSnapshot(
      overlayVisible: true,
      accessibilityEnabled: permissions.accessibilityEnabled,
      overlayPermissionGranted: permissions.overlayGranted,
      notificationsGranted: permissions.notificationsGranted,
    );
    emitEvent({
      'type': 'snapshot',
      'data': {
        'state': 'idle',
        'overlayVisible': true,
        'accessibilityEnabled': permissions.accessibilityEnabled,
        'overlayPermissionGranted': permissions.overlayGranted,
        'notificationsGranted': permissions.notificationsGranted,
      },
    });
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
    emitEvent({
      'type': 'snapshot',
      'data': {
        'state': 'idle',
        'overlayVisible': false,
        'accessibilityEnabled': permissions.accessibilityEnabled,
        'overlayPermissionGranted': permissions.overlayGranted,
        'notificationsGranted': permissions.notificationsGranted,
      },
    });
  }

  @override
  Future<bool> enterAddPointMode({bool minimizeApp = true}) async => true;

  @override
  Future<bool> startClicking({ClickConfig? config, bool showOverlay = true}) async => true;

  @override
  Future<bool> pauseClicking() async => true;

  @override
  Future<bool> resumeClicking() async => true;

  @override
  Future<void> stopClicking() async {}

  @override
  Future<void> saveActiveConfig(ClickConfig config) async {}

  @override
  Future<void> saveConfigs(List<ClickConfig> configs) async {}

  @override
  Future<void> saveSettings(AppSettings settings) async {}

  @override
  Future<AppSettings> resetSettings() async => const AppSettings();
}

void main() {
  test('ClickPoint supports up to 60 minute delay and defaults to 1000ms', () {
    const pt = ClickPoint(
      id: 'p1',
      label: 'Point 1',
      x: 100,
      y: 200,
      normalizedX: 0.1,
      normalizedY: 0.1,
    );
    expect(pt.delayAfterMs, 1000);
    expect(ClickConfig.maxIntervalMs, 3600000);
    final roundTrip = ClickPoint.fromMap(pt.copyWith(delayAfterMs: 60000).toJson());
    expect(roundTrip.delayAfterMs, 60000);
  });

  testWidgets('Auto-shows Accessibility Disclosure popup before redirecting', (tester) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    final platform = FakeAutoLuduPlatform(
      permissions: const PermissionStatus(
        accessibilityEnabled: false,
        overlayGranted: false,
        sdkInt: 34,
      ),
    );
    await tester.pumpWidget(AutoLuduApp(platform: platform));
    await tester.pumpAndSettle();

    // Disclosure popup appears automatically on home screen
    expect(find.text('Accessibility Service Disclosure'), findsOneWidget);
    expect(find.text('Core Purpose & Usage:'), findsOneWidget);
    expect(find.text('User Data & Privacy:'), findsOneWidget);
    expect(find.text('DECLINE'), findsOneWidget);
    expect(find.text('AGREE & ENABLE'), findsOneWidget);

    // Declining does NOT redirect
    await tester.tap(find.text('DECLINE'));
    await tester.pumpAndSettle();
    expect(platform.accessibilitySettingsCalls, 0);

    // Tapping Enable Accessibility re-opens disclosure, and AGREE & ENABLE redirects
    await tester.tap(find.text('Enable Accessibility'));
    await tester.pumpAndSettle();
    expect(find.text('Accessibility Service Disclosure'), findsOneWidget);
    await tester.tap(find.text('AGREE & ENABLE'));
    await tester.pumpAndSettle();
    expect(platform.accessibilitySettingsCalls, 1);

    platform.dispose();
  });

  testWidgets('Simple home screen starts and stops floating bar cleanly', (tester) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    final platform = FakeAutoLuduPlatform(
      permissions: const PermissionStatus(
        accessibilityEnabled: true,
        overlayGranted: true,
        sdkInt: 35,
      ),
    );
    await tester.pumpWidget(AutoLuduApp(platform: platform));
    await tester.pumpAndSettle();

    expect(find.text('AutoLudu Lite'), findsWidgets);
    expect(find.text('Accessibility Service Notice'), findsOneWidget);
    expect(find.text('Accessibility: ON'), findsOneWidget);
    expect(find.text('Overlay: ON'), findsOneWidget);
    expect(find.text('Enable'), findsOneWidget);

    await tester.tap(find.text('Enable'));
    await tester.pumpAndSettle();
    expect(platform.overlayShowCalls, 1);
    expect(find.text('Stop Floating Bar'), findsOneWidget);

    await tester.tap(find.text('Stop Floating Bar'));
    await tester.pumpAndSettle();
    expect(platform.overlayHideCalls, 1);
    expect(find.text('Enable'), findsOneWidget);

    platform.dispose();
  });
}
