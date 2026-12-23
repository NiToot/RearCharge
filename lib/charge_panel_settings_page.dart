import 'dart:async';

import 'package:flutter/foundation.dart' show mapEquals;
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'camera_alignment_page.dart';
import 'camera_ring_palette_sheet.dart';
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

enum _Group { content, colors }

class _ChargePanelSettingsPageState extends State<ChargePanelSettingsPage> {
  static const _platform = MethodChannel('com.display.switcher/task');
  final _form = GlobalKey<FormState>();
  final _multiplier = TextEditingController(text: '1.00');
  final _controllers = {
    for (final key in ChargePanelConfig.colors) key: TextEditingController(),
  };
  ChargePanelConfig? _config;
  Object? _cameraRingGeometry;
  _Group? _expanded;
  late Map<String, Object> _savedLayout;
  bool _failed = false;
  bool _saving = false;
  String? _message;
  String? _notice;
  Timer? _noticeTimer;
  String t(String key) => AppLocalizations.of(context).translate(key);
  Map<String, Object> get p => _config!.active;
  Map<String, Object> get effects => _config!.effects;

  Map<String, Object> get _previewEffects => {
    ...effects,
    if (_cameraRingGeometry != null) 'cameraRingGeometry': _cameraRingGeometry!,
  };
  Map<String, Object> get _previewProfile => {
    ...p,
    'powerMultiplier': _config!.powerMultiplier,
    'cellCount': _config!.cellCount,
  };

  // The two effects and lens geometry have their own save actions. Layout
  // drafts (including undo) must never write back an earlier effect value.
  Map<String, Object> get _layoutValues => _config!.toMap()
    ..removeWhere(
      (key, _) => ChargePanelConfig.effectDefaults.containsKey(key),
    );

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _noticeTimer?.cancel();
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
        _savedLayout = _layoutValues;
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

  void _undo() {
    FocusScope.of(context).unfocus();
    _edit(() {
      _config = ChargePanelConfig.fromMap({..._savedLayout, ...effects});
      _multiplier.text = _config!.powerMultiplier;
      _syncFields();
    });
  }

  Future<void> _save() async {
    if (_saving) return;
    FocusScope.of(context).unfocus();
    if (!ChargePanelConfig.validMultiplier(_config!.powerMultiplier)) {
      setState(() {
        _expanded = _Group.content;
        _message = 'panel_multiplier_error';
      });
      _form.currentState?.validate();
      return;
    }
    final invalid = _config!.invalidProfile;
    if (invalid != null) {
      _select(invalid);
      final hasData = ChargePanelConfig.hasData(invalid, p);
      setState(() {
        _expanded = hasData ? _Group.colors : _Group.content;
        _message = hasData
            ? 'charge_panel_hex_error'
            : 'charge_panel_choose_item';
      });
      _form.currentState?.validate();
      return;
    }
    final layoutValues = _layoutValues;
    setState(() {
      _saving = true;
      _message = null;
    });
    var saved = false;
    try {
      saved =
          await _platform.invokeMethod<bool>(
            'setChargePanelSettings',
            layoutValues,
          ) ==
          true;
    } catch (_) {}
    if (!mounted) return;
    setState(() {
      _saving = false;
      _message = saved ? 'charge_panel_saved' : 'charge_panel_save_failed';
      if (saved) {
        _savedLayout = layoutValues;
        _config = ChargePanelConfig.fromMap({...layoutValues, ...effects});
        _syncFields();
      }
    });
  }

  void _notify(String key) {
    _noticeTimer?.cancel();
    setState(() => _notice = key);
    _noticeTimer = Timer(const Duration(seconds: 2), () {
      setState(() => _notice = null);
    });
  }

  Future<void> _saveEffect(
    String method,
    Map<String, Object> values, {
    String? confirmation,
  }) async {
    if (!mounted || _saving) return;
    setState(() => _saving = true);
    var saved = false;
    try {
      saved = await _platform.invokeMethod<bool>(method, values) == true;
    } catch (_) {
      // Leave both the last applied effect and the layout draft intact.
    }
    if (!mounted) return;
    setState(() {
      _saving = false;
      if (saved) effects.addAll(values);
    });
    if (!saved) {
      _notify('charge_panel_save_failed');
    } else if (confirmation != null) {
      _notify(confirmation);
    }
  }

