package com.tgwgroup.MiRearScreenSwitcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.AttributeSet;
import android.util.Log;
import android.view.Choreographer;
import android.view.Display;
import android.view.View;
import androidx.core.graphics.ColorUtils;

/** A full-window water background laid out independently of the charging readings. */
public final class RearChargeWaterView extends View implements SensorEventListener {
    private final LiquidSurface surface = LiquidSurface.rearCharge();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float[] mappedMotion = new float[3];
    private final SensorManager sensors;
    private final Choreographer.FrameCallback frame = this::advance;
    private boolean enabled, active, animating, reducedMotion, sensorsRegistered;
    private int level;
    private float scale = 1;
    private long lastFrameNanos, sensorStartNanos, lastGyroNanos;

    public RearChargeWaterView(Context context, AttributeSet attributes) {
        super(context, attributes);
        sensors = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setEffect(boolean enabled, int backgroundColor, String customHex) {
        int tint = waterColor(backgroundColor, customHex);
        if (this.enabled == enabled && paint.getColor() == tint) return;
        this.enabled = enabled;
        paint.setColor(tint);
        updateAnimation();
        invalidate();
    }

    private static int waterColor(int backgroundColor, String customHex) {
        double backgroundLuminance = ColorUtils.calculateLuminance(backgroundColor);
        boolean light = backgroundLuminance > .18;
        if (customHex.isEmpty()) return light ? 0x403CA0AA : 0xA61A4652;

        int alpha = light ? 0x40 : 0xA6;
        int rgb = Color.parseColor(customHex) & 0xFFFFFF;
        // Allow the selected hue to remain visible near the text color cutoff with at least 90% of the original contrast.
        double limit = light ? Math.min(.18, (backgroundLuminance + .05) * .9 - .05)
                : Math.max(.18, (backgroundLuminance + .05) / .9 - .05);
        while (alpha > 0) {
            int blended = Color.rgb(blendChannel(Color.red(backgroundColor), Color.red(rgb), alpha),
                    blendChannel(Color.green(backgroundColor), Color.green(rgb), alpha),
                    blendChannel(Color.blue(backgroundColor), Color.blue(rgb), alpha));
            double luminance = ColorUtils.calculateLuminance(blended);
            if (light ? luminance >= limit : luminance <= limit) break;
            alpha /= 2;
        }
        return (alpha << 24) | rgb;
    }

    private static int blendChannel(int background, int water, int alpha) {
        // Round to the nearest 8-bit value, matching the Flutter preview.
        return (background * (255 - alpha) + water * alpha + 127) / 255;
    }

    void setActive(boolean pageVisible) {
        if (active == pageVisible) return;
        active = pageVisible;
        updateAnimation();
    }

    void setLevel(int batteryPercent) {
        int next = batteryPercent >= 0 && batteryPercent <= 100 ? batteryPercent : 0;
        if (next != level) {
            level = next;
            surface.setFill(level / 100f);
            invalidate();
        }
        updateAnimation();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) {
            scale = Math.min(Math.max(w, h) / 904f, Math.min(w, h) / 572f);
            surface.resize(w / scale, h / scale);
        }
        updateAnimation();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateAnimation();
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) updateAnimation(); else stopAnimation();
    }

    @Override protected void onDetachedFromWindow() {
        stopAnimation();
        super.onDetachedFromWindow();
    }

    private boolean displayIsOn() {
        Display display = getDisplay();
        return display != null && display.getState() == Display.STATE_ON;
    }

    private void updateAnimation() {
        if (!enabled || !active || level == 0 || level == 100 || !isAttachedToWindow()
                || !isShown() || getWindowVisibility() != VISIBLE || getWidth() == 0 || getHeight() == 0
                || !displayIsOn()) {
            stopAnimation();
            return;
        }
        boolean reduce = Build.VERSION.SDK_INT >= 26 ? !ValueAnimator.areAnimatorsEnabled()
                : Settings.Global.getFloat(getContext().getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1) == 0;
        if (reducedMotion != reduce) {
            reducedMotion = reduce;
            invalidate();
        }
        if (reducedMotion) {
            stopAnimation();
        } else if (!animating) {
            animating = true;
            if (sensors != null) {
                sensorStartNanos = SystemClock.elapsedRealtimeNanos();
                sensorsRegistered = registerSensor(Sensor.TYPE_ACCELEROMETER);
                if (sensorsRegistered) registerSensor(Sensor.TYPE_GYROSCOPE);
            }
            Choreographer.getInstance().postFrameCallback(frame);
        }
    }

    private boolean registerSensor(int type) {
        try {
            Sensor sensor = sensors.getDefaultSensor(type, false);
            return sensor != null && sensors.registerListener(this, sensor, 33_333);
        } catch (RuntimeException error) {
            Log.w("RearChargeWaterView", "Motion sensor unavailable", error);
            return false;
        }
    }

    private void stopAnimation() {
        if (!animating) return;
        animating = false;
        Choreographer.getInstance().removeFrameCallback(frame);
        if (sensorsRegistered) {
            sensors.unregisterListener(this);
            sensorsRegistered = false;
        }
        lastFrameNanos = lastGyroNanos = 0;
        surface.resetClock();
        surface.setAngularRate(0);
    }

    private void advance(long frameNanos) {
        if (!animating) return;
        if (!displayIsOn()) {
            stopAnimation();
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) {
            reducedMotion = true;
            stopAnimation();
            invalidate();
            return;
        }
        if (lastGyroNanos != 0 && SystemClock.elapsedRealtimeNanos() - lastGyroNanos > 150_000_000L) {
            lastGyroNanos = 0;
            surface.setAngularRate(0);
        }
        if (lastFrameNanos != 0) {
            surface.advance(Math.min(1f / 15, (frameNanos - lastFrameNanos) * 1e-9f));
            invalidate();
        }
        lastFrameNanos = frameNanos;
        Choreographer.getInstance().postFrameCallbackDelayed(frame, 25);
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (!animating || event.timestamp < sensorStartNanos) return;
        Display display = getDisplay();
        if (display == null) return;
        int rotation = display.getRotation();
        boolean rear = display.getDisplayId() != Display.DEFAULT_DISPLAY;
        float[] values = event.values;
        if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            // Convert specific force to apparent gravity, then use Canvas Y down.
            LiquidMotion.map(-values[0], -values[1], -values[2], rotation, rear, mappedMotion);
            surface.setGravity(mappedMotion[0], -mappedMotion[1]);
        } else if (event.sensor.getType() == Sensor.TYPE_GYROSCOPE) {
            LiquidMotion.map(values[0], values[1], values[2], rotation, rear, mappedMotion);
            // Apparent down rotates in the opposite direction from the screen.
            surface.setAngularRate(-mappedMotion[2]);
            lastGyroNanos = event.timestamp;
        }
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    @Override protected void onDraw(Canvas canvas) {
        if (!enabled || level == 0) return;
        if (level == 100 || reducedMotion) {
            canvas.drawRect(0, getHeight() * (1 - level / 100f), getWidth(), getHeight(), paint);
            return;
        }
        if (surface.count() == 0) return;
        path.rewind();
        path.moveTo(surface.x[0] * scale, surface.y[0] * scale);
        for (int i = 1; i < surface.count(); i++) {
            path.lineTo(surface.x[i] * scale, surface.y[i] * scale);
        }
        path.close();
        canvas.drawPath(path, paint);
    }
}
