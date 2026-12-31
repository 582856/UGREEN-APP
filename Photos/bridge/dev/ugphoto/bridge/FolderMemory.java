package dev.ugphoto.bridge;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/** Remembers the native folder activity trail, including its normal Back navigation. */
public final class FolderMemory implements Application.ActivityLifecycleCallbacks {
    private static final String TAG = "UgPhotoFolderMemory";
    private static final String HOME = "com.ugreen.modulescore.album.ui.home.AlbumHomeActivity";
    private static final String DETAIL = "com.ugreen.modulescore.album.ui.folder.AlbumFolderDetailActivity";
    private static final String TRAIL = "dev.ugphoto.folderTrail";
    private static final String OWNER = "dev.ugphoto.folderOwner";
    private static final String RESTORE = "dev.ugphoto.folderRestore";
    private static final String FIRST = "dev.ugphoto.folderFirstResume";
    private static final String HAD_FOLDER = "dev.ugphoto.folderHadChild";
    private static final String JUMP = "dev.ugphoto.favoriteJump";
    private static FolderMemory instance;
    private final SharedPreferences prefs;
    private final WeakHashMap<Activity, Home> homes = new WeakHashMap<>();
    private final WeakHashMap<Activity, Folder> folders = new WeakHashMap<>();
    private WeakReference<Activity> lastHome = new WeakReference<>(null);
    private WeakReference<Activity> lastFolder = new WeakReference<>(null);

    private static final class Home {
        final String key;
        boolean firstResume = true;
        boolean hadFolder;
        boolean bound;
        boolean resumeHandled;
        boolean restoreTimedOut;
        FolderRestoreGate gate;
        Home(String key) { this.key = key; }
    }

    private static final class Folder {
        final String key;
        final List<JSONObject> trail;
        WeakReference<Activity> parent;
        boolean jump;
        Folder(String key, List<JSONObject> trail) { this.key = key; this.trail = trail; }
    }

    private FolderMemory(Application app) {
        prefs = app.getSharedPreferences("ugphoto-gallery-view", Context.MODE_PRIVATE);
        app.registerActivityLifecycleCallbacks(this);
    }

    /** Register before Home.onCreate, while preserving all native home initialization. */
    static void prepareLaunch(Activity launcher, Intent intent) {
        try {
            if (instance == null) instance = new FolderMemory(launcher.getApplication());
            String key = GalleryMemory.accountKey();
            if (key != null && !instance.pendingTrail(key).isEmpty())
                intent.putExtra(RESTORE, true).putExtra(OWNER, key);
        } catch (Exception e) {
            Log.w(TAG, "Folder launch preparation skipped: " + e.getClass().getSimpleName());
        }
    }

    static void attach(Activity home, String key) {
        if (instance == null) instance = new FolderMemory(home.getApplication());
        Home existing = instance.homes.get(home);
        if (existing != null && existing.bound) return;
        Home entry = existing != null && existing.key.equals(key) ? existing : new Home(key);
        if (existing != null && existing != entry) release(existing);
        instance.homes.put(home, entry);
        entry.bound = true;
        FolderPlaces.bind(home);
        instance.lastHome = new WeakReference<>(home);
        // Also cover a framework-recreated entry without the independent launcher.
        if (entry.firstResume && !entry.restoreTimedOut) {
            try {
                if (!instance.pendingTrail(key).isEmpty()) instance.holdRoot(home, entry);
            } catch (Exception e) { release(entry); }
        }
        // f4 binds the scaler during Compose, which can happen after onResume.
        // Cover that initial resume without racing a child Activity or the background.
        home.getWindow().getDecorView().post(() -> {
            Home current = instance.homes.get(home);
            if (current == null || current.resumeHandled || home.isFinishing() || home.isDestroyed()) return;
            try {
                Object lifecycle = NativeSession.call(home, "getLifecycle");
                if (((Enum<?>) NativeSession.call(lifecycle, "getCurrentState")).name().equals("RESUMED"))
                    instance.onActivityResumed(home);
            } catch (Exception e) { Log.w(TAG, "Folder initial resume skipped: " + e.getClass().getSimpleName()); }
        });
    }

    private static String setting(String key) { return key + "_folderTrail"; }

