package dev.ugphoto.bridge;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Path;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.view.WindowInsets;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.WeakHashMap;

/** The host measures just the action row, then slides a much taller sheet behind it.
 * Move the actual hit targets and round only the visible portion, including while dragging. */
public final class SelectionSheet {
    private static final String TAG = "UgPhotoBar";
    private static final WeakHashMap<Object, Float> bottomSpace = new WeakHashMap<>();

    private final Activity host;
    private final Object state;
    private final int parentHeight, overlap;
    private final float density;
    private final HomeGlass glass;
    private final Method offset, drawContent;
    private final Constructor<?> intOffset;

    private SelectionSheet(Activity host, Object state, int parentHeight, int overlap) throws Exception {
        this.host = host;
        this.state = state;
        this.parentHeight = parentHeight;
        this.overlap = overlap;
        density = host.getResources().getDisplayMetrics().density;
        glass = new HomeGlass(host);
        offset = Class.forName("jr3").getMethod("c");
        intOffset = Class.forName("u0m").getConstructor(long.class);
        drawContent = Class.forName("qgn").getMethod("a");
    }

    private int bottomInset() {
        View decor = host.getWindow().getDecorView();
        WindowInsets insets = decor.getRootWindowInsets();
        if (insets == null) return 0;
        int bottom = Build.VERSION.SDK_INT >= 30
                ? insets.getInsets(WindowInsets.Type.navigationBars() | WindowInsets.Type.displayCutout()).bottom
                : insets.getSystemWindowInsetBottom();
        View content = decor.findViewById(android.R.id.content);
        return Math.max(0, bottom - (content == null ? 0 : content.getPaddingBottom()));
    }

    private int visible() throws Exception {
        // Reading Compose's snapshot in both placement and draw keeps them in step on every drag.
        return SelectionGeometry.visible(parentHeight, (Float) offset.invoke(state));
    }

    private void draw(Object scope) throws Exception {
        Canvas canvas = null;
        int save = -1;
        try {
            long size = (Long) RotationReflection.call(scope, "h");
            float width = Float.intBitsToFloat((int) (size >>> 32));
            float height = Math.min(visible(), Float.intBitsToFloat((int) size));
            if (width <= 0 || height <= 0) return;
            Object wrapper = RotationReflection.call(RotationReflection.call(scope, "J0"), "w");
            canvas = (Canvas) RotationReflection.field(wrapper, "a").get(wrapper);
            Path outline = glass.paint(canvas, width, height, 32f);
            save = canvas.save();
            canvas.clipPath(outline);
        } catch (Exception e) {
            Log.w(TAG, "Selection outline unavailable");
        }
        try {
            drawContent.invoke(scope);
        } finally {
            if (save >= 0) canvas.restoreToCount(save);
        }
    }

    private Object modifier(Object original) throws Exception {
        Class<?> type = Class.forName("yar"), fn = Class.forName("fvi");
        Object unit = NativeSession.staticField("hl90", "a");
        Object placement = Proxy.newProxyInstance(fn.getClassLoader(), new Class<?>[]{fn}, (proxy, method, args) -> {
            if (method.getName().equals("invoke")) {
                int inset = bottomInset();
                int lift = SelectionGeometry.lift(visible(), overlap, inset, density);
                return intOffset.newInstance((-lift) & 0xffffffffL);
            }
            if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
            if (method.getName().equals("equals")) return proxy == args[0];
            return "SelectionOffset";
        });
        Object drawing = Proxy.newProxyInstance(fn.getClassLoader(), new Class<?>[]{fn}, (proxy, method, args) -> {
            if (method.getName().equals("invoke")) {
                draw(args[0]);
                return unit;
            }
            if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
            if (method.getName().equals("equals")) return proxy == args[0];
            return "SelectionOutline";
        });
        Object moved = Class.forName("pq30").getMethod("E", type, fn).invoke(null, original, placement);
        Object inset = Class.forName("b8a0").getMethod("L", type, float.class, float.class, float.class, float.class)
                .invoke(null, moved, 14f, 0f, 14f, 0f);
        return Class.forName("tq4").getMethod("t", type, fn).invoke(null, inset, drawing);
    }

    public static Object frame(Object original, Object state, int parentHeight, int overlap, Object composer) {
        try {
            Activity host = (Activity) ToolbarCustomization.localField(composer, "e1o", "a");
            if (!NavigationBarStyle.album(host) || ToolbarLayout.PREVIEW.equals(ToolbarCustomization.scope(host)))
                return original;
            SelectionSheet sheet = new SelectionSheet(host, state, parentHeight, overlap);
            Object result = sheet.modifier(original);
            bottomSpace.put(state, SelectionGeometry.GAP_DP + sheet.bottomInset() / sheet.density);
            return result;
        } catch (Exception e) {
            Log.w(TAG, "Selection frame: " + e.getClass().getSimpleName());
            return original;
        }
    }

    public static float contentPadding(float original, Object state) {
        Float reserve = bottomSpace.get(state);
        return reserve == null ? original : Math.max(original, reserve);
    }
}
