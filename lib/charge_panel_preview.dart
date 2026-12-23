import 'dart:math' as math;
import 'package:flutter/material.dart';
import 'charge_camera_ring_preview.dart';
import 'charge_panel_config.dart';
import 'charge_water_effect_preview.dart';

typedef ChargePreviewReadings = ({int level, double temperature, double watts});

/// A draft preview only. The Android panel renders actual service snapshots.
class ChargePanelPreview extends StatelessWidget {
  const ChargePanelPreview({
    super.key,
    required this.layout,
    required this.profile,
    required this.text,
    this.temperatureAlert = false,
    this.effects = const {},
    this.sample,
  });
  final String layout;
  final Map<String, Object> profile;
  final String Function(String) text;
  final bool temperatureAlert;
  final ChargePreviewReadings? sample;
  final Map<String, Object> effects;
  @override
  Widget build(BuildContext context) => AspectRatio(
    aspectRatio: switch (effects['cameraRingGeometry']) {
      {'width': final int w, 'height': final int h}
          when w > 0 && h > 0 && effects['cameraRingsEnabled'] == true =>
        w / h,
      _ => 904 / 572,
    },
    child: ClipRRect(
      borderRadius: BorderRadius.circular(16),
      child: CustomPaint(
        painter: _PanelPainter(
          layout,
          Map.of(profile),
          Map.of(effects),
          text,
          temperatureAlert,
          sample ??
              (
                level: 50,
                temperature: temperatureAlert ? 46.2 : 37.0,
                watts: 31.3,
              ),
        ),
      ),
    ),
  );
}

class _PanelPainter extends CustomPainter {
  _PanelPainter(
    this.layout,
    this.p,
    this.effects,
    this.t,
    this.temperatureAlert,
    this.sample,
  );
  final String layout;
  final Map<String, Object> p;
  final Map<String, Object> effects;
  final String Function(String) t;
  final ChargePreviewReadings sample;
  final bool temperatureAlert;
  double get multiplier =>
      double.tryParse(p['powerMultiplier']?.toString() ?? '') ?? 1;
  double get demoWatts =>
      sample.watts * (multiplier.isFinite && multiplier > 0 ? multiplier : 1);
  Color color(String key) {
    final value = p[key] as String;
    final hex = ChargePanelConfig.rgb.hasMatch(value.trim())
        ? value.trim()
        : ChargePanelConfig.defaults(layout)[key]! as String;
    return Color(0xFF000000 | int.parse(hex.substring(1), radix: 16));
  }

  bool on(String key) => p[key] == true;
  double get scale => p['textSize'] == 'small'
      ? .85
      : p['textSize'] == 'large'
      ? 1.15
      : 1;
  void label(
    Canvas c,
    String value,
    Rect box,
    double size,
    Color col, {
    bool bold = false,
    bool center = false,
  }) {
    final painter = TextPainter(textDirection: TextDirection.ltr, maxLines: 1);
    var font = size * scale;
    do {
      painter.text = TextSpan(
        text: value,
        style: TextStyle(
          fontSize: font,
          color: col,
          fontWeight: bold ? FontWeight.w700 : FontWeight.w400,
          fontFamily: 'sans-serif',
          height: 1.1,
        ),
      );
      painter.layout();
      if (painter.width <= box.width && painter.height <= box.height) break;
      font -= 1;
    } while (font > 8);
    painter.paint(
      c,
      Offset(
        box.left + (center ? (box.width - painter.width) / 2 : 0),
        box.top + (box.height - painter.height) / 2,
      ),
    );
  }

