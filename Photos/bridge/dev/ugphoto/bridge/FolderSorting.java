package dev.ugphoto.bridge;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Bridges 1.22.0 native sort reads/writes (gt1 delegate + mt1 VM) without changing NAS requests or sort menu. */
public final class FolderSorting implements Application.ActivityLifecycleCallbacks {
    private static final String TAG = "UgPhotoFolderSort";
    private static FolderSorting instance;
    private static final WeakHashMap<Object, Entry> entries = new WeakHashMap<>();
    private static final WeakHashMap<Object, WeakReference<Object>> menuStates = new WeakHashMap<>();
    private static final ThreadLocal<WeakReference<Object>> pendingMenu = new ThreadLocal<>();
    private WeakReference<Activity> home = new WeakReference<>(null);

    private static final class Entry {
        final String account, path, parent;
        final WeakReference<Activity> owner;
        String requested;
        Entry(String account, String path, String parent, Activity owner) {
            this.account = account; this.path = path; this.parent = parent;
            this.owner = new WeakReference<>(owner);
        }
    }

    private FolderSorting(Application app) { app.registerActivityLifecycleCallbacks(this); }
    static void attach(Activity activity) {
        if (instance == null) instance = new FolderSorting(activity.getApplication());
        instance.home = new WeakReference<>(activity);
    }

    public static FolderSortPolicy policy(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("ugphoto-folder-sort", Context.MODE_PRIVATE);
        return new FolderSortPolicy(new FolderSortPolicy.Store() {
            public String get(String key) { return prefs.getString(key, null); }
            public boolean put(String key, String value) { return prefs.edit().putString(key, value).commit(); }
        });
    }

