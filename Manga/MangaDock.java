package zephyr.ugmanga;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.io.InputStream;

final class MangaDock extends FrameLayout {
    private static final String[] ICONS = {"home", "history", "me"};
    private final float scale = getResources().getDisplayMetrics().density;
    private final TextView[] buttons = new TextView[3];
    private final Drawable[][] icons = new Drawable[3][2];
    private final FrameLayout pill;
    private final View indicator;
    private final boolean dark;
    private final int base;
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final PathInterpolator curve = new PathInterpolator(.28f,.74f,.22f,1);
    private ValueAnimator slide;
    private View shelf;
    private int bottom, selected = -1;
    private boolean keyboard;

    private int dp(float n) { return Math.round(n * scale); }

    private GradientDrawable rounded(int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(40));
        return d;
    }

    MangaDock(Activity activity) throws IOException {
        super(activity);
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        base = dark ? 0xff141518 : 0xfff7f8fc;
        String[] titles = {"首页", "最近", "我的"};
        String path = "flutter_assets/packages/ug_comic/assets/images/" + (dark ? "dark" : "light") + "/comic_tab_";
        pill = new FrameLayout(activity);
        GradientDrawable shell = rounded(dark ? 0xf52a2b2f : 0xfaffffff);
        shell.setStroke(dp(.7f), dark ? 0x45ffffff : 0xeeffffff);
        pill.setBackground(shell);
        setWillNotDraw(false);
        shadow.setColor(dark ? 0xff26272b : 0xffffffff);
        shadow.setShadowLayer(dp(9),0,dp(3),dark ? 0x65000000 : 0x34303c50);
        addView(pill, new LayoutParams(dp(260), dp(60), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        indicator = new View(activity);
        indicator.setBackground(rounded(dark ? 0xff41483f : 0xffe8f4df));
        pill.addView(indicator, new LayoutParams(0, dp(50), Gravity.CENTER_VERTICAL | Gravity.LEFT));
        LinearLayout row = new LinearLayout(activity);
        row.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        row.setPadding(dp(5), 0, dp(5), 0);
        pill.addView(row, new LayoutParams(-1,-1));
        for (int i=0; i<3; i++) {
            for (int s=0; s<2; s++) {
                try (InputStream stream = activity.getAssets().open(path + ICONS[i] + (s == 1 ? "_s" : "_n") + ".webp")) {
                    BitmapDrawable icon = new BitmapDrawable(getResources(), BitmapFactory.decodeStream(stream));
                    icon.setBounds(0,0,dp(22),dp(22));
                    if (s == 0) {
                        float tone = dark ? 199 : 91;
                        icon.setColorFilter(new ColorMatrixColorFilter(new float[]{
                                0,0,0,0,tone, 0,0,0,0,tone+5, 0,0,0,0,tone+12, 0,0,0,2.95f,0}));
                    }
                    icons[i][s] = icon;
                }
            }
            int index = i;
            TextView button = buttons[i] = new TextView(activity);
            button.setText(titles[i]);
            button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 11);
            button.setSingleLine();
            button.setIncludeFontPadding(false);
            button.setPadding(0,dp(11),0,dp(11));
            button.setCompoundDrawablePadding(dp(2));
            button.setGravity(Gravity.CENTER);
            button.setOnClickListener(v -> tap(index));
            row.addView(button, new LinearLayout.LayoutParams(0,-1,1));
        }
        pill.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (r-l != or-ol) position(false);
        });
        setVisibility(GONE);
        updateInsets(activity.getWindow().getDecorView().getRootWindowInsets());
        activity.addContentView(this, new LayoutParams(-1,dp(112),Gravity.BOTTOM | Gravity.LEFT));
        requestApplyInsets();
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        c.drawRoundRect(pill.getLeft(), pill.getTop(), pill.getRight(), pill.getBottom(), dp(30), dp(30), shadow);
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        updateInsets(insets);
        return insets;
    }

    private void updateInsets(WindowInsets insets) {
        if (insets == null || (getBackground() != null && bottom == insets.getSystemWindowInsetBottom())) return;
        bottom = insets.getSystemWindowInsetBottom();
        keyboard = bottom > dp(90);
        if (!keyboard) {
            LayoutParams lp = (LayoutParams) pill.getLayoutParams();
            lp.bottomMargin = bottom + dp(10);
            pill.setLayoutParams(lp);
            // The Flutter bar is 56dp high, plus its system gesture inset.
            int height = bottom + dp(98);
            float end = 1f - (bottom + dp(14)) / (float) height;
            GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{base & 0x00ffffff, (base & 0x00ffffff) | 0x75000000, base, base});
            if (Build.VERSION.SDK_INT >= 29)
                shade.setColors(new int[]{base & 0xffffff, (base & 0xffffff) | 0x75000000, base, base},
                        new float[]{0, end*.58f, end, 1});
            setBackground(shade);
        }
        if (getParent() != null) bind(shelf, selected, getLayoutParams().width);
    }

    private void extend(View v, boolean extend) {
        if (v == null || !(v.getLayoutParams() instanceof LayoutParams)) return;
        LayoutParams lp = (LayoutParams) v.getLayoutParams();
        int margin = extend ? -dp(44) : 0;
        if (lp.bottomMargin != margin) {
            lp.bottomMargin = margin;
            v.setLayoutParams(lp);
        }
    }

    void prepareShelf(View target) {
        extend(target, !keyboard);
    }

    void bind(View target, int tab, int width) {
        if (shelf != target) {
            if (slide != null) slide.cancel();
            extend(shelf, false);
        }
        shelf = target;
        boolean visible = shelf != null && !keyboard;
        extend(shelf, visible);
        setVisibility(visible ? VISIBLE : GONE);
        if (!visible) return;
        FrameLayout.LayoutParams lp = (LayoutParams) getLayoutParams();
        int h = bottom + dp(98);
        if (lp.width != width || lp.height != h) {
            lp.width = width;
            lp.height = h;
            setLayoutParams(lp);
        }
        select(Math.max(0, tab), false);
    }

    private void position(boolean animated) {
        if (pill.getWidth() == 0 || selected < 0) return;
        float slot = (pill.getWidth()-2*dp(5))/3f;
        LayoutParams lp = (LayoutParams) indicator.getLayoutParams();
        if (lp.width != Math.round(slot)) {
            lp.width = Math.round(slot);
            indicator.setLayoutParams(lp);
        }
        float x = dp(5) + slot*selected;
        indicator.animate().cancel();
        if (animated) indicator.animate().translationX(x).setDuration(325)
                .setInterpolator(curve).start();
        else indicator.setTranslationX(x);
    }

    private void select(int tab, boolean animated) {
        if (selected == tab) return;
        selected = tab;
        for (int i=0; i<3; i++) {
            boolean active = i == tab;
            TextView t = buttons[i];
            t.setSelected(active);
            t.setTextColor(active ? (dark ? 0xffdbffc9 : 0xff264a1b) : (dark ? 0xffc0c3ca : 0xff555b63));
            t.setTypeface(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL);
            t.setCompoundDrawables(null, icons[i][active ? 1 : 0], null, null);
        }
        position(animated);
    }

    private void tap(int tab) {
        if (shelf == null || !shelf.isShown()) return;
        if (slide != null) slide.cancel();
        if (tab != selected && shelf.getParent() instanceof FrameLayout) {
            View page = shelf;
            ImageView old = MangaSplit.hold((FrameLayout)page.getParent(), page);
            if (old != null) {
                int distance = page.getWidth() * Integer.signum(tab - selected);
                slide = ValueAnimator.ofFloat(0, 1);
                slide.setStartDelay(40);
                slide.setDuration(355);
                slide.setInterpolator(curve);
                slide.addUpdateListener(a -> {
                    float t = (float)a.getAnimatedValue();
                    old.setTranslationX(Math.round(-distance*t));
                    page.setTranslationX(Math.round(distance*(1-t)));
                });
                slide.addListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator a) {
                        page.setTranslationX(0);
                        MangaSplit.drop(old);
                        slide = null;
                    }
                });
                slide.start();
            }
        }
        // Route each button to the existing Flutter tab so its navigation stack stays intact.
        float x = shelf.getWidth() * (tab + .5f) / 3f;
        float y = shelf.getHeight() - bottom - dp(28);
        long now = SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent e = MotionEvent.obtain(now, now + action, action, x, y, 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try { shelf.onTouchEvent(e); } finally { e.recycle(); }
        }
        select(tab, true);
    }

    int current() { return selected; }

    @Override public boolean onTouchEvent(MotionEvent event) {
        return event.getY() >= getHeight()-bottom-dp(14);
    }

    void close() {
        if (slide != null) slide.cancel();
        extend(shelf, false);
        if (getParent() != null) ((ViewGroup)getParent()).removeView(this);
    }
}
