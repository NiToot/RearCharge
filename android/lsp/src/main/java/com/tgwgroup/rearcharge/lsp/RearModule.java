package com.tgwgroup.rearcharge.lsp;

import android.app.Application;
import android.app.Instrumentation;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.IBinder;
import android.util.Log;

import com.tgwgroup.rearcharge.bridge.IRearConnection;
import com.tgwgroup.rearcharge.bridge.RearModuleProtocol;
import io.github.libxposed.api.XposedModule;

/** Registers a single, signature-protected rendezvous in Xiaomi's rear display app. */
public final class RearModule extends XposedModule {
    static final String HOST = "com.xiaomi.subscreencenter";
    static final String CLIENT = "com.tgwgroup.MiRearScreenSwitcher.rearcharge";
    static final String PERMISSION = CLIENT + RearModuleProtocol.PERMISSION_SUFFIX;
    private static final String BIND = CLIENT + RearModuleProtocol.BIND_SUFFIX;
    private static final String TAG = "RearCharge.LSP";
    private boolean registered;

    @Override public void onPackageReady(PackageReadyParam param) {
        if (android.os.Build.VERSION.SDK_INT < 34 || !param.isFirstPackage() || !HOST.equals(param.getPackageName())
                || !HOST.equals(Application.getProcessName())) return;
        registerInHost();
    }

    @androidx.annotation.RequiresApi(34)
    private void registerInHost() {
        try {
            ApplicationInfo module = getModuleApplicationInfo();
            if (module == null || !CLIENT.equals(module.packageName) || module.sourceDir == null) return;
            hook(Instrumentation.class.getMethod("callApplicationOnCreate", Application.class))
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            Application app = (Application) chain.getArg(0);
                            if (!registered && HOST.equals(app.getPackageName())) {
                                app.registerReceiver(new Rendezvous(module.sourceDir), new IntentFilter(BIND),
                                        PERMISSION, null, Context.RECEIVER_EXPORTED);
                                registered = true;
                            }
                        } catch (RuntimeException | LinkageError e) {
                            Log.w(TAG, "Rear control receiver unavailable", e);
                        }
                        return result;
                    });
        } catch (Exception | LinkageError e) {
            Log.w(TAG, "Rear control entry unavailable", e);
        }
    }

    @androidx.annotation.RequiresApi(34)
    private static final class Rendezvous extends BroadcastReceiver {
        private final String modulePath;
        Rendezvous(String modulePath) { this.modulePath = modulePath; }

        @Override public void onReceive(Context context, Intent intent) {
            RearLink link = null;
            try {
                if (!BIND.equals(intent.getAction()) || !HOST.equals(intent.getPackage())
                        || !CLIENT.equals(getSentFromPackage())) return;
                PackageManager pm = context.getPackageManager();
                int uid = getSentFromUid();
                // Both ends now come from the same signed APK. Reject a stale host
                // after an update until it reloads the installed module.
                ApplicationInfo installed = pm.getApplicationInfo(CLIENT, 0);
                if (uid < 0 || uid != installed.uid || !modulePath.equals(installed.sourceDir)) {
                    Log.w(TAG, "RearCharge sender or loaded APK does not match the installed app");
                    return;
                }
                Bundle extras = intent.getExtras();
                IBinder token = extras == null ? null : extras.getBinder("callback");
                if (token == null) return;
                link = new RearLink(context.getApplicationContext(), uid, token);
                token.linkToDeath(link, 0);
                IRearConnection.Stub.asInterface(token).connected(link);
            } catch (Exception | LinkageError e) {
                if (link != null) link.close();
                Log.w(TAG, "Rear control handshake failed", e);
            }
        }
    }
}
