import 'dart:math' as math;
import 'dart:ui';

import 'charge_panel_config.dart';

/// Renders the camera effects using the panel preview's sample readings.
void drawChargeCameraRingsPreview(
  Canvas canvas,
  Size size,
  Map<String, Object> settings, {
  required bool temperatureAlert,
  required double multiplier,
}) {
  final geometry = switch (settings['cameraRingGeometry']) {
    {
      'width': final int width,
      'height': final int height,
      'upperX': final int upperX,
      'upperY': final int upperY,
      'lowerX': final int lowerX,
      'lowerY': final int lowerY,
      'upperLensRadius': final int upperLensRadius,
      'lowerLensRadius': final int lowerLensRadius,
      'upperRingRadius': final int upperRingRadius,
      'lowerRingRadius': final int lowerRingRadius,
      'strokeWidth': final int strokeWidth,
    }
        when width > 0 && height > 0 =>
      (
        width: width,
        height: height,
        upperX: upperX,
        upperY: upperY,
        lowerX: lowerX,
        lowerY: lowerY,
        upperLensRadius: upperLensRadius,
        lowerLensRadius: lowerLensRadius,
        upperRingRadius: upperRingRadius,
        lowerRingRadius: lowerRingRadius,
        strokeWidth: strokeWidth,
      ),
    _ => (
      width: 904,
      height: 572,
      upperX: 144,
      upperY: 143,
      lowerX: 144,
      lowerY: 408,
      upperLensRadius: 88,
      lowerLensRadius: 88,
      upperRingRadius: 116,
      lowerRingRadius: 116,
      strokeWidth: 8,
    ),
  };
  final scaleX = size.width / geometry.width;
  final scaleY = size.height / geometry.height;
  final scale = math.min(scaleX, scaleY);
  if (scale <= 0) return;

  final custom = settings['cameraRingsCustomPalette'] == true;
  Color shade(String key) {
    final selected = custom ? settings[key] : null;
    final hex = selected is String && ChargePanelConfig.rgb.hasMatch(selected)
        ? selected
        : ChargePanelConfig.cameraColorDefaults[key]!;
    return Color(0xFF000000 | int.parse(hex.substring(1), radix: 16));
  }

  final upperCenter = Offset(
    geometry.upperX * scaleX,
    geometry.upperY * scaleY,
  );
  final lowerCenter = Offset(
    geometry.lowerX * scaleX,
    geometry.lowerY * scaleY,
  );
  final upperRing = Rect.fromCircle(
    center: upperCenter,
    radius: geometry.upperRingRadius * scale,
  );
  final lowerRing = Rect.fromCircle(
    center: lowerCenter,
    radius: geometry.lowerRingRadius * scale,
  );
  final stroke = Paint()
    ..style = PaintingStyle.stroke
    ..strokeCap = StrokeCap.round
    ..strokeWidth = geometry.strokeWidth * scale;
  final lens = Paint()..color = const Color(0xFF101219);
  const slotGap = 5 * math.pi / 180;
  const slotSweep = math.pi - 2 * slotGap;
  const temperatureStart = math.pi / 2 + slotGap;
  const powerEnd = math.pi / 2 - slotGap;

  canvas.drawCircle(upperCenter, geometry.upperLensRadius * scale, lens);
  canvas.drawCircle(lowerCenter, geometry.lowerLensRadius * scale, lens);
  canvas.drawOval(upperRing, stroke..color = const Color(0x3A8290A8));
  canvas.drawArc(
    upperRing,
    -math.pi / 2,
    math.pi,
    false,
    stroke..color = shade('cameraRingBatteryMid'),
  );

  final cool = shade('cameraRingTempCool');
  final warm = shade('cameraRingTempWarm');
  final hot = shade('cameraRingTempHot');
  const warningPoint = 45.0;
  const coolPoint = warningPoint - 10;
  const warmPoint = warningPoint - 3;
  final temperature = temperatureAlert ? 46.2 : 37.0;
  final heat = temperature <= warmPoint
      ? Color.lerp(
          cool,
          warm,
          ((temperature - coolPoint) / (warmPoint - coolPoint)).clamp(0.0, 1.0),
        )!
      : Color.lerp(
          warm,
          hot,
          ((temperature - warmPoint) / (warningPoint - warmPoint)).clamp(
            0.0,
            1.0,
          ),
        )!;
  canvas.drawArc(
    lowerRing,
    temperatureStart,
    slotSweep,
    false,
    stroke..color = cool.withValues(alpha: 66 / 255),
  );
  canvas.drawArc(
    lowerRing,
    temperatureStart,
    slotSweep * ((temperature - 20) / 40),
    false,
    stroke..color = heat,
  );

  final power = shade('cameraRingPower');
  final factor = multiplier.isFinite && multiplier > 0 ? multiplier : 1.0;
  final sweep = slotSweep * (31.3 * factor / 100).clamp(0.0, 1.0);
  canvas.drawArc(
    lowerRing,
    powerEnd - slotSweep,
    slotSweep,
    false,
    stroke..color = power.withValues(alpha: 70 / 255),
  );
  canvas.drawArc(
    lowerRing,
    powerEnd - sweep,
    sweep,
    false,
    stroke..color = power,
  );
}
