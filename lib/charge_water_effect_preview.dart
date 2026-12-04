import 'dart:math' as math;
import 'dart:ui';

/// Paints the charging preview's static 50% water level over the background.
void drawChargeWaterPreview(Canvas canvas, Size size, Color background) {
  if (size.isEmpty) return;
  final level = size.height / 2;
  final amplitude =
      5 * math.min(size.longestSide / 904, size.shortestSide / 572);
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
  canvas.drawPath(
    path,
    Paint()
      ..color = background.computeLuminance() > .18
          ? const Color(0x403CA0AA)
          : const Color(0xA61A4652),
  );
}
