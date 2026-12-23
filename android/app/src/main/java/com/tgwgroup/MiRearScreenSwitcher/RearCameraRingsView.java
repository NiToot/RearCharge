package com.tgwgroup.MiRearScreenSwitcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.Display;
import android.view.View;
import android.view.WindowInsets;

import java.util.Collections;
import java.util.Map;

/** Decorative charge telemetry in the rear display's existing camera clearance. */
public final class RearCameraRingsView extends View {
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
    private boolean enabled, knownGeometry, geometryDirty = true;
    private Map<String, Integer> preview;
    private RearCameraAlignment panel;
    private Map<String, Integer> saved;

    void previewAlignment(Map<String, Integer> geometry) {
        preview = geometry;
        geometryDirty = true;
        invalidate();
    }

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
        panel = null;
        geometryDirty = true;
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
        panel = null;
        geometryDirty = true;
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        panel = null;
        geometryDirty = true;
        if (enabled) invalidate();
        return super.onApplyWindowInsets(insets);
    }

    private void ensureGeometry() {
        Display display = getDisplay();
        int rotation = display == null ? -1 : display.getRotation();
        // A 180-degree turn can leave the size and insets unchanged.
        if (geometryDirty || rotation != geometryRotation) updateGeometry(display, rotation);
    }

    void positionLogo(RearChargeLogoView logo, boolean entering, float t,
                      float statusX, float statusY, boolean showStatus) {
        ensureGeometry();
        logo.setFrame(entering, t, panel.turns, batteryBounds, lowerBounds, paint.getStrokeWidth(),
                statusX, statusY, showStatus, enabled || preview != null);
    }

    @Override protected void onDraw(Canvas canvas) {
        if ((!enabled && preview == null) || getWidth() <= 0 || getHeight() <= 0) return;
        ensureGeometry();
        int drawWidth = RearCameraRingGeometry.drawingWidth(getWidth(), leftSafeWidth, knownGeometry);
        if (drawWidth <= 0) return;

        int level = snapshot == null ? -1 : snapshot.level;
        double temperature = snapshot == null ? Double.NaN : snapshot.temperature;
        double watts = snapshot == null ? Double.NaN : snapshot.displayWatts(0);
        int clip = canvas.save();
        if (drawWidth < getWidth()) canvas.clipRect(0, 0, drawWidth, getHeight());

        paint.setColor(preview == null ? 0x3A8290A8 : 0xBFABBAD0);
        canvas.drawOval(batteryBounds, paint);
        float battery = style.batterySweep(level);
        paint.setColor(style.batteryColor(level));
        if (battery == 360) canvas.drawOval(batteryBounds, paint);
        else if (battery > 0) canvas.drawArc(batteryBounds, -90 + angleOffset, battery, false, paint);

        float slot = RearCameraRingStyle.SLOT_SWEEP;
        paint.setColor(style.temperatureCool);
        paint.setAlpha(preview == null ? 66 : 180);
        canvas.drawArc(lowerBounds, TEMPERATURE_START + angleOffset, slot, false, paint);
        if (heatSweep > 0) {
            paint.setColor(style.temperatureColor(temperature, temperatureThreshold));
            canvas.drawArc(lowerBounds, TEMPERATURE_START + angleOffset, heatSweep, false, paint);
        }

        paint.setColor(style.powerColor);
        paint.setAlpha(preview == null ? 70 : 180);
        canvas.drawArc(lowerBounds, RearCameraRingStyle.powerStartAngle(slot) + angleOffset, slot, false, paint);
        float power = style.powerSweep(watts);
        if (power > 0) {
            paint.setColor(style.powerColor);
            canvas.drawArc(lowerBounds, RearCameraRingStyle.powerStartAngle(power) + angleOffset, power, false, paint);
        }
        canvas.restoreToCount(clip);
    }

    private void updateGeometry(Display display, int rotation) {
        if (panel == null || geometryRotation != rotation) {
            panel = new RearCameraAlignment(display);
            saved = panel.current(getContext().getSharedPreferences(RearChargeSettings.PREFERENCES, Context.MODE_PRIVATE));
        }
        geometryDirty = false;
        geometryRotation = rotation;
        angleOffset = 90 * panel.turns;
        Map<String, Integer> values = preview == null ? saved : preview;
        knownGeometry = preview != null || panel.fullWidth(values);
        int[] origin = new int[2];
        getLocationOnScreen(origin);
        ring(batteryBounds, "upper", values, origin);
        ring(lowerBounds, "lower", values, origin);
        paint.setStrokeWidth(values.get("strokeWidth"));
    }

    private void ring(RectF bounds, String name, Map<String, Integer> values, int[] origin) {
        int width = values.get("width"), height = values.get("height");
        boolean sideways = panel.turns % 2 != 0;
        float[] center = RearCameraRingGeometry.rotate(values.get(name + "X"), values.get(name + "Y"),
                panel.turns, sideways ? height : width, sideways ? width : height);
        float x = center[0] - origin[0], y = center[1] - origin[1];
        int radius = values.get(name + "RingRadius");
        bounds.set(x - radius, y - radius, x + radius, y + radius);
    }
}
