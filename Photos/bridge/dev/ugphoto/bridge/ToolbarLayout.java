package dev.ugphoto.bridge;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Preferences describe presentation only; native 1.22.0 permission checks and actions (tt6/nu6) remain authoritative. */
final class ToolbarLayout {
    static final String SELECTION = "selection", PREVIEW = "preview";
    private static final String PHOTO_PREVIEW = "preview_photo", VIDEO_PREVIEW = "preview_video";
    static final class Item {
        final String key, title;
        final int icon, order;
        Item(String key, String title, int icon, int order) {
            this.key = key; this.title = title; this.icon = icon; this.order = order;
        }
    }
    final List<Item> visible = new ArrayList<>(), hidden = new ArrayList<>();

    static String key(int id) {
        if (id == 1001 || id == 1002) return "favorite";
        if (id == 1017 || id == 1018) return "protect";
        return "action_" + id;
    }

    static List<Item> catalog(Context context, String scope) throws Exception {
        Map<String, Item> items = new LinkedHashMap<>();
        Class<?> base = Class.forName("nu6");
        Field idField = base.getDeclaredField("a");
        Field titleField = base.getDeclaredField("b");
        Field iconField = base.getDeclaredField("c");
        idField.setAccessible(true);
        titleField.setAccessible(true);
        iconField.setAccessible(true);
        // Delete and rename are separate native singleton classes in 1.22.0.
        for (String owner : new String[]{"tt6", "iu6", "yt6"}) {
        for (Field f : Class.forName(owner).getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) || !base.isAssignableFrom(f.getType())) continue;
            f.setAccessible(true);
            Object action = f.get(null);
            if (action == null) continue;
            int id = idField.getInt(action);
            if (scope.equals(SELECTION) && id == 1000) continue;
            String key = key(id);
            if (items.containsKey(key)) continue;
            int titleRes = titleField.getInt(action);
            int iconRes = iconField.getInt(action);
            String title = titleRes != 0 ? context.getString(titleRes) : key;
            if (key.equals("favorite")) title = "收藏 / 取消收藏";
            if (key.equals("protect")) title = "敏感保护 / 解除保护";
            if (scope.equals(PREVIEW) && (id == 1012 || id == 1019)) title += " [仅照片]";
            items.put(key, new Item(key, title, iconRes, id));
        }
        }
        List<Item> result = new ArrayList<>(items.values());
        Collections.sort(result, Comparator.comparingInt(item -> item.order));
        return result;
    }

    static SharedPreferences prefs(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("ugphoto-toolbar-layout", Context.MODE_PRIVATE);
        if (prefs.contains(PHOTO_PREVIEW) || prefs.contains(VIDEO_PREVIEW)) {
            SharedPreferences.Editor edit = prefs.edit();
            if (!prefs.contains(PREVIEW)) {
                String source = prefs.contains(PHOTO_PREVIEW) ? PHOTO_PREVIEW : VIDEO_PREVIEW;
                edit.putString(PREVIEW, prefs.getString(source, null));
            }
            // The earlier split migration used the following rule:
            // Copy both before removing the shared key so a later reset stays reset.
            // Retire the split keys atomically for the same reset guarantee after merging.
            if (!edit.remove(PHOTO_PREVIEW).remove(VIDEO_PREVIEW).commit())
                throw new IllegalStateException("Toolbar migration failed");
        }
        return prefs;
    }

    static ToolbarLayout load(Context context, String scope) throws Exception {
        Map<String, Item> remaining = new LinkedHashMap<>();
        for (Item item : catalog(context, scope)) remaining.put(item.key, item);
        ToolbarLayout layout = new ToolbarLayout();
        String text = prefs(context).getString(scope, null);
        if (text != null) {
            try {
                JSONObject saved = new JSONObject(text);
                if (saved.getInt("version") != 1) throw new IllegalArgumentException("Unknown toolbar version");
                append(saved.getJSONArray("visible"), remaining, layout.visible);
                append(saved.getJSONArray("hidden"), remaining, layout.hidden);
            } catch (Exception invalid) {
                layout.visible.clear(); layout.hidden.clear(); remaining.clear();
                for (Item item : catalog(context, scope)) remaining.put(item.key, item);
            }
        }
        layout.visible.addAll(remaining.values());
        return layout;
    }

    private static void append(JSONArray keys, Map<String, Item> remaining, List<Item> target) throws Exception {
        for (int i = 0; i < keys.length(); i++) {
            Item item = remaining.remove(keys.getString(i));
            if (item != null) target.add(item);
        }
    }

    boolean save(Context context, String scope) throws Exception {
        JSONArray shown = new JSONArray(), removed = new JSONArray();
        for (Item item : visible) shown.put(item.key);
        for (Item item : hidden) removed.put(item.key);
        return prefs(context).edit().putString(scope, new JSONObject().put("version", 1)
                .put("visible", shown).put("hidden", removed).toString()).commit();
    }
}
