import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'charge_panel_config.dart';
import 'charge_panel_preview.dart';
import 'charge_water_effect_preview.dart';
import 'l10n/app_localizations.dart';

class ChargePanelSettingsPage extends StatefulWidget {
  const ChargePanelSettingsPage({super.key});
  @override
  State<ChargePanelSettingsPage> createState() =>
      _ChargePanelSettingsPageState();
}

class _ChargePanelSettingsPageState extends State<ChargePanelSettingsPage> {
  static const _platform = MethodChannel('com.display.switcher/task');
  final _form = GlobalKey<FormState>();
  final _multiplier = TextEditingController(text: '1.00');
  final _controllers = {
    for (final key in ChargePanelConfig.colors) key: TextEditingController(),
  };
  ChargePanelConfig? _config;
  Object? _cameraRingGeometry;
  bool _failed = false;
  bool _saving = false;
  String? _message;
  String t(String key) => AppLocalizations.of(context).translate(key);
  Map<String, Object> get p => _config!.active;
  Map<String, Object> get effects => _config!.effects;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _multiplier.dispose();
    for (final c in _controllers.values) {
      c.dispose();
    }
    super.dispose();
  }

  void _syncFields() {
    for (final key in ChargePanelConfig.colors) {
      _controllers[key]!.text = p[key]! as String;
    }
  }

  Future<void> _load() async {
    try {
      final data = await _platform.invokeMapMethod<String, Object?>(
        'getChargePanelSettings',
      );
      if (data == null) throw StateError('Missing charge settings');
      if (!mounted) return;
      setState(() {
        _config = ChargePanelConfig.fromMap(data);
        _cameraRingGeometry = data['cameraRingGeometry'];
        _multiplier.text = _config!.powerMultiplier;
        _failed = false;
        _syncFields();
      });
    } catch (_) {
      if (mounted) setState(() => _failed = true);
    }
  }

  void _edit(VoidCallback update) => setState(() {
    update();
    _message = null;
  });
  void _select(String layout) {
    FocusScope.of(context).unfocus();
    _edit(() {
      _config!.layout = layout;
      _syncFields();
    });
  }

  Future<void> _save() async {
    if (_saving) return;
    FocusScope.of(context).unfocus();
    if (!ChargePanelConfig.validMultiplier(_config!.powerMultiplier)) {
      setState(() => _message = 'panel_multiplier_error');
      _form.currentState?.validate();
      return;
    }
    final invalid = _config!.invalidProfile;
    if (invalid != null) {
      _select(invalid);
      setState(
        () => _message = ChargePanelConfig.hasData(invalid, p)
            ? 'charge_panel_hex_error'
            : 'charge_panel_choose_item',
      );
      _form.currentState?.validate();
      return;
    }
    final values = _config!.toMap();
    setState(() {
      _saving = true;
      _message = null;
    });
    var saved = false;
    try {
      saved =
          await _platform.invokeMethod<bool>(
            'setChargePanelSettings',
            values,
          ) ==
          true;
    } catch (_) {}
    if (!mounted) return;
    setState(() {
      _saving = false;
      _message = saved ? 'charge_panel_saved' : 'charge_panel_save_failed';
      if (saved) {
        _config = ChargePanelConfig.fromMap(values);
        _syncFields();
      }
    });
  }

  Future<void> _pickRgb(String key) async {
    final raw = _controllers[key]!.text.trim();
    final hex = ChargePanelConfig.rgb.hasMatch(raw)
        ? raw
        : ChargePanelConfig.defaults(_config!.layout)[key]! as String;
    final choice = await _showRgbPicker(t('panel_color_$key'), hex);
    if (!mounted || choice == null) return;
    _edit(() {
      p[key] = choice;
      _controllers[key]!.text = choice;
    });
  }

  Future<String?> _showRgbPicker(
    String title,
    String hex, {
    List<String> presets = const [],
  }) {
    final channels = List<int>.filled(3, 0);
    final hexField = GlobalKey<FormFieldState<String>>();
    var validHex = true;
    void setChannels(String value) {
      final number = int.parse(value.substring(1), radix: 16);
      channels[0] = (number >> 16) & 255;
      channels[1] = (number >> 8) & 255;
      channels[2] = number & 255;
    }

    setChannels(hex);
    String selected() =>
        '#${channels.map((v) => v.toRadixString(16).padLeft(2, '0')).join().toUpperCase()}';
    void syncHexField() {
      validHex = true;
      hexField.currentState?.didChange(selected());
    }

    return showDialog<String>(
      context: context,
      builder: (context) => StatefulBuilder(
        builder: (context, update) => AlertDialog(
          title: Text(title),
          scrollable: presets.isNotEmpty,
          content: SizedBox(
            width: 300,
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                Container(
                  height: 56,
                  width: double.infinity,
                  color: Color(
                    0xFF000000 | int.parse(selected().substring(1), radix: 16),
                  ),
                ),
                const SizedBox(height: 8),
                if (presets.isEmpty)
                  Text(selected())
                else ...[
                  Wrap(
                    children: [
                      for (final preset in presets)
                        IconButton(
                          key: ValueKey('water-color-$preset'),
                          tooltip: preset,
                          icon: _colorSwatch(preset),
                          onPressed: () => update(() {
                            setChannels(preset);
                            syncHexField();
                          }),
                        ),
                    ],
                  ),
                  KeyedSubtree(
                    key: const ValueKey('water-color-hex'),
                    child: TextFormField(
                      key: hexField,
                      initialValue: selected(),
                      autocorrect: false,
                      textCapitalization: TextCapitalization.characters,
                      decoration: InputDecoration(
                        labelText: '#RRGGBB',
                        errorText: validHex
                            ? null
                            : t('charge_panel_hex_error'),
                      ),
                      onChanged: (value) => update(() {
                        final trimmed = value.trim();
                        validHex = ChargePanelConfig.rgb.hasMatch(trimmed);
                        if (validHex) setChannels(trimmed);
                      }),
                    ),
                  ),
                ],
                for (var i = 0; i < 3; i++)
                  Row(
                    children: [
                      Text(['R', 'G', 'B'][i]),
                      Expanded(
                        child: Slider(
                          key: ValueKey('rgb-${['R', 'G', 'B'][i]}'),
                          value: channels[i].toDouble(),
                          min: 0,
                          max: 255,
                          divisions: 255,
                          label: channels[i].toString(),
                          onChanged: (v) => update(() {
                            channels[i] = v.round();
                            syncHexField();
                          }),
                        ),
                      ),
                      SizedBox(width: 30, child: Text(channels[i].toString())),
                    ],
                  ),
              ],
            ),
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(context),
              child: Text(t('cancel')),
            ),
            FilledButton(
              key: const ValueKey('apply-rgb'),
              onPressed: validHex
                  ? () => Navigator.pop(context, selected())
                  : null,
              child: Text(t('apply')),
            ),
          ],
        ),
      ),
    );
  }

  Widget _choice(String key, List<String> values, String labelPrefix) =>
      DropdownButtonFormField<String>(
        key: ValueKey('${_config!.layout}-$key'),
        value: p[key] as String,
        isExpanded: true,
        decoration: InputDecoration(
          labelText: t('panel_$key'),
          border: const OutlineInputBorder(),
        ),
        items: [
          for (final v in values)
            DropdownMenuItem(value: v, child: Text(t('$labelPrefix$v'))),
        ],
        onChanged: _saving
            ? null
            : (v) {
                if (v != null) _edit(() => p[key] = v);
              },
      );
  Widget _toggle(String key) => SwitchListTile(
    key: ValueKey('toggle-$key'),
    contentPadding: EdgeInsets.zero,
    title: Text(t('panel_$key')),
    value: p[key] == true,
    onChanged: _saving ? null : (v) => _edit(() => p[key] = v),
  );
  Widget _color(String key) => TextFormField(
    key: ValueKey('color-$key'),
    controller: _controllers[key],
    enabled: !_saving,
    autocorrect: false,
    enableSuggestions: false,
    textCapitalization: TextCapitalization.characters,
    decoration: InputDecoration(
      labelText: t('panel_color_$key'),
      hintText: '#RRGGBB',
      border: const OutlineInputBorder(),
      suffixIcon: IconButton(
        key: ValueKey('rgb-$key'),
        tooltip: 'RGB',
        icon: const Icon(Icons.palette_outlined),
        onPressed: _saving ? null : () => _pickRgb(key),
      ),
      prefixIcon: Padding(
        padding: const EdgeInsets.all(14),
        child: DecoratedBox(
          decoration: BoxDecoration(
            color:
                ChargePanelConfig.rgb.hasMatch(_controllers[key]!.text.trim())
                ? Color(
                    0xFF000000 |
                        int.parse(
                          _controllers[key]!.text.trim().substring(1),
                          radix: 16,
                        ),
                  )
                : Colors.grey,
            shape: BoxShape.circle,
          ),
        ),
      ),
    ),
    validator: (v) => ChargePanelConfig.rgb.hasMatch(v?.trim() ?? '')
        ? null
        : t('charge_panel_hex_error'),
    onChanged: (v) => _edit(() => p[key] = v),
  );

  Widget _colorSwatch(String hex) => CircleAvatar(
    radius: 9,
    backgroundColor: Color(0xFF000000 | int.parse(hex.substring(1), radix: 16)),
  );

  Widget _cameraColor(String key) {
    final current = effects[key]! as String;
    final label = t('panel_color_$key');
    final choices = ChargePanelConfig.cameraColorChoices[key];
    if (choices != null) {
      return DropdownButtonFormField<String>(
        key: ValueKey('effect-color-$key-$current'),
        value: current,
        isExpanded: true,
        decoration: InputDecoration(
          labelText: label,
          border: const OutlineInputBorder(),
        ),
        items: [
          for (final hex in choices)
            DropdownMenuItem(
              value: hex,
              child: Row(
                children: [
                  _colorSwatch(hex),
                  const SizedBox(width: 10),
                  Text(hex),
                ],
              ),
            ),
        ],
        onChanged: _saving
            ? null
            : (hex) {
                if (hex != null) _edit(() => effects[key] = hex);
              },
      );
    }
    return ListTile(
      key: ValueKey('effect-color-$key'),
      contentPadding: EdgeInsets.zero,
      title: Text(label),
      trailing: _colorSwatch(current),
      enabled: !_saving,
      onTap: _saving
          ? null
          : () async {
              final choice = await _showRgbPicker(label, current);
              if (mounted && choice != null) _edit(() => effects[key] = choice);
            },
    );
  }

  List<Widget> _waterPalette() {
    final current = effects['waterLevelColor']! as String;
    final label = t('panel_water_color');
    return [
      ListTile(
        key: const ValueKey('effect-color-waterLevelColor'),
        contentPadding: EdgeInsets.zero,
        title: Text(label),
        trailing: current.isEmpty
            ? Text(t('panel_camera_palette_default'))
            : _colorSwatch(current),
        enabled: !_saving,
        onTap: _saving
            ? null
            : () async {
                final raw = (p['background']! as String).trim();
                final background = ChargePanelConfig.rgb.hasMatch(raw)
                    ? raw
                    : ChargePanelConfig.defaults(_config!.layout)['background']!
                          as String;
                final auto = defaultWaterColor(
                  Color(
                    0xFF000000 | int.parse(background.substring(1), radix: 16),
                  ),
                );
                final autoHex =
                    '#${(auto.toARGB32() & 0xFFFFFF).toRadixString(16).padLeft(6, '0').toUpperCase()}';
                final choice = await _showRgbPicker(
                  label,
                  current.isEmpty ? autoHex : current,
                  presets: const ['#29B6F6', '#26A69A', '#9575CD', '#FFB74D'],
                );
                if (mounted && choice != null) {
                  _edit(() => effects['waterLevelColor'] = choice);
                }
              },
      ),
      if (current.isNotEmpty)
        Align(
          alignment: AlignmentDirectional.centerStart,
          child: TextButton(
            key: const ValueKey('reset-water-color'),
            onPressed: _saving
                ? null
                : () => _edit(() => effects['waterLevelColor'] = ''),
            child: Text(t('panel_water_color_reset')),
          ),
        ),
    ];
  }

  Widget _cameraPalette() {
    final custom = effects['cameraRingsCustomPalette'] == true;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: [
            ChoiceChip(
              key: const ValueKey('camera-palette-default'),
              label: Text(t('panel_camera_palette_default')),
              selected: !custom,
              onSelected: _saving
                  ? null
                  : (_) => _edit(
                      () => effects['cameraRingsCustomPalette'] = false,
                    ),
            ),
            ChoiceChip(
              key: const ValueKey('camera-palette-custom'),
              label: Text(t('panel_camera_palette_custom')),
              selected: custom,
              onSelected: _saving
                  ? null
                  : (_) =>
                        _edit(() => effects['cameraRingsCustomPalette'] = true),
            ),
          ],
        ),
        if (custom) ...[
          const SizedBox(height: 8),
          for (final key in ChargePanelConfig.cameraColorDefaults.keys)
            Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: _cameraColor(key),
            ),
          Align(
            alignment: AlignmentDirectional.centerStart,
            child: TextButton(
              onPressed: _saving
                  ? null
                  : () => _edit(
                      () =>
                          effects.addAll(ChargePanelConfig.cameraColorDefaults),
                    ),
              child: Text(t('panel_camera_palette_reset')),
            ),
          ),
        ],
      ],
    );
  }

  void _palette(String name) {
    final values = switch (name) {
      'light' => [
        '#F4F4F7',
        '#663399',
        '#197438',
        '#00687B',
        '#20212B',
        '#00687B',
      ],
      'amber' => [
        '#000000',
        '#FFB86C',
        '#F1FA8C',
        '#FFB86C',
        '#F8F8F2',
        '#FFB86C',
      ],
      _ => ['#0A0B10', '#BD93F9', '#50FA7B', '#8BE9FD', '#F8F8F2', '#8BE9FD'],
    };
    _edit(() {
      for (var i = 0; i < values.length; i++) {
        p[ChargePanelConfig.colors[i]] = values[i];
      }
      _syncFields();
    });
  }

  Widget _body() {
    if (_failed) {
      return Center(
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
      );
    }
    if (_config == null) {
      return const Center(child: CircularProgressIndicator());
    }
    return SingleChildScrollView(
      keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
      padding: const EdgeInsets.all(16),
      child: Center(
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 560),
          child: Form(
            key: _form,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: [
                    for (final name in ChargePanelConfig.selectableLayouts)
                      ChoiceChip(
                        key: ValueKey('layout-$name'),
                        label: Text(t('panel_layout_$name')),
                        selected: _config!.layout == name,
                        onSelected: _saving ? null : (_) => _select(name),
                      ),
                  ],
                ),
                if (!ChargePanelConfig.selectableLayouts.contains(
                  _config!.layout,
                )) ...[
                  const SizedBox(height: 6),
                  Text(
                    t('panel_legacy_layout_note'),
                    key: const ValueKey('legacy-layout-note'),
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
                ],
                const SizedBox(height: 12),
                RepaintBoundary(
                  key: const ValueKey('panel-preview'),
                  child: ChargePanelPreview(
                    layout: _config!.layout,
                    effects: {
                      ...effects,
                      if (_cameraRingGeometry != null)
                        'cameraRingGeometry': _cameraRingGeometry!,
                    },
                    profile: {
                      ...p,
                      'powerMultiplier': _config!.powerMultiplier,
                      'cellCount': _config!.cellCount,
                    },
                    text: t,
                  ),
                ),
                const SizedBox(height: 8),
                Text(
                  t(
                    effects['waterLevelEnabled'] == true ||
                            effects['cameraRingsEnabled'] == true
                        ? 'panel_effect_preview_note'
                        : 'panel_preview_note',
                  ),
                  style: Theme.of(context).textTheme.bodySmall,
                ),
                const SizedBox(height: 12),
                Text(
                  t('panel_effects'),
                  style: Theme.of(context).textTheme.titleSmall,
                ),
                for (final key in [
                  'waterLevelEnabled',
                  'cameraRingsEnabled',
                ]) ...[
                  SwitchListTile(
                    key: ValueKey('effect-$key'),
                    contentPadding: EdgeInsets.zero,
                    title: Text(t('panel_effect_$key')),
                    value: effects[key] == true,
                    onChanged: _saving
                        ? null
                        : (value) => _edit(() => effects[key] = value),
                  ),
                  if (effects[key] == true)
                    if (key == 'waterLevelEnabled')
                      ..._waterPalette()
                    else
                      _cameraPalette(),
                ],
                _toggle('showPower'),
                _toggle('showStatus'),
                _toggle('showChart'),
                for (final field in [
                  'Current',
                  'Voltage',
                  'Peak',
                  'Average',
                  'Elapsed',
                  'Eta',
                ])
                  _toggle('show$field'),
                if (_config!.layout == 'ring') _toggle('showRing'),
                const SizedBox(height: 12),
                _choice('slot1', ChargePanelConfig.metrics, 'panel_metric_'),
                const SizedBox(height: 12),
                _choice('slot2', ChargePanelConfig.metrics, 'panel_metric_'),
                const SizedBox(height: 12),
                _choice('textSize', [
                  'small',
                  'normal',
                  'large',
                ], 'panel_size_'),
                const SizedBox(height: 12),
                _choice('smoothing', [
                  'instant',
                  '3s',
                  '5s',
                ], 'panel_smoothing_'),
                const SizedBox(height: 18),
                Text(
                  t('panel_palette'),
                  style: Theme.of(context).textTheme.titleMedium,
                ),
                Wrap(
                  spacing: 8,
                  children: [
                    for (final name in ['dracula', 'light', 'amber'])
                      ActionChip(
                        label: Text(t('panel_palette_$name')),
                        onPressed: _saving ? null : () => _palette(name),
                      ),
                  ],
                ),
                const SizedBox(height: 12),
                for (final key in ChargePanelConfig.colors)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 12),
                    child: _color(key),
                  ),
                ExpansionTile(
                  title: Text(t('panel_advanced')),
                  maintainState: true,
                  childrenPadding: const EdgeInsets.only(bottom: 16),
                  children: [
                    Text(
                      t('panel_calibration_note'),
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                    const SizedBox(height: 12),
                    TextFormField(
                      key: const ValueKey('calibration-multiplier'),
                      controller: _multiplier,
                      enabled: !_saving,
                      keyboardType: const TextInputType.numberWithOptions(
                        decimal: true,
                      ),
                      decoration: InputDecoration(
                        labelText: t('panel_multiplier'),
                        border: const OutlineInputBorder(),
                      ),
                      validator: (v) =>
                          ChargePanelConfig.validMultiplier(v ?? '')
                          ? null
                          : t('panel_multiplier_error'),
                      onChanged: (v) =>
                          _edit(() => _config!.powerMultiplier = v),
                    ),
                    const SizedBox(height: 12),
                    DropdownButtonFormField<String>(
                      value: _config!.cellCount,
                      isExpanded: true,
                      decoration: InputDecoration(
                        labelText: t('panel_cells'),
                        border: const OutlineInputBorder(),
                      ),
                      items: [
                        for (final cells in ['unknown', '1', '2', '3', '4'])
                          DropdownMenuItem(
                            value: cells,
                            child: Text(
                              cells == 'unknown' ? t('panel_unknown') : cells,
                            ),
                          ),
                      ],
                      onChanged: _saving
                          ? null
                          : (v) {
                              if (v != null) {
                                _edit(() => _config!.cellCount = v);
                              }
                            },
                    ),
                  ],
                ),
                if (_message != null)
                  Semantics(
                    liveRegion: true,
                    child: Padding(
                      padding: const EdgeInsets.only(bottom: 12),
                      child: Text(
                        t(_message!),
                        style: TextStyle(
                          color: _message == 'charge_panel_saved'
                              ? Theme.of(context).colorScheme.onSurface
                              : Theme.of(context).colorScheme.error,
                        ),
                      ),
                    ),
                  ),
                Wrap(
                  alignment: WrapAlignment.end,
                  spacing: 8,
                  children: [
                    TextButton(
                      onPressed: _saving
                          ? null
                          : () => _edit(() {
                              _config!.profiles[_config!.layout] =
                                  ChargePanelConfig.defaults(_config!.layout);
                              _syncFields();
                            }),
                      child: Text(t('panel_reset_current')),
                    ),
                    FilledButton(
                      key: const ValueKey('save-profile'),
                      onPressed: _saving ? null : _save,
                      child: Text(
                        t(
                          _saving ? 'charge_panel_saving' : 'charge_panel_save',
                        ),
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

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: Text(t('charge_panel_settings'))),
    body: SafeArea(top: false, child: _body()),
  );
}
