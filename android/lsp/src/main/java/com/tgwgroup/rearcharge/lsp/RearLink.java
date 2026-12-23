package com.tgwgroup.rearcharge.lsp;

import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.WindowManager;

import com.tgwgroup.rearcharge.bridge.IRearLink;
import com.tgwgroup.rearcharge.bridge.RearEditorGestureFlags;

import java.util.List;

/** One authenticated client, one built-in panel, one fixed Activity. */
@androidx.annotation.RequiresApi(34)
final class RearLink extends IRearLink.Stub implements IBinder.DeathRecipient {
    private static final String TAG = "RearCharge.LSP";
    private static final int REAR = 1;
    private static final ComponentName PAGE = new ComponentName(RearModule.CLIENT,
            "com.tgwgroup.MiRearScreenSwitcher.RearScreenChargingActivity");
    private final Context context;
    private final int uid;
    private final IBinder client;
    private final DisplayManager displays;
    private final PowerManager power;
    private boolean closed;
    private PowerManager.WakeLock bright;
    private PowerManager.WakeLock pulse;
    private IBinder owner;
    private final IBinder.DeathRecipient ownerDeath = new IBinder.DeathRecipient() {
        @Override public void binderDied() {
            synchronized (RearLink.this) {
                if (owner != null && !owner.isBinderAlive()) release();
            }
        }
    };

    RearLink(Context context, int uid, IBinder client) {
        this.context = context;
        this.uid = uid;
        this.client = client;
        displays = context.getSystemService(DisplayManager.class);
        power = context.getSystemService(PowerManager.class);
    }

    @Override public boolean onTransact(int code, Parcel data, Parcel reply, int flags)
            throws RemoteException {
        if (code >= FIRST_CALL_TRANSACTION && code <= LAST_CALL_TRANSACTION
                && (Binder.getCallingUid() != uid
                || context.checkCallingPermission(RearModule.PERMISSION) != PackageManager.PERMISSION_GRANTED)) {
            throw new SecurityException("Unauthorized rear display client");
        }
        return super.onTransact(code, data, reply, flags);
    }

    private static int group(Display display) throws ReflectiveOperationException {
        if (display == null || !display.isValid()) return -1;
        Class<?> type = Class.forName("android.view.DisplayInfo");
        Object info = type.getConstructor().newInstance();
        if (!Boolean.TRUE.equals(Display.class.getMethod("getDisplayInfo", type).invoke(display, info))) return -1;
        return type.getField("displayGroupId").getInt(info);
    }

    // An external display sometimes also has ID 1. Never use it or an unverified
    // power group, and never fall back to the default/global wake APIs.
    private Display panel() {
        if (closed || !client.isBinderAlive() || displays == null) return null;
        try {
            Display rear = displays.getDisplay(REAR);
            if (rear == null || Display.class.getField("TYPE_INTERNAL").getInt(null)
                    != (int) Display.class.getMethod("getType").invoke(rear)) return null;
            int frontGroup = group(displays.getDisplay(Display.DEFAULT_DISPLAY));
            int rearGroup = group(rear);
            return frontGroup >= 0 && rearGroup >= 0 && frontGroup != rearGroup ? rear : null;
        } catch (Exception | LinkageError e) {
            return null;
        }
    }

