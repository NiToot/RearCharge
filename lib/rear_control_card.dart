import 'package:flutter/material.dart';
import 'l10n/app_localizations.dart';
import 'rear_control.dart';

const _muted = Color(0xFFB5B6C7);
const _warning = Color(0xFFFFC58F);
const _green = Color(0xFF7DE5A8);

String _label(RearControlMode mode, String Function(String) t) =>
    mode == RearControlMode.root ? t('control_root') : mode.label;

String _error(String code, String Function(String) t) {
  final key = 'control_$code';
  final text = t(key);
  return text == key ? t('control_connection_failed') : text;
}

class RearControlCard extends StatelessWidget {
  const RearControlCard({
    super.key,
    required this.control,
    required this.rearStatus,
    required this.onRetry,
    required this.onOpenSettings,
  });

  final RearControl control;
  final String rearStatus;
  final VoidCallback onRetry, onOpenSettings;

  Future<void> _open(BuildContext context) async {
    final applied = await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      enableDrag: false,
      constraints: const BoxConstraints(maxWidth: 560),
      backgroundColor: const Color(0xFF1C1D27),
      builder: (_) => _ControlSheet(control: control),
    );
    if (context.mounted && applied == true) _report(context, null);
  }

  void _report(BuildContext context, String? error) {
    final t = AppLocalizations.of(context).translate;
    final text = error != null
        ? _error(error, t)
        : t('control_success').replaceFirst('%s', control.mode.label);
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));
  }

  String _status(String Function(String) t) {
    if (control.busy) return t('control_pending');
    if (control.connected) {
      return t(
        control.mode == RearControlMode.lsp
            ? 'control_module'
            : 'control_authorized',
      );
    }
    if (control.error != null) return _error(control.error!, t);
    return t(control.authorized ? 'control_not_ready' : 'control_offline');
  }

  @override
  Widget build(BuildContext context) {
    final t = AppLocalizations.of(context).translate;
    final colors = Theme.of(context).colorScheme;
    return ListenableBuilder(
      listenable: control,
      builder: (context, _) {
        return Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            TextButton(
              key: const ValueKey('rear-control-mode'),
              style: TextButton.styleFrom(padding: EdgeInsets.zero),
              onPressed: control.busy ? null : () => _open(context),
              child: SizedBox(
                width: double.infinity,
                child: Wrap(
                  alignment: WrapAlignment.spaceBetween,
                  crossAxisAlignment: WrapCrossAlignment.center,
                  spacing: 8,
                  children: [
                    Text(
                      t('control_title'),
                      style: TextStyle(
                        color: colors.onSurface,
                        fontWeight: FontWeight.w600,
                        fontSize: 16,
                      ),
                    ),
                    Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Flexible(child: Text(_label(control.mode, t))),
                        const Icon(Icons.expand_more),
                      ],
                    ),
                  ],
                ),
              ),
            ),
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Icon(
                  control.connected
                      ? Icons.check_circle_outline
                      : Icons.link_off,
                  color: control.connected ? _green : _warning,
                  size: 19,
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    _status(t),
                    style: const TextStyle(color: _muted),
                  ),
                ),
              ],
            ),
            if (control.connected) ...[
              const SizedBox(height: 6),
              Text(
                rearStatus,
                style: const TextStyle(color: Color(0xFF8BE9FD)),
              ),
            ],
            const SizedBox(height: 12),
            Wrap(
              runSpacing: 6,
              spacing: 10,
              children: [
                OutlinedButton(
                  key: const ValueKey('rear-control-check'),
                  onPressed: control.busy
                      ? null
                      : () async {
                          final issue = await control.select(control.mode);
                          if (context.mounted) _report(context, issue);
                        },
                  child: Text(
                    t(
                      control.connected
                          ? 'control_check'
                          : 'control_apply_${control.mode.name}',
                    ),
                  ),
                ),
                if (control.connected)
                  FilledButton.tonal(
                    onPressed: control.busy ? null : onRetry,
                    child: Text(t('control_retry')),
                  ),
              ],
            ),
            if (control.connected || control.authorized) ...[
              const SizedBox(height: 10),
              Text(
                t('control_hyperos'),
                style: const TextStyle(color: _muted, height: 1.5),
              ),
              TextButton(
                onPressed: onOpenSettings,
                child: Text(t('control_settings')),
              ),
            ],
          ],
        );
      },
    );
  }
}

class _ControlSheet extends StatefulWidget {
  const _ControlSheet({required this.control});
  final RearControl control;
  @override
  State<_ControlSheet> createState() => _ControlSheetState();
}

class _ControlSheetState extends State<_ControlSheet> {
  late RearControlMode _choice = widget.control.mode;
  String? _issue;

