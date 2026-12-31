package dev.ugphoto.bridge;

import android.view.View;
import android.view.ViewTreeObserver;

/** Holds only the root's first draw; does not add an overlay or delay navigation. */
final class FolderRestoreGate implements ViewTreeObserver.OnPreDrawListener {
    private final View decor;
    private boolean holding = true;
    private final Runnable timeout;

    FolderRestoreGate(View decor, Runnable onTimeout) {
        this.decor = decor;
        timeout = () -> {
            if (!holding) return;
            release();
            onTimeout.run();
        };
        decor.getViewTreeObserver().addOnPreDrawListener(this);
        // A failed native composition/navigation must never leave a blank activity.
        decor.postDelayed(timeout, 5000);
    }

    @Override public boolean onPreDraw() { return !holding; }

    void release() {
        if (!holding) return;
        holding = false;
        decor.removeCallbacks(timeout);
        ViewTreeObserver observer = decor.getViewTreeObserver();
        if (observer.isAlive()) observer.removeOnPreDrawListener(this);
        decor.invalidate();
    }
}
