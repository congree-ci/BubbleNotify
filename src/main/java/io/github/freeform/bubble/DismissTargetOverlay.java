package io.github.freeform.bubble;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.view.View;
import android.view.WindowManager;

/** 底部关闭靶：拖动气泡时出现，样式对齐 AOSP 原生气泡的 dismiss target。 */
final class DismissTargetOverlay extends View {
    private static final float RADIUS_DP = 34f;
    private static final float BOTTOM_DP = 96f;

    private final WindowManager windowManager;
    private final WindowManager.LayoutParams params;
    private final MaterialPalette palette;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean attached;
    private float appear;

    DismissTargetOverlay(Context context) {
        super(context);
        palette = MaterialPalette.resolve(context);
        windowManager = context.getSystemService(WindowManager.class);
        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        params.setTitle("Bubble dismiss target");
        fill.setStyle(Paint.Style.FILL);
        glyph.setStyle(Paint.Style.STROKE);
        glyph.setStrokeCap(Paint.Cap.ROUND);
    }

    void show() {
        if (attached || windowManager == null) return;
        try {
            windowManager.addView(this, params);
            attached = true;
            appear = 0f;
            animate().cancel();
            animate().alpha(1f).setDuration(120L).start();
            invalidate();
        } catch (Throwable ignored) {
        }
    }

    void hide() {
        if (!attached) return;
        animate().cancel();
        try {
            windowManager.removeViewImmediate(this);
        } catch (Throwable ignored) {
        }
        attached = false;
    }

    boolean isAttached() {
        return attached;
    }

    /** 靶心坐标（屏幕坐标）。 */
    void center(int[] out) {
        int width = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        int height = getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels;
        out[0] = width / 2;
        out[1] = height - Math.round(dp(BOTTOM_DP));
    }

    float radiusPx() {
        return dp(RADIUS_DP);
    }

    /** 命中高亮：靶放大一点、底色换 errorContainer。 */
    void setHighlighted(boolean highlighted) {
        if (this.highlighted == highlighted) return;
        this.highlighted = highlighted;
        animate().scaleX(highlighted ? 1.15f : 1f)
                .scaleY(highlighted ? 1.15f : 1f)
                .setDuration(140L)
                .start();
        invalidate();
    }

    private boolean highlighted;

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f;
        float cy = getHeight() - dp(BOTTOM_DP);
        float radius = dp(RADIUS_DP);
        int base = highlighted ? Color.rgb(179, 38, 30) : palette.surfaceContainerHighest;
        fill.setColor(Color.argb(235, Color.red(base), Color.green(base), Color.blue(base)));
        canvas.drawCircle(cx, cy, radius, fill);
        int fg = highlighted ? Color.WHITE : palette.onSurfaceVariant;
        glyph.setColor(fg);
        glyph.setStrokeWidth(dp(2.4f));
        float arm = radius * 0.34f;
        canvas.drawLine(cx - arm, cy - arm, cx + arm, cy + arm, glyph);
        canvas.drawLine(cx - arm, cy + arm, cx + arm, cy - arm, glyph);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
