package com.tgwgroup.MiRearScreenSwitcher;

import android.os.Handler;
import android.os.Looper;
import com.tgwgroup.rearcharge.bridge.RearModuleProtocol;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Deterministic connection, authorization, and preferences races without any real grants. */
public final class ControlRouterTest {
    private static int checks;
    private static void expect(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }
    private static final class Endpoint implements ControlRouter.Link {
        final String mode;
        boolean asked, closed;
        Consumer<String> opened, checked;
        Runnable lost;
        Endpoint(String mode) { this.mode = mode; }
        @Override public void open(boolean user, Consumer<String> done, Runnable lost) {
            asked = user;
            opened = done;
            this.lost = lost;
        }
        @Override public void verify(Consumer<String> result) { checked = result; }
        @Override public boolean alive() { return !closed; }
        @Override public void close() {
            expect(!closed, "connection closed twice");
            closed = true;
        }
        void success() {
            opened.accept(null);
            checked.accept(null);
        }
    }
    private static final class Host implements ControlRouter.Host<Endpoint> {
        final List<Endpoint> all = new ArrayList<>();
        final List<String> results = new ArrayList<>();
        final ControlRouter<Endpoint> router;
        String writing;
        Consumer<Boolean> commit;
        Endpoint visible;
        Host(String initial) {
            router = new ControlRouter<>(new Handler(Looper.getMainLooper()), this, initial);
            router.start();
        }
        @Override public Endpoint create(String mode) {
            all.add(new Endpoint(mode));
            return latest();
        }
        Endpoint latest() { return all.get(all.size()-1); }
        Endpoint choose(String mode) {
            router.select(mode, results::add);
            return latest();
        }
        @Override public void save(String mode, Consumer<Boolean> response) {
            writing = mode;
            commit = response;
        }
        @Override public void changed(Endpoint target) {
            if (visible != null) expect(visible.closed, "old channel must retire first");
            visible = target;
        }
    }

