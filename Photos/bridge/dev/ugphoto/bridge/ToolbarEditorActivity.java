package dev.ugphoto.bridge;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

/** Native editor with separate visible/hidden sections and real long-press drag ordering. */
public final class ToolbarEditorActivity extends Activity {
    private String scope = ToolbarLayout.SELECTION;
    private ToolbarLayout layout;
    private ListView list;
    private Rows adapter;
    private TextView selectionTab, previewTab, reset, savedHint;
    private HorizontalScrollView previewScroll;
    private LinearLayout previewActions;
    private int text, muted, background, card, line;
    private String dragging;
    private List<ToolbarLayout.Item> beforeDrag;
    private boolean modified;
    private float touchX, touchY, dragX, dragY, dragAnchorY;
    private boolean dragInside;
    private ViewTreeObserver.OnPreDrawListener rowAnimation;
    private static final String SAVED_HINT = "更改自动保存 · 长按整行拖动排序";

    private final Runnable edgeScroll = new Runnable() {
        @Override public void run() {
            if (dragging == null) return;
            if (dragInside) {
                int edge = dp(56), step = 0;
                if (dragY < edge) step = -dp(7);
                else if (dragY > list.getHeight() - edge) step = dp(7);
                if (step > 0) {
                    int last = layout.visible.size() - list.getFirstVisiblePosition();
                    if (last >= 0 && last < list.getChildCount()) {
                        step = Math.max(0, Math.min(step, list.getChildAt(last).getBottom() - list.getHeight() + dp(12)));
                    }
                }
                if (step != 0) { list.scrollListBy(step); moveDrag(dragX, dragY); }
            }
            list.postOnAnimation(this);
        }
    };

