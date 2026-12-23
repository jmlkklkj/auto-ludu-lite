import 'package:material_ui/material_ui.dart';
import '../models/click_models.dart';
import '../state/autoludu_controller.dart';
import '../theme/app_theme.dart';
import '../widgets/permission_sheet.dart';

class ConfigScreen extends StatelessWidget {
  final AutoLuduController controller;

  const ConfigScreen({super.key, required this.controller});

  @override
  Widget build(BuildContext context) {
    final config = controller.activeConfig;
    final presets = controller.savedConfigs;

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 12, 16, 28),
      children: [
        // Header
        Row(
          children: [
            const Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Click Configuration',
                    style: TextStyle(
                      fontSize: 22,
                      fontWeight: FontWeight.w800,
                      color: AppColors.textPrimary,
                    ),
                  ),
                  Text(
                    'Manage targets, sequence order, speed & repeats',
                    style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
                  ),
                ],
              ),
            ),
            IconButton.filledTonal(
              tooltip: 'Save / Manage Profiles',
              style: IconButton.styleFrom(
                backgroundColor: AppColors.cardElevated,
                foregroundColor: AppColors.cyan,
              ),
              onPressed: () => _showNewPresetDialog(context),
              icon: const Icon(Icons.add_box_outlined),
            ),
          ],
        ),
        const SizedBox(height: 14),

        // Preset Profiles Selector
        SizedBox(
          height: 38,
          child: ListView.separated(
            scrollDirection: Axis.horizontal,
            itemCount: presets.length,
            separatorBuilder: (_, _) => const SizedBox(width: 8),
            itemBuilder: (_, index) {
              final preset = presets[index];
              final selected = preset.id == config.id;
              return GestureDetector(
                onTap: () => controller.selectPreset(preset.id),
                onLongPress: () => _showPresetOptions(context, preset),
                child: AnimatedContainer(
                  duration: const Duration(milliseconds: 160),
                  padding: const EdgeInsets.symmetric(horizontal: 14),
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                    color: selected
                        ? AppColors.cyan.withValues(alpha: 0.16)
                        : AppColors.card,
                    borderRadius: BorderRadius.circular(999),
                    border: Border.all(
                      color: selected ? AppColors.cyan : AppColors.border,
                    ),
                  ),
                  child: Text(
                    preset.name,
                    style: TextStyle(
                      fontSize: 12.5,
                      fontWeight: FontWeight.w700,
                      color: selected ? AppColors.cyan : AppColors.textSecondary,
                    ),
                  ),
                ),
              );
            },
          ),
        ),
        const SizedBox(height: 14),

        // Add Point Action Bar
        Row(
          children: [
            Expanded(
              child: FilledButton.icon(
                style: FilledButton.styleFrom(
                  backgroundColor: AppColors.cyan,
                  foregroundColor: const Color(0xFF041018),
                  padding: const EdgeInsets.symmetric(vertical: 13),
                  shape: RoundedRectangleBorder(
                    borderRadius: BorderRadius.circular(13),
                  ),
                ),
                onPressed: () => _handleCrosshairAdd(context),
                icon: const Icon(Icons.my_location_rounded, size: 18),
                label: const Text(
                  'Add via Crosshair',
                  style: TextStyle(fontWeight: FontWeight.w800),
                ),
              ),
            ),
            const SizedBox(width: 10),
            OutlinedButton.icon(
              style: OutlinedButton.styleFrom(
                foregroundColor: AppColors.textPrimary,
                side: const BorderSide(color: AppColors.border),
                padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 13),
                shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(13),
                ),
              ),
              onPressed: () => _showPointEditor(context, null),
              icon: const Icon(Icons.add_rounded, size: 18),
              label: const Text('Manual'),
            ),
          ],
        ),
        const SizedBox(height: 16),

        // Click Points List
        Card(
          child: Padding(
            padding: const EdgeInsets.all(14),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Text(
                      'CLICK POINTS (${config.points.length})',
                      style: const TextStyle(
                        fontSize: 11,
                        fontWeight: FontWeight.w800,
                        letterSpacing: 1.1,
                        color: AppColors.textMuted,
                      ),
                    ),
                    Text(
                      '${controller.snapshot.screenWidth}×${controller.snapshot.screenHeight}',
                      style: const TextStyle(
                        fontSize: 11,
                        fontFamily: 'monospace',
                        color: AppColors.textSecondary,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 10),
                if (config.points.isEmpty)
                  Container(
                    width: double.infinity,
                    padding: const EdgeInsets.symmetric(vertical: 26, horizontal: 12),
                    decoration: BoxDecoration(
                      color: AppColors.surface,
                      borderRadius: BorderRadius.circular(14),
                      border: Border.all(color: AppColors.border),
                    ),
                    child: const Column(
                      children: [
                        Icon(Icons.gps_not_fixed_rounded, color: AppColors.textMuted, size: 30),
                        SizedBox(height: 8),
                        Text(
                          'No click points yet',
                          style: TextStyle(
                            fontSize: 14,
                            fontWeight: FontWeight.w700,
                            color: AppColors.textPrimary,
                          ),
                        ),
                        SizedBox(height: 4),
                        Text(
                          'Use the floating crosshair or tap Manual to add coordinates.',
                          textAlign: TextAlign.center,
                          style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
                        ),
                      ],
                    ),
                  )
                else
                  Column(
                    children: [
                      for (var i = 0; i < config.points.length; i++) ...[
                        if (i > 0) const Divider(height: 12),
                        _PointRow(
                          index: i,
                          total: config.points.length,
                          point: config.points[i],
                          isActive: controller.snapshot.activePointIndex == i,
                          onToggle: () => controller.togglePointEnabled(config.points[i].id),
                          onEdit: () => _showPointEditor(context, config.points[i]),
                          onDelete: () => controller.deletePoint(config.points[i].id),
                          onMoveUp: i > 0 ? () => controller.movePoint(i, i - 1) : null,
                          onMoveDown: i < config.points.length - 1
                              ? () => controller.movePoint(i, i + 1)
                              : null,
                        ),
                      ],
                    ],
                  ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 16),

        // Timing & Repeat Card
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text(
                  'TIMING & EXECUTION',
                  style: TextStyle(
                    fontSize: 11,
                    fontWeight: FontWeight.w800,
                    letterSpacing: 1.1,
                    color: AppColors.textMuted,
                  ),
                ),
                const SizedBox(height: 12),

                // Click Interval
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    const Text(
                      'Click Interval',
                      style: TextStyle(fontSize: 14, fontWeight: FontWeight.w600),
                    ),
                    ActionChip(
                      backgroundColor: AppColors.surface,
                      side: const BorderSide(color: AppColors.border),
                      label: Text(
                        '${config.intervalMs} ms',
                        style: const TextStyle(
                          fontWeight: FontWeight.w700,
                          color: AppColors.cyan,
                          fontFamily: 'monospace',
                        ),
                      ),
                      onPressed: () => _editIntervalDialog(context, config),
                    ),
                  ],
                ),
                Slider(
                  min: ClickConfig.minIntervalMs.toDouble(),
                  max: 2000,
                  divisions: 99,
                  value: config.intervalMs.clamp(20, 2000).toDouble(),
                  onChanged: (v) {
                    controller.updateActiveConfig(
                      config.copyWith(intervalMs: v.round()),
                    );
                  },
                ),
                Wrap(
                  spacing: 6,
                  runSpacing: 6,
                  children: [50, 100, 250, 500, 1000].map((ms) {
                    final selected = config.intervalMs == ms;
                    return ChoiceChip(
                      label: Text('${ms}ms'),
                      selected: selected,
                      selectedColor: AppColors.cyan.withValues(alpha: 0.2),
                      backgroundColor: AppColors.surface,
                      side: BorderSide(
                        color: selected ? AppColors.cyan : AppColors.border,
                      ),
                      onSelected: (_) {
                        controller.updateActiveConfig(config.copyWith(intervalMs: ms));
                      },
                    );
                  }).toList(),
                ),
                const SizedBox(height: 16),

                // Infinite Toggle
                SwitchListTile(
                  contentPadding: EdgeInsets.zero,
                  title: const Text(
                    'Infinite Mode',
                    style: TextStyle(fontSize: 14, fontWeight: FontWeight.w600),
                  ),
                  subtitle: const Text(
                    'Keep clicking until paused or stopped',
                    style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
                  ),
                  value: config.infinite,
                  onChanged: (val) {
                    controller.updateActiveConfig(config.copyWith(infinite: val));
                  },
                ),

                // Repeat Count when not infinite
                if (!config.infinite) ...[
                  const SizedBox(height: 6),
                  Row(
                    children: [
                      const Expanded(
                        child: Text(
                          'Repeat Count (cycles)',
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(fontSize: 14, fontWeight: FontWeight.w600),
                        ),
                      ),
                      const SizedBox(width: 8),
                      Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          IconButton(
                            onPressed: config.repeatCount > 1
                                ? () => controller.updateActiveConfig(
                                      config.copyWith(repeatCount: config.repeatCount - 1),
                                    )
                                : null,
                            icon: const Icon(Icons.remove_circle_outline),
                          ),
                          GestureDetector(
                            onTap: () => _editRepeatDialog(context, config),
                            child: Container(
                              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 6),
                              decoration: BoxDecoration(
                                color: AppColors.surface,
                                borderRadius: BorderRadius.circular(10),
                                border: Border.all(color: AppColors.border),
                              ),
                              child: Text(
                                '${config.repeatCount}',
                                style: const TextStyle(
                                  fontWeight: FontWeight.w800,
                                  fontFamily: 'monospace',
                                  color: AppColors.cyan,
                                ),
                              ),
                            ),
                          ),
                          IconButton(
                            onPressed: () => controller.updateActiveConfig(
                              config.copyWith(repeatCount: config.repeatCount + 1),
                            ),
                            icon: const Icon(Icons.add_circle_outline),
                          ),
                        ],
                      ),
                    ],
                  ),
                ],
                const Divider(height: 20),

                // Start Delay
                Row(
                  children: [
                    const Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            'Start Delay',
                            style: TextStyle(fontSize: 14, fontWeight: FontWeight.w600),
                          ),
                          Text(
                            'Countdown before first tap fires',
                            maxLines: 2,
                            overflow: TextOverflow.ellipsis,
                            style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(width: 10),
                    Text(
                      '${(config.startDelayMs / 1000).round()} s',
                      style: const TextStyle(
                        fontWeight: FontWeight.w700,
                        fontFamily: 'monospace',
                        color: AppColors.purple,
                      ),
                    ),
                  ],
                ),
                Slider(
                  min: 0,
                  max: 15,
                  divisions: 15,
                  value: (config.startDelayMs / 1000).clamp(0, 15),
                  onChanged: (v) {
                    controller.updateActiveConfig(
                      config.copyWith(startDelayMs: (v.round() * 1000)),
                    );
                  },
                ),

                // Hold Duration
                Row(
                  children: [
                    const Expanded(
                      child: Text(
                        'Tap Hold Duration',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(fontSize: 14, fontWeight: FontWeight.w600),
                      ),
                    ),
                    const SizedBox(width: 8),
                    Text(
                      '${config.pointHoldMs} ms',
                      style: const TextStyle(
                        fontWeight: FontWeight.w700,
                        fontFamily: 'monospace',
                        color: AppColors.textPrimary,
                      ),
                    ),
                  ],
                ),
                Slider(
                  min: 10,
                  max: 300,
                  divisions: 29,
                  value: config.pointHoldMs.clamp(10, 300).toDouble(),
                  onChanged: (v) {
                    final ms = v.round();
                    controller.updateActiveConfig(
                      config.copyWith(
                        pointHoldMs: ms,
                        points: config.points
                            .map((p) => p.copyWith(holdDurationMs: ms))
                            .toList(),
                      ),
                    );
                  },
                ),
              ],
            ),
          ),
        ),
      ],
    );
  }

  Future<void> _handleCrosshairAdd(BuildContext context) async {
    if (!controller.permissions.overlayGranted) {
      final ok = await showPermissionRationaleDialog(
        context,
        kind: PermissionKind.overlay,
        sdkInt: controller.permissions.sdkInt,
      );
      if (ok) await controller.requestOverlayPermission();
      return;
    }
    await controller.launchFloatingCrosshair(minimizeApp: true);
  }

  Future<void> _showPointEditor(BuildContext context, ClickPoint? existing) async {
    final sw = controller.snapshot.screenWidth;
    final sh = controller.snapshot.screenHeight;
    final labelCtrl = TextEditingController(
      text: existing?.label ?? 'Point ${controller.activeConfig.points.length + 1}',
    );
    final xCtrl = TextEditingController(
      text: (existing?.x ?? sw / 2).round().toString(),
    );
    final yCtrl = TextEditingController(
      text: (existing?.y ?? sh / 2).round().toString(),
    );
    final delayCtrl = TextEditingController(
      text: (existing?.delayAfterMs ?? 0).toString(),
    );
    final holdCtrl = TextEditingController(
      text: (existing?.holdDurationMs ?? controller.activeConfig.pointHoldMs).toString(),
    );

    await showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      builder: (ctx) => Padding(
        padding: EdgeInsets.fromLTRB(
          20,
          20,
          20,
          MediaQuery.of(ctx).viewInsets.bottom + 24,
        ),
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                existing == null ? 'Add Click Point' : 'Edit Click Point',
                style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800),
              ),
              const SizedBox(height: 14),
              TextField(
                controller: labelCtrl,
                decoration: const InputDecoration(labelText: 'Label'),
              ),
              const SizedBox(height: 10),
              Row(
                children: [
                  Expanded(
                    child: TextField(
                      controller: xCtrl,
                      keyboardType: TextInputType.number,
                      decoration: InputDecoration(labelText: 'X (0–${sw - 1})'),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: TextField(
                      controller: yCtrl,
                      keyboardType: TextInputType.number,
                      decoration: InputDecoration(labelText: 'Y (0–${sh - 1})'),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 10),
              Row(
                children: [
                  Expanded(
                    child: TextField(
                      controller: delayCtrl,
                      keyboardType: TextInputType.number,
                      decoration: const InputDecoration(labelText: 'Extra delay (ms)'),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: TextField(
                      controller: holdCtrl,
                      keyboardType: TextInputType.number,
                      decoration: const InputDecoration(labelText: 'Hold (ms)'),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 18),
              SizedBox(
                width: double.infinity,
                child: FilledButton(
                  style: FilledButton.styleFrom(
                    backgroundColor: AppColors.cyan,
                    foregroundColor: const Color(0xFF041018),
                    padding: const EdgeInsets.symmetric(vertical: 14),
                  ),
                  onPressed: () async {
                    final x = double.tryParse(xCtrl.text) ?? (sw / 2);
                    final y = double.tryParse(yCtrl.text) ?? (sh / 2);
                    final delay = (int.tryParse(delayCtrl.text) ?? 0).clamp(0, 60000);
                    final hold = (int.tryParse(holdCtrl.text) ?? 40).clamp(10, 2000);
                    if (existing == null) {
                      await controller.addManualPoint(
                        x: x,
                        y: y,
                        label: labelCtrl.text,
                        delayAfterMs: delay,
                        holdDurationMs: hold,
                      );
                    } else {
                      await controller.updatePoint(
                        existing.copyWith(
                          label: labelCtrl.text.trim().isEmpty
                              ? existing.label
                              : labelCtrl.text.trim(),
                          x: x,
                          y: y,
                          delayAfterMs: delay,
                          holdDurationMs: hold,
                          screenWidth: sw,
                          screenHeight: sh,
                        ),
                      );
                    }
                    if (ctx.mounted) Navigator.of(ctx).pop();
                  },
                  child: Text(
                    existing == null ? 'Add Point' : 'Save Changes',
                    style: const TextStyle(fontWeight: FontWeight.w800),
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Future<void> _editIntervalDialog(BuildContext context, ClickConfig config) async {
    final ctrl = TextEditingController(text: config.intervalMs.toString());
    final value = await showDialog<int>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Custom Click Interval'),
        content: TextField(
          controller: ctrl,
          autofocus: true,
          keyboardType: TextInputType.number,
          decoration: const InputDecoration(
            labelText: 'Milliseconds (20 – 60000)',
          ),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.of(ctx).pop(), child: const Text('Cancel')),
          FilledButton(
            onPressed: () => Navigator.of(ctx).pop(int.tryParse(ctrl.text)),
            child: const Text('Apply'),
          ),
        ],
      ),
    );
    if (value != null) {
      await controller.updateActiveConfig(config.copyWith(intervalMs: value));
    }
  }

  Future<void> _editRepeatDialog(BuildContext context, ClickConfig config) async {
    final ctrl = TextEditingController(text: config.repeatCount.toString());
    final value = await showDialog<int>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Repeat Count'),
        content: TextField(
          controller: ctrl,
          autofocus: true,
          keyboardType: TextInputType.number,
          decoration: const InputDecoration(labelText: 'Cycles (1 – 1,000,000)'),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.of(ctx).pop(), child: const Text('Cancel')),
          FilledButton(
            onPressed: () => Navigator.of(ctx).pop(int.tryParse(ctrl.text)),
            child: const Text('Apply'),
          ),
        ],
      ),
    );
    if (value != null) {
      await controller.updateActiveConfig(config.copyWith(repeatCount: value));
    }
  }

  Future<void> _showNewPresetDialog(BuildContext context) async {
    final ctrl = TextEditingController();
    final action = await showDialog<String>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('New Profile'),
        content: TextField(
          controller: ctrl,
          autofocus: true,
          decoration: const InputDecoration(
            labelText: 'Profile Name',
            hintText: 'e.g., Ludo Roll Button',
          ),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.of(ctx).pop(), child: const Text('Cancel')),
          TextButton(
            onPressed: () => Navigator.of(ctx).pop('duplicate'),
            child: const Text('Duplicate Current'),
          ),
          FilledButton(
            onPressed: () => Navigator.of(ctx).pop('create'),
            child: const Text('Create Empty'),
          ),
        ],
      ),
    );
    final name = ctrl.text.trim();
    if (name.isEmpty) return;
    if (action == 'create') {
      await controller.createPreset(name);
    } else if (action == 'duplicate') {
      await controller.duplicateActivePreset(name);
    }
  }

  Future<void> _showPresetOptions(BuildContext context, ClickConfig preset) async {
    await showModalBottomSheet<void>(
      context: context,
      builder: (ctx) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            ListTile(
              leading: const Icon(Icons.edit_outlined),
              title: Text('Rename "${preset.name}"'),
              onTap: () async {
                Navigator.of(ctx).pop();
                await controller.selectPreset(preset.id);
                if (!context.mounted) return;
                final ctrl = TextEditingController(text: preset.name);
                final nextName = await showDialog<String>(
                  context: context,
                  builder: (dCtx) => AlertDialog(
                    title: const Text('Rename Profile'),
                    content: TextField(controller: ctrl, autofocus: true),
                    actions: [
                      TextButton(
                        onPressed: () => Navigator.of(dCtx).pop(),
                        child: const Text('Cancel'),
                      ),
                      FilledButton(
                        onPressed: () => Navigator.of(dCtx).pop(ctrl.text),
                        child: const Text('Save'),
                      ),
                    ],
                  ),
                );
                if (nextName != null) {
                  await controller.renameActivePreset(nextName);
                }
              },
            ),
            ListTile(
              leading: const Icon(Icons.delete_outline, color: AppColors.coral),
              title: const Text(
                'Delete Profile',
                style: TextStyle(color: AppColors.coral),
              ),
              onTap: () async {
                Navigator.of(ctx).pop();
                await controller.deletePreset(preset.id);
              },
            ),
          ],
        ),
      ),
    );
  }
}

