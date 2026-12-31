package dev.ugphoto.bridge;

import android.widget.Toast;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

/** Direct use of the 1.22.0 native settings controls, not a look-alike View layout. */
final class FolderSortNative {
    static final String SETTINGS = "so20";
    static final String DROPDOWN = "e37";
    private static final Map<String, Method> methods = new HashMap<>();
    private final FolderSortSettingsActivity activity;
    private final FolderSortPolicy policy;
    private Object revision;
    private boolean choosing;

    interface Callback { Object invoke(Object[] args) throws Exception; }
    FolderSortNative(FolderSortSettingsActivity activity) {
        this.activity = activity; policy = FolderSorting.policy(activity);
    }
    private static Object unit() throws Exception { return NativeSession.singleton("hl90"); }
    private static Object function(String type, Callback callback) throws Exception {
        Class<?> iface = Class.forName(type);
        return Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface}, (proxy, method, args) -> {
            if (method.getName().equals("invoke")) return callback.invoke(args == null ? new Object[0] : args);
            if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
            if (method.getName().equals("equals")) return proxy == args[0];
            return "UgPhotoNativeSortCallback";
        });
    }
    private static Class<?> boxed(Class<?> type) {
        if (type == int.class) return Integer.class;
        if (type == long.class) return Long.class;
        if (type == float.class) return Float.class;
        if (type == boolean.class) return Boolean.class;
        return type;
    }
    private static Method method(String owner, String name, Object[] args) throws Exception {
        StringBuilder key = new StringBuilder(owner).append('#').append(name);
        for (Object arg : args) key.append(':').append(arg == null ? "null" : arg.getClass().getName());
        Method cached = methods.get(key.toString());
        if (cached != null) return cached;
        for (Method candidate : Class.forName(owner).getMethods()) {
            if (!candidate.getName().equals(name) || candidate.getParameterTypes().length != args.length) continue;
            Class<?>[] types = candidate.getParameterTypes(); boolean matches = true;
            for (int i = 0; i < args.length; i++) {
                if (args[i] == null ? types[i].isPrimitive() : !boxed(types[i]).isInstance(args[i])) { matches = false; break; }
            }
            if (matches) { methods.put(key.toString(), candidate); return candidate; }
        }
        throw new NoSuchMethodException(owner + "." + name);
    }
    private static Object invoke(String owner, String name, Object... args) throws Exception {
        return method(owner, name, args).invoke(null, args);
    }
    private static Object call(Object target, String name, Object... args) throws Exception {
        return NativeSession.call(target, name, args);
    }
    private static Object field(String owner, String name) throws Exception {
        Field field = Class.forName(owner).getField(name); return field.get(null);
    }
    private Object theme(Object composer) throws Exception {
        return call(composer, "k", field("yd4", "a"));
    }
    private long themeColor(Object composer, String groupField) throws Exception {
        Object colors = theme(composer);
        Object group = RotationReflection.field(colors, groupField).get(colors);
        return RotationReflection.field(group, "a").getLong(group);
    }
    private int resource(String kind, String name) {
        int id = activity.getResources().getIdentifier(name, kind, "com.ugreen.pro");
        if (id == 0) throw new IllegalStateException("Missing native UI resource " + name);
        return id;
    }
    private Object dim(String name, Object composer, boolean text) throws Exception {
        int id = resource("dimen", name);
        return text ? invoke("ha90", "n", composer, id) : invoke("ha90", "m", id, 0, composer);
    }
    private Object fill() throws Exception {
        return invoke("dq30", "e", field("uar", "a"), 1.0f);
    }
    private Object background(Object modifier, Object composer) throws Exception {
        return invoke("moc0", "T", modifier, themeColor(composer, "M"), field("y8w", "o"));
    }
    /** Compose Column node setup, matching the 1.22.0 SettingsContentList. */
    private void column(Object modifier, Object composer) throws Exception {
        Object measure = invoke("du9", "a", field("fo80", "d"), field("s2l", "L"), composer, 0);
        Object locals = call(composer, "m");
        Object materialized = invoke("x3q", "O", composer, modifier);
        int composite = Long.hashCode(RotationReflection.field(composer, "T").getLong(composer));
        call(composer, "k0");
        if (RotationReflection.field(composer, "S").getBoolean(composer)) call(composer, "l", field("ogn", "T"));
        else call(composer, "t0");
        invoke("fqm", "Q", composer, field("s2l", "U"), measure);
        invoke("fqm", "Q", composer, field("s2l", "T"), locals);
        invoke("fqm", "Q", composer, field("s2l", "X"), composite);
        invoke("fqm", "O", composer, field("s2l", "Y"));
        invoke("fqm", "Q", composer, field("s2l", "R"), materialized);
    }
    private void title(Object composer) throws Exception {
        Method builder = null;
        for (Method method : Class.forName("psm").getMethods())
            if (method.getName().equals("E") && method.getParameterTypes().length == 38) builder = method;
        if (builder == null) throw new NoSuchMethodException("Native navigation bar configuration");
        Object[] args = new Object[38]; Class<?>[] types = builder.getParameterTypes();
        for (int i = 0; i < types.length; i++) {
            if (types[i] == int.class) args[i] = 0;
            else if (types[i] == long.class) args[i] = 0L;
            else if (types[i] == float.class) args[i] = 0f;
            else if (types[i] == boolean.class) args[i] = false;
        }
        // Exact 1.22.0 psm.E defaults with bg, height, back icon, center title, sp16, text color, Medium weight.
        args[9] = themeColor(composer, "M");
        args[10] = dim("dp48", composer, false);
        args[11] = resource("drawable", "album_nav_back");
        args[14] = choosing ? "默认排序" : "排序设置";
        args[15] = dim("sp16", composer, true);
        args[16] = themeColor(composer, "O");
        args[17] = field("ldi", "e");
        args[35] = composer;
        args[36] = 2132099069; // 0x7F153FFD: bit 1=0 (show back), bits 14,15,16,19,21,22,23=0 (supplied)
        args[37] = 16777215;   // 0x00FFFFFF: all i5 optional params defaulted
        Object config = builder.invoke(null, args);
        Object back = function("cvi", ignored -> { if (!back()) activity.finish(); return unit(); });
        invoke("psm", "k", config, back, composer, 0, 0);
    }
    private void refresh() throws Exception {
        if (revision != null) call(revision, "setValue", ((Number) call(revision, "getValue")).intValue() + 1);
    }
    private void saved(boolean success) throws Exception {
        if (!success) Toast.makeText(activity, "保存失败，请重试", Toast.LENGTH_LONG).show();
        refresh();
    }
    boolean back() {
        if (!choosing) return false;
        choosing = false;
        try { refresh(); } catch (Exception e) { throw new IllegalStateException("Native sort refresh failed", e); }
        return true;
    }
    private void toggle(String title, String subtitle, boolean checked, boolean global, Object composer) throws Exception {
        Object changed = function("fvi", args -> {
            saved(global ? policy.setGlobal((Boolean) args[0]) : policy.setInherit((Boolean) args[0])); return unit();
        });
        Object clicked = function("cvi", ignored -> {
            saved(global ? policy.setGlobal(!policy.global()) : policy.setInherit(!policy.inherit())); return unit();
        });
        invoke(SETTINGS, "k", title, checked, changed, field("uar", "a"),
                subtitle, dim("sp16", composer, true), null, clicked, null, null, composer, 0, 832);
    }
    private void settings(Object composer) throws Exception {
        invoke(SETTINGS, "g", "文件夹排序", composer, 0);
        toggle("全局一致", "所有文件夹使用同一套排序规则", policy.global(), true, composer);
        call(composer, "g0", policy.global() ? 1810401 : 1810402);
        if (!policy.global()) {
            invoke(SETTINGS, "h", composer, 0);
            invoke(SETTINGS, "g", "独立排序", composer, 0);
            Object click = function("cvi", ignored -> { choosing = true; refresh(); return unit(); });
            invoke(SETTINGS, "d", "默认排序", FolderSortPolicy.label(policy.defaultSort()), false, click, null, composer, 0, 16);
            toggle("继承父目录排序", "首次打开新目录时，沿用父目录的排序规则", policy.inherit(), false, composer);
            invoke(SETTINGS, "h", composer, 0);
            invoke(SETTINGS, "g", "继承仅在首次进入时生效，已有目录保留自己的排序。", composer, 0);
        }
        call(composer, "r", false);
    }
    private void choices(Object composer) throws Exception {
        invoke(SETTINGS, "g", "新目录默认使用以下规则", composer, 0);
        for (int i = 0; i < FolderSortPolicy.VALUES.length; i++) {
            final String value = FolderSortPolicy.VALUES[i];
            Object clicked = function("cvi", ignored -> {
                boolean success = policy.setDefault(value);
                if (success) choosing = false;
                saved(success); return unit();
            });
            Integer check = value.equals(policy.defaultSort()) ? resource("drawable", "gallery_right_20") : null;
            invoke(DROPDOWN, "r", FolderSortPolicy.LABELS[i], 0L, 0L, clicked, 0L,
                    null, check, null, null, 0, false, composer, 0, 1974);
        }
    }
    void render(Object padding, Object parent, int flags) {
        try {
            Object composer = call(parent, "i0", 1810399);
            if (revision == null) revision = invoke("androidx.compose.runtime.e", "f", 0);
            call(revision, "getValue");
            invoke("loc0", "e", 0, 0, composer, function("cvi", ignored -> { back(); return unit(); }), choosing);
            Object insets = invoke("bh5", "y0", composer);
            invoke("mqm", "K", resource("color", "compose_dialog"), 0, composer);
            Object modifier = invoke("b8a0", "H", fill(), padding);
            modifier = invoke("bh5", "P", modifier, insets);
            column(background(modifier, composer), composer);
            call(composer, "g0", choosing ? 1810405 : 1810406);
            title(composer);
            call(composer, "r", false);
            call(composer, "g0", choosing ? 1810403 : 1810404);
            Object scroll = invoke("s1u", "v0", composer);
            // In 1.22.0 the last flag selects vertical scrolling, keeping row widths bounded.
            Object scrolling = invoke("s1u", "y0", fill(), scroll, true, true);
            column(scrolling, composer);
            if (choosing) choices(composer); else settings(composer);
            call(composer, "r", true);
            call(composer, "r", false);
            call(composer, "r", true);
            Object scope = call(composer, "w");
            if (scope != null) RotationReflection.field(scope, "d").set(scope, function("qvi", args -> {
                render(padding, args[0], ((Number) args[1]).intValue() | 1); return unit();
            }));
        } catch (Exception e) {
            android.util.Log.e("UgPhotoSortStyle", "Native settings render failed", e);
            throw new IllegalStateException("Unable to render native folder sorting settings", e);
        }
    }
}
