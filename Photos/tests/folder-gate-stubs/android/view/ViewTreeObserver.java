package android.view;

import java.util.ArrayList;
import java.util.List;

/** Host-only fixture; never packaged in the Android application. */
public final class ViewTreeObserver {
    public interface OnPreDrawListener { boolean onPreDraw(); }
    public final List<OnPreDrawListener> listeners = new ArrayList<>();
    public boolean alive = true;
    public boolean isAlive() { return alive; }
    public void addOnPreDrawListener(OnPreDrawListener listener) { listeners.add(listener); }
    public void removeOnPreDrawListener(OnPreDrawListener listener) { listeners.remove(listener); }
    public boolean draw() {
        boolean allowed = true;
        for (OnPreDrawListener listener : new ArrayList<>(listeners)) allowed &= listener.onPreDraw();
        return allowed;
    }
}