    private int dp(float value) { return ToolbarCustomization.dp(this, value); }
    private TextView label(String value, float size, int color) { return ToolbarCustomization.text(this, value, size, color); }
    private ImageView icon(String name, int color) {
        ImageView view = new ImageView(this);
        int id = getResources().getIdentifier(name, "drawable", "com.ugreen.pro");
        if (id != 0) view.setImageResource(id);
        view.setImageTintList(android.content.res.ColorStateList.valueOf(color));
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        return view;
    }
    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable(); shape.setColor(color); shape.setCornerRadius(dp(radius)); return shape;
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (saved != null) scope = saved.getString("scope", ToolbarLayout.SELECTION);
        if (!ToolbarLayout.SELECTION.equals(scope)) scope = ToolbarLayout.PREVIEW;
        boolean dark = (getResources().getConfiguration().uiMode & 48) == 32;
        text = dark ? 0xfff2f2f5 : 0xff181818; muted = dark ? 0xffa0a0a8 : 0xff999999;
        background = dark ? 0xff151518 : 0xfff5f5f9; card = dark ? 0xff262629 : Color.WHITE;
        line = dark ? 0xff36363b : 0xffe2e2e6;
        getWindow().setStatusBarColor(background); getWindow().setNavigationBarColor(background);
        if (!dark) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(background);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout toolbar = new LinearLayout(this); toolbar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = icon("gallery_arrow_left", text); back.setPadding(dp(14), dp(14), dp(14), dp(14)); back.setContentDescription("返回");
        back.setOnClickListener(view -> finish()); toolbar.addView(back, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView title = label("底栏顺序编辑", 18, text); title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        toolbar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        reset = label("重置", 14, 0xff5f88f7); reset.setGravity(Gravity.CENTER); reset.setContentDescription("重置当前底栏");
        reset.setOnClickListener(view -> { if (dragging != null) return; new AlertDialog.Builder(this).setTitle("恢复默认底栏？")
                .setMessage("将恢复当前场景的默认顺序，并显示全部操作。")
                .setNegativeButton("取消", null).setPositiveButton("重置", (dialog, which) -> {
                    ToolbarLayout.prefs(this).edit().remove(scope).commit(); load();
                }).show(); });
        toolbar.addView(reset, new LinearLayout.LayoutParams(dp(64), dp(52))); root.addView(toolbar);
        LinearLayout tabs = new LinearLayout(this); tabs.setPadding(dp(4), dp(4), dp(4), dp(4)); tabs.setBackground(rounded(dark ? 0xff29292d : 0xffe6e6eb, 12));
        selectionTab = tab("选中时", ToolbarLayout.SELECTION);
        previewTab = tab("照片 / 视频预览", ToolbarLayout.PREVIEW);
        tabs.addView(selectionTab, new LinearLayout.LayoutParams(0, dp(42), 1));
        tabs.addView(previewTab, new LinearLayout.LayoutParams(0, dp(42), 1));
        LinearLayout.LayoutParams tabsParams = new LinearLayout.LayoutParams(-1, -2); tabsParams.setMargins(dp(20), dp(8), dp(20), dp(8)); root.addView(tabs, tabsParams);
        TextView hint = label("照片和视频预览共用顺序，[仅照片] 操作只在照片中显示。\n实际可用操作仍由文件类型和权限决定。", 12, muted);
        hint.setLineSpacing(dp(3), 1); hint.setPadding(dp(22), dp(8), dp(22), dp(8)); root.addView(hint);
        list = new ListView(this); list.setDivider(null); list.setPadding(dp(20), 0, dp(20), dp(16)); list.setClipToPadding(false);
        list.setContentDescription("底栏操作列表"); adapter = new Rows(); list.setAdapter(adapter); list.setOnDragListener(this::drag);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        View previewLine = new View(this); previewLine.setBackgroundColor(line); root.addView(previewLine, new LinearLayout.LayoutParams(-1, dp(.5f)));
        TextView previewTitle = label("底栏预览 · 左右滑动查看", 12, muted); previewTitle.setPadding(dp(20), dp(10), dp(20), dp(4)); root.addView(previewTitle);
        previewScroll = new HorizontalScrollView(this); previewScroll.setHorizontalScrollBarEnabled(false); previewScroll.setFillViewport(true);
        previewScroll.setContentDescription("底栏实时预览");
        previewActions = new LinearLayout(this); previewActions.setGravity(Gravity.CENTER_VERTICAL); previewActions.setPadding(dp(8), 0, dp(8), 0);
        previewScroll.addView(previewActions, new ViewGroup.LayoutParams(-2, -1));
        root.addView(previewScroll, new LinearLayout.LayoutParams(-1, dp(70)));
        savedHint = label(SAVED_HINT, 12, muted); savedHint.setGravity(Gravity.CENTER); savedHint.setPadding(dp(16), dp(6), dp(16), dp(12));
        root.addView(savedHint); setContentView(root); root.requestApplyInsets(); load();
    }

    private TextView tab(String title, String target) {
        TextView view = label(title, 14, muted); view.setGravity(Gravity.CENTER); view.setContentDescription(title);
        view.setOnClickListener(button -> { if (!scope.equals(target) && dragging == null) { scope = target; load(); list.setSelection(0); } }); return view;
    }

    private void load() {
        try {
            layout = ToolbarLayout.load(this, scope); adapter.notifyDataSetChanged(); updatePreview();
            selectionTab.setBackground(scope.equals(ToolbarLayout.SELECTION) ? rounded(card, 9) : null);
            previewTab.setBackground(scope.equals(ToolbarLayout.PREVIEW) ? rounded(card, 9) : null);
            selectionTab.setTextColor(scope.equals(ToolbarLayout.SELECTION) ? 0xff5f88f7 : muted);
            previewTab.setTextColor(scope.equals(ToolbarLayout.PREVIEW) ? 0xff5f88f7 : muted);
        } catch (Exception e) { Toast.makeText(this, "读取底栏设置失败", Toast.LENGTH_LONG).show(); finish(); }
    }

    private void save() {
        try {
            if (!layout.save(this, scope)) throw new IllegalStateException("Preference write failed");
            android.util.Log.d("UgPhotoToolbar", "saved " + scope + " shown=" + layout.visible.size() + " hidden=" + layout.hidden.size());
        } catch (Exception e) { Toast.makeText(this, "保存失败，请重试", Toast.LENGTH_LONG).show(); }
    }

