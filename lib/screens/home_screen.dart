import 'package:material_ui/material_ui.dart';
import '../models/click_models.dart';
import '../state/autoludu_controller.dart';
import '../theme/app_theme.dart';
import '../widgets/brand_logo.dart';
import '../widgets/permission_sheet.dart';
import '../widgets/status_cards.dart';

class HomeScreen extends StatelessWidget {
  final AutoLuduController controller;

  const HomeScreen({super.key, required this.controller});

  @override
  Widget build(BuildContext context) {
    final snap = controller.snapshot;
    final perms = controller.permissions;
    final config = controller.activeConfig;
    final isRunning = snap.state == EngineState.running;
    final isCountdown = snap.state == EngineState.countdown;
    final isPaused = snap.state == EngineState.paused;
    final isBusy = snap.state.isBusy;

    final (statusText, statusColor) = switch (snap.state) {
      EngineState.running => ('Clicking', AppColors.emerald),
      EngineState.countdown => ('Starting', AppColors.cyan),
      EngineState.paused => ('Paused', AppColors.amber),
      _ when snap.overlayVisible => ('Overlay Active', AppColors.cyan),
      _ when !perms.allRequiredGranted => ('Setup Needed', AppColors.amber),
      _ => ('Ready', AppColors.emerald),
    };

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 12, 16, 28),
      children: [
        // Branding Header
        Row(
          children: [
            const Expanded(child: BrandLogo(size: 44)),
            StatusPill(
              label: statusText,
              color: statusColor,
              pulsing: isRunning || isCountdown,
            ),
          ],
        ),
        const SizedBox(height: 18),

        // Hero Control Card
        Container(
          padding: const EdgeInsets.all(20),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(22),
            gradient: LinearGradient(
              colors: [
                AppColors.cardElevated,
                isRunning
                    ? AppColors.emerald.withValues(alpha: 0.14)
                    : AppColors.purple.withValues(alpha: 0.14),
              ],
              begin: Alignment.topLeft,
              end: Alignment.bottomRight,
            ),
            border: Border.all(
              color: isRunning
                  ? AppColors.emerald.withValues(alpha: 0.55)
                  : AppColors.borderGlow,
            ),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Text(
                    isCountdown
                        ? 'Starting in ${((snap.countdownRemainingMs + 999) ~/ 1000).clamp(1, 60)}s'
                        : isRunning
                            ? 'Session Active'
                            : isPaused
                                ? 'Session Paused'
                                : 'Auto-Click Engine',
                    style: const TextStyle(
                      fontSize: 13,
                      fontWeight: FontWeight.w600,
                      color: AppColors.textSecondary,
                    ),
                  ),
                  Text(
                    formatDuration(snap.sessionDurationMs),
                    style: const TextStyle(
                      fontSize: 13,
                      fontWeight: FontWeight.w700,
                      fontFamily: 'monospace',
                      color: AppColors.cyan,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 10),
              Text(
                snap.overlayVisible
                    ? 'Floating controls are active above your apps.'
                    : perms.allRequiredGranted
                        ? 'Launch floating controls to tap anywhere on screen.'
                        : 'Grant permissions below to enable real auto clicking.',
                style: const TextStyle(
                  fontSize: 18,
                  fontWeight: FontWeight.w700,
                  height: 1.25,
                  color: AppColors.textPrimary,
                ),
              ),
              const SizedBox(height: 18),

              // Primary Action Buttons
              if (isBusy || isPaused) ...[
                Row(
                  children: [
                    Expanded(
                      child: FilledButton.icon(
                        style: FilledButton.styleFrom(
                          backgroundColor: isPaused ? AppColors.cyan : AppColors.amber,
                          foregroundColor: const Color(0xFF041018),
                          padding: const EdgeInsets.symmetric(vertical: 15),
                          shape: RoundedRectangleBorder(
                            borderRadius: BorderRadius.circular(14),
                          ),
                        ),
                        onPressed: controller.pauseOrResume,
                        icon: Icon(isPaused ? Icons.play_arrow_rounded : Icons.pause_rounded),
                        label: Text(
                          isPaused ? 'Resume' : 'Pause',
                          style: const TextStyle(fontWeight: FontWeight.w800),
                        ),
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: FilledButton.icon(
                        style: FilledButton.styleFrom(
                          backgroundColor: AppColors.coral,
                          foregroundColor: Colors.white,
                          padding: const EdgeInsets.symmetric(vertical: 15),
                          shape: RoundedRectangleBorder(
                            borderRadius: BorderRadius.circular(14),
                          ),
                        ),
                        onPressed: controller.stopClicking,
                        icon: const Icon(Icons.stop_rounded),
                        label: const Text(
                          'Stop',
                          style: TextStyle(fontWeight: FontWeight.w800),
                        ),
                      ),
                    ),
                  ],
                ),
              ] else ...[
                SizedBox(
                  width: double.infinity,
                  child: DecoratedBox(
                    decoration: BoxDecoration(
                      gradient: AppColors.brandGradient,
                      borderRadius: BorderRadius.circular(14),
                      boxShadow: [
                        BoxShadow(
                          color: AppColors.cyan.withValues(alpha: 0.25),
                          blurRadius: 18,
                          offset: const Offset(0, 6),
                        ),
                      ],
                    ),
                    child: ElevatedButton.icon(
                      style: ElevatedButton.styleFrom(
                        backgroundColor: Colors.transparent,
                        shadowColor: Colors.transparent,
                        foregroundColor: const Color(0xFF041018),
                        padding: const EdgeInsets.symmetric(vertical: 16),
                        shape: RoundedRectangleBorder(
                          borderRadius: BorderRadius.circular(14),
                        ),
                      ),
                      onPressed: () => _handleMainStart(context),
                      icon: Icon(
                        snap.overlayVisible
                            ? Icons.layers_clear_rounded
                            : Icons.play_arrow_rounded,
                        size: 24,
                      ),
                      label: Text(
                        snap.overlayVisible
                            ? 'Hide Floating Controls'
                            : 'Start Floating Controls',
                        style: const TextStyle(
                          fontSize: 15,
                          fontWeight: FontWeight.w800,
                          letterSpacing: 0.2,
                        ),
                      ),
                    ),
                  ),
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: 16),

        // 3-Up Live Metrics Row
        Row(
          children: [
            Expanded(
              child: MetricCard(
                label: 'Interval',
                value: '${config.intervalMs} ms',
                icon: Icons.speed_rounded,
                accent: AppColors.cyan,
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: MetricCard(
                label: 'Active Points',
                value: '${config.enabledPointCount}/${config.points.length}',
                icon: Icons.gps_fixed_rounded,
                accent: AppColors.purple,
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: MetricCard(
                label: 'Total Clicks',
                value: formatCompactNumber(snap.totalClicks),
                icon: Icons.touch_app_rounded,
                accent: AppColors.emerald,
              ),
            ),
          ],
        ),
        const SizedBox(height: 16),

        // Quick Config Access
        Card(
          child: InkWell(
            borderRadius: BorderRadius.circular(18),
            onTap: () => controller.setTabIndex(1),
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Row(
                children: [
                  Container(
                    padding: const EdgeInsets.all(11),
                    decoration: BoxDecoration(
                      color: AppColors.purple.withValues(alpha: 0.16),
                      borderRadius: BorderRadius.circular(12),
                    ),
                    child: const Icon(Icons.tune_rounded, color: AppColors.purple, size: 22),
                  ),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          config.name,
                          style: const TextStyle(
                            fontSize: 15,
                            fontWeight: FontWeight.w700,
                            color: AppColors.textPrimary,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          config.infinite
                              ? 'Infinite loop • ${config.intervalMs} ms interval'
                              : '${config.repeatCount} repeats • ${config.intervalMs} ms interval',
                          style: const TextStyle(
                            fontSize: 12,
                            color: AppColors.textSecondary,
                          ),
                        ),
                      ],
                    ),
                  ),
                  const Icon(Icons.chevron_right_rounded, color: AppColors.textSecondary),
                ],
              ),
            ),
          ),
        ),
        const SizedBox(height: 16),

        // Permission Status Card
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text(
                  'PERMISSIONS',
                  style: TextStyle(
                    fontSize: 11,
                    fontWeight: FontWeight.w800,
                    letterSpacing: 1.1,
                    color: AppColors.textMuted,
                  ),
                ),
                const SizedBox(height: 8),
                PermissionTile(
                  title: 'Accessibility Service',
                  subtitle: 'Dispatches real taps (no screen reading)',
                  granted: perms.accessibilityEnabled,
                  onAction: () => _requestPermission(context, PermissionKind.accessibility),
                ),
                const Divider(height: 10),
                PermissionTile(
                  title: 'Display Over Other Apps',
                  subtitle: 'Shows floating control bar & point markers',
                  granted: perms.overlayGranted,
                  onAction: () => _requestPermission(context, PermissionKind.overlay),
                ),
                if (perms.sdkInt >= 33) ...[
                  const Divider(height: 10),
                  PermissionTile(
                    title: 'Session Notifications',
                    subtitle: 'Quick Pause & Stop actions (optional)',
                    granted: perms.notificationsGranted,
                    optional: true,
                    onAction: () => _requestPermission(context, PermissionKind.notifications),
                  ),
                ],
              ],
            ),
          ),
        ),
        const SizedBox(height: 16),

        // Floating Control Instructions
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text(
                  'FLOATING CONTROL GUIDE',
                  style: TextStyle(
                    fontSize: 11,
                    fontWeight: FontWeight.w800,
                    letterSpacing: 1.1,
                    color: AppColors.textMuted,
                  ),
                ),
                const SizedBox(height: 12),
                _guideRow(Icons.play_arrow_rounded, AppColors.emerald, 'Start / Resume',
                    'Begins tapping all enabled points in sequence.'),
                _guideRow(Icons.pause_rounded, AppColors.amber, 'Pause',
                    'Freezes clicking while preserving progress & points.'),
                _guideRow(Icons.stop_rounded, AppColors.coral, 'Stop',
                    'Cancels queued and in-flight taps immediately.'),
                _guideRow(Icons.add_circle_outline_rounded, AppColors.cyan, 'Add Point (+)',
                    'Opens the movable crosshair picker over any app.'),
                _guideRow(Icons.unfold_less_rounded, AppColors.purple, 'Minimize / Expand',
                    'Collapses controls into a compact edge pill.'),
              ],
            ),
          ),
        ),
      ],
    );
  }

  Widget _guideRow(IconData icon, Color color, String title, String desc) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(icon, color: color, size: 18),
          const SizedBox(width: 10),
          Expanded(
            child: RichText(
              text: TextSpan(
                style: const TextStyle(fontSize: 12.5, height: 1.35),
                children: [
                  TextSpan(
                    text: '$title  ',
                    style: const TextStyle(
                      fontWeight: FontWeight.w700,
                      color: AppColors.textPrimary,
                    ),
                  ),
                  TextSpan(
                    text: desc,
                    style: const TextStyle(color: AppColors.textSecondary),
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }

  Future<void> _handleMainStart(BuildContext context) async {
    if (controller.snapshot.overlayVisible) {
      await controller.toggleOverlay();
      return;
    }
    if (!controller.permissions.overlayGranted) {
      final ok = await _requestPermission(context, PermissionKind.overlay);
      if (!ok) return;
      return;
    }
    if (!controller.permissions.accessibilityEnabled && context.mounted) {
      await _requestPermission(context, PermissionKind.accessibility);
      return;
    }
    await controller.toggleOverlay();
  }

  Future<bool> _requestPermission(BuildContext context, PermissionKind kind) async {
    final proceed = await showPermissionRationaleDialog(
      context,
      kind: kind,
      sdkInt: controller.permissions.sdkInt,
    );
    if (!proceed) return false;
    switch (kind) {
      case PermissionKind.accessibility:
        await controller.openAccessibilitySettings();
      case PermissionKind.overlay:
        await controller.requestOverlayPermission();
      case PermissionKind.notifications:
        await controller.requestNotificationPermission();
    }
    return true;
  }
}
