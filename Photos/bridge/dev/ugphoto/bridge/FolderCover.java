package dev.ugphoto.bridge;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.List;
import java.util.WeakHashMap;
import static dev.ugphoto.bridge.RotationReflection.call;
import static dev.ugphoto.bridge.RotationReflection.field;

/** Display-only cover for populated HomeFolders returned without a covers array. */
public final class FolderCover {
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<Object, FolderCover> cells = new WeakHashMap<>();
    private static final ArrayDeque<FolderCover> queue = new ArrayDeque<>();
    private static int active;
    private static String account;
    private final WeakReference<Object> folder;
    private final Object result;
    private final String owner;
    private boolean finished;

    static void attach(String key) {
        account = key;
        cells.clear();
        queue.clear();
    }

    private FolderCover(Object item) throws Exception {
        folder = new WeakReference<>(item);
        owner = account;
        result = Class.forName("androidx.compose.runtime.e").getMethod("f", Object.class).invoke(null, (Object) null);
    }

    private static Object display(Object item) throws Exception {
        if (!item.getClass().getName().equals("l7k") || Long.valueOf(0).equals(call(item, "n0"))) return item;
        int kind = (int) call(item, "N");
        int total = (int) call(item, "w0");
        // The NAS can still return a stale cover after the last item has gone.
        if (total == 0 && kind > 4 && FolderTimeline.showsFolder(item))
            return item.getClass().getConstructor().newInstance();
        if (account == null || kind != 4 || total <= 0) return item;
        FolderCover cell = cells.get(item);
        if (cell == null) {
            try { cell = new FolderCover(item); }
            catch (Exception e) { return item; }
            cells.put(item, cell);
            queue.add(cell);
            main.post(FolderCover::pump);
        }
        Object cover = call(cell.result, "getValue");
        return cover == null ? item : cover;
    }

    public static int count(Object item) throws Exception { return (int) call(display(item), "N"); }
    public static List<?> urls(Object item) throws Exception { return (List<?>) call(display(item), "W"); }
    public static List<?> ids(Object item) throws Exception { return (List<?>) call(display(item), "J"); }

    private static void pump() {
        while (active < 3 && !queue.isEmpty()) {
            FolderCover cell = queue.remove();
            Object item = cell.folder.get();
            if (item == null || cells.get(item) != cell) continue;
            active++;
            try { cell.request(item); }
            catch (Exception e) {
                Log.w("UgPhotoCard", "Lookup skipped " + e.getClass().getSimpleName());
                cell.complete(null);
            }
        }
    }

    // Same suspend function as AlbumFolderVM. Only request one file in this directory.
    private void request(Object item) throws Exception {
        String path = (String) call(item, "x0");
        if (path == null || path.isEmpty() || !owner.equals(GalleryMemory.accountKey())) { complete(null); return; }
        Class<?> request = Class.forName("k8i"), options = Class.forName("k8i$a"), continuation = Class.forName("tra");
        Integer storage = (Integer) call(item, "O");
        Object parameters = request.getConstructor(String.class, int.class, int.class, int.class, int.class,
                int.class, int.class, options, int.class).newInstance(path, 0, 1, 0, 1, 0, 0,
                options.getConstructor().newInstance(), storage == null ? 3 : storage);
        Class<?> task = Class.forName("bt1");
        Constructor<?> ctor = task.getDeclaredConstructor(request, continuation);
        ctor.setAccessible(true);
        Method invoke = task.getDeclaredMethod("invoke", Object.class);
        invoke.setAccessible(true);
        Object empty = NativeSession.staticField("pte", "a");
        Object done = Proxy.newProxyInstance(continuation.getClassLoader(), new Class<?>[]{continuation}, (p, m, args) -> {
            if (m.getName().equals("getContext")) return empty;
            if (m.getName().equals("resumeWith")) { complete(args[0]); return null; }
            if (m.getName().equals("hashCode")) return System.identityHashCode(p);
            if (m.getName().equals("equals")) return p == args[0];
            return "FolderCover";
        });
        Object response = invoke.invoke(ctor.newInstance(parameters, null), done);
        if (response != NativeSession.staticField("h1b", "COROUTINE_SUSPENDED")) complete(response);
    }

    private void complete(Object response) {
        main.post(() -> {
            if (finished) return;
            finished = true;
            active--;
            try {
                Object item = folder.get();
                if (item == null || cells.get(item) != this || !owner.equals(GalleryMemory.accountKey())) return;
                if (response == null || !response.getClass().getName().equals("b06") || (boolean) call(response, "g")) {
                    cells.remove(item);
                    return;
                }
                Object data = call(response, "c");
                List<?> files = data == null ? null : (List<?>) call(data, "b");
                if (files == null || files.isEmpty()) return;
                Object first = files.get(0);
                if (!first.getClass().getName().equals("oek") || (int) call(first, "Z0") != 0
                        || (long) call(first, "n0") <= 0) return;
                Object cover = Class.forName("o8i").getConstructor(int.class, long.class, long.class, String.class, Integer.class)
                        .newInstance(0, call(first, "n0"), call(first, "e0"), call(first, "W0"), call(first, "b0"));
                // Never mutate the source item (its hash includes cover_info) or write to the NAS.
                Object copy = item.getClass().getConstructor().newInstance();
                field(copy, "cover_info").set(copy, Collections.singletonList(cover));
                call(result, "setValue", copy);
                Log.d("UgPhotoCard", "Local cover ready");
            } catch (Exception e) {
                Log.w("UgPhotoCard", "Cover unavailable " + e.getClass().getSimpleName());
            } finally { pump(); }
        });
    }
}
