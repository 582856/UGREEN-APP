package dev.ugphoto.bridge;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;

/** A presentation-only day/month/year timeline over the 1.22.0 native folder's loaded resources. */
public final class FolderTimeline {
    private static final String TAG = "UgPhotoFolderTimeline";
    private static final String REFRESH = "zbj";
    private static final String LOADING = "ghc0";
    private static final String SCALER = "ulc0";
    private static final String LEVEL = "hb90";
    private static final WeakHashMap<Activity, Entry> entries = new WeakHashMap<>();
    private static WeakReference<Object> homeVM = new WeakReference<>(null);
    private static Method renderMethod;
    private static Constructor<?> jx80Ctor;
    private static Object keyLambda;

    private static final class Entry {
        final WeakReference<Activity> activity;
        final Object vm, enabled;
        final SharedPreferences preferences;
        final String preferenceKey;
        int savedLevel;
        FolderViewTransition transition;
        final IdentityHashMap<Object, Object[]> metadata = new IdentityHashMap<>();
        final Set<Object> headers = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
        List<?> source = Collections.emptyList(), presented = Collections.emptyList(), photos = Collections.emptyList();
        Object grid, folderGrid, funcs, originalHeader, header, key, anchor, firstHeader, label;
        Object scaler, layer1Grid, layer2Grid, layer1State, layer2State, yes, no, scrollEnabled, dense, thumbs, pairLambda;
        Object content, dualContent, mapper, firstOther;
        boolean loadingShown;
        Object[] original;
        final Map<Integer, Group> groups = new HashMap<>();
        final IdentityHashMap<Object, ThumbnailRetry> thumbnails = new IdentityHashMap<>();
        int offset, dateSort = -1, renderedLevel = -1, desired;
        boolean captured, fired, timelineRendered;
        float initialSpan;
        Entry(Activity activity, Object vm, String account, String path) throws Exception {
            this.activity = new WeakReference<>(activity); this.vm = vm;
            preferences = activity.getApplicationContext().getSharedPreferences("ugphoto-folder-view", Context.MODE_PRIVATE);
            preferenceKey = account == null || path == null ? null : FolderSortPolicy.key(account, path);
            int saved = 0;
            try { if (preferenceKey != null) saved = preferences.getInt(preferenceKey, 0); }
            catch (ClassCastException e) { warn(e); }
            savedLevel = saved >= 0 && saved <= 3 ? saved : 0;
            enabled = state(savedLevel);
            if (preferenceKey != null) Log.i(TAG, "restored mode=" + modeName(savedLevel));
        }
        int level() throws Exception {
            int selected = ((Number) call(enabled, "getValue")).intValue();
            if (selected == 0) return 0;
            return scaler == null ? selected : nativeLevel(call(scaler, "b"));
        }
        boolean timeline() throws Exception { return level() > 0; }
    }

    private static final class Group {
        final List<?> items;
        final Object first;
        final Set<Object> headers;
        final IdentityHashMap<Object, Object[]> metadata = new IdentityHashMap<>();
        Group(Entry entry) throws Exception {
            @SuppressWarnings("unchecked")
            List<Object> list = (List<Object>) Class.forName("androidx.compose.runtime.snapshots.SnapshotStateList")
                    .getConstructor().newInstance();
            list.addAll(entry.presented);
            items = list; first = entry.firstHeader;
            headers = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
            headers.addAll(entry.headers);
            for (Object photo : entry.photos) metadata.put(photo, new Object[]{call(photo, "d"),
                    call(photo, "e"), call(photo, "h"), call(photo, "q")});
        }
    }

    public static void home(Activity activity) {
        try { homeVM = new WeakReference<>(call(activity, "B1")); }
        catch (Exception e) { warn(e); }
    }

    static void bind(Activity activity, Object vm, String account, String path) throws Exception {
        if (entries.containsKey(activity)) return;
        Entry entry = new Entry(activity, vm, account, path);
        entries.put(activity, entry);
        Window.Callback original = activity.getWindow().getCallback();
        Window.Callback wrapper = (Window.Callback) Proxy.newProxyInstance(Window.Callback.class.getClassLoader(),
                new Class<?>[]{Window.Callback.class}, (proxy, method, args) -> {
                    if (method.getName().equals("onWindowFocusChanged") && Boolean.FALSE.equals(args[0]) && entry.transition != null)
                        entry.transition.finish();
                    if (method.getName().equals("dispatchTouchEvent") && touch(entry, original, (MotionEvent) args[0])) return true;
                    try { return method.invoke(original, args); }
                    catch (InvocationTargetException e) { throw e.getCause(); }
                });
        activity.getWindow().setCallback(wrapper);
    }

