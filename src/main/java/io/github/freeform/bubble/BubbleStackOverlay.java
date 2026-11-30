package io.github.freeform.bubble;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Native-Android-style bubble expansion.
 *
 * <p>Mirrors what the platform bubble stack does: the collapsed stack behind the main bubble
 * unfolds into a horizontal row (wrapping into a second row when needed) near the top of the
 * screen, over a dimmed background, with staggered Material motion. While it is open nothing
 * keeps animating; a tap on a bubble opens that notification/suggestion, a tap anywhere else
 * folds it back, and doing nothing for a moment folds it back into the stack.</p>
 */
final class BubbleStackOverlay extends View {

    /** 展开后每颗气泡跟随的内容面板数据。 */
    static final class Panel {
        final Drawable icon;
        final Drawable appIcon;
        final String appName;
        final String title;
        final String body;

        Panel(Drawable icon, Drawable appIcon, String appName, String title, String body) {
            this.icon = icon;
            this.appIcon = appIcon;
            this.appName = appName;
            this.title = title;
            this.body = body;
        }
    }

    private static final float BUBBLE_DP = 58f;
    private static final float GAP_DP = 10f;
    /** Distance of the row from the bottom edge (above the navigation bar / keyboard). */
    private static final float ROW_BOTTOM_DP = 84f;
    private static final int MAX_PER_ROW = 5;
    private static final long ENTER_DURATION_MS = 400L;
    private static final long EXIT_DURATION_MS = 260L;
    /** No interaction for this long folds the row back into the stack. */
    private static final long IDLE_COLLAPSE_MS = 4_200L;
    private static final PathInterpolator MATERIAL_DECELERATE =
            new PathInterpolator(0.05f, 0.70f, 0.10f, 1.00f);
    private static final PathInterpolator MATERIAL_ACCELERATE =
            new PathInterpolator(0.30f, 0.00f, 0.80f, 0.15f);

    private final WindowManager windowManager;
    private final WindowManager.LayoutParams params;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Panel> panels = new ArrayList<>();
    private final List<Drawable> icons = new ArrayList<>();
    private final Paint scrim = new Paint();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint highlight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint panelFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint panelStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new android.graphics.Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF panelRect = new RectF();
    private final RectF panelAnimRect = new RectF();
    private final RectF hitPanelRect = new RectF();
    private int panelTextPrimary = Color.WHITE;
    private int panelTextSecondary = 0xFFCCCCCC;
    private final RectF highlightBounds = new RectF();
    private final Path clip = new Path();
    private final float anchorX;
    private final float anchorY;
    private final float mainRadius;
    private final float mainOpacity;
    private final IntConsumer clickListener;
    private final Runnable collapsedListener;
    private final Runnable idleCollapseAction = this::dismiss;

    private ValueAnimator animator;
    private float progress;
    private int imeBottomInset;
    private int navigationBottomInset;
    private final Runnable insetPollAction = this::updateInsetAvoidance;
    private boolean attached;
    private MaterialPalette[] palettes;
    /** 面板取色用应用图标，气泡取色用小通知图标，两者分开。 */
    private MaterialPalette[] panelPalettes;
    /** 图标半径占气泡半径的比例，由主气泡的图标大小设置换算而来。 */
    private final float iconFraction;
    private final int overlayAlphaPercent;
    private boolean collapsing;
    private float panelReveal;
    private ValueAnimator panelAnimator;
    private int pressedIndex = -1;
    private float downX;
    private float downY;