class _PointRow extends StatelessWidget {
  final int index;
  final int total;
  final ClickPoint point;
  final bool isActive;
  final VoidCallback onToggle;
  final VoidCallback onEdit;
  final VoidCallback onDelete;
  final VoidCallback? onMoveUp;
  final VoidCallback? onMoveDown;

  const _PointRow({
    required this.index,
    required this.total,
    required this.point,
    required this.isActive,
    required this.onToggle,
    required this.onEdit,
    required this.onDelete,
    this.onMoveUp,
    this.onMoveDown,
  });

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Container(
          width: 32,
          height: 32,
          alignment: Alignment.center,
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            color: point.enabled
                ? (isActive ? AppColors.emerald : AppColors.cyan.withValues(alpha: 0.18))
                : AppColors.surface,
            border: Border.all(
              color: point.enabled
                  ? (isActive ? AppColors.emerald : AppColors.cyan)
                  : AppColors.border,
              width: 1.5,
            ),
          ),
          child: Text(
            '${index + 1}',
            style: TextStyle(
              fontSize: 13,
              fontWeight: FontWeight.w800,
              color: point.enabled
                  ? (isActive ? Colors.black : AppColors.cyan)
                  : AppColors.textMuted,
            ),
          ),
        ),
        const SizedBox(width: 10),
        Expanded(
          child: InkWell(
            onTap: onEdit,
            borderRadius: BorderRadius.circular(8),
            child: Padding(
              padding: const EdgeInsets.symmetric(vertical: 4),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    point.label,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                      fontSize: 14,
                      fontWeight: FontWeight.w700,
                      color: point.enabled ? AppColors.textPrimary : AppColors.textMuted,
                    ),
                  ),
                  Text(
                    '(${point.x.round()}, ${point.y.round()})'
                    '${point.delayAfterMs > 0 ? ' • +${point.delayAfterMs}ms' : ''}',
                    style: const TextStyle(
                      fontSize: 11.5,
                      fontFamily: 'monospace',
                      color: AppColors.textSecondary,
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
        if (total > 1)
          Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              InkWell(
                onTap: onMoveUp,
                child: Icon(
                  Icons.keyboard_arrow_up_rounded,
                  size: 18,
                  color: onMoveUp != null ? AppColors.textSecondary : AppColors.border,
                ),
              ),
              InkWell(
                onTap: onMoveDown,
                child: Icon(
                  Icons.keyboard_arrow_down_rounded,
                  size: 18,
                  color: onMoveDown != null ? AppColors.textSecondary : AppColors.border,
                ),
              ),
            ],
          ),
        Switch(value: point.enabled, onChanged: (_) => onToggle()),
        IconButton(
          icon: const Icon(Icons.delete_outline_rounded, color: AppColors.coral, size: 20),
          tooltip: 'Delete point',
          onPressed: onDelete,
        ),
      ],
    );
  }
}