  Future<void> _apply() async {
    final control = widget.control;
    if (control.busy) return;
    if (control.connected && _choice == control.mode) {
      Navigator.pop(context);
      return;
    }
    setState(() => _issue = null);
    final error = await control.select(_choice);
    if (!mounted) return;
    if (error == null) {
      Navigator.pop(context, true);
    } else {
      setState(() => _issue = error);
    }
  }

  Widget _option(RearControlMode mode, String Function(String) t) {
    final (icon, color) = switch (mode) {
      RearControlMode.shizuku => (
        Icons.water_drop_outlined,
        const Color(0xFF8BDBFC),
      ),
      RearControlMode.root => (Icons.tag, const Color(0xFFD4B3FF)),
      RearControlMode.lsp => (Icons.layers_outlined, const Color(0xFFFFC096)),
    };
    final control = widget.control;
    final selected = mode == _choice;
    final badge = control.connected ? _green : _warning;
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: Material(
        color: selected ? const Color(0xFF352D49) : const Color(0xFF272833),
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(17),
          side: BorderSide(
            color: selected
                ? Theme.of(context).colorScheme.primary
                : Colors.transparent,
          ),
        ),
        clipBehavior: Clip.antiAlias,
        child: RadioListTile<RearControlMode>(
          key: ValueKey('mode-${mode.name}'),
          value: mode,
          groupValue: _choice,
          onChanged: control.busy
              ? null
              : (_) => setState(() {
                  _choice = mode;
                  _issue = null;
                }),
          controlAffinity: ListTileControlAffinity.trailing,
          contentPadding: const EdgeInsets.fromLTRB(14, 5, 8, 5),
          secondary: Container(
            padding: const EdgeInsets.all(8),
            decoration: BoxDecoration(
              color: color.withValues(alpha: .12),
              borderRadius: BorderRadius.circular(12),
            ),
            child: Icon(icon, color: color, size: 22),
          ),
          title: Wrap(
            spacing: 8,
            runSpacing: 3,
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              Text(
                _label(mode, t),
                style: const TextStyle(fontWeight: FontWeight.w600),
              ),
              if (mode == control.mode)
                Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 7,
                    vertical: 2,
                  ),
                  decoration: BoxDecoration(
                    color: badge.withValues(alpha: .12),
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: Text(
                    t(control.connected ? 'control_in_use' : 'control_offline'),
                    style: TextStyle(fontSize: 11, color: badge),
                  ),
                ),
            ],
          ),
          subtitle: Text(
            t('control_hint_${mode.name}'),
            style: const TextStyle(color: _muted, fontSize: 12.5),
          ),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final t = AppLocalizations.of(context).translate;
    final control = widget.control;
    return ListenableBuilder(
      listenable: control,
      builder: (context, _) {
        final same = control.mode == _choice;
        final issue = same && control.connected || control.busy
            ? null
            : _issue ?? (same ? control.error : null);
        final button = control.busy
            ? 'control_pending'
            : same && control.connected
            ? 'control_done'
            : !same && _choice == RearControlMode.lsp
            ? 'control_switch_lsp'
            : 'control_apply_${_choice.name}';
        return PopScope(
          canPop: !control.busy,
          child: SafeArea(
            top: false,
            child: SingleChildScrollView(
              padding: const EdgeInsets.fromLTRB(18, 12, 18, 22),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Row(
                    children: [
                      Expanded(
                        child: Text(
                          t('control_title'),
                          style: const TextStyle(
                            fontSize: 19,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ),
                      IconButton(
                        key: const ValueKey('mode-close'),
                        tooltip: MaterialLocalizations.of(
                          context,
                        ).closeButtonTooltip,
                        onPressed: control.busy
                            ? null
                            : () => Navigator.pop(context),
                        icon: const Icon(Icons.close),
                      ),
                    ],
                  ),
                  const SizedBox(height: 10),
                  for (final mode in RearControlMode.values) _option(mode, t),
                  if (_choice == RearControlMode.lsp &&
                      !(_choice == control.mode && control.connected))
                    Text(
                      t('control_scope'),
                      style: const TextStyle(color: _muted, fontSize: 13),
                    ),
                  if (issue != null)
                    Semantics(
                      liveRegion: true,
                      child: Text(
                        _error(issue, t),
                        style: const TextStyle(color: _warning),
                      ),
                    ),
                  if (!same && control.connected)
                    Text(
                      issue == null
                          ? t('control_next').replaceFirst('%s', _choice.label)
                          : t(
                              'control_kept',
                            ).replaceFirst('%s', control.mode.label),
                      style: const TextStyle(color: _muted, fontSize: 13),
                    ),
                  const SizedBox(height: 10),
                  FilledButton(
                    key: const ValueKey('mode-apply'),
                    style: FilledButton.styleFrom(
                      minimumSize: const Size(0, 48),
                    ),
                    onPressed: control.busy ? null : _apply,
                    child: Text(t(button), textAlign: TextAlign.center),
                  ),
                ],
              ),
            ),
          ),
        );
      },
    );
  }
}