    static boolean selecting(Activity activity) throws Exception {
        Entry entry = entries.get(activity);
        return entry != null && (entry.transition != null || (Boolean) call(call(entry.vm, "Z0"), "k"));
    }

    private static boolean touch(Entry entry, Window.Callback original, MotionEvent event) {
        try {
            if (entry.transition != null) return true;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) { entry.captured = false; entry.fired = false; }
            if (action == MotionEvent.ACTION_POINTER_DOWN && event.getPointerCount() == 2) {
                Activity activity = entry.activity.get();
                if (activity == null || entry.grid == null || entry.presented.isEmpty()
                        || (Boolean) call(call(entry.vm, "Z0"), "k")) return false;
                float top = RotationReflection.field(activity, "w").getFloat(activity);
                if (event.getY(0) < top || event.getY(1) < top) return false;
                entry.initialSpan = span(event); entry.desired = entry.level();
                if (entry.level() == 0) capture(entry, original, event);
            }
            if (action == MotionEvent.ACTION_MOVE && event.getPointerCount() == 2 && entry.initialSpan > 0) {
                float delta = span(event) - entry.initialSpan;
                // The native scaler owns all timeline zooms; only the folder boundary is intercepted.
                if (!entry.captured && entry.level() == 1 && delta > 4
                        && !"Scaling".equals(String.valueOf(call(entry.scaler, "g")))) capture(entry, original, event);
                if (entry.captured && Math.abs(delta) > Math.max(80, entry.initialSpan * .20f)) {
                    entry.desired = nextLevel(entry.level(), delta); entry.fired = true;
                }
            }
            boolean consumed = entry.captured;
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                entry.captured = false; entry.initialSpan = 0;
                if (consumed && action == MotionEvent.ACTION_UP && entry.fired && entry.desired != entry.level()) {
                    Object scrollPos = RotationReflection.field(entry.grid, "d").get(entry.grid);
                    int index = ((Number) call(scrollPos, "a")).intValue();
                    entry.anchor = index < entry.presented.size() ? entry.presented.get(index) : null;
                    while (entry.headers.contains(entry.anchor) && ++index < entry.presented.size()) entry.anchor = entry.presented.get(index);
                    entry.offset = 0;
                    changeBoundary(entry, entry.desired);
                }
            }
            return consumed;
        } catch (Exception e) { warn(e); return entry.captured; }
    }

    private static List<?> visibleItems(Object grid) throws Exception {
        Object info = call(grid, "i");
        return (List<?>) RotationReflection.field(info, "n").get(info);
    }

    private static void changeBoundary(Entry entry, int desired) throws Exception {
        Activity activity = entry.activity.get();
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        FolderViewTransition.Frame before = null;
        try { before = transitionFrame(entry, root); }
        catch (Exception e) { warn(e); }
        if (before != null) {
            entry.transition = new FolderViewTransition(activity, before, () -> {
                if (entry.timelineRendered != (desired > 0) || entry.grid == null) return null;
                if (visibleItems(entry.grid).isEmpty()) return null;
                return transitionFrame(entry, root);
            }, () -> {
                try { selectBoundary(entry, desired); }
                catch (Exception e) { warn(e); }
            }, () -> {
                entry.transition = null;
                remember(entry);
                Log.i(TAG, "boundary animation finished");
            });
        } else selectBoundary(entry, desired);
    }

    private static void selectBoundary(Entry entry, int desired) throws Exception {
        if (desired > 0 && entry.scaler != null) {
            call(entry.scaler, "m", level("DayTwo")); call(entry.scaler, "t", level("DayTwo"));
        }
        call(entry.enabled, "setValue", desired == 0 ? 0 : 1);
        if (entry.transition == null) remember(entry);
        Log.i(TAG, "mode=" + modeName(desired));
    }

    private static FolderViewTransition.Frame transitionFrame(Entry entry, ViewGroup root) throws Exception {
        Activity activity = entry.activity.get();
        View compose = (View) RotationReflection.field(activity, "d").get(activity);
        if (compose == null || root.getWidth() <= 0 || root.getHeight() <= 0) return null;
        int[] location = new int[2], origin = new int[2];
        compose.getLocationOnScreen(location); root.getLocationOnScreen(origin);
        float left = location[0] - origin[0] + RotationReflection.field(activity, "x").getInt(activity);
        float top = location[1] - origin[1] + RotationReflection.field(activity, "w").getFloat(activity);
        RectF viewport = new RectF(0, top, root.getWidth(), Math.min(root.getHeight(), location[1] - origin[1] + compose.getHeight()));
        IdentityHashMap<Object, RectF> tiles = new IdentityHashMap<>();
        for (Object item : visibleItems(entry.grid)) {
            int index = RotationReflection.field(item, "a").getInt(item);
            if (index < 0 || index >= entry.presented.size()) continue;
            Object photo = entry.presented.get(index);
            if (((Number) call(photo, "n0")).longValue() == 0 || (Boolean) call(photo, "Q")) continue;
            long offset = RotationReflection.field(item, "x").getLong(item);
            long size = RotationReflection.field(item, "w").getLong(item);
            RectF rect = new RectF(left + (int) (offset >> 32), top + (int) offset,
                    left + (int) (offset >> 32) + (int) (size >> 32), top + (int) offset + (int) size);
            if (viewport.contains(rect) && rect.width() > 0 && rect.height() > 0) tiles.put(photo, rect);
        }
        return new FolderViewTransition.Frame(null, viewport, tiles);
    }

    private static void remember(Entry entry) {
        try {
            if (entry.preferenceKey == null || entry.transition != null) return;
            int current = entry.level();
            if (current > 0 && entry.scaler != null && !"Idle".equals(String.valueOf(call(entry.scaler, "g")))) return;
            if (current == entry.savedLevel) return;
            entry.preferences.edit().putInt(entry.preferenceKey, current).apply();
            entry.savedLevel = current;
            Log.i(TAG, "saved mode=" + modeName(current));
        } catch (Exception e) { warn(e); }
    }

    private static void capture(Entry entry, Window.Callback original, MotionEvent event) {
        entry.captured = true;
        MotionEvent cancel = MotionEvent.obtain(event); cancel.setAction(MotionEvent.ACTION_CANCEL);
        try { original.dispatchTouchEvent(cancel); } finally { cancel.recycle(); }
    }
    private static float span(MotionEvent event) {
        return (float) Math.hypot(event.getX(1) - event.getX(0), event.getY(1) - event.getY(0));
    }
    static int nextLevel(int level, float delta) { return Math.max(0, Math.min(3, level + (delta < 0 ? 1 : -1))); }
    private static String modeName(int level) { return new String[]{"folder", "day", "month", "year"}[level]; }
    private static Object level(String name) throws Exception { return Class.forName(LEVEL).getField(name).get(null); }
    private static int nativeLevel(Object level) {
        return "DayFour".equals(String.valueOf(level)) ? 3 : "DayThree".equals(String.valueOf(level)) ? 2 : 1;
    }
    private static Object state(Object value) throws Exception {
        return invoke("androidx.compose.runtime.e", "f", value);
    }
    private static int defaultBitHigh(int parameter) {
        if (parameter <= 35) return parameter - 31;
        if (parameter <= 40) return parameter - 28;
        return parameter - 27;
    }

    static void argument(Object[] args, int parameter, Object value) {
        args[parameter] = value;
        // 1.22.0 zbj.c(65): changed masks at [57..62], default masks at [63] (0..30) and [64] (R8-shifted 31..55).
        if (parameter < 31) args[63] = ((Integer) args[63]) & ~(1 << parameter);
        else args[64] = ((Integer) args[64]) & ~(1 << defaultBitHigh(parameter));
        // R8 removed parameters but retained their original positions in both Compose mask families.
        int slot = parameter < 31 ? parameter : 31 + defaultBitHigh(parameter);
        int flag = 57 + slot / 10, shift = 1 + (slot % 10) * 3;
        args[flag] = ((Integer) args[flag]) & ~(7 << shift);
    }

    static int queryDefaults(Object vm, int defaults) {
        // In 1.22.0 mt1.c1 bit 1 enables dt1's optional loading dialog. The empty grid already draws ghc0.v.
        for (Entry entry : entries.values()) {
            if (entry.vm == vm && entry.activity.get() != null && entry.presented.isEmpty())
                return defaults & ~2;
        }
        return defaults;
    }

    public static void render(Object[] original) throws Exception {
        Entry entry = null;
        for (Entry candidate : new ArrayList<>(entries.values()))
            if (candidate.funcs == original[13]
                    || RotationReflection.field(candidate.vm, "m").get(candidate.vm) == original[21]) { entry = candidate; break; }
        if (renderMethod == null) renderMethod = find(REFRESH, "c", original.length);
        Object composer = original[56];
        boolean timeline = entry != null && entry.timeline() && homeVM.get() != null;
        // Separate composition groups so Kotlin default callbacks never share slot-table state across modes.
        call(composer, "g0", timeline ? 0x55475031 : 0x55475030);
        if (entry == null) renderMethod.invoke(null, original);
        else {
            entry.original = original; entry.funcs = original[13]; entry.originalHeader = original[35];
            if (entry.folderGrid == null) entry.folderGrid = original[21];
            ensureCallbacks(entry);
            List<?> source = (List<?>) original[1];
            Object loadingState = invoke("hw70", "r", RotationReflection.field(entry.vm, "C").get(entry.vm), composer);
            boolean loading = source.isEmpty() && Boolean.TRUE.equals(call(loadingState, "getValue"));
            if (loading != entry.loadingShown) {
                entry.loadingShown = loading;
                Log.i(TAG, "loading=" + loading);
            }
            if (timeline) {
                prepare(entry, source);
                invoke(SCALER, "m", entry.scaler, entry.mapper, entry.content, composer, 0);
            } else {
                restore(entry); entry.groups.clear(); entry.thumbnails.clear(); entry.presented = source;
                entry.grid = entry.folderGrid; entry.timelineRendered = false;
                RotationReflection.field(entry.vm, "m").set(entry.vm, entry.folderGrid);
                RotationReflection.field(entry.activity.get(), "x").setInt(entry.activity.get(),
                        Math.round(20 * entry.activity.get().getResources().getDisplayMetrics().density));
                position(entry);
                Object[] args = original.clone(); argument(args, 21, entry.folderGrid);
                renderMethod.invoke(null, args);
            }
            call(composer, "g0", loading ? 0x55475032 : 0x55475033);
            if (loading) invoke(LOADING, "v", 0, 1, composer, null);
            call(composer, "r", false);
        }
        call(composer, "r", false);
    }

    private static Object gbk(Object scaler, int mode) throws Exception {
        return Class.forName("gbk").getConstructor(Class.forName("g990"), int.class).newInstance(scaler, mode);
    }

    static Object scrollEnabled(Object scaler) throws Exception {
        // The native day renderer uses Idle, not DayFour, to enable scrolling on both animation layers.
        return invoke("dh40", "b", gbk(scaler, 3));
    }

    private static void prepare(Entry entry, List<?> source) throws Exception {
        if (entry.scaler == null) {
            entry.scaler = Class.forName("j990").getConstructor().newInstance();
            // 1.22.0 jx80 layer 1 (DayOne/DayThree, jx80.o) uses j990.f; layer 2 (DayTwo/DayFour, jx80.x) uses j990.e (d()).
            entry.layer1Grid = call(RotationReflection.field(entry.scaler, "f").get(entry.scaler), "getValue");
            entry.layer2Grid = call(entry.scaler, "d");
            entry.layer1State = state(entry.layer1Grid);
            entry.layer2State = state(entry.layer2Grid);
            entry.yes = state(true); entry.no = state(false);
            int restored = ((Number) call(entry.enabled, "getValue")).intValue();
            Object selected = level(restored == 3 ? "DayFour" : restored == 2 ? "DayThree" : "DayTwo");
            call(entry.scaler, "m", selected); call(entry.scaler, "t", selected);
            call(RotationReflection.field(entry.scaler, "b").get(entry.scaler), "setValue", level("DayFour"));
            entry.scrollEnabled = scrollEnabled(entry.scaler);
            entry.dense = invoke("dh40", "b", gbk(entry.scaler, 4));
            entry.pairLambda = gbk(entry.scaler, 6);
            Object thumbs = Class.forName("l2u").getConstructor().newInstance();
            @SuppressWarnings("unchecked")
            Map<String, String> headers = (Map<String, String>) RotationReflection.field(thumbs, "a").get(thumbs);
            String client = (String) NativeSession.staticField("n5u", "h");
            headers.put("App-ID", "com.ugreen.photo");
            headers.put("client-id", client == null ? "" : client);
            headers.put("thumb-scene", String.valueOf(call(entry.original[2], "a")));
            entry.thumbs = thumbs;
        }
        int sort = ((Number) call(homeVM.get(), "m1")).intValue();
        if (entry.groups.isEmpty() || !entry.source.equals(source) || entry.dateSort != sort) {
            entry.groups.clear();
            for (int mode = 1; mode <= 3; mode++) {
                group(entry, source, sort, mode); entry.groups.put(mode, new Group(entry));
            }
            entry.headers.clear();
            for (Group group : entry.groups.values()) entry.headers.addAll(group.headers);
            entry.thumbnails.keySet().retainAll(entry.metadata.keySet());
            entry.renderedLevel = -1;
        }
    }

    private static void nativeContent(Entry entry, Object composer) throws Exception {
        int current = entry.level();
        Group group = entry.groups.get(current);
        entry.grid = invoke(SCALER, "I", entry.scaler);
        entry.presented = group.items; entry.timelineRendered = true;
        if (entry.renderedLevel != current) {
            applyMetadata(group.metadata); entry.renderedLevel = current;
            Log.i(TAG, "mode=" + modeName(current));
        }
        RotationReflection.field(entry.vm, "m").set(entry.vm, entry.grid);
        Object[] args = entry.original.clone(); args[56] = composer;
        argument(args, 1, entry.presented); argument(args, 21, entry.grid);
        argument(args, 20, Class.forName("kkj").getConstructor(int.class)
                .newInstance(invoke(SCALER, "s", entry.activity.get(), call(entry.scaler, "b"))));
        float top = ((Number) call(args[16], "d")).floatValue();
        float bottom = ((Number) call(args[16], "a")).floatValue();
        Object padding = Class.forName("sow").getConstructor(float.class, float.class, float.class, float.class)
                .newInstance(0f, top, 0f, bottom);
        argument(args, 16, padding);
        call(RotationReflection.field(entry.scaler, "c").get(entry.scaler), "setValue", padding);
        float topDp = RotationReflection.field(entry.activity.get(), "w").getFloat(entry.activity.get())
                / entry.activity.get().getResources().getDisplayMetrics().density;
        call(RotationReflection.field(entry.scaler, "d").get(entry.scaler), "setValue",
                Class.forName("gpd").getConstructor(float.class).newInstance(topDp));
        argument(args, 35, entry.header); argument(args, 47, entry.dualContent);
        argument(args, 48, entry.key); argument(args, 54, entry.label);
        // Native preview rectangles use this field for the folder's removed side padding.
        RotationReflection.field(entry.activity.get(), "x").setInt(entry.activity.get(), 0);
        // Use the original day grid's default 1dp spacing in both directions.
        for (int parameter : new int[]{36, 37}) {
            argument(args, parameter, null); args[64] = ((Integer) args[64]) | (1 << defaultBitHigh(parameter));
        }
        position(entry);
        remember(entry);
        renderMethod.invoke(null, args);
    }

    private static void dualContent(Entry entry, Object[] values) throws Exception {
        Object pair = call(entry.pairLambda, "invoke");
        Object layer1Level = RotationReflection.field(pair, "a").get(pair);
        Object layer2Level = RotationReflection.field(pair, "b").get(pair);
        Group layer1 = entry.groups.get(nativeLevel(layer1Level));
        Group layer2 = entry.groups.get(nativeLevel(layer2Level));
        entry.firstHeader = layer1.first; entry.firstOther = layer2.first;
        float paddingTop = ((Number) call(entry.original[16], "d")).floatValue();
        float paddingBottom = ((Number) call(entry.original[16], "a")).floatValue();
        Object details = invoke("hw70", "r", Class.forName("ug2").getField("b").get(null), values[1]);
        Object locale = invoke("kdn", "f");
        if (jx80Ctor == null) jx80Ctor = Class.forName("jx80").getConstructors()[0];
        Object jx = jx80Ctor.newInstance(entry.scaler, entry.yes,
                invoke(SCALER, "s", entry.activity.get(), layer1Level),
                paddingTop, 0f, 0f, paddingBottom, layer1.items, entry.original[2], homeVM.get(), locale,
                nativeLevel(layer1Level) == 3, entry.no, entry.scrollEnabled, entry.layer1State, entry.funcs, entry.thumbs,
                details, entry.no, invoke(SCALER, "s", entry.activity.get(), layer2Level), paddingTop,
                layer2.items, nativeLevel(layer2Level) == 3, entry.layer2State, entry.dense);
        call(jx, "invoke", values[0], values[1], values[2]);
    }

    private static void position(Entry entry) throws Exception {
        if (entry.anchor == null) return;
        int target = entry.presented.indexOf(entry.anchor); entry.anchor = null;
        if (target >= 0) call(entry.grid, "k", target, entry.offset);
    }

    private static void applyMetadata(IdentityHashMap<Object, Object[]> values) throws Exception {
        for (Map.Entry<Object, Object[]> saved : values.entrySet()) {
            Object photo = saved.getKey(); Object[] data = saved.getValue();
            call(photo, "s", data[0]); call(photo, "t", data[1]);
            call(photo, "w", data[2]); call(photo, "H", data[3]);
        }
    }

    public static Object activeGrid(Object original) throws Exception {
        for (Entry entry : new ArrayList<>(entries.values()))
            if (entry.timelineRendered && (original == entry.folderGrid || original == entry.layer1Grid || original == entry.layer2Grid))
                return invoke(SCALER, "I", entry.scaler);
        return original;
    }

    public static void syncPreviewLambda(Object lambda) {
        try {
            if (lambda == null || entries.isEmpty()) return;
            Class<?> gridClass = Class.forName("pkn");
            boolean matchActivity = false;
            Field gridField = null;
            Object gridValue = null;
            for (String name : new String[]{"b", "c", "d", "e", "f"}) {
                Field f;
                try { f = RotationReflection.field(lambda, name); }
                catch (NoSuchFieldException ignored) { continue; }
                Object value = f.get(lambda);
                if (value instanceof Activity && entries.containsKey(value)) matchActivity = true;
                else if (gridClass.isInstance(value)) { gridField = f; gridValue = value; }
            }
            if (matchActivity && gridField != null && gridValue != null) {
                Object active = activeGrid(gridValue);
                if (active != gridValue) gridField.set(lambda, active);
            }
        } catch (Exception e) { warn(e); }
    }

    private static void group(Entry entry, List<?> source, int sort, int level) throws Exception {
        restore(entry);
        Object home = homeVM.get();
        List<Object> photos = new ArrayList<>(), prefix = new ArrayList<>();
        Object pendingHeader = null;
        for (Object item : source) {
            if (((Number) call(item, "n0")).longValue() == 0) { pendingHeader = item; continue; }
            if ((Boolean) call(item, "Q")) {
                if (pendingHeader != null) { prefix.add(pendingHeader); pendingHeader = null; }
                prefix.add(item);
            } else { pendingHeader = null; photos.add(item); }
        }
        boolean shooting = sort == ((Number) call(Class.forName("xi40").getField("SHOOTING_TIME").get(null), "a")).intValue();
        IdentityHashMap<Object, Long> times = new IdentityHashMap<>();
        for (Object photo : photos) {
            long sec = ((Number) call(photo, shooting ? "B0" : "e1")).longValue();
            times.put(photo, sec * 1000L);
            entry.metadata.put(photo, new Object[]{call(photo, "d"), call(photo, "e"),
                    call(photo, "h"), call(photo, "q")});
        }
        photos.sort((a, b) -> Long.compare(times.get(b), times.get(a)));
        Activity activity = entry.activity.get();
        // Match the format initialization performed by the 1.22.0 native day screen.
        RotationReflection.field(home, "z").set(home, string(activity, "gallery_data_format_date_unit"));
        RotationReflection.field(home, "A").set(home, string(activity, "gallery_data_format_week_day"));
        RotationReflection.field(home, "B").set(home, string(activity, "gallery_data_format_month_unit"));
        Object day = Class.forName("h1c").getField(level == 1 ? "Day" : "Month").get(null);
        List<?> grouped = level == 3 ? years(photos, times, shooting) : (List<?>) call(home, "a1", photos, day);
        entry.firstHeader = grouped.isEmpty() ? null : grouped.get(0);
        for (Object item : grouped) if (((Number) call(item, "n0")).longValue() == 0) entry.headers.add(item);
        prefix.addAll(grouped);
        entry.photos = photos; entry.presented = prefix; entry.source = new ArrayList<>(source);
        entry.dateSort = sort; entry.renderedLevel = level; entry.timelineRendered = true;
        Log.i(TAG, "grouped photos=" + photos.size() + " groups=" + entry.headers.size() + " level=" + modeName(level));
    }

    private static String string(Activity activity, String name) {
        int id = activity.getResources().getIdentifier(name, "string", "com.ugreen.pro");
        return id == 0 ? "" : activity.getString(id);
    }

    private static Object newYearHeader(String year, Object photo, long timeMs) throws Exception {
        long fallback = timeMs / 1000L;
        long shootingSec = ((Number) call(photo, "B0")).longValue();
        long uploadSec = ((Number) call(photo, "e1")).longValue();
        int storageType = ((Number) call(photo, "c1")).intValue();
        Constructor<?> ctor = null;
        for (Constructor<?> c : Class.forName("oek").getConstructors())
            if (c.getParameterTypes().length == 42) { ctor = c; break; }
        if (ctor == null) throw new NoSuchMethodException("oek default constructor");
        Object[] args = new Object[42]; Class<?>[] types = ctor.getParameterTypes();
        for (int i = 0; i < types.length; i++) {
            if (types[i] == int.class) args[i] = 0;
            else if (types[i] == long.class) args[i] = 0L;
            else if (types[i] == boolean.class) args[i] = false;
        }
        args[13] = uploadSec > 0 ? uploadSec : fallback;
        args[19] = shootingSec > 0 ? shootingSec : fallback;
        args[37] = storageType;
        args[39] = -532481;
        args[40] = 95;
        Object header = ctor.newInstance(args);
        call(header, "w", year);
        call(header, "H", "");
        call(header, "t", "year-" + year);
        call(header, "F", call(photo, "o"));
        call(header, "D", call(photo, "m"));
        call(header, "A", call(photo, "l"));
        call(header, "E", call(photo, "n"));
        return header;
    }

    private static List<?> years(List<Object> photos, IdentityHashMap<Object, Long> times, boolean shooting) throws Exception {
        Object locale = invoke("kdn", "f");
        List<Object> grouped = new ArrayList<>();
        Object header = null;
        String previous = "";
        int total = 0, selected = 0;
        for (Object photo : photos) {
            String year = (String) invoke("qbz", "A", times.get(photo), "yyyy", locale, shooting);
            if (!year.equals(previous)) {
                if (header != null) { call(header, "G", total); call(header, "y", selected); }
                header = newYearHeader(year, photo, times.get(photo));
                grouped.add(header); previous = year; total = 0; selected = 0;
            }
            call(photo, "s", header); call(photo, "t", "year-" + year);
            call(photo, "w", year); call(photo, "H", "");
            total++;
            if ((Boolean) call(photo, "T")) selected++;
            grouped.add(photo);
        }
        if (header != null) { call(header, "G", total); call(header, "y", selected); }
        return grouped;
    }

    private static void restore(Entry entry) throws Exception {
        for (Map.Entry<Object, Object[]> saved : entry.metadata.entrySet()) {
            Object photo = saved.getKey(); Object[] values = saved.getValue();
            call(photo, "s", values[0]); call(photo, "t", values[1]);
            call(photo, "w", values[2]); call(photo, "H", values[3]);
        }
        entry.metadata.clear(); entry.headers.clear();
    }

    private static void ensureCallbacks(Entry entry) throws Exception {
        if (entry.header != null) return;
        entry.header = callback("uvi", "e", values -> {
            if (entry.headers.contains(values[0])) {
                boolean isNotFirst = values[0] != entry.firstHeader && values[0] != entry.firstOther;
                int flags = 8 | (((Number) values[3]).intValue() & 14);
                invoke("rzm", "l", values[0], entry.funcs, isNotFirst, values[2], flags, 0);
            } else call(entry.originalHeader, "e", values[0], values[1], values[2], values[3]);
            return unit();
        });
        entry.key = callback("qvi", "invoke", values -> {
            Object item = values[1];
            if ((Boolean) call(item, "Q")) return "folder-" + call(item, "p0");
            if (keyLambda == null) keyLambda = Class.forName("wi80").getConstructor(int.class).newInstance(4);
            return call(keyLambda, "invoke", values[0], item);
        });
        entry.label = callback("fvi", "invoke", values -> {
            int index = ((Number) values[0]).intValue();
            if (index < 0 || index >= entry.presented.size()) return null;
            Object item = entry.presented.get(index);
            if ((Boolean) call(item, "Q")) return null;
            return call(item, "h");
        });
        entry.content = composable2(0x55475035, values -> { nativeContent(entry, values[0]); return unit(); });
        entry.dualContent = composable3(-2094469851, values -> { dualContent(entry, values); return unit(); });
        entry.mapper = callback("fvi", "invoke", values -> {
            Object targetLevel = call(entry.scaler, "i");
            Group from = entry.groups.get(entry.level()), to = entry.groups.get(nativeLevel(targetLevel));
            int index = ((Number) values[0]).intValue();
            while (index < from.items.size() && entry.headers.contains(from.items.get(index))) index++;
            return index < from.items.size() ? Math.max(0, to.items.indexOf(from.items.get(index))) : 0;
        });
    }

    public static ArrayList<?> previewPhotos(Collection<?> nativePhotos) throws Exception {
        for (Entry entry : new ArrayList<>(entries.values()))
            if (entry.timelineRendered && entry.timeline() && entry.photos.size() == nativePhotos.size()
                    && !nativePhotos.isEmpty() && entry.photos.containsAll(nativePhotos)) return new ArrayList<>(entry.photos);
        return new ArrayList<>(nativePhotos);
    }

    static boolean ownsGrid(Object headers) {
        if (headers != null) for (Entry entry : entries.values())
            if (entry.timelineRendered && entry.thumbs == headers) return true;
        return false;
    }

    static boolean showsFolder(Object folder) {
        for (Entry entry : entries.values()) {
            if (!entry.timelineRendered) continue;
            for (Object item : entry.source) if (item == folder) return true;
        }
        return false;
    }

    public static Object thumbnailStatus(Object photo, Object headers, Object original) {
        if (headers == null || original == null) return original;
        try {
            for (Entry entry : entries.values()) {
                if (entry.thumbs != headers || !entry.timelineRendered || !entry.metadata.containsKey(photo)) continue;
                ThumbnailRetry retry = entry.thumbnails.get(photo);
                if (retry == null) {
                    retry = new ThumbnailRetry(entry, photo, original);
                    entry.thumbnails.put(photo, retry);
                }
                return retry.listener;
            }
        } catch (Exception e) { warn(e); }
        return original;
    }

    // Both animation layers share a photo. Only retry a pending NAS thumbnail, never a permanent error.
    private static final class ThumbnailRetry implements Runnable {
        private static final Handler main = new Handler(Looper.getMainLooper());
        private static final int[] delays = {1000, 2000, 4000, 8000, 15000, 30000};
        final Entry entry;
        final Object photo, listener;
        int attempt;
        boolean pending;

        ThumbnailRetry(Entry entry, Object photo, Object original) throws Exception {
            this.entry = entry; this.photo = photo;
            listener = callback("fvi", "invoke", values -> {
                Object result = call(original, "invoke", values[0]);
                String status = ((Enum<?>) values[0]).name();
                if ("GENERATING".equals(status)) {
                    if (!pending && attempt < delays.length && entry.thumbnails.get(photo) == this)
                        pending = main.postDelayed(this, delays[attempt]);
                } else if (!"LOADING".equals(status)) {
                    if (pending) main.removeCallbacks(this);
                    pending = false; attempt = 0;
                }
                return result;
            });
        }

        @Override public void run() {
            pending = false;
            Activity activity = entry.activity.get();
            if (activity == null || activity.isDestroyed() || activity.isFinishing() || !entry.timelineRendered
                    || entry.thumbnails.get(photo) != this) return;
            try {
                for (Object item : visibleItems(entry.grid)) {
                    int index = RotationReflection.field(item, "a").getInt(item);
                    if (index < 0 || index >= entry.presented.size() || entry.presented.get(index) != photo) continue;
                    attempt++;
                    // Both native grid renderers observe the state flow, then key image reloads on imageVersion.
                    Object state = call(photo, "b");
                    long version = ((Number) call(state, "getValue")).longValue();
                    call(photo, "v", ((Number) call(photo, "g")).longValue() + 1);
                    call(state, "j", Math.max(System.currentTimeMillis(), version + 1));
                    Log.i(TAG, "thumbnail retry=" + attempt);
                    return;
                }
                attempt = 0;
            } catch (Exception e) { warn(e); }
        }
    }

    public static String scrollLabel(List<?> items, Object rawIndex) {
        try {
            int index = ((Number) rawIndex).intValue();
            if (index < 0 || index >= items.size()) return null;
            for (Entry entry : new ArrayList<>(entries.values())) {
                for (Group group : entry.groups.values()) {
                    if (group.items != items) continue;
                    Object item = items.get(index);
                    Object[] metadata = group.metadata.get(item);
                    // A photo is shared by both animation layers; use this layer's saved date heading.
                    if (metadata != null) return (String) metadata[2];
                    if (group.headers.contains(item)) return (String) call(item, "h");
                    return null;
                }
            }
        } catch (Exception e) { warn(e); }
        return null;
    }

    public static boolean previewScroll(Object activity, Object photo) {
        try {
            Entry entry = entries.get(activity);
            if (entry == null || !entry.timelineRendered || !entry.timeline()) return false;
            int target = entry.presented.indexOf(photo);
            if (target < 0) return false;
            for (Object item : visibleItems(entry.grid))
                if (RotationReflection.field(item, "a").getInt(item) == target) return true;
            call(entry.grid, "k", target, 0);
            return true;
        } catch (Exception e) { warn(e); return false; }
    }

    private interface Callback { Object run(Object[] values) throws Exception; }
    private static Object callback(String name, String methodName, Callback callback) throws Exception {
        Class<?> type = Class.forName(name);
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, values) -> {
            if (method.getName().equals(methodName)) return callback.run(values);
            if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
            if (method.getName().equals("equals")) return proxy == values[0];
            return "UgPhotoTimelineCallback";
        });
    }
    private static Object composable2(int key, Callback callback) throws Exception {
        Object block = callback("qvi", "invoke", callback);
        return Class.forName("d3a").getConstructor(Object.class, int.class, boolean.class).newInstance(block, key, true);
    }
    private static Object composable3(int key, Callback callback) throws Exception {
        Object block = callback("svi", "invoke", callback);
        return Class.forName("d3a").getConstructor(Object.class, int.class, boolean.class).newInstance(block, key, true);
    }
    private static Object unit() throws Exception { return Class.forName("hl90").getField("a").get(null); }
    private static Object call(Object target, String name, Object... args) throws Exception { return RotationReflection.call(target, name, args); }
    private static Method find(String type, String name, int count) throws Exception {
        for (Method method : Class.forName(type).getMethods())
            if (method.getName().equals(name) && method.getParameterCount() == count) return method;
        throw new NoSuchMethodException(type + "." + name);
    }
    private static Object invoke(String type, String name, Object... args) throws Exception { return find(type, name, args.length).invoke(null, args); }
    private static void warn(Exception e) { Log.w(TAG, "Timeline unavailable: " + e.getClass().getSimpleName()); }
}