    BubbleStackOverlay(Context context, List<Panel> values, Rect anchor,
                       float opacity, float iconFraction, int overlayAlphaPercent,
                       IntConsumer clickListener, Runnable collapsedListener) {
        super(context);
        this.iconFraction = iconFraction > 0f ? iconFraction : 0.69f;
        this.overlayAlphaPercent = Math.max(0, Math.min(70, overlayAlphaPercent));
        if (values != null) {
            for (Panel panel : values) {
                if (panel == null) continue;
                panels.add(panel);
                icons.add(panel.icon);
            }
        }
        palettes = new MaterialPalette[icons.size()];
        panelPalettes = new MaterialPalette[icons.size()];
        boolean dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        for (int i = 0; i < icons.size(); i++) {
            // 气泡本体与主气泡一致：跟随小通知图标
            MaterialPalette bubblePalette = MaterialPalette.fromIcon(icons.get(i), dark);
            palettes[i] = bubblePalette != null ? bubblePalette : MaterialPalette.resolve(context);
            // 内容面板：跟随应用图标
            Drawable appIcon = panels.get(i) == null ? null : panels.get(i).appIcon;
            MaterialPalette panelPalette = MaterialPalette.fromIcon(
                    appIcon != null ? appIcon : icons.get(i), dark);
            panelPalettes[i] = panelPalette != null ? panelPalette : MaterialPalette.resolve(context);
        }
        this.clickListener = clickListener;
        this.collapsedListener = collapsedListener;
        anchorX = anchor.centerX();
        anchorY = anchor.centerY();
        mainRadius = Math.max(dp(18f), Math.min(anchor.width(), anchor.height()) / 2f);
        mainOpacity = Math.max(0.35f, Math.min(1f, opacity));

        windowManager = context.getSystemService(WindowManager.class);
        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.setTitle("Bubble notification row");

        scrim.setColor(Color.BLACK);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(dp(1.5f));
        highlight.setStyle(Paint.Style.STROKE);
        highlight.setStrokeWidth(dp(1.2f));
        highlight.setStrokeCap(Paint.Cap.ROUND);
        pressPaint.setStyle(Paint.Style.FILL);
        pressPaint.setColor(Color.argb(40, 255, 255, 255));
        panelStroke.setStyle(Paint.Style.STROKE);
        panelStroke.setStrokeWidth(dp(1f));
        textPaint.setTextSize(dp(12.5f));
        textPaint.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
    }

    boolean show() {
        if (icons.isEmpty() || windowManager == null) return false;
        try {
            windowManager.addView(this, params);
            attached = true;
        } catch (Throwable error) {
            return false;
        }
        animateTo(1f, ENTER_DURATION_MS);
        handler.postDelayed(this::revealPanels, ENTER_DURATION_MS);
        armIdleCollapse();
        updateInsetAvoidance();
        return true;
    }

