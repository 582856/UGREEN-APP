package dev.ugphoto.bridge;

import android.view.View;

/** Tests the actual production first-draw gate against a synthetic frame queue. */
public final class FolderRestoreGateTest {
    private static int checks;
    private static void check(boolean value, String name) {
        checks++;
        if (!value) throw new AssertionError(name);
    }
    public static void main(String[] args) {
        View root = new View();
        int[] fallbacks = {0};
        FolderRestoreGate gate = new FolderRestoreGate(root, () -> fallbacks[0]++);
        check(root.observer.listeners.size() == 1, "installed before native home frames");
        check(!root.observer.draw(), "root first frame blocked");
        check(!root.observer.draw(), "root stays hidden while native initialization runs");
        check(root.delay == 5000 && root.scheduled != null, "bounded failure fallback queued");
        check(fallbacks[0] == 0, "no artificial startup delay or eager fallback");
        Runnable staleTimeout = root.scheduled;
        gate.release(); // Home stopped after the child became visible.
        check(root.observer.draw(), "returning to root draws normally");
        check(root.observer.listeners.isEmpty(), "listener removed after navigation");
        check(root.scheduled == null, "timeout removed after navigation");
        check(root.invalidations == 1, "successful release requests a frame");
        gate.release();
        staleTimeout.run();
        check(root.invalidations == 1 && fallbacks[0] == 0, "releases and stale callbacks are harmless");

        View failedRoot = new View();
        FolderRestoreGate failed = new FolderRestoreGate(failedRoot, () -> {
            check(failedRoot.observer.draw(), "fallback releases rendering before cancellation callback");
            fallbacks[0]++;
        });
        check(!failedRoot.observer.draw(), "failed launch initially holds root");
        Runnable timeout = failedRoot.scheduled;
        timeout.run();
        check(failedRoot.observer.draw(), "failed native launch cannot leave a blank root");
        check(fallbacks[0] == 1, "one timeout cancellation");
        check(failedRoot.scheduled == null && failedRoot.observer.listeners.isEmpty(), "fallback cleans up");
        timeout.run();
        failed.release();
        check(fallbacks[0] == 1, "timeout only fires once");

        View destroyedRoot = new View();
        FolderRestoreGate destroyed = new FolderRestoreGate(destroyedRoot, () -> fallbacks[0]++);
        destroyedRoot.observer.alive = false;
        destroyed.release();
        check(destroyedRoot.scheduled == null, "destroyed window cancels timeout");
        check(destroyed.onPreDraw(), "dead observer does not retain a draw veto");
        check(fallbacks[0] == 1, "destroy is not a restore failure");
        System.out.println("PASS: " + checks + " offline first-draw gate checks (no phone/NAS)");
    }
}
