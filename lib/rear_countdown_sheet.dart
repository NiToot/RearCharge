import 'package:flutter/material.dart';

/// Returns the one-off duration, zero for canceling a timer, or null to dismiss.
/// Saving a default is independent of the active timer and does not close the sheet.
class RearCountdownSheet extends StatefulWidget {
  const RearCountdownSheet({
    super.key,
    required this.defaultMinutes,
    required this.connected,
    required this.hasCountdown,
    required this.summary,
    required this.saveDefault,
    required this.tr,
  });

  final int defaultMinutes;
  final bool connected;
  final bool hasCountdown;
  final String summary;
  final Future<bool> Function(int) saveDefault;
  final String Function(String, String) tr;

  @override
  State<RearCountdownSheet> createState() => _RearCountdownSheetState();
}

class _RearCountdownSheetState extends State<RearCountdownSheet> {
  static const _maxMinutes = 0x7fffffff;
  static const _presets = [5, 10, 15, 20, 30, 45, 60];
  late final _input = TextEditingController(text: '${widget.defaultMinutes}');
  late int _defaultMinutes = widget.defaultMinutes;
  final _focus = FocusNode();
  bool _expanded = false, _saving = false, _failed = false;

  int? get _minutes {
    // Reject pasted fractions and negative values rather than stripping punctuation.
    final text = _input.text;
    if (!RegExp(r'^[0-9]{1,10}$').hasMatch(text)) return null;
    final value = int.parse(text);
    return value > 0 && value <= _maxMinutes ? value : null;
  }

  @override
  void dispose() {
    _focus.dispose();
    _input.dispose();
    super.dispose();
  }

  void _select(int? value) {
    setState(() {
      _expanded = _failed = false;
      if (value == null) {
        _focus.requestFocus();
        _input.selection = TextSelection(
          baseOffset: 0,
          extentOffset: _input.text.length,
        );
      } else {
        final text = '$value';
        _input.value = TextEditingValue(
          text: text,
          selection: TextSelection.collapsed(offset: text.length),
        );
      }
    });
  }

  void _step(int delta) {
    final value = (_minutes ?? 0) + delta;
    if (!_saving && value > 0 && value <= _maxMinutes) _select(value);
  }

  void _start() {
    // The IME can deliver an edit and a tap before the next frame.
    final minutes = _minutes;
    if (!_saving && widget.connected && minutes != null) {
      Navigator.of(context).pop(minutes);
    }
  }

  Future<void> _save() async {
    final minutes = _minutes;
    if (_saving || minutes == null || minutes == _defaultMinutes) return;
    _focus.unfocus();
    setState(() {
      _saving = true;
      _failed = _expanded = false;
    });
    var saved = false;
    try {
      saved = await widget.saveDefault(minutes);
    } catch (_) {
      // Keep the draft editable when the platform write failed.
    }
    if (!mounted) return;
    setState(() {
      _saving = false;
      _failed = !saved;
      if (saved) _defaultMinutes = minutes;
    });
  }

  Widget _entry(int? minutes) {
    final tr = widget.tr;
    final colors = Theme.of(context).colorScheme;
    return Container(
      decoration: BoxDecoration(
        color: const Color(0xFF101118),
        borderRadius: BorderRadius.circular(14),
        border: Border.all(
          color: minutes == null ? colors.error : colors.outline,
        ),
      ),
      padding: const EdgeInsets.symmetric(vertical: 4),
      child: Row(
        children: [
          IconButton(
            tooltip: tr('减少一分钟', 'Subtract one minute'),
            color: colors.primary,
            onPressed: _saving || minutes == null || minutes == 1
                ? null
                : () => _step(-1),
            icon: const Icon(Icons.remove),
          ),
          Expanded(
            child: TextField(
              key: const ValueKey('rear-countdown-minutes'),
              controller: _input,
              focusNode: _focus,
              enabled: !_saving,
              keyboardType: TextInputType.number,
              textAlign: TextAlign.center,
              style: Theme.of(context).textTheme.titleLarge,
              decoration: InputDecoration(
                hintText: tr('分钟', 'min'),
                border: InputBorder.none,
                filled: false,
                isDense: true,
              ),
              onChanged: (_) => setState(() => _expanded = _failed = false),
            ),
          ),
          Text(tr('分钟', 'min'), style: Theme.of(context).textTheme.bodySmall),
          IconButton(
            tooltip: tr('增加一分钟', 'Add one minute'),
            color: colors.primary,
            onPressed: _saving || minutes == _maxMinutes
                ? null
                : () => _step(1),
            icon: const Icon(Icons.add),
          ),
          Container(height: 24, width: 1, color: colors.outlineVariant),
          IconButton(
            key: const ValueKey('countdown-presets'),
            tooltip: tr('常用时长', 'Preset durations'),
            color: colors.primary,
            icon: Icon(
              _expanded ? Icons.keyboard_arrow_up : Icons.keyboard_arrow_down,
            ),
            onPressed: _saving
                ? null
                : () {
                    _focus.unfocus();
                    setState(() => _expanded = !_expanded);
                  },
          ),
        ],
      ),
    );
  }

