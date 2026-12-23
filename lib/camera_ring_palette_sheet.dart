import 'package:flutter/foundation.dart' show mapEquals;
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'charge_panel_config.dart';
import 'charge_panel_preview.dart';
import 'l10n/app_localizations.dart';

/// Edits a private palette draft. Only Apply writes to the platform.
Future<Map<String, Object>?> showCameraRingPaletteSheet(
  BuildContext context, {
  required String layout,
  required Map<String, Object> profile,
  required Map<String, Object> effects,
}) => showModalBottomSheet<Map<String, Object>>(
  context: context,
  isScrollControlled: true,
  useSafeArea: true,
  enableDrag: false,
  constraints: const BoxConstraints(maxWidth: 560),
  builder: (_) =>
      _RingPaletteSheet(layout: layout, profile: profile, effects: effects),
);

class _RingPaletteSheet extends StatefulWidget {
  const _RingPaletteSheet({
    required this.layout,
    required this.profile,
    required this.effects,
  });
  final String layout;
  final Map<String, Object> profile;
  final Map<String, Object> effects;

  @override
  State<_RingPaletteSheet> createState() => _RingPaletteSheetState();
}

class _RingPaletteSheetState extends State<_RingPaletteSheet> {
  static const _platform = MethodChannel('com.display.switcher/task');
  static const _defaults = ChargePanelConfig.cameraColorDefaults;
  static const _presets = {
    'cameraRingBatteryLow': [
      '#FF6B66',
      '#FF4278',
      '#FF8F45',
      '#F4D75E',
      '#CD8AFB',
    ],
    'cameraRingBatteryMid': [
      '#FFBD57',
      '#67DFBA',
      '#75CEFF',
      '#ED9EDD',
      '#F7E971',
    ],
    'cameraRingTempCool': [
      '#76DEF0',
      '#6ADCA8',
      '#71B5FF',
      '#94F2D1',
      '#B6B8FF',
    ],
    'cameraRingTempWarm': [
      '#FFB65C',
      '#FDD66D',
      '#FF997C',
      '#ED8FBD',
      '#F69838',
    ],
    ...ChargePanelConfig.cameraColorChoices,
  };

  final _hex = TextEditingController();
  // Keep focus when the keyboard moves the preview into the scrollable area.
  final _formKey = GlobalKey();
  late final Map<String, String> _saved;
  late final Map<String, String> _draft;
  String _field = 'cameraRingBatteryMid';
  bool _valid = true, _saving = false, _failed = false, _rgb = false;

  String t(String key) => AppLocalizations.of(context).translate(key);

  String tr(String zh, String tw, String en) {
    final locale = AppLocalizations.of(context);
    if (locale.languageCode != 'zh') return en;
    return locale.countryCode == 'TW' || locale.countryCode == 'HK' ? tw : zh;
  }

  String _label(String key) => switch (key) {
    'cameraRingBatteryLow' => tr('低电量', '低電量', 'Low'),
    'cameraRingBatteryMid' => tr('中段电量', '中段電量', 'Mid'),
    'cameraRingBatteryFull' => tr('满电绿', '滿電綠', 'Full'),
    'cameraRingTempCool' => tr('常温', '常溫', 'Cool'),
    'cameraRingTempWarm' => tr('偏暖', '偏暖', 'Warm'),
    'cameraRingTempHot' => tr('高温警示', '高溫警示', 'Hot'),
    _ => tr('实时功率', '即時功率', 'Power'),
  };

  ChargePreviewReadings get _sample => (
    level: switch (_field) {
      'cameraRingBatteryLow' => 12,
      'cameraRingBatteryMid' => 50,
      'cameraRingBatteryFull' => 100,
      _ => 74,
    },
    temperature: switch (_field) {
      'cameraRingTempCool' => 30.4,
      'cameraRingTempWarm' => 42.0,
      'cameraRingTempHot' => 45.6,
      _ => 32.6,
    },
    watts: _field == 'cameraRingPower' ? 68.8 : 34.8,
  );

  Map<String, Object> get _values => {
    'cameraRingsCustomPalette': !mapEquals(_draft, _defaults),
    ..._draft,
  };

  @override
  void initState() {
    super.initState();
    _saved = Map.of(_defaults);
    if (widget.effects['cameraRingsCustomPalette'] == true) {
      for (final key in _defaults.keys) {
        final value = widget.effects[key];
        if (value is String &&
            ChargePanelConfig.rgb.hasMatch(value) &&
            (ChargePanelConfig.cameraColorChoices[key]?.contains(
                  value.toUpperCase(),
                ) ??
                true)) {
          _saved[key] = value.toUpperCase();
        }
      }
    }
    _draft = Map.of(_saved);
    _hex.text = _draft[_field]!;
  }

  @override
  void dispose() {
    _hex.dispose();
    super.dispose();
  }

  void _select(String field, {bool reset = false}) {
    FocusScope.of(context).unfocus();
    setState(() {
      if (reset) _draft.addAll(_defaults);
      _field = field;
      _rgb = false;
      _failed = false;
      _valid = true;
      _hex.text = _draft[field]!;
    });
  }