    public static void main(String[] args) {
        Host h = new Host("unexpected");
        Endpoint baseline = h.latest();
        expect("shizuku".equals(baseline.mode) && !baseline.asked, "safe startup default");
        baseline.success();
        expect(h.visible == baseline && h.writing == null, "startup does not overwrite preferences");
        Endpoint root = h.choose("root");
        expect(root.asked && h.router.busy(), "root only after user confirmation");
        h.choose("lsp");
        expect("busy".equals(h.results.remove(0)) && h.latest() == root, "single switch at a time");
        root.opened.accept("root_denied");
        expect(h.visible == baseline && h.router.error() == null && h.writing == null,
                "failed selection must not overwrite state or the current channel error");
        expect("root_denied".equals(h.results.remove(0)), "deliver denial");
        root.opened.accept(null);
        root.lost.run();
        expect(root.checked == null && h.visible == baseline, "late grant and loss ignored");

        expect(".BIND_REAR_V2".equals(RearModuleProtocol.BIND_SUFFIX),
                "embedded module rendezvous must not reach a standalone V1 receiver");
        Endpoint lsp = h.choose("lsp");
        lsp.opened.accept("lsp_inactive");
        expect("lsp_inactive".equals(h.results.remove(0)) && lsp.closed && h.visible == baseline
                && h.writing == null, "a missing V2 response cannot displace Shizuku");
        lsp = h.choose("lsp");
        lsp.opened.accept(null);
        expect(h.visible == baseline && h.writing == null, "module binder is not proof of capability");
        lsp.checked.accept("unsupported");
        expect("unsupported".equals(h.results.remove(0)) && h.visible == baseline, "incompatible module");
        Endpoint timed = h.choose("lsp");
        Handler.advance(9000);
        timed.opened.accept(null);
        expect("timeout".equals(h.results.remove(0)) && timed.closed && h.visible == baseline, "late timeout");
        root = h.choose("root");
        root.success();
        expect("root".equals(h.writing) && h.visible == baseline && !baseline.closed, "commit before swapping");
        h.commit.accept(false);
        expect("shizuku".equals(h.writing) && h.router.busy(), "commit failure restores previous preference");
        h.commit.accept(true);
        expect("save_failed".equals(h.results.remove(0)) && root.closed && h.visible == baseline, "rollback");
        lsp = h.choose("lsp");
        lsp.success();
        lsp.lost.run();
        h.commit.accept(true);
        expect("shizuku".equals(h.writing), "endpoint died during commit, roll back");
        h.commit.accept(true);
        expect("connection_failed".equals(h.results.remove(0)) && h.visible == baseline, "do not publish dead service");
        root = h.choose("root");
        root.success();
        h.commit.accept(true);
        expect(h.results.remove(0) == null && baseline.closed && h.visible == root
                && "root".equals(h.router.mode()), "only verified and committed channel drives the display");
        lsp = h.choose("lsp");
        lsp.opened.accept(null);
        lsp.checked.accept("lsp_editor_unsupported");
        expect("lsp_editor_unsupported".equals(h.results.remove(0)) && lsp.closed
                && h.visible == root && !root.closed && "root".equals(h.writing) && h.router.error() == null,
                "a live module without a protected ring editor cannot replace Root");
        baseline.lost.run();
        expect(h.visible == root && !root.closed, "Shizuku death cannot invalidate root");
        int previous = h.all.size();
        h.choose("root");
        root.checked.accept(null);
        expect(h.all.size() == previous && h.results.remove(0) == null, "recheck existing grant without prompting");
        root.lost.run();
        expect(h.visible == null && "root".equals(h.router.mode()), "lost connection keeps mode");
        Handler.advance(1000);
        Endpoint restored = h.latest();
        expect(restored != root && !restored.asked && "root".equals(restored.mode), "passive reconnect");
        restored.opened.accept("root_authorization_required");
        Handler.advance(120000);
        expect(h.latest() == restored && !h.router.busy(), "no root prompt loop");
        h.router.stop();

        Host cold = new Host("root");
        expect(!cold.latest().asked && "root".equals(cold.latest().mode), "restart never requests su");
        cold.router.stop();
        Host revoked = new Host("shizuku");
        revoked.latest().success();
        revoked.router.revoked("permission_denied");
        expect(revoked.visible == null && "permission_denied".equals(revoked.router.error()), "revoked grant retired");
        revoked.router.stop();
        Host stopped = new Host("shizuku");
        stopped.latest().success();
        Endpoint late = stopped.choose("root");
        late.success();
        stopped.router.stop();
        stopped.router.start();
        stopped.commit.accept(true);
        expect("shizuku".equals(stopped.writing), "a new owner cannot adopt a retired grant during persistence");
        stopped.commit.accept(true);
        expect(late.closed && stopped.router.current() == null, "old request stays retired after restart");
        expect(stopped.latest() != late && !stopped.latest().asked && "shizuku".equals(stopped.latest().mode),
                "restore the last saved preference after rollback");
        stopped.router.stop();
        Host absent = new Host("lsp");
        Handler.advance(180000);
        expect(absent.all.size() == 6, "reconnect budget is bounded");
        expect(absent.all.stream().allMatch(e -> e.closed && !e.asked && "lsp".equals(e.mode)),
                "no automatic backend change or prompt");
        absent.router.stop();
        Host editorUnavailable = new Host("lsp");
        Endpoint loaded = editorUnavailable.latest();
        loaded.success();
        editorUnavailable.choose("lsp");
        loaded.checked.accept("lsp_editor_unsupported");
        Handler.advance(180000);
        expect(loaded.closed && editorUnavailable.visible == null && editorUnavailable.all.size() == 1
                && "lsp_editor_unsupported".equals(editorUnavailable.router.error()),
                "failed editor recheck retires a previously connected module without retrying unsupported ROMs");
        editorUnavailable.router.stop();
        System.out.println("PASS: " + checks + " rear control routing assertions");
    }
}