    private List<JSONObject> pendingTrail(String key) throws Exception {
        if (!GalleryMemory.isAdmin() && !prefs.getBoolean(key + "_folder", false)) return new ArrayList<>();
        String saved = prefs.getString(key, null);
        if (saved == null) return new ArrayList<>();
        JSONObject view = new JSONObject(saved);
        if (view.optInt("version") != 1 || !"Folder".equals(view.optString("type"))
                || !view.optString("level").matches("(?:Day(?:One|Two|Three|Four)|Month(?:One|Two)|Year(?:One|Two))"))
            return new ArrayList<>();
        return decode(prefs.getString(setting(key), null));
    }

    private void holdRoot(Activity activity, Home home) {
        if (home.gate != null) return;
        home.gate = new FolderRestoreGate(activity.getWindow().getDecorView(), () -> {
            // Do not surprise the user with a delayed jump after the safe fallback.
            home.restoreTimedOut = true;
            Log.w(TAG, "Folder first-draw wait expired; keeping native home");
        });
    }

    private static void release(Home home) {
        if (home != null && home.gate != null) {
            home.gate.release();
            home.gate = null;
        }
    }

    /** Native navigation parent, not a guessed filesystem parent of a virtual NAS path. */
    static String parentPath(Activity activity) throws Exception {
        if (instance == null) return "";
        Folder current = instance.folders.get(activity);
        if (current != null) return current.trail.size() > 1
                ? current.trail.get(current.trail.size() - 2).getString("path") : "";
        String restored = activity.getIntent().getStringExtra(TRAIL);
        if (restored != null) {
            List<JSONObject> trail = decode(restored);
            return trail.size() > 1 ? trail.get(trail.size() - 2).getString("path") : "";
        }
        Activity parentActivity = instance.lastFolder.get();
        Folder parent = instance.folders.get(parentActivity);
        if (parentActivity != null && parentActivity != activity && parent != null
                && parentActivity.getTaskId() == activity.getTaskId() && !parentActivity.isFinishing())
            return parent.trail.get(parent.trail.size() - 1).getString("path");
        return "";
    }

    private static boolean folderMode(Activity home) throws Exception {
        Object state = NativeSession.call(home, "E1");
        return state != null && ((Enum<?>) NativeSession.call(state, "j")).name().equals("Folder");
    }

    // Persist only the native navigation arguments, never arbitrary Intent extras.
    private static JSONObject route(Intent intent) throws Exception {
        String path = intent.getStringExtra("path");
        String name = intent.getStringExtra("name");
        if (path == null || path.isEmpty() || path.length() > 8192 || path.indexOf('\0') >= 0)
            throw new IllegalArgumentException("Invalid folder path");
        if (name == null) name = "";
        if (name.length() > 1024) throw new IllegalArgumentException("Invalid folder name");
        JSONObject value = new JSONObject().put("path", path).put("name", name);
        if (intent.hasExtra("path_id")) value.put("pathId", intent.getLongExtra("path_id", -1));
        return value;
    }

    static String encode(List<JSONObject> trail) throws Exception {
        JSONArray array = new JSONArray();
        for (JSONObject value : trail) array.put(value);
        return new JSONObject().put("version", 1).put("trail", array).toString();
    }