  void _color(String value, {bool typing = false}) {
    final hex = value.trim().toUpperCase();
    setState(() {
      _failed = false;
      _valid = ChargePanelConfig.rgb.hasMatch(hex);
      if (_valid) {
        _draft[_field] = hex;
        if (!typing) _hex.text = hex;
      }
    });
  }

  Future<void> _apply() async {
    if (_saving || !_valid) return;
    FocusScope.of(context).unfocus();
    setState(() {
      _saving = true;
      _failed = false;
    });
    final palette = _values;
    var ok = false;
    try {
      ok =
          await _platform.invokeMethod<bool>('setRearRingPalette', palette) ==
          true;
    } on PlatformException {
      ok = false;
    } on MissingPluginException {
      ok = false;
    }
    if (!mounted) return;
    if (ok) {
      Navigator.of(context).pop(palette);
    } else {
      setState(() {
        _saving = false;
        _failed = true;
      });
    }
  }

  Widget _preview(double maxHeight) {
    // Keep all three readings visible even when a layout hides a metric.
    // The simulation never edits the user's actual layout or calibration.
    final profile = {
      ...ChargePanelConfig.defaults(widget.layout),
      ...widget.profile,
      'slot1': 'level',
      'slot2': 'temperature',
      'showPower': true,
      'powerMultiplier': '1.00',
      'showPeak': false,
      'showAverage': false,
      'showEta': false,
    };
    return ConstrainedBox(
      constraints: BoxConstraints(maxHeight: maxHeight),
      child: ChargePanelPreview(
        key: const ValueKey('ring-palette-preview'),
        layout: widget.layout,
        profile: profile,
        effects: {...widget.effects, ..._values, 'cameraRingsEnabled': true},
        text: t,
        sample: _sample,
      ),
    );
  }

