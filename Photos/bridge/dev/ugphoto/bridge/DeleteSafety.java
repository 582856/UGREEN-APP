package dev.ugphoto.bridge;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Collections;

/** Fail closed only at native 1.22.0 photo-file deletion (gy9/hy9/b06/f7f/xn5/u7f/xzw). */
public final class DeleteSafety {
    private static final String TAG = "UgPhotoDelete";
    private static final String UNCONFIRMED = "删除结果未完全确认，未确认的项目已保留，请刷新后检查";
    private static final Map<Object, Integer> pending = Collections.synchronizedMap(new WeakHashMap<>());
    private static long lastNotice;

    private static Object field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static Object optionalField(Object target, String name) {
        try { return field(target, name); } catch (Exception ignored) { return null; }
    }

    private static Object call(Object target, String name) throws Exception {
        Method method = target.getClass().getMethod(name);
        method.setAccessible(true);
        return method.invoke(target);
    }

    public static void beginRequest(Object callback) {
        try {
            if (((Number) field(callback, "label")).intValue() == 0)
                pending.put(callback, ((List<?>) field(callback, "L$0")).size());
        } catch (Exception e) { throw new IllegalStateException("无法核对删除请求，已停止操作"); }
    }

    /** A suspended coroutine is passed through; its real b06 response is audited on resume. */
    public static Object response(Object callback, Object response) {
        if (response == null) throw new IllegalStateException("删除响应缺失，请刷新后检查");
        if (!response.getClass().getName().equals("b06")) return response;
        Integer requested = pending.remove(callback);
        try {
            boolean failed = (Boolean) call(response, "g");
            Object data = call(response, "c");
            Object info = data == null ? null : optionalField(data, "error_info");
            Log.i(TAG, "response code=" + call(response, "b") + " hasData=" + (data != null)
                    + " success=" + (info == null ? "unspecified" : call(info, "c"))
                    + " failed=" + (info == null ? "unspecified" : call(info, "a")));
            if (!failed && data == null) throw new IllegalStateException("删除响应缺少结果，请刷新后检查");
            if (!failed && info != null && requested != null) {
                int successCount = ((Number) call(info, "c")).intValue();
                int failCount = ((Number) call(info, "a")).intValue();
                if (successCount < 0 || failCount < 0 || (long) successCount + failCount != requested)
                    throw new IllegalStateException("删除响应数量不一致，请刷新后检查");
            }
            return response;
        } catch (IllegalStateException e) { throw e; }
        catch (Exception e) { throw new IllegalStateException("无法确认删除结果，请刷新后检查"); }
    }

    @SuppressWarnings("unchecked")
    public static void beforeProgress(Object callback) {
        try {
            if (((Number) field(callback, "label")).intValue() != 0) return;
            Object progress = field(callback, "L$0");
            int state = ((Number) call(progress, "g")).intValue();
            if (state != 2 && state != 3) return;
            int failed = ((Number) call(progress, "d")).intValue();
            Set<Long> failedFolders = (Set<Long>) field(callback, "$failedFolderSet");
            Set<Long> failedPictures = (Set<Long>) field(callback, "$failedPictureSet");
            Set<Long> identifiedFolders = new HashSet<>(failedFolders);
            Set<Long> identifiedPictures = new HashSet<>(failedPictures);
            for (Object reason : (List<?>) call(progress, "e")) {
                identifiedFolders.addAll((List<Long>) call(reason, "b"));
                identifiedPictures.addAll((List<Long>) call(reason, "c"));
            }
            Object error = call(progress, "b");
            boolean incomplete = failed < 0 || failed > identifiedFolders.size() + identifiedPictures.size();
            boolean unconfirmed = incomplete || state == 3 || (error != null && ((Number) error).intValue() != 0);
            if (unconfirmed) {
                if (incomplete || state == 2) {
                    failedFolders.addAll((List<Long>) field(callback, "$completeFolderList"));
                    failedPictures.addAll((List<Long>) field(callback, "$completePictureList"));
                }
                int folderType = ((Number) field(callback, "$folderType")).intValue();
                for (Object pair : (List<?>) field(callback, "L$1")) {
                    int type = ((Number) call(pair, "d")).intValue();
                    Long id = (Long) call(pair, "e");
                    (type == folderType ? failedFolders : failedPictures).add(id);
                }
                notifyUnconfirmed();
            }
            Log.i(TAG, "progress state=" + state + " failed=" + failed
                    + " identified=" + (identifiedFolders.size() + identifiedPictures.size())
                    + " guarded=" + unconfirmed);
        } catch (Exception e) {
            throw new IllegalStateException("无法核对删除结果，已停止更新列表");
        }
    }

    private static void notifyUnconfirmed() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastNotice < 3000) return;
        lastNotice = now;
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
                if (app instanceof android.content.Context)
                    Toast.makeText((android.content.Context) app, UNCONFIRMED, Toast.LENGTH_LONG).show();
            } catch (Exception ignored) { Log.w(TAG, "delete result needs refresh"); }
        });
    }
}
