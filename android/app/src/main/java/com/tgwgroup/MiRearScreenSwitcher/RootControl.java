package com.tgwgroup.MiRearScreenSwitcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import com.topjohnwu.superuser.Shell;
import com.topjohnwu.superuser.ipc.RootService;

import java.io.IOException;
import java.util.function.Consumer;

/** Main-thread transport. ControlRouter owns the switch timeout and multiplexes callers. */
final class RootControl {
    private static final String TAG = "RootControl";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context app;
    private final Intent intent;
    private volatile Binding current;
    // libsu queues future binds behind the first launch until the new process replies.
    // Preserve only its startup task for an explicit retry after a failed launch.
    private Shell.Task pendingLaunch;

    RootControl(Context context) {
        app = context.getApplicationContext();
        intent = new Intent(app, RootTaskService.class);
    }

    void bind(boolean interactive, ServiceConnection client, Consumer<String> error) {
        if (current != null && current.client == client) return;
        // An app setting or a past grant is not proof of a live authorization. Never
        // call su on startup, while polling, or in response to a binder death.
        if (!interactive) {
            error.accept("root_authorization_required");
            return;
        }
        if (current != null) {
            error.accept("connection_failed");
            return;
        }
        Binding request = new Binding(client, error);
        current = request;
        Shell.EXECUTOR.execute(request::authorize);
    }

    void unbind(ServiceConnection client) {
        if (current != null && current.client == client) current.release();
    }

    private final class Binding implements ServiceConnection {
        private ServiceConnection client;
        private Consumer<String> error;
        private Shell launcher;
        private boolean submitted;

        Binding(ServiceConnection client, Consumer<String> error) {
            this.client = client;
            this.error = error;
        }

        private void authorize() {
            if (current != this) return;
            try {
                // Use an isolated shell. A denied attempt must not leave a cached
                // unprivileged shell that prevents the next explicit request.
                Shell shell = Shell.Builder.create().setContext(app).setTimeout(15).setCommands("su").build();
                main.post(() -> attach(shell));
            } catch (RuntimeException e) {
                String code = Boolean.FALSE.equals(Shell.isAppGrantedRoot())
                        ? "root_unavailable" : "root_denied";
                main.post(() -> fail(code));
            }
        }

        private void attach(Shell shell) {
            if (current != this) {
                closeShell(shell);
                return;
            }
            launcher = shell;
            if (!shell.isRoot()) {
                fail("root_denied");
                return;
            }
            try {
                // Execute only libsu's startup task on this specific grant.
                Shell.Task task = RootService.bindOrTask(intent, main::post, this);
                submitted = true;
                if (task != null) pendingLaunch = task;
                Shell.Task launch = pendingLaunch;
                if (launch != null) Shell.EXECUTOR.execute(() -> {
                    if (current != this) return;
                    try {
                        shell.execTask(launch);
                    } catch (IOException | RuntimeException e) {
                        main.post(() -> fail("connection_failed"));
                    }
                });
            } catch (RuntimeException e) {
                fail("connection_failed");
            }
        }

        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            pendingLaunch = null;
            if (current != this) {
                // libsu may finish a pending bind after cancellation.
                detach();
                return;
            }
            if (binder == null || !binder.isBinderAlive()) {
                fail("connection_failed");
                return;
            }
            closeShell(launcher);
            launcher = null;
            client.onServiceConnected(name, binder);
        }

        @Override public void onNullBinding(ComponentName name) {
            pendingLaunch = null;
            fail("connection_failed");
        }

        @Override public void onServiceDisconnected(ComponentName name) {
            if (current != this) return;
            ServiceConnection target = client;
            release();
            target.onServiceDisconnected(name);
        }

        private void fail(String code) {
            if (current != this) return;
            Consumer<String> target = error;
            release();
            target.accept(code);
        }

        private void release() {
            current = null;
            client = null;
            error = null;
            if (submitted) detach();
            closeShell(launcher);
            launcher = null;
        }

        private void detach() {
            try { RootService.unbind(this); }
            catch (RuntimeException e) { Log.w(TAG, "Root service unbind failed", e); }
        }
    }

    private static void closeShell(Shell shell) {
        if (shell == null) return;
        Shell.EXECUTOR.execute(() -> {
            try { shell.close(); }
            catch (IOException e) { Log.w(TAG, "Root launcher cleanup failed", e); }
        });
    }
}
