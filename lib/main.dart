import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';
import 'screens/home_screen.dart';
import 'services/native_bridge.dart';
import 'state/autoludu_controller.dart';
import 'theme/app_theme.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  SystemChrome.setSystemUIOverlayStyle(
    const SystemUiOverlayStyle(
      statusBarColor: AppColors.appBar,
      statusBarIconBrightness: Brightness.light,
      systemNavigationBarColor: AppColors.bg,
      systemNavigationBarIconBrightness: Brightness.light,
    ),
  );
  runApp(AutoLuduApp(platform: MethodChannelAutoLuduPlatform()));
}

class AutoLuduApp extends StatefulWidget {
  final AutoLuduPlatform platform;

  const AutoLuduApp({super.key, required this.platform});

  @override
  State<AutoLuduApp> createState() => _AutoLuduAppState();
}

class _AutoLuduAppState extends State<AutoLuduApp> with WidgetsBindingObserver {
  late final AutoLuduController _controller;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _controller = AutoLuduController(widget.platform)..initialize();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _controller.dispose();
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _controller.refreshPermissionsAndStatus();
    }
  }

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'AutoLudu Lite',
      debugShowCheckedModeBanner: false,
      themeMode: ThemeMode.dark,
      darkTheme: AppTheme.dark(),
      theme: AppTheme.dark(),
      home: HomeScreen(controller: _controller),
    );
  }
}
