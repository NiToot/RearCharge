package com.tgwgroup.MiRearScreenSwitcher;

import java.util.HashMap;
import java.util.Map;

/** All user adjustments are in physical landscape pixels with the lenses on the left. */
final class RearCameraRingGeometry {
    static final int WIDTH = 904, HEIGHT = 572;

    // Refined against a photo of the lenses aligned to the 904×572 display output.
    static final int UPPER_X = 150, UPPER_Y = 144;
    // The lower footprint was fitted using the confirmed upper ring as the alignment reference.
    static final int LOWER_X = 147, LOWER_Y = 425;
    static final int UPPER_LENS_RADIUS = 134, LOWER_LENS_RADIUS = 133;
    static final int UPPER_RING_RADIUS = 138, LOWER_RING_RADIUS = 136;
    // The exposed strip fits a thin stroke with room between the two surrounds.
    static final int STROKE_WIDTH = 5;
    static final String[] FIELDS = {"upperX", "upperY", "upperRingRadius", "lowerX", "lowerY", "lowerRingRadius"};

    static boolean isXiaomi17Pro(String model) {
        return "25098PN5AC".equalsIgnoreCase(model) || "Xiaomi 17 Pro".equalsIgnoreCase(model);
    }

    static int drawingWidth(int windowWidth, int cameraAreaWidth, boolean knownGeometry) {
        return knownGeometry ? windowWidth : Math.max(0, Math.min(cameraAreaWidth, windowWidth));
    }

    static Map<String, Integer> preview() {
        return defaults("Xiaomi 17 Pro", WIDTH, HEIGHT);
    }

    static Map<String, Integer> defaults(String model, int width, int height) {
        // Only use the demo sizes when no real display is available. Wider panels
        // add space to the right of the lenses, not between the lenses and the edge.
        if (width < 48 || height < 48) {
            boolean max = "Xiaomi 17 Pro Max".equalsIgnoreCase(model) || "Xiaomi 18 Pro Max".equalsIgnoreCase(model);
            boolean pro18 = "Xiaomi 18 Pro".equalsIgnoreCase(model);
            width = max ? 976 : pro18 ? 912 : WIDTH;
            height = max || pro18 ? 596 : HEIGHT;
        }
        float s = scale(0, width, height);
        float sx = isXiaomi17Pro(model) ? width / (float) WIDTH : s;
        float sy = height / (float) HEIGHT;
        Map<String, Integer> geometry = new HashMap<>();
        geometry.put("width", width);
        geometry.put("height", height);
        geometry.put("strokeWidth", Math.max(1, Math.round(STROKE_WIDTH * s)));
        lens(geometry, "upper", UPPER_X * sx, UPPER_Y * sy, UPPER_LENS_RADIUS * s, UPPER_RING_RADIUS * s);
        lens(geometry, "lower", LOWER_X * sx, LOWER_Y * sy, LOWER_LENS_RADIUS * s, LOWER_RING_RADIUS * s);
        return geometry;
    }

    static void lens(Map<String, Integer> target, String name, float x, float y, float lens, float radius) {
        target.put(name + "LensX", Math.round(x));
        target.put(name + "LensY", Math.round(y));
        target.put(name + "LensRadius", Math.round(lens));
        target.put(name + "X", Math.round(x));
        target.put(name + "Y", Math.round(y));
        target.put(name + "RingRadius", Math.max(12, Math.min(target.get("height") / 2, Math.round(radius))));
    }

    static Map<String, Integer> validate(Map<String, Integer> base, Object input) {
        if (!(input instanceof Map)) throw new IllegalArgumentException("Missing alignment");
        Map<?, ?> values = (Map<?, ?>) input;
        if (!base.get("width").equals(values.get("width")) || !base.get("height").equals(values.get("height")))
            throw new IllegalArgumentException("Rear display size changed");
        Map<String, Integer> result = new HashMap<>(base);
        for (String field : FIELDS) {
            Object value = values.get(field);
            boolean radius = field.endsWith("Radius");
            int max = radius ? base.get("height") / 2 : base.get(field.endsWith("X") ? "width" : "height");
            if (!(value instanceof Integer) || (int) value < (radius ? 12 : 0) || (int) value > max)
                throw new IllegalArgumentException("Invalid " + field);
            result.put(field, (int) value);
        }
        return result;
    }

    static float[] rotate(float x, float y, int turns, int width, int height) {
        switch (turns) {
            case 1: return new float[]{width - y, x};
            case 2: return new float[]{width - x, height - y};
            case 3: return new float[]{y, height - x};
            default: return new float[]{x, y};
        }
    }

    static int clockwiseTurns(int width, int height, int left, int top, int right, int bottom, int rotation) {
        // The cutout edge identifies which way the physical panel is facing.
        if (width >= height) {
            if (left != right) return right > left ? 2 : 0;
            return rotation == 2 ? 2 : 0;
        }
        if (top != bottom) return top > bottom ? 1 : 3;
        return rotation == 1 ? 3 : 1;
    }

    static float scale(int turns, int width, int height) {
        boolean sideways = (turns % 2) != 0;
        return Math.min(width / (float) (sideways ? HEIGHT : WIDTH), height / (float) (sideways ? WIDTH : HEIGHT));
    }

    static float[] windowPoint(float panelX, float panelY, int turns, int width, int height, int windowX, int windowY) {
        float x = panelX * (turns % 2 == 0 ? width : height) / WIDTH;
        float y = panelY * (turns % 2 == 0 ? height : width) / HEIGHT;
        float[] result = rotate(x, y, turns, width, height);
        result[0] -= windowX;
        result[1] -= windowY;
        return result;
    }
}
