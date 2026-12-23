package com.tgwgroup.MiRearScreenSwitcher;

import android.app.KeyguardManager;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import com.tgwgroup.rearcharge.bridge.IRearLink;

import java.util.Map;
import io.flutter.plugin.common.MethodChannel;

/** A user-initiated edit owns the rear panel until saved, discarded or handed to the front.
 * The rear window is disposable. No exported Intent can create or commit an edit. */
final class RearAlignmentSession implements RearControlClient.Listener {
    private static final String TAG = "RearAlignment";
    private static volatile RearAlignmentSession current;
    private static RearAlignmentDraft interruptedDraft;
    private final MainActivity owner;
    private final MethodChannel.Result reply;
    private final DisplayManager displays;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final RearAlignmentState state = new RearAlignmentState(SystemClock.elapsedRealtime());
    final RearAlignmentDraft draft;
    private volatile RearControlConnection control;
    private volatile boolean bright, ownerGone;
    private boolean locked;

    private RearAlignmentSession(MainActivity owner, MethodChannel.Result reply, DisplayManager displays) {
        this.owner = owner;
        this.reply = reply;
        this.displays = displays;
        RearCameraAlignment panel = RearCameraAlignment.forDevice(owner);
        if (interruptedDraft != null && interruptedDraft.get("width") == panel.defaults.get("width")
                && interruptedDraft.get("height") == panel.defaults.get("height")) {
            draft = interruptedDraft;
        } else {
            draft = new RearAlignmentDraft(panel.defaults, panel.current(
                    owner.getSharedPreferences(RearChargeSettings.PREFERENCES, Context.MODE_PRIVATE)));
        }
        interruptedDraft = null;
    }

    static RearAlignmentSession current() { return current; }
    static boolean active() { return current != null; }

    static boolean cancel(MainActivity owner) {
        RearAlignmentSession session = current;
        if (session == null || session.owner != owner || session.state.saving()) return false;
        session.finish(null, false);
        return true;
    }

    static void switchToMain(MainActivity owner, MethodChannel.Result result) {
        RearAlignmentSession session = current;
        if (session == null || session.owner != owner || session.state.saving() || !session.unlocked()) {
            result.error("REAR_BUSY", "Cannot switch editors now", null);
            return;
        }
        Map<String, Integer> pending = session.draft.snapshot();
        session.finish(null, false);
        result.success(pending);
    }

    static void ownerDestroyed(MainActivity owner) {
        RearAlignmentSession session = current;
        if (session == null || session.owner != owner) return;
        // An orphaned method channel cannot offer an exit. Never leave a bright lease behind.
        session.ownerGone = true;
        session.setBright(false);
        if (!session.state.saving()) session.finish(null, false);
    }

    static void start(MainActivity owner, MethodChannel.Result reply, boolean authorized) {
        ChargingService.refreshPowerConnection();
        DisplayManager displays = owner.getSystemService(DisplayManager.class);
        if (active() || displays == null || displays.getDisplay(1) == null || !canEdit(owner)
                || (!authorized && !RearScreenChargingActivity.canPreviewAlignment())) {
            reply.error("REAR_UNAVAILABLE", "Rear display unavailable", null);
            return;
        }
        RearAlignmentSession session = new RearAlignmentSession(owner, reply, displays);
        current = session;
        ChargingService.beginAlignment();
        RearControlClient.bind(owner, session);
        RearScreenChargingActivity.refreshCurrentSession();
        session.main.postDelayed(session.check, 150);
    }

    private static boolean canEdit(MainActivity owner) {
        KeyguardManager lock = owner.getSystemService(KeyguardManager.class);
        PowerManager power = owner.getSystemService(PowerManager.class);
        return !owner.isFinishing() && !owner.isDestroyed() && lock != null && !lock.isKeyguardLocked()
                && power != null && power.isInteractive();
    }

    private boolean unlocked() { return !ownerGone && canEdit(owner); }

    private void setBright(boolean enable) {
        if (enable == bright) return;
        bright = enable;
        if (enable) RearWakeController.acquireKeepingBright(owner, this, () -> current == this && bright);
        else RearWakeController.release(this);
    }

    static void screenChanged() {
        RearAlignmentSession session = current;
        if (session == null) return;
        session.main.removeCallbacks(session.check);
        session.check.run();
    }

    @Override public void onControlChanged(RearControlConnection service) {
        if (current != this) return;
        control = service;
        if (service != null) RearScreenChargingActivity.refreshCurrentSession();
    }

    android.view.WindowManager.LayoutParams editorPanel() {
        return control == null ? null : control.editorPanel();
    }

    private void launch(RearControlConnection service) {
        boolean recovering = state.presented();
        RearAnimationManager.LAUNCHES.execute(() -> {
            try {
                if (current != this || service != control || !unlocked()) return;
                // Never reclaim the panel from the camera, an incoming call or another app.
                if (service.foreground() == IRearLink.OTHER) return;
                if (current == this && service == control && unlocked()) service.launch(new Bundle());
            } catch (Exception error) {
                Log.w(TAG, recovering ? "Rear editor recovery deferred" : "Could not open rear editor", error);
            } finally {
                main.post(state::launchFinished);
            }
        });
    }

    private final Runnable check = new Runnable() {
        @Override public void run() {
            if (current != RearAlignmentSession.this || ownerGone) return;
            boolean nowLocked = !unlocked();
            if (locked != nowLocked) {
                locked = nowLocked;
                RearScreenChargingActivity.updateEditor(RearAlignmentSession.this);
            }
            boolean visible = RearScreenChargingActivity.editorVisible(RearAlignmentSession.this);
            boolean attached = RearScreenChargingActivity.editorAttached(RearAlignmentSession.this);
            boolean available = displays.getDisplay(1) != null;
            setBright(!nowLocked && available && attached);
            switch (state.check(SystemClock.elapsedRealtime(), !nowLocked, visible, available && control != null)) {
                case FALLBACK:
                    finish(null, true);
                    return;
                case LAUNCH:
                    launch(control);
                    break;
                case WAIT:
                    break;
            }
            main.postDelayed(this, !nowLocked && !state.presented() ? 150 : 500);
        }
    };

    boolean update(RearAlignmentView view) {
        locked = !unlocked();
        view.setEditorState(locked, state.saving(), state.failed());
        return !locked;
    }

    void apply(Map<String, Integer> values) {
        if (current != this || !state.beginSave(unlocked(), RearScreenChargingActivity.editorVisible(this))) return;
        RearScreenChargingActivity.updateEditor(this);
        RearCameraAlignment panel = RearCameraAlignment.forDevice(owner);
        owner.saveAlignment(panel, values, success -> {
            if (current != this) return;
            if (success) finish(values, false);
            else if (ownerGone) finish(null, false);
            else {
                state.saveFailed();
                RearScreenChargingActivity.updateEditor(this);
            }
        });
    }

    private void finish(Map<String, Integer> result, boolean unavailable) {
        if (current != this) return;
        if (ownerGone && result == null && !owner.isFinishing()) interruptedDraft = draft;
        // Reconcile unplug/replug with the editor gate still closed to ordinary page launches.
        ChargingService.refreshPowerConnection();
        current = null;
        main.removeCallbacks(check);
        setBright(false);
        RearControlClient.unbind(this);
        RearScreenChargingActivity.detachEditor(this);
        ChargingService.endAlignment(result != null);
        RearScreenChargingActivity.refreshCurrentSession();
        if (ownerGone) return;
        if (unavailable) reply.error("REAR_UNAVAILABLE", "Rear editor unavailable", null);
        else reply.success(result);
    }
}
