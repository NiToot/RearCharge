package com.tgwgroup.MiRearScreenSwitcher;

import java.util.HashMap;
import java.util.Map;

/** A private copy of the rear panel geometry. Only Apply passes a snapshot to the host. */
final class RearAlignmentDraft {
    enum Target { BOTH, UPPER, LOWER }
    private static final String[] LENSES = {"upper", "lower"};
    private final Map<String, Integer> defaults;
    private final Map<String, Integer> values;
    private int offsetX, offsetY;
    private Target target = Target.BOTH;

    RearAlignmentDraft(Map<String, Integer> defaults, Map<String, Integer> current) {
        this.defaults = new HashMap<>(defaults);
        values = RearCameraRingGeometry.validate(defaults, current);
    }

    int get(String key) { return values.get(key); }
    Map<String, Integer> snapshot() { return new HashMap<>(values); }
    Target target() { return target; }
    void select(Target target) { this.target = target; }
    private String selected() { return target == Target.UPPER ? "upper" : "lower"; }

    int x() { return target == Target.BOTH ? offsetX : delta("X"); }
    int y() { return target == Target.BOTH ? offsetY : delta("Y"); }
    private int delta(String axis) {
        String key = selected() + axis;
        return get(key) - defaults.get(key);
    }

    int radius() { return get(selected() + "RingRadius"); }

    void move(int dx, int dy) {
        // Clamp once for both lenses so hitting an edge never changes their separation.
        for (String lens : LENSES) {
            if (target != Target.BOTH && !lens.equals(selected())) continue;
            int x = get(lens + "X"), y = get(lens + "Y");
            dx = Math.max(-x, Math.min(dx, get("width") - x));
            dy = Math.max(-y, Math.min(dy, get("height") - y));
        }
        if (target == Target.BOTH) {
            offsetX += dx;
            offsetY += dy;
        }
        if (target != Target.LOWER) translate("upper", dx, dy);
        if (target != Target.UPPER) translate("lower", dx, dy);
    }

    private void translate(String lens, int dx, int dy) {
        values.put(lens + "X", get(lens + "X") + dx);
        values.put(lens + "Y", get(lens + "Y") + dy);
    }

    void resize(int delta) {
        if (target == Target.BOTH) return;
        values.put(selected() + "RingRadius", Math.max(12, Math.min(get("height") / 2, radius() + delta)));
    }

    void reset() {
        for (String key : RearCameraRingGeometry.FIELDS) {
            if (target == Target.BOTH || key.startsWith(selected())) values.put(key, defaults.get(key));
        }
        offsetX = offsetY = 0;
    }
}
