package com.tgwgroup.MiRearScreenSwitcher;

public final class RearChargeMotionTest {
    private static int assertions;

    private static void check(boolean ok, String message) {
        assertions++;
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        RearChargeMotion in = RearChargeMotion.enter();
        check(in.durationMs == 3040, "entrance lasts exactly 3040 ms");
        check(in.timeAt(1240) == 310, "logo keyframe at quarter speed");
        check(in.timeAt(5000) == 760, "late callbacks clamp to final frame");
        check(in.data(310) == 0 && in.water(310) == 0 && in.rings(310) == 0, "logo hides readings");
        check(in.data(760) == 1 && in.water(760) == 1 && in.rings(760) == 1, "all readings restored");
        check(in.water(655) == .5f && in.data(643) == .5f && in.rings(654) == .5f, "preview handoffs");
        RearChargeMotion out = RearChargeMotion.exit(null, 0);
        check(out.durationMs == 2080 && out.timeAt(948) == 237, "quarter-speed exit");
        check(out.timeAt(2080) == 520 && out.timeAt(2079) < 520, "exit boundary");
        check(out.data(0) == 1 && out.water(0) == 1 && out.rings(0) == 1, "begin with last live values");
        check(out.data(110) == 0 && out.water(102) == 0 && out.rings(66) == 0, "clear data before collapse");
        check(out.background(520) == 0 && in.background(0) == 0, "endpoints are black");
        for (int ms = 0; ms < in.durationMs; ms++) {
            RearChargeMotion partial = RearChargeMotion.exit(in, ms);
            float t = partial.timeAt(0);
            check(partial.entering && t == in.timeAt(ms), "no geometry jump when the cable is pulled");
            check(partial.durationMs == ms && partial.timeAt(ms / 2) == in.timeAt(ms - ms / 2),
                    "retrace only visible frames at 0.25x");
            check(partial.background(partial.timeAt(partial.durationMs)) == 0, "interrupted exit reaches black");
            if (ms < 4 * 539) check(partial.data(t) == 0, "unplug during logo must not flash readings");
        }
        RearChargeDisplayControls controls = new RearChargeDisplayControls();
        controls.setCoverEnabled(true);
        controls.beginConnection(false);
        controls.deferBlockedStart();
        controls.setCovered(false);
        check(controls.takeEntrance(), "waiting for initial far reading still enters");
        check(!controls.takeEntrance(), "lock recovery does not replay entrance");
        controls.requestResume();
        controls.setCovered(true);
        controls.setCovered(false);
        check(!controls.takeEntrance(), "uncover restores immediately");
        controls.beginConnection(false);
        controls.setCovered(true);
        controls.setCovered(false);
        check(!controls.takeEntrance(), "plugging in under cover skips the logo on uncover");
        controls.beginConnection(true);
        check(!controls.takeEntrance(), "replug during exit returns directly to data");
        controls.beginConnection(false);
        check(controls.takeEntrance(), "fresh plug resets entrance");
        controls.dismissPage();
        check(controls.canAnimateExit(0), "dismissal plays normal exit");
        controls.setCovered(true);
        check(!controls.canAnimateExit(0), "cover cancels even a dismissed page's exit");
        controls.setCovered(false);
        controls.startCountdown(1, 1000);
        check(controls.canAnimateExit(60999) && !controls.canAnimateExit(61000), "deadline takes priority");
        check(!RearChargeMotion.exit(in, 3040).entering, "complete entrance uses normal exit");
        System.out.println("PASS: " + assertions + " rear logo and transition assertions");
    }
}
