import 'dart:io';
import 'dart:ui' as ui;
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:rear_charge/charge_panel_config.dart';
import 'package:rear_charge/charge_panel_preview.dart';
import 'package:rear_charge/l10n/charge_layout_strings.dart';

void main() {
  testWidgets('effects compose behind the existing data layout', (
    tester,
  ) async {
    await tester.binding.setSurfaceSize(const Size(904, 572));
    addTearDown(() => tester.binding.setSurfaceSize(null));
    final key = GlobalKey();

    Future<ByteData> render(
      Map<String, Object> effects, {
      String background = '#0A0B10',
    }) async {
      await tester.pumpWidget(
        Directionality(
          textDirection: TextDirection.ltr,
          child: RepaintBoundary(
            key: key,
            child: ChargePanelPreview(
              layout: 'trend',
              profile: {
                ...ChargePanelConfig.defaults('trend'),
                'background': background,
              },
              effects: effects,
              text: (key) => ChargeLayoutStrings.en[key] ?? key,
            ),
          ),
        ),
      );
      final boundary =
          key.currentContext!.findRenderObject()! as RenderRepaintBoundary;
      return (await tester.runAsync(() async {
        final image = await boundary.toImage();
        final pixels = await image.toByteData();
        image.dispose();
        return pixels;
      }))!;
    }

    int pixel(ByteData bytes, int x, int y) =>
        bytes.getUint32((y * 904 + x) * 4);

    final baseline = await render({});
    final cameras = await render({'cameraRingsEnabled': true});
    expect(pixel(cameras, 260, 143), isNot(pixel(baseline, 260, 143)));
    expect(pixel(cameras, 202, 508), 0xBD93F9FF);
    expect(pixel(cameras, 202, 308), isNot(0xBD93F9FF));
    for (var y = 0; y < 572; y++) {
      for (var x = 273; x < 904; x++) {
        if (pixel(cameras, x, y) != pixel(baseline, x, y)) {
          fail('Camera rings changed the existing content at ($x, $y).');
        }
      }
    }

    final both = await render({
      'cameraRingsEnabled': true,
      'waterLevelEnabled': true,
    });
    expect(pixel(both, 260, 143), pixel(cameras, 260, 143));
    expect(pixel(both, 470, 560), isNot(pixel(baseline, 470, 560)));
    expect(pixel(both, 470, 22), pixel(baseline, 470, 22));

    final customWater = await render({
      'waterLevelEnabled': true,
      'waterLevelColor': '#FFFFFF',
    });
    expect(pixel(customWater, 470, 22), pixel(baseline, 470, 22));
    final submerged = Color((pixel(customWater, 470, 560) >> 8) | 0xFF000000);
    expect(submerged.computeLuminance(), lessThanOrEqualTo(.18));
    expect(submerged.r, closeTo(submerged.g, .01));
    expect(pixel(customWater, 470, 560), isNot(pixel(both, 470, 560)));
    final disabledWater = await render({'waterLevelColor': '#FFFFFF'});
    expect(pixel(disabledWater, 470, 560), pixel(baseline, 470, 560));

    final nearThreshold = await render({
      'waterLevelEnabled': true,
      'waterLevelColor': '#FFFFFF',
    }, background: '#757575');
    final thresholdTint = Color(
      (pixel(nearThreshold, 470, 560) >> 8) | 0xFF000000,
    );
    const grayBackground = Color(0xFF757575);
    expect(thresholdTint, isNot(grayBackground));
    final contrastRetained =
        (grayBackground.computeLuminance() + .05) /
        (thresholdTint.computeLuminance() + .05);
    expect(contrastRetained, greaterThanOrEqualTo(.9));

    final roundedTint = await render({
      'waterLevelEnabled': true,
      'waterLevelColor': '#B5B5B5',
    }, background: '#000000');
    expect(pixel(roundedTint, 470, 560), 0x3B3B3BFF);

    final calibrated = await render({
      'cameraRingsEnabled': true,
      'cameraRingGeometry': {
        'width': 904,
        'height': 572,
        'upperX': 150,
        'upperY': 144,
        'lowerX': 147,
        'lowerY': 425,
        'upperLensRadius': 134,
        'lowerLensRadius': 133,
        'upperRingRadius': 138,
        'lowerRingRadius': 136,
        'strokeWidth': 5,
      },
    });
    expect(pixel(calibrated, 288, 144), 0xFFBD57FF);
    expect(pixel(calibrated, 280, 144), 0x101219FF);
    expect(pixel(calibrated, 11, 425), isNot(pixel(baseline, 11, 425)));
    expect(pixel(calibrated, 17, 425), 0x101219FF);
    expect(pixel(calibrated, 215, 543), 0xBD93F9FF);
    expect(pixel(calibrated, 215, 307), isNot(0xBD93F9FF));
    for (var y = 0; y < 572; y++) {
      for (var x = 296; x < 904; x++) {
        if (pixel(calibrated, x, y) != pixel(baseline, x, y)) {
          fail('The calibrated camera rings changed the content at ($x, $y).');
        }
      }
    }
  });

  testWidgets(
    'stacked presets render in both languages with large text, warnings and long calibrated values',
    (tester) async {
      await tester.binding.setSurfaceSize(const Size(904, 572));
      addTearDown(() => tester.binding.setSurfaceSize(null));
      final capture = Platform.environment['CAPTURE_CHARGE_PREVIEWS'] == '1';
      if (capture) {
        await tester.runAsync(() async {
          final font = File(
            Platform.environment['CAPTURE_CHARGE_FONT'] ??
                '${Platform.environment['WINDIR'] ?? 'C:/Windows'}/Fonts/msyh.ttc',
          );
          if (await font.exists()) {
            final loader = FontLoader('sans-serif');
            loader.addFont(
              Future.value(ByteData.sublistView(await font.readAsBytes())),
            );
            await loader.load();
          }
          await Directory('build/layout-previews').create(recursive: true);
        });
      }
      var rendered = 0;
      for (final language in ['zhCN', 'en']) {
        final strings = language == 'en'
            ? ChargeLayoutStrings.en
            : ChargeLayoutStrings.zhCN;
        for (final multiplier in ['1.00', '10.00']) {
          for (final name in ChargePanelConfig.layouts) {
            for (final temperatureAlert in [false, true]) {
              final previewName =
                  '$name${temperatureAlert ? '-temperature' : ''}${language == 'en' ? '-en' : ''}${multiplier == '10.00' ? '-x10' : ''}';
              final selected = Platform.environment['CHARGE_PREVIEW_CASE'];
              if (capture && selected != null && selected != previewName) {
                continue;
              }
              final p = ChargePanelConfig.defaults(name);
              p['textSize'] = 'large';
              p['powerMultiplier'] = multiplier;
              p['cellCount'] = 'unknown';
              final key = GlobalKey();
              await tester.pumpWidget(
                Directionality(
                  textDirection: TextDirection.ltr,
                  child: RepaintBoundary(
                    key: key,
                    child: ChargePanelPreview(
                      layout: name,
                      profile: p,
                      temperatureAlert: temperatureAlert,
                      text: (key) => strings[key] ?? key,
                    ),
                  ),
                ),
              );
              await tester.pumpAndSettle();
              rendered++;
              expect(tester.takeException(), isNull);
              expect(
                tester.getSize(find.byType(ChargePanelPreview)),
                const Size(904, 572),
              );
              if (capture) {
                final boundary =
                    key.currentContext!.findRenderObject()!
                        as RenderRepaintBoundary;
                await tester.runAsync(() async {
                  // Warm the custom-font raster cache before exporting the preview.
                  final warmup = await boundary.toImage(pixelRatio: 1);
                  await warmup.toByteData(format: ui.ImageByteFormat.png);
                  warmup.dispose();
                  final image = await boundary.toImage(pixelRatio: 1);
                  final bytes = await image.toByteData(
                    format: ui.ImageByteFormat.png,
                  );
                  await File(
                    'build/layout-previews/$previewName.png',
                  ).writeAsBytes(bytes!.buffer.asUint8List());
                  image.dispose();
                });
              }
            }
          }
        }
      }
      expect(
        rendered,
        greaterThan(0),
        reason: 'selected preview case must exist',
      );
    },
  );
}
