import 'package:material_ui/material_ui.dart';
import '../state/autoludu_controller.dart';
import '../theme/app_theme.dart';
import '../widgets/brand_logo.dart';

class SettingsScreen extends StatelessWidget {
  final AutoLuduController controller;

  const SettingsScreen({super.key, required this.controller});

  @override
  Widget build(BuildContext context) {
    final s = controller.settings;
    final info = controller.appInfo;

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 12, 16, 28),
      children: [
        const Text(
          'Settings',
          style: TextStyle(
            fontSize: 22,
            fontWeight: FontWeight.w800,
            color: AppColors.textPrimary,
          ),
        ),
        const Text(
          'Customize floating overlay, feedback, and defaults',
          style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
        ),
        const SizedBox(height: 16),

        // Floating Panel Appearance
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text(
                  'FLOATING PANEL',
                  style: TextStyle(
                    fontSize: 11,
                    fontWeight: FontWeight.w800,
                    letterSpacing: 1.1,
                    color: AppColors.textMuted,
                  ),
                ),
                const SizedBox(height: 12),

                // Live Preview Badge
                Center(
                  child: Opacity(
                    opacity: s.overlayOpacity,
                    child: Transform.scale(
                      scale: s.overlayScale,
                      child: Container(
                        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
                        decoration: BoxDecoration(
                          color: const Color(0xE80D121E),
                          borderRadius: BorderRadius.circular(14),
                          border: Border.all(color: AppColors.cyan.withValues(alpha: 0.6)),
                        ),
                        child: const Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Icon(Icons.play_arrow_rounded, color: AppColors.emerald, size: 18),
                            SizedBox(width: 8),
                            Icon(Icons.pause_rounded, color: Colors.white, size: 18),
                            SizedBox(width: 8),
                            Icon(Icons.stop_rounded, color: AppColors.coral, size: 18),
                            SizedBox(width: 8),
                            Icon(Icons.add_rounded, color: AppColors.cyan, size: 18),
                          ],
                        ),
                      ),
                    ),
                  ),
                ),
                const SizedBox(height: 14),

                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    const Text('Panel Opacity', style: TextStyle(fontWeight: FontWeight.w600)),
                    Text(
                      '${(s.overlayOpacity * 100).round()}%',
                      style: const TextStyle(
                        fontFamily: 'monospace',
                        fontWeight: FontWeight.w700,
                        color: AppColors.cyan,
                      ),
                    ),
                  ],
                ),
                Slider(
                  min: 0.40,
                  max: 1.0,
                  divisions: 12,
                  value: s.overlayOpacity,
                  onChanged: (v) => controller.updateSettings(s.copyWith(overlayOpacity: v)),
                ),
                const SizedBox(height: 4),
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    const Text('Panel Size', style: TextStyle(fontWeight: FontWeight.w600)),
                    Text(
                      '${s.overlayScale.toStringAsFixed(2)}×',
                      style: const TextStyle(
                        fontFamily: 'monospace',
                        fontWeight: FontWeight.w700,
                        color: AppColors.purple,
                      ),
                    ),
                  ],
                ),
                Slider(
                  min: 0.75,
                  max: 1.35,
                  divisions: 12,
                  value: s.overlayScale,
                  onChanged: (v) => controller.updateSettings(s.copyWith(overlayScale: v)),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 14),

        // Defaults & Feedback
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text(
                  'BEHAVIOR & FEEDBACK',
                  style: TextStyle(
                    fontSize: 11,
                    fontWeight: FontWeight.w800,
                    letterSpacing: 1.1,
                    color: AppColors.textMuted,
                  ),
                ),
                const SizedBox(height: 12),
                Row(
                  children: [
                    const Expanded(
                      child: Text(
                        'Default Click Interval',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(fontWeight: FontWeight.w600),
                      ),
                    ),
                    const SizedBox(width: 8),
                    Text(
                      '${s.defaultIntervalMs} ms',
                      style: const TextStyle(
                        fontFamily: 'monospace',
                        fontWeight: FontWeight.w700,
                        color: AppColors.cyan,
                      ),
                    ),
                  ],
                ),
                Slider(
                  min: 20,
                  max: 2000,
                  divisions: 99,
                  value: s.defaultIntervalMs.clamp(20, 2000).toDouble(),
                  onChanged: (v) =>
                      controller.updateSettings(s.copyWith(defaultIntervalMs: v.round())),
                ),
                Row(
                  children: [
                    const Expanded(
                      child: Text(
                        'Start Countdown',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(fontWeight: FontWeight.w600),
                      ),
                    ),
                    const SizedBox(width: 8),
                    Text(
                      '${s.startCountdownSec} s',
                      style: const TextStyle(
                        fontFamily: 'monospace',
                        fontWeight: FontWeight.w700,
                        color: AppColors.purple,
                      ),
                    ),
                  ],
                ),
                Slider(
                  min: 0,
                  max: 15,
                  divisions: 15,
                  value: s.startCountdownSec.toDouble(),
                  onChanged: (v) =>
                      controller.updateSettings(s.copyWith(startCountdownSec: v.round())),
                ),
                const Divider(height: 14),
                SwitchListTile(
                  contentPadding: EdgeInsets.zero,
                  title: const Text('Haptic Feedback', style: TextStyle(fontWeight: FontWeight.w600)),
                  subtitle: const Text(
                    'Subtle vibration on panel actions & completion',
                    style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
                  ),
                  value: s.hapticFeedback,
                  onChanged: (v) => controller.updateSettings(s.copyWith(hapticFeedback: v)),
                ),
                SwitchListTile(
                  contentPadding: EdgeInsets.zero,
                  title: const Text('Sound Feedback', style: TextStyle(fontWeight: FontWeight.w600)),
                  subtitle: const Text(
                    'Soft click audio cue on dispatched taps',
                    style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
                  ),
                  value: s.soundFeedback,
                  onChanged: (v) => controller.updateSettings(s.copyWith(soundFeedback: v)),
                ),
                SwitchListTile(
                  contentPadding: EdgeInsets.zero,
                  title: const Text('Keep Screen Awake', style: TextStyle(fontWeight: FontWeight.w600)),
                  subtitle: const Text(
                    'Prevents screen timeout during active clicking sessions',
                    style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
                  ),
                  value: s.keepScreenAwake,
                  onChanged: (v) => controller.updateSettings(s.copyWith(keepScreenAwake: v)),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 14),

        // Maintenance & System
        Card(
          child: Column(
            children: [
              ListTile(
                leading: const Icon(Icons.settings_applications_outlined, color: AppColors.cyan),
                title: const Text('System App Info & Restricted Settings'),
                subtitle: const Text(
                  'Android 13+ sideloaded APKs may require "Allow restricted settings" once',
                  style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
                ),
                trailing: const Icon(Icons.open_in_new_rounded, size: 18),
                onTap: controller.openAppSettings,
              ),
              const Divider(height: 1),
              ListTile(
                leading: const Icon(Icons.restart_alt_rounded, color: AppColors.coral),
                title: const Text(
                  'Reset Settings to Defaults',
                  style: TextStyle(color: AppColors.coral, fontWeight: FontWeight.w600),
                ),
                subtitle: const Text(
                  'Keeps your saved click profiles and points intact',
                  style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
                ),
                onTap: () => _confirmReset(context),
              ),
            ],
          ),
        ),
        const SizedBox(height: 14),

        // About & Identity Card
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const BrandLogo(size: 38),
                const SizedBox(height: 12),
                _infoRow('Version', '${info.versionName} (build ${info.versionCode})'),
                _infoRow('Package ID', info.packageName),
                _infoRow('Offline Mode', 'Enabled (No account or server)'),
                _infoRow('Android API', 'API ${info.sdkInt} (min API 24)'),
              ],
            ),
          ),
        ),
      ],
    );
  }

  Widget _infoRow(String label, String value) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 4),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(label, style: const TextStyle(fontSize: 12.5, color: AppColors.textSecondary)),
          const SizedBox(width: 12),
          Expanded(
            child: Text(
              value,
              textAlign: TextAlign.end,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(
                fontSize: 12.5,
                fontFamily: 'monospace',
                fontWeight: FontWeight.w600,
                color: AppColors.textPrimary,
              ),
            ),
          ),
        ],
      ),
    );
  }

  Future<void> _confirmReset(BuildContext context) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Reset Settings?'),
        content: const Text(
          'This restores panel opacity, size, interval defaults, countdown, and feedback toggles to factory defaults.',
        ),
        actions: [
          TextButton(onPressed: () => Navigator.of(ctx).pop(false), child: const Text('Cancel')),
          FilledButton(
            style: FilledButton.styleFrom(backgroundColor: AppColors.coral),
            onPressed: () => Navigator.of(ctx).pop(true),
            child: const Text('Reset'),
          ),
        ],
      ),
    );
    if (confirmed == true) {
      await controller.resetSettings();
    }
  }
}
