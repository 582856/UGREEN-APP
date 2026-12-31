package zephyr.ugmanga;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.util.Pair;
import android.view.WindowMetrics;
import android.widget.FrameLayout;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

public final class MangaDetailActivity extends Activity {
    private static final String EXT = "androidx.window.extensions.";
    private static final String EMBED = EXT + "embedding.";
    private static final String READER = "com.ugreen.modulescore.manga.MangaReaderActivity";
    private static final String LAYOUT = "manga-tablet-layout";
    private static final String RATIO = "shelf_ratio";
    private static final float MIN = .35f, MAX = .65f;
    FrameLayout content;

    void rememberWidth(FrameLayout shelf) {
        if (isFinishing() || !shelf.isShown() || !content.isShown()) return;
        int[] left = new int[2], right = new int[2];
        shelf.getLocationOnScreen(left);
        content.getLocationOnScreen(right);
        int gap = right[0] - left[0] - shelf.getWidth();
        int width = shelf.getWidth() + gap + content.getWidth();
        // Ignore stacked, transitioning or fullscreen windows.
        if (gap < 0 || gap > 20 * getResources().getDisplayMetrics().density
                || width <= content.getHeight() || shelf.getHeight() != content.getHeight()) return;
        float ratio = (shelf.getWidth() + gap * .5f) / width;
        if (ratio < MIN-.01f || ratio > MAX+.01f) return;
        android.content.SharedPreferences prefs = getSharedPreferences(LAYOUT, MODE_PRIVATE);
        if (Math.abs(prefs.getFloat(RATIO, .5f) - ratio) > .001f) {
            prefs.edit().putFloat(RATIO, Math.max(MIN, Math.min(MAX, ratio))).apply();
        }
    }

    // DividerAttributes is optional even on devices that support activity embedding.
    private static void addDivider(Class<?> builder, Object rule, Activity shelf) {
        try {
            Class<?> divider = Class.forName(EMBED + "DividerAttributes");
            Class<?> db = Class.forName(EMBED + "DividerAttributes$Builder");
            Object bar = db.getConstructor(int.class).newInstance(
                    divider.getField("DIVIDER_TYPE_DRAGGABLE").getInt(null));
            db.getMethod("setPrimaryMinRatio", float.class).invoke(bar, MIN);
            db.getMethod("setPrimaryMaxRatio", float.class).invoke(bar, MAX);
            db.getMethod("setWidthDp", int.class).invoke(bar, 6);
            boolean dark = (shelf.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            db.getMethod("setDividerColor", int.class).invoke(bar, dark ? 0xff34363b : 0xffe0e3e8);
            Class<?> ab = Class.forName(EMBED + "SplitAttributes$Builder");
            Object attributes = ab.getConstructor().newInstance();
            float ratio = shelf.getSharedPreferences(LAYOUT, MODE_PRIVATE).getFloat(RATIO, .5f);
            Object split = Class.forName(EMBED + "SplitAttributes$SplitType$RatioSplitType")
                    .getConstructor(float.class).newInstance(ratio);
            ab.getMethod("setSplitType", Class.forName(EMBED + "SplitAttributes$SplitType")).invoke(attributes, split);
            ab.getMethod("setLayoutDirection", int.class).invoke(attributes, 0);
            ab.getMethod("setDividerAttributes", divider).invoke(attributes, db.getMethod("build").invoke(bar));
            builder.getMethod("setDefaultSplitAttributes", Class.forName(EMBED + "SplitAttributes"))
                    .invoke(rule, ab.getMethod("build").invoke(attributes));
            Log.i("UgMangaSplit", "draggable divider enabled");
        } catch (ReflectiveOperationException | LinkageError e) {
            Log.i("UgMangaSplit", "fixed divider: " + e.getClass().getSimpleName());
        }
    }

    // The vendor window extension is an optional shared library in the original APK.
    static void configure(Activity shelf) throws Exception {
        Object provider = Class.forName(EXT + "WindowExtensionsProvider").getMethod("getWindowExtensions").invoke(null);
        Object component = Class.forName(EXT + "WindowExtensions").getMethod("getActivityEmbeddingComponent").invoke(provider);
        String source = shelf.getClass().getName();
        int minimum = Math.round(840 * shelf.getResources().getDisplayMetrics().density);
        Predicate<Pair<Activity,Activity>> pair = p -> source.equals(p.first.getClass().getName())
                && p.second instanceof MangaDetailActivity;
        Predicate<Pair<Activity,Intent>> launch = p -> source.equals(p.first.getClass().getName())
                && p.second.getComponent() != null && MangaDetailActivity.class.getName().equals(p.second.getComponent().getClassName());
        Predicate<WindowMetrics> landscape = metrics -> {
            Rect bounds = metrics.getBounds();
            return bounds.width() >= minimum && bounds.width() > bounds.height();
        };
        Class<?> builder = Class.forName(EMBED + "SplitPairRule$Builder");
        Object rule = builder.getConstructor(Predicate.class, Predicate.class, Predicate.class).newInstance(pair, launch, landscape);
        builder.getMethod("setSplitRatio", float.class).invoke(rule, .5f);
        builder.getMethod("setLayoutDirection", int.class).invoke(rule, 0);
        addDivider(builder, rule, shelf);
        builder.getMethod("setShouldFinishSecondaryWithPrimary", boolean.class).invoke(rule, true);
        builder.getMethod("setShouldFinishPrimaryWithSecondary", boolean.class).invoke(rule, false);
        Set<Object> rules = new HashSet<>();
        rules.add(builder.getMethod("build").invoke(rule));
        Predicate<Activity> reader = a -> READER.equals(a.getClass().getName());
        Predicate<Intent> read = i -> i.getComponent() != null && READER.equals(i.getComponent().getClassName());
        Class<?> expand = Class.forName(EMBED + "ActivityRule$Builder");
        Object full = expand.getConstructor(Predicate.class, Predicate.class).newInstance(reader, read);
        expand.getMethod("setShouldAlwaysExpand", boolean.class).invoke(full, true);
        rules.add(expand.getMethod("build").invoke(full));
        Class.forName(EMBED + "ActivityEmbeddingComponent").getMethod("setEmbeddingRules", Set.class).invoke(component, rules);
    }

    @Override protected void onCreate(Bundle saved) {
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(saved);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setNavigationBarContrastEnforced(false);
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        content = new FrameLayout(this);
        content.setBackgroundColor(dark ? 0xff141414 : 0xfff8f9fc);
        setContentView(content);
        if (!MangaSplit.bind(this)) { finish(); return; }
        if (Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::onBackPressed);
    }

    @Override public void onBackPressed() {
        if (!MangaSplit.closeDetail(this)) finish();
    }
}
