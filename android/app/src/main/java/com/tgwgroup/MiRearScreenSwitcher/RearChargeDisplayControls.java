package com.tgwgroup.MiRearScreenSwitcher;

import java.util.concurrent.TimeUnit;

final class RearChargeDisplayControls {
    static final String COVER_ENABLED_KEY = "rear_cover_pause_enabled";
    enum Pause { NONE, COVERED, TIMED_OUT }
    private enum Resume { IDLE, PENDING, DISMISSED }

    private volatile long deadline;
    private volatile boolean coverEnabled;
    private volatile boolean covered;
    private Resume resume = Resume.IDLE;

    void setCoverEnabled(boolean enabled) { coverEnabled = enabled; }
    void setCovered(boolean value) { covered = value; }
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

    void restoreCountdown(long savedDeadline) { deadline = savedDeadline; }
    void clearCountdown() { deadline = 0; }

    long remainingMs(long now) {
        long end = deadline;
        return end == 0 ? -1 : Math.max(0, end - now);
    }

    Pause pauseAt(long now) {
        if (remainingMs(now) == 0) return Pause.TIMED_OUT;
        return coverEnabled && covered ? Pause.COVERED : Pause.NONE;
    }
}
