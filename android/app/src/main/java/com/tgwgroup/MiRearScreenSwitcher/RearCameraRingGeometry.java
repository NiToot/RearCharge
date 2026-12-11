package com.tgwgroup.MiRearScreenSwitcher;

import java.util.Map;

/** Camera geometry in the Xiaomi 17 Pro's landscape rear panel pixels. */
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

    static boolean isXiaomi17Pro(String model) {
        return "25098PN5AC".equalsIgnoreCase(model) || "Xiaomi 17 Pro".equalsIgnoreCase(model);
    }

    static Map<String, Integer> preview() {
        return Map.ofEntries(Map.entry("width", WIDTH), Map.entry("height", HEIGHT),
                Map.entry("upperX", UPPER_X), Map.entry("upperY", UPPER_Y),
                Map.entry("lowerX", LOWER_X), Map.entry("lowerY", LOWER_Y),
                Map.entry("upperLensRadius", UPPER_LENS_RADIUS), Map.entry("lowerLensRadius", LOWER_LENS_RADIUS),
                Map.entry("upperRingRadius", UPPER_RING_RADIUS), Map.entry("lowerRingRadius", LOWER_RING_RADIUS),
                Map.entry("strokeWidth", STROKE_WIDTH));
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
        float x = panelX / WIDTH;
        float y = panelY / HEIGHT;
        switch (turns) {
            case 1: return new float[]{(1 - y) * width - windowX, x * height - windowY};
            case 2: return new float[]{(1 - x) * width - windowX, (1 - y) * height - windowY};
            case 3: return new float[]{y * width - windowX, (1 - x) * height - windowY};
            default: return new float[]{x * width - windowX, y * height - windowY};
        }
    }
}
