package com.tgwgroup.MiRearScreenSwitcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.view.Display;
import android.view.DisplayCutout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One coordinate system for the editor, the front preview and the physical rear canvas. */
final class RearCameraAlignment {
    final Map<String, Integer> defaults;
    final int turns;
    private final String source;
    private final String prefix;

    static RearCameraAlignment forDevice(Context context) {
        DisplayManager displays = context.getSystemService(DisplayManager.class);
        return new RearCameraAlignment(displays == null ? null : displays.getDisplay(1));
    }

    @SuppressWarnings("deprecation") // The user edits full rear display pixels, not the app's inset window.
    RearCameraAlignment(Display display) {
        Point size = new Point();
        if (display != null) display.getRealSize(size);
        Rect safe = new Rect();
        DisplayCutout cutout = null;
        if (display != null && Build.VERSION.SDK_INT >= 29) {
            cutout = display.getCutout();
            if (cutout != null) safe.set(cutout.getSafeInsetLeft(), cutout.getSafeInsetTop(),
                    cutout.getSafeInsetRight(), cutout.getSafeInsetBottom());
        }
        turns = RearCameraRingGeometry.clockwiseTurns(size.x, size.y, safe.left, safe.top,
                safe.right, safe.bottom, display == null ? 0 : display.getRotation());
        defaults = RearCameraRingGeometry.defaults(Build.MODEL, Math.max(size.x, size.y), Math.min(size.x, size.y));
        prefix = "lens.v1." + Build.MODEL + "." + defaults.get("width") + "x" + defaults.get("height") + ".";
        if (RearCameraRingGeometry.isXiaomi17Pro(Build.MODEL)) source = "calibrated";
        else if (cutout != null && detect(cutout)) source = "detected";
        else source = "estimated";
    }

    Map<String, Object> describe(SharedPreferences prefs, boolean live) {
        String model = RearCameraRingGeometry.isXiaomi17Pro(Build.MODEL) ? "Xiaomi 17 Pro" : Build.MODEL;
        return Map.of("model", model, "width", defaults.get("width"), "height", defaults.get("height"),
                "source", source, "defaults", defaults, "current", current(prefs), "live", live);
    }

    Map<String, Integer> current(SharedPreferences prefs) {
        if (!prefs.contains(prefix + "upperX")) return defaults;
        Map<String, ?> stored = prefs.getAll();
        Map<String, Object> values = new HashMap<>(defaults);
        for (String field : RearCameraRingGeometry.FIELDS) values.put(field, stored.get(prefix + field));
        try {
            return RearCameraRingGeometry.validate(defaults, values);
        } catch (IllegalArgumentException corrupt) {
            return defaults;
        }
    }

    // Run on the shared settings writer. commit() can change the in-memory values
    // even on a disk error, so restore just this edit's keys before reporting failure.
    boolean save(SharedPreferences prefs, Object arguments) {
        Map<String, Integer> values = RearCameraRingGeometry.validate(defaults, arguments);
        boolean reset = values.equals(defaults);
        Map<String, ?> before = prefs.getAll();
        SharedPreferences.Editor edit = prefs.edit();
        for (String field : RearCameraRingGeometry.FIELDS) {
            if (reset) edit.remove(prefix + field);
            else edit.putInt(prefix + field, values.get(field));
        }
        // The editor is only accessible once the switch is on. Persist that choice
        // together with alignment, without writing any unfinished layout or palette.
        if (before.isEmpty()) edit.putString("layout", "trend");
        edit.putBoolean(RearChargeSettings.CAMERA_RINGS_ENABLED, true);
        boolean success = false;
        try {
            success = edit.commit();
            return success;
        } finally {
            if (!success) {
                SharedPreferences.Editor restore = prefs.edit();
                for (String field : RearCameraRingGeometry.FIELDS) {
                    Object value = before.get(prefix + field);
                    if (value instanceof Integer) restore.putInt(prefix + field, (Integer) value);
                    else restore.remove(prefix + field);
                }
                String enabled = RearChargeSettings.CAMERA_RINGS_ENABLED;
                if (before.get(enabled) instanceof Boolean) restore.putBoolean(enabled, (Boolean) before.get(enabled));
                else restore.remove(enabled);
                if (before.isEmpty()) restore.remove("layout");
                restore.apply();
            }
        }
    }

    boolean fullWidth(Map<String, Integer> values) {
        // Only unidentified estimates with no override need the legacy safety clip.
        int width = defaults.get("width"), height = defaults.get("height");
        boolean preset = (width == 976 || width == 912) && height == 596;
        return !"estimated".equals(source) || preset || !values.equals(defaults) || turns != 0;
    }

    private boolean detect(DisplayCutout cutout) {
        // A single bounding rectangle can represent several cutouts along one edge.
        if (Build.VERSION.SDK_INT >= 31 && detectPair(contourBounds(cutout.getCutoutPath()))) return true;
        List<RectF> rects = new ArrayList<>();
        for (Rect rect : cutout.getBoundingRects()) rects.add(new RectF(rect));
        return detectPair(rects);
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

    private boolean detectPair(List<RectF> bounds) {
        int width = defaults.get("width"), height = defaults.get("height");
        float scale = RearCameraRingGeometry.scale(0, width, height);
        float radius = 116 * scale;
        RectF upper = null, lower = null;
        for (RectF raw : bounds) {
            float[] point = RearCameraRingGeometry.rotate(raw.centerX(), raw.centerY(), (4 - turns) % 4, width, height);
            float shorter = Math.min(raw.width(), raw.height());
            float longer = Math.max(raw.width(), raw.height());
            if (shorter < radius * 0.4f || longer > shorter * 1.25f || point[0] < 0
                    || point[0] > width * 0.35f || point[1] < 0 || point[1] > height) continue;
            float r = longer / 2;
            RectF lens = new RectF(point[0] - r, point[1] - r, point[0] + r, point[1] + r);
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
        int stroke = Math.max(1, Math.round(8 * scale));
        defaults.put("strokeWidth", stroke);
        RearCameraRingGeometry.lens(defaults, "upper", upper.centerX(), upper.centerY(),
                upper.width() / 2, upper.width() / 2 + stroke);
        RearCameraRingGeometry.lens(defaults, "lower", lower.centerX(), lower.centerY(),
                lower.width() / 2, lower.width() / 2 + stroke);
        return true;
    }
}
