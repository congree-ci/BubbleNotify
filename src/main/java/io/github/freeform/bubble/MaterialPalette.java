package io.github.freeform.bubble;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

/**
 * Material 3 调色板，优先从系统 Monet 动态取色（Android 12+），
 * 取不到或系统版本较低时回退到青绿色静态色板。
 * 同时根据当前昼夜模式决定表面/容器深浅。
 */
final class MaterialPalette {
    final int primary;
    final int onPrimary;
    final int primaryContainer;
    final int onPrimaryContainer;
    final int secondaryContainer;
    final int onSecondaryContainer;
    final int tertiaryContainer;
    final int onTertiaryContainer;
    final int surface;
    final int surfaceContainerLow;
    final int surfaceContainer;
    final int surfaceContainerHigh;
    final int surfaceContainerHighest;
    final int onSurface;
    final int onSurfaceVariant;
    final int outline;
    final int outlineVariant;
    final boolean dark;

    private MaterialPalette(int primary, int onPrimary, int primaryContainer,
                            int onPrimaryContainer, int secondaryContainer,
                            int onSecondaryContainer, int tertiaryContainer,
                            int onTertiaryContainer, int surface, int surfaceContainerLow,
                            int surfaceContainer, int surfaceContainerHigh,
                            int surfaceContainerHighest, int onSurface, int onSurfaceVariant,
                            int outline, int outlineVariant, boolean dark) {
        this.primary = primary;
        this.onPrimary = onPrimary;
        this.primaryContainer = primaryContainer;
        this.onPrimaryContainer = onPrimaryContainer;
        this.secondaryContainer = secondaryContainer;
        this.onSecondaryContainer = onSecondaryContainer;
        this.tertiaryContainer = tertiaryContainer;
        this.onTertiaryContainer = onTertiaryContainer;
        this.surface = surface;
        this.surfaceContainerLow = surfaceContainerLow;
        this.surfaceContainer = surfaceContainer;
        this.surfaceContainerHigh = surfaceContainerHigh;
        this.surfaceContainerHighest = surfaceContainerHighest;
        this.onSurface = onSurface;
        this.onSurfaceVariant = onSurfaceVariant;
        this.outline = outline;
        this.outlineVariant = outlineVariant;
        this.dark = dark;
    }

