import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'charge_panel_config.dart';
import 'charge_panel_preview.dart';
import 'l10n/app_localizations.dart';

class CameraAlignmentPage extends StatefulWidget {
  const CameraAlignmentPage({super.key, required this.settings});
  final Map<String, Object> settings;

  @override
  State<CameraAlignmentPage> createState() => _CameraAlignmentPageState();
}

enum _AlignmentMode { rear, switching, manual, closed }

class _CameraAlignmentPageState extends State<CameraAlignmentPage>
    with WidgetsBindingObserver {
  static const _platform = MethodChannel('com.display.switcher/task');
  static const _rings = ['upper', 'lower'];
  _AlignmentMode _mode = _AlignmentMode.rear;
  late Map<String, int> _defaults;
  Map<String, int>? _rearDraft;
  Map<String, int> _draft = {};
  String _model = '', _source = '', _target = 'both';
  bool _live = false, _failed = false, _saving = false, _saveFailed = false;
  bool _confirmDiscard = false;
  int _offsetX = 0, _offsetY = 0;
  Offset _remainder = Offset.zero;
  bool get _both => _target == 'both';

  String t(String key) => AppLocalizations.of(context).translate(key);
  String _label(String simplified, String traditional, String english) {
    final locale = Localizations.localeOf(context);
    if (locale.languageCode != 'zh') return english;
    return locale.countryCode == 'TW' ? traditional : simplified;
  }

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _startRear();
  }

  Future<void> _startRear() async {
    Map<String, int>? saved;
    try {
      saved = await _platform.invokeMapMethod<String, int>(
        'startRearAlignment',
      );
    } on PlatformException {
      _openManual();
      return;
    } on MissingPluginException {
      _openManual();
      return;
    }
    // A handoff or discard also completes the original request with null.
    // A save that won the race always takes precedence over either request.
    if (!mounted ||
        (_mode != _AlignmentMode.rear &&
            !(_mode == _AlignmentMode.switching && saved != null))) {
      return;
    }
    _mode = _AlignmentMode.closed;
    Navigator.of(context).pop(saved);
  }

  Future<bool> _cancelRear() async {
    try {
      return await _platform.invokeMethod<bool>('cancelRearAlignment') == true;
    } on PlatformException {
      return false;
    } on MissingPluginException {
      return true; // No rear session on older native builds.
    }
  }

  Future<void> _switchToMain() async {
    if (_mode != _AlignmentMode.rear) return;
    setState(() => _mode = _AlignmentMode.switching);
    try {
      _rearDraft = await _platform.invokeMapMethod<String, int>(
        'switchRearAlignmentToMain',
      );
    } on MissingPluginException {
      // Older hosts can only release the rear editor, without a draft.
      if (!await _cancelRear()) {
        _stayOnRear();
        return;
      }
    } on PlatformException {
      _stayOnRear();
      return;
    }
    _openManual();
  }

  void _stayOnRear() {
    if (!mounted || _mode != _AlignmentMode.switching) return;
    setState(() {
      _confirmDiscard = false;
      _mode = _AlignmentMode.rear;
    });
  }

  Future<void> _discardRear() async {
    if (_mode != _AlignmentMode.rear || !_confirmDiscard) return;
    setState(() => _mode = _AlignmentMode.switching);
    if (!await _cancelRear()) {
      _stayOnRear();
      return;
    }
    if (!mounted || _mode != _AlignmentMode.switching) return;
    _mode = _AlignmentMode.closed;
    Navigator.of(context).pop();
  }

  void _openManual() {
    if (!mounted ||
        _mode == _AlignmentMode.closed ||
        _mode == _AlignmentMode.manual) {
      return;
    }
    setState(() => _mode = _AlignmentMode.manual);
    _load();
  }

  void _closeEditor() {
    final previous = _mode;
    _mode = _AlignmentMode.closed;
    if (previous == _AlignmentMode.rear) {
      unawaited(_cancelRear());
    } else if (previous == _AlignmentMode.manual) {
      _platform.invokeMethod<void>('cancelCameraAlignment').catchError((_) {});
    }
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed &&
        _mode == _AlignmentMode.manual &&
        _draft.isNotEmpty &&
        !_saving) {
      _preview();
    }
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _closeEditor();
    super.dispose();
  }

  Future<void> _load() async {
    try {
      final data = await _platform.invokeMapMethod<String, Object?>(
        'getCameraAlignment',
      );
      if (!mounted || _mode != _AlignmentMode.manual) return;
      _defaults = Map<String, int>.from(data!['defaults'] as Map);
      final current = Map<String, int>.from(data['current'] as Map);
      _model = data['model'] as String;
      _source = data['source'] as String;
      setState(() {
        _draft = _rearDraft ?? current;
        _rearDraft = null;
        _live = data['live'] == true;
      });
      _preview();
    } catch (_) {
      if (mounted) setState(() => _failed = true);
    }
  }

  Future<void> _preview() async {
    final draft = _draft;
    var active = false;
    try {
      active =
          await _platform.invokeMethod<bool>('previewCameraAlignment', draft) ==
          true;
    } on PlatformException {
      // Local editing still works when the rear display is unavailable.
    }
    if (mounted && draft == _draft && _live != active) {
      setState(() => _live = active);
    }
  }

  void _update(Map<String, int> next) {
    if (_saving) return;
    setState(() {
      _draft = next;
      _saveFailed = false;
    });
    _preview();
  }

  Future<void> _save() async {
    if (_saving) return;
    final submitted = _draft;
    setState(() => _saving = true);
    var saved = false;
    try {
      saved =
          await _platform.invokeMethod<bool>(
            'saveCameraAlignment',
            submitted,
          ) ==
          true;
    } on PlatformException {
      // Keep the unsaved draft for retry.
    }
    if (!mounted) return;
    if (saved) {
      Navigator.pop(context, submitted);
    } else {
      setState(() {
        _saving = false;
        _saveFailed = true;
      });
    }
  }

  // Restrict a linked translation as one unit so both offsets stay identical.
  void _shift(int dx, int dy) {
    if (_saving) return;
    final targets = _both ? _rings : [_target];
    for (final ring in targets) {
      final x = _draft['${ring}X']!, y = _draft['${ring}Y']!;
      dx = dx.clamp(-x, _draft['width']! - x);
      dy = dy.clamp(-y, _draft['height']! - y);
    }
    if (dx == 0 && dy == 0) return;
    if (_both) {
      _offsetX += dx;
      _offsetY += dy;
    }
    _update({
      ..._draft,
      for (final ring in targets) ...{
        '${ring}X': _draft['${ring}X']! + dx,
        '${ring}Y': _draft['${ring}Y']! + dy,
      },
    });
  }

  void _step(String field, int delta) {
    if (field == 'X') return _shift(delta, 0);
    if (field == 'Y') return _shift(0, delta);
    final key = '$_target$field';
    final radius = (_draft[key]! + delta).clamp(12, _draft['height']! ~/ 2);
    if (radius != _draft[key]) _update({..._draft, key: radius});
  }

  bool get _clipped => _rings.any((ring) {
    final x = _draft['${ring}X']!, y = _draft['${ring}Y']!;
    final edge = _draft['${ring}RingRadius']! + _draft['strokeWidth']! / 2;
    return math.min(x, _draft['width']! - x) < edge ||
        math.min(y, _draft['height']! - y) < edge;
  });

  Widget _screen() {
    final layout = widget.settings['layout'] as String? ?? 'trend';
    return LayoutBuilder(
      builder: (context, constraints) {
        final scale = _draft['width']! / constraints.maxWidth;
        // Claim short vertical drags before the surrounding scroll view.
        return MediaQuery(
          data: MediaQuery.of(context).copyWith(
            gestureSettings: const DeviceGestureSettings(touchSlop: 2),
          ),
          child: GestureDetector(
            key: const ValueKey('alignment-preview'),
            behavior: HitTestBehavior.opaque,
            dragStartBehavior: DragStartBehavior.down,
            onPanStart: (_) => _remainder = Offset.zero,
            onPanUpdate: (details) {
              // Carry fractional screen pixels between drag events.
              final delta = _remainder + details.delta * scale;
              final dx = delta.dx.round(), dy = delta.dy.round();
              _remainder = delta - Offset(dx.toDouble(), dy.toDouble());
              _shift(dx, dy);
            },
            child: ChargePanelPreview(
              layout: layout,
              profile: {
                ...ChargePanelConfig.defaults(layout),
                ...widget.settings,
              },
              effects: {
                ...widget.settings,
                'cameraRingsEnabled': true,
                'cameraRingGeometry': _draft,
              },
              text: t,
            ),
          ),
        );
      },
    );
  }

  Widget _stepper(String field, String label) {
    final value = !_both
        ? _draft['$_target$field']!
        : field == 'X'
        ? _offsetX
        : _offsetY;
    Widget button(bool plus) => IconButton(
      key: ValueKey('alignment-$field-${plus ? 'plus' : 'minus'}'),
      tooltip: '$label ${plus ? '+' : '−'}1 px',
      onPressed: () => _step(field, plus ? 1 : -1),
      icon: Icon(plus ? Icons.add : Icons.remove),
      color: Theme.of(context).colorScheme.primary,
    );
    return Row(
      children: [
        Expanded(child: Text(label)),
        button(false),
        SizedBox(
          width: 70,
          child: FittedBox(
            fit: BoxFit.scaleDown,
            child: Text('${_both && value > 0 ? '+' : ''}$value px'),
          ),
        ),
        button(true),
      ],
    );
  }

  Widget _editor() {
    final theme = Theme.of(context);
    final source = switch (_source) {
      'calibrated' => _label('实测默认', '實測預設', 'Calibrated'),
      'detected' => _label('系统识别', '系統識別', 'System cutouts'),
      _ => _label('按比例估算', '依比例估算', 'Estimated'),
    };
    final targets = {
      'both': _label('整体移动', '整體移動', 'Both'),
      'upper': _label('上环', '上環', 'Upper'),
      'lower': _label('下环', '下環', 'Lower'),
    };
    return SingleChildScrollView(
      padding: const EdgeInsets.all(16),
      child: Center(
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 500),
          child: AbsorbPointer(
            absorbing: _saving,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Text(_model, style: theme.textTheme.titleMedium),
                Text(
                  "$source · ${_draft['width']} × ${_draft['height']} px",
                  style: theme.textTheme.bodySmall,
                ),
                const SizedBox(height: 12),
                Card(
                  margin: EdgeInsets.zero,
                  color: const Color(0xFF151824),
                  child: Padding(
                    padding: const EdgeInsets.all(12),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        Wrap(
                          alignment: WrapAlignment.spaceBetween,
                          spacing: 8,
                          crossAxisAlignment: WrapCrossAlignment.center,
                          children: [
                            Text(
                              _label('背屏实时预览', '背螢幕即時預覽', 'Rear preview'),
                              style: theme.textTheme.titleSmall,
                            ),
                            Text(
                              _live
                                  ? _label('已同步背屏', '已同步背螢幕', 'Live on rear')
                                  : _label('仅模拟', '僅模擬', 'Simulation only'),
                              style: theme.textTheme.bodySmall?.copyWith(
                                color: _live ? const Color(0xFF50FA7B) : null,
                              ),
                            ),
                          ],
                        ),
                        const SizedBox(height: 10),
                        _screen(),
                        const SizedBox(height: 8),
                        Text(
                          _clipped
                              ? _label(
                                  '部分圆环超出预览边缘',
                                  '部分圓環超出預覽邊緣',
                                  'Ring extends beyond the screen',
                                )
                              : _label(
                                  '拖动预览可移动选中的圆环',
                                  '拖曳預覽可移動選取的圓環',
                                  'Drag to move the selected rings',
                                ),
                          style: theme.textTheme.bodySmall?.copyWith(
                            color: _clipped ? const Color(0xFFFFB86C) : null,
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
                const SizedBox(height: 12),
                SegmentedButton<String>(
                  showSelectedIcon: false,
                  segments: [
                    for (final e in targets.entries)
                      ButtonSegment(
                        value: e.key,
                        label: Text(
                          e.value,
                          key: ValueKey('alignment-${e.key}'),
                        ),
                      ),
                  ],
                  selected: {_target},
                  onSelectionChanged: _saving
                      ? null
                      : (values) => setState(() => _target = values.single),
                ),
                const SizedBox(height: 8),
                Card(
                  color: const Color(0xFF151824),
                  margin: EdgeInsets.zero,
                  child: Padding(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 12,
                      vertical: 4,
                    ),
                    child: Column(
                      children: [
                        _stepper(
                          'X',
                          _both
                              ? _label('水平偏移', '水平偏移', 'X offset')
                              : _label('水平位置', '水平位置', 'X position'),
                        ),
                        const Divider(height: 1),
                        _stepper(
                          'Y',
                          _both
                              ? _label('垂直偏移', '垂直偏移', 'Y offset')
                              : _label('垂直位置', '垂直位置', 'Y position'),
                        ),
                        if (!_both) ...[
                          const Divider(height: 1),
                          _stepper(
                            'RingRadius',
                            _label('圆环半径', '圓環半徑', 'Radius'),
                          ),
                        ],
                      ],
                    ),
                  ),
                ),
                const SizedBox(height: 10),
                Text(
                  _saveFailed
                      ? t('charge_panel_save_failed')
                      : _both
                      ? _label(
                          '本次整体偏移 · 每次调整 1 px，保存后生效',
                          '本次整體偏移 · 每次調整 1 px，儲存後生效',
                          'Offsets for this edit · 1 px per step. Save to apply.',
                        )
                      : _label(
                          '每次调整 1 px，保存后生效',
                          '每次調整 1 px，儲存後生效',
                          '1 px per step. Save to apply.',
                        ),
                  style: theme.textTheme.bodySmall?.copyWith(
                    color: _saveFailed ? theme.colorScheme.error : null,
                  ),
                  textAlign: TextAlign.center,
                ),
                const SizedBox(height: 8),
                Row(
                  children: [
                    Expanded(
                      child: OutlinedButton(
                        key: const ValueKey('alignment-reset'),
                        onPressed: _saving
                            ? null
                            : () {
                                _offsetX = _offsetY = 0;
                                _update(Map.of(_defaults));
                              },
                        child: Text(_label('恢复默认', '恢復預設', 'Reset')),
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: FilledButton(
                        key: const ValueKey('alignment-save'),
                        onPressed: _saving ? null : _save,
                        child: Text(_label('保存对位', '儲存對位', 'Save')),
                      ),
                    ),
                  ],
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }

  Widget _rearPrompt() => Center(
    child: SingleChildScrollView(
      padding: const EdgeInsets.all(24),
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 340),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(
              _confirmDiscard ? Icons.delete_outline : Icons.lock_outline,
              color: Theme.of(context).colorScheme.primary,
              size: 44,
            ),
            const SizedBox(height: 16),
            Text(
              t(
                _confirmDiscard
                    ? 'panel_alignment_discard_title'
                    : 'panel_rear_alignment_active',
              ),
              textAlign: TextAlign.center,
              style: Theme.of(context).textTheme.titleLarge,
            ),
            const SizedBox(height: 8),
            Text(
              t(
                _confirmDiscard
                    ? 'panel_alignment_discard_hint'
                    : 'panel_rear_alignment_hint',
              ),
              textAlign: TextAlign.center,
              style: Theme.of(context).textTheme.bodyMedium,
            ),
            const SizedBox(height: 24),
            if (_confirmDiscard) ...[
              FilledButton(
                key: const ValueKey('alignment-continue'),
                onPressed: _mode == _AlignmentMode.rear
                    ? () => setState(() => _confirmDiscard = false)
                    : null,
                child: Text(t('panel_alignment_continue')),
              ),
              TextButton(
                key: const ValueKey('alignment-confirm-discard'),
                onPressed: _mode == _AlignmentMode.rear ? _discardRear : null,
                style: TextButton.styleFrom(
                  foregroundColor: Theme.of(context).colorScheme.error,
                ),
                child: Text(t('panel_alignment_discard_confirm')),
              ),
            ] else ...[
              OutlinedButton(
                key: const ValueKey('alignment-use-main'),
                onPressed: _mode == _AlignmentMode.rear ? _switchToMain : null,
                child: Text(t('panel_align_on_main')),
              ),
              TextButton(
                key: const ValueKey('alignment-cancel'),
                onPressed: _mode == _AlignmentMode.rear
                    ? () => setState(() => _confirmDiscard = true)
                    : null,
                child: Text(t('panel_alignment_discard')),
              ),
            ],
          ],
        ),
      ),
    ),
  );

  @override
  Widget build(BuildContext context) => PopScope(
    canPop: _mode == _AlignmentMode.manual && !_saving,
    onPopInvokedWithResult: (didPop, _) {
      if (didPop) {
        _closeEditor();
      } else if (_mode == _AlignmentMode.rear) {
        // Keep the confirmation in this route. Applying on the rear screen
        // must still be able to return its result while confirmation is open.
        setState(() => _confirmDiscard = !_confirmDiscard);
      }
    },
    child: Scaffold(
      appBar: AppBar(title: Text(t('panel_camera_alignment'))),
      body: SafeArea(
        child: _mode == _AlignmentMode.rear || _mode == _AlignmentMode.switching
            ? _rearPrompt()
            : _failed
            ? Center(
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(t('charge_panel_load_failed')),
                    TextButton(
                      onPressed: () {
                        setState(() => _failed = false);
                        _load();
                      },
                      child: Text(t('charge_panel_retry')),
                    ),
                  ],
                ),
              )
            : _draft.isEmpty
            ? const Center(child: CircularProgressIndicator())
            : _editor(),
      ),
    ),
  );
}
