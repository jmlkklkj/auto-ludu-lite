import 'package:material_ui/material_ui.dart';
import '../state/autoludu_controller.dart';
import '../theme/app_theme.dart';
import '../widgets/accessibility_disclosure_dialog.dart';

class HomeScreen extends StatefulWidget {
  final AutoLuduController controller;

  const HomeScreen({super.key, required this.controller});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  bool _autoPromptedDisclosure = false;
  bool _disclosureOpen = false;
  String? _shownNotice;

  @override
  void initState() {
    super.initState();
    widget.controller.addListener(_onStateChanged);
    _maybeAutoShowDisclosure();
  }

  @override
  void dispose() {
    widget.controller.removeListener(_onStateChanged);
    super.dispose();
  }

  void _onStateChanged() {
    _maybeAutoShowDisclosure();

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
              content: Text(
                notice,
                style: TextStyle(color: isError ? AppColors.red : AppColors.textPrimary),
              ),
              duration: const Duration(seconds: 3),
            ),
          );
        widget.controller.clearNotice();
        _shownNotice = null;
      });
    }
  }

  void _maybeAutoShowDisclosure() {
    if (_autoPromptedDisclosure || _disclosureOpen || widget.controller.loading) return;
    if (!widget.controller.permissions.accessibilityEnabled) {
      _autoPromptedDisclosure = true;
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (!mounted || _disclosureOpen || widget.controller.permissions.accessibilityEnabled) {
          return;
        }
        _openDisclosureAndRedirect();
      });
    }
  }

  Future<void> _openDisclosureAndRedirect() async {
    if (_disclosureOpen) return;
    _disclosureOpen = true;
    final agreed = await showAccessibilityDisclosureDialog(
      context,
      sdkInt: widget.controller.permissions.sdkInt,
    );
    _disclosureOpen = false;
    if (agreed && mounted) {
      await widget.controller.openAccessibilitySettings();
    }
  }

  Future<void> _onPrimaryTap() async {
    final perms = widget.controller.permissions;
    if (!perms.accessibilityEnabled) {
      await _openDisclosureAndRedirect();
      return;
    }
    if (!perms.overlayGranted) {
      await widget.controller.requestOverlayPermission();
      return;
    }
    await widget.controller.toggleOverlay();
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: widget.controller,
      builder: (context, _) {
        final c = widget.controller;
        if (c.loading) {
          return const Scaffold(
            body: Center(child: CircularProgressIndicator(color: AppColors.blue)),
          );
        }

        final perms = c.permissions;
        final overlayVisible = c.snapshot.overlayVisible;
        final allReady = perms.accessibilityEnabled && perms.overlayGranted;

        final buttonLabel = !perms.accessibilityEnabled
            ? 'Enable Accessibility'
            : !perms.overlayGranted
                ? 'Allow Floating Overlay'
                : overlayVisible
                    ? 'Stop Floating Bar'
                    : 'Enable';

        final buttonColor = overlayVisible
            ? AppColors.red
            : allReady
                ? AppColors.green
                : AppColors.blue;

        return Scaffold(
          appBar: AppBar(
            title: const Text(
              'AutoLudu Lite',
              style: TextStyle(fontSize: 20, fontWeight: FontWeight.w600),
            ),
            actions: [
              PopupMenuButton<String>(
                color: AppColors.dialogBg,
                onSelected: (value) {
                  switch (value) {
                    case 'disclosure':
                      _openDisclosureAndRedirect();
                    case 'help':
                      showHowToEnableDialog(context, sdkInt: perms.sdkInt);
                    case 'app_info':
                      c.openAppSettings();
                  }
                },
                itemBuilder: (_) => const [
                  PopupMenuItem(value: 'disclosure', child: Text('Accessibility Disclosure')),
                  PopupMenuItem(value: 'help', child: Text('How to enable')),
                  PopupMenuItem(value: 'app_info', child: Text('App Info')),
                ],
              ),
            ],
          ),
          body: SafeArea(
            child: ListView(
              padding: const EdgeInsets.all(16),
              children: [
                // Top Accessibility Service Notice banner (matches screenshot 1)
                Container(
                  padding: const EdgeInsets.all(14),
                  decoration: BoxDecoration(
                    color: AppColors.innerBox,
                    borderRadius: BorderRadius.circular(14),
                    border: Border.all(color: AppColors.border),
                  ),
                  child: const Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          Icon(Icons.info_outline_rounded, color: AppColors.blue, size: 18),
                          SizedBox(width: 8),
                          Expanded(
                            child: Text(
                              'Accessibility Service Notice',
                              style: TextStyle(
                                fontSize: 14,
                                fontWeight: FontWeight.w700,
                                color: AppColors.textPrimary,
                              ),
                            ),
                          ),
                        ],
                      ),
                      SizedBox(height: 6),
                      Text(
                        'AutoLudu Lite requires Android\'s AccessibilityService API solely to perform automated clicks on your screen. No personal or sensitive user data is ever collected, stored, or shared.',
                        style: TextStyle(
                          fontSize: 12.5,
                          height: 1.45,
                          color: AppColors.textSecondary,
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 28),

                // Minimal Main Control Card
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 28),
                  decoration: BoxDecoration(
                    color: AppColors.surface,
                    borderRadius: BorderRadius.circular(18),
                    border: Border.all(color: AppColors.border),
                  ),
                  child: Column(
                    children: [
                      ClipRRect(
                        borderRadius: BorderRadius.circular(18),
                        child: Image.asset(
                          'assets/branding/app_icon.png',
                          width: 72,
                          height: 72,
                          fit: BoxFit.cover,
                          errorBuilder: (_, _, _) => Container(
                            width: 72,
                            height: 72,
                            color: AppColors.innerBox,
                            child: const Icon(Icons.touch_app_rounded, color: AppColors.blue, size: 36),
                          ),
                        ),
                      ),
                      const SizedBox(height: 14),
                      const Text(
                        'AutoLudu Lite',
                        style: TextStyle(
                          fontSize: 20,
                          fontWeight: FontWeight.w700,
                          color: Colors.white,
                        ),
                      ),
                      const SizedBox(height: 14),

                      // Simple status row
                      Wrap(
                        spacing: 8,
                        runSpacing: 8,
                        alignment: WrapAlignment.center,
                        children: [
                          _statusChip('Accessibility', perms.accessibilityEnabled),
                          _statusChip('Overlay', perms.overlayGranted),
                        ],
                      ),
                      const SizedBox(height: 24),

                      // Single main action button
                      SizedBox(
                        width: double.infinity,
                        child: FilledButton(
                          style: FilledButton.styleFrom(
                            backgroundColor: buttonColor,
                            foregroundColor: overlayVisible ? Colors.white : const Color(0xFF04140B),
                            padding: const EdgeInsets.symmetric(vertical: 15),
                            shape: RoundedRectangleBorder(
                              borderRadius: BorderRadius.circular(12),
                            ),
                          ),
                          onPressed: _onPrimaryTap,
                          child: Text(
                            buttonLabel,
                            style: const TextStyle(
                              fontSize: 16,
                              fontWeight: FontWeight.w800,
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(height: 14),
                      const Text(
                        'Tap + to add target circles, drag them anywhere, and tap a number to set delay time.',
                        textAlign: TextAlign.center,
                        style: TextStyle(
                          fontSize: 12,
                          height: 1.4,
                          color: AppColors.textSecondary,
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        );
      },
    );
  }

  Widget _statusChip(String label, bool enabled) {
    final color = enabled ? AppColors.green : AppColors.amber;
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 5),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.14),
        borderRadius: BorderRadius.circular(999),
        border: Border.all(color: color.withValues(alpha: 0.5)),
      ),
      child: Text(
        '$label: ${enabled ? "ON" : "OFF"}',
        style: TextStyle(
          fontSize: 12,
          fontWeight: FontWeight.w700,
          color: color,
        ),
      ),
    );
  }
}
