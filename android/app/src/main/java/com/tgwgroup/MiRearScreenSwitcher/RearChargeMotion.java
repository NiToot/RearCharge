package com.tgwgroup.MiRearScreenSwitcher;

/** Keyframes use the original logo preview clock. Only elapsed time is slowed down. */
final class RearChargeMotion {
    private static final int MS_PER_PREVIEW_MS = 4;
    final boolean entering;
    final int durationMs;
    private final float from, to;

    private RearChargeMotion(boolean entering, float from, float to) {
        this.entering = entering;
        this.from = from;
        this.to = to;
        durationMs = Math.round(Math.abs(to - from) * MS_PER_PREVIEW_MS);
    }

    static RearChargeMotion enter() {
        return new RearChargeMotion(true, 0, 760);
    }

    static RearChargeMotion exit(RearChargeMotion entry, long elapsedMs) {
        if (entry == null || elapsedMs >= entry.durationMs) return new RearChargeMotion(false, 0, 520);
        // An interrupted entrance has no equivalent exit keyframe. Retrace
        // exactly what was drawn, at the same speed, without flashing readings.
        return new RearChargeMotion(true, entry.timeAt(elapsedMs), 0);
    }

    float timeAt(long elapsedMs) {
        if (elapsedMs >= durationMs) return to;
        float delta = Math.max(0L, elapsedMs) / (float) MS_PER_PREVIEW_MS;
        return from + (to < from ? -delta : delta);
    }

    static float ease(float start, float end, float t) {
        float v = Math.max(0, Math.min(1, (t - start) / (end - start)));
        return v * v * (3 - 2 * v);
    }

    float data(float t) { return entering ? ease(539, 747, t) : 1 - ease(0, 110, t); }
    float water(float t) { return entering ? ease(550, 760, t) : 1 - ease(0, 102, t); }
    float rings(float t) { return entering ? ease(604, 704, t) : 1 - ease(0, 66, t); }
    float background(float t) { return entering ? ease(0, 140, t) : 1 - ease(305, 520, t); }
}
