package dev.ugphoto.bridge;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Hooks at the native 1.22.0 settings section (do20/so20) and final native bottom-action list (c01). */
public final class ToolbarCustomization {
    private static final String TAG = "UgPhotoToolbar";
    private static final String SETTINGS = "so20";
    private static String lastDiagnostic;

    static Object localField(Object composer, String owner, String fieldName) throws Exception {
        Field f = Class.forName(owner).getField(fieldName);
        Object local = f.get(null);
        return NativeSession.call(composer, "k", local);
    }

    static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static int actionId(Object item) throws Exception {
        Object action = RotationReflection.field(item, "a").get(item);
        return RotationReflection.field(action, "a").getInt(action);
    }

    static String scope(Activity activity) throws Exception {
        // The former separate layouts needed the current item:
        // Read the current pager item each time, including swipes between photos and videos.
        // Both media types now share the preview layout, including during pager transitions.
        return activity.getClass().getName().contains(".album.ui.preview.")
                ? ToolbarLayout.PREVIEW : ToolbarLayout.SELECTION;
    }

    static List<?> ordered(Context context, String scope, List<?> nativeItems) throws Exception {
        if (!ToolbarLayout.prefs(context).contains(scope)) return nativeItems;
        ToolbarLayout layout = ToolbarLayout.load(context, scope);
        Map<String, List<Object>> available = new HashMap<>();
        for (Object item : nativeItems) {
            String key = ToolbarLayout.key(actionId(item));
            available.computeIfAbsent(key, unused -> new ArrayList<>()).add(item);
        }
        List<Object> ordered = new ArrayList<>();
        for (ToolbarLayout.Item item : layout.visible) {
            List<Object> matches = available.remove(item.key);
            if (matches != null) ordered.addAll(matches);
        }
        for (ToolbarLayout.Item item : layout.hidden) available.remove(item.key);
        for (Object item : nativeItems) {
            String key = ToolbarLayout.key(actionId(item));
            if (available.containsKey(key)) ordered.add(item);
        }
        return ordered;
    }

    /** A null result means the user hid every currently available action. */
    public static List<?> filter(List<?> nativeItems, Object composer) {
        try {
            Activity activity = (Activity) localField(composer, "e1o", "a");
            if (activity == null) return nativeItems;
            String scope = scope(activity);
            List<?> result = ordered(activity, scope, nativeItems);
            if (Log.isLoggable(TAG, Log.DEBUG)) {
                List<String> keys = new ArrayList<>();
                for (Object item : result) keys.add(ToolbarLayout.key(actionId(item)));
                String diagnostic = scope + " visible=" + keys;
                if (!diagnostic.equals(lastDiagnostic)) { Log.d(TAG, diagnostic); lastDiagnostic = diagnostic; }
            }
            return !nativeItems.isEmpty() && result.isEmpty() ? null : result;
        } catch (Exception e) {
            Log.w(TAG, "Toolbar layout skipped: " + e.getClass().getSimpleName());
            return nativeItems;
        }
    }

    public static void settingsHeader(String title, Object composer, int flags) {
        Class<?> settings;
        try {
            settings = Class.forName(SETTINGS);
            Context context = (Context) localField(composer, "androidx.compose.ui.platform.AndroidCompositionLocals_androidKt", "b");
            Class<?> function = Class.forName("cvi");
            Object unit = NativeSession.staticField("hl90", "a");
            Object click = Proxy.newProxyInstance(function.getClassLoader(), new Class<?>[]{function}, (proxy, method, args) -> {
                if (method.getName().equals("invoke")) {
                    context.startActivity(new Intent(context, ToolbarEditorActivity.class));
                    return unit;
                }
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                if (method.getName().equals("equals")) return proxy == args[0];
                return "UgPhotoToolbarEntry";
            });
            invoke(settings, "g", "自定义", composer, 0);
            invoke(settings, "d", "底栏顺序编辑", "", false, click, null, composer, 0, 16);
            Object sorting = Proxy.newProxyInstance(function.getClassLoader(), new Class<?>[]{function}, (proxy, method, args) -> {
                if (method.getName().equals("invoke")) {
                    Class<?> page;
                    try {
                        page = Class.forName("dev.ugphoto.miuix.MiuixSortActivity");
                    } catch (ClassNotFoundException | LinkageError unavailable) {
                        page = FolderSortSettingsActivity.class;
                    }
                    context.startActivity(new Intent(context, page));
                    return unit;
                }
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                if (method.getName().equals("equals")) return proxy == args[0];
                return "UgPhotoFolderSortEntry";
            });
            invoke(settings, "d", "排序设置", "", false, sorting, null, composer, 0, 16);
            invoke(settings, "h", composer, 0);
            Log.d(TAG, "native custom settings section rendered");
        } catch (Exception e) { Log.w(TAG, "Custom settings skipped: " + e.getClass().getSimpleName()); }
        try { invoke(Class.forName(SETTINGS), "g", title, composer, flags); }
        catch (Exception e) { throw new IllegalStateException("Unable to render original settings header", e); }
    }

    private static Object invoke(Class<?> owner, String name, Object... args) throws Exception {
        for (Method method : owner.getMethods())
            if (method.getName().equals(name) && method.getParameterTypes().length == args.length)
                return method.invoke(null, args);
        throw new NoSuchMethodException(owner.getName() + "." + name);
    }

    static TextView text(Context context, String value, float sp, int color) {
        TextView view = new TextView(context); view.setText(value); view.setTextSize(sp); view.setTextColor(color);
        return view;
    }
}
