package com.tgwgroup.MiRearScreenSwitcher;

import android.content.Intent;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Process;
import android.os.RemoteException;

import com.topjohnwu.superuser.ipc.RootService;

/** Non-daemon libsu service, owned exclusively by the bound RearCharge process. */
public final class RootTaskService extends RootService {
    private ChargingTasks tasks;

    @Override public IBinder onBind(Intent intent) {
        if (Process.myUid() != 0) return null;
        int appUid = getApplicationInfo().uid;
        if (appUid <= 0) return null;
        if (tasks == null) tasks = new ChargingTasks(appUid);
        return tasks;
    }

    @Override public void onDestroy() {
        if (tasks != null) tasks.close();
        tasks = null;
        super.onDestroy();
    }

    /** TaskService also has legacy shell/recording APIs. Never expose them over this binder. */
    private static final class ChargingTasks extends TaskService {
        private final int appUid;

        ChargingTasks(int uid) { appUid = uid; }

        @Override public boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (Binder.getCallingUid() != appUid) {
                throw new SecurityException("RearCharge client required");
            }
            switch (code) {
                case IBinder.INTERFACE_TRANSACTION:
                case TRANSACTION_getForegroundAppOnDisplay:
                case TRANSACTION_registerTaskObserver:
                case TRANSACTION_unregisterTaskObserver:
                case TRANSACTION_wakeDisplay:
                case TRANSACTION_launchRearActivity:
                case TRANSACTION_setRearScreenWakeLock:
                case TRANSACTION_getRearInteractiveState:
                case TRANSACTION_isBuiltInRearDisplay:
                case TRANSACTION_newEditorPanel:
                    return super.onTransact(code, data, reply, flags);
                default:
                    throw new SecurityException("Not a rear charging operation");
            }
        }

        @Override public String getForegroundAppOnDisplay(int displayId) throws RemoteException {
            if (displayId != 1) throw new SecurityException("Rear display required");
            return super.getForegroundAppOnDisplay(1);
        }

        @Override public boolean wakeDisplay(int displayId) {
            return displayId == 1 && super.wakeDisplay(1);
        }

        @Override public boolean launchRearActivity(String component, Bundle extras) {
            String charging = BuildConfig.APPLICATION_ID + "/" + RearScreenChargingActivity.class.getName();
            if (!charging.equals(component) || extras == null) return false;
            Bundle safe = new Bundle();
            for (String key : extras.keySet()) {
                Object value = extras.get(key);
                if ("standby".equals(key) && value instanceof Boolean) {
                    safe.putBoolean("standby", (Boolean) value);
                } else if ("batteryLevel".equals(key) && value instanceof Integer) {
                    safe.putInt("batteryLevel", (Integer) value);
                } else if ("animationSession".equals(key) && value instanceof Long) {
                    safe.putLong("animationSession", (Long) value);
                } else {
                    return false;
                }
            }
            return super.launchRearActivity(charging, safe);
        }
    }
}