  Widget _preset(int? value, int? minutes) {
    final tr = widget.tr;
    final selected = value != null && value == minutes;
    final label = value == null
        ? tr('自定义', 'Custom')
        : '$value ${tr('分钟', 'min')}${value == _defaultMinutes ? ' · ${tr('默认', 'Default')}' : ''}';
    return Semantics(
      selected: selected,
      child: TextButton(
        key: ValueKey('countdown-preset-${value ?? "custom"}'),
        style: TextButton.styleFrom(
          backgroundColor: selected ? const Color(0xFF392D50) : null,
          foregroundColor: selected
              ? Theme.of(context).colorScheme.primary
              : Theme.of(context).colorScheme.onSurface,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(10),
          ),
        ),
        onPressed: () => _select(value),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            if (selected) const Icon(Icons.check, size: 17),
            if (selected) const SizedBox(width: 4),
            Flexible(child: Text(label, textAlign: TextAlign.center)),
          ],
        ),
      ),
    );
  }

  Widget _menu(int? minutes) {
    return Container(
      decoration: BoxDecoration(
        color: const Color(0xFF101118),
        borderRadius: BorderRadius.circular(14),
      ),
      margin: const EdgeInsets.only(top: 6),
      padding: const EdgeInsets.all(6),
      child: Column(
        children: [
          for (var i = 0; i < _presets.length; i += 2)
            Row(
              children: [
                Expanded(child: _preset(_presets[i], minutes)),
                const SizedBox(width: 4),
                Expanded(
                  child: _preset(
                    i + 1 < _presets.length ? _presets[i + 1] : null,
                    minutes,
                  ),
                ),
              ],
            ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final tr = widget.tr;
    final theme = Theme.of(context);
    final minutes = _minutes;
    return SafeArea(
      top: false,
      child: Padding(
        padding: EdgeInsets.only(
          bottom: MediaQuery.viewInsetsOf(context).bottom,
        ),
        child: SingleChildScrollView(
          padding: const EdgeInsets.fromLTRB(20, 0, 20, 20),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(
                      tr('定时关闭', 'Turn off after a delay'),
                      style: theme.textTheme.titleLarge,
                    ),
                  ),
                  IconButton(
                    tooltip: tr('关闭时间选择', 'Close time picker'),
                    icon: const Icon(Icons.close),
                    onPressed: () => Navigator.of(context).pop(),
                  ),
                ],
              ),
              const SizedBox(height: 12),
              Wrap(
                alignment: WrapAlignment.spaceBetween,
                spacing: 8,
                children: [
                  Text(tr('关闭背屏的倒计时', 'Rear display timer')),
                  Text(
                    widget.summary,
                    style: TextStyle(color: theme.colorScheme.primary),
                  ),
                ],
              ),
              const SizedBox(height: 12),
              _entry(minutes),
              if (_expanded) _menu(minutes),
              if (minutes == null || _failed)
                Semantics(
                  liveRegion: true,
                  child: Text(
                    _failed
                        ? tr('设置失败，请重试', 'Could not save. Please retry.')
                        : tr(
                            '请输入大于 0 的整数分钟',
                            'Enter a positive whole number of minutes.',
                          ),
                    style: TextStyle(color: theme.colorScheme.error),
                  ),
                ),
              Wrap(
                alignment: WrapAlignment.spaceBetween,
                crossAxisAlignment: WrapCrossAlignment.center,
                spacing: 8,
                children: [
                  Semantics(
                    liveRegion: true,
                    child: Text(
                      '${tr('默认时长', 'Default')} · $_defaultMinutes ${tr('分钟', 'min')}',
                    ),
                  ),
                  TextButton(
                    key: const ValueKey('countdown-set-default'),
                    onPressed:
                        _saving || minutes == null || minutes == _defaultMinutes
                        ? null
                        : _save,
                    child: Text(tr('设为默认', 'Set as default')),
                  ),
                ],
              ),
              Text(
                tr(
                  '仅本次充电生效。到期后移开遮挡也不会再次亮屏。',
                  'For this charge only. Uncovering the display after the timer ends keeps it off.',
                ),
                style: theme.textTheme.bodySmall?.copyWith(
                  color: theme.colorScheme.onSurfaceVariant,
                ),
              ),
              const SizedBox(height: 18),
              Wrap(
                alignment: WrapAlignment.spaceBetween,
                crossAxisAlignment: WrapCrossAlignment.center,
                spacing: 8,
                runSpacing: 4,
                children: [
                  TextButton(
                    onPressed: _saving
                        ? null
                        : () => Navigator.of(
                            context,
                          ).pop(widget.hasCountdown ? 0 : null),
                    child: Text(
                      widget.hasCountdown
                          ? tr('取消定时', 'Cancel countdown')
                          : tr('取消', 'Cancel'),
                    ),
                  ),
                  FilledButton(
                    key: const ValueKey('countdown-start'),
                    onPressed: _saving || minutes == null || !widget.connected
                        ? null
                        : _start,
                    child: Text(
                      widget.hasCountdown
                          ? tr('重新计时', 'Restart countdown')
                          : tr('开始计时', 'Start countdown'),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}
