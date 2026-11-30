package io.github.freeform.bubble;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** Draws notification icons through a subtle convex-bubble lens. */
final class BubbleIconRenderer {
    private static final int MESH = 8;
    private static final Paint PAINT = new Paint(Paint.ANTI_ALIAS_FLAG
            | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private static final WeakHashMap<Drawable, Map<Integer, Bitmap>> CACHE = new WeakHashMap<>();

    private BubbleIconRenderer() {
    }

    static void draw(Canvas canvas, Drawable drawable, float centerX, float centerY,
                     float radius, Path clip) {
        if (drawable == null || radius <= 0f) return;
        int size = Math.max(2, Math.round(radius * 2f));
        Bitmap bitmap = bitmapFor(drawable, size);
        // 平面绘制：不再做球面/透镜网格变形，直线保持直线。
        clip.reset();
        clip.addCircle(centerX, centerY, radius, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clip);
        canvas.drawBitmap(bitmap, centerX - radius, centerY - radius, PAINT);
        canvas.restoreToCount(save);
    }

    private static synchronized Bitmap bitmapFor(Drawable drawable, int size) {
        Map<Integer, Bitmap> sizes = CACHE.get(drawable);
        if (sizes == null) {
            sizes = new HashMap<>();
            CACHE.put(drawable, sizes);
        }
        Bitmap cached = sizes.get(size);
        if (cached != null && !cached.isRecycled()) return cached;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        drawable.setBounds(0, 0, size, size);
        drawable.draw(canvas);
        sizes.put(size, bitmap);
        return bitmap;
    }
}