    static List<JSONObject> decode(String value) throws Exception {
        List<JSONObject> trail = new ArrayList<>();
        if (value == null) return trail;
        JSONObject saved = new JSONObject(value);
        if (saved.getInt("version") != 1) throw new IllegalArgumentException("Unknown folder version");
        JSONArray array = saved.getJSONArray("trail");
        if (array.length() > 64) throw new IllegalArgumentException("Folder trail too long");
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.getJSONObject(i);
            Intent intent = new Intent().putExtra("path", item.getString("path"))
                    .putExtra("name", item.getString("name"));
            if (item.has("pathId")) intent.putExtra("path_id", item.getLong("pathId"));
            trail.add(route(intent));
        }
        return trail;
    }

    private static String fingerprint(String value) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < 8; i++) result.append(String.format(java.util.Locale.ROOT, "%02x", digest[i] & 255));
        return result.toString();
    }

    private void save(Folder folder) throws Exception {
        String value = encode(folder.trail);
        String key = setting(folder.key);
        if (!value.equals(prefs.getString(key, null)) && prefs.edit().putString(key, value).commit())
            Log.d(TAG, "saved folder depth=" + folder.trail.size() + " trail=" + fingerprint(value));
    }

    private void track(Activity activity) throws Exception {
        if (folders.containsKey(activity)) return;
        Activity homeActivity = lastHome.get();
        Home home = homes.get(homeActivity);
        if (home == null || homeActivity.getTaskId() != activity.getTaskId()) return;
        // External backup entry points have their own module-close semantics.
        if (activity.getIntent().getIntExtra("pageFrom", 0) != 0) return;
        List<JSONObject> trail = new ArrayList<>();
        Intent intent = activity.getIntent();
        // A favourite may start at the gallery root even when it currently shows a timeline.
        Folder ancestor = folders.get(lastFolder.get());
        if (!home.key.equals(intent.getStringExtra(OWNER)) && !folderMode(homeActivity)
                && (ancestor == null || !ancestor.key.equals(home.key))) return;
        JSONObject current = route(intent);
        if (home.key.equals(intent.getStringExtra(OWNER))) {
            trail.addAll(decode(intent.getStringExtra(TRAIL)));
            if (trail.isEmpty() || !trail.get(trail.size() - 1).toString().equals(current.toString()))
                throw new IllegalArgumentException("Mismatched folder trail");
        } else {
            Activity parentActivity = lastFolder.get();
            Folder parent = folders.get(parentActivity);
            if (parent != null && parent.key.equals(home.key) && !parentActivity.isFinishing()
                    && parentActivity.getTaskId() == activity.getTaskId()) trail.addAll(parent.trail);
            trail.add(current);
        }
        if (trail.size() > 64) return;
        Folder folder = new Folder(home.key, trail);
        Activity parent = lastFolder.get();
        if (parent == null || parent.isFinishing() || parent.getTaskId() != activity.getTaskId()
                || !folders.containsKey(parent)) parent = homeActivity;
        folder.parent = new WeakReference<>(parent);
        folder.jump = intent.getBooleanExtra(JUMP, false) && home.key.equals(intent.getStringExtra(OWNER));
        folders.put(activity, folder);
        FolderPlaces.bind(activity);
        home.firstResume = false;
        home.hadFolder = true;
    }

    static boolean showPlaces(Activity activity) throws Exception {
        Home root = instance.homes.get(activity);
        Folder here = instance.folders.get(activity);
        if (root != null) {
            if (((Number) NativeSession.call(activity, "D1")).intValue() != 0) return false;
        } else if (here == null || FolderTimeline.selecting(activity)) return false;
        String key = root != null ? root.key : here.key;
        if (!key.equals(GalleryMemory.accountKey())) return false;
        List<Activity> close = new ArrayList<>();
        Activity cursor = activity;
        String previous = null;
        while (cursor != null && !close.contains(cursor)) {
            Folder folder = instance.folders.get(cursor);
            if (folder == null || !key.equals(folder.key)) break;
            close.add(cursor);
            cursor = folder.parent.get();
            if (cursor == null || cursor.isFinishing() || cursor.isDestroyed()
                    || cursor.getTaskId() != activity.getTaskId()) break;
            if (folder.jump) {
                Folder source = instance.folders.get(cursor);
                Home home = instance.homes.get(cursor);
                if (home != null && key.equals(home.key)) previous = folderMode(cursor) ? "文件夹首页" : "图库首页";
                if (source != null && key.equals(source.key)) previous = FolderPlaces.path(source.trail);
                break;
            }
        }
        new FolderPlaces(activity, key, here == null ? new ArrayList<>() : here.trail,
                previous, () -> {
                    for (int i = close.size() - 1; i >= 0; i--) close.get(i).finish();
                }).show();
        return true;
    }

    private static Intent destination(Activity activity, String key, List<JSONObject> trail) throws Exception {
        JSONObject item = trail.get(trail.size() - 1);
        Intent intent = new Intent().setClassName(activity.getPackageName(), DETAIL)
                .putExtra("path", item.getString("path")).putExtra("name", item.getString("name"))
                .putExtra(OWNER, key).putExtra(TRAIL, encode(trail));
        if (item.has("pathId")) intent.putExtra("path_id", item.getLong("pathId"));
        return intent;
    }

    static void jump(Activity activity, String key, List<JSONObject> trail) throws Exception {
        if (!key.equals(GalleryMemory.accountKey())) throw new IllegalStateException();
        activity.startActivity(destination(activity, key, trail).putExtra(JUMP, true));
    }

    public static boolean navigateUp(Activity activity) {
        Folder here = instance == null ? null : instance.folders.get(activity);
        if (here == null || !here.jump) return false;
        try {
            if (FolderTimeline.selecting(activity) || !here.key.equals(GalleryMemory.accountKey())) return false;
            // Replace the shortcut history only when Up is pressed. System Back keeps the original activity.
            Intent[] stack = new Intent[here.trail.size()];
            stack[0] = new Intent().setClassName(activity.getPackageName(), HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            for (int i = 1; i < stack.length; i++)
                stack[i] = destination(activity, here.key, here.trail.subList(0, i));
            activity.startActivities(stack);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Folder up skipped: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private void resumeHome(Activity activity, Home home) throws Exception {
        if (!home.bound) return; // Native Compose has not restored its view type yet.
        if (home.resumeHandled) return;
        home.resumeHandled = true;
        lastHome = new WeakReference<>(activity);
        lastFolder = new WeakReference<>(null);
        if (home.firstResume) {
            home.firstResume = false;
            if (home.restoreTimedOut) { release(home); return; }
            String value = prefs.getString(setting(home.key), null);
            List<JSONObject> trail;
            try { trail = decode(value); }
            catch (Exception invalid) {
                prefs.edit().remove(setting(home.key)).commit();
                release(home);
                throw invalid;
            }
            if (!trail.isEmpty() && folderMode(activity) && (GalleryMemory.isAdmin() || prefs.getBoolean(home.key + "_folder", false))) {
                Intent[] intents = new Intent[trail.size()];
                List<JSONObject> prefix = new ArrayList<>();
                for (int i = 0; i < trail.size(); i++) {
                    JSONObject item = trail.get(i);
                    prefix.add(item);
                    intents[i] = destination(activity, home.key, prefix);
                }
                try {
                    holdRoot(activity, home);
                    activity.startActivities(intents);
                    home.hadFolder = true;
                    activity.overridePendingTransition(0, 0);
                } catch (Exception launchFailure) {
                    release(home);
                    throw launchFailure;
                }
                Log.d(TAG, "restored folder depth=" + trail.size() + " trail=" + fingerprint(value));
                return;
            }
        }
        release(home);
        // A real return to the root must not reopen the last child on the next launch.
        if ((home.hadFolder || prefs.contains(setting(home.key)))
                && prefs.edit().remove(setting(home.key)).commit()) {
            home.hadFolder = false;
            Log.d(TAG, "saved folder root");
        }
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) {
        try {
            if (activity.getClass().getName().equals(HOME)) {
                Intent intent = activity.getIntent();
                String key = GalleryMemory.accountKey();
                if (key == null) return;
                Home home = new Home(key);
                if (state != null && key.equals(state.getString(OWNER)) && state.containsKey(FIRST)) {
                    home.firstResume = state.getBoolean(FIRST);
                    home.hadFolder = state.getBoolean(HAD_FOLDER);
                }
                homes.put(activity, home);
                boolean launch = intent.getBooleanExtra(RESTORE, false)
                        && key.equals(intent.getStringExtra(OWNER));
                intent.removeExtra(RESTORE);
                if (home.firstResume && launch && !pendingTrail(key).isEmpty()) holdRoot(activity, home);
            } else if (activity.getClass().getName().equals(DETAIL)) track(activity);
        }
        catch (Exception e) { Log.w(TAG, "Folder tracking skipped: " + e.getClass().getSimpleName()); }
    }

    @Override public void onActivityResumed(Activity activity) {
        try {
            if (activity.getClass().getName().equals(HOME)) {
                Home home = homes.get(activity);
                if (home != null) resumeHome(activity, home);
            } else if (activity.getClass().getName().equals(DETAIL)) {
                track(activity);
                Folder folder = folders.get(activity);
                if (folder != null) {
                    lastFolder = new WeakReference<>(activity);
                    save(folder);
                    Log.d(TAG, "visible folder depth=" + folder.trail.size() + " trail=" + fingerprint(encode(folder.trail)));
                }
            }
        } catch (Exception e) {
            release(homes.get(activity));
            Log.w(TAG, "Folder memory skipped: " + e.getClass().getSimpleName());
        }
    }

    @Override public void onActivityDestroyed(Activity activity) {
        release(homes.get(activity));
        homes.remove(activity);
        folders.remove(activity);
    }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityPaused(Activity activity) {
        Home home = homes.get(activity);
        if (home != null) home.resumeHandled = false;
    }
    @Override public void onActivityStopped(Activity activity) {
        // Stop follows the child becoming visible. Releasing on pause is too early:
        // the root could still draw underneath the child's starting transition.
        release(homes.get(activity));
    }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {
        Home home = homes.get(activity);
        if (home == null) return;
        state.putString(OWNER, home.key);
        state.putBoolean(FIRST, home.firstResume);
        state.putBoolean(HAD_FOLDER, home.hadFolder);
    }
}
