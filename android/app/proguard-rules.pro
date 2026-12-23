# Keep AutoLudu Lite classes and native bridge entry points
-keep class com.auto.ludu.** { *; }

# Keep Android AccessibilityService and Foreground Service components
-keep public class * extends android.accessibilityservice.AccessibilityService
-keep public class * extends android.app.Service
-keep public class * extends io.flutter.embedding.android.FlutterActivity

# Preserve org.json and Kotlin metadata cleanly
-dontwarn org.json.**
