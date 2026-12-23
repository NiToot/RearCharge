package com.tgwgroup.MiRearScreenSwitcher;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;

import static com.tgwgroup.MiRearScreenSwitcher.RearAlignmentDraft.Target;
import static com.tgwgroup.MiRearScreenSwitcher.RearAlignmentLayout.KEY_HEIGHT;
import static com.tgwgroup.MiRearScreenSwitcher.RearAlignmentLayout.KEY_WIDTH;

/** Interactive overlay in physical, lens-left panel pixels. The host owns persistence and dismissal. */
final class RearAlignmentView extends FrameLayout {
    interface Listener {
        void onApply(Map<String, Integer> values);
    }

    private static final int INK = 0xFFF3F1FA, MUTED = 0xFFB8B7C8, PURPLE = 0xFFD2B9FF;
    private static final int KEY = 0xFF252634, GREEN = 0xFF50FA7B, CYAN = 0xFF8BE9FD, VIOLET = 0xFFBD93F9;
    private final FrameLayout board, keys;
    private final RearAlignmentDraft draft;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix panelToWindow = new Matrix();
    private final int[] origin = new int[2];
    private final boolean chinese, traditional;
    private final Button[] tabs = new Button[3];
    private final Button smaller, larger, reset, apply;
    private final TextView status;
    private final TextView lockedMessage;
    private final Readings readings;
    private int turns;
    private Button held;
    private boolean repeating, locked, saving, saveFailed;
    private final Runnable repeat = new Runnable() {
        @Override public void run() {
            if (held == null || !held.isPressed() || !held.isShown() || !held.hasWindowFocus()) {
                stopInteraction();
                return;
            }
            repeating = true;
            held.performClick();
            if (held != null) postDelayed(this, 90);
        }
    };

