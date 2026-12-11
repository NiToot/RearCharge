import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'l10n/app_localizations.dart';

Future<bool?> showChargeSupportSheet(BuildContext context) {
  return showModalBottomSheet<bool>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    showDragHandle: true,
    backgroundColor: const Color(0xFF232136),
    constraints: const BoxConstraints(maxWidth: 560),
    builder: (context) => const _ChargeSupportSheet(),
  );
}

enum _SupportPlatform {
  wechat,
  alipay;

  String get label => 'support_$name';
  String get asset => 'assets/support/$name.jpg';
}

class _ChargeSupportSheet extends StatefulWidget {
  const _ChargeSupportSheet();

  @override
  State<_ChargeSupportSheet> createState() => _ChargeSupportSheetState();
}

class _ChargeSupportSheetState extends State<_ChargeSupportSheet> {
  static const _channel = MethodChannel('com.display.switcher/task');
  _SupportPlatform _platform = _SupportPlatform.wechat;
  String? _message;
  bool _saving = false;

  Future<void> _save() async {
    if (_saving) return;
    setState(() {
      _saving = true;
      _message = null;
    });

    String? message;
    try {
      final result = await _channel.invokeMethod<String>(
        'saveSupportCode',
        _platform.name,
      );
      message = switch (result) {
        'gallery' => 'support_saved_gallery',
        'document' => 'support_saved_document',
        'cancelled' => null,
        _ => 'support_save_failed',
      };
    } catch (_) {
      message = 'support_save_failed';
    }
    if (!mounted) return;
    setState(() {
      _saving = false;
      _message = message;
    });
  }

  @override
  Widget build(BuildContext context) {
    final t = AppLocalizations.of(context).translate;
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    return SafeArea(
      top: false,
      child: SingleChildScrollView(
        padding: const EdgeInsets.fromLTRB(24, 0, 24, 24),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                TextButton.icon(
                  key: const ValueKey('support-back-to-about'),
                  onPressed: () => Navigator.of(context).pop(true),
                  style: TextButton.styleFrom(padding: EdgeInsets.zero),
                  icon: const Icon(Icons.arrow_back),
                  label: Text(t('about')),
                ),
                IconButton(
                  onPressed: () => Navigator.of(context).pop(),
                  icon: const Icon(Icons.close),
                  tooltip: t('support_close'),
                ),
              ],
            ),
            const SizedBox(height: 10),
            Text(
              t('support_title'),
              style: theme.textTheme.headlineSmall?.copyWith(
                fontWeight: FontWeight.w700,
              ),
            ),
            const SizedBox(height: 8),
            Text(
              t('support_description'),
              style: theme.textTheme.bodyMedium?.copyWith(
                color: colors.onSurfaceVariant,
                height: 1.45,
              ),
            ),
            const SizedBox(height: 22),
            SegmentedButton<_SupportPlatform>(
              segments: [
                for (final platform in _SupportPlatform.values)
                  ButtonSegment(
                    value: platform,
                    label: Text(t(platform.label)),
                  ),
              ],
              selected: {_platform},
              showSelectedIcon: false,
              style: SegmentedButton.styleFrom(
                minimumSize: const Size(0, 46),
                selectedBackgroundColor: colors.primary,
                selectedForegroundColor: colors.onPrimary,
              ),
              onSelectionChanged: _saving
                  ? null
                  : (selection) => setState(() {
                      _platform = selection.single;
                      _message = null;
                    }),
            ),
            const SizedBox(height: 22),
            Align(
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 232),
                child: AspectRatio(
                  aspectRatio: 1,
                  child: ClipRRect(
                    borderRadius: BorderRadius.circular(16),
                    child: ColoredBox(
                      color: Colors.white,
                      child: Image.asset(
                        _platform.asset,
                        fit: BoxFit.contain,
                        semanticLabel: t('support_code_preview'),
                      ),
                    ),
                  ),
                ),
              ),
            ),
            const SizedBox(height: 24),
            FilledButton(
              onPressed: _saving ? null : _save,
              style: FilledButton.styleFrom(minimumSize: const Size(0, 48)),
              child: Text(t(_saving ? 'support_saving' : 'support_save')),
            ),
            if (_message case final message?) ...[
              const SizedBox(height: 8),
              Semantics(
                liveRegion: true,
                child: Text(
                  t(message),
                  textAlign: TextAlign.center,
                  style: TextStyle(
                    color: message == 'support_save_failed'
                        ? colors.error
                        : colors.primary,
                  ),
                ),
              ),
            ],
            const SizedBox(height: 12),
            Text(
              t('support_optional'),
              textAlign: TextAlign.center,
              style: theme.textTheme.bodySmall?.copyWith(
                color: colors.onSurfaceVariant,
              ),
            ),
          ],
        ),
      ),
    );
  }
}
