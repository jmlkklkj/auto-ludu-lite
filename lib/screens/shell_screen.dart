import 'package:material_ui/material_ui.dart';
import '../state/autoludu_controller.dart';
import '../theme/app_theme.dart';
import 'config_screen.dart';
import 'home_screen.dart';
import 'settings_screen.dart';

class ShellScreen extends StatefulWidget {
  final AutoLuduController controller;

  const ShellScreen({super.key, required this.controller});

  @override
  State<ShellScreen> createState() => _ShellScreenState();
}

class _ShellScreenState extends State<ShellScreen> {
  String? _shownNotice;

  @override
  void initState() {
    super.initState();
    widget.controller.addListener(_onControllerChanged);
  }

  @override
  void dispose() {
    widget.controller.removeListener(_onControllerChanged);
    super.dispose();
  }

  void _onControllerChanged() {
    final notice = widget.controller.lastNotice;
    if (notice != null && notice != _shownNotice && mounted) {
      _shownNotice = notice;
      final isError = widget.controller.lastNoticeIsError;
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (!mounted) return;
        ScaffoldMessenger.of(context)
          ..hideCurrentSnackBar()
          ..showSnackBar(
            SnackBar(
              content: Row(
                children: [
                  Icon(
                    isError ? Icons.error_outline_rounded : Icons.check_circle_outline_rounded,
                    color: isError ? AppColors.coral : AppColors.emerald,
                    size: 18,
                  ),
                  const SizedBox(width: 10),
                  Expanded(child: Text(notice)),
                ],
              ),
              duration: Duration(seconds: isError ? 4 : 2),
            ),
          );
        widget.controller.clearNotice();
        _shownNotice = null;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: widget.controller,
      builder: (context, _) {
        if (widget.controller.loading) {
          return const Scaffold(
            body: Center(
              child: CircularProgressIndicator(color: AppColors.cyan),
            ),
          );
        }

        final idx = widget.controller.selectedTabIndex;
        return Scaffold(
          body: SafeArea(
            child: IndexedStack(
              index: idx,
              children: [
                HomeScreen(controller: widget.controller),
                ConfigScreen(controller: widget.controller),
                SettingsScreen(controller: widget.controller),
              ],
            ),
          ),
          bottomNavigationBar: Container(
            decoration: const BoxDecoration(
              color: AppColors.surface,
              border: Border(top: BorderSide(color: AppColors.border, width: 1)),
            ),
            child: NavigationBar(
              backgroundColor: Colors.transparent,
              elevation: 0,
              indicatorColor: AppColors.cyan.withValues(alpha: 0.16),
              selectedIndex: idx,
              onDestinationSelected: widget.controller.setTabIndex,
              destinations: const [
                NavigationDestination(
                  icon: Icon(Icons.home_outlined),
                  selectedIcon: Icon(Icons.home_rounded, color: AppColors.cyan),
                  label: 'Home',
                ),
                NavigationDestination(
                  icon: Icon(Icons.gps_fixed_outlined),
                  selectedIcon: Icon(Icons.gps_fixed_rounded, color: AppColors.cyan),
                  label: 'Points',
                ),
                NavigationDestination(
                  icon: Icon(Icons.settings_outlined),
                  selectedIcon: Icon(Icons.settings_rounded, color: AppColors.cyan),
                  label: 'Settings',
                ),
              ],
            ),
          ),
        );
      },
    );
  }
}
