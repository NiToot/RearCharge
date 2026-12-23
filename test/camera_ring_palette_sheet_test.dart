import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:rear_charge/camera_ring_palette_sheet.dart';
import 'package:rear_charge/charge_panel_config.dart';
import 'package:rear_charge/charge_panel_preview.dart';
import 'package:rear_charge/l10n/app_localizations.dart';

void main() {
  const channel = MethodChannel('com.display.switcher/task');
  const defaults = ChargePanelConfig.cameraColorDefaults;
  Finder key(String name) => find.byKey(ValueKey(name));

  Future<void> tap(WidgetTester tester, String name) async {
    final target = key(name);
    await tester.ensureVisible(target);
    await tester.pumpAndSettle();
    await tester.tap(target);
    await tester.pumpAndSettle();
  }

  Future<void> launch(
    WidgetTester tester,
    List<Map<String, Object>> writes, {
    bool failFirst = false,
  }) async {
    final effects = Map.of(ChargePanelConfig.effectDefaults)
      ..['cameraRingsEnabled'] = true
      ..['waterLevelEnabled'] = true
      ..['waterLevelColor'] = '#123456';
    final messenger = tester.binding.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(channel, (call) async {
      expect(call.method, 'setRearRingPalette');
      writes.add(Map<String, Object>.from(call.arguments as Map));
      if (failFirst && writes.length == 1) {
        throw PlatformException(code: 'test');
      }
      return true;
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(
      MaterialApp(
        localizationsDelegates: const [AppLocalizations.delegate],
        home: Builder(
          builder: (context) => Scaffold(
            body: TextButton(
              key: const ValueKey('open-palette'),
              onPressed: () async {
                final saved = await showCameraRingPaletteSheet(
                  context,
                  layout: 'trend',
                  profile: const {'background': '#AB9', 'showPower': false},
                  effects: effects,
                );
                if (saved != null) effects.addAll(saved);
              },
              child: const Text('Open'),
            ),
          ),
        ),
      ),
    );
    await tap(tester, 'open-palette');
  }

  testWidgets(
    'palette independently applies, cancels and restores all seven colors',
    (tester) async {
      final writes = <Map<String, Object>>[];
      await tester.binding.setSurfaceSize(const Size(392, 844));
      addTearDown(() => tester.binding.setSurfaceSize(null));
      await launch(tester, writes);
      ChargePanelPreview preview() =>
          tester.widget<ChargePanelPreview>(key('ring-palette-preview'));
      expect(preview().sample?.level, 50);
      await tap(tester, 'ring-part-cameraRingBatteryLow');
      expect(preview().sample?.level, 12);
      await tester.enterText(key('ring-color-hex'), '#AB9');
      await tester.pumpAndSettle();
      expect(
        tester.widget<FilledButton>(key('ring-palette-apply')).onPressed,
        isNull,
      );
      await tester.enterText(key('ring-color-hex'), '#aabbcc');
      await tester.pumpAndSettle();
      expect(preview().effects['cameraRingBatteryLow'], '#AABBCC');
      await tap(tester, 'ring-part-cameraRingBatteryFull');
      expect(preview().sample?.level, 100);
      expect(key('ring-color-hex'), findsNothing);
      await tap(tester, 'ring-shade-#30D86B');
      await tap(tester, 'ring-part-cameraRingTempWarm');
      expect(preview().sample?.temperature, 42);
      await tap(tester, 'ring-shade-#FDD66D');
      await tap(tester, 'ring-part-cameraRingTempHot');
      expect(preview().sample?.temperature, greaterThan(45));
      await tap(tester, 'ring-shade-#FF784B');
      await tap(tester, 'ring-part-cameraRingPower');
      expect(preview().sample?.watts, 68.8);
      await tap(tester, 'ring-shade-#A987ED');
      expect(writes, isEmpty);
      await tap(tester, 'ring-palette-apply');
      expect(writes.single, {
        ...defaults,
        'cameraRingsCustomPalette': true,
        'cameraRingBatteryLow': '#AABBCC',
        'cameraRingBatteryFull': '#30D86B',
        'cameraRingTempWarm': '#FDD66D',
        'cameraRingTempHot': '#FF784B',
        'cameraRingPower': '#A987ED',
      });
      await tap(tester, 'open-palette');
      expect(preview().effects['cameraRingBatteryLow'], '#AABBCC');
      await tap(tester, 'ring-palette-reset');
      expect(preview().effects['cameraRingsCustomPalette'], false);
      expect(preview().effects['waterLevelColor'], '#123456');
      await tap(tester, 'ring-palette-close');
      await tap(tester, 'open-palette');
      expect(preview().effects['cameraRingBatteryLow'], '#AABBCC');
      await tap(tester, 'ring-palette-reset');
      expect(writes.length, 1);
      await tap(tester, 'ring-palette-apply');
      expect(writes.last, {...defaults, 'cameraRingsCustomPalette': false});
      expect(tester.takeException(), isNull);
    },
  );

  testWidgets(
    'the hex field keeps focus when the keyboard makes the sheet compact',
    (tester) async {
      await tester.binding.setSurfaceSize(const Size(360, 640));
      addTearDown(() => tester.binding.setSurfaceSize(null));
      addTearDown(tester.view.resetViewInsets);
      final writes = <Map<String, Object>>[];
      await launch(tester, writes);
      await tap(tester, 'ring-color-hex');
      tester.view.viewInsets = FakeViewPadding(
        bottom: 280 * tester.view.devicePixelRatio,
      );
      await tester.pumpAndSettle();
      expect(tester.testTextInput.isVisible, isTrue);
      tester.testTextInput.enterText('#5a31af');
      await tester.pumpAndSettle();
      await tap(tester, 'ring-palette-apply');
      expect(writes.single['cameraRingBatteryMid'], '#5A31AF');
      expect(tester.takeException(), isNull);
    },
  );

  testWidgets(
    'failed save keeps the draft editable and retryable on a small display',
    (tester) async {
      await tester.binding.setSurfaceSize(const Size(320, 500));
      addTearDown(() => tester.binding.setSurfaceSize(null));
      final writes = <Map<String, Object>>[];
      await launch(tester, writes, failFirst: true);
      await tap(tester, 'ring-shade-#67DFBA');
      await tap(tester, 'ring-palette-apply');
      expect(
        find.text('Could not save charging page settings.'),
        findsOneWidget,
      );
      expect(writes.single['cameraRingBatteryMid'], '#67DFBA');
      await tap(tester, 'ring-palette-apply');
      expect(writes.length, 2);
      expect(writes[1], writes[0]);
      expect(key('ring-palette-preview'), findsNothing);
      expect(tester.takeException(), isNull);
    },
  );
}