    RearAlignmentView(Context context, RearCameraAlignment panel, RearAlignmentDraft draft, Listener listener) {
        super(context);
        this.draft = draft;
        turns = panel.turns;
        Locale locale = getResources().getConfiguration().getLocales().get(0);
        chinese = "zh".equals(locale.getLanguage());
        traditional = "Hant".equals(locale.getScript()) || "TW".equals(locale.getCountry()) || "HK".equals(locale.getCountry());
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setBackgroundColor(0xFF0A0B10);
        setWillNotDraw(false);
        setClickable(true);
        setMotionEventSplittingEnabled(false);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStyle(Paint.Style.STROKE);

        // Transform the entire button subtree, so Android also transforms its touch targets.
        board = new FrameLayout(context);
        board.setMotionEventSplittingEnabled(false);
        board.setPivotX(0);
        board.setPivotY(0);
        addView(board, new LayoutParams(KEY_WIDTH, KEY_HEIGHT));
        keys = new FrameLayout(context);
        keys.setMotionEventSplittingEnabled(false);
        board.addView(keys, new LayoutParams(KEY_WIDTH, KEY_HEIGHT));
        lockedMessage = new TextView(context);
        lockedMessage.setGravity(Gravity.CENTER);
        lockedMessage.setTextColor(INK);
        lockedMessage.setTextSize(TypedValue.COMPLEX_UNIT_PX, 31);
        lockedMessage.setText(text("请解锁主屏\n调试进度已保留", "請解鎖主螢幕\n調整進度已保留",
                "Unlock the main screen\nYour changes are kept"));
        lockedMessage.setVisibility(INVISIBLE);
        lockedMessage.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        board.addView(lockedMessage, new LayoutParams(KEY_WIDTH, KEY_HEIGHT));
        View track = new View(context);
        track.setBackground(round(0xFF1B1C27, 46));
        place(track, 0, 0, KEY_WIDTH, 92);
        addTab(Target.BOTH, text("整体", "整體", "Both"));
        addTab(Target.UPPER, text("上环", "上環", "Upper"));
        addTab(Target.LOWER, text("下环", "下環", "Lower"));
        readings = new Readings(context);
        place(readings, 5, 108, 207, 284);

        step("↑", text("上移", "上移", "Move up"), 347, 108, () -> draft.move(0, -1));
        step("←", text("左移", "左移", "Move left"), 246, 205, () -> draft.move(-1, 0));
        step("→", text("右移", "右移", "Move right"), 448, 205, () -> draft.move(1, 0));
        step("↓", text("下移", "下移", "Move down"), 347, 302, () -> draft.move(0, 1));
        TextView unit = new TextView(context);
        unit.setText("1 px");
        unit.setGravity(Gravity.CENTER);
        unit.setTextSize(TypedValue.COMPLEX_UNIT_PX, 25);
        unit.setTextColor(MUTED);
        place(unit, 347, 205, 96, 90);
        smaller = step("−", text("减小半径", "減小半徑", "Decrease radius"), 5, 294, () -> draft.resize(-1));
        larger = step("+", text("增大半径", "增大半徑", "Increase radius"), 116, 294, () -> draft.resize(1));

        status = new TextView(context) {
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                if (saveFailed) return;
                stroke.setColor(MUTED);
                stroke.setStrokeWidth(2.5f);
                canvas.drawArc(7, 33, 19, 47, 180, 180, false, stroke);
                canvas.drawRoundRect(3, 40, 23, 56, 4, 4, stroke);
            }
        };
        status.setGravity(Gravity.CENTER);
        status.setTextSize(TypedValue.COMPLEX_UNIT_PX, 24);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        place(status, 0, 408, 123, 92);
        reset = button("", 131, 408, 188, 92, 0xFF1F1B2C, PURPLE, 29, false, () -> {
            draft.reset();
            refresh();
        });
        apply = button("", 332, 408, 212, 92, PURPLE, 0xFF2D164B, 32, false,
                () -> listener.onApply(draft.snapshot()));
        apply.setTypeface(Typeface.DEFAULT_BOLD);
        updateStatus();
        refresh();
    }

    void setEditorState(boolean locked, boolean saving, boolean saveFailed) {
        if (this.locked == locked && this.saving == saving && this.saveFailed == saveFailed) return;
        stopInteraction();
        this.locked = locked;
        this.saving = saving;
        this.saveFailed = saveFailed;
        keys.setVisibility(locked ? INVISIBLE : VISIBLE);
        lockedMessage.setVisibility(locked ? VISIBLE : INVISIBLE);
        for (int i = 0; i < keys.getChildCount(); i++) {
            View key = keys.getChildAt(i);
            if (key instanceof Button) key.setEnabled(!locked && !saving);
        }
        updateStatus();
    }

    private void updateStatus() {
        status.setText(saveFailed ? text("保存失败", "儲存失敗", "Failed") : text("调试中", "調整中", "Editing"));
        status.setTextColor(saveFailed ? 0xFFFFB59E : MUTED);
        status.setPadding(saveFailed ? 0 : 27, 0, 0, 0);
        apply.setText(saving ? text("保存中…", "儲存中…", "Saving…")
                : saveFailed ? text("重试", "重試", "Retry") : text("✓  应用", "✓  套用", "✓  Apply"));
    }

    private String text(String simplified, String alternate, String english) {
        return chinese ? (traditional ? alternate : simplified) : english;
    }

    private static GradientDrawable round(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(radius);
        return shape;
    }

    private void place(View child, int x, int y, int width, int height) {
        LayoutParams params = new LayoutParams(width, height, Gravity.TOP | Gravity.LEFT);
        params.leftMargin = x;
        params.topMargin = y;
        keys.addView(child, params);
    }

    private Button button(String label, int x, int y, int width, int height, int bg, int fg, int size,
                          boolean repeatable, Runnable action) {
        Button button = new Button(getContext());
        button.setStateListAnimator(null);
        button.setElevation(0);
        button.setBackgroundTintList(null);
        button.setPadding(0, 0, 0, 0);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setAllCaps(false);
        button.setSingleLine();
        button.setLetterSpacing(0);
        button.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
        button.setText(label);
        button.setTextColor(fg);
        StateListDrawable states = new StateListDrawable();
        int corner = bg == KEY ? 30 : height / 2;
        states.addState(new int[]{android.R.attr.state_pressed}, round(0xFF685883, corner));
        states.addState(new int[]{android.R.attr.state_selected}, round(0xFF48365E, corner));
        states.addState(new int[0], round(bg, corner));
        button.setBackground(states);
        button.setOnClickListener(v -> {
            if (!locked && !saving && v.isAttachedToWindow() && v.isShown()) action.run();
        });
        button.setOnTouchListener((v, event) -> handlePress(button, event, repeatable));
        if (repeatable && Build.VERSION.SDK_INT >= 29) {
            // Only the press-and-hold targets need priority over optional edge gestures.
            button.setSystemGestureExclusionRects(Collections.singletonList(new Rect(0, 0, width, height)));
        }
        place(button, x, y, width, height);
        return button;
    }

    private void addTab(Target target, String label) {
        int i = target.ordinal();
        int x = 6 + i * 178;
        Button tab = button(label, x, 6, 176, 80, 0, INK, 30, false, () -> {
            draft.select(target);
            refresh();
        });
        tabs[i] = tab;
        tab.setPadding(32, 0, 0, 0);
        View icon = new View(getContext()) {
            @Override protected void onDraw(Canvas canvas) {
                stroke.setStrokeWidth(3);
                drawPair(canvas, target, 10, 10, 8, 10, 30, 8);
            }
        };
        place(icon, x + (chinese ? 39 : 21), 26, 20, 40);
    }

    private Button step(String symbol, String label, int x, int y, Runnable change) {
        Button button = button(symbol, x, y, 96, 90, KEY, PURPLE, 52, true, () -> {
            change.run();
            readings.invalidate();
            invalidate();
        });
        button.setContentDescription(label);
        return button;
    }

    // Coordinates here have already been transformed by the rotated/scaled board.
    // Once cancelled, a stream cannot activate another key, even on its final UP.
    private boolean handlePress(Button button, MotionEvent event, boolean repeatable) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL || event.getPointerCount() != 1
                || locked || saving || !inside(button, event)) {
            stopInteraction();
        } else if (action == MotionEvent.ACTION_DOWN) {
            stopInteraction();
            held = button;
            button.setPressed(true);
            if (repeatable) postDelayed(repeat, ViewConfiguration.getLongPressTimeout());
        } else if (action == MotionEvent.ACTION_UP && held == button) {
            boolean click = !repeating;
            stopInteraction();
            // Use the same click action for touch, keyboard and accessibility input.
            if (click) button.performClick();
        }
        return true;
    }

    private static boolean inside(Button key, MotionEvent event) {
        // Check batched moves as well, including a brief slip out and back in.
        for (int i = -1; i < event.getHistorySize(); i++) {
            float x = i < 0 ? event.getX() : event.getHistoricalX(i);
            float y = i < 0 ? event.getY() : event.getHistoricalY(i);
            if (x < 0 || y < 0 || x >= key.getWidth() || y >= key.getHeight()) return false;
        }
        return true;
    }

    void stopInteraction() {
        removeCallbacks(repeat);
        if (held != null) held.setPressed(false);
        held = null;
        repeating = false;
    }

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (event.getKeyCode() == android.view.KeyEvent.KEYCODE_BACK) {
            stopInteraction();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (!hasWindowFocus) stopInteraction();
    }

    @Override protected void onDetachedFromWindow() {
        stopInteraction();
        super.onDetachedFromWindow();
    }

    private void refresh() {
        Target target = draft.target();
        boolean both = target == Target.BOTH;
        for (int i = 0; i < tabs.length; ++i) tabs[i].setSelected(i == target.ordinal());
        smaller.setVisibility(both ? GONE : VISIBLE);
        larger.setVisibility(both ? GONE : VISIBLE);
        reset.setText(both ? text("恢复默认", "恢復預設", "Reset all")
                : target == Target.UPPER ? text("重置上环", "重設上環", "Reset upper")
                : text("重置下环", "重設下環", "Reset lower"));
        readings.invalidate();
        invalidate();
    }

    @Override protected void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        stopInteraction();
        Display display = getDisplay();
        if (display != null) turns = new RearCameraAlignment(display).turns;
        requestLayout();
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        int width = draft.get("width"), height = draft.get("height");
        boolean sideways = turns % 2 != 0;
        float[] anchor = RearCameraRingGeometry.rotate(0, 0, turns, sideways ? height : width, sideways ? width : height);
        getLocationOnScreen(origin);
        panelToWindow.setRotate(turns * 90);
        panelToWindow.postTranslate(anchor[0] - origin[0], anchor[1] - origin[1]);

        Matrix inverse = new Matrix();
        panelToWindow.invert(inverse);
        RectF area = new RectF(0, 0, getWidth(), getHeight());
        inverse.mapRect(area);
        // Keep buttons clear of the physical cutouts, even when the user moves the virtual rings.
        int lensEdge = Math.max(draft.get("upperLensX") + draft.get("upperLensRadius"),
                draft.get("lowerLensX") + draft.get("lowerLensRadius"));
        // Mandatory system gestures cannot be excluded. Move only the buttons,
        // leaving ring geometry anchored to the actual camera cutouts.
        WindowInsets window = getRootWindowInsets();
        if (Build.VERSION.SDK_INT >= 29 && window != null) {
            android.graphics.Insets insets = window.getMandatorySystemGestureInsets();
            RectF safe = new RectF(insets.left, insets.top,
                    (sideways ? height : width) - insets.right, (sideways ? width : height) - insets.bottom);
            safe.offset(-origin[0], -origin[1]);
            inverse.mapRect(safe);
            if (!area.intersect(safe)) area.setEmpty();
        }
        RearAlignmentLayout layout = RearAlignmentLayout.fit(Build.MODEL, width, height, lensEdge,
                area.left, area.top, area.right, area.bottom);
        float[] corner = {layout.x, layout.y};
        panelToWindow.mapPoints(corner);
        board.setScaleX(layout.scale);
        board.setScaleY(layout.scale);
        board.setRotation(90 * turns);
        board.setTranslationX(corner[0]);
        board.setTranslationY(corner[1]);
    }

    @Override protected void onDraw(Canvas canvas) {
        int save = canvas.save();
        canvas.concat(panelToWindow);
        stroke.setStrokeWidth(draft.get("strokeWidth"));
        drawPair(canvas, draft.target(),
                draft.get("upperX"), draft.get("upperY"), draft.get("upperRingRadius"),
                draft.get("lowerX"), draft.get("lowerY"), draft.get("lowerRingRadius"));
        canvas.restoreToCount(save);
    }

    private void drawPair(Canvas canvas, Target target, int x, int y, int radius, int lx, int ly, int lr) {
        stroke.setColor(GREEN);
        stroke.setAlpha(target == Target.LOWER ? 80 : 255);
        canvas.drawCircle(x, y, radius, stroke);
        float sweep = RearCameraRingStyle.SLOT_SWEEP;
        stroke.setColor(CYAN);
        stroke.setAlpha(target == Target.UPPER ? 80 : 255);
        canvas.drawArc(lx - lr, ly - lr, lx + lr, ly + lr, 90 + RearCameraRingStyle.SLOT_GAP, sweep, false, stroke);
        stroke.setColor(VIOLET);
        stroke.setAlpha(target == Target.UPPER ? 80 : 255);
        canvas.drawArc(lx - lr, ly - lr, lx + lr, ly + lr, RearCameraRingStyle.powerStartAngle(sweep), sweep, false, stroke);
    }

    private final class Readings extends View {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        Readings(Context context) { super(context); }

        @Override protected void onDraw(Canvas canvas) {
            boolean both = draft.target() == Target.BOTH;
            row(canvas, text("水平", "水平", "X"), draft.x(), both ? 105 : 44, both);
            row(canvas, text("垂直", "垂直", "Y"), draft.y(), both ? 204 : 101, both);
            if (both) {
                ink.setColor(0xFF323340);
                canvas.drawRect(0, 141, getWidth(), 143, ink);
            } else {
                row(canvas, text("半径", "半徑", "Radius"), draft.radius(), 158, false);
            }
        }

        private void row(Canvas canvas, String label, int value, int y, boolean both) {
            ink.setColor(MUTED);
            ink.setTextSize(26);
            ink.setTypeface(Typeface.DEFAULT);
            ink.setTextAlign(Paint.Align.LEFT);
            canvas.drawText(label, 0, y, ink);
            ink.setTextAlign(Paint.Align.RIGHT);
            ink.setTextSize(23);
            canvas.drawText("px", getWidth(), y, ink);
            ink.setColor(INK);
            ink.setTypeface(Typeface.DEFAULT_BOLD);
            ink.setTextSize(both ? 41 : 34);
            canvas.drawText(Integer.toString(value), getWidth() - 37, y, ink);
        }
    }
}
