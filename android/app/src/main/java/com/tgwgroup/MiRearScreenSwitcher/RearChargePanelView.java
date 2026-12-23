package com.tgwgroup.MiRearScreenSwitcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import androidx.core.graphics.ColorUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Draws only inside the activity's measured camera-safe area. */
public final class RearChargePanelView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Map<String, Object> profile = RearChargeSettings.profile(RearChargeSettings.fromStored(Map.of()));
    private RearChargeSession.Snapshot data;
    private final RearChargeChart chart = new RearChargeChart();
    private RearChargeChart.Frame chartFrame = chart.update(null, 1);
    private int ink;
    private float textScale;
    private static final float STATUS_X = 29, STATUS_Y = 32;

    private float panelScale() {
        return Math.min(getWidth() / 600f, getHeight() / 500f);
    }

    /** Same origin, safe margins and translation as the real charging indicator. */
    boolean statusPosition(PointF point) {
        float scale = panelScale();
        point.set(getX() + (getWidth() - scale * 600) / 2 + scale * STATUS_X,
                getY() + (getHeight() - scale * 500) / 2 + scale * STATUS_Y);
        return on("showStatus") || ChargingService.temperatureAlertActive();
    }

    public RearChargePanelView(Context context, AttributeSet attributes) {
        super(context, attributes);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    void setProfile(Map<String, Object> settings) {
        profile = settings;
        chartFrame = chart.update(data, multiplier());
        invalidate();
    }

    void setSnapshot(RearChargeSession.Snapshot snapshot) {
        data = snapshot;
        chartFrame = chart.update(snapshot, multiplier());
        setContentDescription(powerLabel() + " " + power()
                + ", " + label("panel_metric_level") + " " + metric("level")
                + ", " + label("panel_metric_temperature") + " " + metric("temperature"));
        invalidate();
    }

    private String label(String key) {
        switch (key) {
            case "panel_metric_average": return getResources().getString(R.string.panel_metric_average);
            case "panel_metric_none": return getResources().getString(R.string.panel_metric_none);
            case "panel_metric_level": return getResources().getString(R.string.panel_metric_level);
            case "panel_metric_temperature": return getResources().getString(R.string.panel_metric_temperature);
            case "panel_metric_elapsed": return getResources().getString(R.string.panel_metric_elapsed);
            case "panel_metric_peak": return getResources().getString(R.string.panel_metric_peak);
            case "panel_metric_current": return getResources().getString(R.string.panel_metric_current);
            case "panel_metric_voltage": return getResources().getString(R.string.panel_metric_voltage);
            case "panel_state_charging": return getResources().getString(R.string.panel_state_charging);
            case "panel_state_discharging": return getResources().getString(R.string.panel_state_discharging);
            case "panel_state_full": return getResources().getString(R.string.panel_state_full);
            case "panel_state_paused": return getResources().getString(R.string.panel_state_paused);
            case "panel_state_unknown": return getResources().getString(R.string.panel_state_unknown);
            case "panel_power": return getResources().getString(R.string.panel_power);
            case "panel_power_smoothed": return getResources().getString(R.string.panel_power_smoothed);
            case "panel_recent": return getResources().getString(R.string.panel_recent);
            case "panel_now": return getResources().getString(R.string.panel_now);
            case "panel_power_smoothed5": return getResources().getString(R.string.panel_power_smoothed5);
            case "panel_swipe": return getResources().getString(R.string.panel_swipe);
            case "panel_swipe_back": return getResources().getString(R.string.panel_swipe_back);
            case "panel_eta": return getResources().getString(data != null && data.etaSource.equals("system")
                    ? R.string.panel_eta : R.string.panel_eta_estimated);
            case "panel_eta_learning": return getResources().getString(R.string.panel_eta_learning);
            case "panel_minutes": return getResources().getString(R.string.panel_minutes);
            case "panel_raw_power": return getResources().getString(R.string.panel_raw_power);
            case "panel_cells": return getResources().getString(R.string.panel_cells);
            case "panel_unknown": return getResources().getString(R.string.panel_unknown);
            case "panel_multiplier": return getResources().getString(R.string.panel_multiplier);
            case "panel_range": return getResources().getString(R.string.panel_range);
            case "panel_details": return getResources().getString(R.string.panel_details);
            default: return key;
        }
    }
    private int color(String key) { return Color.parseColor((String) profile.get(key)); }
    private boolean on(String key) { return Boolean.TRUE.equals(profile.get(key)); }
    private String value(String key) { return (String) profile.get(key); }
    private String format(double n, String unit, int decimals) {
        return Double.isFinite(n) ? String.format(Locale.getDefault(), "%." + decimals + "f%s", n == 0 ? 0 : n, unit) : "—";
    }
    private double multiplier() { return Double.parseDouble(value("powerMultiplier")); }
    private int averageSeconds() { return value("smoothing").equals("5s") ? 5 : value("smoothing").equals("3s") ? 3 : 0; }
    private String powerLabel() { return label(averageSeconds() == 5 ? "panel_power_smoothed5" : averageSeconds() == 3 ? "panel_power_smoothed" : "panel_power"); }
    private String power() { return format(data == null ? Double.NaN : RearChargeReadings.magnitude(data.displayWatts(averageSeconds())) * multiplier(), " W", 1); }
    private String metric(String name) {
        if (data == null) return "—";
        switch (name) {
            case "level": return data.level < 0 ? "—" : data.level + "%";
            case "temperature": return format(data.temperature, " °C", 1);
            case "average": return format(RearChargeReadings.magnitude(data.displayWatts(3)) * multiplier(), " W", 1);
            case "eta": return data.etaMs < 0 ? (data.state.equals("charging") ? label("panel_eta_learning") : "—") : data.state.equals("full") ? label("panel_state_full") : Math.max(1, (data.etaMs + 59999) / 60000) + " " + label("panel_minutes");
            case "peak": return format(data.peak * multiplier(), " W", 1);
            case "current": return format(RearChargeReadings.magnitude(data.amps), " A", 2);
            case "voltage": return format(data.volts, " V", 2);
            case "elapsed":
                long seconds = data.elapsedMs / 1000;
                return seconds < 3600 ? String.format(Locale.getDefault(), "%02d:%02d", seconds / 60, seconds % 60)
                        : String.format(Locale.getDefault(), "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
            default: return "—";
        }
    }

    private void text(Canvas c, String s, float x, float y, float width, float height, float size, int color, boolean bold, boolean center) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTypeface(bold ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.create("sans-serif", Typeface.NORMAL));
        paint.setTextSize(size * textScale);
        Paint.FontMetrics fm = paint.getFontMetrics();
        float ratio = Math.min(1, Math.min(width / Math.max(1, paint.measureText(s)), height / (fm.descent - fm.ascent)));
        paint.setTextSize(paint.getTextSize() * ratio);
        fm = paint.getFontMetrics();
        c.drawText(s, x + (center ? (width - paint.measureText(s)) / 2 : 0), y + (height - fm.descent - fm.ascent) / 2, paint);
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (getWidth() <= 0 || getHeight() <= 0) return;
        ink = ColorUtils.calculateLuminance(color("background")) > .18 ? Color.rgb(25, 26, 33) : Color.rgb(248, 248, 242);
        textScale = value("textSize").equals("large") ? 1.15f : value("textSize").equals("small") ? .85f : 1f;
        float scale = panelScale();
        canvas.save();
        canvas.translate((getWidth() - scale * 600) / 2, (getHeight() - scale * 500) / 2);
        canvas.scale(scale, scale);
        List<String> fields = RearChargeSettings.visibleMetrics(profile);
        boolean hot = ChargingService.temperatureAlertActive();
        int warning = ColorUtils.calculateLuminance(color("background")) > .18 ? Color.rgb(156, 78, 0) : Color.rgb(255, 184, 108);
        if (hot || on("showStatus")) {
            String state = data == null ? "unknown" : data.state;
            int statusColor = hot ? warning : color("levelColor");
            paint.setStyle(Paint.Style.FILL); paint.setColor(statusColor);
            canvas.drawCircle(STATUS_X, STATUS_Y, 5, paint);
            text(canvas, hot ? getResources().getString(R.string.panel_temperature_alert) : label("panel_state_" + state),
                    44, 12, 390, 40, 24, hot ? warning : ink, false, false);
        }
        boolean ring = value("layout").equals("ring") && on("showRing");
        if (on("showChart")) drawChart(canvas, ring);
        if (fields.contains("level") && !ring)
            text(canvas, metric("level"), 460, 12, 114, 40, 28, color("levelColor"), true, false);
        if (ring) {
            RectF bounds = new RectF(26, 72, 174, 220);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(9); paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(ColorUtils.setAlphaComponent(ink, 35)); canvas.drawOval(bounds, paint);
            if (data != null && data.level >= 0) {
                paint.setColor(color("levelColor")); canvas.drawArc(bounds, -90, 360f * data.level / 100, false, paint);
            }
            text(canvas, metric("level"), 34, 111, 132, 57, 39, color("levelColor"), true, true);
            text(canvas, label("panel_metric_level"), 34, 167, 132, 28, 20, ink, false, true);
        }
        if (fields.contains("power")) {
            float x = ring ? 207 : 26, width = ring ? 367 : 548;
            text(canvas, power(), x, 82, width, 116, ring ? 72 : value("layout").equals("classic") ? 108 : 94,
                    color("powerColor"), true, false);
        }
        List<String> grid = new ArrayList<>(), footer = new ArrayList<>();
        for (String name : fields) {
            if (List.of("current", "voltage", "peak", "average").contains(name)) grid.add(name);
            if (List.of("temperature", "elapsed", "eta").contains(name)) footer.add(name);
        }
        for (int i = 0; i < grid.size(); i++) {
            float x = 26 + (i % 2) * 284, y = 262 + (i / 2) * 80;
            text(canvas, label("panel_metric_" + grid.get(i)), x, y, 264, 30, 27, ink, false, false);
            text(canvas, metric(grid.get(i)), x, y + 32, 264, 45, 41, color("detailColor"), true, false);
        }
        for (int i = 0; i < footer.size(); i++) {
            String name = footer.get(i);
            float width = 548f / footer.size(), x = 26 + i * width;
            text(canvas, label(name.equals("eta") ? "panel_eta" : "panel_metric_" + name), x, 428, width - 10, 30, 25, ink, false, false);
            text(canvas, metric(name), x, 461, width - 10, 38, 34,
                    name.equals("temperature") ? hot ? warning : color("temperatureColor") : color("detailColor"), true, false);
        }
        canvas.restore();
    }

    private void drawChart(Canvas canvas, boolean ring) {
        if (chartFrame.points.isEmpty()) return;
        float left = ring ? 207 : 26, width = 574 - left, top = 146, bottom = 246;
        Path line = new Path(), fill = new Path();
        float lastX = left, lastY = bottom;
        boolean started = false;
        for (RearChargeChart.Point point : chartFrame.points) {
            float x = left + point.x * width, y = bottom - point.y * (bottom - top);
            if (!point.connect) {
                if (started) { fill.lineTo(lastX, bottom); fill.close(); }
                line.moveTo(x, y);
                fill.moveTo(x, bottom); fill.lineTo(x, y);
            } else { line.lineTo(x, y); fill.lineTo(x, y); }
            started = true; lastX = x; lastY = y;
        }
        fill.lineTo(lastX, bottom); fill.close();
        int chartColor = color("chartColor");
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(chartColor);
        paint.setShader(new LinearGradient(0, top, 0, bottom,
                ColorUtils.setAlphaComponent(chartColor, 55), ColorUtils.setAlphaComponent(chartColor, 0), Shader.TileMode.CLAMP));
        canvas.drawPath(fill, paint);
        paint.setShader(null);
        paint.setColor(ColorUtils.setAlphaComponent(chartColor, 205));
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.5f);
        paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
        canvas.drawPath(line, paint);
        if (chartFrame.latestFresh) {
            paint.setStyle(Paint.Style.FILL); paint.setColor(chartColor);
            canvas.drawCircle(lastX, lastY, 3.5f, paint);
        }
    }
}
