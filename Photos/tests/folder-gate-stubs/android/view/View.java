package android.view;

/** Deterministic fake frame/callback queue, without Android or ADB. */
public final class View {
    public final ViewTreeObserver observer = new ViewTreeObserver();
    public Runnable scheduled;
    public long delay;
    public int invalidations;
    public ViewTreeObserver getViewTreeObserver() { return observer; }
    public boolean postDelayed(Runnable callback, long millis) {
        scheduled = callback; delay = millis; return true;
    }
    public boolean removeCallbacks(Runnable callback) {
        if (scheduled == callback) { scheduled = null; return true; }
        return false;
    }
    public void invalidate() { invalidations++; }
}
