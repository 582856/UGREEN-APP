package zephyr.ugmanga;

import android.app.Activity;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.text.method.TransformationMethod;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

final class MangaReaderRail implements SensorEventListener, ViewTreeObserver.OnPreDrawListener {
    private static final int GRIP = 33171120;
    final Activity activity;
    private final FrameLayout panel;
    private final LinearLayout row, progress, icons;
    private final View slider, hint;
    private final SensorManager sensors;
    private final float density;
    private boolean left, listening, dragging;
    private float fingerY;
    private final int[] location = new int[2];

    static MangaReaderRail attach(Activity activity) {
        // Only the native reader in the pinned 41461 APK uses this menu hierarchy.
        FrameLayout panel = activity.findViewById(0x7f0a098d);
        if (panel == null) return null;
        return new MangaReaderRail(activity, panel);
    }

    private MangaReaderRail(Activity a, FrameLayout panel) {
        activity = a;
        this.panel = panel;
        density = a.getResources().getDisplayMetrics().density;
        row = panel.findViewById(0x7f0a0980);
        progress = panel.findViewById(0x7f0a098b);
        icons = panel.findViewById(0x7f0a0994);
        slider = panel.findViewById(0x7f0a0a84);
        hint = a.findViewById(0x7f0a0a82);
        verticalPages(a.findViewById(0x7f0a00bb));
        panel.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getWidth()/2f);
            }
        });
        panel.setClipToOutline(true);
        slider.setOnTouchListener((v,event) -> {
            int action = event.getActionMasked();
            dragging = action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL;
            fingerY = event.getRawY();
            return false;
        });
        panel.getViewTreeObserver().addOnPreDrawListener(this);
        sensors = a.getSystemService(SensorManager.class);
        try {
            Sensor grip = sensors == null ? null : sensors.getDefaultSensor(GRIP);
            if (grip != null) listening = sensors.registerListener(this, grip, SensorManager.SENSOR_DELAY_UI);
        } catch (RuntimeException ignored) { listening = false; }
        Log.i("UgMangaRail", "grip registered=" + listening);
        panel.requestLayout();
    }

    private int dp(int value) { return Math.round(value * density); }

    // Transform only the displayed separator so native page updates and accessibility
    // retain the full page range, including double-page and split-page labels.
    static final class PageLines implements TransformationMethod {
        @Override public CharSequence getTransformation(CharSequence source, View view) {
            if (source == null) return null;
            String label = source.toString();
            int slash = label.lastIndexOf('/');
            return slash < 0 ? source : label.substring(0, slash) + "\n" + label.substring(slash+1);
        }

        @Override public void onFocusChanged(View v, CharSequence text, boolean focused, int direction, Rect rect) {}
    }

    private void verticalPages(TextView pages) {
        if (pages == null || pages.getTransformationMethod() instanceof PageLines) return;
        pages.setTransformationMethod(new PageLines());
        pages.setGravity(Gravity.CENTER);
        pages.setIncludeFontPadding(false);
        pages.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        pages.setLineSpacing(dp(10), 1f);
        pages.setMinWidth(dp(46));
        pages.setPaddingRelative(dp(6), dp(9), dp(6), dp(9));
        LayerDrawable separator = new LayerDrawable(new Drawable[]{new ColorDrawable(pages.getCurrentTextColor())});
        separator.setLayerSize(0, dp(24), dp(1));
        separator.setLayerGravity(0, Gravity.CENTER);
        separator.setAlpha(150);
        pages.setForeground(separator);
    }

    static boolean isLeftPosture(float posture) { return posture == 1f; }

    @Override public void onSensorChanged(SensorEvent event) {
        if (!listening || event.sensor.getType() != GRIP) return;
        boolean next = event.values.length > 0 && isLeftPosture(event.values[0]);
        if (left == next) return;
        left = next;
        panel.invalidate();
    }

    @Override public void onAccuracyChanged(Sensor s, int accuracy) {}

    @Override public boolean onPreDraw() {
        if (!panel.isShown()) return true;
        View host = (View) panel.getParent();
        int h = host.getHeight();
        if (h == 0) return true;
        int length = Math.min(dp(660), h - Math.min(dp(202), h / 4));
        int side = left ? Gravity.LEFT : Gravity.RIGHT;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) panel.getLayoutParams();
        LinearLayout.LayoutParams iconLp = (LinearLayout.LayoutParams) icons.getChildAt(0).getLayoutParams();
        // The reader resets these parameters after rotation and page-mode changes.
        if (!dragging && (lp.height != length || lp.gravity != (side | Gravity.CENTER_VERTICAL)
                || row.getOrientation() != LinearLayout.HORIZONTAL || iconLp.width != dp(48))) {
            layoutRail(length, side);
            return false;
        }
        if (dragging && hint.getVisibility() == View.VISIBLE) {
            host.getLocationOnScreen(location);
            float x = panel.getLeft() > 0.5f*host.getWidth()
                    ? panel.getLeft() - hint.getWidth() - dp(12) : panel.getRight() + dp(12);
            hint.setX(x);
            hint.setY(Math.max(0, Math.min(h-hint.getHeight(), fingerY-location[1]-hint.getHeight()/2f)));
        }
        return true;
    }

    private void layoutRail(int length, int side) {
        int width = dp(60), slot = dp(48);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, length, side | Gravity.CENTER_VERTICAL);
        lp.setMargins(dp(14), 0, dp(14), 0);
        panel.setLayoutParams(lp);
        // Keep the native progress view and its input mapping in the same coordinate space.
        row.setLayoutParams(new FrameLayout.LayoutParams(length, width, Gravity.CENTER));
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), 0, dp(8), 0);
        row.setRotation(90);
        progress.setLayoutParams(new LinearLayout.LayoutParams(0, slot, 1));
        progress.setPadding(0, 0, 0, 0);
        icons.setLayoutParams(new LinearLayout.LayoutParams(-2, slot));
        icons.setGravity(Gravity.CENTER_VERTICAL);
        icons.setPadding(0, 0, 0, 0);
        for (int i=0; i<icons.getChildCount(); i++) {
            ImageView button = (ImageView) icons.getChildAt(i);
            button.setLayoutParams(new LinearLayout.LayoutParams(slot, slot));
            button.setRotation(-90);
            int pad = dp(12);
            button.setPadding(pad, pad, pad, pad);
            button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        }
    }

    void close() {
        if (listening) sensors.unregisterListener(this);
        listening = false;
        slider.setOnTouchListener(null);
        panel.getViewTreeObserver().removeOnPreDrawListener(this);
    }
}
