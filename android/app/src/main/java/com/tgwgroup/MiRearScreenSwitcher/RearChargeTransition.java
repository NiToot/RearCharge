package com.tgwgroup.MiRearScreenSwitcher;

import android.graphics.Color;
import android.graphics.PointF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.View;
import android.widget.FrameLayout;
import androidx.core.graphics.ColorUtils;

/** Composes the logo over the existing rear layers; it never launches or wakes a display. */
final class RearChargeTransition {
    private static final int LOGO_BACKGROUND = 0xFF0A0B10;
    private final FrameLayout container;
    private final RearChargePanelView panel;
    private final RearChargeWaterView water;
    private final RearCameraRingsView rings;
    private final RearChargeLogoView logo;
    private final PointF status = new PointF();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int background;
    private Playback active;

    RearChargeTransition(FrameLayout container, RearChargePanelView panel,
                         RearChargeWaterView water, RearCameraRingsView rings) {
        this.container = container;
        this.panel = panel;
        this.water = water;
        this.rings = rings;
        logo = new RearChargeLogoView(container.getContext());
        logo.setVisibility(View.INVISIBLE);
        container.addView(logo, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
    }

    void setBackground(int color) {
        background = color;
        if (active == null) container.setBackgroundColor(color);
    }

    boolean exiting() { return active != null && active.onExit != null; }

    void enter() {
        cancel();
        new Playback(RearChargeMotion.enter(), null).start();
    }

    void exit(Runnable onExit) {
        if (exiting()) return;
        RearChargeMotion out = active == null ? RearChargeMotion.exit(null, 0)
                : RearChargeMotion.exit(active.motion, active.elapsed());
        cancel();
        new Playback(out, onExit).start();
    }

    void cancel() {
        if (active == null) return;
        logo.removeCallbacks(active);
        handler.removeCallbacks(active.timeout);
        active = null;
        logo.setVisibility(View.INVISIBLE);
        panel.setTranslationY(0);
        water.setTranslationY(0);
        panel.setAlpha(1);
        water.setAlpha(1);
        rings.setAlpha(1);
        container.setBackgroundColor(background);
    }

    // Each run owns its callbacks, so an old exit cannot park a new plug session.
    private final class Playback implements Runnable {
        final RearChargeMotion motion;
        final Runnable onExit;
        final Runnable timeout = this::finish;
        long start;

        Playback(RearChargeMotion motion, Runnable onExit) {
            this.motion = motion;
            this.onExit = onExit;
        }

        long elapsed() { return SystemClock.uptimeMillis() - start; }

        void start() {
            active = this;
            start = SystemClock.uptimeMillis();
            logo.setVisibility(View.VISIBLE);
            // A sleeping OEM display may stop delivering frames altogether.
            handler.postDelayed(timeout, motion.durationMs + 100L);
            run();
        }

        @Override public void run() {
            if (active != this) return;
            long ms = elapsed();
            Display display = container.getDisplay();
            if (ms >= motion.durationMs || display == null || display.getDisplayId() != 1
                    || display.getState() != Display.STATE_ON) {
                finish();
                return;
            }
            float t = motion.timeAt(ms);
            float data = motion.data(t), fill = motion.water(t);
            int color = ColorUtils.blendARGB(LOGO_BACKGROUND, background, data);
            container.setBackgroundColor(ColorUtils.blendARGB(Color.BLACK, color, motion.background(t)));
            float scale = Math.min(container.getWidth(), container.getHeight()) / 572f;
            panel.setAlpha(data);
            panel.setTranslationY((1 - data) * (motion.entering ? 16 : -8) * scale);
            water.setAlpha(fill);
            water.setTranslationY((1 - fill) * 30 * scale);
            rings.setAlpha(motion.rings(t));
            boolean showStatus = panel.statusPosition(status);
            rings.positionLogo(logo, motion.entering, t, status.x, status.y, showStatus);
            logo.postOnAnimation(this);
        }

        void finish() {
            if (active != this) return;
            cancel();
            if (onExit != null) onExit.run();
        }
    }
}
