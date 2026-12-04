package com.tgwgroup.MiRearScreenSwitcher;

public final class RearChargeDisplayControlsTest {
    private static int assertions;

    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        RearChargeDisplayControls controls = new RearChargeDisplayControls();
        controls.setCovered(true);
        check(controls.pauseAt(100) == RearChargeDisplayControls.Pause.NONE, "cover pause defaults to off");
        controls.setCoverEnabled(true);
        check(controls.pauseAt(100) == RearChargeDisplayControls.Pause.COVERED, "enabled cover pause hides the page");
        controls.setCovered(false);
        check(controls.pauseAt(100) == RearChargeDisplayControls.Pause.NONE, "uncovering before expiry restores eligibility");
        check(!controls.hasPendingResume(), "a cover cycle alone cannot resurrect a dismissed or finished short display");
        controls.requestResume();
        controls.setCovered(true);
        controls.setCovered(false);
        check(controls.hasPendingResume(), "an interrupted page retains its recovery intent when the binder is unavailable");
        controls.finishResume();
        check(!controls.hasPendingResume(), "visibility confirmation consumes the pending recovery");
        controls.dismissPage();
        controls.deferBlockedStart();
        check(!controls.hasPendingResume(), "reconnection while covered cannot revive a dismissed or finished page");
        controls.allowRetry();
        controls.deferBlockedStart();
        check(controls.hasPendingResume(), "an explicit retry can wait for the cover to be removed");

        long deadline = controls.startCountdown(10, 100);
        check(deadline == 600100, "ten minutes are measured from the start time");
        controls.setCovered(true);
        check(controls.remainingMs(420100) == 180000, "countdown continues while covered");
        check(controls.pauseAt(600099) == RearChargeDisplayControls.Pause.COVERED, "coverage wins while time remains");
        check(controls.pauseAt(600100) == RearChargeDisplayControls.Pause.TIMED_OUT, "expiry takes priority over coverage");
        controls.setCovered(false);
        check(controls.pauseAt(600101) == RearChargeDisplayControls.Pause.TIMED_OUT, "uncovering after expiry cannot relight the page");
        controls.setCoverEnabled(false);
        check(controls.pauseAt(600101) == RearChargeDisplayControls.Pause.TIMED_OUT, "disabling cover pause cannot cancel expiry");
        check(controls.remainingMs(800000) == 0, "elapsed countdown remains expired");

        check(controls.startCountdown(20, 700000) == 1900000, "starting a new timer replaces the expired countdown");
        check(controls.pauseAt(700000) == RearChargeDisplayControls.Pause.NONE, "a new countdown restores eligibility");
        controls.clearCountdown();
        check(controls.remainingMs(2000000) == -1, "unplug or cancellation clears the countdown");
        controls.restoreCountdown(deadline);
        check(controls.pauseAt(700000) == RearChargeDisplayControls.Pause.TIMED_OUT, "restored expired deadlines stay blocked");
        try {
            controls.startCountdown(0, 700000);
            throw new AssertionError("zero is invalid for a new countdown");
        } catch (IllegalArgumentException expected) {
            check(controls.pauseAt(700000) == RearChargeDisplayControls.Pause.TIMED_OUT, "invalid input keeps the existing countdown");
        }
        System.out.println("PASS: " + assertions + " rear display control assertions");
    }
}
