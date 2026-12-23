import 'package:material_ui/material_ui.dart';
import '../theme/app_theme.dart';

enum PermissionKind {
  accessibility,
  overlay,
  notifications,
}

Future<bool> showPermissionRationaleDialog(
  BuildContext context, {
  required PermissionKind kind,
  required int sdkInt,
}) async {
  final (icon, title, reason, privacyNote, ctaLabel) = switch (kind) {
    PermissionKind.accessibility => (
        Icons.accessibility_new_rounded,
        'Enable Accessibility Service',
        'AutoLudu Lite needs Android Accessibility Service strictly to dispatch real tap gestures at the screen coordinates you configure.',
        'Privacy guarantee: Window content reading is turned OFF. AutoLudu Lite never reads screen text, passwords, messages, or personal data.${sdkInt >= 33 ? '\n\nAndroid 13+ note: If Android marks this setting as restricted for sideloaded APKs, open App Info → ⋮ (top right) → Allow restricted settings once.' : ''}',
        'Open Accessibility Settings',
      ),
    PermissionKind.overlay => (
        Icons.layers_rounded,
        'Allow Display Over Other Apps',
        'This permission lets AutoLudu Lite show the draggable floating control panel, crosshair target picker, and numbered point markers above other apps and games.',
        'You can minimize, drag, adjust opacity, or close the floating panel anytime.',
        'Allow Overlay',
      ),
    PermissionKind.notifications => (
        Icons.notifications_active_rounded,
        'Enable Session Notifications',
        'Shows a compact persistent notification with quick Start, Pause, Stop, and Hide buttons while your floating controls are active.',
        'If declined, AutoLudu Lite still works, though quick notification stop actions will be hidden.',
        'Allow Notifications',
      ),
  };

  final result = await showDialog<bool>(
    context: context,
    builder: (ctx) => AlertDialog(
      title: Row(
        children: [
          Container(
            padding: const EdgeInsets.all(10),
            decoration: BoxDecoration(
              color: AppColors.cyan.withValues(alpha: 0.14),
              borderRadius: BorderRadius.circular(12),
            ),
            child: Icon(icon, color: AppColors.cyan, size: 22),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Text(
              title,
              style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700),
            ),
          ),
        ],
      ),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            reason,
            style: const TextStyle(
              fontSize: 14,
              height: 1.45,
              color: AppColors.textPrimary,
            ),
          ),
          const SizedBox(height: 12),
          Container(
            padding: const EdgeInsets.all(12),
            decoration: BoxDecoration(
              color: AppColors.surface,
              borderRadius: BorderRadius.circular(12),
              border: Border.all(color: AppColors.border),
            ),
            child: Text(
              privacyNote,
              style: const TextStyle(
                fontSize: 12,
                height: 1.45,
                color: AppColors.textSecondary,
              ),
            ),
          ),
        ],
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.of(ctx).pop(false),
          child: const Text('Not Now'),
        ),
        FilledButton(
          style: FilledButton.styleFrom(
            backgroundColor: AppColors.cyan,
            foregroundColor: const Color(0xFF041018),
          ),
          onPressed: () => Navigator.of(ctx).pop(true),
          child: Text(ctaLabel),
        ),
      ],
    ),
  );
  return result == true;
}
