package com.tgwgroup.MiRearScreenSwitcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.util.AttributeSet;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Decorative charge telemetry in the rear display's existing camera clearance. */
public final class RearCameraRingsView extends View {
    private static final float ESTIMATED_WIDTH = 904;
    private static final float ESTIMATED_CLEAR_WIDTH = ESTIMATED_WIDTH * 0.30f;
    private static final float ESTIMATED_HEIGHT = 572;
    private static final float ESTIMATED_RADIUS = 116;
    private static final float TEMPERATURE_START = 90 + RearCameraRingStyle.SLOT_GAP;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF batteryBounds = new RectF();
    private final RectF lowerBounds = new RectF();
    private final ValueAnimator heatAnimator = new ValueAnimator();
    private RearCameraRingStyle style = RearCameraRingStyle.from(Collections.emptyMap());
    private RearChargeSession.Snapshot snapshot;
    private double temperatureThreshold;
    private float heatSweep, heatTarget;
    private int leftSafeWidth, angleOffset, geometryRotation = -1;
    private boolean enabled, calibratedGeometry, geometryDirty = true;

    public RearCameraRingsView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        heatAnimator.setDuration(250);
        heatAnimator.addUpdateListener(animation -> {
            heatSweep = (float) animation.getAnimatedValue();
            invalidate();
        });
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setEffect(boolean enabled, Map<String, Object> normalizedSettings) {
        if (this.enabled != enabled) geometryDirty = true;
        this.enabled = enabled;
        style = RearCameraRingStyle.from(normalizedSettings);
        if (!enabled) finishHeatMotion();
        invalidate();
    }

    void setCameraAreaWidth(int leftSafeWidth) {
        this.leftSafeWidth = leftSafeWidth;
        geometryDirty = true;
        invalidate();
    }

    void setSnapshot(RearChargeSession.Snapshot snapshot, double temperatureThreshold) {
        boolean hadTemperature = this.snapshot != null && Double.isFinite(this.snapshot.temperature);
        this.snapshot = snapshot;
        this.temperatureThreshold = temperatureThreshold;
        double temperature = snapshot == null ? Double.NaN : snapshot.temperature;
        float target = style.temperatureSweep(temperature);
        if (!enabled || !isShown() || !hadTemperature || !Double.isFinite(temperature)) {
            heatTarget = target;
            finishHeatMotion();
        } else if (target != heatTarget) {
            heatTarget = target;
            heatAnimator.cancel();
            heatAnimator.setFloatValues(heatSweep, heatTarget);
            heatAnimator.start();
        }
        if (enabled) invalidate();
    }

    private void finishHeatMotion() {
        heatAnimator.cancel();
        heatSweep = heatTarget;
    }

    @Override protected void onDetachedFromWindow() {
        finishHeatMotion();
        super.onDetachedFromWindow();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        geometryDirty = true;
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        geometryDirty = true;
        if (enabled) invalidate();
        return super.onApplyWindowInsets(insets);
    }

    @Override protected void onDraw(Canvas canvas) {
        int clearWidth = Math.min(leftSafeWidth, getWidth());
        if (!enabled || getWidth() <= 0 || getHeight() <= 0) return;
        Display display = getDisplay();
        int rotation = display == null ? -1 : display.getRotation();
        // A 180-degree turn can leave the size and insets unchanged.
        if (geometryDirty || rotation != geometryRotation) updateGeometry(clearWidth, display, rotation);
        if (!calibratedGeometry && clearWidth <= 0) return;

        int level = snapshot == null ? -1 : snapshot.level;
        double temperature = snapshot == null ? Double.NaN : snapshot.temperature;
        double watts = snapshot == null ? Double.NaN : snapshot.displayWatts(0);
        int clip = canvas.save();
        if (!calibratedGeometry) canvas.clipRect(0, 0, clearWidth, getHeight());

        paint.setColor(0x3A8290A8);
        canvas.drawOval(batteryBounds, paint);
        float battery = style.batterySweep(level);
        paint.setColor(style.batteryColor(level));
        if (battery == 360) canvas.drawOval(batteryBounds, paint);
        else if (battery > 0) canvas.drawArc(batteryBounds, -90 + angleOffset, battery, false, paint);

        float slot = RearCameraRingStyle.SLOT_SWEEP;
        paint.setColor(style.temperatureCool);
        paint.setAlpha(66);
        canvas.drawArc(lowerBounds, TEMPERATURE_START + angleOffset, slot, false, paint);
        if (heatSweep > 0) {
            paint.setColor(style.temperatureColor(temperature, temperatureThreshold));
            canvas.drawArc(lowerBounds, TEMPERATURE_START + angleOffset, heatSweep, false, paint);
        }

        paint.setColor(style.powerColor);
        paint.setAlpha(70);
        canvas.drawArc(lowerBounds, RearCameraRingStyle.powerStartAngle(slot) + angleOffset, slot, false, paint);
        float power = style.powerSweep(watts);
        if (power > 0) {
            paint.setColor(style.powerColor);
            canvas.drawArc(lowerBounds, RearCameraRingStyle.powerStartAngle(power) + angleOffset, power, false, paint);
        }
        canvas.restoreToCount(clip);
    }