    /** Folds the row back into the stacked bubbles (also used when it is replaced). */
    void dismiss() {
        handler.removeCallbacks(idleCollapseAction);
        if (!attached || collapsing) return;
        collapsing = true;
        pressedIndex = -1;
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(progress, 0f);
        animator.setDuration(EXIT_DURATION_MS);
        animator.setInterpolator(MATERIAL_ACCELERATE);
        animator.addUpdateListener(value -> {
            progress = (float) value.getAnimatedValue();
            invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                removeImmediately();
            }
        });
        animator.start();
    }

    private void animateTo(float target, long duration) {
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(progress, target);
        animator.setDuration(duration);
        animator.setInterpolator(target > progress ? MATERIAL_DECELERATE : MATERIAL_ACCELERATE);
        animator.addUpdateListener(value -> {
            progress = (float) value.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    private void removeImmediately() {
        handler.removeCallbacksAndMessages(null);
        if (!attached) return;
        attached = false;
        try {
            windowManager.removeViewImmediate(this);
        } catch (Throwable ignored) {
        }
        if (collapsedListener != null) collapsedListener.run();
    }

    /**
     * 键盘（输入法）和导航条所占的高度。展开的一排气泡贴着屏幕下方，键盘弹出时必须整体上移，
     * 否则会被输入法挡住。
     */
    private void updateInsetAvoidance() {
        if (!attached) return;
        try {
            android.view.WindowMetrics metrics = windowManager.getCurrentWindowMetrics();
            WindowInsets insets = metrics.getWindowInsets();
            int ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
            boolean imeVisible = insets.isVisible(WindowInsets.Type.ime()) && ime > dp(48f);
            int navigation = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
            boolean changed = (imeVisible ? ime : 0) != imeBottomInset
                    || navigation != navigationBottomInset;
            imeBottomInset = imeVisible ? ime : 0;
            navigationBottomInset = navigation;
            if (changed) invalidate();
        } catch (Throwable ignored) {
        }
        handler.postDelayed(insetPollAction, 120L);
    }

    private void armIdleCollapse() {
        handler.removeCallbacks(idleCollapseAction);
        handler.postDelayed(idleCollapseAction, IDLE_COLLAPSE_MS);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float p = smooth(progress);
        // Dimmed background, like the platform bubble expanded view.
        scrim.setAlpha(Math.round(112f * p));
        canvas.drawRect(0f, 0f, getWidth(), getHeight(), scrim);

        // The source bubble fades away while the row takes over.
        drawSource(canvas, p);
        for (int index = icons.size() - 1; index >= 0; index--) {
            drawItem(canvas, index);
        }
    }

    private void drawSource(Canvas canvas, float p) {
        int alpha = Math.round(255f * mainOpacity * (1f - p));
        if (alpha <= 4) return;
        float radius = mainRadius * (1f - 0.16f * p);
        int layer = canvas.saveLayerAlpha(0f, 0f, getWidth(), getHeight(), alpha);
        MaterialPalette sourcePalette = palettes.length > 0 ? palettes[0] : null;
        glassFill(fill, sourcePalette, anchorX, anchorY, radius);
        canvas.drawCircle(anchorX, anchorY, radius, fill);
        fill.setShader(null);
        ring.setColor(ringColor(sourcePalette));
        canvas.drawCircle(anchorX, anchorY, radius - dp(1f), ring);
        canvas.restoreToCount(layer);
    }

    private void drawItem(Canvas canvas, int index) {
        float p = itemProgress(index);
        if (p <= 0.001f) return;
        float target = itemRadius();
        float radius = lerp(mainRadius, target, p);
        float x = lerp(anchorX, slotX(index), elastic(p));
        float y = lerp(anchorY, slotY(index), elastic(p));
        boolean pressed = index == pressedIndex;
        int layer = canvas.saveLayerAlpha(0f, 0f, getWidth(), getHeight(),
                Math.round(255f * Math.min(1f, p * 1.4f)));
        int save = canvas.save();
        canvas.scale(pressed ? 0.94f : 1f, pressed ? 0.94f : 1f, x, y);

        shadow.setShader(new RadialGradient(x, y + dp(3f), radius + dp(8f),
                Color.argb(84, 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y + dp(3f), radius + dp(8f), shadow);
        shadow.setShader(null);
        MaterialPalette itemPalette = index < palettes.length ? palettes[index] : null;
        glassFill(fill, itemPalette, x, y, radius);
        canvas.drawCircle(x, y, radius, fill);
        fill.setShader(null);
        ring.setColor(ringColor(itemPalette));
        canvas.drawCircle(x, y, radius - dp(1f), ring);
        if (pressed) canvas.drawCircle(x, y, radius, pressPaint);

        Drawable icon = icons.get(index);
        if (icon != null) {
            BubbleIconRenderer.draw(canvas, icon, x, y, radius * iconFraction, clip);
        }
        drawPanel(canvas, index, x, y, radius, p);
        canvas.restoreToCount(save);
        canvas.restoreToCount(layer);
    }

    private void drawPanel(Canvas canvas, int index, float x, float y, float radius, float p) {
        Panel panel = index < panels.size() ? panels.get(index) : null;
        if (panel == null) return;
        String title = safe(panel.title);
        String body = safe(panel.body);
        String app = safe(panel.appName);
        if (title.isEmpty() && body.isEmpty() && app.isEmpty()) return;

        float reveal = panelProgress(index);
        if (reveal <= 0.005f) return;
        RectF target = computePanelRect(index, x, y, radius);
        float far = easeOutCubic(Math.min(1f, reveal / 0.72f));
        float near = easeOutCubic(Math.max(0f, (reveal - 0.16f) / 0.84f));
        // 起始是气泡大小的圆，终态是面板矩形（与主浮层的 anchored rect 动画一致）
        float startSize = radius * 2f;
        RectF rect = panelAnimRect;
        rect.set(
                x - startSize / 2f + (target.left - (x - startSize / 2f)) * far,
                y - startSize / 2f + (target.top - (y - startSize / 2f)) * near,
                x + startSize / 2f + (target.right - (x + startSize / 2f)) * far,
                y + startSize / 2f + (target.bottom - (y + startSize / 2f)) * near);
        float corner = startSize / 2f + (dp(18f) - startSize / 2f) * easeOutCubic(reveal / 0.82f);
        float stretch = (float) Math.sin(Math.PI * Math.min(1f, reveal * 1.12f));
        int savePanel = canvas.save();
        canvas.scale(1f + 0.045f * stretch, 1f - 0.035f * stretch, rect.centerX(), rect.centerY());
        float contentAlpha = Math.max(0f, Math.min(1f, (reveal - 0.2f) / 0.58f));
        float inner = rect.width() - dp(20f);
        boolean dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;

        // 与主气泡内容浮层一致的背景：竖向渐变 + 1dp 描边 + 18dp 圆角。
        panelFill.setShader(new android.graphics.LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                dark ? new int[]{Color.rgb(57, 72, 84), Color.rgb(38, 52, 64), Color.rgb(27, 39, 49)}
                     : new int[]{Color.rgb(255, 255, 255), Color.rgb(235, 247, 252), Color.rgb(196, 222, 240)},
                null, Shader.TileMode.CLAMP));
        panelFill.setAlpha(238);
        int revealAlpha = Math.round(255f * Math.max(0f, Math.min(1f, reveal / 0.38f)));
        panelFill.setAlpha(revealAlpha);
        canvas.drawRoundRect(rect, corner, corner, panelFill);
        panelFill.setShader(null);
        MaterialPalette borderPalette = index < panelPalettes.length ? panelPalettes[index] : null;
        if (borderPalette == null) borderPalette = MaterialPalette.resolve(getContext());
        int borderBase = borderPalette.primary;
        panelStroke.setStrokeWidth(dp(1.05f));
        panelStroke.setColor(Color.argb(dark ? 96 : 116,
                Color.red(borderBase), Color.green(borderBase), Color.blue(borderBase)));
        panelStroke.setAlpha(revealAlpha);
        canvas.drawRoundRect(rect, corner, corner, panelStroke);
        if (overlayAlphaPercent > 0) {
            MaterialPalette alphaPalette = index < panelPalettes.length ? panelPalettes[index] : null;
            int tintBase = alphaPalette == null
                    ? (dark ? Color.rgb(49, 52, 61) : Color.rgb(247, 248, 252))
                    : alphaPalette.surfaceContainerHigh;
            panelFill.setShader(null);
            panelFill.setColor(Color.argb(Math.round(255f * overlayAlphaPercent / 100f),
                    Color.red(tintBase), Color.green(tintBase), Color.blue(tintBase)));
            float inset = dp(1.2f);
            float tintRadius = Math.max(1f, corner - inset);
            RectF tint = new RectF(rect.left + inset, rect.top + inset,
                    rect.right - inset, rect.bottom - inset);
            canvas.drawRoundRect(tint, tintRadius, tintRadius, panelFill);
        }

        float textX = rect.left + dp(10f);
        float lineMain = dp(13f) * 1.5f;
        String line1 = title.isEmpty() ? body : title;
        String line2 = title.isEmpty() ? "" : body;
        float blockHeight = line2.isEmpty() ? lineMain : lineMain * 2f;
        float topY = rect.top + (rect.height() - blockHeight) / 2f;

        int contentAlphaInt = Math.round(255f * contentAlpha);
        int sc = canvas.save();
        canvas.clipRect(rect);
        textPaint.setTextSize(dp(13f));
        textPaint.setAlpha(contentAlphaInt);
        textPaint.setColor(dark ? Color.rgb(241, 245, 248) : Color.rgb(24, 28, 32));
        canvas.drawText(ellipsize(line1, inner, textPaint),
                textX, topY + lineMain * 0.78f, textPaint);
        if (!line2.isEmpty()) {
            textPaint.setColor(dark ? Color.rgb(183, 198, 210) : Color.rgb(80, 88, 96));
            textPaint.setAlpha(contentAlphaInt);
            canvas.drawText(ellipsize(line2, inner, textPaint),
                    textX, topY + lineMain * 1.78f, textPaint);
        }
        canvas.restoreToCount(sc);
        canvas.restoreToCount(savePanel);
    }


    private static String safe(String value) {
        return value == null ? "" : value.replace('\n', ' ').trim();
    }

    private static String ellipsize(String value, float maxWidth, Paint paint) {
        if (value.isEmpty()) return "";
        if (paint.measureText(value) <= maxWidth) return value;
        int end = value.length();
        while (end > 1 && paint.measureText(value.substring(0, end) + "…") > maxWidth) end--;
        return value.substring(0, end) + "…";
    }


    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!attached || collapsing) return true;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                pressedIndex = hitIndex(event.getX(), event.getY());
                armIdleCollapse();
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(event.getX() - downX) > dp(12f)
                        || Math.abs(event.getY() - downY) > dp(12f)) {
                    if (pressedIndex >= 0) {
                        pressedIndex = -1;
                        invalidate();
                    }
                }
                armIdleCollapse();
                return true;
            case MotionEvent.ACTION_UP:
                int hit = hitIndex(event.getX(), event.getY());
                boolean sameTarget = hit >= 0 && hit == pressedIndex;
                pressedIndex = -1;
                invalidate();
                if (sameTarget && clickListener != null) {
                    clickListener.accept(hit);
                }
                dismiss();
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressedIndex = -1;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private int hitIndex(float x, float y) {
        if (progress < 0.85f) return -1;
        float radius = itemRadius() + dp(6f);
        for (int index = 0; index < panels.size(); index++) {
            float dx = x - slotX(index);
            float dy = y - slotY(index);
            if (dx * dx + dy * dy <= radius * radius) return index;
            if (panelRectFor(index).contains(x, y)) return index;
        }
        return -1;
    }

    /** 气泡完全展开后，面板依次从主气泡位置向两侧展开。 */
    private void revealPanels() {
        if (!attached || collapsing) return;
        if (panelAnimator != null) panelAnimator.cancel();
        panelAnimator = ValueAnimator.ofFloat(0f, 1f);
        // 与主浮层 show() 一致的 330ms、线性驱动，缓动在绘制时按浮层公式计算
        panelAnimator.setDuration(330L + Math.max(0, panels.size() - 1) * 70L);
        panelAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
        panelAnimator.addUpdateListener(animation -> {
            panelReveal = (float) animation.getAnimatedValue();
            invalidate();
        });
        panelAnimator.start();
    }

    /** 单条面板的展开进度：按索引错开，每条内部走浮层同款 0→1。 */
    private float panelProgress(int index) {
        float total = 1f + Math.max(0, panels.size() - 1) * 0.35f;
        float start = index * 0.35f / total;
        float span = 1f / total;
        return Math.max(0f, Math.min(1f, (panelReveal - start) / span));
    }

    private static float easeOutCubic(float value) {
        float inverse = 1f - Math.max(0f, Math.min(1f, value));
        return 1f - inverse * inverse * inverse;
    }

    /** 面板矩形：宽度固定 210dp，高度按标题+正文的实际行数算，避免"短粗"。 */
    private RectF computePanelRect(int index, float x, float y, float radius) {
        Panel panel = index < panels.size() ? panels.get(index) : null;
        if (panel == null) {
            hitPanelRect.setEmpty();
            return hitPanelRect;
        }
        // 宽度随文本长度变化，保持一行标题 + 一行正文的高度。
        float textWidth = Math.max(
                textPaint.measureText(ellipsize(safe(panel.title), dp(240f), textPaint)),
                textPaint.measureText(ellipsize(safe(panel.body), dp(240f), textPaint)));
        float width = Math.max(dp(120f), Math.min(dp(240f), textWidth + dp(26f)));
        float left = x + radius + dp(12f);
        if (left + width > getWidth() - dp(8f)) left = x - radius - dp(12f) - width;
        if (left < dp(8f)) left = dp(8f);
        // 高度与主浮层一致：浮层高度取 anchor.height()，也就是气泡本身的高度。
        float height = radius * 2f;
        hitPanelRect.set(left, y - height / 2f, left + width, y + height / 2f);
        return hitPanelRect;
    }

    private RectF panelRectFor(int index) {
        return computePanelRect(index, slotX(index), slotY(index), itemRadius());
    }


    /** Staggered item progress: the row unfolds bubble by bubble from the source. */
    private float itemProgress(int index) {
        float delay = Math.min(0.42f, 0.05f + index * 0.05f);
        float value = Math.max(0f, Math.min(1f, (progress - delay) / (1f - delay)));
        return smooth(value);
    }

    /** 展开气泡与主气泡同半径，随气泡大小设置联动。 */
    private float itemRadius() {
        return mainRadius;
    }

    private float itemStep() {
        return itemRadius() * 2f + dp(GAP_DP);
    }

    private int perRow() {
        float step = itemStep();
        int fit = (int) ((getWidth() - dp(20f)) / step);
        return Math.max(1, Math.min(MAX_PER_ROW, fit));
    }

    /** 展开后竖排：x 固定对齐主气泡中心，贴边时按半径留白。 */
    private float slotX(int index) {
        float width = getWidth() > 0 ? getWidth() : dp(400f);
        float margin = itemRadius() + dp(10f);
        return Math.max(margin, Math.min(width - margin, anchorX));
    }

    /** 从主气泡位置向上下两侧依次排开，越界按边距收拢。 */
    private float slotY(int index) {
        float step = itemRadius() * 2f + dp(14f);
        float height = getHeight() > 0 ? getHeight() : fallbackHeight();
        float margin = itemRadius() + dp(12f);
        // 第一颗占用主气泡原位，之后向上下两侧交替，避免中间空一格
        int k = (index + 1) / 2;
        float offset = index == 0 ? 0f : (index % 2 == 1 ? k : -k) * step;
        float y = anchorY + offset;
        if (y - itemRadius() < margin) y = margin + itemRadius();
        if (y + itemRadius() > height - margin) y = height - margin - itemRadius();
        return y;
    }

    private float fallbackHeight() {
        try {
            return windowManager.getCurrentWindowMetrics().getBounds().height();
        } catch (Throwable ignored) {
            return dp(800f);
        }
    }

    private float elastic(float value) {
        if (value <= 0f || value >= 1f) return value;
        float recoil = 0.07f * (float) Math.sin(Math.PI * value)
                * (float) Math.sin(Math.PI * 2.2f * value);
        return Math.max(0f, Math.min(1f, value + recoil));
    }

    private float smooth(float value) {
        float t = Math.max(0f, Math.min(1f, value));
        return t * t * (3f - 2f * t);
    }

    private float lerp(float start, float end, float fraction) {
        return start + (end - start) * fraction;
    }

    /** 与主气泡 coreGradient 同款：径向玻璃渐变。 */
    private void glassFill(Paint paint, MaterialPalette palette, float x, float y, float radius) {
        boolean dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int top = palette == null
                ? (dark ? Color.argb(210, 45, 60, 74) : Color.argb(206, 255, 255, 255))
                : Color.argb(dark ? 210 : 206, Color.red(palette.surfaceContainerHighest),
                        Color.green(palette.surfaceContainerHighest),
                        Color.blue(palette.surfaceContainerHighest));
        int bottom = palette == null
                ? (dark ? Color.argb(168, 24, 34, 44) : Color.argb(150, 226, 234, 242))
                : Color.argb(dark ? 168 : 150, Color.red(palette.surfaceContainer),
                        Color.green(palette.surfaceContainer),
                        Color.blue(palette.surfaceContainer));
        paint.setShader(new android.graphics.RadialGradient(
                x - radius * 0.24f, y - radius * 0.28f, radius * 1.35f,
                top, bottom, Shader.TileMode.CLAMP));
    }

    /** 与主气泡同一套取色：图标 → Monet 调色，深浅由当前模式决定。 */
    private int fillColor(MaterialPalette palette) {
        boolean dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int base = palette == null
                ? (dark ? Color.rgb(49, 52, 61) : Color.rgb(247, 248, 252))
                : palette.surfaceContainerHigh;
        return Color.argb(dark ? 231 : 222,
                Color.red(base), Color.green(base), Color.blue(base));
    }

    private int ringColor(MaterialPalette palette) {
        boolean dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int base = palette == null
                ? (dark ? Color.rgb(150, 160, 172) : Color.rgb(168, 178, 190))
                : palette.primary;
        return Color.argb(dark ? 176 : 168,
                Color.red(base), Color.green(base), Color.blue(base));
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
