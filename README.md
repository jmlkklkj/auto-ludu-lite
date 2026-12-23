# AutoLudu Lite

<p align="center">
  <img src="assets/branding/app_icon.png" alt="AutoLudu Lite icon" width="120" />
</p>

<p align="center">
  <a href="https://github.com/jmlkklkj/auto-ludu-lite/releases/latest/download/app-release.apk">
    <img src="https://img.shields.io/badge/Download-APK-00D4FF?style=for-the-badge&logo=android&logoColor=white" alt="Download APK" />
  </a>
  <a href="https://github.com/jmlkklkj/auto-ludu-lite/releases/latest/download/app-release.aab">
    <img src="https://img.shields.io/badge/Download-AAB-8B5CF6?style=for-the-badge&logo=googleplay&logoColor=white" alt="Download AAB" />
  </a>
  <a href="https://github.com/jmlkklkj/auto-ludu-lite/releases/latest">
    <img src="https://img.shields.io/github/v/release/jmlkklkj/auto-ludu-lite?style=for-the-badge&label=Release&color=10B981" alt="Latest Release" />
  </a>
</p>

<p align="center">
  <strong>Direct Downloads:</strong>
  <a href="https://github.com/jmlkklkj/auto-ludu-lite/releases/latest/download/app-release.apk">app-release.apk</a>
  &nbsp;•&nbsp;
  <a href="https://github.com/jmlkklkj/auto-ludu-lite/releases/latest/download/app-release.aab">app-release.aab</a>
  &nbsp;•&nbsp;
  <a href="https://github.com/jmlkklkj/auto-ludu-lite/releases">All Releases</a>
</p>

Lightweight, offline-first Android Auto Clicker built with **Flutter (Dart)** and **Kotlin**.

## App Identity
- **Application Name:** `AutoLudu Lite`
- **Package ID / Application ID / Namespace:** `com.auto.ludu`
- **Flutter Project Name:** `auto_ludu_lite`
- **Min Android SDK:** API 24 (Android 7.0 — required for `AccessibilityService.dispatchGesture`)

## Features
- **Simple Home Screen & Prominent Disclosure Popup:**
  - Single-screen interface with a top `Accessibility Service Notice` card, permission chips (`Accessibility`, `Overlay`), and one primary button (`Enable` / `Stop Floating Bar`)
  - Automatically displays a prominent **Accessibility Service Disclosure** popup (`Core Purpose & Usage`, `User Data & Privacy`, `DECLINE`, `AGREE & ENABLE`) on launch before redirecting to Android Accessibility Settings
- **Simple Vertical Floating Control Bar (`OverlayManager` + `OverlayForegroundService`):**
  - Draggable dark floating capsule with top grab bar, **Play/Pause (`▶`/`⏸`)**, **Add (`+`)**, **Remove (`−`)**, and **Close (`✕`)**
  - Clean numbered blue-ring target circles (`1`, `2`, `3`…) — drag anywhere to position
  - Tap any target circle when paused to open the **Delay Time Dialog** (`Millisecond(s)` / `Second(s)` / `Minute(s)`)
  - Markers automatically switch to `FLAG_NOT_TOUCHABLE` with translucent opacity while clicking so taps pass straight through to the app underneath
- **Real Auto-Click Engine (`ClickEngine` + `AutoLuduAccessibilityService`):**
  - Dispatches real Android tap gestures via `GestureDescription` and `AccessibilityService.dispatchGesture`
  - Privacy-first config: `android:canRetrieveWindowContent="false"` (never reads screen text or app content)
  - Immediate stop cancellation, screen-lock pause (`ACTION_SCREEN_OFF`), safe disconnect handling, and offline `SharedPreferences` persistence

## Project Structure
```
auto_ludu_lite/
├── assets/branding/app_icon.png
├── lib/
│   ├── main.dart
│   ├── models/click_models.dart
│   ├── services/native_bridge.dart
│   ├── state/autoludu_controller.dart
│   ├── theme/app_theme.dart
│   ├── widgets/{brand_logo,permission_sheet,status_cards}.dart
│   └── screens/{shell,home,config,settings}_screen.dart
├── test/widget_test.dart
└── android/app/src/
    ├── main/
    │   ├── AndroidManifest.xml
    │   ├── res/xml/accessibility_service_config.xml
    │   ├── res/drawable/ic_stat_autoludu.xml
    │   ├── res/mipmap-*/ic_launcher*.png
    │   └── kotlin/com/auto/ludu/
    │       ├── MainActivity.kt
    │       ├── bridge/NativeBridge.kt
    │       ├── engine/{ClickEngine,CoordinateMapper}.kt
    │       ├── model/ClickModels.kt
    │       ├── overlay/OverlayManager.kt
    │       ├── service/{AutoLuduAccessibilityService,OverlayForegroundService,AutoLuduRuntime}.kt
    │       ├── storage/NativeConfigStore.kt
    │       └── util/{FeedbackHelper,PermissionHelper,ScreenMetricsHelper}.kt
    └── test/kotlin/com/auto/ludu/ClickEngineTest.kt
```

## Permissions Used
Only minimal permissions required for core functionality:
- `SYSTEM_ALERT_WINDOW`: floating control panel, crosshair picker, and point markers
- `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_SPECIAL_USE`: keep user-initiated controls alive when switching apps
- `POST_NOTIFICATIONS`: persistent notification with Pause/Stop controls on Android 13+ (optional)
- `VIBRATE`: optional haptic feedback (normal install-time permission)

No `INTERNET`, storage, location, camera, or `QUERY_ALL_PACKAGES` permissions are requested.

### Android 13+ Sideloaded APK Note
When installing a sideloaded APK on Android 13 or later, Android may restrict enabling Accessibility Services by default. Open **Settings → Apps → AutoLudu Lite → ⋮ (top right) → Allow restricted settings** once, then enable **AutoLudu Lite Auto Clicker** under Accessibility Settings.

## Commands
```bash
flutter analyze
flutter test
cd android && ./gradlew testDebugUnitTest
flutter build apk --release
flutter build appbundle --release
```

## Signing Note
Release builds read signing credentials from `android/key.properties` (excluded from Git via `.gitignore`). For Google Play Store publication, replace the locally generated keystore (`android/app/autoludu-release.jks`) with your private production upload keystore and back it up securely.

## Build Verification Scope
Automated verification covers `flutter analyze`, Flutter unit/widget tests, Kotlin JVM unit tests (`ClickEngineTest`), R8/ProGuard release compilation, and APK/AAB manifest & signature verification. Live cross-app gesture dispatch, `WindowManager` overlay dragging, and multi-app switching must be validated on a physical Android device or KVM-enabled emulator (no Android device or `/dev/kvm` is attached in this build VM).
