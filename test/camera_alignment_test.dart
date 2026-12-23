import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:rear_charge/camera_alignment_page.dart';
import 'package:rear_charge/charge_panel_preview.dart';
import 'package:rear_charge/l10n/app_localizations.dart';

void main() {
  const channel = MethodChannel('com.display.switcher/task');
  const defaults = {
    'width': 976,
    'height': 596,
    'strokeWidth': 5,
    'upperX': 156,
    'upperY': 150,
    'upperRingRadius': 144,
    'lowerX': 153,
    'lowerY': 443,
    'lowerRingRadius': 142,
    'upperLensX': 156,
    'upperLensY': 150,
    'upperLensRadius': 140,
    'lowerLensX': 153,
    'lowerLensY': 443,
    'lowerLensRadius': 138,
  };
  final previews = <Map<String, int>>[];
  final saves = <Map<String, int>>[];
  var cancels = 0, live = false, allowSave = true;
  var rearCancels = 0;
  Map<String, int>? result;

  Finder control(String action) => find.byKey(ValueKey('alignment-$action'));

  Future<void> tap(WidgetTester tester, String action) async {
    await tester.ensureVisible(control(action));
    await tester.pumpAndSettle();
    await tester.tap(control(action));
    await tester.pumpAndSettle();
  }

  Future<void> open(
    WidgetTester tester, {
    Map<String, int> current = defaults,
    Completer<Map<String, int>?>? rear,
    Map<String, int>? rearDraft,
    bool rearSaving = false,
    Completer<bool>? manualSave,
  }) async {
    previews.clear();
    saves.clear();
    cancels = 0;
    rearCancels = 0;
    live = false;
    allowSave = true;
    result = null;
    await tester.binding.setSurfaceSize(const Size(390, 844));
    addTearDown(() => tester.binding.setSurfaceSize(null));
    final messenger = tester.binding.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(channel, (call) async {
      switch (call.method) {
        case 'startRearAlignment':
          if (rear == null) throw PlatformException(code: 'UNAVAILABLE');
          return rear.future;
        case 'cancelRearAlignment':
          rearCancels++;
          return !rearSaving;
        case 'switchRearAlignmentToMain':
          if (rearSaving) throw PlatformException(code: 'REAR_BUSY');
          rear!.complete(null);
          return rearDraft;
        case 'getCameraAlignment':
          return {
            'model': 'Xiaomi 17 Pro Max',
            'source': 'estimated',
            'live': live,
            'defaults': defaults,
            'current': current,
          };
        case 'previewCameraAlignment':
          previews.add(Map<String, int>.from(call.arguments as Map));
          return live;
        case 'saveCameraAlignment':
          saves.add(Map<String, int>.from(call.arguments as Map));
          if (manualSave != null) return manualSave.future;
          return allowSave;
        case 'cancelCameraAlignment':
          cancels++;
          return null;
      }
      throw MissingPluginException(call.method);
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(
      MaterialApp(
        localizationsDelegates: const [AppLocalizations.delegate],
        home: Scaffold(
          body: Builder(
            builder: (context) => TextButton(
              onPressed: () async {
                result = await Navigator.of(context).push<Map<String, int>>(
                  MaterialPageRoute(
                    builder: (_) => const CameraAlignmentPage(settings: {}),
                  ),
                );
              },
              child: const Text('Open'),
            ),
          ),
        ),
      ),
    );
    await tester.tap(find.text('Open'));
    await tester.pumpAndSettle();
    if (rear == null) {
      expect(previews.single, current);
    } else {
      expect(control('use-main'), findsOneWidget);
      expect(previews, isEmpty);
    }
  }

  testWidgets('pausing the main screen leaves rear editing active', (
    tester,
  ) async {
    final rear = Completer<Map<String, int>?>();
    await open(tester, rear: rear);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.paused);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.pumpAndSettle();
    expect(previews, isEmpty);
    expect(rearCancels, 0);
    rear.complete({...defaults, 'lowerY': 441});
    await tester.pumpAndSettle();
    expect(result?['lowerY'], 441);
    expect(cancels, 0);
    expect(rearCancels, 0);
    expect(saves, isEmpty);
  });

  for (final exit in ['cancel', 'back', 'system', 'dispose']) {
    testWidgets('main screen $exit cancels rear editing exactly once', (
      tester,
    ) async {
      final rear = Completer<Map<String, int>?>();
      await open(tester, rear: rear);
      if (exit == 'back') {
        await tester.pageBack();
      } else if (exit == 'system') {
        await tester.binding.handlePopRoute();
      } else if (exit == 'dispose') {
        await tester.pumpWidget(const SizedBox());
      } else {
        await tap(tester, 'cancel');
      }
      await tester.pumpAndSettle();
      if (exit != 'dispose') {
        expect(rearCancels, 0);
        await tap(tester, 'confirm-discard');
        expect(find.text('Open'), findsOneWidget);
      }
      expect(rearCancels, 1);
      rear.complete(null);
      await tester.pumpAndSettle();
      expect(cancels, 0);
      expect(result, isNull);
      expect(previews, isEmpty);
      expect(tester.takeException(), isNull);
    });
  }

  testWidgets('rear apply wins even during the discard confirmation', (
    tester,
  ) async {
    final rear = Completer<Map<String, int>?>();
    await open(tester, rear: rear);
    await tap(tester, 'cancel');
    await tap(tester, 'continue');
    expect(control('use-main'), findsOneWidget);
    await tester.binding.handlePopRoute();
    await tester.pumpAndSettle();
    expect(control('confirm-discard'), findsOneWidget);
    rear.complete({...defaults, 'upperX': 165});
    await tester.pumpAndSettle();
    expect(result?['upperX'], 165);
    expect(rearCancels, 0);
  });

  testWidgets('switching screens preserves the unsaved rear draft', (
    tester,
  ) async {
    final rear = Completer<Map<String, int>?>();
    final draft = {...defaults, 'lowerY': 437, 'upperRingRadius': 143};
    await open(tester, rear: rear, rearDraft: draft);
    await tap(tester, 'use-main');
    expect(previews.single, draft);
    expect(rearCancels, 0);
    expect(saves, isEmpty);
    await tap(tester, 'lower');
    await tap(tester, 'Y-minus');
    await tap(tester, 'save');
    expect(result, {...draft, 'lowerY': 436});
  });

  testWidgets('a rear save blocks switching and discarding until it replies', (
    tester,
  ) async {
    final rear = Completer<Map<String, int>?>();
    await open(tester, rear: rear, rearSaving: true);
    await tap(tester, 'use-main');
    await tap(tester, 'cancel');
    await tap(tester, 'confirm-discard');
    expect(previews, isEmpty);
    expect(control('use-main'), findsOneWidget);
    rear.complete({...defaults, 'lowerX': 160});
    await tester.pumpAndSettle();
    expect(result?['lowerX'], 160);
    expect(rearCancels, 1);
  });

  testWidgets('manual save keeps its submitted position and blocks back', (
    tester,
  ) async {
    final saving = Completer<bool>();
    await open(tester, manualSave: saving);
    await tap(tester, 'X-minus');
    await tap(tester, 'save');
    await tester.binding.handlePopRoute();
    await tester.pumpAndSettle();
    expect(find.byType(CameraAlignmentPage), findsOneWidget);
    expect(tester.widget<FilledButton>(control('save')).onPressed, isNull);
    expect(tester.widget<OutlinedButton>(control('reset')).onPressed, isNull);
    expect(cancels, 0);
    saving.complete(true);
    await tester.pumpAndSettle();
    expect(result, saves.single);
    expect(result?['upperX'], 155);
  });

  testWidgets('linked and independent adjustments preserve the fixed lenses', (
    tester,
  ) async {
    await open(tester);
    expect(find.text('Simulation only'), findsOneWidget);
    final size = tester.getSize(find.byType(ChargePanelPreview));
    expect(size.aspectRatio, closeTo(976 / 596, .001));
    expect(control('RingRadius-plus'), findsNothing);
    live = true;
    await tap(tester, 'X-plus');
    expect(previews.last, {...defaults, 'upperX': 157, 'lowerX': 154});
    expect(find.text('Live on rear'), findsOneWidget);
    await tap(tester, 'lower');
    await tap(tester, 'Y-minus');
    await tap(tester, 'RingRadius-plus');
    await tap(tester, 'upper');
    await tap(tester, 'RingRadius-minus');
    expect(previews.last, {
      ...defaults,
      'upperX': 157,
      'lowerX': 154,
      'lowerY': 442,
      'lowerRingRadius': 143,
      'upperRingRadius': 143,
    });
    expect(saves, isEmpty);
    await tap(tester, 'save');
    expect(saves.single, previews.last);
    expect(result, saves.single);
    expect(cancels, 1);
  });

  testWidgets('slow vertical drags move rings even on a scrollable page', (
    tester,
  ) async {
    await open(tester);
    await tester.binding.setSurfaceSize(const Size(360, 480));
    await tester.pumpAndSettle();
    final gesture = await tester.startGesture(
      tester.getCenter(control('preview')),
    );
    for (var i = 0; i < 8; i++) {
      await gesture.moveBy(const Offset(0, -3));
      await tester.pump();
    }
    await gesture.up();
    await tester.pumpAndSettle();
    expect(previews.last['upperY'], lessThan(150));
    expect(previews.last['lowerY']! - previews.last['upperY']!, 293);
    await tester.pageBack();
    await tester.pumpAndSettle();
  });

  testWidgets('drag clamps the pair as a unit and back discards the reset', (
    tester,
  ) async {
    await open(tester, current: {...defaults, 'lowerX': 150});
    await tester.drag(control('preview'), const Offset(-150, 0));
    await tester.pumpAndSettle();
    expect(previews.last, {...defaults, 'upperX': 6, 'lowerX': 0});
    await tap(tester, 'X-minus');
    expect(previews.last['upperX'], 6);
    await tap(tester, 'reset');
    expect(previews.last, defaults);
    expect(saves, isEmpty);
    await tester.pageBack();
    await tester.pumpAndSettle();
    expect(result, isNull);
    expect(cancels, 1);
    expect(saves, isEmpty);
  });

  testWidgets('reset requires save and a failed save preserves the draft', (
    tester,
  ) async {
    await open(tester, current: {...defaults, 'upperRingRadius': 12});
    await tap(tester, 'upper');
    await tap(tester, 'RingRadius-minus');
    expect(previews.last['upperRingRadius'], 12);
    await tap(tester, 'reset');
    allowSave = false;
    await tap(tester, 'save');
    expect(saves.single, defaults);
    expect(find.byType(CameraAlignmentPage), findsOneWidget);
    expect(cancels, 0);
    allowSave = true;
    await tap(tester, 'save');
    expect(result, defaults);
    expect(cancels, 1);
  });
}
