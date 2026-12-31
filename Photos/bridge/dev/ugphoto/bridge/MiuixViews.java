package dev.ugphoto.bridge;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** View counterparts to MIUIX 0.9.4 Card, WindowDialog and TextField. */
final class MiuixViews {
    private final Activity host;
    final MiuixTheme colors;

    MiuixViews(Activity host) {
        this.host = host;
        colors = MiuixTheme.of(host);
    }

    private int dp(float value) { return ToolbarCustomization.dp(host, value); }

    static void medium(TextView text) {
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    void feedback(View view, int radius) {
        view.setForeground(new RippleDrawable(ColorStateList.valueOf(colors.ripple), null, rounded(Color.WHITE, radius)));
    }

    void cardRow(View view, int color, boolean first, boolean last) {
        float top = first ? dp(16) : 0, bottom = last ? dp(16) : 0;
        GradientDrawable row = rounded(color, 0);
        row.setCornerRadii(new float[]{top,top,top,top,bottom,bottom,bottom,bottom});
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(colors.ripple), row, null));
    }

    ImageView icon(String name, int color) {
        ImageView image = new ImageView(host);
        int id = host.getResources().getIdentifier(name, "drawable", "com.ugreen.pro");
        if (id != 0) image.setImageResource(id);
        image.setImageTintList(ColorStateList.valueOf(color));
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return image;
    }

    LinearLayout handle(String description) {
        LinearLayout grip = new LinearLayout(host);
        grip.setGravity(Gravity.CENTER);
        grip.setOrientation(LinearLayout.VERTICAL);
        grip.setContentDescription(description);
        grip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        for (int i = 0; i < 3; i++) {
            View line = new View(host);
            line.setBackground(rounded(colors.muted, 1));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(18), dp(1.7f));
            if (i > 0) params.topMargin = dp(3);
            grip.addView(line, params);
        }
        feedback(grip, 24);
        return grip;
    }

    void edgeToEdge(Window window, View surface, boolean sheet) {
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) window.setNavigationBarContrastEnforced(false);
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            // Both the editor and the sheet apply their insets before setContentView installs the decor.
            WindowInsetsController controller = window.getDecorView().getWindowInsetsController();
            int bars = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
            if (controller != null) controller.setSystemBarsAppearance(colors.dark ? 0 : bars, bars);
        } else {
            int layout = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (!colors.dark) layout |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            window.getDecorView().setSystemUiVisibility(layout);
        }
        surface.setOnApplyWindowInsetsListener((v, insets) -> {
            int side = sheet ? dp(16) : 0;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(side + bars.left, sheet ? 0 : bars.top, side + bars.right, bars.bottom);
            } else {
                v.setPadding(side + insets.getSystemWindowInsetLeft(), sheet ? 0 : insets.getSystemWindowInsetTop(),
                        side + insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
    }

    private TextView button(String label, int ink, int fill, Dialog dialog, Runnable click) {
        TextView button = ToolbarCustomization.text(host, label, 17, ink);
        medium(button);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setBackground(rounded(fill, 16));
        feedback(button, 16);
        button.setOnClickListener(v -> {
            dialog.dismiss();
            if (click != null) click.run();
        });
        return button;
    }

    void dialog(String title, String message, EditText input, String action, Runnable submit, Runnable remove) {
        Dialog dialog = new Dialog(host, colors.dark ? android.R.style.Theme_Material_Dialog_NoActionBar
                : android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        dialog.setOwnerActivity(host);
        dialog.setCanceledOnTouchOutside(true);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.32f);
        Configuration config = host.getResources().getConfiguration();
        if (config.screenWidthDp < 840 || config.screenHeightDp < 480) {
            window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            WindowManager.LayoutParams params = window.getAttributes();
            params.y = dp(12);
            window.setAttributes(params);
        }
        ScrollView body = new ScrollView(host);
        body.setBackground(rounded(colors.surface, 32));
        body.setClipToOutline(true);
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(24), dp(24), dp(24));
        body.addView(box, MATCH_PARENT, WRAP_CONTENT);
        TextView heading = ToolbarCustomization.text(host, title, 18, colors.text);
        medium(heading);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(0, 0, 0, dp(12));
        box.addView(heading);
        if (message != null) {
            TextView summary = ToolbarCustomization.text(host, message, 16, colors.secondary);
            summary.setGravity(Gravity.CENTER);
            box.addView(summary);
        }
        if (input != null) {
            input.setTextColor(colors.text);
            input.setTextSize(17);
            input.setContentDescription("收藏名称");
            input.setImeOptions(EditorInfo.IME_ACTION_DONE);
            GradientDrawable focused = rounded(colors.surfaceVariant, 16);
            focused.setStroke(dp(2), colors.primary);
            StateListDrawable states = new StateListDrawable();
            states.addState(new int[]{android.R.attr.state_focused}, focused);
            states.addState(new int[0], rounded(colors.surfaceVariant, 16));
            input.setBackground(states);
            input.setPadding(dp(16), dp(16), dp(16), dp(16));
            box.addView(input, MATCH_PARENT, WRAP_CONTENT);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        LinearLayout buttons = new LinearLayout(host);
        buttons.setPadding(0, dp(20), 0, 0);
        buttons.addView(button("取消", colors.text, colors.surfaceVariant, dialog, null),
                new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        TextView ok = button(action, colors.onPrimary, colors.primary, dialog, submit);
        LinearLayout.LayoutParams positive = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        positive.setMarginStart(dp(12));
        buttons.addView(ok, positive);
        box.addView(buttons);
        if (remove != null) {
            LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            row.topMargin = dp(8);
            box.addView(button("移除收藏", colors.danger, Color.TRANSPARENT, dialog, remove), row);
        }
        dialog.setContentView(body);
        int width = Math.min(dp(420), host.getWindow().getDecorView().getWidth() - dp(24));
        window.setLayout(width, WRAP_CONTENT);
        if (input != null) {
            input.setOnEditorActionListener((v, id, event) -> id == EditorInfo.IME_ACTION_DONE && ok.performClick());
            input.requestFocus();
        }
        dialog.show();
    }
}