    private void updateGeometry(int clearWidth, Display display, int rotation) {
        geometryDirty = false;
        geometryRotation = rotation;
        angleOffset = 0;
        calibratedGeometry = setCalibratedCameraBounds(display, rotation);
        if (calibratedGeometry) return;
        float scaleX = clearWidth / ESTIMATED_CLEAR_WIDTH;
        float scaleY = getHeight() / ESTIMATED_HEIGHT;
        float scale = Math.min(scaleX, scaleY);
        float radius = ESTIMATED_RADIUS * scale;
        paint.setStrokeWidth(8 * scale);

        if (!setReportedCameraBounds()) {
            // Normalize the 17 Pro photo estimates inside the existing camera area.
            circle(batteryBounds, 144 * scaleX, 143 * scaleY, radius);
            circle(lowerBounds, 144 * scaleX, 408 * scaleY, radius);
        }
    }

    @SuppressWarnings("deprecation") // The calibration uses the complete logical display in pixels.
    private boolean setCalibratedCameraBounds(Display display, int rotation) {
        if (display == null || !RearCameraRingGeometry.isXiaomi17Pro(Build.MODEL)) return false;
        Point size = new Point();
        display.getRealSize(size);
        if (size.x <= 0 || size.y <= 0) return false;

        Rect insets = new Rect();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            DisplayCutout cutout = display.getCutout();
            if (cutout != null) {
                insets.set(cutout.getSafeInsetLeft(), cutout.getSafeInsetTop(),
                        cutout.getSafeInsetRight(), cutout.getSafeInsetBottom());
            }
        }
        int turns = RearCameraRingGeometry.clockwiseTurns(size.x, size.y,
                insets.left, insets.top, insets.right, insets.bottom, rotation);
        int[] origin = new int[2];
        getLocationOnScreen(origin);
        float[] upper = RearCameraRingGeometry.windowPoint(RearCameraRingGeometry.UPPER_X, RearCameraRingGeometry.UPPER_Y,
                turns, size.x, size.y, origin[0], origin[1]);
        float[] lower = RearCameraRingGeometry.windowPoint(RearCameraRingGeometry.LOWER_X, RearCameraRingGeometry.LOWER_Y,
                turns, size.x, size.y, origin[0], origin[1]);
        float scale = RearCameraRingGeometry.scale(turns, size.x, size.y);
        circle(batteryBounds, upper[0], upper[1], RearCameraRingGeometry.UPPER_RING_RADIUS * scale);
        circle(lowerBounds, lower[0], lower[1], RearCameraRingGeometry.LOWER_RING_RADIUS * scale);
        paint.setStrokeWidth(RearCameraRingGeometry.STROKE_WIDTH * scale);
        angleOffset = 90 * turns;
        return true;
    }

    @SuppressWarnings("deprecation") // The cutout is in display coordinates, which can exceed the window's bounds.
    private boolean setReportedCameraBounds() {
        if (Build.VERSION.SDK_INT < 29) return false;
        Display display = getDisplay();
        DisplayCutout cutout = display == null ? null : display.getCutout();
        if (cutout == null) return false;
        Point displaySize = new Point();
        display.getRealSize(displaySize);
        if (displaySize.x <= 0 || displaySize.y <= 0) return false;
        int[] location = new int[2];
        getLocationOnScreen(location);
        // On a single edge, Android may report one bounding rectangle for multiple cutouts.
        if (Build.VERSION.SDK_INT >= 31 && setCameraPair(contourBounds(cutout.getCutoutPath()), displaySize, location)) {
            return true;
        }
        List<RectF> bounds = new ArrayList<>();
        for (Rect rect : cutout.getBoundingRects()) bounds.add(new RectF(rect));
        return setCameraPair(bounds, displaySize, location);
    }

    @SuppressWarnings("deprecation") // The one-argument computeBounds requires API 36.
    private static List<RectF> contourBounds(Path path) {
        if (path == null) return Collections.emptyList();
        List<RectF> result = new ArrayList<>();
        PathMeasure measure = new PathMeasure(path, false);
        Path contour = new Path();
        do {
            if (measure.getSegment(0, measure.getLength(), contour, true)) {
                RectF bounds = new RectF();
                contour.computeBounds(bounds, false);
                result.add(bounds);
                contour.rewind();
            }
        } while (measure.nextContour());
        return result;
    }

    private boolean setCameraPair(List<RectF> bounds, Point displaySize, int[] location) {
        float displayScale = Math.min(displaySize.x / ESTIMATED_WIDTH, displaySize.y / ESTIMATED_HEIGHT);
        float radius = ESTIMATED_RADIUS * displayScale;
        RectF upper = null;
        RectF lower = null;
        for (RectF lens : bounds) {
            float shorter = Math.min(lens.width(), lens.height());
            float longer = Math.max(lens.width(), lens.height());
            if (shorter < radius * 0.4f || longer > shorter * 1.25f || lens.centerX() < 0
                    || lens.centerX() > displaySize.x * 0.35f || lens.centerY() < 0 || lens.centerY() > displaySize.y) continue;
            if (upper == null) upper = lens;
            else if (lower == null) lower = lens;
            else return false;
        }
        if (upper == null || lower == null || Math.abs(upper.centerX() - lower.centerX()) > radius * 0.5f) return false;
        if (upper.centerY() > lower.centerY()) {
            RectF swap = upper;
            upper = lower;
            lower = swap;
        }
        if (upper.bottom > lower.top) return false;
        setReportedRing(batteryBounds, upper, location);
        setReportedRing(lowerBounds, lower, location);
        return true;
    }

    private void setReportedRing(RectF bounds, RectF lens, int[] location) {
        float radius = Math.max(lens.width(), lens.height()) / 2 + paint.getStrokeWidth();
        circle(bounds, lens.centerX() - location[0], lens.centerY() - location[1], radius);
    }

    private static void circle(RectF bounds, float x, float y, float radius) {
        bounds.set(x - radius, y - radius, x + radius, y + radius);
    }
}
