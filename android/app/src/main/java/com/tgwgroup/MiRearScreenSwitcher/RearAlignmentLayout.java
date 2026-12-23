package com.tgwgroup.MiRearScreenSwitcher;

/** Button board in physical, lens-left coordinates. Ring positions use a separate transform. */
final class RearAlignmentLayout {
    static final int KEY_WIDTH = 544, KEY_HEIGHT = 500;

    // HyperOS overlays on the 904 x 572 Xiaomi 17 Pro rear panel. These gesture
    // windows are not included in the app's mandatory system gesture insets.
    private static final int HOME_HEIGHT = 84, BACK_WIDTH = 62, EDGE_GAP = 12;

    final float x, y, scale;

    private RearAlignmentLayout(float left, float top, float right, float bottom) {
        scale = Math.max(0f, Math.min((right - left) / KEY_WIDTH, (bottom - top) / KEY_HEIGHT));
        x = (left + right - KEY_WIDTH * scale) / 2;
        y = (top + bottom - KEY_HEIGHT * scale) / 2;
    }

    static RearAlignmentLayout fit(String model, int width, int height, int lensEdge,
                                   float left, float top, float right, float bottom) {
        left = Math.max(left, lensEdge + height * .06f);
        if (RearCameraRingGeometry.isXiaomi17Pro(model)) {
            float sx = width / (float) RearCameraRingGeometry.WIDTH;
            float sy = height / (float) RearCameraRingGeometry.HEIGHT;
            // Reclaim some top padding to keep the arrow keys easy to press.
            top = Math.max(top, 20 * sy);
            right = Math.min(right, width - (BACK_WIDTH + EDGE_GAP) * sx);
            bottom = Math.min(bottom, height - (HOME_HEIGHT + EDGE_GAP) * sy);
        } else {
            top = Math.max(top, height * .063f);
            right = Math.min(right, width - height * .07f);
            bottom = Math.min(bottom, height - height * .063f);
        }
        return new RearAlignmentLayout(left, top, right, bottom);
    }
}
