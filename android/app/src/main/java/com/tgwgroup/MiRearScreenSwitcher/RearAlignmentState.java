package com.tgwgroup.MiRearScreenSwitcher;

/** Main-thread policy. Only opening the editor has a timeout. A lost window is recoverable. */
final class RearAlignmentState {
    enum Action { WAIT, LAUNCH, FALLBACK }
    private static final long OPEN_MS = 6000;
    private long openingDeadline, nextLaunch;
    private boolean presented, launching, saving, failed;

    RearAlignmentState(long now) {
        openingDeadline = now + OPEN_MS;
    }

    Action check(long now, boolean unlocked, boolean visible, boolean canLaunch) {
        if (visible) presented = true;
        if (!unlocked) {
            openingDeadline = now + OPEN_MS;
            return Action.WAIT;
        }
        if (visible || saving) {
            nextLaunch = now + 500;
            return Action.WAIT;
        }
        if (!presented && now >= openingDeadline) return Action.FALLBACK;
        if (!canLaunch || launching || now < nextLaunch) return Action.WAIT;
        launching = true;
        nextLaunch = now + (presented ? 2000 : 1200);
        return Action.LAUNCH;
    }

    void launchFinished() { launching = false; }
    boolean presented() { return presented; }
    boolean saving() { return saving; }
    boolean failed() { return failed; }

    boolean beginSave(boolean unlocked, boolean visible) {
        if (saving || !unlocked || !visible) return false;
        presented = true;
        saving = true;
        failed = false;
        return true;
    }

    void saveFailed() {
        saving = false;
        failed = true;
    }
}