  Future<void> _saveWaterEffect({bool? enabled, String? color}) {
    if (!mounted) return Future.value();
    return _saveEffect('setRearWaterEffect', {
      'waterLevelEnabled': enabled ?? effects['waterLevelEnabled']!,
      'waterLevelColor': color ?? effects['waterLevelColor']!,
    }, confirmation: color == null ? null : 'panel_water_saved');
  }

  Future<void> _editRingPalette() async {
    FocusScope.of(context).unfocus();
    final saved = await showCameraRingPaletteSheet(
      context,
      layout: _config!.layout,
      profile: _previewProfile,
      effects: _previewEffects,
    );
    if (!mounted || saved == null) return;
    setState(() => effects.addAll(saved));
    _notify(
      saved['cameraRingsCustomPalette'] == true
          ? 'panel_palette_saved'
          : 'panel_palette_restored',
    );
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
          scrollable: true,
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
          contentPadding: const EdgeInsets.symmetric(
            horizontal: 12,
            vertical: 14,
          ),
          border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
        ),
        items: [
          for (final v in values)
            DropdownMenuItem(
              value: v,
              child: Text(t('$labelPrefix$v'), overflow: TextOverflow.ellipsis),
            ),
        ],
        onChanged: _saving
            ? null
            : (v) {
                if (v != null) _edit(() => p[key] = v);
              },
      );
  Widget _toggle(String key) => CheckboxListTile(
    controlAffinity: ListTileControlAffinity.leading,
    dense: true,
    visualDensity: const VisualDensity(horizontal: -3),
    key: ValueKey('toggle-$key'),
    contentPadding: EdgeInsets.zero,
    title: Text(t('panel_$key'), style: Theme.of(context).textTheme.bodyMedium),
    value: p[key] == true,
    onChanged: _saving ? null : (v) => _edit(() => p[key] = v == true),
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
    autovalidateMode: _message == 'charge_panel_hex_error'
        ? AutovalidateMode.always
        : AutovalidateMode.onUserInteraction,
    validator: (v) => ChargePanelConfig.rgb.hasMatch(v?.trim() ?? '')
        ? null
        : t('charge_panel_hex_error'),
    onChanged: (v) => _edit(() => p[key] = v),
  );

  Widget _colorSwatch(String hex) => CircleAvatar(
    radius: 9,
    backgroundColor: Color(0xFF000000 | int.parse(hex.substring(1), radix: 16)),
  );

  List<Widget> _waterPalette() {
    final current = effects['waterLevelColor']! as String;
    final label = t('panel_water_color');
    return [
      ListTile(
        key: const ValueKey('effect-color-waterLevelColor'),
        contentPadding: const EdgeInsets.symmetric(horizontal: 16),
        leading: const Icon(Icons.colorize_outlined),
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
                if (choice != null) await _saveWaterEffect(color: choice);
              },
      ),
      if (current.isNotEmpty)
        Align(
          alignment: AlignmentDirectional.centerEnd,
          child: TextButton(
            key: const ValueKey('reset-water-color'),
            onPressed: _saving ? null : () => _saveWaterEffect(color: ''),
            child: Text(t('panel_water_color_reset')),
          ),
        ),
    ];
  }

  Future<void> _alignCameras() async {
    FocusScope.of(context).unfocus();
    final geometry = await Navigator.of(context).push<Map<String, int>>(
      MaterialPageRoute(
        builder: (_) => CameraAlignmentPage(
          settings: {
            ...p,
            ...effects,
            'layout': _config!.layout,
            'powerMultiplier': _config!.powerMultiplier,
            'cellCount': _config!.cellCount,
          },
        ),
      ),
    );
    if (!mounted || geometry == null) return;
    _edit(() => _cameraRingGeometry = geometry);
    _notify('panel_alignment_saved');
  }

  Widget _sectionLabel(String key) => Padding(
    padding: const EdgeInsets.fromLTRB(4, 16, 4, 8),
    child: Text(
      t(key),
      style: Theme.of(context).textTheme.labelLarge?.copyWith(
        color: Theme.of(context).colorScheme.primary,
      ),
    ),
  );

  Widget _block(List<Widget> rows) {
    final colors = Theme.of(context).colorScheme;
    return Material(
      color: colors.brightness == Brightness.dark
          ? const Color(0xFF181922)
          : colors.surfaceContainerLow,
      borderRadius: BorderRadius.circular(20),
      clipBehavior: Clip.antiAlias,
      child: ListTileTheme(
        iconColor: colors.primary,
        minLeadingWidth: 20,
        horizontalTitleGap: 12,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            for (var i = 0; i < rows.length; i++) ...[
              if (i > 0)
                Divider(
                  height: 1,
                  color: colors.outlineVariant.withValues(alpha: .55),
                ),
              rows[i],
            ],
          ],
        ),
      ),
    );
  }

  Widget _optionRow({
    required String key,
    required IconData icon,
    required String title,
    required VoidCallback onTap,
    String? summary,
    List<String> swatches = const [],
    bool? expanded,
  }) {
    final theme = Theme.of(context);
    final accent = theme.colorScheme.primary;
    final detail = expanded == true
        ? accent
        : theme.colorScheme.onSurfaceVariant;
    return Semantics(
      expanded: expanded,
      button: true,
      child: InkWell(
        key: ValueKey(key),
        onTap: _saving ? null : onTap,
        child: ConstrainedBox(
          constraints: const BoxConstraints(minHeight: 58),
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
            child: Row(
              children: [
                Icon(icon, color: accent, size: 21),
                const SizedBox(width: 12),
                Expanded(
                  child: Wrap(
                    alignment: WrapAlignment.spaceBetween,
                    crossAxisAlignment: WrapCrossAlignment.center,
                    spacing: 8,
                    runSpacing: 4,
                    children: [
                      Text(title, style: theme.textTheme.titleMedium),
                      if (summary != null)
                        Wrap(
                          spacing: 7,
                          runSpacing: 3,
                          crossAxisAlignment: WrapCrossAlignment.center,
                          children: [
                            if (swatches.isNotEmpty)
                              Row(
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  for (final color in swatches)
                                    SizedBox(
                                      width: 14,
                                      height: 14,
                                      child: _colorSwatch(color),
                                    ),
                                ],
                              ),
                            Text(
                              summary,
                              style: theme.textTheme.bodySmall?.copyWith(
                                color: detail,
                              ),
                            ),
                          ],
                        ),
                    ],
                  ),
                ),
                const SizedBox(width: 6),
                Icon(
                  expanded == null
                      ? Icons.chevron_right
                      : expanded
                      ? Icons.expand_less
                      : Icons.expand_more,
                  size: 21,
                  color: detail,
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }

  Widget _effects() {
    final custom = effects['cameraRingsCustomPalette'] == true;
    final ringColors = custom ? effects : ChargePanelConfig.cameraColorDefaults;
    return _block([
      SwitchListTile(
        key: const ValueKey('effect-waterLevelEnabled'),
        secondary: const Icon(Icons.water_drop_outlined),
        title: Text(t('panel_effect_waterLevelEnabled')),
        value: effects['waterLevelEnabled'] == true,
        onChanged: _saving ? null : (v) => _saveWaterEffect(enabled: v),
      ),
      if (effects['waterLevelEnabled'] == true)
        Column(children: _waterPalette()),
      SwitchListTile(
        key: const ValueKey('effect-cameraRingsEnabled'),
        secondary: const Icon(Icons.camera_outlined),
        title: Text(t('panel_effect_cameraRingsEnabled')),
        value: effects['cameraRingsEnabled'] == true,
        onChanged: _saving
            ? null
            : (v) =>
                  _saveEffect('setRearRingsEnabled', {'cameraRingsEnabled': v}),
      ),
      if (effects['cameraRingsEnabled'] == true) ...[
        _optionRow(
          key: 'camera-palette',
          icon: Icons.palette_outlined,
          title: t('panel_ring_palette'),
          summary: t(custom ? 'panel_custom' : 'panel_default'),
          swatches: [
            for (final k in [
              'cameraRingBatteryFull',
              'cameraRingTempCool',
              'cameraRingPower',
            ])
              ringColors[k]! as String,
          ],
          onTap: _editRingPalette,
        ),
        _optionRow(
          key: 'camera-alignment',
          icon: Icons.center_focus_strong_outlined,
          title: t('panel_camera_alignment'),
          onTap: _alignCameras,
        ),
      ],
    ]);
  }

  static const _palettes = {
    'dracula': [
      '#0A0B10',
      '#BD93F9',
      '#50FA7B',
      '#8BE9FD',
      '#F8F8F2',
      '#8BE9FD',
    ],
    'light': ['#F4F4F7', '#663399', '#197438', '#00687B', '#20212B', '#00687B'],
    'amber': ['#000000', '#FFB86C', '#F1FA8C', '#FFB86C', '#F8F8F2', '#FFB86C'],
  };

  String? get _preset {
    final colors = ChargePanelConfig.colors;
    for (final entry in _palettes.entries) {
      if (colors.asMap().entries.every(
        (e) =>
            (p[e.value] as String).trim().toUpperCase() == entry.value[e.key],
      )) {
        return entry.key;
      }
    }
    return null;
  }

  void _palette(String name) {
    final values = _palettes[name]!;
    _edit(() {
      for (var i = 0; i < values.length; i++) {
        p[ChargePanelConfig.colors[i]] = values[i];
      }
      _syncFields();
    });
  }

  Widget _fold(
    _Group group,
    IconData icon,
    String title,
    String summary,
    Widget Function() content, {
    List<String> swatches = const [],
  }) {
    final open = _expanded == group;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _optionRow(
          key: 'group-${group.name}',
          icon: icon,
          title: t(title),
          summary: summary,
          swatches: swatches,
          expanded: open,
          onTap: () {
            FocusScope.of(context).unfocus();
            setState(() => _expanded = open ? null : group);
          },
        ),
        if (open)
          Padding(
            padding: const EdgeInsets.fromLTRB(14, 4, 14, 12),
            child: content(),
          ),
      ],
    );
  }

  Widget _columns(List<Widget> children, {double runSpacing = 0}) {
    return LayoutBuilder(
      builder: (context, box) {
        const gap = 10.0;
        final minWidth =
            (AppLocalizations.of(context).languageCode == 'zh' ? 138 : 172) *
            MediaQuery.textScalerOf(context).scale(14) /
            14;
        final width = box.maxWidth >= 2 * minWidth + gap
            ? (box.maxWidth - gap) / 2
            : box.maxWidth;
        return Wrap(
          spacing: gap,
          runSpacing: runSpacing,
          children: [
            for (final child in children) SizedBox(width: width, child: child),
          ],
        );
      },
    );
  }

  Widget _displayContent() => Column(
    crossAxisAlignment: CrossAxisAlignment.stretch,
    children: [
      _columns([
        _choice('slot1', ChargePanelConfig.metrics, 'panel_metric_'),
        _choice('slot2', ChargePanelConfig.metrics, 'panel_metric_'),
        _choice('textSize', ['small', 'normal', 'large'], 'panel_size_'),
        _choice('smoothing', ['instant', '3s', '5s'], 'panel_smoothing_'),
      ], runSpacing: 14),
      const SizedBox(height: 10),
      _columns([
        for (final field in [
          'Power',
          'Status',
          'Chart',
          'Current',
          'Voltage',
          'Peak',
          'Average',
          'Elapsed',
          'Eta',
        ])
          _toggle('show$field'),
        if (_config!.layout == 'ring') _toggle('showRing'),
      ]),
      const Divider(),
      Text(t('panel_advanced'), style: Theme.of(context).textTheme.titleSmall),
      const SizedBox(height: 6),
      Text(
        t('panel_calibration_note'),
        style: Theme.of(context).textTheme.bodySmall,
      ),
      const SizedBox(height: 14),
      _columns([
        TextFormField(
          key: const ValueKey('calibration-multiplier'),
          controller: _multiplier,
          enabled: !_saving,
          keyboardType: const TextInputType.numberWithOptions(decimal: true),
          decoration: InputDecoration(
            labelText: t('panel_multiplier'),
            border: const OutlineInputBorder(),
          ),
          autovalidateMode: _message == 'panel_multiplier_error'
              ? AutovalidateMode.always
              : AutovalidateMode.onUserInteraction,
          validator: (v) => ChargePanelConfig.validMultiplier(v ?? '')
              ? null
              : t('panel_multiplier_error'),
          onChanged: (v) => _edit(() => _config!.powerMultiplier = v),
        ),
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
                child: Text(cells == 'unknown' ? t('panel_unknown') : cells),
              ),
          ],
          onChanged: _saving
              ? null
              : (v) {
                  if (v != null) _edit(() => _config!.cellCount = v);
                },
        ),
      ], runSpacing: 12),
    ],
  );

  Widget _pageColors() {
    final preset = _preset;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Wrap(
          spacing: 8,
          runSpacing: 4,
          children: [
            for (final name in _palettes.keys)
              ChoiceChip(
                selected: name == preset,
                label: Text(t('panel_palette_$name')),
                onSelected: _saving ? null : (_) => _palette(name),
              ),
          ],
        ),
        const SizedBox(height: 14),
        for (final key in ChargePanelConfig.colors)
          Padding(
            padding: const EdgeInsets.only(bottom: 12),
            child: _color(key),
          ),
      ],
    );
  }

  Widget _appearance() {
    final preset = _preset;
    return _block([
      _fold(
        _Group.content,
        Icons.grid_view_outlined,
        'panel_display_content',
        [
          'slot1',
          'slot2',
        ].map((key) => t('panel_metric_${p[key]}')).join(' · '),
        _displayContent,
      ),
      _fold(
        _Group.colors,
        Icons.palette_outlined,
        'panel_page_colors',
        t(preset == null ? 'panel_custom' : 'panel_palette_$preset'),
        _pageColors,
        swatches: [
          for (final k in ['powerColor', 'levelColor', 'temperatureColor'])
            if (ChargePanelConfig.rgb.hasMatch(p[k]! as String))
              p[k]! as String,
        ],
      ),
    ]);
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
    final dirty = !mapEquals(_layoutValues, _savedLayout);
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
                    effects: _previewEffects,
                    profile: _previewProfile,
                    text: t,
                  ),
                ),
                const SizedBox(height: 6),
                Text(
                  t('panel_preview_note'),
                  style: Theme.of(context).textTheme.bodySmall,
                  textAlign: TextAlign.center,
                ),
                _sectionLabel('panel_effects'),
                _effects(),
                _sectionLabel('panel_display_section'),
                _appearance(),
                const SizedBox(height: 12),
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
                if (dirty)
                  Wrap(
                    alignment: WrapAlignment.end,
                    spacing: 8,
                    children: [
                      TextButton(
                        key: const ValueKey('undo-profile'),
                        onPressed: _saving ? null : _undo,
                        child: Text(t('panel_undo')),
                      ),
                      FilledButton(
                        key: const ValueKey('save-profile'),
                        onPressed: _saving ? null : _save,
                        child: Text(
                          t(
                            _saving
                                ? 'charge_panel_saving'
                                : 'panel_save_layout',
                          ),
                        ),
                      ),
                    ],
                  ),
                if (_expanded != null)
                  Align(
                    alignment: AlignmentDirectional.centerEnd,
                    child: TextButton(
                      onPressed: _saving
                          ? null
                          : () => _edit(() {
                              _config!.profiles[_config!.layout] =
                                  ChargePanelConfig.defaults(_config!.layout);
                              _syncFields();
                            }),
                      child: Text(t('panel_reset_current')),
                    ),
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
    body: SafeArea(
      top: false,
      child: Stack(
        alignment: Alignment.topCenter,
        children: [
          SizedBox.expand(child: _body()),
          if (_notice != null)
            IgnorePointer(
              child: Semantics(
                liveRegion: true,
                child: Material(
                  elevation: 3,
                  color: Theme.of(context).colorScheme.inverseSurface,
                  borderRadius: BorderRadius.circular(22),
                  child: Padding(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 18,
                      vertical: 10,
                    ),
                    child: Text(
                      t(_notice!),
                      style: TextStyle(
                        color: Theme.of(context).colorScheme.onInverseSurface,
                      ),
                    ),
                  ),
                ),
              ),
            ),
        ],
      ),
    ),
  );
}
