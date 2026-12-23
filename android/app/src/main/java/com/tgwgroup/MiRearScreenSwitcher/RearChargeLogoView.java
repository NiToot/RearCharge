package com.tgwgroup.MiRearScreenSwitcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import static com.tgwgroup.MiRearScreenSwitcher.RearChargeMotion.ease;

/** Transparent, clock-free overlay. All times are in the original preview's milliseconds. */
final class RearChargeLogoView extends View {
    private static final int PURPLE = 0xFFBD93F9, CYAN = 0xFF8BE9FD, GREEN = 0xFF50FA7B;
    // Artwork dimensions measured on the 1254 px launcher icon.
    private static final float ICON = .475f, HALF_W = 663 * ICON / 2, HALF_H = 429 * ICON / 2;
    private static final float CORNER = 106 * ICON;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader violet = halo(0xFF643ABC), blue = halo(0xFF0084D8), mint = halo(0xFF17EF7A);
    private final Shader purpleLight = halo(0xFFA67BF3), greenLight = halo(0xFF56FFB4);
    private final Shader beam = new LinearGradient(-1, 0, 1, 0,
            new int[]{0x00A375FB, 0xFFBE91FF, 0xFFD8FEFA, 0xFFBE91FF, 0x00A375FB}, null, Shader.TileMode.CLAMP);
    private final Path bolt = new Path(), border = new Path(), segment = new Path();
    private final PathMeasure contour = new PathMeasure();
    private final Matrix toWindow = new Matrix(), toPanel = new Matrix();
    private final float[] targets = new float[6], local = new float[6];
    private final float[] radii = new float[2];
    private boolean entering, showStatus, ringsEnabled;
    private int turns;
    private float t, strokePx, scale, width, height, x, y, light;

    RearChargeLogoView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        bolt.moveTo(88, -154);
        bolt.lineTo(206, -154);
        bolt.lineTo(133, -34);
        bolt.lineTo(243, -34);
        bolt.lineTo(21, 174);
        bolt.lineTo(84, 27);
        bolt.lineTo(-13, 27);
        bolt.close();
        bolt.offset(-113, -10);

