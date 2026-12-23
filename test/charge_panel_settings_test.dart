import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:rear_charge/charge_panel_preview.dart';
import 'package:rear_charge/charge_panel_settings_page.dart';
import 'package:rear_charge/l10n/app_localizations.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() {
  testWidgets(
    'rear alignment runs only on tap and updates the preview without an extra save',
    (tester) async {
      const channel = MethodChannel('com.display.switcher/task');
      final messenger = tester.binding.defaultBinaryMessenger;
      final base = <String, int>{
        'width': 904,
        'height': 572,
        'strokeWidth': 5,
        'upperX': 150,
        'upperY': 144,
        'upperRingRadius': 138,
        'lowerX': 147,
        'lowerY': 425,
        'lowerRingRadius': 136,
        'upperLensX': 150,
        'upperLensY': 144,
        'upperLensRadius': 134,
        'lowerLensX': 147,
        'lowerLensY': 425,
        'lowerLensRadius': 133,
      };
      final writes = <Map>[];
      final sessions = <Completer<Map<String, int>?>>[];
      var rearCancels = 0;
      var manualLoads = 0;
      var current = base;
      messenger.setMockMethodCallHandler(channel, (call) async {
        switch (call.method) {
          case 'getChargePanelSettings':
            return {'layout': 'trend', 'cameraRingGeometry': base};
          case 'setRearRingsEnabled':
            expect(call.arguments, {'cameraRingsEnabled': true});
            return true;
          case 'startRearAlignment':
            expect(call.arguments, isNull);
            sessions.add(Completer<Map<String, int>?>());
            return sessions.last.future;
          case 'cancelRearAlignment':
            rearCancels++;
            sessions.last.complete(null);
            return true;
          case 'getCameraAlignment':
            manualLoads++;
            return {
              'model': 'Xiaomi 17 Pro',
              'source': 'calibrated',
              'live': true,
              'width': 904,
              'height': 572,
              'defaults': base,
              'current': current,
            };
          case 'saveCameraAlignment':
            writes.add(call.arguments as Map);
            return true;
          case 'previewCameraAlignment':
          case 'cancelCameraAlignment':
            return true;
        }
        throw MissingPluginException(call.method);
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.binding.setSurfaceSize(const Size(390, 844));
      addTearDown(() => tester.binding.setSurfaceSize(null));
      await tester.pumpWidget(
        const MaterialApp(
          localizationsDelegates: [AppLocalizations.delegate],
          home: ChargePanelSettingsPage(),
        ),
      );
      await tester.pumpAndSettle();
      Future<void> tap(String key) async {
        final finder = find.byKey(ValueKey(key));
        await tester.ensureVisible(finder);
        await tester.pumpAndSettle();
        await tester.tap(finder);
        await tester.pumpAndSettle();
      }

      expect(find.byKey(const ValueKey('camera-alignment')), findsNothing);
      await tap('effect-cameraRingsEnabled');
      expect(sessions, isEmpty);
      await tap('camera-alignment');
      expect(sessions, hasLength(1));
      expect(manualLoads, 0);
      expect(find.byKey(const ValueKey('alignment-use-main')), findsOneWidget);
      current = {...base, 'upperX': 160};
      sessions.single.complete(current);
      await tester.pumpAndSettle();
      expect(writes, isEmpty);
      expect(rearCancels, 0);
      expect(
        tester
            .widget<ChargePanelPreview>(find.byType(ChargePanelPreview))
            .effects['cameraRingGeometry'],
        current,
      );

      // A rear-side cancel returns to the same settings and does not switch
      // to manual adjustment. An explicit switch first ends the rear session.
      await tap('camera-alignment');
      sessions.last.complete(null);
      await tester.pumpAndSettle();
      expect(manualLoads, 0);
      expect(rearCancels, 0);
      await tap('camera-alignment');
      await tap('alignment-use-main');
      expect(rearCancels, 1);
      expect(manualLoads, 1);
      await tap('alignment-X-plus');
      expect(writes, isEmpty);
      await tap('alignment-save');
      expect(writes.single['upperX'], 161);
      expect(writes.single['lowerX'], 148);
      final preview = tester.widget<ChargePanelPreview>(
        find.byType(ChargePanelPreview),
      );
      expect(preview.effects['cameraRingGeometry'], writes.single);
      expect(tester.takeException(), isNull);
    },
  );

  testWidgets(
    'water color is saved and previewed even with an invalid layout draft',
    (tester) async {
      const channel = MethodChannel('com.display.switcher/task');
      final messenger = tester.binding.defaultBinaryMessenger;
      final waterWrites = <Map<String, Object?>>[];
      final layoutWrites = <Map<String, Object?>>[];
      final stored = <String, Object?>{
        'layout': 'trend',
        'trend.background': '#102030',
      };
      messenger.setMockMethodCallHandler(channel, (call) async {
        switch (call.method) {
          case 'getChargePanelSettings':
            return stored;
          case 'setRearWaterEffect':
            final water = Map<String, Object?>.from(call.arguments as Map);
            waterWrites.add(water);
            stored.addAll(water);
            return true;
          case 'setChargePanelSettings':
            final layout = Map<String, Object?>.from(call.arguments as Map);
            layoutWrites.add(layout);
            stored.addAll(layout);
            return true;
        }
        throw MissingPluginException(call.method);
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.binding.setSurfaceSize(const Size(390, 844));
      addTearDown(() => tester.binding.setSurfaceSize(null));
      Future<void> open() async {
        await tester.pumpWidget(
          const MaterialApp(
            localizationsDelegates: [AppLocalizations.delegate],
            home: ChargePanelSettingsPage(),
          ),
        );
        await tester.pumpAndSettle();
      }

      await open();

      Future<void> tap(String key) async {
        final finder = find.byKey(ValueKey(key));
        await tester.ensureVisible(finder);
        await tester.pumpAndSettle();
        await tester.tap(finder);
        await tester.pumpAndSettle();
      }

      const water = 'effect-waterLevelEnabled';
      const color = 'effect-color-waterLevelColor';
      const reset = 'reset-water-color';
      final hex = find.byKey(const ValueKey('water-color-hex'));
      final apply = find.byKey(const ValueKey('apply-rgb'));
      expect(find.byKey(const ValueKey(color)), findsNothing);
      await tap(water);
      expect(waterWrites.single, {
        'waterLevelEnabled': true,
        'waterLevelColor': '',
      });
      await tap('group-colors');
      final background = find.byKey(const ValueKey('color-background'));
      await tester.ensureVisible(background);
      await tester.pumpAndSettle();
      await tester.enterText(background, '#AB9');
      await tester.pumpAndSettle();
      await tap('layout-ring');
      await tap(color);
      await tap('water-color-#29B6F6');
      expect(find.text('#29B6F6'), findsOneWidget);
      await tester.enterText(hex, '#AB9');
      await tester.pumpAndSettle();
      expect(tester.widget<FilledButton>(apply).onPressed, isNull);
      await tester.enterText(hex, '#645aff');
      await tester.pumpAndSettle();
      await tap('apply-rgb');
      expect(waterWrites.last, {
        'waterLevelEnabled': true,
        'waterLevelColor': '#645AFF',
      });
      expect(layoutWrites, isEmpty);
      expect(
        tester
            .widget<ChargePanelPreview>(find.byType(ChargePanelPreview))
            .effects['waterLevelColor'],
        '#645AFF',
      );
      await tester.pumpWidget(const SizedBox());
      await tester.pumpAndSettle();
      await open();
      await tap('group-colors');
      expect(
        tester.widget<TextFormField>(background).controller!.text,
        '#102030',
      );
      expect(find.byKey(const ValueKey(reset)), findsOneWidget);

      await tap(water);
      expect(find.byKey(const ValueKey(color)), findsNothing);
      expect(waterWrites.last, {
        'waterLevelEnabled': false,
        'waterLevelColor': '#645AFF',
      });
      await tap(water);
      await tap(reset);
      expect(waterWrites.last, {
        'waterLevelEnabled': true,
        'waterLevelColor': '',
      });
      expect(layoutWrites, isEmpty);
      expect(tester.takeException(), isNull);
    },
  );

  testWidgets(
    'presets keep independent drafts and only commit valid settings',
    (tester) async {
      const channel = MethodChannel('com.display.switcher/task');
      final messenger = tester.binding.defaultBinaryMessenger;
      final writes = <Map<String, Object?>>[];
      SharedPreferences.setMockInitialValues({
        'charging_animation_enabled': false,
      });
      messenger.setMockMethodCallHandler(channel, (call) async {
        switch (call.method) {
          case 'getChargePanelSettings':
            return {
              'showPower': true,
              'showLevel': true,
              'showTemperature': false,
              'background': '#112233',
              'powerColor': '#ABCDEF',
              'levelColor': '#50FA7B',
              'temperatureColor': '#8BE9FD',
            };
          case 'setChargePanelSettings':
            writes.add(Map<String, Object?>.from(call.arguments as Map));
            if (writes.length == 1) {
              throw PlatformException(code: 'SAVE_FAILED');
            }
            return true;
          case 'getShizukuInfo':
            return 'ready';
          case 'getCurrentRearDpi':
            return 450;
          case 'getDisplayRotation':
            return 0;
          default:
            return true;
        }
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.binding.setSurfaceSize(const Size(390, 844));
      addTearDown(() => tester.binding.setSurfaceSize(null));
      Future<void> tap(Finder finder) async {
        await tester.ensureVisible(finder);
        await tester.pumpAndSettle();
        await tester.tap(finder);
        await tester.pumpAndSettle();
      }

      Future<void> background(String value) async {
        final finder = find.byKey(const ValueKey('color-background'));
        await tester.ensureVisible(finder);
        await tester.enterText(finder, value);
        await tester.pumpAndSettle();
      }

      await tester.pumpWidget(
        const MaterialApp(
          localizationsDelegates: [AppLocalizations.delegate],
          home: ChargePanelSettingsPage(),
        ),
      );
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('layout-classic')), findsNothing);
      expect(find.byKey(const ValueKey('legacy-layout-note')), findsOneWidget);
      await tap(find.byKey(const ValueKey('group-colors')));
      final bg = find.byKey(const ValueKey('color-background'));
      expect(tester.widget<TextFormField>(bg).controller!.text, '#112233');
      await background('#102030');
      await tap(find.byKey(const ValueKey('layout-trend')));
      await background('#203040');
      await tap(find.byKey(const ValueKey('layout-ring')));
      await background('#304050');
      await tap(find.byKey(const ValueKey('rgb-powerColor')));
      await tester.drag(
        find.byKey(const ValueKey('rgb-R')),
        const Offset(1000, 0),
      );
      await tester.pumpAndSettle();
      await tester.drag(
        find.byKey(const ValueKey('rgb-G')),
        const Offset(-1000, 0),
      );
      await tester.pumpAndSettle();
      await tap(find.byKey(const ValueKey('apply-rgb')));
      expect(writes, isEmpty, reason: 'The RGB picker only changes the draft');
      await tap(find.byKey(const ValueKey('layout-trend')));
      expect(tester.widget<TextFormField>(bg).controller!.text, '#203040');
      expect(find.byKey(const ValueKey('legacy-layout-note')), findsNothing);
      expect(writes, isEmpty);
      await tap(find.byKey(const ValueKey('layout-ring')));
      await background('#bad');
      await tap(find.byKey(const ValueKey('save-profile')));
      expect(writes, isEmpty, reason: 'Invalid colors cannot be persisted');
      await background('#abcdef');
      await tap(find.byKey(const ValueKey('save-profile')));
      expect(writes.length, 1);
      expect(
        find.text('Could not save charging page settings.'),
        findsOneWidget,
      );
      expect(writes.single['layout'], 'ring');
      expect(writes.single['classic.background'], '#102030');
      expect(writes.single['trend.background'], '#203040');
      expect(writes.single['ring.background'], '#ABCDEF');
      expect(writes.single['ring.powerColor'], '#FF00EF');
      expect(
        writes.single['classic.slot2'],
        'none',
        reason: 'Legacy hidden temperature migrates',
      );
      await tap(find.byKey(const ValueKey('save-profile')));
      expect(writes.length, 2);
      expect(
        writes[1],
        writes[0],
        reason: 'A failed write retains every draft',
      );
      expect(find.text('Charging page settings saved.'), findsOneWidget);

      final water = find.byKey(const ValueKey('effect-waterLevelEnabled'));
      final camera = find.byKey(const ValueKey('effect-cameraRingsEnabled'));
      expect(tester.widget<SwitchListTile>(water).value, isFalse);
      expect(tester.widget<SwitchListTile>(camera).value, isFalse);
      await tap(water);
      await tap(camera);
      expect(tester.widget<SwitchListTile>(water).value, isTrue);
      expect(tester.widget<SwitchListTile>(camera).value, isTrue);
      expect(find.byKey(const ValueKey('save-profile')), findsNothing);
      await background('#123456');
      await tap(find.byKey(const ValueKey('save-profile')));
      expect(writes.length, 3);
      expect(
        writes.last.keys.where(
          (k) => k.startsWith('waterLevel') || k.startsWith('cameraRing'),
        ),
        isEmpty,
      );
      expect(writes.last['ring.background'], '#123456');
      expect(writes.last['ring.powerColor'], '#FF00EF');
      expect(tester.takeException(), isNull);
    },
  );

  testWidgets(
    'two closed groups retain controls and drafts on a narrow screen',
    (tester) async {
      const channel = MethodChannel('com.display.switcher/task');
      final messenger = tester.binding.defaultBinaryMessenger;
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'getChargePanelSettings') return {'layout': 'trend'};
        throw MissingPluginException(call.method);
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.binding.setSurfaceSize(const Size(320, 640));
      addTearDown(() => tester.binding.setSurfaceSize(null));
      await tester.pumpWidget(
        const MaterialApp(
          localizationsDelegates: [AppLocalizations.delegate],
          home: ChargePanelSettingsPage(),
        ),
      );
      await tester.pumpAndSettle();
      Finder item(String key) => find.byKey(ValueKey(key));
      Future<void> tap(String key) async {
        await tester.ensureVisible(item(key));
        await tester.pumpAndSettle();
        await tester.tap(item(key));
        await tester.pumpAndSettle();
      }

      expect(item('group-content'), findsOneWidget);
      expect(item('group-colors'), findsOneWidget);
      expect(item('trend-textSize'), findsNothing);
      expect(item('color-background'), findsNothing);
      await tap('group-content');
      for (final name in ['slot1', 'slot2', 'textSize', 'smoothing']) {
        expect(item('trend-$name'), findsOneWidget);
      }
      expect(item('calibration-multiplier'), findsOneWidget);
      await tap('toggle-showEta');
      await tap('group-colors');
      expect(item('trend-textSize'), findsNothing);
      expect(item('color-background'), findsOneWidget);
      await tap('group-content');
      expect(
        tester.widget<CheckboxListTile>(item('toggle-showEta')).value,
        isFalse,
      );
      await tap('undo-profile');
      expect(
        tester.widget<CheckboxListTile>(item('toggle-showEta')).value,
        isTrue,
      );
      await tap('group-content');
      expect(item('trend-textSize'), findsNothing);
      expect(item('save-profile'), findsNothing);
      expect(tester.takeException(), isNull);
    },
  );

  testWidgets(
    'ring apply and reset persist without saving an invalid layout, undo leaves effects alone',
    (tester) async {
      const channel = MethodChannel('com.display.switcher/task');
      final messenger = tester.binding.defaultBinaryMessenger;
      final stored = <String, Object?>{
        'layout': 'trend',
        'trend.background': '#102030',
        'waterLevelColor': '#645AFF',
        'waterLevelEnabled': true,
      };
      final ringWrites = <Map<String, Object?>>[];
      final layoutWrites = <Map<String, Object?>>[];
      var refuseSwitch = true;
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'getChargePanelSettings') return stored;
        final args = Map<String, Object?>.from(call.arguments as Map);
        switch (call.method) {
          case 'setRearRingsEnabled':
            expect(args.keys, ['cameraRingsEnabled']);
            if (refuseSwitch) {
              refuseSwitch = false;
              return false;
            }
            break;
          case 'setRearRingPalette':
            ringWrites.add(args);
            break;
          case 'setChargePanelSettings':
            layoutWrites.add(args);
            break;
          default:
            throw MissingPluginException(call.method);
        }
        stored.addAll(args);
        return true;
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.binding.setSurfaceSize(const Size(390, 844));
      addTearDown(() => tester.binding.setSurfaceSize(null));
      Finder item(String key) => find.byKey(ValueKey(key));
      Future<void> tap(String key) async {
        await tester.ensureVisible(item(key));
        await tester.pumpAndSettle();
        await tester.tap(item(key));
        await tester.pumpAndSettle();
      }

      Future<void> open() async {
        await tester.pumpWidget(const SizedBox());
        await tester.pumpAndSettle();
        await tester.pumpWidget(
          const MaterialApp(
            localizationsDelegates: [AppLocalizations.delegate],
            home: ChargePanelSettingsPage(),
          ),
        );
        await tester.pumpAndSettle();
      }

      ChargePanelPreview preview() =>
          tester.widget<ChargePanelPreview>(find.byType(ChargePanelPreview));
      await open();
      await tap('effect-cameraRingsEnabled');
      expect(item('camera-palette'), findsNothing);
      await tester.pump(const Duration(seconds: 3));
      await tester.pumpAndSettle();
      await tap('effect-cameraRingsEnabled');
      expect(item('camera-palette'), findsOneWidget);
      expect(item('save-profile'), findsNothing);
      await tap('group-colors');
      await tester.ensureVisible(item('color-background'));
      await tester.enterText(item('color-background'), '#BAD');
      await tester.pumpAndSettle();
      await tap('camera-palette');
      await tap('ring-part-cameraRingBatteryLow');
      await tap('ring-shade-#FF4278');
      expect(ringWrites, isEmpty);
      await tap('ring-palette-apply');
      expect(ringWrites.single.length, 8);
      expect(ringWrites.single['cameraRingsCustomPalette'], true);
      expect(ringWrites.single['cameraRingBatteryLow'], '#FF4278');
      expect(layoutWrites, isEmpty);
      expect(preview().effects['cameraRingBatteryLow'], '#FF4278');
      expect(preview().profile['background'], '#BAD');
      await tap('undo-profile');
      expect(preview().profile['background'], '#102030');
      expect(preview().effects['cameraRingBatteryLow'], '#FF4278');
      await open();
      expect(preview().effects['cameraRingBatteryLow'], '#FF4278');
      await tap('camera-palette');
      await tap('ring-palette-reset');
      await tap('ring-palette-close');
      expect(ringWrites.length, 1);
      expect(preview().effects['cameraRingsCustomPalette'], true);
      await tap('camera-palette');
      await tap('ring-palette-reset');
      await tap('ring-palette-apply');
      expect(ringWrites.length, 2);
      expect(stored['cameraRingsCustomPalette'], false);
      expect(stored['cameraRingBatteryLow'], '#FF6B66');
      await tap('layout-ring');
      await tap('save-profile');
      expect(
        layoutWrites.single.keys.where(
          (k) => k.startsWith('cameraRing') || k.startsWith('waterLevel'),
        ),
        isEmpty,
      );
      await open();
      expect(preview().layout, 'ring');
      expect(preview().effects['waterLevelColor'], '#645AFF');
      expect(preview().effects['cameraRingsEnabled'], true);
      expect(preview().effects['cameraRingsCustomPalette'], false);
      expect(tester.takeException(), isNull);
    },
  );
}
