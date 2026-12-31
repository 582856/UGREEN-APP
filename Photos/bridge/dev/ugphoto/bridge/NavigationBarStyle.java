package dev.ugphoto.bridge;

import android.app.Activity;
import android.graphics.Color;
import android.view.View;
import android.view.WindowInsets;
import java.lang.reflect.Method;

/** Keep the native gesture inset and icon handling, using the browsing surface color. */
public final class NavigationBarStyle {
    private static volatile Method fillWidth;
    private static volatile Method navBarsPadding;

    private static boolean applies(Activity activity) {
        String name = activity.getClass().getName();
        return name.equals("com.ugreen.modulescore.album.ui.home.AlbumHomeActivity")
                || name.equals("com.ugreen.modulescore.album.ui.folder.AlbumFolderDetailActivity")
                || name.equals("dev.ugphoto.bridge.FolderSortSettingsActivity");
    }

    public static void edgeToEdge(Activity activity) {
        if (!applies(activity)) return;
        View decor = activity.getWindow().getDecorView();
        View content = decor.findViewById(android.R.id.content);
        if (content == null) return;
        activity.getWindow().setDecorFitsSystemWindows(false);
        activity.getWindow().setNavigationBarColor(Color.TRANSPARENT);
        content.setOnApplyWindowInsetsListener((view, insets) -> {
            update(decor, view, insets);
            return insets;
        });
        WindowInsets insets = decor.getRootWindowInsets();
        if (insets != null) update(decor, content, insets);
        content.requestApplyInsets();
    }

    private static void update(View decor, View content, WindowInsets insets) {
        content.setPadding(content.getPaddingLeft(), content.getPaddingTop(), content.getPaddingRight(), 0);
        View protection = decor.findViewWithTag("navigation_protection");
        if (protection != null) {
            protection.setAlpha(insets.getInsets(WindowInsets.Type.tappableElement()).bottom == 0 ? 0f : 1f);
        }
    }

    private static Object floating(Object modifier, boolean home, Object composer) throws Exception {
        Class<?> type = Class.forName("yar");
        Object outer = Class.forName("uar").getField("a").get(null);
        // A Compose restart can pass the already decorated action modifier back to c01.
        if (!home && modifier != outer) return modifier;
        if (!home || android.os.Build.VERSION.SDK_INT >= 35) {
            Method p = navBarsPadding;
            if (p == null) navBarsPadding = p = Class.forName("zbj").getMethod("Y", type);
            outer = p.invoke(null, outer);
        }
        float side = home ? 26f : 14f;
        outer = Class.forName("b8a0").getMethod("L", type, float.class, float.class, float.class, float.class)
                .invoke(null, outer, side, 5f, side, 7f);
        Object shape = Class.forName("dm00").getMethod("a", float.class).invoke(null, 32f);
        Activity host = (Activity) ToolbarCustomization.localField(composer, "e1o", "a");
        if (host != null && (home || ToolbarLayout.PREVIEW.equals(ToolbarCustomization.scope(host)))) {
            outer = HomeGlass.wrap(outer, host);
            outer = Class.forName("zn80").getMethod("v", type, Class.forName("eq20")).invoke(null, outer, shape);
        } else {
            outer = Class.forName("usm").getMethod("Q", type, float.class, Class.forName("eq20"),
                    long.class, long.class, int.class).invoke(null, outer, 7f, shape, 0L, 0L, 28);
        }
        return type.getMethod("s", type).invoke(outer, modifier);
    }

    private static long tint(long color, float alpha) {
        // Limit the alpha rather than multiplying it again on Compose restarts.
        if ((color & 63L) == 0) {
            long a = Math.min(color >>> 56, Math.round(alpha * 255));
            return (color & 0x00ffffffffffffffL) | (a << 56);
        }
        long a = Math.min((color >>> 6) & 1023L, Math.round(alpha * 1023));
        return (color & ~0xffc0L) | (a << 6);
    }

    public static long homeTint(long color) { return tint(color, .52f); }

    public static float actionPadding(float original, Object composer, int id) {
        try {
            Activity host = (Activity) ToolbarCustomization.localField(composer, "e1o", "a");
            if (host != null && ToolbarLayout.PREVIEW.equals(ToolbarCustomization.scope(host)))
                return id == 0x7f0700df ? 0f : 3f;
        } catch (Exception e) { android.util.Log.w("UgPhotoBar", "Preview padding unavailable"); }
        return original;
    }

    public static long actionTint(long color, Object composer) {
        try {
            Activity host = (Activity) ToolbarCustomization.localField(composer, "e1o", "a");
            if (host != null && ToolbarLayout.PREVIEW.equals(ToolbarCustomization.scope(host)))
                return tint(color, .62f);
        } catch (Exception e) { android.util.Log.w("UgPhotoBar", "Preview tint unavailable"); }
        return color;
    }

    public static Object actionBar(Object modifier, Object composer) {
        try { return floating(modifier, false, composer); }
        catch (Exception e) {
            android.util.Log.w("UgPhotoBar", "Action surface: " + e.getClass().getSimpleName());
            return modifier;
        }
    }

    public static Object homeBar(Object modifier, float fraction, Object composer) {
        try {
            Method w = fillWidth;
            if (w == null) {
                Class<?> yar = Class.forName("yar");
                w = Class.forName("dq30").getMethod("g", yar, float.class);
                fillWidth = w;
            }
            Object width = w.invoke(null, modifier, fraction);
            try { return floating(width, true, composer); }
            catch (Exception e) { android.util.Log.w("UgPhotoBar", "Home surface: " + e.getClass().getSimpleName()); }
            if (android.os.Build.VERSION.SDK_INT >= 35) {
                Method p = navBarsPadding;
                if (p == null) {
                    Class<?> yar = Class.forName("yar");
                    p = Class.forName("zbj").getMethod("Y", yar);
                    navBarsPadding = p;
                }
                return p.invoke(null, width);
            }
            return width;
        } catch (Exception e) {
            return modifier;
        }
    }

    public static int colorResource(Activity activity, int original) {
        if (!applies(activity)) return original;
        int background = activity.getResources().getIdentifier("compose_dialog", "color", "com.ugreen.pro");
        return background != 0 ? background : original;
    }
}
