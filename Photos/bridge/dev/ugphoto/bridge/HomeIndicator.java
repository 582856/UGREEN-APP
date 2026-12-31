package dev.ugphoto.bridge;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.Log;
import android.view.View;
import android.view.animation.PathInterpolator;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.WeakHashMap;

/** Draw the active tab behind the four original icon/label slots without replacing their click targets. */
final class HomeIndicator {
    private static final WeakHashMap<Activity, HomeIndicator> bars = new WeakHashMap<>();
    private final Object state;
    private final Method read, write;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ValueAnimator animation;
    private int selected;

    private HomeIndicator(int initial) throws Exception {
        selected = initial;
        state = NativeSession.callStatic("androidx.compose.runtime.e", "f", (float) initial);
        read = Class.forName("uq40").getMethod("getValue");
        write = Class.forName("e0u").getMethod("setValue", Object.class);
    }

    private void select(int index) throws Exception {
        if (selected == index) return;
        if (animation != null) animation.cancel();
        selected = index;
        animation = ValueAnimator.ofFloat((float) read.invoke(state), index);
        animation.setDuration(260);
        animation.setInterpolator(new PathInterpolator(.25f, .1f, .2f, 1f));
        animation.addUpdateListener(value -> {
            try { write.invoke(state, value.getAnimatedValue()); }
            catch (Exception e) { value.cancel(); }
        });
        animation.start();
    }

    private void draw(Object scope, boolean rtl) throws Exception {
        float index = (Float) read.invoke(state);
        long size = (Long) RotationReflection.call(scope, "h");
        float width = Float.intBitsToFloat((int)(size >>> 32));
        float height = Float.intBitsToFloat((int) size);
        if (width <= 0 || height <= 0) return;
        float density = (Float) RotationReflection.call(scope, "getDensity");
        float slot = width / 4f;
        float center = slot * (.5f + (rtl ? 3f - index : index));
        float half = Math.max(0, slot / 2 - density * 4);
        float inset = Math.min(4f * density, height / 4);
        Object wrapper = RotationReflection.call(RotationReflection.call(scope, "J0"), "w");
        Canvas canvas = (Canvas) RotationReflection.field(wrapper, "a").get(wrapper);
        canvas.drawRoundRect(center - half, inset, center + half, height - inset,
                height / 2, height / 2, paint);
    }

    static Object attach(Activity host, Object original, int selected) {
        if (host == null || selected < 0 || selected > 3) return original;
        try {
            HomeIndicator bar = bars.get(host);
            if (bar == null) {
                bar = new HomeIndicator(selected);
                bars.put(host, bar);
            }
            bar.paint.setColor(MiuixTheme.of(host).dark ? 0x40277af7 : 0x1e3482ff);
            bar.select(selected);
            final HomeIndicator indicator = bar;
            boolean rtl = host.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            Class<?> fn = Class.forName("fvi");
            Object unit = NativeSession.staticField("hl90", "a");
            Object draw = Proxy.newProxyInstance(fn.getClassLoader(), new Class<?>[]{fn}, (proxy, method, args) -> {
                if (method.getName().equals("invoke")) {
                    try { indicator.draw(args[0], rtl); }
                    catch (Exception e) { Log.w("UgPhotoBar", "Indicator unavailable"); }
                    return unit;
                }
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                if (method.getName().equals("equals")) return proxy == args[0];
                return "HomeIndicator";
            });
            return Class.forName("tq4").getMethod("r", Class.forName("yar"), fn).invoke(null, original, draw);
        } catch (Exception e) {
            Log.w("UgPhotoBar", "Tab indicator unavailable");
            return original;
        }
    }
}