    private void toggle(ToolbarLayout.Item item, boolean shown) {
        if (dragging != null) return;
        if (shown) { layout.visible.remove(item); layout.hidden.add(item); }
        else { layout.hidden.remove(item); layout.visible.add(item); }
        save(); adapter.notifyDataSetChanged(); updatePreview();
    }

    private boolean beginDrag(View row, ToolbarLayout.Item item) {
        if (dragging != null) return true;
        dragging = item.key; beforeDrag = new ArrayList<>(layout.visible); modified = false;
        dragInside = false; dragAnchorY = Math.max(0, Math.min(row.getHeight(), touchY));
        row.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        final int padding = dp(8), width = row.getWidth(), height = row.getHeight();
        final Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas snapshot = new Canvas(bitmap); snapshot.drawColor(card); row.draw(snapshot);
        final int anchorX = Math.max(0, Math.min(width, Math.round(touchX)));
        final int anchorY = Math.round(dragAnchorY);
        View.DragShadowBuilder shadow = new View.DragShadowBuilder(row) {
            @Override public void onProvideShadowMetrics(Point size, Point touch) {
                size.set(width + padding * 2, height + padding * 2); touch.set(anchorX + padding, anchorY + padding);
            }
            @Override public void onDrawShadow(Canvas canvas) {
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); paint.setColor(background);
                paint.setShadowLayer(dp(5), 0, dp(2), 0x30000000);
                canvas.drawRoundRect(padding, padding, padding + width, padding + height, dp(8), dp(8), paint);
                Path clip = new Path(); clip.addRoundRect(padding, padding, padding + width, padding + height, dp(8), dp(8), Path.Direction.CW);
                canvas.save(); canvas.clipPath(clip); canvas.drawBitmap(bitmap, padding, padding, null); canvas.restore();
            }
        };
        boolean started = row.startDragAndDrop(ClipData.newPlainText("toolbar-action", item.key), shadow, dragging, 0);
        if (!started) { dragging = null; beforeDrag = null; bitmap.recycle(); }
        else {
            reset.setEnabled(false); savedHint.setText("拖动中 · 松手保存，移出列表取消");
            adapter.notifyDataSetChanged(); updatePreview(); list.postOnAnimation(edgeScroll);
        }
        return started;
    }

    private int dragPosition(float x, float y) {
        float center = y - dragAnchorY + dp(26);
        // Hit rectangles include animated translations. Use layout bounds so a
        // neighbour sliding past the pointer cannot change the insertion target.
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (center >= child.getTop() && center < child.getBottom()) {
                return Math.min(list.getFirstVisiblePosition() + i - 1, layout.visible.size() - 1);
            }
        }
        return -1;
    }

    private void moveDrag(float x, float y) {
        int target = dragPosition(x, y), from = -1;
        if (target < 0 || target >= layout.visible.size()) return;
        for (int i = 0; i < layout.visible.size(); i++) if (layout.visible.get(i).key.equals(dragging)) from = i;
        if (from < 0 || from == target) return;
        int current = from + 1 - list.getFirstVisiblePosition();
        if (current >= 0 && current < list.getChildCount()) {
            View slot = list.getChildAt(current); float center = y - dragAnchorY + dp(26);
            int buffer = dp(5);
            if (target < from && center >= slot.getTop() - buffer) return;
            if (target > from && center <= slot.getBottom() + buffer) return;
        }
        Map<String, Float> positions = new HashMap<>();
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child.getTag() instanceof String) positions.put((String) child.getTag(), child.getTop() + child.getTranslationY());
        }
        ToolbarLayout.Item item = layout.visible.remove(from); layout.visible.add(target, item);
        modified = true; adapter.notifyDataSetChanged(); updatePreview();
        if (rowAnimation != null) list.getViewTreeObserver().removeOnPreDrawListener(rowAnimation);
        rowAnimation = new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                list.getViewTreeObserver().removeOnPreDrawListener(this); rowAnimation = null;
                for (int i = 0; i < list.getChildCount(); i++) {
                    View child = list.getChildAt(i); Object key = child.getTag();
                    Float old = positions.get(key);
                    if (old != null && !key.equals(dragging)) {
                        child.animate().cancel(); child.setTranslationY(old - child.getTop());
                        child.animate().translationY(0).setDuration(160).setInterpolator(new DecelerateInterpolator()).start();
                    }
                }
                return true;
            }
        };
        list.getViewTreeObserver().addOnPreDrawListener(rowAnimation);
    }

    private void finishDrag(boolean dropped) {
        if (dragging == null) return;
        list.removeCallbacks(edgeScroll);
        if (rowAnimation != null) { list.getViewTreeObserver().removeOnPreDrawListener(rowAnimation); rowAnimation = null; }
        if (!dropped) { layout.visible.clear(); layout.visible.addAll(beforeDrag); }
        else if (modified) save();
        dragging = null; beforeDrag = null; dragInside = false;
        reset.setEnabled(true); savedHint.setText(SAVED_HINT); adapter.notifyDataSetChanged(); updatePreview();
    }

    private boolean drag(View view, DragEvent event) {
        if (dragging == null || !dragging.equals(event.getLocalState())) return false;
        switch (event.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED: return true;
            case DragEvent.ACTION_DRAG_LOCATION:
                dragInside = true; dragX = event.getX(); dragY = event.getY(); moveDrag(dragX, dragY);
                return true;
            case DragEvent.ACTION_DRAG_ENTERED: dragInside = true; return true;
            case DragEvent.ACTION_DRAG_EXITED: dragInside = false; return true;
            case DragEvent.ACTION_DROP:
                int target = dragPosition(event.getX(), event.getY()); return target >= 0 && target < layout.visible.size();
            case DragEvent.ACTION_DRAG_ENDED: finishDrag(event.getResult()); return true;
            default: return true;
        }
    }

    private void updatePreview() {
        previewActions.removeAllViews();
        if (layout.visible.isEmpty()) {
            TextView empty = label("当前底栏不显示操作", 13, muted); empty.setGravity(Gravity.CENTER);
            previewActions.addView(empty, new LinearLayout.LayoutParams(-1, -1)); return;
        }
        int draggedIndex = -1;
        for (int i = 0; i < layout.visible.size(); i++) {
            ToolbarLayout.Item item = layout.visible.get(i); boolean lifted = item.key.equals(dragging);
            if (lifted) draggedIndex = i;
            int color = lifted ? 0xff5f88f7 : text;
            LinearLayout action = new LinearLayout(this); action.setOrientation(LinearLayout.VERTICAL); action.setGravity(Gravity.CENTER);
            action.setContentDescription("预览：" + item.title);
            ImageView image = new ImageView(this); image.setImageResource(item.icon); image.setImageTintList(android.content.res.ColorStateList.valueOf(color));
            action.addView(image, new LinearLayout.LayoutParams(dp(24), dp(24)));
            String title = item.key.equals("favorite") ? "收藏" : item.key.equals("protect") ? "敏感保护" : item.title;
            TextView name = label(title, 12, color); name.setGravity(Gravity.CENTER); name.setMaxLines(2); name.setPadding(dp(2), dp(4), dp(2), 0);
            action.addView(name, new LinearLayout.LayoutParams(-1, -2)); previewActions.addView(action, new LinearLayout.LayoutParams(dp(76), -1));
        }
        if (draggedIndex >= 0) {
            final int index = draggedIndex;
            previewScroll.post(() -> { if (dragging != null) previewScroll.smoothScrollTo(Math.max(0, dp(8 + index * 76 + 38) - previewScroll.getWidth() / 2), 0); });
        }
    }

    @Override protected void onPause() {
        if (dragging != null) { list.cancelDragAndDrop(); finishDrag(false); }
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) { super.onSaveInstanceState(state); state.putString("scope", scope); }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return layout == null ? 0 : layout.visible.size() + layout.hidden.size() + 2 + (layout.visible.isEmpty() ? 1 : 0) + (layout.hidden.isEmpty() ? 1 : 0); }
        @Override public Object getItem(int position) { return null; }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean isEnabled(int position) { return false; }
        @Override public View getView(int position, View recycled, ViewGroup parent) {
            int visibleRows = Math.max(1, layout.visible.size());
            if (position == 0) return heading("显示的操作", "长按整行拖动，实时预览底栏顺序");
            if (position <= visibleRows) return layout.visible.isEmpty() ? empty("当前底栏不显示操作，可从下方添加") : row(layout.visible.get(position - 1), true);
            if (position == visibleRows + 1) return heading("不显示的操作", "点 + 加回上方列表");
            return layout.hidden.isEmpty() ? empty("暂无隐藏的操作") : row(layout.hidden.get(position - visibleRows - 2), false);
        }
    }

    private View heading(String title, String subtitle) {
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(2), dp(20), dp(2), dp(12));
        TextView heading = label(title, 14, muted); box.addView(heading);
        TextView description = label(subtitle, 12, muted); description.setPadding(0, dp(5), 0, 0); box.addView(description); return box;
    }
    private View empty(String title) {
        TextView empty = label(title, 13, muted); empty.setPadding(dp(16), dp(22), dp(16), dp(22)); empty.setBackground(rounded(card, 10)); return empty;
    }
    private View row(ToolbarLayout.Item item, boolean shown) {
        LinearLayout outer = new LinearLayout(this); outer.setOrientation(LinearLayout.VERTICAL); outer.setBackgroundColor(background);
        outer.setTag(item.key);
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, 0, 0, 0);
        ImageView icon = new ImageView(this);
        try { icon.setImageResource(item.icon); icon.setImageTintList(android.content.res.ColorStateList.valueOf(text)); } catch (Exception ignored) { }
        row.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView title = label(item.title, 16, text); title.setPadding(dp(13), 0, dp(6), 0); title.setMaxLines(2);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView button = icon(shown ? "gallery_reduce" : "gallery_add_circle", shown ? 0xffef6868 : 0xff5f88f7);
        button.setPadding(dp(12), dp(16), dp(12), dp(16));
        button.setContentDescription((shown ? "隐藏：" : "显示：") + item.title); button.setOnClickListener(view -> toggle(item, shown));
        row.addView(button, new LinearLayout.LayoutParams(dp(44), dp(52)));
        if (shown) {
            TextView handle = label("≡", 24, muted); handle.setGravity(Gravity.CENTER); handle.setContentDescription("拖动排序：" + item.title);
            View.OnTouchListener touches = (view, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN || event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    int[] location = new int[2]; outer.getLocationOnScreen(location);
                    touchX = event.getRawX() - location[0]; touchY = event.getRawY() - location[1];
                }
                return false;
            };
            row.setOnTouchListener(touches); handle.setOnTouchListener(touches);
            handle.setOnLongClickListener(view -> beginDrag(outer, item)); row.addView(handle, new LinearLayout.LayoutParams(dp(36), dp(52)));
            row.setOnLongClickListener(view -> beginDrag(outer, item));
            title.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(0x01020001, "上移"));
                    info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(0x01020002, "下移"));
                }
                @Override public boolean performAccessibilityAction(View host, int action, Bundle arguments) {
                    int index = layout.visible.indexOf(item), next = action == 0x01020001 ? index - 1 : index + 1;
                    if ((action == 0x01020001 || action == 0x01020002) && next >= 0 && next < layout.visible.size()) {
                        layout.visible.remove(index); layout.visible.add(next, item); save(); adapter.notifyDataSetChanged(); updatePreview(); return true;
                    }
                    return super.performAccessibilityAction(host, action, arguments);
                }
            });
        }
        outer.addView(row, new LinearLayout.LayoutParams(-1, dp(52)));
        View divider = new View(this); divider.setBackgroundColor(line); outer.addView(divider, new LinearLayout.LayoutParams(-1, dp(.5f)));
        if (shown && item.key.equals(dragging)) {
            row.setAlpha(0); divider.setAlpha(0); outer.setContentDescription("放置位置：" + item.title);
            GradientDrawable slot = rounded(0x185f88f7, 8); slot.setStroke(dp(1), 0xff5f88f7); outer.setBackground(slot);
        }
        return outer;
    }
}
