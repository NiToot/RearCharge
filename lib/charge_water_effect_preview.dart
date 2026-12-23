import 'dart:math' as math;
import 'dart:ui';

import 'charge_panel_config.dart';

Color defaultWaterColor(Color background) => background.computeLuminance() > .18
    ? const Color(0x403CA0AA)
    : const Color(0xA61A4652);

Color _waterColor(Color background, Object? customHex) {
  final automatic = defaultWaterColor(background);
  if (customHex is! String || !ChargePanelConfig.rgb.hasMatch(customHex)) {
    return automatic;
  }
  final rgb = int.parse(customHex.substring(1), radix: 16);
  final backgroundLuminance = background.computeLuminance();
  final light = backgroundLuminance > .18;
  final limit = light
      ? math.min(.18, (backgroundLuminance + .05) * .9 - .05)
      : math.max(.18, (backgroundLuminance + .05) / .9 - .05);
  var alpha = automatic.toARGB32() >> 24;
  var tint = Color((alpha << 24) | rgb);
  // Match the Android overlay's opacity guard for the panel's foreground text.
  while (alpha > 0) {
    final blended = Color(Color.alphaBlend(tint, background).toARGB32());
    final luminance = blended.computeLuminance();
    if (light ? luminance >= limit : luminance <= limit) break;
    alpha ~/= 2;
    tint = Color((alpha << 24) | rgb);
  }
  return tint;
}

/// Paints the sample charge level over the background.
void drawChargeWaterPreview(
  Canvas canvas,
  Size size,
  Color background,
  Object? customHex, {
  double fraction = .5,
}) {
  if (size.isEmpty) return;
  final level = size.height * (1 - fraction);
  final amplitude = fraction == 1
      ? 0.0
      : 7 * math.min(size.longestSide / 904, size.shortestSide / 572);
  final path = Path()..moveTo(0, level);
  for (var i = 1; i <= 64; i++) {
    final fraction = i / 64;
    path.lineTo(
      size.width * fraction,
      level + amplitude * math.sin(4 * math.pi * fraction),
    );
  }
  path
    ..lineTo(size.width, size.height)
    ..lineTo(0, size.height)
    ..close();
  canvas.drawPath(path, Paint()..color = _waterColor(background, customHex));
}