    private static Context context() throws Exception {
        if (instance != null && instance.home.get() != null) return instance.home.get().getApplicationContext();
        return (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
    }

    private static boolean isFolderVm(Object owner) {
        return owner != null && owner.getClass().getName().equals("mt1");
    }

    private static Entry entry(Object vm) throws Exception {
        Entry entry = entries.get(vm);
        if (entry != null) return entry;
        String account = GalleryMemory.accountKey();
        if (account == null) throw new IllegalStateException("No folder account");
        String path = (String) RotationReflection.field(vm, "x").get(vm);
        entry = new Entry(account, path, null, instance == null ? null : instance.home.get());
        entries.put(vm, entry);
        return entry;
    }

    /** AlbumFolderDetailActivity.B1() is called before native composition assigns the VM path or builds the sort menu. */
    public static void bind(Object host, Object vm) {
        try {
            Activity activity = (Activity) host;
            String account = GalleryMemory.accountKey();
            String path = activity.getIntent().getStringExtra("path");
            FolderTimeline.bind(activity, vm, account, path);
            if (account == null || path == null) return;
            Entry previous = entries.get(vm);
            if (previous != null && previous.account.equals(account) && previous.path.equals(path)
                    && previous.owner.get() == activity) return;
            String parent = FolderMemory.parentPath(activity);
            if (previous != null && previous.account.equals(account) && previous.path.equals(path)) {
                Entry rebound = new Entry(account, path, previous.parent, activity);
                rebound.requested = previous.requested;
                entries.put(vm, rebound);
            } else entries.put(vm, new Entry(account, path, parent, activity));
        } catch (Exception e) { warn("Binding", e); }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object enumValue(Object nativeValue, String name) {
        return Enum.valueOf((Class) nativeValue.getClass(), name);
    }

    private static Object readVm(Object vm) throws Exception {
        Object delegate = RotationReflection.field(vm, "P").get(vm);
        Object[] props = (Object[]) NativeSession.staticField("mt1", "Q");
        return readDelegate(delegate, vm, props[0]);
    }

    public static Object readDelegate(Object delegate, Object owner, Object prop) {
        Object nativeValue;
        try { nativeValue = NativeSession.call(delegate, "ugphoto$original$getValue", owner, prop); }
        catch (Exception e) { throw new IllegalStateException("Native folder sort unavailable", e); }
        if (!isFolderVm(owner)) return nativeValue;
        try {
            FolderSortPolicy policy = policy(context());
            if (policy.global()) return nativeValue;
            Entry entry = entry(owner);
            return enumValue(nativeValue, policy.resolve(entry.account, entry.path, entry.parent,
                    ((Enum<?>) nativeValue).name()));
        } catch (Exception e) { warn("Reading", e); return nativeValue; }
    }

    public static void writeDelegate(Object delegate, Object owner, Object prop, Object value) {
        if (!isFolderVm(owner)) {
            try { NativeSession.call(delegate, "ugphoto$original$setValue", owner, prop, value); }
            catch (Exception e) { warn("Delegate write", e); }
            return;
        }
        try {
            FolderSortPolicy policy = policy(context());
            if (policy.global()) NativeSession.call(delegate, "ugphoto$original$setValue", owner, prop, value);
            else {
                Entry entry = entry(owner);
                if (!policy.select(entry.account, entry.path, ((Enum<?>) value).name()))
                    throw new IllegalStateException("Folder sort save failed");
            }
            syncMenus();
        } catch (Exception e) {
            warn("Saving", e);
            try { android.widget.Toast.makeText(context(), "保存排序失败，请重试", android.widget.Toast.LENGTH_LONG).show(); }
            catch (Exception ignored) { }
        }
    }

    public static int beforeQuery(Object vm, int defaults) {
        try { entry(vm).requested = ((Enum<?>) readVm(vm)).name(); }
        catch (Exception e) { warn("Query tracking", e); }
        return FolderTimeline.queryDefaults(vm, defaults);
    }

    /** One-shot association at the native menu's initial sort-state construction inside bq1.invoke. */
    public static Object menuInitial(Object delegate, Object owner, Object prop) {
        if (isFolderVm(owner)) pendingMenu.set(new WeakReference<>(owner));
        return readDelegate(delegate, owner, prop);
    }

    public static void menuCreated(Object state) {
        WeakReference<Object> vm = pendingMenu.get();
        pendingMenu.remove();
        if (vm != null && vm.get() != null) menuStates.put(state, vm);
    }

    private static void syncMenus() {
        for (Map.Entry<Object, WeakReference<Object>> item : new ArrayList<>(menuStates.entrySet())) {
            Object vm = item.getValue().get();
            if (vm == null) continue;
            try {
                Object value = readVm(vm);
                if (!value.equals(NativeSession.call(item.getKey(), "getValue")))
                    NativeSession.call(item.getKey(), "setValue", value);
            } catch (Exception e) { warn("Menu sync", e); }
        }
    }

    private static void reloadVm(Object vm) throws Exception {
        Object job = RotationReflection.field(vm, "l").get(vm);
        if (job != null) NativeSession.call(job, "e", (Object) null);
        ((List<?>) RotationReflection.field(vm, "u").get(vm)).clear();
        ((List<?>) RotationReflection.field(vm, "G").get(vm)).clear();
        Object funcs = RotationReflection.field(vm, "O").get(vm);
        if (funcs != null) NativeSession.call(funcs, "n");
        Object scope = Class.forName("androidx.lifecycle.ViewModelKt")
                .getMethod("getViewModelScope", Class.forName("androidx.lifecycle.ViewModel"))
                .invoke(null, vm);
        Object task = Class.forName("qr1").getConstructor(Class.forName("mt1"), Class.forName("tra"))
                .newInstance(vm, null);
        NativeSession.callStatic("rb7", "L", scope, null, null, task, 3);
        Object refresh = RotationReflection.field(vm, "v").get(vm);
        if (refresh != null) NativeSession.call(refresh, "l", NativeSession.staticField("kc40", "REFRESHING"));
    }

    private static void warn(String action, Exception e) {
        Log.w(TAG, action + " skipped: " + e.getClass().getSimpleName());
    }

    @Override public void onActivityResumed(Activity activity) {
        activity.getWindow().getDecorView().post(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            syncMenus();
            for (Map.Entry<Object, Entry> item : new ArrayList<>(entries.entrySet())) {
                Entry entry = item.getValue();
                if (entry.owner.get() != activity || entry.requested == null) continue;
                try {
                    Object value = readVm(item.getKey());
                    if (!entry.requested.equals(((Enum<?>) value).name())) {
                        reloadVm(item.getKey());
                    }
                } catch (Exception e) { warn("Refresh", e); }
            }
        });
    }
    @Override public void onActivityCreated(Activity activity, Bundle state) { }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityPaused(Activity activity) { }
    @Override public void onActivityStopped(Activity activity) { }
    @Override public void onActivityDestroyed(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
}