    private Intent pageIntent() {
        return new Intent().setComponent(PAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override public synchronized boolean available() {
        try {
            if (panel() == null || power == null || foreground() == UNKNOWN
                    || !hasPermission("android.permission.WAKE_LOCK")) return false;
            ActivityInfo info = context.getPackageManager().getActivityInfo(PAGE, 0);
            if (!info.exported || !info.enabled || info.applicationInfo.uid != uid) return false;
            // Test availability without waking a display or taking any lease.
            newLock(false);
            return context.getSystemService(ActivityManager.class)
                    .isActivityStartAllowedOnDisplay(context, REAR, pageIntent());
        } catch (Exception | LinkageError e) {
            Log.w(TAG, "Rear display capabilities unavailable", e);
            return false;
        }
    }

    private boolean hasPermission(String permission) {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    /** Only return an occupancy category. Never return another app's identity or task ID. */
    @Override public synchronized int foreground() {
        if (panel() == null) return UNKNOWN;
        try {
            Object manager = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
            Class<?> api = Class.forName("android.app.IActivityTaskManager");
            List<?> tasks;
            try {
                tasks = (List<?>) api.getMethod("getAllRootTaskInfosOnDisplay", int.class).invoke(manager, REAR);
            } catch (ReflectiveOperationException denied) {
                // getTasks without REAL_GET_TASKS can hide other apps, so a partial list
                // must never be interpreted as an unoccupied display.
                if (!hasPermission("android.permission.REAL_GET_TASKS")) return UNKNOWN;
                tasks = (List<?>) api.getMethod("getTasks", int.class, boolean.class, boolean.class, int.class)
                        .invoke(manager, 32, false, false, REAR);
            }
            if (tasks == null) return UNKNOWN;
            int result = EMPTY;
            for (Object task : tasks) {
                Class<?> type = task.getClass();
                if (type.getField("displayId").getInt(task) != REAR) return UNKNOWN;
                boolean visible;
                try {
                    visible = type.getField("visible").getBoolean(task);
                } catch (NoSuchFieldException ignored) {
                    visible = type.getField("isVisible").getBoolean(task);
                }
                if (!visible) continue;
                ComponentName top = (ComponentName) type.getField("topActivity").get(task);
                if (top == null) return UNKNOWN;
                if (PAGE.equals(top)) result = OWN;
                else if (!RearModule.HOST.equals(top.getPackageName())) return OTHER;
                else if (result == EMPTY) result = LAUNCHER;
            }
            return result;
        } catch (Exception | LinkageError e) {
            return UNKNOWN;
        }
    }

    private boolean canShow() {
        int current = foreground();
        return current == EMPTY || current == LAUNCHER || current == OWN;
    }

    // HyperOS may reject a fresh launch on the lock screen. Only refocus an
    // existing, single-task RearCharge page already parked on the rear panel.
    private boolean reuseParkedPage(boolean standby) {
        try {
            Object manager = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
            Class<?> api = Class.forName("android.app.IActivityTaskManager");
            List<?> roots = (List<?>) api.getMethod("getAllRootTaskInfosOnDisplay", int.class).invoke(manager, REAR);
            if (roots == null) return false;
            for (Object root : roots) {
                Class<?> type = root.getClass();
                if (type.getField("displayId").getInt(root) != REAR
                        || !PAGE.equals(type.getField("topActivity").get(root))) continue;
                int[] children = (int[]) type.getField("childTaskIds").get(root);
                if (children == null || children.length != 1 || children[0] < 0) continue;
                if (standby) return true;
                if (!canShow()) return false;
                api.getMethod("setFocusedTask", int.class).invoke(manager, children[0]);
                return true;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // A ROM may only allow a standard ActivityOptions launch.
        }
        return false;
    }

    @Override public synchronized boolean launch(boolean standby, long session, int batteryLevel) {
        if (!canShow()) return false;
        try {
            if (!standby && interactive() != 1 && !wake()) return false;
            if (reuseParkedPage(standby)) return true;
            if (!canShow()) return false;
            Intent intent = pageIntent().putExtra("standby", standby)
                    .putExtra("animationSession", session).putExtra("batteryLevel", batteryLevel);
            ActivityOptions options = ActivityOptions.makeBasic().setLaunchDisplayId(REAR);
            context.startActivity(intent, options.toBundle());
            return true; // The app confirms visibility of its own Activity.
        } catch (RuntimeException | LinkageError e) {
            Log.w(TAG, "Could not submit rear launch", e);
            return false;
        }
    }

    @Override public synchronized WindowManager.LayoutParams newEditorPanel() {
        if (panel() == null) return null;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams();
        return RearEditorGestureFlags.enable(params) ? params : null;
    }

    @Override public synchronized int interactive() {
        Display display = panel();
        if (display == null) return -1;
        int state = display.getState();
        if (state == Display.STATE_UNKNOWN) return -1;
        return state == Display.STATE_ON ? 1 : 0;
    }

    @SuppressWarnings("deprecation")
    private PowerManager.WakeLock newLock(boolean wake) throws ReflectiveOperationException {
        int flags = PowerManager.SCREEN_BRIGHT_WAKE_LOCK;
        if (wake) flags |= PowerManager.ACQUIRE_CAUSES_WAKEUP;
        return (PowerManager.WakeLock) PowerManager.class.getMethod("newWakeLock",
                int.class, String.class, int.class).invoke(power, flags, "RearCharge:rear", REAR);
    }

    @Override public synchronized boolean wake() {
        if (!canShow()) return false;
        if (interactive() == 1) return true;
        if (hasPermission("android.permission.DEVICE_POWER")) {
            try {
                PowerManager.class.getMethod("wakeUp", long.class, int.class, String.class, int.class)
                        .invoke(power, SystemClock.uptimeMillis(), 0, "RearCharge:rear", REAR);
                return true;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                Log.d(TAG, "Using a scoped wake lease instead of display-specific wakeUp", e);
            }
        }
        try {
            if (pulse == null || !pulse.isHeld()) {
                // Bound the wake request even if the process disconnects before close().
                pulse = newLock(true);
                pulse.acquire(1000);
            }
            return true;
        } catch (Exception | LinkageError e) {
            Log.w(TAG, "Rear wake request unavailable", e);
            return false;
        }
    }

    @Override public synchronized boolean keepAwake(IBinder token, boolean enabled) {
        if (token == null || closed || (owner != null && !owner.equals(token))) return false;
        if (!enabled) return release();
        if (!canShow()) { release(); return false; }
        try {
            if (bright == null) {
                bright = newLock(false);
                bright.setReferenceCounted(false);
                owner = token;
                owner.linkToDeath(ownerDeath, 0);
            }
            // The charging client renews while visible. A frozen client must
            // not leave its lease held indefinitely in Xiaomi's host process.
            bright.acquire(90000);
            return true;
        } catch (Exception | LinkageError e) {
            release();
            return false;
        }
    }

    private boolean release() {
        try {
            if (pulse != null && pulse.isHeld()) pulse.release();
            pulse = null;
        } catch (RuntimeException e) {
            Log.w(TAG, "Timed wake request could not be cancelled", e);
        }
        try {
            if (bright != null && bright.isHeld()) bright.release();
        } catch (RuntimeException e) {
            Log.w(TAG, "Rear lease release failed", e);
            return false;
        }
        if (owner != null) {
            try { owner.unlinkToDeath(ownerDeath, 0); } catch (RuntimeException ignored) {}
        }
        owner = null;
        bright = null;
        return true;
    }

    @Override public synchronized void close() {
        closed = true;
        release();
        try { client.unlinkToDeath(this, 0); } catch (RuntimeException ignored) {}
    }

    @Override public void binderDied() { close(); }
}
