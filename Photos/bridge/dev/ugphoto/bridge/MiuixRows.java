package dev.ugphoto.bridge;

import android.content.Context;
import android.util.Log;

/** Apply the MIUIX card surface before the original settings click and accessibility modifiers. */
public final class MiuixRows {
    private static Object lightCard, darkCard;

    private static MiuixTheme palette(Object composer) throws Exception {
        return MiuixTheme.of((Context) ToolbarCustomization.localField(composer,
                "androidx.compose.ui.platform.AndroidCompositionLocals_androidKt", "b"));
    }

    private static Object background(Object modifier, Object shape, int color) throws Exception {
        Class<?> yar = Class.forName("yar"), eq20 = Class.forName("eq20");
        return Class.forName("moc0").getMethod("T", yar, long.class, eq20)
                .invoke(null, modifier, ((long) color) << 32, shape);
    }

    public static Object page(Object original, Object composer) {
        try {
            return background(original, NativeSession.staticField("y8w", "o"), palette(composer).background);
        } catch (Exception e) {
            Log.w("UgPhotoSettings", "Settings background unavailable");
            return original;
        }
    }

    public static Object card(Object original, Object composer) {
        try {
            MiuixTheme palette = palette(composer);
            Class<?> yar = Class.forName("yar");
            Object surface = palette.dark ? darkCard : lightCard;
            if (surface == null) {
                Object shape = Class.forName("dm00").getMethod("a", float.class).invoke(null, 16f);
                Object inset = Class.forName("b8a0").getMethod("J", yar, float.class, float.class)
                        .invoke(null, NativeSession.staticField("uar", "a"), 12f, 3f);
                Object clip = Class.forName("zn80").getMethod("v", yar, Class.forName("eq20"))
                        .invoke(null, inset, shape);
                surface = background(clip, shape, palette.surface);
                if (palette.dark) darkCard = surface;
                else lightCard = surface;
            }
            return yar.getMethod("s", yar).invoke(surface, original);
        } catch (Exception e) {
            Log.w("UgPhotoSettings", "Settings card unavailable");
            return original;
        }
    }
}