    static MaterialPalette resolve(Context context) {
        int mode = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        boolean dark = mode == Configuration.UI_MODE_NIGHT_YES;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return fromMonet(context, dark);
        }
        return dark ? darkPalette() : lightPalette();
    }

    /** 从系统 wallpaper 生成的 Monet 调色板取色（S+）。 */
    private static MaterialPalette fromMonet(Context context, boolean dark) {
        int[] colors;
        if (dark) {
            colors = new int[]{
                    systemColor(context, android.R.color.system_accent1_200),   // primary
                    systemColor(context, android.R.color.system_accent1_800),   // onPrimary
                    systemColor(context, android.R.color.system_accent1_700),   // primaryContainer
                    systemColor(context, android.R.color.system_accent1_100),   // onPrimaryContainer
                    systemColor(context, android.R.color.system_accent2_700),   // secondaryContainer
                    systemColor(context, android.R.color.system_accent2_100),   // onSecondaryContainer
                    systemColor(context, android.R.color.system_accent3_700),   // tertiaryContainer
                    systemColor(context, android.R.color.system_accent3_100),   // onTertiaryContainer
                    systemColor(context, android.R.color.system_neutral2_900),  // surface
                    systemColor(context, android.R.color.system_neutral2_900),  // surfaceContainerLow
                    systemColor(context, android.R.color.system_neutral2_800),  // surfaceContainer
                    systemColor(context, android.R.color.system_neutral2_700),  // surfaceContainerHigh
                    systemColor(context, android.R.color.system_neutral2_600),  // surfaceContainerHighest
                    systemColor(context, android.R.color.system_neutral1_100),  // onSurface
                    systemColor(context, android.R.color.system_neutral2_200),  // onSurfaceVariant
                    systemColor(context, android.R.color.system_neutral2_400),  // outline
                    systemColor(context, android.R.color.system_neutral2_700),  // outlineVariant
            };
        } else {
            colors = new int[]{
                    systemColor(context, android.R.color.system_accent1_600),   // primary
                    systemColor(context, android.R.color.system_accent1_0),     // onPrimary
                    systemColor(context, android.R.color.system_accent1_100),   // primaryContainer
                    systemColor(context, android.R.color.system_accent1_900),   // onPrimaryContainer
                    systemColor(context, android.R.color.system_accent2_100),   // secondaryContainer
                    systemColor(context, android.R.color.system_accent2_900),   // onSecondaryContainer
                    systemColor(context, android.R.color.system_accent3_100),   // tertiaryContainer
                    systemColor(context, android.R.color.system_accent3_900),   // onTertiaryContainer
                    systemColor(context, android.R.color.system_neutral2_0),    // surface
                    systemColor(context, android.R.color.system_neutral2_0),    // surfaceContainerLow
                    systemColor(context, android.R.color.system_neutral2_50),   // surfaceContainer
                    systemColor(context, android.R.color.system_neutral2_100),  // surfaceContainerHigh
                    systemColor(context, android.R.color.system_neutral2_200),  // surfaceContainerHighest
                    systemColor(context, android.R.color.system_neutral1_900),  // onSurface
                    systemColor(context, android.R.color.system_neutral2_700),  // onSurfaceVariant
                    systemColor(context, android.R.color.system_neutral2_500),  // outline
                    systemColor(context, android.R.color.system_neutral2_300),  // outlineVariant
            };
        }
        for (int color : colors) {
            if (color == 0) return dark ? darkPalette() : lightPalette();
        }
        return new MaterialPalette(
                colors[0], colors[1], colors[2], colors[3], colors[4], colors[5],
                colors[6], colors[7], colors[8], colors[9], colors[10], colors[11],
                colors[12], colors[13], colors[14], colors[15], colors[16], dark);
    }

    /**
     * 以种子色生成 Monet 风格色调（HSL 近似 HCT）。
     * 取不到种子色时由调用方回退 {@link #resolve(Context)}。
     */
    static MaterialPalette fromSeed(int seed, boolean dark) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(seed, hsv);
        float hue = hsv[0];
        float chroma = Math.max(0.30f, Math.min(0.62f, hsv[1]));
        if (dark) {
            return new MaterialPalette(
                    tone(hue, chroma * 0.85f, 0.80f),   // primary
                    tone(hue, chroma * 0.35f, 0.18f),   // onPrimary
                    tone(hue, chroma * 0.75f, 0.30f),   // primaryContainer
                    tone(hue, chroma * 0.45f, 0.90f),   // onPrimaryContainer
                    tone(hue, chroma * 0.55f, 0.26f),   // secondaryContainer
                    tone(hue, chroma * 0.30f, 0.86f),   // onSecondaryContainer
                    tone(hue + 60f, chroma * 0.55f, 0.30f), // tertiaryContainer
                    tone(hue + 60f, chroma * 0.30f, 0.86f), // onTertiaryContainer
                    tone(hue, 0.10f, 0.07f),            // surface
                    tone(hue, 0.10f, 0.09f),            // surfaceContainerLow
                    tone(hue, 0.10f, 0.12f),            // surfaceContainer
                    tone(hue, 0.11f, 0.16f),            // surfaceContainerHigh
                    tone(hue, 0.12f, 0.20f),            // surfaceContainerHighest
                    tone(hue, 0.06f, 0.92f),            // onSurface
                    tone(hue, 0.08f, 0.80f),            // onSurfaceVariant
                    tone(hue, 0.10f, 0.65f),            // outline
                    tone(hue, 0.08f, 0.35f),            // outlineVariant
                    true);
        }
        return new MaterialPalette(
                tone(hue, chroma, 0.40f),               // primary
                tone(hue, 0.25f, 0.99f),                // onPrimary
                tone(hue, chroma * 0.80f, 0.90f),       // primaryContainer
                tone(hue, chroma * 0.50f, 0.10f),       // onPrimaryContainer
                tone(hue, chroma * 0.45f, 0.92f),       // secondaryContainer
                tone(hue, chroma * 0.30f, 0.16f),       // onSecondaryContainer
                tone(hue + 60f, chroma * 0.45f, 0.90f), // tertiaryContainer
                tone(hue + 60f, chroma * 0.30f, 0.14f), // onTertiaryContainer
                tone(hue, 0.10f, 0.98f),                // surface
                tone(hue, 0.10f, 0.96f),                // surfaceContainerLow
                tone(hue, 0.11f, 0.93f),                // surfaceContainer
                tone(hue, 0.12f, 0.90f),                // surfaceContainerHigh
                tone(hue, 0.13f, 0.87f),                // surfaceContainerHighest
                tone(hue, 0.10f, 0.10f),                // onSurface
                tone(hue, 0.09f, 0.35f),                // onSurfaceVariant
                tone(hue, 0.10f, 0.55f),                // outline
                tone(hue, 0.08f, 0.75f),                // outlineVariant
                false);
    }

    /**
     * 从通知小图标里提种子色：忽略透明/近白/近黑像素，按色相分桶取权重最高者。
     * 提不出（纯单色图标等）返回 null，由调用方回退系统 Monet。
     */
    static MaterialPalette fromIcon(android.graphics.drawable.Drawable icon, boolean dark) {
        int seed = dominantColor(icon);
        return seed == 0 ? null : fromSeed(seed, dark);
    }

    static int dominantColor(android.graphics.drawable.Drawable icon) {
        if (icon == null) return 0;
        android.graphics.Bitmap bitmap = null;
        try {
            int size = 32;
            bitmap = android.graphics.Bitmap.createBitmap(size, size,
                    android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
            icon.setBounds(0, 0, size, size);
            icon.draw(canvas);
            float[] hsv = new float[3];
            float[] weights = new float[36];
            int[] samples = new int[36];
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int pixel = bitmap.getPixel(x, y);
                    int alpha = android.graphics.Color.alpha(pixel);
                    if (alpha < 128) continue;
                    android.graphics.Color.colorToHSV(pixel, hsv);
                    if (hsv[2] > 0.95f || hsv[2] < 0.08f) continue;
                    if (hsv[1] < 0.12f) continue;
                    int bucket = Math.min(35, (int) (hsv[0] / 10f));
                    float weight = hsv[1] * (alpha / 255f);
                    weights[bucket] += weight;
                    samples[bucket]++;
                }
            }
            int best = -1;
            float bestWeight = 0f;
            for (int i = 0; i < weights.length; i++) {
                if (samples[i] < 3) continue;
                if (weights[i] > bestWeight) {
                    bestWeight = weights[i];
                    best = i;
                }
            }
            if (best < 0) return 0;
            return android.graphics.Color.HSVToColor(
                    new float[]{best * 10f + 5f, 0.62f, 0.72f});
        } catch (Throwable ignored) {
            return 0;
        } finally {
            if (bitmap != null) bitmap.recycle();
        }
    }

    private static int tone(float hue, float saturation, float lightness) {
        float h = ((hue % 360f) + 360f) % 360f;
        return android.graphics.Color.HSVToColor(new float[]{
                h,
                Math.max(0f, Math.min(1f, saturation)),
                Math.max(0f, Math.min(1f, lightness))});
    }

    private static int systemColor(Context context, int id) {
        try {
            return context.getColor(id);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static MaterialPalette lightPalette() {
        return new MaterialPalette(
                0xFF00696B, 0xFFFFFFFF, 0xFF9CF1F0, 0xFF002021,
                0xFFCCE8E7, 0xFF051F20, 0xFFFFD8F0, 0xFF31162B,
                0xFFF5FAF9, 0xFFF5FAF9, 0xFFECF2F1, 0xFFE1E7E6,
                0xFFD6DCDC, 0xFF171D1D, 0xFF3F4948, 0xFF6F7979,
                0xFFBEC9C8, false);
    }

    private static MaterialPalette darkPalette() {
        return new MaterialPalette(
                0xFF80D4D3, 0xFF003737, 0xFF004F4F, 0xFF9CF1F0,
                0xFF334B4A, 0xFFCCE8E7, 0xFF5E3D53, 0xFFFAD7EC,
                0xFF0E1414, 0xFF0E1414, 0xFF161C1C, 0xFF202625,
                0xFF2A2F2E, 0xFFDDE4E3, 0xFFBEC9C8, 0xFF889392,
                0xFF3F4948, true);
    }
}
