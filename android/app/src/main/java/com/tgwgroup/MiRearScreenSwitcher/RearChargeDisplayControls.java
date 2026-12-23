package com.tgwgroup.MiRearScreenSwitcher;

import java.util.concurrent.TimeUnit;

final class RearChargeDisplayControls {
    static final String COVER_ENABLED_KEY = "rear_cover_pause_enabled";
    enum Pause { NONE, COVERED, TIMED_OUT, DISMISSED }
    private enum Resume { IDLE, PENDING, DISMISSED }

    private volatile long deadline;
    private volatile boolean coverEnabled;
    private volatile boolean covered;
    private volatile Resume resume = Resume.IDLE;
    private boolean entrancePending;
    private volatile boolean manualPreview;

    // An explicit Apply may reopen a dismissed brief page, but never extends a timer
    // or changes the automatic-display preference for the next connection.
    boolean applyAlignment(boolean connected, boolean automatic, long now) {
        if (!connected || remainingMs(now) == 0) return false;
        allowRetry();
        takeEntrance();
        manualPreview = !automatic;
        return true;
    }

    boolean isManualPreview() { return manualPreview; }
    void finishManualPreview() { manualPreview = false; }

    // A reconnecting task or a lock-screen recovery may have a new activity/session
    // without a new cable connection. Only an actual plug arms the entrance.
    void beginConnection(boolean interruptedExit) {
        entrancePending = !interruptedExit;
        finishResume();
    }

    boolean takeEntrance() {
        boolean play = entrancePending;
        entrancePending = false;
        return play;
    }

    // A deliberate dismissal may animate, even though pauseAt reports DISMISSED.
    boolean canAnimateExit(long now) {
        return !(coverEnabled && covered) && remainingMs(now) != 0;
    }

    void setCoverEnabled(boolean enabled) { coverEnabled = enabled; }
    void setCovered(boolean value) {
        covered = value;
        if (coverEnabled && value) entrancePending = false;
    }
    boolean hasPendingResume() { return resume == Resume.PENDING; }
    void requestResume() { resume = Resume.PENDING; }
    void finishResume() { resume = Resume.IDLE; }
    void dismissPage() { resume = Resume.DISMISSED; }
    void deferBlockedStart() { if (resume != Resume.DISMISSED) requestResume(); }
    void allowRetry() { if (resume == Resume.DISMISSED) finishResume(); }

    long startCountdown(int minutes, long now) {
        if (minutes <= 0) throw new IllegalArgumentException("Countdown must be a positive number of minutes");
        deadline = now + TimeUnit.MINUTES.toMillis(minutes);
        return deadline;
    }

    // Zero is "off". A positive past deadline must stay expired on recovery.
    void restoreCountdown(long end) { deadline = end; }
    void clearCountdown() { deadline = 0; }

    long remainingMs(long now) {
        long end = deadline;
        return end == 0 ? -1 : Math.max(0, end - now);
    }

    Pause pauseAt(long now) {
        if (remainingMs(now) == 0) return Pause.TIMED_OUT;
        if (resume == Resume.DISMISSED) return Pause.DISMISSED;
        return coverEnabled && covered ? Pause.COVERED : Pause.NONE;
    }

    boolean needsCoverWakeLock(boolean wakeUpSensor, boolean waitingForReading, long now) {
        if (wakeUpSensor || !coverEnabled || !hasPendingResume()) return false;
        Pause pause = pauseAt(now);
        return pause == Pause.COVERED || (waitingForReading && pause == Pause.NONE);
    }
}
