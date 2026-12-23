import 'package:material_ui/material_ui.dart';

class AppColors {
  AppColors._();

  static const Color bg = Color(0xFF0A0F18);
  static const Color appBar = Color(0xFF0A2E5C);
  static const Color surface = Color(0xFF141D29);
  static const Color dialogBg = Color(0xFF1F2730);
  static const Color innerBox = Color(0xFF102033);
  static const Color border = Color(0xFF203A59);

  static const Color blue = Color(0xFF009DFF);
  static const Color green = Color(0xFF00E676);
  static const Color amber = Color(0xFFFFA000);
  static const Color red = Color(0xFFEF5350);

  static const Color textPrimary = Color(0xFFF1F5F9);
  static const Color textSecondary = Color(0xFF9FB0C4);
}

class AppTheme {
  AppTheme._();

  static ThemeData dark() {
    const scheme = ColorScheme.dark(
      primary: AppColors.blue,
      onPrimary: Colors.white,
      secondary: AppColors.green,
      onSecondary: Color(0xFF04140B),
      surface: AppColors.surface,
      onSurface: AppColors.textPrimary,
      error: AppColors.red,
      onError: Colors.white,
    );

    return ThemeData(
      useMaterial3: true,
      brightness: Brightness.dark,
      colorScheme: scheme,
      scaffoldBackgroundColor: AppColors.bg,
      appBarTheme: const AppBarTheme(
        backgroundColor: AppColors.appBar,
        foregroundColor: Colors.white,
        elevation: 0,
        centerTitle: false,
      ),
      snackBarTheme: SnackBarThemeData(
        backgroundColor: AppColors.dialogBg,
        contentTextStyle: const TextStyle(color: AppColors.textPrimary),
        behavior: SnackBarBehavior.floating,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(10),
          side: const BorderSide(color: AppColors.border),
        ),
      ),
    );
  }
}
