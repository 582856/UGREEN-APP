package dev.ugphoto.bridge;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import static android.view.ViewGroup.LayoutParams.*;
import static dev.ugphoto.bridge.RotationReflection.call;
import static dev.ugphoto.bridge.RotationReflection.field;

final class FolderPlaces extends Dialog {
    private static final int ROW = 66;
    private final Activity host;
    private final String key;
    private final SharedPreferences prefs;
    private final List<JSONObject> current;
    private final List<Place> places = new ArrayList<>();
    private final LinearLayout rows;
    private final ScrollView scroll;
    private final TextView add;
    private final int ink, muted, blue, tint;

    private static final class Place {
        final List<JSONObject> trail;
        String label;
        Place(List<JSONObject> trail, String label) { this.trail = trail; this.label = label; }
    }

    static void bind(Activity activity) {
        Window window = activity.getWindow();
        Window.Callback original = window.getCallback();
        BlankTap taps = new BlankTap();
        window.setCallback((Window.Callback) Proxy.newProxyInstance(Window.Callback.class.getClassLoader(),
                new Class<?>[]{Window.Callback.class}, (proxy, method, args) -> {
                    if (method.getName().equals("onWindowFocusChanged")) taps.reset();
                    if (method.getName().equals("dispatchTouchEvent")
                            && taps.touch(activity, original, (MotionEvent) args[0])) return true;
                    try { return method.invoke(original, args); }
                    catch (InvocationTargetException e) { throw e.getCause(); }
                }));
    }

    private static final class BlankTap {
        float x, y, lastX, lastY;
        long lastUp;
        boolean tracking;
        void reset() { tracking = false; lastUp = 0; }

        boolean touch(Activity activity, Window.Callback original, MotionEvent event) {
            int action = event.getActionMasked();
            ViewConfiguration config = ViewConfiguration.get(activity);
            if (action == MotionEvent.ACTION_DOWN) {
                tracking = true;
                x = event.getRawX(); y = event.getRawY();
                return false;
            }
            if (!tracking) return false;
            if (event.getPointerCount() != 1 || action == MotionEvent.ACTION_CANCEL
                    || event.getEventTime() - event.getDownTime() >= ViewConfiguration.getLongPressTimeout()
                    || Math.hypot(event.getRawX()-x, event.getRawY()-y) > config.getScaledTouchSlop()) {
                reset();
                return false;
            }
            if (action != MotionEvent.ACTION_UP) return false;
            tracking = false;
            long gap = event.getDownTime() - lastUp;
            if (lastUp == 0 || gap < 0 || gap > ViewConfiguration.getDoubleTapTimeout()
                    || Math.hypot(lastX-x, lastY-y) > config.getScaledDoubleTapSlop()) {
                lastUp = event.getEventTime(); lastX = x; lastY = y;
                return false;
            }
            reset();
            try {
                View root = activity.getWindow().getDecorView();
                if (!blank(root, lastX, lastY) || !blank(root, x, y)) {
                    android.util.Log.d("UgPhotoPlaces", "Double tap on content");
                    return false;
                }
                if (!FolderMemory.showPlaces(activity)) return false;
            } catch (Exception e) {
                android.util.Log.w("UgPhotoPlaces", "Double tap skipped: " + e.getClass().getSimpleName());
                return false;
            }
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            try { original.dispatchTouchEvent(cancel); } finally { cancel.recycle(); }
            return true;
        }

