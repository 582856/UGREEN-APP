package zephyr.ugmanga;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import java.lang.reflect.Proxy;
import java.util.Map;
import org.json.JSONObject;

public final class MangaSplit implements Application.ActivityLifecycleCallbacks {
    private static final String TAG = "UgMangaSplit";
    private static final String ANDROID = "io.flutter.embedding.android.";
    private static MangaSplit instance;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Activity host;
    private FrameLayout root;
    private Pane primary, extra, right;
    private View divider;
    private boolean active, failed, showing;
    private MangaDetailActivity page;
    private boolean embedding, opening, hostActive, pageActive;
    private Pane displayed;
    private MangaDock dock;
    private MangaReaderRail readerRail;
    private Pane dockPane;
    private boolean tablet;
    private ImageView shelfFrame, detailFrame;

    // Keep the last rendered frame in the original window while Flutter switches surfaces.
    static ImageView hold(FrameLayout container, View view) {
        if (!(view instanceof ViewGroup) || !view.isShown()) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i=0; i<group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (!(child instanceof TextureView) || !((TextureView) child).isAvailable()) continue;
            int w = child.getWidth(), h = child.getHeight();
            if (w < 2 || h < 2) continue;
            Bitmap frame;
            try {
                TextureView surface = (TextureView) child;
                frame = w <= h ? surface.getBitmap() : surface.getBitmap(w/2,h/2);
            }
            catch (RuntimeException e) { return null; }
            if (frame == null) return null;
            ImageView image = new ImageView(container.getContext());
            image.setScaleType(ImageView.ScaleType.FIT_XY);
            image.setImageBitmap(frame);
            image.layout(0, 0, w, h);
            container.getOverlay().add(image);
            image.setTag(container);
            image.postDelayed(() -> drop(image), 1200);
            return image;
        }
        return null;
    }

    static void drop(ImageView image) {
        if (image == null || image.getTag() == null) return;
        image.animate().cancel();
        ((FrameLayout) image.getTag()).getOverlay().remove(image);
        image.setTag(null);
        image.setImageDrawable(null);
    }

    private static void fade(ImageView image, int delay, int duration) {
        if (image == null || image.getTag() == null) return;
        image.animate().cancel();
        image.animate().setStartDelay(delay).alpha(0).setDuration(duration)
                .withEndAction(() -> drop(image)).start();
    }

    private void holdDetail() {
        if (page == null || right == null) return;
        drop(detailFrame);
        detailFrame = hold(page.content, right.view);
    }

    static void register(Application app) {
        if (instance == null) {
            instance = new MangaSplit();
            app.registerActivityLifecycleCallbacks(instance);
        }
    }

    private static Object field(Object object, String name) throws Exception {
        return object.getClass().getField(name).get(object);
    }

    private static Object call(Object target, String name) throws Exception {
        return target.getClass().getMethod(name).invoke(target);
    }

    private static void warn(String where, Exception e) {
        Throwable cause = e.getCause() == null ? e : e.getCause();
        Log.w(TAG, where + " " + cause.getClass().getSimpleName());
    }

    private final class Pane implements Runnable, View.OnTouchListener {
        Object engine, messenger;
        View view;
        boolean home, detail, popping;
        int generation, tab;
        float downX, downY;
        boolean moving;
        Object scrollChannel;
        Map<?,?> nodes;
        final float[] savedY = new float[2], savedMax = new float[2];
        float gridHeight;
        int savedWidth, restoreId;

        void trackShelf() {
            if (!tablet) return;
            try {
                // Only this Flutter engine needs scroll metrics. Android settings stay unchanged.
                java.lang.reflect.Field bridge = Class.forName(ANDROID + "FlutterView").getDeclaredField("accessibilityBridge");
                bridge.setAccessible(true);
                nodes = (Map<?,?>) field(bridge.get(view), "g");
                scrollChannel = call(engine, "getAccessibilityChannel");
                call(scrollChannel, "onAndroidAccessibilityEnabled");
            } catch (Exception e) { nodes = null; warn("shelf metrics", e); }
        }

        Object[] viewports() throws Exception {
            Object[] result = new Object[2];
            // Flutter 41461: d = actions, l/m = offset/extent, N/P = top/bottom.
            // The collapsible header owns the outer viewport; the book grid scrolls inside it.
            for (Object node : nodes.values()) {
                int actions = (int) field(node, "d");
                if ((actions & 12) != 0 || (actions & 8388608) == 0) continue;
                if (!Float.isFinite((float) field(node, "l"))) continue;
                // Only the outer scrollable advertises SCROLL_UP / SCROLL_DOWN.
                result[(actions & 48) != 0 ? 0 : 1] = node;
            }
            return result;
        }

        void rememberScroll() {
            if (nodes == null) return;
            try {
                Object[] list = viewports();
                for (int i=0; i<2; i++) {
                    savedY[i] = list[i] == null ? 0 : Math.max(0, (float) field(list[i], "l"));
                    savedMax[i] = list[i] == null ? 0 : (float) field(list[i], "m");
                }
                gridHeight = list[1] == null ? 0 : viewportHeight(list[1]);
                savedWidth = list[0] == null ? 0 : view.getWidth();
            } catch (Exception e) { savedWidth = 0; warn("shelf offset", e); }
        }

        float viewportHeight(Object node) throws Exception {
            return (float) field(node, "P") - (float) field(node, "N");
        }

        boolean alignShelf(Pane source) throws Exception {
            Object[] list = viewports();
            if (list[0] == null) return false;
            for (int i=0; i<2; i++) {
                Object node = list[i];
                if (node == null) return source.savedY[i] == 0;
                float y = source.savedY[i];
                float max = (float) field(node, "m");
                if (source.savedWidth != view.getWidth()) {
                    if (source.savedMax[i] > 0 && Float.isFinite(max) && Float.isFinite(source.savedMax[i]))
                        y *= max / source.savedMax[i];
                } else if (i == 1 && y > 0) {
                    // The toolbar may be collapsed in only one engine. Anchor the grid to its bottom.
                    y += source.gridHeight - viewportHeight(node);
                }
                y = Math.max(0, Math.min(y, max));
                if (Math.abs((float) field(node, "l") - y) < .5f) continue;
                Class<?> action = Class.forName("sm");
                Object jump = action.getField("SCROLL_TO_OFFSET").get(null);
                scrollChannel.getClass().getMethod("dispatchSemanticsAction", int.class, action, Object.class)
                        .invoke(scrollChannel, field(node, "b"), jump, new double[]{0, y});
                // The outer jump changes the grid's viewport on the next Flutter frame.
                return false;
            }
            return true;
        }

        void follow(Pane source) {
            if (nodes == null || source.savedWidth == 0 || source.tab != tab) return;
            int id = ++restoreId;
            main.post(new Runnable() {
                int attempts, stable;
                @Override public void run() {
                    if (id != restoreId || !active || right != source || !showing || ++attempts > 36) return;
                    try {
                        stable = home && !detail && !popping && alignShelf(source) ? stable+1 : 0;
                        if (stable < 4) main.postDelayed(this, 28);
                    } catch (Exception e) { warn("align", e); }
                }
            });
        }

        void check() {
            main.removeCallbacks(this);
            main.postDelayed(this, 45);
            main.postDelayed(this, 380);
            main.postDelayed(this, 900);
        }

        @Override public boolean onTouch(View v, MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                ++restoreId;
                downX = event.getX();
                downY = event.getY();
                moving = false;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE && !moving
                    && Math.hypot(event.getX()-downX,event.getY()-downY) >= 10*density()) {
                moving = true;
                if (this != right) drop(shelfFrame);
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                if (!moving && home && this != right && (page != null || wide() || showing)) rememberScroll();
                if (embedding && !moving && Math.hypot(event.getX()-downX,event.getY()-downY) < 10*density()
                        && event.getEventTime()-event.getDownTime() < 450) {
                    if (home && this != right && (page != null || wide())) {
                        drop(shelfFrame);
                        ImageView frame = shelfFrame = hold(root, view);
                        root.postDelayed(() -> {
                            if (frame == shelfFrame && !opening && right != this) drop(frame);
                        }, 115);
                    } else if (this == right && event.getX() < 72*density() && event.getY() < 110*density()) {
                        holdDetail();
                    }
                }
                check();
            }
            return false;
        }

        @Override public void run() {
            if (!active || failed || (this != primary && this != extra) || host.isFinishing()) return;
            try {
                final int request = ++generation;
                Object channel = field(messenger, "d");
                Class<?> callback = Class.forName("qxi");
                Object proxy = Proxy.newProxyInstance(callback.getClassLoader(), new Class<?>[]{callback}, (p,m,args) -> {
                    if (m.getName().equals("invoke")) {
                        if (request == generation && active && (this == primary || this == extra)) {
                            String tag = (String) args[0];
                            update(tag.contains("ug_comic"), tag.contains("UgComicDetailPage"));
                        }
                        return Class.forName("kotlin.Unit").getField("INSTANCE").get(null);
                    }
                    if (m.getName().equals("hashCode")) return System.identityHashCode(p);
                    if (m.getName().equals("equals")) return p == args[0];
                    return "MangaRoute";
                });
                channel.getClass().getMethod("c", callback).invoke(channel, proxy);
            } catch (Exception e) { warn("route", e); }
        }

        void update(boolean shelf, boolean book) {
            boolean entered = book && !detail;
            home = shelf;
            detail = book;
            if (!book) popping = false;
            try {
                if (right == null && this == primary && book && wide()) {
                    if (extra == null) createShelf();
                    else lifecycle("appIsResumed");
                    right = primary;
                    extra.check();
                } else if (this == right && shelf) {
                    right = null;
                    lifecycle("appIsInactive");
                    lifecycle("appIsPaused");
                } else if (right != null && right != this && entered && !popping && (page != null || wide())) {
                    Pane old = right;
                    holdDetail();
                    old.popping = true;
                    old.pop();
                    right = this;
                    Log.i(TAG, "change book");
                }
                layout();
                syncDock();
            } catch (Exception e) { fallback(e); }
        }

        void pop() throws Exception {
            call(call(engine, "getNavigationChannel"), "popRoute");
            check();
        }
    }

    // FlutterFragment receives both the activity back event and AndroidX back gestures.
    public static boolean back(Object fragment) {
        MangaSplit s = instance;
        if (s == null || !s.active || s.primary == null) return false;
        try {
            if (call(fragment, "getView") != s.primary.view) return false;
            if (s.right == null) {
                s.primary.check();
                return false;
            }
            s.holdDetail();
            s.right.pop();
            Log.i(TAG, "back");
            return true;
        } catch (Exception e) { warn("back", e); return false; }
    }

    static boolean bind(MangaDetailActivity a) {
        MangaSplit s = instance;
        if (s == null || !s.opening || s.right == null || s.host.isFinishing()) return false;
        s.page = a;
        s.opening = false;
        s.layout();
        s.syncDock();
        a.content.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (s.page == a && r-l != or-ol) s.saveRatioAfterResize();
        });
        a.content.postDelayed(() -> {
            if (s.page != a) return;
            int w = a.content.getWidth(), h = a.content.getHeight();
            Log.i(TAG, "activity panes " + s.root.getWidth() + "+" + w + " height=" + h);
            if (w > h && w >= 840 * s.density() && w == s.root.getWidth()) {
                s.embedding = false;
                s.unbind();
                s.layout();
                s.syncDock();
            }
        }, 750);
        return true;
    }

    static boolean closeDetail(MangaDetailActivity activity) {
        MangaSplit s = instance;
        if (s == null || s.page != activity || s.right == null) return false;
        try { s.holdDetail(); s.right.pop(); return true; }
        catch (Exception e) { warn("detail back", e); return false; }
    }

    private static void move(View v, FrameLayout destination) {
        if (v.getParent() == destination) return;
        v.animate().cancel();
        v.setTranslationX(0);
        v.setAlpha(1);
        if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
        destination.addView(v, new FrameLayout.LayoutParams(-1, -1));
        applyInsets(v);
        v.requestApplyInsets();
    }

    private void unbind() {
        MangaDetailActivity previous = page;
        main.removeCallbacks(saveRatio);
        if (previous != null && active) previous.rememberWidth(root);
        page = null;
        opening = pageActive = false;
        active = hostActive;
        displayed = null;
        if (previous != null) {
            if (hostActive && right == null && primary != null) {
                drop(shelfFrame);
                shelfFrame = hold(root, primary.view.getParent() == root ? primary.view : extra.view);
                fade(shelfFrame, 255, 160);
            }
            detailFrame = null;
            move(extra.view, root);
            move(primary.view, root);
            if (!previous.isFinishing()) previous.finish();
        }
    }

    private void enter(View view, boolean detail, boolean opening) {
        view.animate().cancel();
        view.setTranslationX((detail ? (opening ? 84 : 48) : -24) * density());
        view.setAlpha(detail ? .25f : .65f);
        view.animate().setStartDelay(detail && page != null && !opening ? 190 : 0)
                .alpha(1f).translationX(0).setDuration(opening ? 320 : 250)
                .setInterpolator(new DecelerateInterpolator(1.6f)).start();
    }

    @SuppressWarnings("unchecked")
    private void createShelf() throws Exception {
        Class<?> manager = Class.forName("b5i");
        Class<?> activity = Class.forName("androidx.fragment.app.FragmentActivity");
        Class<?> bridge = Class.forName("k890");
        Class<?> engine = Class.forName("io.flutter.embedding.engine.FlutterEngine");
        Class<?> texture = Class.forName(ANDROID + "FlutterTextureView");
        Class<?> flutter = Class.forName(ANDROID + "FlutterView");
        Object group = call(manager.getField("d").get(null), "x");
        String engineId = "ug_comic_" + System.nanoTime();
        JSONObject options = new JSONObject((Map<?,?>) bridge.getMethod("d", String.class, activity)
                .invoke(null, "ug_comic", host));
        options.put("isInit", true).put("routeReplace", false);
        extra = new Pane();
        extra.engine = manager.getMethod("a", manager, Context.class, String.class, String.class)
                .invoke(null, group, host.getApplicationContext(), engineId, "ug_comic?" + options);
        Object binary = call(call(extra.engine, "getDartExecutor"), "getBinaryMessenger");
        extra.messenger = Class.forName("mfu").getConstructor(activity,
                Class.forName("io.flutter.plugin.common.BinaryMessenger")).newInstance(host, binary);
        ((Map<String,Object>) field(group, "c")).put(engineId, extra.messenger);
        extra.view = (View) flutter.getConstructor(Context.class, texture)
                .newInstance(host, texture.getConstructor(Context.class).newInstance(host));
        flutter.getMethod("attachToFlutterEngine", engine).invoke(extra.view, extra.engine);
        extra.trackShelf();
        extra.view.setOnTouchListener(extra);
        extra.view.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> applyInsets(v));
        extra.view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        root.addView(extra.view, 0, new FrameLayout.LayoutParams(root.getWidth()/2, -1, Gravity.LEFT));
        if (dock != null && embedding) dock.prepareShelf(extra.view);
        // A FlutterView attached after first draw misses the window's initial inset dispatch.
        applyInsets(extra.view);
        extra.view.requestApplyInsets();
        divider = new View(host);
        divider.setBackgroundColor(0x30808080);
        divider.setVisibility(View.GONE);
        root.addView(divider, new FrameLayout.LayoutParams(Math.max(1, Math.round(density())), -1, Gravity.CENTER_HORIZONTAL));
        lifecycle("appIsResumed");
        Log.i(TAG, "shelf attached");
    }

    private void lifecycle(String state) {
        if (extra == null || extra.engine == null) return;
        try { call(call(extra.engine, "getLifecycleChannel"), state); }
        catch (Exception e) { warn(state, e); }
    }

    private float density() { return root.getResources().getDisplayMetrics().density; }
    private boolean wide() {
        return tablet && root.getWidth() > root.getHeight() && root.getWidth() >= 840 * density();
    }

    private void syncDock() {
        if (dock == null || root == null || opening) return;
        // On cold start the second engine reports its shelf after the first detail route.
        // Keep the visible dock bound until the two windows can take over together.
        if (embedding && !showing && right == primary && extra != null && !extra.home && wide()) return;
        Pane shelf = showing ? (right == primary ? extra : primary) : (right == null ? primary : null);
        if (shelf != null && !shelf.home && !shelf.popping) shelf = null;
        if (dockPane != null) dockPane.tab = dock.current();
        dockPane = shelf;
        int width = showing && page == null ? root.getWidth()/2 : ViewGroup.LayoutParams.MATCH_PARENT;
        dock.bind(shelf == null ? null : shelf.view, shelf == null ? 0 : shelf.tab, width);
    }

    private static void applyInsets(View view) {
        WindowInsets insets = view.getRootWindowInsets();
        if (insets != null) view.dispatchApplyWindowInsets(insets);
    }

    private static void place(View v, int width, int edge, boolean visible) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        if (lp.width != width || lp.gravity != edge) {
            lp.width = width;
            lp.gravity = edge;
            v.setLayoutParams(lp);
        }
        v.setImportantForAccessibility(visible ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO :
                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        boolean entering = visible && v.getVisibility() != View.VISIBLE;
        v.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        if (entering) {
            applyInsets(v);
            v.requestApplyInsets();
        }
    }

    private void layout() {
        if (extra == null) return;
        Pane left = right == primary ? extra : primary;
        if (right == null && (opening || page != null)) unbind();
        if (page != null) {
            if (displayed == right) return;
            boolean first = displayed == null;
            move(right.view, page.content);
            move(left.view, root);
            place(left.view, -1, Gravity.LEFT, true);
            place(right.view, -1, Gravity.LEFT, true);
            if (first) fade(shelfFrame, 60, 250);
            else {
                // The old detail route keeps sliding out after Flutter reports the shelf.
                // A cross-fade here reveals its last few frames on the left.
                ImageView still = shelfFrame;
                root.postDelayed(() -> drop(still), 670);
            }
            fade(detailFrame, 195, 215);
            if (first) enter(left.view, false, true);
            enter(right.view, true, first);
            divider.setVisibility(View.GONE);
            displayed = right;
            showing = true;
            left.follow(right);
            Log.i(TAG, "two activities");
            return;
        }
        if (opening) return;
        boolean both = wide() && right != null && (showing || left.home);
        if (both && embedding) {
            try {
                opening = true;
                host.startActivity(new Intent(host, MangaDetailActivity.class));
                return;
            } catch (RuntimeException e) {
                warn("open", e);
                embedding = opening = false;
            }
        }
        if (both) {
            int width = root.getWidth()/2;
            place(left.view, width, Gravity.LEFT, true);
            place(right.view, root.getWidth()-width, Gravity.RIGHT, true);
            if (!showing) enter(left.view, false, true);
            if (displayed != right) enter(right.view, true, !showing);
        } else {
            boolean secondaryFull = right == extra;
            place(primary.view, -1, Gravity.LEFT, !secondaryFull);
            if (right == null || secondaryFull || extra.home)
                place(extra.view, secondaryFull ? -1 : root.getWidth()/2, Gravity.LEFT, secondaryFull);
        }
        displayed = both ? right : null;
        divider.setVisibility(both ? View.VISIBLE : View.GONE);
        if (showing != both) Log.i(TAG, both ? "dual " + root.getWidth() + "x" + root.getHeight() : "single");
        showing = both;
    }

    private final Runnable saveRatio = () -> {
        if (page != null && root != null) page.rememberWidth(root);
    };

    private void saveRatioAfterResize() {
        main.removeCallbacks(saveRatio);
        main.postDelayed(saveRatio, 180);
    }

    private final View.OnLayoutChangeListener resize = (v,l,t,r,b,ol,ot,or,ob) -> {
        if (!active || (r-l == or-ol && b-t == ob-ot)) return;
        if (page != null) saveRatioAfterResize();
        layout();
        syncDock();
        primary.check();
        if (extra != null && right != null) extra.check();
    };

    private void releaseShelf() {
        if (extra == null) return;
        if (page != null || opening) unbind();
        main.removeCallbacks(extra);
        lifecycle("appIsDetached");
        if (extra.view != null) {
            try { call(extra.view, "detachFromFlutterEngine"); } catch (Exception e) { warn("detach", e); }
            root.removeView(extra.view);
        }
        if (divider != null) root.removeView(divider);
        // The engine group's z4i listener unregisters and closes the message channel.
        if (extra.engine != null) {
            try { call(extra.engine, "destroy"); } catch (Exception e) { warn("destroy", e); }
        }
        extra = right = null;
        divider = null;
        showing = false;
    }

    private void fallback(Exception e) {
        warn("layout", e);
        failed = true;
        if (dock != null) { dock.close(); dock = null; }
        releaseShelf();
        if (primary != null && primary.view != null) place(primary.view, -1, Gravity.LEFT, true);
    }

    private void attach(Activity a) {
        if (host != a || !active || failed) return;
        try {
            if (primary == null) {
                int id = Class.forName(ANDROID + "FlutterFragment").getField("FLUTTER_VIEW_ID").getInt(null);
                View original = a.getWindow().getDecorView().findViewById(id);
                if (original == null || !(original.getParent() instanceof FrameLayout)) {
                    Log.w(TAG, "missing view");
                    return;
                }
                root = (FrameLayout) original.getParent();
                primary = new Pane();
                primary.view = original;
                primary.messenger = field(field(a, "j"), "a");
                primary.engine = call(a, "getFlutterEngine");
                original.setOnTouchListener(primary);
                root.addOnLayoutChangeListener(resize);
                tablet = a.getResources().getConfiguration().smallestScreenWidthDp >= 600;
                primary.trackShelf();
                try { dock = new MangaDock(a); }
                catch (Exception e) { warn("dock", e); }
                if (tablet && Build.VERSION.SDK_INT >= 31) {
                    try {
                        MangaDetailActivity.configure(a);
                        embedding = true;
                        Log.i(TAG, "embedding enabled");
                    } catch (Exception e) { warn("embedding", e); }
                }
                Log.i(TAG, "ready " + root.getWidth() + "x" + root.getHeight());
            }
            if (right != null) {
                lifecycle("appIsResumed");
                extra.check();
                layout();
            }
            primary.check();
        } catch (Exception e) { fallback(e); }
    }

    @Override public void onActivityResumed(Activity a) {
        if (a.getClass().getName().equals("com.ugreen.modulescore.manga.MangaReaderActivity")) {
            if (readerRail != null) readerRail.close();
            readerRail = MangaReaderRail.attach(a);
            return;
        }
        if (a == page) {
            pageActive = active = true;
            lifecycle("appIsResumed");
            if (right != null) right.check();
            return;
        }
        if (!a.getClass().getName().endsWith(".FlutterBridgeActivity")
                || !"ug_comic".equals(a.getIntent().getStringExtra("path"))) return;
        if (host != null && host != a) clear();
        host = a;
        hostActive = active = true;
        main.post(() -> attach(a));
    }
    @Override public void onActivityPaused(Activity a) {
        if (readerRail != null && readerRail.activity == a) {
            readerRail.close();
            readerRail = null;
        }
        if (a == host) hostActive = false;
        else if (a == page) pageActive = false;
        else return;
        if (hostActive || pageActive) return;
        active = false;
        main.removeCallbacksAndMessages(null);
        if (right != null) lifecycle("appIsInactive");
    }
    @Override public void onActivityStopped(Activity a) {
        if ((a == host || a == page) && !active && right != null) lifecycle("appIsPaused");
    }
    private void clear() {
        if (dock != null) dock.close();
        dock = null;
        dockPane = null;
        hostActive = pageActive = embedding = false;
        displayed = null;
        active = false;
        main.removeCallbacksAndMessages(null);
        releaseShelf();
        drop(shelfFrame);
        drop(detailFrame);
        shelfFrame = detailFrame = null;
        if (root != null) root.removeOnLayoutChangeListener(resize);
        if (primary != null) primary.view.setOnTouchListener(null);
        primary = null;
        root = null;
        host = null;
        failed = false;
    }
    @Override public void onActivityDestroyed(Activity a) {
        if (a == host) clear();
        else if (a == page) {
            unbind();
            right = null;
            layout();
            syncDock();
        }
    }
    @Override public void onActivityCreated(Activity a, Bundle saved) {}
    @Override public void onActivityStarted(Activity a) {}
    @Override public void onActivitySaveInstanceState(Activity a, Bundle saved) {}
}
