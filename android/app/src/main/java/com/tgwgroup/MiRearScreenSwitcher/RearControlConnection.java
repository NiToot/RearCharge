package com.tgwgroup.MiRearScreenSwitcher;

import android.app.BroadcastOptions;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.hardware.display.DisplayManager;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;
import android.view.WindowManager;
import com.tgwgroup.rearcharge.bridge.IRearConnection;
import com.tgwgroup.rearcharge.bridge.IRearLink;
import com.tgwgroup.rearcharge.bridge.RearModuleProtocol;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import rikka.shizuku.Shizuku;

/** Only the charging page, its editor and its display-scoped wake lease use this surface. */
final class RearControlConnection implements ControlRouter.Link, ServiceConnection {
    private static final String TAG = "RearControl";
    private static final String MODULE_PERMISSION = BuildConfig.APPLICATION_ID + RearModuleProtocol.PERMISSION_SUFFIX;
    private static final String PAGE = BuildConfig.APPLICATION_ID + "/" + RearScreenChargingActivity.class.getName();
    private static final Executor IO = Executors.newFixedThreadPool(3);
    private static int permissionSequence = 3100;
    private final Context context;
    private final Handler main;
    private final String mode;
    private final RootControl root;
    private Consumer<String> ready;
    private Runnable lost;
    private boolean bound;
    private volatile boolean closed;
    private IBinder binder;
    private ITaskService tasks;
    private IRearLink module;
    private volatile WindowManager.LayoutParams editorTemplate;
    private Shizuku.OnRequestPermissionResultListener permission;
    private final Runnable moduleTimeout = () -> opened("lsp_inactive");
    private final IBinder.DeathRecipient death = this::disconnected;

    RearControlConnection(Context context, Handler main, String mode, RootControl root) {
        this.context = context;
        this.main = main;
        this.mode = mode;
        this.root = root;
    }

    static boolean shizukuGranted() {
        try { return Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED; }
        catch (RuntimeException e) { return false; }
    }

    @Override public void open(boolean interactive, Consumer<String> ready, Runnable lost) {
        this.ready = ready;
        this.lost = lost;
        if (ControlRouter.LSP.equals(mode)) {
            requestModule();
        } else if (ControlRouter.ROOT.equals(mode)) {
            bound = true;
            root.bind(interactive, this, error -> main.post(() -> opened(error)));
        } else if (!Shizuku.pingBinder()) {
            opened("shizuku_stopped");
        } else if (shizukuGranted()) {
            bindShizuku();
        } else if (!interactive) {
            opened("permission_denied");
        } else {
            int request = ++permissionSequence;
            permission = (code, result) -> {
                if (request != code) return;
                main.post(() -> {
                    if (closed || permission == null) return;
                    removePermissionListener();
                    if (result == PackageManager.PERMISSION_GRANTED && shizukuGranted()) bindShizuku();
                    else opened("permission_denied");
                });
            };
            Shizuku.addRequestPermissionResultListener(permission);
            Shizuku.requestPermission(request);
        }
    }

    private void removePermissionListener() {
        if (permission != null) {
            Shizuku.removeRequestPermissionResultListener(permission);
            permission = null;
        }
    }
    private void bindShizuku() {
        bound = true;
        TaskServiceClient.bind(null, this);
    }

    @SuppressWarnings("deprecation")
    private boolean hasModulePermission() {
        try {
            PermissionInfo permission = context.getPackageManager().getPermissionInfo(MODULE_PERMISSION, 0);
            return BuildConfig.APPLICATION_ID.equals(permission.packageName)
                    && (permission.protectionLevel & PermissionInfo.PROTECTION_MASK_BASE)
                    == PermissionInfo.PROTECTION_SIGNATURE
                    && context.checkSelfPermission(MODULE_PERMISSION) == PackageManager.PERMISSION_GRANTED;
        } catch (PackageManager.NameNotFoundException e) { return false; }
    }