        // Trace the upper half and mirror it, exactly meeting at the right edge.
        Path half = new Path();
        half.moveTo(-HALF_W, 0);
        half.arcTo(-HALF_W, -HALF_H, -HALF_W + 2 * CORNER, -HALF_H + 2 * CORNER, 180, 90, false);
        half.arcTo(HALF_W - 2 * CORNER, -HALF_H, HALF_W, -HALF_H + 2 * CORNER, 270, 90, false);
        half.lineTo(HALF_W, 0);
        contour.setPath(half, false);
    }

    void setFrame(boolean entering, float t, int turns, RectF upper, RectF lower, float strokePx,
                  float statusX, float statusY, boolean showStatus, boolean ringsEnabled) {
        this.entering = entering;
        this.t = t;
        this.turns = turns;
        this.strokePx = strokePx;
        this.showStatus = showStatus;
        this.ringsEnabled = ringsEnabled && upper != null && lower != null && !upper.isEmpty() && !lower.isEmpty();
        if (this.ringsEnabled) {
            targets[0] = upper.centerX(); targets[1] = upper.centerY();
            targets[2] = lower.centerX(); targets[3] = lower.centerY();
            radii[0] = upper.width() / 2; radii[1] = lower.width() / 2;
        }
        targets[4] = statusX; targets[5] = statusY;
        invalidate();
    }

    private static float mix(float a, float b, float amount) { return a + (b - a) * amount; }
    private static float peak(float progress) { return (float) Math.sin(Math.PI * progress); }
    private float rise(float start, float end) { return ease(start, end, t); }
    private float fall(float start, float end) { return 1 - rise(start, end); }

    private static Shader halo(int color) {
        return new RadialGradient(0, 0, 1, new int[]{color, color & 0x83FFFFFF, color & 0x00FFFFFF},
                new float[]{0, .32f, 1}, Shader.TileMode.CLAMP);
    }

    private void flare(Canvas c, float cx, float cy, float rx, float ry, Shader shader, float alpha) {
        if (alpha < .002f || rx <= 0 || ry <= 0) return;
        c.save();
        c.translate(cx, cy);
        c.scale(rx, ry);
        glow.setShader(shader);
        glow.setAlpha(Math.round(255 * alpha));
        c.drawRect(-1, -1, 1, 1, glow);
        c.restore();
    }

    private void ink(int color, float opacity, float stroke) {
        paint.setColor(color);
        paint.setAlpha(Math.round(255 * opacity));
        paint.setStyle(stroke > 0 ? Paint.Style.STROKE : Paint.Style.FILL);
        paint.setStrokeWidth(stroke);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        // Work in landscape units. Inverse-map the actual window targets so that
        // calibrated centers and radii remain pixel exact, including in portrait.
        scale = RearCameraRingGeometry.scale(turns, getWidth(), getHeight());
        width = (turns % 2 == 0 ? getWidth() : getHeight()) / scale;
        height = (turns % 2 == 0 ? getHeight() : getWidth()) / scale;
        toWindow.setTranslate(-width / 2, -height / 2);
        toWindow.postScale(scale, scale);
        toWindow.postRotate(90 * turns);
        toWindow.postTranslate(getWidth() / 2f, getHeight() / 2f);
        if (!toWindow.invert(toPanel)) return;
        toPanel.mapPoints(local, targets);
        x = width * 600 / 904;
        y = height / 2;
        light = .8f * (entering ? rise(0, 80) * fall(430, 660) : rise(18, 148) * fall(339, 450));

        canvas.save();
        canvas.concat(toWindow);
        flare(canvas, x, y, 415, 328, violet, .19f * light);
        flare(canvas, x - 128, y, 207, 214, blue, .07f * light);
        drawFrame(canvas);
        float vanish = entering ? 0 : rise(280, 393);
        drawRings(canvas, vanish);
        drawBolt(canvas, vanish);
        if (!entering && t > 359) drawBeam(canvas);
        canvas.restore();
    }

    private void drawFrame(Canvas c) {
        float opacity = entering ? rise(15, 88) * fall(519, 620) : rise(27, 91) * fall(385, 445);
        float draw = entering ? rise(18, 239) : 1;
        if (opacity <= 0 || draw <= 0) return;
        float spread = entering ? rise(307, 588) : fall(74, 245);
        float squeeze = entering ? 0 : rise(291, 421);
        float sw = mix(44 * ICON, 3.4f, (float) Math.pow(spread, .64)) * (1 - .88f * squeeze);
        c.save();
        c.translate(mix(x, width / 2, spread), y);
        border.rewind();
        if (draw < 1) {
            float end = contour.getLength() * draw;
            contour.getSegment(0, end, border, true);
            segment.rewind();
            contour.getSegment(Math.max(0, end - 23), end, segment, true);
        } else {
            float w = mix(HALF_W, width / 2 - 6, spread) * (1 - .28f * squeeze);
            float h = mix(HALF_H, height / 2 - 6, spread) * (1 - .988f * squeeze);
            float r = Math.min(Math.min(w, h), mix(CORNER, 54, spread));
            border.addRoundRect(-w, -h, w, h, r, r, Path.Direction.CW);
        }
        for (int i = 0; i < (draw < 1 ? 2 : 1); i++) {
            // Two translucent strokes approximate the glow without offscreen blur layers.
            if (light > 0) {
                ink(0xFFAB79FF, opacity * light * .085f, sw + 22 * light);
                c.drawPath(border, paint);
                ink(PURPLE, opacity * light * .18f, sw + 9 * light);
                c.drawPath(border, paint);
            }
            ink(PURPLE, opacity, sw);
            c.drawPath(border, paint);
            if (draw < 1) {
                ink(0xFFEBDDFF, opacity * peak(draw), sw * .72f);
                c.drawPath(segment, paint);
                c.scale(1, -1);
            }
        }
        c.restore();
    }

    private void drawRings(Canvas c, float vanish) {
        float alpha = entering ? rise(0, 50) * fall(598, 703) : rise(15, 76) * fall(305, 390);
        float travel = entering ? rise(371, 621) : fall(35, 202);
        if (!ringsEnabled) {
            alpha *= 1 - travel;
            travel = 0;
        }
        if (alpha <= 0 || vanish >= 1) return;
        float sw = mix(25 * ICON, strokePx / scale, travel) * (1 - .8f * vanish);
        for (int i = 0; i < 2; i++) {
            float draw = entering ? Math.min(1, rise(4, 167) * 1.15f - i * .15f) : 1;
            if (draw <= 0) continue;
            float ax = x - 190 * ICON, ay = y + (i == 0 ? -79 : 78) * ICON;
            float bend = i == 0 ? -4 : 4;
            float radius = radii[i] / scale;
            if (travel > 0 && travel < 1) {
                for (int k = 1; k <= 4; k++) {
                    float v = Math.max(0, Math.min(1, travel + (entering ? -k : k) * .027f));
                    ink(0xFF6BDEFF, alpha * .035f * (5 - k) * peak(travel), sw * .56f);
                    c.drawCircle(mix(ax, local[i * 2], v), mix(ay, local[i * 2 + 1], v) + bend * peak(v),
                            mix(49.5f * ICON, radius, v), paint);
                }
            }
            float cx = mix(ax, local[i * 2], travel);
            float cy = mix(ay, local[i * 2 + 1], travel) + bend * peak(travel);
            float r = mix(49.5f * ICON, radius, travel) * (1 - vanish);
            float start = (i == 0 ? 90 : -90) + travel * 180;
            if (light > 0) {
                ink(0xFF56DAFF, alpha * light * .12f, sw + 15 * light);
                c.drawArc(cx - r, cy - r, cx + r, cy + r, start, 360 * draw, false, paint);
                ink(CYAN, alpha * light * .25f, sw + 6 * light);
                c.drawArc(cx - r, cy - r, cx + r, cy + r, start, 360 * draw, false, paint);
            }
            ink(CYAN, alpha, sw);
            c.drawArc(cx - r, cy - r, cx + r, cy + r, start, 360 * draw, false, paint);
        }
    }

    private void drawBolt(Canvas c, float vanish) {
        float travel = entering ? rise(373, 620) : fall(32, 206);
        float draw = entering ? rise(99, 263) : 1;
        float alpha = entering ? rise(96, 170) * fall(610, 700) : rise(0, 40) * fall(289, 397);
        if (!showStatus) alpha *= 1 - travel;
        if (alpha <= 0 || draw <= 0 || vanish >= 1) return;
        float cx = x + 113 * ICON, cy = y + 10 * ICON;
        if (showStatus) {
            cx = mix(cx, local[4], travel);
            cy = mix(cy, local[5], travel) + peak(travel) * 13;
        }
        float size = ICON * (1 - .98f * (float) Math.pow(travel, .78)) * (1 - vanish);
        flare(c, cx, cy, 106 * (1 - travel) + 24, 117 * (1 - travel) + 14, mint, alpha * .135f * light);
        c.save();
        c.translate(cx, cy);
        c.scale(size, size);
        float edge = -185 + 366 * draw;
        c.clipRect(-200, -185, 200, edge);
        if (light > 0) {
            ink(0xFF39FC84, alpha * .16f * light, 22 * light);
            c.drawPath(bolt, paint);
        }
        ink(GREEN, alpha, 0);
        c.drawPath(bolt, paint);
        if (draw < 1) {
            c.clipRect(-200, edge - 20, 200, edge);
            ink(0xFFDCFFEA, alpha, 0);
            c.drawPath(bolt, paint);
        }
        c.restore();
        if (showStatus && travel > .16f) {
            float pulse = peak(travel);
            flare(c, cx, cy, 13 + 38 * pulse, 9 + 16 * pulse, greenLight, alpha * light * .46f * pulse);
            ink(GREEN, alpha, 0);
            c.drawCircle(cx, cy, (5 + 6 * pulse) * ease(.16f, .72f, travel), paint);
        }
    }

    private void drawBeam(Canvas c) {
        float k = rise(359, 425) * fall(425, 518), w = 145 * fall(405, 507);
        flare(c, x, y, 1.5f * w, 16, purpleLight, .336f * k);
        flare(c, x, y, 42, 24, greenLight, .296f * k);
        if (w <= 0) return;
        c.save();
        c.translate(x, y);
        c.scale(w, 1);
        glow.setShader(beam);
        glow.setAlpha(Math.round(255 * k));
        c.drawRect(-1, -1.6f, 1, 1.6f, glow);
        c.restore();
        ink(0xFFECFFF8, 1, 0);
        c.drawCircle(x, y, 3.1f * k, paint);
    }
}
