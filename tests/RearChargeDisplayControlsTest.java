package com.tgwgroup.MiRearScreenSwitcher;

import android.content.InMemoryPreferences;

public final class RearChargeDisplayControlsTest {
    private static int assertions;

    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        checkRestart();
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
        check("DISMISSED".equals(controls.pauseAt(100).name()),
                "a reconnect while uncovered still observes the manual dismissal");
        controls.allowRetry();
        controls.deferBlockedStart();
        check(controls.hasPendingResume(), "an explicit retry can wait for the cover to be removed");

        long deadline = controls.startCountdown(10, 100);
        check(deadline == 600100, "ten minutes are measured from the start time");
        controls.setCovered(true);
        check(controls.remainingMs(420100) == 180000, "countdown continues while covered");
        check(controls.needsCoverWakeLock(false, false, 420100),
                "a non-wake-up sensor keeps the CPU available while a covered page awaits recovery");
        check(!controls.needsCoverWakeLock(true, false, 420100),
                "a wake-up sensor needs no CPU wake lock");
        check(!controls.needsCoverWakeLock(false, false, 600100),
                "expiry ends the non-wake-up sensor lease");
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
        controls.startCountdown(10, 100);
        try {
            controls.startCountdown(0, 700000);
            throw new AssertionError("zero is invalid for a new countdown");
        } catch (IllegalArgumentException expected) {
            check(controls.pauseAt(700000) == RearChargeDisplayControls.Pause.TIMED_OUT, "invalid input keeps the existing countdown");
        }
        controls.clearCountdown();
        controls.beginConnection(false);
        controls.dismissPage();
        check(!controls.applyAlignment(false, true, 300), "unplugged calibration only saves the rings");
        check(controls.pauseAt(300) == RearChargeDisplayControls.Pause.DISMISSED,
                "offline calibration does not arm a charging page");
        controls.startCountdown(1, 300);
        check(controls.applyAlignment(true, false, 400) && controls.isManualPreview(),
                "disabled auto display permits a one-off preview");
        check(controls.pauseAt(400) == RearChargeDisplayControls.Pause.NONE && !controls.takeEntrance(),
                "explicit apply resumes a dismissed page without replaying the logo");
        controls.finishManualPreview();
        check(!controls.isManualPreview(), "re-enabling automatic display exits the manual preview");
        controls.setCoverEnabled(true);
        controls.setCovered(true);
        check(controls.applyAlignment(true, true, 500)
                && controls.pauseAt(500) == RearChargeDisplayControls.Pause.COVERED,
                "applying alignment respects cover pause");
        check(controls.remainingMs(500) == 59800, "alignment leaves the original deadline in effect");
        controls.setCovered(false);
        check(!controls.applyAlignment(true, false, 60300) && !controls.isManualPreview()
                && controls.pauseAt(60300) == RearChargeDisplayControls.Pause.TIMED_OUT,
                "a simultaneous expiry prevents both a preview and a charging page");
        System.out.println("PASS: " + assertions + " rear display control assertions");
    }

    private static void checkRestart() {
        InMemoryPreferences prefs = new InMemoryPreferences();
        prefs.edit().putInt(RearChargeSettings.COUNTDOWN_MINUTES, 20).apply();
        RearCountdownStore store = new RearCountdownStore(prefs, 10);
        RearChargeDisplayControls first = new RearChargeDisplayControls();
        check(store.restore(true) == 0, "the preset alone never arms a timer");
        store.save(first.startCountdown(10, 100));
        RearChargeDisplayControls restored = new RearChargeDisplayControls();
        restored.restoreCountdown(new RearCountdownStore(prefs, 10).restore(true));
        check(restored.remainingMs(420100) == 180000, "restart does not extend the running timer");
        restored.setCoverEnabled(true);
        restored.setCovered(true);
        check(restored.pauseAt(600100) == RearChargeDisplayControls.Pause.TIMED_OUT, "expiry while covered");
        RearChargeDisplayControls expired = new RearChargeDisplayControls();
        expired.restoreCountdown(new RearCountdownStore(prefs, 10).restore(true));
        expired.beginConnection(false);
        expired.setCoverEnabled(true);
        expired.setCovered(true);
        expired.setCovered(false);
        expired.allowRetry();
        check(expired.pauseAt(800000) == RearChargeDisplayControls.Pause.TIMED_OUT
                && !expired.applyAlignment(true, true, 800000), "uncover, retry and apply cannot revive expiry after restart");
        store.clear();
        check(store.restore(true) == 0, "explicit cancellation survives restart");
        store.save(first.startCountdown(1, 300));
        check(store.restore(false) == 0 && store.restore(true) == 0, "first unplugged sample clears stale timer");
        store.save(first.startCountdown(1, 600));
        check(new RearCountdownStore(prefs, 11).restore(true) == 0 && store.restore(true) == 0,
                "a reboot invalidates elapsed deadlines");
        new RearCountdownStore(prefs, -1).save(120000);
        check(new RearCountdownStore(prefs, -1).restore(true) == 120000, "same-process fallback without boot count");
        check(store.restore(true) == 0, "unknown boot marker does not match another boot");
        check(Integer.valueOf(20).equals(prefs.getAll().get(RearChargeSettings.COUNTDOWN_MINUTES)),
                "recovering or clearing a session leaves the user's preset alone");
    }
}
