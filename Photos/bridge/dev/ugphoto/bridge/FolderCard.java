package dev.ugphoto.bridge;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.Log;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import static dev.ugphoto.bridge.RotationReflection.call;
import static dev.ugphoto.bridge.RotationReflection.field;

/** Only timeline cells lack the normal grid's folder frame and label. */
public final class FolderCard {
    private static final String TAG = "UgPhotoCard";
    private static Object clipModifier;
    private final String name, count;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint number = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint();
    private final Paint badge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float width, height, inset, countWidth, countPadding;
    private String label;

    private FolderCard(String name, int count) {
        this.name = name == null ? "" : name;
        this.count = Integer.toString(count);
        text.setColor(0xffffffff);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        number.setColor(0xffffffff);
        number.setTextAlign(Paint.Align.RIGHT);
        badge.setColor(0x4d000000);
    }

    // Compose resolves the outline again when a cell changes size during a pinch.
    private static Object makeClip() throws Exception {
        Class<?> shape = Class.forName("eq20");
        Method rounded = Class.forName("dm00").getMethod("a", float.class);
        Method density = Class.forName("ikc").getMethod("getDensity");
        Object normal = rounded.invoke(null, 12f);
        Object adaptive = Proxy.newProxyInstance(shape.getClassLoader(), new Class<?>[]{shape}, (p, method, args) -> {
            if (method.getName().equals("a")) {
                long size = (long) args[0];
                float shortEdge = Math.min(Float.intBitsToFloat((int)(size >>> 32)), Float.intBitsToFloat((int)size));
                float dp = (float) density.invoke(args[2]);
                float radius = Math.min(12f, .15f * shortEdge / dp);
                return method.invoke(radius == 12f ? normal : rounded.invoke(null, radius), args);
            }
            if (method.getName().equals("hashCode")) return System.identityHashCode(p);
            if (method.getName().equals("equals")) return p == args[0];
            return "TimelineCorners";
        });
        return Class.forName("zn80").getMethod("v", Class.forName("yar"), shape)
                .invoke(null, NativeSession.staticField("uar", "a"), adaptive);
    }

    public static Object clip(Object modifier, Object headers) {
        if (!FolderTimeline.ownsGrid(headers)) return modifier;
        try {
            if (clipModifier == null) clipModifier = makeClip();
            Class<?> yar = Class.forName("yar");
            return yar.getMethod("s", yar).invoke(modifier, clipModifier);
        } catch (Exception e) {
            Log.w(TAG, "Clip skipped " + e.getClass().getSimpleName());
            return modifier;
        }
    }

    public static int icon(Object item, Object headers) throws Exception {
        if (!item.getClass().getName().equals("l7k") || !FolderTimeline.ownsGrid(headers)
                || Long.valueOf(0).equals(call(item, "n0"))) return 0;
        // gallery_file_cover_no / gallery_file_cover_yes, as in the standard grid.
        return (int) call(item, "w0") == 0 ? 0x7f100407 : 0x7f100408;
    }

    public static Object decorate(Object item, Object modifier, Object headers) {
        Object clipped = clip(modifier, headers);
        if (clipped == modifier || !item.getClass().getName().equals("l7k")) return clipped;
        try {
            if (Long.valueOf(0).equals(call(item, "n0"))) return modifier;
            FolderCard card = new FolderCard((String) call(item, "i0"), (int) call(item, "w0"));
            Class<?> yar = Class.forName("yar"), fn = Class.forName("fvi");
            Object unit = NativeSession.staticField("hl90", "a");
            Object draw = Proxy.newProxyInstance(fn.getClassLoader(), new Class<?>[]{fn}, (proxy, method, args) -> {
                if (method.getName().equals("invoke")) {
                    call(args[0], "a"); // drawContent: keep the native cover or the empty-folder icon
                    try { card.caption(args[0]); }
                    catch (Exception e) { Log.w(TAG, "Caption skipped " + e.getClass().getSimpleName()); }
                    return unit;
                }
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                if (method.getName().equals("equals")) return proxy == args[0];
                return "FolderCaption";
            });
            return Class.forName("tq4").getMethod("t", yar, fn).invoke(null, clipped, draw);
        } catch (Exception e) {
            Log.w(TAG, "Frame skipped " + e.getClass().getSimpleName());
            return modifier;
        }
    }

    private void caption(Object scope) throws Exception {
        long size = (Long) call(scope, "h");
        float w = Float.intBitsToFloat((int)(size >>> 32)), h = Float.intBitsToFloat((int)size);
        if (w <= 0 || h <= 0) return;
        Object wrapper = call(call(scope, "J0"), "w");
        Canvas canvas = (Canvas) field(wrapper, "a").get(wrapper);
        if (width != w || height != h) {
            float dp = (float) call(scope, "getDensity");
            float shortEdge = Math.min(w, h);
            float sizePx = Math.min(13f * dp, shortEdge * .2f);
            text.setTextSize(sizePx);
            text.setShadowLayer(dp, 0, dp * .5f, 0x52000000);
            inset = Math.min(8f * dp, w * .1f);
            float gap = Math.min(6f * dp, w * .06f);
            float room = w - 2 * inset - gap;
            number.setTextSize(sizePx * .88f);
            float needed = number.measureText(count);
            if (needed > room * .6f) number.setTextSize(number.getTextSize() * room * .6f / needed);
            countWidth = number.measureText(count);
            // Dense year tiles and large counts need the space for the actual label.
            countPadding = shortEdge >= 80f * dp && room - countWidth >= 3f * sizePx
                    ? Math.max(5f * dp, (20f * dp - countWidth) / 2f) : 0;
            label = TextUtils.ellipsize(name, text, room - countWidth - 2 * countPadding,
                    TextUtils.TruncateAt.END).toString();
            shade.setShader(new LinearGradient(0, h - sizePx * 3.4f, 0, h,
                    0x00000000, 0xc0000000, Shader.TileMode.CLAMP));
            width = w;
            height = h;
        }
        canvas.drawRect(0, h - text.getTextSize() * 3.4f, w, h, shade);
        float baseline = h - text.getTextSize() * .8f;
        canvas.drawText(label, inset, baseline, text);
        if (countPadding > 0) {
            float middle = baseline - .35f * number.getTextSize();
            float radius = .8f * number.getTextSize();
            canvas.drawRoundRect(w - inset - countWidth - 2 * countPadding, middle - radius,
                    w - inset, middle + radius, radius, radius, badge);
        }
        canvas.drawText(count, w - inset - countPadding, baseline, number);
    }
}
