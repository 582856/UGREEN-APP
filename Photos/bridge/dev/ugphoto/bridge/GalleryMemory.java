package dev.ugphoto.bridge;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.WeakHashMap;
import java.util.List;

/** Account/device-scoped memory for the original gallery's settled view configuration (1.22.0). */
public final class GalleryMemory {
    private static final String TAG = "UgPhotoViewMemory";
    private static Context appContext;
    private static final WeakHashMap<Object, Entry> entries = new WeakHashMap<>();

    private static final class Entry {
        final SharedPreferences prefs;
        final String key;
        String last;
        boolean restoring;
        Entry(Context context, String key) {
            this.prefs = context.getSharedPreferences("ugphoto-gallery-view", Context.MODE_PRIVATE);
            this.key = key;
        }
    }

    public static void attach(Object host) {
        try {
            Activity activity = (Activity) host;
            FolderTimeline.home(activity);
            appContext = activity.getApplicationContext();
            Object state = NativeSession.call(host, "ugphoto$original$E1");
            if (state == null || entries.containsKey(state)) return;
            String key = accountKey();
            if (key == null) { Log.w(TAG, "No account/device for view memory"); return; }
            FolderCover.attach(key);
            FolderSorting.attach(activity);
            FolderMemory.attach(activity, key);
            Entry entry = new Entry(activity.getApplicationContext(), key);
            entries.put(state, entry);
            boolean isAdmin = isAdmin();
            if (isAdmin || entry.prefs.contains(key + "_folder")) {
                boolean enabled = isAdmin || entry.prefs.getBoolean(key + "_folder", false);
                if (isAdmin && !entry.prefs.getBoolean(key + "_folder", false)) {
                    entry.prefs.edit().putBoolean(key + "_folder", true).commit();
                }
                Object flow = NativeSession.staticField("ug2", "c");
                NativeSession.call(flow, "j", enabled);
                Log.d(TAG, "seeded folder=" + enabled);
            }
            Log.i(TAG, "attached " + name(NativeSession.call(state, "j")) + "/" + name(NativeSession.call(state, "b")));
            String saved = entry.prefs.getString(key, null);
            if (saved == null) return;
            JSONObject value = new JSONObject(saved);
            String typeName = value.getString("type"), levelName = value.getString("level");
            if (value.optInt("version") != 1 || !valid(typeName, levelName)) return;
            Object type = enumValue("eu80", typeName);
            Object level = enumValue("hb90", levelName);
            entry.restoring = true;
            try {
                NativeSession.call(state, "u", type);
                NativeSession.call(state, "m", level);
                NativeSession.call(state, "t", level);
                NativeSession.call(NativeSession.call(host, "B1"), "X1", type);
                entry.last = saved;
                Log.d(TAG, "restored " + typeName + "/" + levelName);
            } finally { entry.restoring = false; }
        } catch (Exception e) {
            Log.w(TAG, "View restore skipped: " + e.getClass().getSimpleName());
        }
    }

    public static void changed(Object state) {
        Entry entry = entries.get(state);
        if (entry == null || entry.restoring) return;
        try {
            String phase = name(NativeSession.call(state, "g"));
            if (!phase.equals("Idle")) return;
            String type = name(NativeSession.call(state, "j"));
            String level = name(NativeSession.call(state, "b"));
            String target = name(NativeSession.call(state, "i"));
            if (!target.equals("None") && !target.equals(level)) return;
            if (!valid(type, level)) return;
            String value = new JSONObject().put("version", 1).put("type", type).put("level", level).toString();
            if (value.equals(entry.last)) return;
            if (entry.prefs.edit().putString(entry.key, value).commit()) {
                entry.last = value;
                Log.d(TAG, "saved " + type + "/" + level);
            }
        } catch (Exception e) { Log.w(TAG, "View save skipped: " + e.getClass().getSimpleName()); }
    }

    /** Preserve the last verified flag during null/default configuration emissions. */
    public static boolean folderFlag(boolean value) {
        try {
            if (isAdmin()) value = true;
            String key = accountKey();
            if (key == null) return value;
            if (appContext == null) appContext = (Context) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            if (appContext == null) return value;
            SharedPreferences prefs = appContext.getSharedPreferences("ugphoto-gallery-view", Context.MODE_PRIVATE);
            String setting = key + "_folder";
            Object loaded = NativeSession.staticField("ug2", "i");
            if (loaded == null && !value) return prefs.getBoolean(setting, value);
            if (!prefs.contains(setting) || prefs.getBoolean(setting, false) != value)
                prefs.edit().putBoolean(setting, value).commit();
            return value;
        } catch (Exception e) {
            Log.w(TAG, "Folder visibility cache skipped: " + e.getClass().getSimpleName());
            return value;
        }
    }

    static boolean isAdmin() {
        try { return Boolean.TRUE.equals(NativeSession.callStatic("n5u", "r")); }
        catch (Exception e) { return false; }
    }

    public static void selectorBuilt(List<?> items) {
        Log.d(TAG, "selector items=" + items.size());
    }

    private static boolean valid(String type, String level) {
        if (type.equals("Folder")) return level.matches("(?:Day(?:One|Two|Three|Four)|Month(?:One|Two)|Year(?:One|Two))");
        if (type.equals("Day")) return level.matches("Day(?:One|Two|Three|Four)");
        if (type.equals("Month")) return level.matches("Month(?:One|Two)");
        return type.equals("Year") && level.matches("Year(?:One|Two)");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object enumValue(String type, String name) throws Exception {
        return Enum.valueOf((Class) Class.forName(type), name);
    }

    private static String name(Object value) { return ((Enum<?>) value).name(); }

    static String accountKey() throws Exception {
        Object session = NativeSession.singleton("n5u");
        Object device = NativeSession.staticField("n5u", "k");
        Object login = RotationReflection.call(session, "p");
        if (device == null || login == null) return null;
        String sn = String.valueOf(RotationReflection.call(device, "v"));
        if (sn.isEmpty() || sn.equals("null")) sn = String.valueOf(RotationReflection.call(device, "E"));
        String identity = sn + "\n" + RotationReflection.call(login, "E");
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
        StringBuilder key = new StringBuilder("v1_");
        String hex = "0123456789abcdef";
        for (byte b : hash) { int value = b & 255; key.append(hex.charAt(value >>> 4)).append(hex.charAt(value & 15)); }
        return key.toString();
    }
}
