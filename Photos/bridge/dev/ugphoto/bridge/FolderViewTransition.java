package dev.ugphoto.bridge;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.PixelCopy;
import android.view.animation.DecelerateInterpolator;
import java.util.IdentityHashMap;
import java.util.Map;

/** Transient, in-memory shared-photo transition across the two different folder layouts. */
final class FolderViewTransition extends View implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    static final class Frame {
        Bitmap bitmap;
        final RectF viewport;
        final IdentityHashMap<Object, RectF> tiles;
        Frame(Bitmap bitmap, RectF viewport, IdentityHashMap<Object, RectF> tiles) {
            this.bitmap = bitmap; this.viewport = viewport; this.tiles = tiles;
        }
    }
    interface Target { Frame capture() throws Exception; }
    private final ViewGroup root;
    private final Frame before;
    private final Target target;
    private final Runnable complete;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF destination = new RectF();
    private final Runnable timeout = this::finish;
    private Frame after;
    private ValueAnimator animator;
    private float fraction;
    private boolean finished;
    private boolean copying;

    FolderViewTransition(Activity activity, Frame before, Target target, Runnable change, Runnable complete) {
        super(activity);
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        this.root = root; this.before = before; this.target = target; this.complete = complete;
        layout(0, 0, root.getWidth(), root.getHeight());
        root.addOnAttachStateChangeListener(this);
        // Composition can be delayed or the Activity can disappear; never leave a frozen overlay.
        root.postDelayed(timeout, 1200);
        before.bitmap = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        copying = true;
        // PixelCopy supports the hardware-backed thumbnails used by the native Compose grid.
        try { PixelCopy.request(activity.getWindow(), before.bitmap, result -> {
            copying = false;
            if (finished) { before.bitmap.recycle(); return; }
            if (result != PixelCopy.SUCCESS) {
                Log.w("UgPhotoFolderTimeline", "Boundary capture failed: " + result);
                change.run(); finish(); return;
            }
            root.getOverlay().add(this);
            root.getViewTreeObserver().addOnPreDrawListener(this);
            change.run(); root.invalidate();
        }, new Handler(Looper.getMainLooper())); }
        catch (RuntimeException e) {
            copying = false;
            Log.w("UgPhotoFolderTimeline", "Boundary capture skipped: " + e.getClass().getSimpleName());
            root.post(() -> { if (!finished) { change.run(); finish(); } });
        }
    }

    @Override public boolean onPreDraw() {
        if (finished || after != null) return true;
        try {
            after = target.capture();
            if (after == null) return true;
            removeDrawListener();
            root.removeCallbacks(timeout);
            root.postDelayed(timeout, 1200);
            int matching = 0;
            for (Object item : before.tiles.keySet()) if (after.tiles.containsKey(item)) matching++;
            Log.i("UgPhotoFolderTimeline", "boundary animation items=" + matching);
            animator = ValueAnimator.ofFloat(0, 1);
            animator.setDuration(320);
            animator.setInterpolator(new DecelerateInterpolator());
            animator.addUpdateListener(value -> { fraction = (Float) value.getAnimatedValue(); invalidate(); });
            animator.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) { finish(); }
            });
            animator.start();
        } catch (Exception e) {
            Log.w("UgPhotoFolderTimeline", "Boundary animation skipped: " + e.getClass().getSimpleName());
            finish();
        }
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (finished) return;
        canvas.save();
        canvas.clipRect(before.viewport);
        if (after == null) canvas.drawBitmap(before.bitmap, 0, 0, paint);
        else {
            int background = before.bitmap.getPixel(0, Math.max(0, (int) before.viewport.top - 1));
            float remaining = Math.min(1, (1 - fraction) / .2f);
            paint.setColor(background);
            for (Map.Entry<Object, RectF> tile : before.tiles.entrySet()) {
                RectF end = after.tiles.get(tile.getKey());
                if (end == null) continue;
                paint.setAlpha(Math.round(255 * (1 - fraction)));
                canvas.drawRect(tile.getValue(), paint);
                paint.setAlpha(Math.round(255 * remaining));
                canvas.drawRect(end, paint);
            }
            background(canvas, before, 1 - fraction);
            for (Map.Entry<Object, RectF> tile : before.tiles.entrySet()) {
                RectF end = after.tiles.get(tile.getKey());
                if (end == null) continue;
                RectF start = tile.getValue();
                destination.set(lerp(start.left, end.left), lerp(start.top, end.top),
                        lerp(start.right, end.right), lerp(start.bottom, end.bottom));
                paint.setAlpha(Math.round(255 * remaining));
                canvas.drawBitmap(before.bitmap, pixels(start), destination, paint);
            }
        }
        paint.setAlpha(255);
        canvas.restore();
    }

    private void background(Canvas canvas, Frame frame, float alpha) {
        canvas.save();
        // Remove matched photos from each background so their moving copies never appear twice.
        for (Map.Entry<Object, RectF> tile : frame.tiles.entrySet())
            if (before.tiles.containsKey(tile.getKey()) && after.tiles.containsKey(tile.getKey())) canvas.clipOutRect(tile.getValue());
        paint.setAlpha(Math.round(255 * alpha));
        canvas.drawBitmap(frame.bitmap, 0, 0, paint);
        canvas.restore();
    }
    private float lerp(float from, float to) { return from + (to - from) * fraction; }
    private static Rect pixels(RectF rect) {
        return new Rect(Math.round(rect.left), Math.round(rect.top), Math.round(rect.right), Math.round(rect.bottom));
    }
    private void removeDrawListener() {
        ViewTreeObserver observer = root.getViewTreeObserver();
        if (observer.isAlive()) observer.removeOnPreDrawListener(this);
    }
    void finish() {
        if (finished) return;
        finished = true;
        removeDrawListener(); root.removeCallbacks(timeout); root.removeOnAttachStateChangeListener(this);
        if (animator != null) animator.cancel();
        root.getOverlay().remove(this);
        if (!copying && before.bitmap != null) before.bitmap.recycle();
        complete.run();
    }
    @Override public void onViewAttachedToWindow(View view) { }
    @Override public void onViewDetachedFromWindow(View view) { finish(); }
}
