package com.tgwgroup.MiRearScreenSwitcher;

import com.tgwgroup.rearcharge.bridge.RearEditorGestureFlags;

import static com.tgwgroup.MiRearScreenSwitcher.RearAlignmentState.Action.*;

public final class RearAlignmentStateTest {
    private static int assertions;

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        assertions++;
    }

    public static class WithoutDoubleTapFlag {
        public int miuiFlags = 5;
    }

    public static final class WindowAttributes extends WithoutDoubleTapFlag {
        public static final int MIUI_FLAG_DISABLE_SUBSCREEN_DOUBLE_TAP = 1 << 11;
    }

    public static final class MissingFlags {
        public static final int MIUI_FLAG_DISABLE_SUBSCREEN_DOUBLE_TAP = 1 << 11;
    }

    public static final class EmptyMask extends WithoutDoubleTapFlag {
        public static final int MIUI_FLAG_DISABLE_SUBSCREEN_DOUBLE_TAP = 0;
    }

    public static final class MultiBitMask extends WithoutDoubleTapFlag {
        public static final int MIUI_FLAG_DISABLE_SUBSCREEN_DOUBLE_TAP = 0x30;
    }

    public static final class MalformedMask extends WithoutDoubleTapFlag {
        public static final String MIUI_FLAG_DISABLE_SUBSCREEN_DOUBLE_TAP = "invalid";
    }

    private static void editorGestureFlags() {
        check(!RearEditorGestureFlags.enable(new Object()), "no vendor fields on stock Android");
        check(!RearEditorGestureFlags.enable(new MissingFlags()), "missing destination flags");
        for (WithoutDoubleTapFlag unsupported : new WithoutDoubleTapFlag[] {
                new WithoutDoubleTapFlag(), new EmptyMask(), new MultiBitMask(), new MalformedMask()}) {
            check(!RearEditorGestureFlags.enable(unsupported) && unsupported.miuiFlags == 5,
                    "reject without mutation: " + unsupported.getClass().getSimpleName());
        }

        WindowAttributes charging = new WindowAttributes();
        WindowAttributes panel = new WindowAttributes();
        int disable = WindowAttributes.MIUI_FLAG_DISABLE_SUBSCREEN_DOUBLE_TAP;
        check(RearEditorGestureFlags.enable(panel) && panel.miuiFlags == (5 | disable), "add only the editor flag");
        check(RearEditorGestureFlags.enable(panel) && panel.miuiFlags == (5 | disable), "repeat enable succeeds");
        WindowAttributes preset = new WindowAttributes();
        preset.miuiFlags = 9 | disable;
        check(RearEditorGestureFlags.enable(preset) && preset.miuiFlags == (9 | disable), "pre-set bit is supported");
        check(charging.miuiFlags == 5, "charging window remains untouched");
    }

    public static void main(String[] args) {
        editorGestureFlags();
        RearAlignmentState opening = new RearAlignmentState(100);
        check(opening.check(110, true, false, true) == LAUNCH, "first open");
        check(opening.check(1800, true, false, true) == WAIT, "no duplicate request in flight");
        opening.launchFinished();
        check(opening.check(2000, true, false, true) == LAUNCH, "retry missed opening");
        check(opening.check(6100, true, false, false) == FALLBACK, "fallback only before first frame");

        RearAlignmentState editor = new RearAlignmentState(0);
        check(editor.check(6100, false, false, true) == WAIT, "no launch while locked");
        check(editor.check(6200, true, true, true) == WAIT && editor.presented(), "first frame");
        check(editor.check(606200, true, true, true) == WAIT, "ten minutes idle is not cancellation");
        check(editor.check(606300, true, false, true) == WAIT, "brief interruption needs no launch");
        check(editor.check(607000, true, false, false) == WAIT, "missing panel or control retains progress");
        check(editor.check(609000, false, false, true) == WAIT, "screen lock suspends recovery");
        check(!editor.beginSave(false, true), "locked editor cannot apply");
        check(!editor.beginSave(true, false), "detached window cannot apply");
        check(editor.check(630000, true, false, true) == LAUNCH, "resume the same edit after unlock");
        editor.launchFinished();
        check(editor.check(630100, true, false, true) == WAIT, "rate-limit recovery");
        check(editor.beginSave(true, true) && editor.saving(), "single commit");
        check(!editor.beginSave(true, true), "reject double tap");
        check(editor.check(690000, true, false, true) == WAIT, "do not navigate during commit");
        editor.saveFailed();
        check(editor.failed() && !editor.saving(), "failed save leaves editable draft");
        check(editor.beginSave(true, true) && !editor.failed(), "retry");

        RearChargeDisplayControls display = new RearChargeDisplayControls();
        display.beginConnection(false);
        display.setCoverEnabled(true);
        display.startCountdown(1, 0);
        display.setCovered(true);
        check(display.applyAlignment(true, true, 59999) && !display.takeEntrance(),
                "return without logo");
        check(display.pauseAt(59999) == RearChargeDisplayControls.Pause.COVERED, "still covered on return");
        check(!display.applyAlignment(true, true, 60000), "expiry wins the save race");
        display.setCovered(false);
        check(display.pauseAt(66000) == RearChargeDisplayControls.Pause.TIMED_OUT,
                "uncover cannot override expiry");
        display.clearCountdown();
        check(!display.applyAlignment(false, true, 67000), "save while unplugged");
        display.beginConnection(false);
        check(display.applyAlignment(true, false, 68000) && display.isManualPreview()
                && !display.takeEntrance(), "replug and explicit apply allow a preview without logo");
        System.out.println("PASS: " + assertions + " editor lifecycle assertions");
    }
}
