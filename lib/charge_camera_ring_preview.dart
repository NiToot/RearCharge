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
  final clearWidth = size.width * .30;
  final scaleX = clearWidth / (904 * .30);
  final scaleY = size.height / 572;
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

  final upperCenter = Offset(144 * scaleX, 143 * scaleY);
  final lowerCenter = Offset(144 * scaleX, 408 * scaleY);
  final radius = 116 * scale;
  final upperRing = Rect.fromCircle(center: upperCenter, radius: radius);
  final lowerRing = Rect.fromCircle(center: lowerCenter, radius: radius);
  final stroke = Paint()
    ..style = PaintingStyle.stroke
    ..strokeCap = StrokeCap.round
    ..strokeWidth = 8 * scale;
  final lens = Paint()..color = const Color(0xFF101219);
  const slotGap = 5 * math.pi / 180;
  const slotSweep = math.pi - 2 * slotGap;
  const temperatureStart = math.pi / 2 + slotGap;
  const powerStart = -math.pi / 2 + slotGap;

  canvas.save();
  canvas.clipRect(Rect.fromLTWH(0, 0, clearWidth, size.height));
  canvas.drawCircle(upperCenter, 88 * scale, lens);
  canvas.drawCircle(lowerCenter, 88 * scale, lens);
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
    powerStart,
    slotSweep,
    false,
    stroke..color = power.withValues(alpha: 70 / 255),
  );
  canvas.drawArc(lowerRing, powerStart, sweep, false, stroke..color = power);
  canvas.restore();
}