        private boolean blank(View view, float px, float py) throws Exception {
            if (view.getVisibility() != View.VISIBLE || view.getAlpha() == 0) return true;
            int[] at = new int[2];
            view.getLocationOnScreen(at);
            float localX = px-at[0], localY = py-at[1];
            if (localX < 0 || localY < 0 || localX >= view.getWidth() || localY >= view.getHeight()) return true;
            if (view.getClass().getName().equals("androidx.compose.ui.platform.AndroidComposeView")) {
                long point = ((long) Float.floatToRawIntBits(localX) << 32) | (Float.floatToRawIntBits(localY) & 0xffffffffL);
                return !occupied(call(call(view, "getSemanticsOwner"), "a"), point, view.getWidth(), view.getHeight());
            }
            View root = view.getRootView();
            boolean container = view instanceof ViewGroup && view.getWidth() >= root.getWidth() * .9f
                    && view.getHeight() >= root.getHeight() * .5f;
            if (!container && (view.isClickable() || view.isLongClickable() || view instanceof TextView)) return false;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i=0; i<group.getChildCount(); i++)
                    if (!blank(group.getChildAt(i), px, py)) return false;
            }
            return true;
        }

        // Compose 1.22.0: inspect bounds and property names only. The scroll container itself is not a tile.
        private boolean occupied(Object node, long point, int width, int height) throws Exception {
            for (Object child : (List<?>) call(node, "i", true, false)) {
                Object bounds = call(child, "g");
                if (!(Boolean) call(bounds, "a", point)) continue;
                // The home pager covers the whole gallery and publishes its own click action.
                // Its children still identify real tiles, controls and labels at this point.
                boolean pager = field(bounds, "c").getFloat(bounds) - field(bounds, "a").getFloat(bounds) >= width * .9f
                        && field(bounds, "d").getFloat(bounds) - field(bounds, "b").getFloat(bounds) >= height * .5f;
                Object config = field(child, "d").get(child);
                for (Object entry : (Iterable<?>) config) {
                    Object key = ((Map.Entry<?,?>) entry).getKey();
                    String name = (String) field(key, "a").get(key);
                    if ("Text".equals(name) || "EditableText".equals(name)
                            || (!pager && ("OnClick".equals(name) || "OnLongClick".equals(name)
                            || "ContentDescription".equals(name)))) return true;
                }
                if (occupied(child, point, width, height)) return true;
            }
            return false;
        }
    }

    static String path(List<JSONObject> trail) {
        return trail.isEmpty() ? "" : trail.get(trail.size()-1).optString("path");
    }

    FolderPlaces(Activity activity, String owner, List<JSONObject> trail, String previous, Runnable back) throws Exception {
        super(activity, android.R.style.Theme_Material_NoActionBar);
        host = activity;
        key = owner;
        current = trail;
        prefs = activity.getSharedPreferences("ugphoto-folder-places", 0);
        JSONArray stored = new JSONArray(prefs.getString(key, "[]"));
        for (int i = 0; i < stored.length(); i++) {
            JSONObject item = stored.getJSONObject(i);
            List<JSONObject> route = FolderMemory.decode(item.getString("route"));
            if (!route.isEmpty()) places.add(new Place(route, item.getString("label")));
        }
        boolean dark = (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        ink = dark ? 0xfff4f5f8 : 0xff171b24;
        muted = dark ? 0xffa0a6b3 : 0xff707786;
        blue = dark ? 0xff81b4ff : 0xff1769ed;
        tint = dark ? 0xff223552 : 0xffeaf2ff;
        setOwnerActivity(activity);
        setCanceledOnTouchOutside(true);
        Window w = getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
                | WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        w.setNavigationBarContrastEnforced(false);
        w.setDecorFitsSystemWindows(false);
        w.setDimAmount(.32f);
        w.setWindowAnimations(android.R.style.Animation_InputMethod);
        LinearLayout sheet = column();
        GradientDrawable bg = rounded(dark ? 0xff202126 : 0xffffffff, 0);
        float r = dp(26);
        bg.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});
        sheet.setBackground(bg);
        sheet.setClickable(true);
        sheet.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.navigationBars() | WindowInsets.Type.displayCutout());
            v.setPadding(dp(16)+bars.left, 0, dp(16)+bars.right, dp(10)+bars.bottom);
            return insets;
        });
        LinearLayout header = column();
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setPadding(0,dp(10),0,dp(8));
        View grip = new View(activity);
        grip.setBackground(rounded(dark ? 0xff636671 : 0xffd6d9e1, 3));
        header.addView(grip, dp(38), dp(4));
        LinearLayout title = new LinearLayout(activity);
        title.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = text("收藏路径", 20, ink);
        heading.getPaint().setFakeBoldText(true);
        title.addView(heading, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        add = text("收藏当前路径", 14, blue);
        add.setGravity(Gravity.CENTER);
        add.setPadding(dp(12),0,dp(12),0);
        add.setBackground(rounded(tint, 18));
        add.setOnClickListener(v -> {
            places.add(new Place(current, current.get(current.size()-1).optString("name")));
            save();
            scrollToEnd();
        });
        title.addView(add, WRAP_CONTENT, dp(36));
        header.addView(title, MATCH_PARENT, dp(55));
        sheet.addView(header, MATCH_PARENT, WRAP_CONTENT);
        header.setOnTouchListener(new View.OnTouchListener() {
            float start;
            @Override public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: start = event.getRawY(); break;
                    case MotionEvent.ACTION_MOVE: sheet.setTranslationY(Math.max(0,event.getRawY()-start)); break;
                    case MotionEvent.ACTION_UP:
                        if (sheet.getTranslationY() > dp(44)) { dismiss(); break; }
                    case MotionEvent.ACTION_CANCEL: sheet.animate().translationY(0).setDuration(150).start();
                }
                return true;
            }
        });
        LinearLayout last = row("↩", "返回上个位置", previous == null ? "暂无跳转记录" : previous);
        last.setBackground(rounded(dark ? 0xff2d3038 : 0xfff3f5f9, 16));
        if (previous == null) last.setAlpha(.58f);
        else last.setOnClickListener(v -> { dismiss(); back.run(); });
        sheet.addView(last, MATCH_PARENT, dp(ROW));
        scroll = new ScrollView(activity);
        rows = column();
        scroll.addView(rows);
        sheet.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        render();
        View decor = activity.getWindow().getDecorView();
        FrameLayout overlay = new FrameLayout(activity);
        overlay.setOnClickListener(v -> dismiss());
        int height = Math.min((int)(decor.getHeight()*.88f), Math.max(dp(300), (int)(decor.getHeight()*.54f)));
        overlay.addView(sheet, new FrameLayout.LayoutParams(Math.min(decor.getWidth(), dp(600)), height,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        setContentView(overlay);
        w.setLayout(MATCH_PARENT, MATCH_PARENT);
        int light = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        w.getInsetsController().setSystemBarsAppearance(dark ? 0 : light, light);
    }

    private void scrollToEnd() { scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN)); }
    private int dp(int value) { return ToolbarCustomization.dp(host, value); }
    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }
    private LinearLayout column() {
        LinearLayout v = new LinearLayout(host);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }
    private TextView text(String value, int size, int color) {
        TextView v = ToolbarCustomization.text(host, value, size, color);
        v.setSingleLine();
        v.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    private LinearLayout row(String icon, String label, String path) {
        LinearLayout line = new LinearLayout(host);
        line.setGravity(Gravity.CENTER_VERTICAL);
        TextView symbol = text(icon, 21, blue);
        symbol.setGravity(Gravity.CENTER);
        line.addView(symbol, dp(46), MATCH_PARENT);
        LinearLayout labels = column();
        labels.setGravity(Gravity.CENTER_VERTICAL);
        labels.setPadding(0,0,dp(8),0);
        labels.addView(text(label.isEmpty() ? path : label, 16, ink));
        labels.addView(text(path, 12, muted));
        line.addView(labels, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        return line;
    }

    private void render() {
        rows.removeAllViews();
        boolean saved = false;
        for (Place p : places) {
            boolean here = path(p.trail).equals(path(current));
            saved |= here;
            LinearLayout line = row(here ? "✓" : "★", p.label, path(p.trail));
            line.setOnClickListener(v -> {
                try {
                    if (!here) FolderMemory.jump(host, key, p.trail);
                    dismiss();
                } catch (Exception e) { Toast.makeText(host, "无法打开该路径", Toast.LENGTH_SHORT).show(); }
            });
            line.setOnLongClickListener(v -> { edit(p); return true; });
            TextView handle = text("☰", 18, muted);
            handle.setGravity(Gravity.CENTER);
            handle.setContentDescription("拖动排序");
            handle.setOnTouchListener(new View.OnTouchListener() {
                float start;
                int from;
                @Override public boolean onTouch(View view, MotionEvent e) {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            view.getParent().requestDisallowInterceptTouchEvent(true);
                            start = e.getRawY() - scroll.getScrollY();
                            from = places.indexOf(p);
                            line.setElevation(dp(6));
                            line.setBackground(rounded(tint, 14));
                            break;
                        case MotionEvent.ACTION_MOVE:
                            float delta = e.getRawY() - start + scroll.getScrollY();
                            int to = Math.max(0, Math.min(places.size()-1, from + Math.round(delta/dp(ROW))));
                            line.setTranslationY(delta);
                            for (int i=0; i<places.size(); i++) if (i != from)
                                rows.getChildAt(i).setTranslationY(i>from && i<=to ? -dp(ROW) : i<from && i>=to ? dp(ROW) : 0);
                            int y = line.getTop() + Math.round(delta) - scroll.getScrollY();
                            if (y < 0) scroll.scrollBy(0,-dp(6));
                            else if (y + dp(ROW) > scroll.getHeight()) scroll.scrollBy(0, dp(6));
                            break;
                        case MotionEvent.ACTION_UP:
                            int target = Math.max(0, Math.min(places.size()-1, from + Math.round(line.getTranslationY()/dp(ROW))));
                            places.add(target, places.remove(from));
                            save();
                            break;
                        case MotionEvent.ACTION_CANCEL: render();
                    }
                    return true;
                }
            });
            line.addView(handle, dp(46), MATCH_PARENT);
            rows.addView(line, MATCH_PARENT, dp(ROW));
        }
        add.setVisibility(current.isEmpty() ? View.GONE : View.VISIBLE);
        add.setEnabled(!saved);
        add.setText(saved ? "已收藏" : "收藏当前路径");
        TextView hint = text(places.isEmpty() ? "进入文件夹后，双击空白处即可收藏路径" : "长按编辑收藏，拖动右侧按钮排序", 13, muted);
        hint.setGravity(Gravity.CENTER);
        rows.addView(hint, MATCH_PARENT, dp(60));
    }

    private void edit(Place p) {
        EditText name = new EditText(host);
        name.setSingleLine();
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});
        name.setText(p.label);
        name.selectAll();
        new AlertDialog.Builder(host).setTitle("重命名收藏").setView(name)
                .setPositiveButton("确定", (d,i) -> {
                    String value = name.getText().toString().trim();
                    if (!value.isEmpty()) { p.label = value; save(); }
                }).setNegativeButton("取消", null)
                .setNeutralButton("移除收藏", (d,i) -> { places.remove(p); save(); }).show();
    }

    private void save() {
        try {
            JSONArray array = new JSONArray();
            for (Place p : places)
                array.put(new JSONObject().put("label", p.label).put("route", FolderMemory.encode(p.trail)));
            prefs.edit().putString(key, array.toString()).apply();
            render();
        } catch (Exception e) { Toast.makeText(host, "收藏保存失败", Toast.LENGTH_SHORT).show(); }
    }
}
