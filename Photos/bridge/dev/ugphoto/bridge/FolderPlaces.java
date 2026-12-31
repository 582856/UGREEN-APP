package dev.ugphoto.bridge;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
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
    private final Activity host;
    private final MiuixViews views;
    private final MiuixTheme colors;
    private final int rowHeight;
    private final String key;
    private final SharedPreferences prefs;
    private final List<JSONObject> current;
    private final List<Place> places = new ArrayList<>();
    private final LinearLayout rows;
    private final ScrollView scroll;
    private final TextView add;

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
        views = new MiuixViews(activity);
        colors = views.colors;
        rowHeight = dp(72 + Math.round(42 * Math.max(0, activity.getResources().getConfiguration().fontScale - 1)));
        setOwnerActivity(activity);
        setCanceledOnTouchOutside(true);
        Window w = getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(.32f);
        w.setWindowAnimations(android.R.style.Animation_InputMethod);
        LinearLayout sheet = column();
        GradientDrawable bg = views.rounded(colors.background, 0);
        float r = dp(28);
        bg.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});
        sheet.setBackground(bg);
        sheet.setClickable(true);
        views.edgeToEdge(w, sheet, true);
        LinearLayout header = column();
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setPadding(0, dp(10), 0, dp(10));
        View grip = new View(activity);
        grip.setBackground(views.rounded(colors.muted, 2));
        grip.setAlpha(.3f);
        header.addView(grip, dp(36), dp(4));
        LinearLayout title = new LinearLayout(activity);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(0, dp(6), 0, 0);
        ImageView close = views.icon("gallery_close", colors.text);
        close.setContentDescription("关闭收藏路径");
        close.setPadding(dp(13), dp(13), dp(13), dp(13));
        close.setOnClickListener(v -> dismiss());
        views.feedback(close, 24);
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        closeParams.setMarginEnd(dp(24));
        title.addView(close, closeParams);
        TextView heading = text("收藏路径", 18, colors.text);
        heading.setGravity(Gravity.CENTER);
        MiuixViews.medium(heading);
        title.addView(heading, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        add = text("收藏", 15, colors.primary);
        MiuixViews.medium(add);
        add.setGravity(Gravity.CENTER);
        views.feedback(add, 16);
        add.setOnClickListener(v -> {
            if (current.isEmpty()) return;
            places.add(new Place(current, current.get(current.size()-1).optString("name")));
            save();
            scrollToEnd();
        });
        title.addView(add, dp(72), dp(48));
        header.addView(title, MATCH_PARENT, dp(54));
        sheet.addView(header, MATCH_PARENT, WRAP_CONTENT);
        header.setOnTouchListener(new View.OnTouchListener() {
            float start;
            @Override public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sheet.animate().cancel();
                        start = event.getRawY() - sheet.getTranslationY();
                        break;
                    case MotionEvent.ACTION_MOVE: sheet.setTranslationY(Math.max(0,event.getRawY()-start)); break;
                    case MotionEvent.ACTION_UP:
                        if (sheet.getTranslationY() > dp(44)) { dismiss(); break; }
                    case MotionEvent.ACTION_CANCEL: sheet.animate().translationY(0).setDuration(150).start();
                }
                return true;
            }
        });
        LinearLayout last = row("gallery_time", "返回上个位置", previous == null ? "暂无跳转记录" : previous);
        views.cardRow(last, colors.surface, true, true);
        if (previous == null) {
            last.setEnabled(false);
            last.setAlpha(.65f);
        } else {
            last.setOnClickListener(v -> { dismiss(); back.run(); });
            ImageView arrow = views.icon("gallery_arrow_right_20", colors.muted);
            arrow.setPadding(dp(14), 0, dp(14), 0);
            last.addView(arrow, dp(48), dp(24));
        }
        sheet.addView(last, MATCH_PARENT, rowHeight);
        scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        rows = column();
        scroll.addView(rows);
        LinearLayout.LayoutParams list = new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1);
        list.topMargin = dp(12);
        sheet.addView(scroll, list);
        render();
        View decor = activity.getWindow().getDecorView();
        FrameLayout overlay = new FrameLayout(activity);
        overlay.setOnClickListener(v -> dismiss());
        int content = dp(182) + rowHeight * (1 + Math.max(current.isEmpty() ? 0 : 1, places.size()));
        int height = Math.min((int)(decor.getHeight()*.88f), content);
        overlay.addView(sheet, new FrameLayout.LayoutParams(Math.min(decor.getWidth(), dp(640)), height,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        setContentView(overlay);
        w.setLayout(MATCH_PARENT, MATCH_PARENT);
    }

    private void scrollToEnd() { scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN)); }
    private int dp(int value) { return ToolbarCustomization.dp(host, value); }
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
        line.setPadding(dp(16), 0, dp(4), 0);
        ImageView symbol = views.icon(icon, colors.onPrimaryContainer);
        symbol.setBackground(views.rounded(colors.primaryContainer, 12));
        symbol.setPadding(dp(7), dp(7), dp(7), dp(7));
        line.addView(symbol, dp(36), dp(36));
        LinearLayout labels = column();
        labels.setGravity(Gravity.CENTER_VERTICAL);
        labels.setPadding(dp(12),0,dp(8),0);
        labels.addView(text(label.isEmpty() ? path : label, 17, colors.text));
        if (!label.isEmpty() && !label.equals(path)) {
            TextView detail = text(path, 13, colors.secondary);
            detail.setPadding(0, dp(2), 0, 0);
            labels.addView(detail);
        }
        line.addView(labels, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        return line;
    }

    private void render() {
        rows.removeAllViews();
        boolean saved = false;
        for (Place p : places) {
            boolean here = path(p.trail).equals(path(current));
            saved |= here;
            LinearLayout line = row(here ? "gallery_right_20" : "gallery_folder_24", p.label, path(p.trail));
            views.cardRow(line, colors.surface, rows.getChildCount() == 0, rows.getChildCount() == places.size() - 1);
            line.setSelected(here);
            line.setOnClickListener(v -> {
                try {
                    if (!here) FolderMemory.jump(host, key, p.trail);
                    dismiss();
                } catch (Exception e) { Toast.makeText(host, "无法打开该路径", Toast.LENGTH_SHORT).show(); }
            });
            line.setOnLongClickListener(v -> { edit(p); return true; });
            LinearLayout handle = views.handle("拖动排序 · " + p.label);
            handle.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(v, info);
                    int index = places.indexOf(p);
                    if (index > 0) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(0x01020001, "上移"));
                    if (index < places.size()-1) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(0x01020002, "下移"));
                }
                @Override public boolean performAccessibilityAction(View v, int action, Bundle args) {
                    int index = places.indexOf(p);
                    int to = index + (action == 0x01020001 ? -1 : 1);
                    if ((action == 0x01020001 || action == 0x01020002) && index >= 0 && to >= 0 && to < places.size()) {
                        places.add(to, places.remove(index));
                        save();
                        return true;
                    }
                    return super.performAccessibilityAction(v, action, args);
                }
            });
            handle.setOnTouchListener(new View.OnTouchListener() {
                float start;
                int from, over;
                @Override public boolean onTouch(View view, MotionEvent e) {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            view.getParent().requestDisallowInterceptTouchEvent(true);
                            start = e.getRawY() + scroll.getScrollY();
                            from = over = places.indexOf(p);
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                            line.setElevation(dp(3));
                            line.setBackground(views.rounded(colors.primaryContainer, 16));
                            break;
                        case MotionEvent.ACTION_MOVE:
                            float delta = e.getRawY() - start + scroll.getScrollY();
                            int to = Math.max(0, Math.min(places.size()-1, from + Math.round(delta/rowHeight)));
                            line.setTranslationY(delta);
                            if (to != over) {
                                for (int i = Math.min(over, to); i <= Math.max(over, to); i++) {
                                    if (i == from) continue;
                                    int offset = i > from && i <= to ? -rowHeight : i < from && i >= to ? rowHeight : 0;
                                    rows.getChildAt(i).animate().translationY(offset).setDuration(150).start();
                                }
                                over = to;
                            }
                            int y = line.getTop() + Math.round(delta) - scroll.getScrollY();
                            if (y < 0) scroll.scrollBy(0,-dp(6));
                            else if (y + rowHeight > scroll.getHeight()) scroll.scrollBy(0, dp(6));
                            break;
                        case MotionEvent.ACTION_UP:
                            int target = Math.max(0, Math.min(places.size()-1, from + Math.round(line.getTranslationY()/rowHeight)));
                            places.add(target, places.remove(from));
                            save();
                            break;
                        case MotionEvent.ACTION_CANCEL: render();
                    }
                    return true;
                }
            });
            line.addView(handle, dp(48), dp(48));
            rows.addView(line, MATCH_PARENT, rowHeight);
        }
        add.setVisibility(current.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        add.setEnabled(!saved);
        add.setText(saved ? "已收藏" : "收藏");
        add.setContentDescription(saved ? "已收藏当前路径" : "收藏当前路径");
        add.setTextColor(saved ? colors.secondary : colors.primary);
        String hintText = places.isEmpty()
                ? (current.isEmpty() ? "进入文件夹后，双击空白处即可收藏路径" : "点右上角「收藏」保存当前路径")
                : "长按编辑收藏，拖动右侧按钮排序";
        TextView hint = ToolbarCustomization.text(host, hintText, 13, colors.secondary);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(8), dp(16), dp(8), dp(16));
        rows.addView(hint, MATCH_PARENT, WRAP_CONTENT);
    }

    private void edit(Place p) {
        EditText name = new EditText(host);
        name.setSingleLine();
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});
        name.setText(p.label);
        name.selectAll();
        views.dialog("重命名收藏", null, name, "确定", () -> {
            String value = name.getText().toString().trim();
            if (!value.isEmpty()) { p.label = value; save(); }
        }, () -> { places.remove(p); save(); });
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
