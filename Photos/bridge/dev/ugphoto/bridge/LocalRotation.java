package dev.ugphoto.bridge;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.util.Log;
import android.view.View;
import android.widget.Toast;
import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Pattern;

/** Reuse 1.22.0 native rotation/animation; persist only per-account, per-photo presentation. */
public final class LocalRotation {
    private static final String TAG = "UgPhotoRotation";
    private static final String MARK = "#ugphoto-local-rotation=";
    private static final String SOURCE = "ugphoto#source-rotation";
    private static final String SUB = "com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView";
    private static final Pattern KEY = Pattern.compile("r1_[a-f0-9]{64}");
    private static final Map<Object, Identity> photos = new WeakHashMap<>();
    private static final Map<Object, Identity> fragments = new WeakHashMap<>();
    private static final Map<Object, Identity> previews = new WeakHashMap<>();
    private static final Map<Object, ViewEntry> views = new WeakHashMap<>();
    private static Context app;
    private static volatile RotationPolicy savedPolicy;

    private static final class Identity {
        final String account, key;
        final long photo;
        Identity(String account, long photo) {
            this.account = account;
            this.photo = photo;
            this.key = RotationPolicy.key(account, photo);
        }
    }

    private static final class ViewEntry {
        final Identity identity;
        int base;
        ViewEntry(Identity identity, int base) { this.identity = identity; this.base = base; }
    }

