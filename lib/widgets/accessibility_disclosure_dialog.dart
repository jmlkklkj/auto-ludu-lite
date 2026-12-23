import 'package:material_ui/material_ui.dart';
import '../theme/app_theme.dart';

/// Prominent Accessibility Service Disclosure dialog shown before redirecting
/// the user to Android Accessibility Settings (matching user reference screenshot 1).
/// Pins DECLINE / AGREE & ENABLE at the bottom so they stay visible on compact screens.
Future<bool> showAccessibilityDisclosureDialog(
  BuildContext context, {
  required int sdkInt,
}) async {
  final agreed = await showDialog<bool>(
    context: context,
    barrierDismissible: false,
    builder: (ctx) => Dialog(
      backgroundColor: AppColors.dialogBg,
      insetPadding: const EdgeInsets.symmetric(horizontal: 18, vertical: 20),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(18)),
      child: Padding(
        padding: const EdgeInsets.fromLTRB(18, 18, 18, 14),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Row(
              children: [
                Icon(Icons.accessibility_new_rounded, color: AppColors.green, size: 25),
                SizedBox(width: 10),
                Expanded(
                  child: Text(
                    'Accessibility Service Disclosure',
                    style: TextStyle(
                      fontSize: 17.5,
                      fontWeight: FontWeight.w700,
                      color: Colors.white,
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 14),
            Flexible(
              child: SingleChildScrollView(
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    // Core Purpose & Usage box
                    Container(
                      width: double.infinity,
                      padding: const EdgeInsets.all(13),
                      decoration: BoxDecoration(
                        color: AppColors.innerBox,
                        borderRadius: BorderRadius.circular(12),
                        border: Border.all(color: AppColors.border),
                      ),
                      child: const Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            children: [
                              Icon(Icons.gps_fixed_rounded, color: AppColors.red, size: 17),
                              SizedBox(width: 7),
                              Expanded(
                                child: Text(
                                  'Core Purpose & Usage:',
                                  style: TextStyle(
                                    fontSize: 13.5,
                                    fontWeight: FontWeight.w700,
                                    color: AppColors.red,
                                  ),
                                ),
                              ),
                            ],
                          ),
                          SizedBox(height: 6),
                          Text(
                            'AutoLudu Lite uses Android\'s AccessibilityService API solely to perform automated clicks and taps on your screen at locations and intervals chosen by you.',
                            style: TextStyle(
                              fontSize: 12.8,
                              height: 1.42,
                              color: AppColors.textPrimary,
                            ),
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(height: 10),

                    // User Data & Privacy box
                    Container(
                      width: double.infinity,
                      padding: const EdgeInsets.all(13),
                      decoration: BoxDecoration(
                        color: AppColors.innerBox,
                        borderRadius: BorderRadius.circular(12),
                        border: Border.all(color: AppColors.border),
                      ),
                      child: const Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            children: [
                              Icon(Icons.lock_rounded, color: AppColors.green, size: 17),
                              SizedBox(width: 7),
                              Expanded(
                                child: Text(
                                  'User Data & Privacy:',
                                  style: TextStyle(
                                    fontSize: 13.5,
                                    fontWeight: FontWeight.w700,
                                    color: AppColors.green,
                                  ),
                                ),
                              ),
                            ],
                          ),
                          SizedBox(height: 6),
                          Text(
                            '• We do NOT collect, store, monitor, or transmit any personal or sensitive user data.\n'
                            '• We do NOT read passwords, keystrokes, personal messages, or screen content.\n'
                            '• This permission is used exclusively to dispatch touch events.',
                            style: TextStyle(
                              fontSize: 12.5,
                              height: 1.45,
                              color: AppColors.textPrimary,
                            ),
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(height: 12),

                    // Activation instructions
                    RichText(
                      text: const TextSpan(
                        style: TextStyle(
                          fontSize: 12.2,
                          height: 1.4,
                          color: AppColors.textSecondary,
                        ),
                        children: [
                          TextSpan(text: 'To activate, tap '),
                          TextSpan(
                            text: 'AGREE & ENABLE',
                            style: TextStyle(color: AppColors.green, fontWeight: FontWeight.w700),
                          ),
                          TextSpan(text: ', then choose '),
                          TextSpan(
                            text: 'AutoLudu Lite Auto Clicker',
                            style: TextStyle(color: Colors.white, fontWeight: FontWeight.w700),
                          ),
                          TextSpan(
                            text: ' in Accessibility settings. You can revoke or disable this permission at any time in Android Settings > Accessibility > AutoLudu Lite.',
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(height: 8),

                    // How to enable help trigger
                    InkWell(
                      borderRadius: BorderRadius.circular(8),
                      onTap: () => showHowToEnableDialog(ctx, sdkInt: sdkInt),
                      child: const Padding(
                        padding: EdgeInsets.symmetric(vertical: 4),
                        child: Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Icon(Icons.help_outline_rounded, color: AppColors.blue, size: 17),
                            SizedBox(width: 6),
                            Text(
                              'How to enable',
                              style: TextStyle(
                                fontSize: 13,
                                fontWeight: FontWeight.w600,
                                color: AppColors.blue,
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 12),

            // Pinned DECLINE / AGREE & ENABLE actions
            Row(
              mainAxisAlignment: MainAxisAlignment.end,
              children: [
                TextButton(
                  onPressed: () => Navigator.of(ctx).pop(false),
                  child: const Text(
                    'DECLINE',
                    style: TextStyle(
                      color: AppColors.textSecondary,
                      fontWeight: FontWeight.w700,
                      letterSpacing: 0.4,
                    ),
                  ),
                ),
                const SizedBox(width: 8),
                Flexible(
                  child: FilledButton(
                    style: FilledButton.styleFrom(
                      backgroundColor: AppColors.green,
                      foregroundColor: const Color(0xFF04140B),
                      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(10),
                      ),
                    ),
                    onPressed: () => Navigator.of(ctx).pop(true),
                    child: const Text(
                      'AGREE & ENABLE',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                        fontWeight: FontWeight.w800,
                        letterSpacing: 0.3,
                      ),
                    ),
                  ),
                ),
              ],
            ),
          ],
        ),
      ),
    ),
  );
  return agreed == true;
}

Future<void> showHowToEnableDialog(
  BuildContext context, {
  required int sdkInt,
}) async {
  await showDialog<void>(
    context: context,
    builder: (ctx) => AlertDialog(
      backgroundColor: AppColors.dialogBg,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
      title: const Text(
        'How to Enable',
        style: TextStyle(fontSize: 17, fontWeight: FontWeight.w700),
      ),
      content: Text(
        '1. Tap AGREE & ENABLE to open Accessibility Settings.\n'
        '2. Find "AutoLudu Lite Auto Clicker" under Downloaded / Installed apps.\n'
        '3. Turn the switch ON and confirm.\n'
        '${sdkInt >= 33 ? '\nAndroid 13+ note: If the switch is blocked for a sideloaded APK, open App Info → ⋮ (top right) → Allow restricted settings once.' : ''}',
        style: const TextStyle(
          fontSize: 13.5,
          height: 1.5,
          color: AppColors.textPrimary,
        ),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.of(ctx).pop(),
          child: const Text('OK', style: TextStyle(color: AppColors.green, fontWeight: FontWeight.w700)),
        ),
      ],
    ),
  );
}