  @override
  void paint(Canvas canvas, Size size) {
    final background = color('background');
    final water = effects['waterLevelEnabled'] == true;
    final cameras = effects['cameraRingsEnabled'] == true;
    canvas.drawColor(background, BlendMode.src);
    if (water) {
      drawChargeWaterPreview(
        canvas,
        size,
        background,
        effects['waterLevelColor'],
        fraction: sample.level / 100,
      );
    } else if (!cameras) {
      canvas.drawRect(
        Rect.fromLTWH(0, 0, size.width * .3, size.height),
        Paint()..color = Colors.black,
      );
    }
    if (cameras) {
      drawChargeCameraRingsPreview(
        canvas,
        size,
        effects,
        level: sample.level,
        temperature: sample.temperature,
        watts: demoWatts,
      );
    } else if (!water) {
      canvas.drawLine(
        Offset(size.width * .3, 0),
        Offset(size.width * .3, size.height),
        Paint()..color = Colors.white24,
      );
    }
    canvas.save();
    final s = math.min(size.width * .7 / 600, size.height / 500);
    canvas.translate(
      size.width * .3 + (size.width * .7 - 600 * s) / 2,
      (size.height - 500 * s) / 2,
    );
    canvas.scale(s);
    final ink = background.computeLuminance() > .18
        ? const Color(0xFF191A21)
        : const Color(0xFFF8F8F2);
    final fields = ChargePanelConfig.visibleMetrics(layout, p);
    final warning = background.computeLuminance() > .18
        ? const Color(0xFF9C4E00)
        : const Color(0xFFFFB86C);
    if (temperatureAlert || on('showStatus')) {
      canvas.drawCircle(
        const Offset(29, 32),
        5,
        Paint()..color = temperatureAlert ? warning : color('levelColor'),
      );
      label(
        canvas,
        t(
          temperatureAlert ? 'panel_temperature_alert' : 'panel_state_charging',
        ),
        const Rect.fromLTWH(44, 12, 390, 40),
        24,
        temperatureAlert ? warning : ink,
      );
    }
    final ring = layout == 'ring' && on('showRing');
    if (on('showChart')) drawChart(canvas, ring);
    if (fields.contains('level') && !ring) {
      label(
        canvas,
        '${sample.level}%',
        const Rect.fromLTWH(460, 12, 114, 40),
        28,
        color('levelColor'),
        bold: true,
      );
    }
    if (ring) {
      const bounds = Rect.fromLTWH(26, 72, 148, 148);
      final paint = Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 9
        ..strokeCap = StrokeCap.round
        ..color = ink.withValues(alpha: .14);
      canvas.drawOval(bounds, paint);
      canvas.drawArc(
        bounds,
        -math.pi / 2,
        2 * math.pi * sample.level / 100,
        false,
        paint..color = color('levelColor'),
      );
      label(
        canvas,
        '${sample.level}%',
        const Rect.fromLTWH(34, 111, 132, 57),
        39,
        color('levelColor'),
        bold: true,
        center: true,
      );
      label(
        canvas,
        t('panel_metric_level'),
        const Rect.fromLTWH(34, 167, 132, 28),
        20,
        ink,
        center: true,
      );
    }
    if (fields.contains('power')) {
      final x = ring ? 207.0 : 26.0, width = ring ? 367.0 : 548.0;
      label(
        canvas,
        '${demoWatts.toStringAsFixed(1)} W',
        Rect.fromLTWH(x, 82, width, 116),
        ring
            ? 72
            : layout == 'classic'
            ? 108
            : 94,
        color('powerColor'),
        bold: true,
      );
    }
    final values = {
      'current': '7.62 A',
      'voltage': '4.11 V',
      'peak': '${(66.3 * multiplier).toStringAsFixed(1)} W',
      'average': '${(31.1 * multiplier).toStringAsFixed(1)} W',
      'temperature': '${sample.temperature.toStringAsFixed(1)} °C',
      'elapsed': '10:55',
      'eta': '21 ${t('panel_minutes')}',
    };
    final grid = fields
        .where(
          (name) => ['current', 'voltage', 'peak', 'average'].contains(name),
        )
        .toList();
    final footer = fields
        .where((name) => ['temperature', 'elapsed', 'eta'].contains(name))
        .toList();
    for (var i = 0; i < grid.length; i++) {
      final x = 26.0 + (i % 2) * 284, y = 262.0 + (i ~/ 2) * 80;
      label(
        canvas,
        t('panel_metric_${grid[i]}'),
        Rect.fromLTWH(x, y, 264, 30),
        27,
        ink,
      );
      label(
        canvas,
        values[grid[i]]!,
        Rect.fromLTWH(x, y + 32, 264, 45),
        41,
        color('detailColor'),
        bold: true,
      );
    }
    for (var i = 0; i < footer.length; i++) {
      final name = footer[i], width = 548 / footer.length, x = 26 + i * width;
      label(
        canvas,
        t(name == 'eta' ? 'panel_eta' : 'panel_metric_$name'),
        Rect.fromLTWH(x, 428, width - 10, 30),
        25,
        ink,
      );
      label(
        canvas,
        values[name]!,
        Rect.fromLTWH(x, 461, width - 10, 38),
        34,
        name == 'temperature'
            ? temperatureAlert
                  ? warning
                  : color('temperatureColor')
            : color('detailColor'),
        bold: true,
      );
    }
    canvas.restore();
  }

  void drawChart(Canvas canvas, bool ring) {
    final left = ring ? 207.0 : 26.0, width = 574 - left;
    const top = 146.0, bottom = 246.0;
    // Demo data uses the same initial range calculation as the native chart.
    const watts = [
      30.0,
      30.4,
      30.6,
      31.0,
      31.1,
      31.8,
      31.9,
      32.1,
      31.6,
      31.4,
      30.9,
      31.2,
      31.0,
      31.5,
      31.2,
      31.3,
      31.7,
      31.4,
      31.3,
    ];
    final factor = multiplier.isFinite && multiplier > 0 ? multiplier : 1.0;
    final minimum = 30.0 * factor, maximum = 32.1 * factor;
    final center = (minimum + maximum) / 2;
    final span = math.max(
      math.max(4.0, center * .12),
      (maximum - minimum) * 1.3,
    );
    final lower = math.max(0.0, center - span / 2);
    final path = Path();
    var latest = Offset.zero;
    for (var i = 0; i < watts.length; i++) {
      final x = left + width * i / (watts.length - 1);
      final y = bottom - (watts[i] * factor - lower) / span * (bottom - top);
      latest = Offset(x, y);
      if (i == 0) {
        path.moveTo(x, y);
      } else {
        path.lineTo(x, y);
      }
    }
    final fill = Path.from(path)
      ..lineTo(574, bottom)
      ..lineTo(left, bottom)
      ..close();
    final col = color('chartColor');
    canvas.drawPath(
      fill,
      Paint()
        ..shader = LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [
            col.withValues(alpha: 55 / 255),
            col.withValues(alpha: 0),
          ],
        ).createShader(Rect.fromLTRB(left, top, 574, bottom)),
    );
    canvas.drawPath(
      path,
      Paint()
        ..color = col.withValues(alpha: 205 / 255)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 2.5
        ..strokeCap = StrokeCap.round
        ..strokeJoin = StrokeJoin.round,
    );
    canvas.drawCircle(latest, 3.5, Paint()..color = col);
  }

  @override
  bool shouldRepaint(covariant _PanelPainter old) => true;
}
