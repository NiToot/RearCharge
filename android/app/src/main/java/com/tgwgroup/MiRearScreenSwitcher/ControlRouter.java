package com.tgwgroup.MiRearScreenSwitcher;

import android.os.Handler;
import java.util.function.Consumer;

/** Serialized on the main looper. A candidate cannot drive the display until commit succeeds. */
final class ControlRouter<T extends ControlRouter.Link> {
    static final String SHIZUKU = "shizuku", ROOT = "root", LSP = "lsp";
    interface Link {
        void open(boolean interactive, Consumer<String> ready, Runnable lost);
        void verify(Consumer<String> result);
        boolean alive();
        void close();
    }
    interface Host<T> {
        T create(String mode);
        void save(String mode, Consumer<Boolean> completion);
        void changed(T current);
    }
    private final Handler main;
    private final Host<T> host;
    private String mode, error;
    private T live;
    private boolean running;
    private int retries;
    private final Runnable retry = this::restore;
    private Attempt pending;

    ControlRouter(Handler main, Host<T> host, String stored) {
        this.main = main;
        this.host = host;
        mode = valid(stored) ? stored : SHIZUKU;
    }

    private static boolean valid(String value) {
        return SHIZUKU.equals(value) || ROOT.equals(value) || LSP.equals(value);
    }
    String mode() { return mode; }
    String error() { return error; }
    T current() { return live; }
    boolean busy() { return pending != null && (pending.user || pending.saving); }

    void revoked(String issue) {
        if (live == null) return;
        if (pending != null && pending.link == live) pending.finish(issue);
        else {
            disconnect();
            error = issue;
        }
    }

    void start() {
        running = true;
        if (live != null && !live.alive()) lost(live);
        restore();
    }

    void stop() {
        running = false;
        main.removeCallbacks(retry);
        if (pending != null) pending.finish("connection_failed");
        if (live != null) {
            live.close();
            live = null;
        }
    }

    private void restore() {
        if (running && live == null && pending == null) begin(mode, null);
    }

    void select(String target, Consumer<String> reply) {
        if (!valid(target)) { reply.accept("unsupported"); return; }
        if (busy()) { reply.accept("busy"); return; }
        if (pending != null) pending.finish("connection_failed");
        if (live != null && !live.alive()) disconnect();
        retries = 0;
        begin(target, reply);
    }

    private void begin(String target, Consumer<String> reply) {
        main.removeCallbacks(retry);
        Attempt next = new Attempt(target, reply);
        pending = next;
        next.start();
    }

    private void lost(T link) {
        if (pending != null && pending.link == link) {
            pending.finish("connection_failed");
        } else if (live == link) {
            disconnect();
            scheduleRetry();
        }
    }

    private void disconnect() {
        T old = live;
        live = null;
        error = LSP.equals(mode) ? "lsp_disconnected" : "connection_failed";
        old.close();
        host.changed(null);
    }

    private void scheduleRetry() {
        if (!running || live != null || pending != null || retries >= 5) return;
        if (!"connection_failed".equals(error) && !"lsp_disconnected".equals(error)
                && !"timeout".equals(error) && !"lsp_inactive".equals(error)) return;
        main.removeCallbacks(retry);
        main.postDelayed(retry, 1000L << retries++);
    }

    private final class Attempt {
        final String target;
        final Consumer<String> reply;
        final boolean user;
        final T link;
        boolean saving, failedDuringSave;
        final Runnable timeout = () -> finish("timeout");

        Attempt(String target, Consumer<String> reply) {
            this.target = target;
            this.reply = reply;
            user = reply != null;
            link = target.equals(mode) && live != null && live.alive() ? live : host.create(target);
        }

        void start() {
            main.postDelayed(timeout, user && !LSP.equals(target) ? 45000 : 8500);
            try {
                if (link == live) opened(null);
                else link.open(user, this::opened, () -> lost(link));
            } catch (RuntimeException e) { finish("connection_failed"); }
        }

        void opened(String failure) {
            if (pending != this || saving) return;
            if (failure != null) { finish(failure); return; }
            main.removeCallbacks(timeout);
            main.postDelayed(timeout, 7000);
            link.verify(this::verified);
        }

        void verified(String failure) {
            if (pending != this || saving) return;
            if (failure != null || !link.alive()) {
                finish(failure != null ? failure : "connection_failed");
                return;
            }
            if (target.equals(mode)) { finish(null); return; }
            saving = true;
            main.removeCallbacks(timeout);
            host.save(target, success -> {
                if (success && !failedDuringSave && link.alive() && running) {
                    saving = false;
                    finish(null);
                    return;
                }
                // SharedPreferences.commit may update memory even on a failed disk write.
                host.save(mode, ignored -> {
                    saving = false;
                    finish(success ? "connection_failed" : "save_failed");
                    if (failedDuringSave && live == null) restore();
                });
            });
        }

        void finish(String failure) {
            if (pending != this) return;
            if (saving) { failedDuringSave = true; return; }
            main.removeCallbacks(timeout);
            pending = null;
            if (failure == null) {
                T old = live;
                mode = target;
                live = link;
                retries = 0;
                error = null;
                if (old != live) {
                    if (old != null) old.close();
                    host.changed(live);
                }
            } else {
                if (live == link) disconnect();
                else link.close();
                if (target.equals(mode)) error = failure;
                scheduleRetry();
            }
            if (reply != null) reply.accept(failure);
        }
    }
}
