package com.tgwgroup.MiRearScreenSwitcher;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import rikka.shizuku.Shizuku;

/** One selected transport per app. Only select() may request a new user grant. */
final class RearControlClient implements ControlRouter.Host<RearControlConnection> {
    interface Listener { void onControlChanged(RearControlConnection control); }
    private static final String KEY = "rear_control_mode";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Executor WRITER = Executors.newSingleThreadExecutor();
    private static RearControlClient instance;
    private final Application context;
    private final SharedPreferences prefs;
    private final ControlRouter<RearControlConnection> router;
    private final Set<Listener> listeners = Collections.newSetFromMap(new IdentityHashMap<>());
    private RootControl root;
    private final Shizuku.OnBinderReceivedListener received = () -> MAIN.post(this::shizukuReady);
    private final Shizuku.OnRequestPermissionResultListener permission =
            (code, result) -> MAIN.post(this::shizukuReady);

    static RearControlClient get(Context context) {
        if (instance == null) instance = new RearControlClient((Application) context.getApplicationContext());
        return instance;
    }
    private RearControlClient(Application context) {
        this.context = context;
        prefs = context.getSharedPreferences("mrss_settings", Context.MODE_PRIVATE);
        Object mode = prefs.getAll().get(KEY);
        router = new ControlRouter<>(MAIN, this, mode instanceof String ? (String) mode : null);
    }
    private void shizukuReady() {
        if (!listeners.isEmpty() && ControlRouter.SHIZUKU.equals(router.mode())
                && RearControlConnection.shizukuGranted()) router.start();
    }

    static void bind(Context context, Listener listener) {
        Context app = context.getApplicationContext();
        MAIN.post(() -> get(app).add(listener));
    }

    static void unbind(Listener listener) {
        MAIN.post(() -> {
            if (instance != null) instance.remove(listener);
        });
    }

    private void add(Listener listener) {
        if (!listeners.add(listener)) return;
        if (listeners.size() == 1) {
            Shizuku.addBinderReceivedListenerSticky(received);
            Shizuku.addRequestPermissionResultListener(permission);
        }
        router.start();
        if (connected()) listener.onControlChanged(router.current());
    }
    private void remove(Listener listener) {
        if (!listeners.remove(listener) || !listeners.isEmpty()) return;
        Shizuku.removeBinderReceivedListener(received);
        Shizuku.removeRequestPermissionResultListener(permission);
        router.stop();
    }
    boolean connected() {
        if (router.current() == null || !router.current().alive()) return false;
        if (ControlRouter.SHIZUKU.equals(router.mode()) && !RearControlConnection.shizukuGranted()) {
            router.revoked("permission_denied");
            return false;
        }
        return true;
    }
    Map<String, Object> state() { return state(null); }
    private Map<String, Object> state(String issue) {
        boolean connected = connected();
        if (issue == null) issue = router.error();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("mode", router.mode());
        result.put("connected", connected);
        result.put("authorized", ControlRouter.SHIZUKU.equals(router.mode())
                ? RearControlConnection.shizukuGranted() : connected);
        result.put("busy", router.busy());
        result.put("error", issue);
        result.put("ok", connected && issue == null);
        return result;
    }

    void select(String mode, Consumer<Map<String, Object>> reply) {
        if (RearAlignmentSession.active()) { reply.accept(state("busy")); return; }
        router.select(mode, issue -> reply.accept(state(issue)));
    }

    @Override public RearControlConnection create(String mode) {
        boolean direct = ControlRouter.ROOT.equals(mode);
        if (direct && root == null) root = new RootControl(context);
        return new RearControlConnection(context, MAIN, mode, direct ? root : null);
    }
    @Override public void save(String mode, Consumer<Boolean> completion) {
        WRITER.execute(() -> {
            boolean saved;
            try { saved = prefs.edit().putString(KEY, mode).commit(); }
            catch (RuntimeException e) { saved = false; }
            boolean result = saved;
            MAIN.post(() -> completion.accept(result));
        });
    }
    @Override public void changed(RearControlConnection current) {
        for (Listener listener : new ArrayList<>(listeners)) {
            try { listener.onControlChanged(current); }
            catch (RuntimeException error) { Log.w("RearControl", "Client update failed", error); }
        }
    }
}
