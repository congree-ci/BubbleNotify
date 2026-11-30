package io.github.freeform.bubble;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** 设置页用的线性图标：不新增资源文件，全部用 Path 画，尺寸按 dp 缩放。 */
final class BubbleIcons {

    static final int SWITCH = 0;
    static final int APPEARANCE = 1;
    static final int CONTENT = 2;
    static final int BUBBLE = 3;
    static final int RULES = 4;
    static final int HELP = 5;
    static final int BACK = 6;
    static final int CHEVRON = 7;
    static final int SUGGEST = 8;

    private BubbleIcons() { }

    static Drawable create(int id, int color, float sizePx) {
        return new LineIcon(id, color, sizePx);
    }

    private static final class LineIcon extends Drawable {
        private final int id;
        private final float size;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        LineIcon(int id, int color, float sizePx) {
            this.id = id;
            this.size = sizePx;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1.5f, sizePx * 0.075f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height());
            if (s <= 0f) return;
            float left = b.left + (b.width() - s) / 2f;
            float top = b.top + (b.height() - s) / 2f;
            int save = canvas.save();
            canvas.translate(left, top);
            canvas.scale(s / 24f, s / 24f);
            paint.setStrokeWidth(24f * 0.075f);
            Path path = new Path();
            switch (id) {
                case SWITCH:
                    path.moveTo(8f, 7f);
                    path.lineTo(4f, 12f);
                    path.lineTo(8f, 17f);
                    path.moveTo(16f, 7f);
                    path.lineTo(20f, 12f);
                    path.lineTo(16f, 17f);
                    canvas.drawPath(path, paint);
                    break;
                case APPEARANCE:
                    canvas.drawCircle(12f, 12f, 8f, paint);
                    canvas.drawCircle(12f, 12f, 3.2f, paint);
                    break;
                case CONTENT:
                    canvas.drawRoundRect(new RectF(4f, 4f, 20f, 20f), 4f, 4f, paint);
                    path.moveTo(7f, 9f);
                    path.lineTo(17f, 9f);
                    path.moveTo(7f, 13f);
                    path.lineTo(17f, 13f);
                    path.moveTo(7f, 17f);
                    path.lineTo(13f, 17f);
                    canvas.drawPath(path, paint);
                    break;
                case BUBBLE:
                    canvas.drawCircle(12f, 12f, 8f, paint);
                    canvas.drawCircle(18f, 18f, 3f, paint);
                    break;
                case RULES:
                    path.moveTo(5f, 7f);
                    path.lineTo(19f, 7f);
                    path.moveTo(8f, 12f);
                    path.lineTo(19f, 12f);
                    path.moveTo(11f, 17f);
                    path.lineTo(19f, 17f);
                    canvas.drawPath(path, paint);
                    break;
                case HELP:
                    canvas.drawCircle(12f, 12f, 8f, paint);
                    path.moveTo(9.6f, 9.6f);
                    path.cubicTo(9.6f, 7.4f, 14.4f, 7.4f, 14.4f, 9.8f);
                    path.cubicTo(14.4f, 11.6f, 12f, 11.6f, 12f, 13.4f);
                    canvas.drawPath(path, paint);
                    canvas.drawCircle(12f, 16.6f, 0.6f, paint);
                    break;
                case BACK:
                    path.moveTo(15f, 5f);
                    path.lineTo(8f, 12f);
                    path.lineTo(15f, 19f);
                    canvas.drawPath(path, paint);
                    break;
                case SUGGEST:
                    path.moveTo(12f, 4f);
                    path.lineTo(14.2f, 9.4f);
                    path.lineTo(20f, 10f);
                    path.lineTo(15.6f, 13.8f);
                    path.lineTo(16.9f, 19.6f);
                    path.lineTo(12f, 16.6f);
                    path.lineTo(7.1f, 19.6f);
                    path.lineTo(8.4f, 13.8f);
                    path.lineTo(4f, 10f);
                    path.lineTo(9.8f, 9.4f);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;
                case CHEVRON:
                default:
                    path.moveTo(10f, 6f);
                    path.lineTo(16f, 12f);
                    path.lineTo(10f, 18f);
                    canvas.drawPath(path, paint);
                    break;
            }
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }

        @Override public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

        @Override public int getIntrinsicWidth() { return Math.round(size); }

        @Override public int getIntrinsicHeight() { return Math.round(size); }
    }
}