    private void requestModule() {
        if (Build.VERSION.SDK_INT < 34) { opened("unsupported"); return; }
        if (!hasModulePermission()) { opened("lsp_signature"); return; }
        int hostUid;
        try {
            ApplicationInfo host = context.getPackageManager().getApplicationInfo(TaskSnapshot.REAR_LAUNCHER, 0);
            if ((host.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0) {
                opened("unsupported");
                return;
            }
            hostUid = host.uid;
        } catch (PackageManager.NameNotFoundException e) { opened("unsupported"); return; }
        IRearConnection callback = new IRearConnection.Stub() {
            @Override public void connected(IRearLink link) {
                if (Binder.getCallingUid() != hostUid) return;
                main.post(() -> {
                    if (closed || binder != null) {
                        if (link != null && link.asBinder() != binder) closeModule(link);
                        return;
                    }
                    main.removeCallbacks(moduleTimeout);
                    if (link == null) { opened("lsp_disconnected"); return; }
                    module = link;
                    attach(link.asBinder());
                });
            }
        };
        Bundle extras = new Bundle();
        extras.putBinder("callback", callback.asBinder());
        Intent request = new Intent(BuildConfig.APPLICATION_ID + RearModuleProtocol.BIND_SUFFIX)
                .setPackage(TaskSnapshot.REAR_LAUNCHER)
                .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY | Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtras(extras);
        main.postDelayed(moduleTimeout, 5000);
        context.sendBroadcast(request, null, BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle());
    }

    @Override public void onServiceConnected(ComponentName name, IBinder service) {
        main.post(() -> {
            if (closed || binder != null) return;
            tasks = ITaskService.Stub.asInterface(service);
            attach(service);
        });
    }
    @Override public void onServiceDisconnected(ComponentName name) { disconnected(); }
    @Override public void onBindingDied(ComponentName name) { disconnected(); }
    @Override public void onNullBinding(ComponentName name) { disconnected(); }
    private void disconnected() {
        main.post(() -> { if (!closed) lost.run(); });
    }

    private void attach(IBinder value) {
        binder = value;
        if (!alive()) { opened("connection_failed"); return; }
        try {
            binder.linkToDeath(death, 0);
        } catch (RemoteException e) { opened("connection_failed"); return; }
        opened(null);
    }

    private void opened(String failure) {
        if (closed || ready == null) return;
        Consumer<String> callback = ready;
        ready = null;
        callback.accept(failure);
    }

    @Override public boolean alive() { return !closed && binder != null && binder.isBinderAlive(); }

    @Override public void verify(Consumer<String> result) {
        IO.execute(() -> {
            String issue;
            try {
                issue = probe();
            } catch (Exception | LinkageError e) {
                Log.w(TAG, "Rear connection check failed", e);
                issue = module != null ? "lsp_disconnected" : "connection_failed";
            }
            String response = issue;
            main.post(() -> { if (!closed) result.accept(response); });
        });
    }

    private String probe() throws RemoteException {
        if (!alive() || !binder.pingBinder()) return "connection_failed";
        if (ControlRouter.SHIZUKU.equals(mode) && !shizukuGranted()) return "permission_denied";
        if (module != null) {
            if (!hasModulePermission()) return "lsp_signature";
            if (!module.available()) return "unsupported";
        } else if (!tasks.isBuiltInRearDisplay()) return "unsupported";
        DisplayManager dm = context.getSystemService(DisplayManager.class);
        if (dm == null || dm.getDisplay(1) == null) return "unsupported";
        // An empty display is valid. A failed task query must not be treated as empty.
        foreground();
        if (module != null) {
            // V2 requires double-tap protection. Reject the candidate before saving its mode.
            editorTemplate = module.newEditorPanel();
            return editorTemplate == null ? "lsp_editor_unsupported" : null;
        }
        // Root and Shizuku retain their existing inline fallback on unsupported ROMs.
        try {
            editorTemplate = tasks.newEditorPanel();
        } catch (RemoteException | RuntimeException | LinkageError unavailable) {
            editorTemplate = null;
            Log.i(TAG, "No dedicated editor window on this connection");
        }
        return null;
    }

    WindowManager.LayoutParams editorPanel() {
        WindowManager.LayoutParams template = editorTemplate;
        if (closed || template == null) return null;
        WindowManager.LayoutParams panel = new WindowManager.LayoutParams();
        panel.copyFrom(template);
        return panel;
    }

    int foreground() throws RemoteException {
        if (closed) throw new RemoteException("Retired control connection");
        if (module != null) {
            int owner = module.foreground();
            if (owner < IRearLink.EMPTY || owner > IRearLink.OTHER) throw new RemoteException("Unknown rear owner");
            return owner;
        }
        String value = tasks.getForegroundAppOnDisplay(1);
        if (value == null) return IRearLink.EMPTY;
        if (!TaskSnapshot.canShowRearCharging(BuildConfig.APPLICATION_ID, value)) return IRearLink.OTHER;
        return value.startsWith(BuildConfig.APPLICATION_ID + ":") ? IRearLink.OWN : IRearLink.LAUNCHER;
    }

    boolean launch(Bundle extras) throws RemoteException {
        if (closed) return false;
        if (module != null) return module.launch(extras.getBoolean("standby", false),
                extras.getLong("animationSession", -1L), extras.getInt("batteryLevel", -1));
        return tasks.launchRearActivity(PAGE, extras);
    }
    boolean wake() throws RemoteException {
        return !closed && (module != null ? module.wake() : tasks.wakeDisplay(1));
    }
    int interactive() throws RemoteException {
        return closed ? -1 : module != null ? module.interactive() : tasks.getRearInteractiveState();
    }
    boolean needsLeaseRenewal() { return module != null; }
    boolean keepAwake(IBinder owner, boolean enabled) throws RemoteException {
        if (closed && enabled) return false;
        return module != null ? module.keepAwake(owner, enabled) : tasks.setRearScreenWakeLock(owner, enabled);
    }
    ITaskService shizukuTasks() { return ControlRouter.SHIZUKU.equals(mode) ? tasks : null; }
    void observe(ITaskObserver observer, boolean enable) {
        if (tasks == null) return;
        IO.execute(() -> {
            try {
                if (enable && !closed) tasks.registerTaskObserver(observer);
                if (!enable || closed) tasks.unregisterTaskObserver(observer);
            } catch (Exception e) { Log.w(TAG, "Task observer unavailable", e); }
        });
    }

    private static void closeModule(IRearLink link) {
        IO.execute(() -> {
            try { link.close(); }
            catch (Exception e) { Log.w(TAG, "Rear module disconnected during release", e); }
        });
    }
    @Override public void close() {
        if (closed) return;
        closed = true;
        ready = null;
        lost = null;
        main.removeCallbacks(moduleTimeout);
        removePermissionListener();
        if (binder != null) {
            try { binder.unlinkToDeath(death, 0); } catch (RuntimeException ignored) { }
        }
        if (module != null) closeModule(module);
        if (bound) {
            if (root != null) root.unbind(this);
            else TaskServiceClient.unbind(null, this, false);
        }
    }
}