    private static Context context() throws Exception {
        if (app == null) app = (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
        return app;
    }

    static RotationPolicy policy() throws Exception {
        RotationPolicy cached = savedPolicy;
        if (cached != null) return cached;
        synchronized (LocalRotation.class) {
            if (savedPolicy != null) return savedPolicy;
            final SharedPreferences prefs = context().getSharedPreferences("ugphoto-local-rotation", Context.MODE_PRIVATE);
            savedPolicy = new RotationPolicy(new RotationPolicy.Store() {
                public int get(String key) {
                    try { return prefs.getInt(key, 0); } catch (ClassCastException invalid) { return 0; }
                }
                public boolean put(String key, int degrees) {
                    SharedPreferences.Editor editor = prefs.edit();
                    if (degrees == 0) editor.remove(key); else editor.putInt(key, degrees);
                    return editor.commit();
                }
            });
            return savedPolicy;
        }
    }

    private static Field field(Object target, String name) throws Exception {
        return RotationReflection.field(target, name);
    }

    private static boolean sub(Object view) { return view.getClass().getName().equals(SUB); }

    private static Identity identity(Object photo) throws Exception {
        if (photo == null || !photo.getClass().getName().equals("oek")
                || Boolean.TRUE.equals(RotationReflection.call(photo, "m1"))) return null;
        long id = ((Number) RotationReflection.call(photo, "T0")).longValue();
        String account = GalleryMemory.accountKey();
        if (account == null || id <= 0) return null;
        synchronized (photos) {
            Identity cached = photos.get(photo);
            if (cached != null && cached.photo == id && cached.account.equals(account)) return cached;
        }
        Identity result = new Identity(account, id);
        synchronized (photos) { photos.put(photo, result); }
        return result;
    }

    /** Only native HomePhoto (oek) thumbnail URLs receive this local-only cache discriminator. */
    public static String thumbnailUrl(Object photo, String url) {
        try {
            Identity identity = identity(photo);
            if (identity == null || url == null || url.indexOf('#') >= 0) return url;
            int angle = policy().angle(identity.key);
            return angle == 0 ? url : url + MARK + identity.account + ":" + identity.key + ":" + angle;
        } catch (Exception error) { warn("Thumbnail", error); return url; }
    }

    /** cq9.a can replace a URL with its disk-cache File before building the Coil request. */
    @SuppressWarnings("unchecked")
    public static void imageModel(Object builder, Object model) {
        try {
            Object data = model instanceof String ? model : null;
            if (data == null && model != null) {
                try { data = field(model, "b").get(model); } catch (NoSuchFieldException ignored) { }
            }
            if (data instanceof String) {
                String url = (String) data;
                int offset = url.indexOf(MARK);
                if (offset >= 0) {
                    Map<String, String> extras = (Map<String, String>) RotationReflection.call(builder, "c");
                    extras.put(SOURCE, url.substring(offset + MARK.length()));
                }
            }
        } catch (Exception error) { warn("Image model", error); }
    }

    /** Strip local marker from disk cache key while retaining any trailing NAS salt. */
    public static String cacheKey(String key) {
        if (key == null) return null;
        int start = key.indexOf(MARK);
        if (start < 0) return key;
        int end = key.indexOf('&', start + MARK.length());
        if (end < 0) end = key.length();
        String[] marker = key.substring(start + MARK.length(), end).split(":", -1);
        if (marker.length != 3 || !KEY.matcher(marker[1]).matches()
                || !(marker[2].equals("90") || marker[2].equals("180") || marker[2].equals("270"))) return key;
        return key.substring(0, start) + key.substring(end);
    }

    /** Preserve all native Coil transforms/cache options; append the native xq6 rotation transformation. */
    @SuppressWarnings("unchecked")
    public static Object imageRequest(Object request) {
        try {
            Object data = field(request, "b").get(request);
            String url = data instanceof String ? (String) data : null;
            int offset = url == null ? -1 : url.indexOf(MARK);
            Map<?, ?> keyExtras = (Map<?, ?>) field(request, "f").get(request);
            Object source = keyExtras == null ? null : keyExtras.get(SOURCE);
            String encoded = offset >= 0 ? url.substring(offset + MARK.length())
                    : source instanceof String ? (String) source : null;
            if (encoded == null) return request;
            String[] marker = encoded.split(":", -1);
            if (marker.length != 3 || !marker[0].equals(GalleryMemory.accountKey())
                    || !KEY.matcher(marker[1]).matches()) return request;
            int angle = Integer.parseInt(marker[2]);
            if (angle != 90 && angle != 180 && angle != 270) return request;
            Object builder = Class.forName("bal").getMethod("a", Class.forName("bal")).invoke(null, request);
            if (offset >= 0) field(builder, "c").set(builder, url.substring(0, offset));
            Map<String, String> builderExtras = (Map<String, String>) RotationReflection.call(builder, "c");
            builderExtras.remove(SOURCE);
            builderExtras.put("ugphoto#local-rotation", marker[1] + ":" + angle);
            List<?> nativeTransforms = Collections.emptyList();
            Object onf = field(request, "v").get(request);
            if (onf != null) {
                Map<?, ?> extrasMap = (Map<?, ?>) field(onf, "a").get(onf);
                Object key = NativeSession.staticField("eal", "a");
                Object existing = extrasMap == null ? null : extrasMap.get(key);
                if (existing instanceof List) nativeTransforms = (List<?>) existing;
            }
            List<Object> transforms = new ArrayList<>(nativeTransforms);
            transforms.add(Class.forName("xq6").getConstructor(int.class, int.class).newInstance(angle, 1));
            Class.forName("eal").getMethod("b", Class.forName("x9l"), List.class).invoke(null, builder, transforms);
            return RotationReflection.call(builder, "a");
        } catch (Exception error) { warn("Image request", error); return request; }
    }

    public static void bindPreview(Object fragment) {
        try {
            Object parent = RotationReflection.call(fragment, "getParentFragment");
            if (parent == null || !parent.getClass().getName().equals("com.ugreen.modulescore.album.ui.preview.AlbumPreviewFragment")) return;
            Object photo = field(parent, "A").get(parent);
            Identity identity = identity(photo);
            if (identity == null) return;
            fragments.put(fragment, identity);
            previews.put(parent, identity);
            Object binding = RotationReflection.call(fragment, "r1");
            int saved = policy().angle(identity.key);
            for (Field candidate : RotationReflection.bindingFields(binding)) {
                Object view = candidate.get(binding);
                if (!(view instanceof View) || (!sub(view) && !view.getClass().getName().equals("com.ugreen.imagepreview.view.GifFrameLayout"))) continue;
                ViewEntry previous = views.get(view);
                int base = previous == null ? ((Number) RotationReflection.call(view, "getOrientation")).intValue() : previous.base;
                ViewEntry entry = new ViewEntry(identity, base);
                views.put(view, entry);
                applyView(view, entry, saved);
            }
        } catch (Exception error) { warn("Preview binding", error); }
    }

    public static void reloadView(Object view) {
        try {
            ViewEntry entry = views.get(view);
            if (entry == null) return;
            if (!entry.identity.account.equals(GalleryMemory.accountKey())) return;
            applyView(view, entry, policy().angle(entry.identity.key));
        } catch (Exception error) { warn("Preview reload", error); }
    }

    private static void applyView(Object view, ViewEntry entry, int saved) throws Exception {
        int base = entry.base < 0 ? 0 : entry.base;
        field(view, sub(view) ? "q" : "k").setInt(view, RotationPolicy.normalize(base + saved));
    }

    private static int identityAngle(Identity identity) throws Exception {
        int angle = policy().angle(identity.key);
        return angle == 0 || !identity.account.equals(GalleryMemory.accountKey()) ? 0 : angle;
    }

    private static int previewAngle(Object fragment) throws Exception {
        Identity identity = fragments.get(fragment);
        return identity == null ? 0 : identityAngle(identity);
    }

    private static int ownerAngle(Object owner) throws Exception {
        if (owner == null || !owner.getClass().getName().equals("com.ugreen.modulescore.album.ui.preview.AlbumPreviewFragment")) return 0;
        Identity identity = previews.get(owner);
        if (identity != null) return identityAngle(identity);
        identity = identity(field(owner, "A").get(owner));
        return identity == null ? 0 : policy().angle(identity.key);
    }

    private static Bitmap rotateBitmap(Bitmap bitmap, int angle) {
        if (bitmap == null || bitmap.isRecycled() || angle == 0) return bitmap;
        try {
            Matrix matrix = new Matrix();
            matrix.setRotate(angle);
            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        } catch (RuntimeException error) { warn("Transition bitmap", error); return bitmap; }
        catch (OutOfMemoryError error) { Log.w(TAG, "Transition bitmap skipped: OutOfMemoryError"); return bitmap; }
    }

    public static Bitmap transitionBitmap(Object owner, Object fragment, Bitmap bitmap) {
        try {
            return rotateBitmap(bitmap, fragments.containsKey(fragment) ? previewAngle(fragment) : ownerAngle(owner));
        } catch (Exception error) { warn("Transition selection", error); return bitmap; }
    }

    public static Integer[] previewSize(Object fragment, Integer[] size) {
        try {
            int angle = previewAngle(fragment);
            if (size != null && size.length == 2 && (angle == 90 || angle == 270)) return new Integer[]{size[1], size[0]};
        } catch (Exception error) { warn("Preview dimensions", error); }
        return size;
    }

    public static Bitmap transitionFile(Object owner, File file, int width, int height) {
        int angle = 0;
        try { angle = ownerAngle(owner); } catch (Exception error) { warn("Transition file identity", error); }
        try {
            boolean quarter = angle == 90 || angle == 270;
            Bitmap bitmap = (Bitmap) RotationReflection.call(owner, "ugphoto$original$b0", file, quarter ? height : width, quarter ? width : height);
            return rotateBitmap(bitmap, angle);
        } catch (Exception error) { warn("Native transition file", error); return null; }
    }

    public static void resetView(Object view) {
        String original = sub(view) ? "ugphoto$original$r" : "ugphoto$original$m";
        Field source = null;
        Integer raw = null;
        boolean invoked = false;
        try {
            ViewEntry entry = views.get(view);
            if (entry != null && entry.identity.account.equals(GalleryMemory.accountKey())) {
                source = field(view, sub(view) ? "r" : "v");
                raw = source.getInt(view);
                source.setInt(view, RotationPolicy.normalize(raw + policy().angle(entry.identity.key)));
            }
            invoked = true;
            RotationReflection.call(view, original);
        } catch (Exception error) { warn("Native reset", error); }
        finally {
            if (source != null && raw != null) try { source.setInt(view, raw); } catch (Exception error) { warn("Reset cleanup", error); }
            if (!invoked) try { RotationReflection.call(view, original); } catch (Exception error) { warn("Reset fallback", error); }
        }
    }

    /** 1.22.0 ImageFragment.I0() always rotates -90 degrees (CCW). */
    public static void rotate(Object fragment) {
        boolean invoked = false;
        try {
            Identity identity = fragments.get(fragment);
            if (identity == null) { bindPreview(fragment); identity = fragments.get(fragment); }
            Object binding = RotationReflection.call(fragment, "r1");
            List<Object> visible = new ArrayList<>(), animations = new ArrayList<>();
            for (Field candidate : RotationReflection.bindingFields(binding)) {
                Object view = candidate.get(binding);
                if (!(view instanceof View) || ((View) view).getVisibility() != View.VISIBLE || !views.containsKey(view)) continue;
                visible.add(view);
                animations.add(field(view, sub(view) ? "P1" : "R").get(view));
            }
            invoked = true;
            RotationReflection.call(fragment, "ugphoto$original$I0");
            boolean accepted = false;
            for (int i = 0; i < visible.size(); i++) {
                Object view = visible.get(i);
                Object after = field(view, sub(view) ? "P1" : "R").get(view);
                if (after != null && after != animations.get(i)) accepted = true;
            }
            if (!accepted || identity == null || !identity.account.equals(GalleryMemory.accountKey())) return;
            RotationPolicy policy = policy();
            if (!policy.save(identity.key, RotationPolicy.next(policy.angle(identity.key), -90))) {
                Toast.makeText(context(), "旋转方向保存失败，请重试", Toast.LENGTH_LONG).show();
                return;
            }
            refreshThumbnails(identity);
            Log.d(TAG, "Saved local display rotation");
        } catch (Exception error) { warn("Rotation", error); }
        finally {
            if (!invoked) try { RotationReflection.call(fragment, "ugphoto$original$I0"); } catch (Exception error) { warn("Rotation fallback", error); }
        }
    }

    private static void refreshThumbnails(Identity identity) {
        List<Object> matches = new ArrayList<>();
        synchronized (photos) {
            for (Map.Entry<Object, Identity> item : photos.entrySet())
                if (identity.key.equals(item.getValue().key)) matches.add(item.getKey());
        }
        for (Object photo : matches) try {
            Object version = RotationReflection.call(photo, "b");
            long old = ((Number) RotationReflection.call(version, "getValue")).longValue();
            RotationReflection.call(version, "j", Math.max(System.currentTimeMillis(), old + 1));
        } catch (Exception error) { warn("Thumbnail refresh", error); }
    }

    private static void warn(String stage, Exception error) {
        Log.w(TAG, stage + " skipped: " + error.getClass().getSimpleName());
    }
}