  Widget _dot(String hex, {bool selected = false, double size = 17}) {
    final color = Color(0xFF000000 | int.parse(hex.substring(1), radix: 16));
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        color: color,
        border: Border.all(
          color: Theme.of(context).colorScheme.outline.withValues(alpha: .35),
        ),
      ),
      child: selected
          ? Icon(
              Icons.check_rounded,
              size: size * .8,
              color: color.computeLuminance() > .3
                  ? Colors.black
                  : Colors.white,
            )
          : null,
    );
  }

  Widget _part(String field) {
    final selected = field == _field;
    final cs = Theme.of(context).colorScheme;
    return Semantics(
      selected: selected,
      child: OutlinedButton(
        key: ValueKey('ring-part-$field'),
        onPressed: () => _select(field),
        style: OutlinedButton.styleFrom(
          foregroundColor: selected ? cs.onPrimaryContainer : cs.onSurface,
          backgroundColor: selected
              ? cs.primaryContainer
              : cs.surfaceContainerHigh,
          side: BorderSide(color: selected ? cs.primary : cs.outlineVariant),
          padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 9),
          minimumSize: const Size(0, 44),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(12),
          ),
        ),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            _dot(_draft[field]!, selected: selected),
            const SizedBox(width: 5),
            Flexible(
              child: Text(
                _label(field),
                textAlign: TextAlign.center,
                style: const TextStyle(fontSize: 13),
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _group(String title, List<String> fields) {
    final theme = Theme.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const SizedBox(height: 10),
        Text(
          title,
          style: theme.textTheme.bodySmall?.copyWith(
            color: theme.colorScheme.onSurfaceVariant,
          ),
        ),
        const SizedBox(height: 3),
        Row(
          children: [
            for (final field in fields) ...[
              if (field != fields.first) const SizedBox(width: 6),
              Expanded(child: _part(field)),
            ],
            if (fields.length == 1) ...[
              const SizedBox(width: 12),
              Expanded(
                flex: 2,
                child: Text(
                  tr('从下方向上点亮', '從下方向上點亮', 'Fills upward from the bottom'),
                  style: theme.textTheme.bodySmall,
                ),
              ),
            ],
          ],
        ),
      ],
    );
  }

  Widget _channel(int i) {
    final start = 1 + i * 2;
    final hex = _draft[_field]!;
    final value = int.parse(hex.substring(start, start + 2), radix: 16);
    return Row(
      children: [
        Text('RGB'[i]),
        Expanded(
          child: Slider(
            key: ValueKey('ring-rgb-$i'),
            min: 0,
            max: 255,
            divisions: 255,
            value: value.toDouble(),
            onChanged: (n) => _color(
              hex.replaceRange(
                start,
                start + 2,
                n.round().toRadixString(16).padLeft(2, '0'),
              ),
            ),
          ),
        ),
        SizedBox(width: 32, child: Text('$value', textAlign: TextAlign.end)),
      ],
    );
  }

  Widget _editor() {
    final theme = Theme.of(context);
    final cs = theme.colorScheme;
    final free = !ChargePanelConfig.cameraColorChoices.containsKey(_field);
    final hex = _draft[_field];
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
      decoration: BoxDecoration(
        color: cs.surfaceContainerLowest,
        borderRadius: BorderRadius.circular(16),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  t('panel_color_$_field'),
                  style: theme.textTheme.bodyMedium,
                ),
              ),
              const SizedBox(width: 8),
              if (free)
                Flexible(
                  child: ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 128),
                    child: TextField(
                      key: const ValueKey('ring-color-hex'),
                      controller: _hex,
                      autocorrect: false,
                      enableSuggestions: false,
                      textCapitalization: TextCapitalization.characters,
                      textAlign: TextAlign.center,
                      style: theme.textTheme.bodyMedium,
                      decoration: const InputDecoration(
                        border: OutlineInputBorder(),
                        hintText: '#RRGGBB',
                        isDense: true,
                        contentPadding: EdgeInsets.symmetric(
                          horizontal: 6,
                          vertical: 10,
                        ),
                      ),
                      onChanged: (value) => _color(value, typing: true),
                    ),
                  ),
                )
              else
                Text(hex!),
            ],
          ),
          Wrap(
            alignment: WrapAlignment.start,
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              for (final option in _presets[_field]!)
                Semantics(
                  selected: hex == option,
                  child: IconButton(
                    key: ValueKey('ring-shade-$option'),
                    tooltip: option,
                    onPressed: () => _color(option),
                    icon: _dot(option, selected: hex == option, size: 27),
                  ),
                ),
              if (free)
                IconButton(
                  key: const ValueKey('ring-rgb-expand'),
                  tooltip: 'RGB',
                  isSelected: _rgb,
                  icon: Icon(
                    _rgb ? Icons.expand_less : Icons.add_circle_outline,
                  ),
                  onPressed: () {
                    FocusScope.of(context).unfocus();
                    setState(() => _rgb = !_rgb);
                  },
                ),
            ],
          ),
          if (!_valid)
            Text(
              t('charge_panel_hex_error'),
              style: TextStyle(color: cs.error),
            ),
          if (_rgb && free)
            for (var i = 0; i < 3; i++) _channel(i),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final changed = !mapEquals(_draft, _saved) || !_valid;
    final body = Column(
      key: _formKey,
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _group(tr('上环 · 电量', '上環 · 電量', 'Top ring · Battery'), const [
          'cameraRingBatteryLow',
          'cameraRingBatteryMid',
          'cameraRingBatteryFull',
        ]),
        _group(tr('下环左侧 · 温度', '下環左側 · 溫度', 'Lower left · Temperature'), const [
          'cameraRingTempCool',
          'cameraRingTempWarm',
          'cameraRingTempHot',
        ]),
        _group(tr('下环右侧 · 功率', '下環右側 · 功率', 'Lower right · Power'), const [
          'cameraRingPower',
        ]),
        const SizedBox(height: 8),
        _editor(),
        if (_failed)
          Semantics(
            liveRegion: true,
            child: Text(
              t('charge_panel_save_failed'),
              style: TextStyle(color: theme.colorScheme.error),
            ),
          ),
        const SizedBox(height: 12),
        Row(
          children: [
            Flexible(
              child: TextButton(
                key: const ValueKey('ring-palette-reset'),
                onPressed: () => _select(_field, reset: true),
                child: Text(
                  t('panel_camera_palette_reset'),
                  textAlign: TextAlign.center,
                ),
              ),
            ),
            const SizedBox(width: 8),
            Expanded(
              child: FilledButton(
                key: const ValueKey('ring-palette-apply'),
                onPressed: _valid && !_saving ? _apply : null,
                child: Text(t(_saving ? 'charge_panel_saving' : 'apply')),
              ),
            ),
          ],
        ),
      ],
    );
    final header = Row(
      children: [
        Expanded(
          child: Text(
            tr('双摄圆环配色', '雙攝圓環配色', 'Camera ring colors'),
            style: theme.textTheme.titleLarge,
          ),
        ),
        Text(
          changed ? tr('待应用', '待套用', 'Pending') : tr('已保存', '已儲存', 'Saved'),
          style: theme.textTheme.bodySmall?.copyWith(
            color: theme.colorScheme.primary,
          ),
        ),
        IconButton(
          key: const ValueKey('ring-palette-close'),
          onPressed: () => Navigator.of(context).pop(),
          tooltip: MaterialLocalizations.of(context).closeButtonTooltip,
          icon: const Icon(Icons.close),
        ),
      ],
    );
    return PopScope(
      canPop: !_saving,
      child: SafeArea(
        top: false,
        child: Padding(
          padding: EdgeInsets.fromLTRB(
            16,
            8,
            16,
            12 + MediaQuery.viewInsetsOf(context).bottom,
          ),
          child: AbsorbPointer(
            absorbing: _saving,
            child: LayoutBuilder(
              builder: (context, box) {
                final compact = box.maxHeight < 420;
                final preview = _preview(compact ? 145 : box.maxHeight * .3);
                return Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    if (!compact) ...[header, preview],
                    Flexible(
                      child: SingleChildScrollView(
                        keyboardDismissBehavior:
                            ScrollViewKeyboardDismissBehavior.onDrag,
                        child: Column(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            if (compact) ...[header, preview],
                            body,
                          ],
                        ),
                      ),
                    ),
                  ],
                );
              },
            ),
          ),
        ),
      ),
    );
  }
}
