package dev.ugphoto.bridge;

import android.app.Activity;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Region;
import android.graphics.Shader;
import android.os.Build;
import android.util.Log;
import java.lang.reflect.Proxy;
import static dev.ugphoto.bridge.RotationReflection.call;
import static dev.ugphoto.bridge.RotationReflection.field;

/** The pager ends above the bar. Let its lower edge tint the capsule without covering the last row. */
final class HomeGlass {
    static final float CORNER_DP = 50f;
    private final float density;
    private final boolean dark;
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint layer = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint highlight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outline = new Path();
    private float width, height, radius;
    private boolean reported;

    HomeGlass(Activity activity) {
        density = activity.getResources().getDisplayMetrics().density;
        MiuixTheme theme = MiuixTheme.of(activity);
        dark = theme.dark;
        // MIUIX GlassShadows.Float uses 24 source pixels at 3x density, without a vertical offset.
        shadow.setColor(theme.surface);
        shadow.setShadowLayer(8f * density, 0, 0, 0x0d000000);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, .75f * density));
        if (Build.VERSION.SDK_INT >= 29) {
            layer.setColor(dark ? 0x66565656 : 0x99ffffff);
            layer.setBlendMode(dark ? BlendMode.LUMINOSITY : BlendMode.SOFT_LIGHT);
            highlight.setColor(dark ? 0x993f3f3f : 0x66ffffff);
            highlight.setBlendMode(dark ? BlendMode.OVERLAY : BlendMode.HARD_LIGHT);
        } else {
            layer.setColor(theme.surface);
            layer.setAlpha(54);
        }
    }

    static Object wrap(Object modifier, Activity activity) {
        try {
            HomeGlass glass = new HomeGlass(activity);
            Class<?> fn = Class.forName("fvi");
            Object unit = NativeSession.staticField("hl90", "a");
            Object draw = Proxy.newProxyInstance(fn.getClassLoader(), new Class<?>[]{fn}, (proxy, method, args) -> {
                if (method.getName().equals("invoke")) {
                    try { glass.draw(args[0]); }
                    catch (Exception e) { Log.w("UgPhotoBar", "Glass fallback: " + e.getClass().getSimpleName()); }
                    return unit;
                }
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                if (method.getName().equals("equals")) return proxy == args[0];
                return "GalleryGlass";
            });
            return Class.forName("tq4").getMethod("r", Class.forName("yar"), fn).invoke(null, modifier, draw);
        } catch (Exception e) {
            Log.w("UgPhotoBar", "Glass modifier: " + e.getClass().getSimpleName());
            return modifier;
        }
    }

    private void draw(Object scope) throws Exception {
        Object wrapper = call(call(scope, "J0"), "w");
        Canvas canvas = (Canvas) field(wrapper, "a").get(wrapper);
        long size = (Long) call(scope, "h");
        float w = Float.intBitsToFloat((int)(size >>> 32));
        float h = Float.intBitsToFloat((int)size);
        if (w <= 0 || h <= 0) return;
        paint(canvas, w, h, CORNER_DP);
    }

    Path paint(Canvas canvas, float w, float h, float cornerDp) {
        if (w != width || h != height) {
            radius = Math.min(Math.min(w, h) / 2f, cornerDp * density);
            outline.rewind();
            outline.addRoundRect(0, 0, w, h, radius, radius, Path.Direction.CW);
            // Keep the thin edge readable against both the gallery surface and a photo.
            rim.setShader(new LinearGradient(0, 0, 0, h,
                    dark ? 0x47ffffff : 0xccffffff, dark ? 0x14ffffff : 0x1a000000, Shader.TileMode.CLAMP));
            width = w;
            height = h;
        }
        int save = canvas.save();
        try {
            if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(outline);
            else canvas.clipPath(outline, Region.Op.DIFFERENCE);
            canvas.drawRoundRect(0, 0, w, h, radius, radius, shadow);
        } finally { canvas.restoreToCount(save); }

        // Adapt MIUIX PuredThinGlass to the actual backdrop, before native text and icons.
        canvas.drawPath(outline, layer);
        if (Build.VERSION.SDK_INT >= 29) canvas.drawPath(outline, highlight);
        canvas.drawPath(outline, rim);
        if (!reported) {
            reported = true;
            Log.i("UgPhotoBar", "Glass surface dp=" + Math.round(w/density) + "x" + Math.round(h/density));
        }
        return outline;
    }
}
