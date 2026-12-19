// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.themes;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.UserHandle;
import android.provider.Settings;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.core.graphics.PathParser;

import com.android.settings.R;
import org.lunaris.settings.utils.PreviewSpring;

/** A silent illustration. The only moving parts are the panel surfaces. */
public final class VolumePanelPreview extends View {
    private enum Style { AXION, LUNARIS, MOTO, REDESIGNED, STOCK }
    private static final int PANEL = 0xff08090c;
    private static final int TRACK = 0xff26282e;
    private static final int TEXT = 0xffe3e5ed;
    private static final int MUTED = 0xff858993;
    private static final int ALARM = 0, BELL = 1, CALL = 2, MUSIC = 3, SPEAKER = 4,
            GEAR = 5, VIBRATE = 6, SILENT = 7, ARROW = 8, TUNE = 9, CLOSE = 10;
    private static final int[] LEVELS = {83, 71, 71, 46};
    private static final int[] STREAMS = {MUSIC, CALL, BELL, ALARM};
    private static final int[] SHEET_ICONS = {MUSIC, CALL, CALL, BELL, ALARM};
    private static final int[] SHEET_LEVELS = {46, 93, 71, 71, 83};
    private final PreviewSpring spring = new PreviewSpring(this);
    private boolean motionEnabled;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path[] icons = {
        path("M5 13a7 7 0 1 0 14 0a7 7 0 1 0 -14 0M12 9v4l3 2M3 7l4 -4M17 3l4 4"),
        path("M5 17H19L17 14V10C17 2 7 2 7 10V14Z M10 20H14"),
        path("M3 6L7 4L10 9L8 11Q10 15 14 16L16 14L21 17L19 21Q5 19 3 6Z"),
        path("M10 17V5L18 3V7H10M10 17a3 3 0 1 0 -6 0a3 3 0 1 0 6 0"),
        path("M3 9H7L12 5V19L7 15H3Z M15 9Q18 12 15 15 M18 6Q24 12 18 18"),
        path("M5 12a7 7 0 1 0 14 0a7 7 0 1 0 -14 0M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0M12 2v3M2 12h3M19 12h3M12 19v3M5 5l2 2M17 17l2 2M5 19l2 -2M17 7l2 -2"),
        path("M8 4H16V20H8Z M4 8V16M20 8V16"),
        path("M4 17H18L16 14V9Q16 4 11 4M6 9V14L4 17M10 20H13M3 3L21 21"),
        path("M15 5L8 12L15 19"),
        path("M3 6H21M3 12H21M3 18H21M8 4V8M16 10V14M10 16V20"),
        path("M5 5L19 19M19 5L5 19")
    };

    private final String[] labels;
    private final String[] percentages = new String[4];
    private Style style = Style.MOTO;
    private boolean compact, percentage, expanded, gradient, showPill;
    private int start, end;
    private final Matrix matrix = new Matrix();
    private LinearGradient fill;
    private float expansion;
    private ValueAnimator animator;

    public VolumePanelPreview(Context context) {
        super(context);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(2f);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        labels = getResources().getStringArray(R.array.volume_preview_labels);
        for (int i = 0; i < LEVELS.length; i++) percentages[i] = LEVELS[i] + "%";
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private static Path path(String data) {
        return PathParser.createPathFromPathData(data);
    }

    private int read(String key) {
        return Settings.System.getIntForUser(getContext().getContentResolver(),
                key, 0, UserHandle.USER_CURRENT);
    }

    public void configure(int type, int compose, boolean pill, boolean showPercent, boolean wide) {
        style = type == 2 ? Style.STOCK : type == 1 ? Style.REDESIGNED
                : compose == 0 ? Style.AXION : compose == 1 ? Style.LUNARIS : Style.MOTO;
        compact = type == 0 && pill;
        percentage = showPercent;
        expanded = wide;
        // Same ordering and per-endpoint fallback as SystemUI VolumeGradientColors.
        gradient = read(Settings.System.VOLUME_SLIDER_GRADIENT) != 0;
        boolean custom = gradient && read(Settings.System.CUSTOM_GRADIENT_COLOR_MODE) == 1;
        start = custom ? read(Settings.System.CUSTOM_GRADIENT_START_COLOR) : 0;
        end = custom ? read(Settings.System.CUSTOM_GRADIENT_END_COLOR) : 0;
        if (start == 0) start = getContext().getColor(com.android.internal.R.color.materialColorPrimary);
        if (end == 0) end = getContext().getColor(com.android.internal.R.color.materialColorSecondary);
        fill = gradient ? new LinearGradient(0, 0, 1, 0, start, end, Shader.TileMode.CLAMP) : null;
        stop();
    }

    public void setMotionEnabled(boolean enabled) {
        motionEnabled = enabled;
        stop();
        if (enabled) spring.play();
    }

    public void stop() {
        spring.stop();
        if (animator != null) animator.cancel();
        animator = null;
        showPill = compact;
        expansion = expanded ? 1f : 0f;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    private void animate(int duration, ValueAnimator.AnimatorUpdateListener listener) {
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setInterpolator(new LinearInterpolator());
        animator.setDuration(duration);
        animator.addUpdateListener(listener);
        animator.start();
    }

    private static float ease(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3 - 2 * t);
    }

    public void switchMode(boolean wide) {
        expanded = wide;
        showPill = compact;
        if (motionEnabled || !ValueAnimator.areAnimatorsEnabled()) {
            setMotionEnabled(motionEnabled);
            return;
        }
        float from = expansion;
        animate(300, a -> {
            expansion = from + ((wide ? 1f : 0f) - from) * ease(a.getAnimatedFraction());
            invalidate();
        });
    }

    @Override
    protected void onDraw(Canvas c) {
        int save = c.save();
        c.scale(getWidth() / 360f, getHeight() / 720f);
        c.drawColor(0xff111216);
        for (int i = 0; i < 6; i++) {
            float y = 96 + i * 90;
            box(c, 16, y, 328, 86, 14, 0xff202126);
            box(c, 33, y + 25, 36, 36, 18, 0xff44464d);
            box(c, 87, y + 29, 110 + i % 3 * 16, 10, 5, 0xff606169);
            box(c, 87, y + 50, 84, 7, 4, 0xff414249);
        }
        box(c, 138, 700, 84, 4, 2, TEXT);
        if (expansion < 1f) drawLayer(c, false, 1 - expansion);
        if (expansion > 0f) drawLayer(c, true, expansion);
        c.restoreToCount(save);
    }

    private void drawLayer(Canvas c, boolean wide, float progress) {
        int save = c.save();
        if (progress < 1f) {
            if (wide && style == Style.REDESIGNED) {
                c.translate(0, 540 * (1 - progress));
            } else if (wide && style == Style.MOTO) {
                float scale = .88f + .12f * progress;
                c.scale(scale, scale, 180, 360);
            } else {
                c.translate((wide ? 100 : 44) * (1 - progress), 0);
            }
            c.saveLayerAlpha(0, 0, 360, 720, Math.round(progress * 255));
        }
        float offset = spring.offset(wide);
        float alpha = spring.opacity();
        if (alpha < 1f) c.saveLayerAlpha(null, Math.round(alpha * 255));
        if (wide && style == Style.REDESIGNED) {
            c.drawColor(0x99000000);
            c.translate(0, 84f * offset);
        } else if (wide && style == Style.MOTO) {
            c.drawColor(0x77000000);
            c.scale(1f - .24f * offset, 1f - .16f * offset, 180, 360);
        } else {
            c.translate(40f * offset, 0);
            c.scale(1f - (wide ? .48f : .32f) * offset,
                    1f - (wide ? .10f : .21f) * offset, 344, 330);
        }
        if (!wide && showPill) {
            box(c, 344, 301, 7, 118, 4, MUTED);
            float height = 118 * spring.level(46);
            box(c, 344, 419 - height, 7, height, 4, TEXT);
        } else if (!wide) {
            normal(c);
        } else if (style == Style.REDESIGNED) {
            sheet(c);
        } else if (style == Style.MOTO) {
            moto(c);
        } else {
            columns(c);
        }
        c.restoreToCount(save);
    }

    private void normal(Canvas c) {
        if (style == Style.MOTO) {
            box(c, 292, 222, 54, 276, 27, PANEL);
            icon(c, SPEAKER, 319, 251, TEXT);
            level(c, 316, 284, 6, 108, 3, false);
            icon(c, MUSIC, 319, 415, TEXT);
            box(c, 307, 444, 24, 1, 0, TRACK);
            for (int x = 311; x <= 327; x += 8) box(c, x - 2, 469, 4, 4, 2, TEXT);
            return;
        }
        if (style == Style.REDESIGNED) {
            box(c, 288, 182, 60, percentage ? 374 : 334, 30, PANEL);
            button(c, BELL, 318, 211, true);
            box(c, 300, 244, 36, 212, 12, TRACK);
            int y = 456 - Math.round(212 * spring.level(LEVELS[3]));
            colorBox(c, 300, y, 36, 456 - y, 10, false);
            box(c, 296, y - 4, 44, 4, 2, start);
            icon(c, MUSIC, 318, 267, TEXT);
            if (percentage) label(c, percentages[3], 318, 484);
            icon(c, TUNE, 318, percentage ? 526 : 488, start);
            return;
        }
        boolean stock = style == Style.STOCK;
        boolean axion = style == Style.AXION;
        box(c, 288, 176, 60, 60, 30, PANEL);
        button(c, stock ? SPEAKER : BELL, 318, 206, !axion);
        box(c, 288, 242, 60, 253, 30, PANEL);
        if (!stock && !axion) label(c, percentages[3], 318, 267);
        level(c, axion ? 311 : 299, axion || stock ? 260 : 283,
                axion ? 14 : 38, stock ? 218 : 166, 3, axion);
        if (!stock) icon(c, MUSIC, 318, 470, TEXT);
        box(c, 288, 501, 60, 60, 30, PANEL);
        if (axion || stock) icon(c, ARROW, 318, 531, TEXT);
        else button(c, GEAR, 318, 531, true);
    }

    private void columns(Canvas c) {
        if (style == Style.STOCK) {
            normal(c);
            for (int i = 0; i < 3; i++) {
                int x = 108 + i * 60;
                int item = spring.beginItem(c, 2 - i, x + 28, 368, 10);
                box(c, x, 242, 56, 253, 28, PANEL);
                level(c, x + 9, 260, 38, 218, i, false);
                c.restoreToCount(item);
            }
            box(c, 296, 510, 44, 42, 20, PANEL);
            c.save();
            c.scale(-1, 1, 318, 531);
            icon(c, ARROW, 318, 531, TEXT);
            c.restore();
            return;
        }
        boolean axion = style == Style.AXION;
        box(c, 130, axion ? 164 : 226, 218, axion ? 348 : 270, 30, PANEL);
        box(c, 140, 164, 198, 52, 26, PANEL);
        box(c, 130, 505, 218, 52, 26, PANEL);
        if (axion) {
            icon(c, GEAR, 312, 194, TEXT);
            label(c, labels[0], 239, 199);
            button(c, CLOSE, 239, 531, false);
        } else {
            icon(c, GEAR, 161, 531, MUTED);
            label(c, labels[0], 240, 536);
        }
        int row = axion ? 480 : 190;
        if (axion) box(c, 150, 456, 178, 48, 24, TRACK);
        button(c, BELL, 181, row, true);
        button(c, VIBRATE, 239, row, false);
        button(c, SILENT, 297, row, false);
        for (int i = 0; i < 4; i++) {
            int x = 164 + i * 50;
            int item = spring.beginItem(c, i, x, 340, 10);
            label(c, percentages[i], x, axion ? 232 : 252);
            level(c, x - (axion ? 7 : 19), axion ? 249 : 265,
                    axion ? 14 : 38, axion ? 158 : 178, i, axion);
            icon(c, i, x, axion ? 431 : 468, TEXT);
            c.restoreToCount(item);
        }
    }

    private void moto(Canvas c) {
        box(c, 24, 192, 312, 336, 28, PANEL);
        label(c, labels[5], 180, 230);
        for (int i = 0; i < STREAMS.length; i++) {
            int x = 72 + i * 72;
            int item = spring.beginItem(c, i, x, 340, 10);
            level(c, x - 5, 260, 10, 142, STREAMS[i], false);
            icon(c, STREAMS[i], x, 427, TEXT);
            c.restoreToCount(item);
        }
        icon(c, GEAR, 60, 488, TEXT);
        box(c, 220, 468, 92, 40, 20, TRACK);
        label(c, labels[6], 266, 493);
    }

    private void sheet(Canvas c) {
        box(c, 0, 174, 360, 546, 26, PANEL);
        label(c, labels[7], 80, 222);
        for (int i = 0; i < 5; i++) {
            int y = 270 + i * 72;
            int item = spring.beginItem(c, i, 180, y + 26, 10);
            int width = Math.round(296 * spring.level(SHEET_LEVELS[i]));
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setColor(TEXT);
            paint.setTextSize(14);
            c.drawText(labels[i], 32, y, paint);
            box(c, 32, y + 10, 296, 32, 9, TRACK);
            colorBox(c, 32, y + 10, width, 32, 8, true);
            box(c, 30 + width, y + 6, 4, 40, 2, TEXT);
            icon(c, SHEET_ICONS[i], 308, y + 26, TEXT);
            c.restoreToCount(item);
        }
        box(c, 30, 630, 106, 40, 20, TRACK);
        label(c, labels[8], 83, 655);
        colorBox(c, 236, 630, 94, 40, 20, true);
        label(c, labels[6], 283, 655, contrast(start));
        box(c, 138, 700, 84, 4, 2, TEXT);
    }

    private void level(Canvas c, int x, int y, int w, int h, int index, boolean dotted) {
        int amount = Math.round(h * spring.level(LEVELS[index]));
        if (dotted) {
            for (int dy = 0; dy < h - amount; dy += 7) {
                box(c, x + w / 2f - 2, y + dy, 4, 4, 2, TRACK);
            }
        } else {
            box(c, x, y, w, h, w / 2f, TRACK);
        }
        int top = y + h - amount;
        colorBox(c, x, top, w, amount, w / 2f, false);
        if (style == Style.STOCK) icon(c, index, x + w / 2f, top + 24, contrast(gradient ? end : start));
    }

    private void colorBox(Canvas c, float x, float y, float w, float h, float r, boolean horizontal) {
        if (fill != null) {
            matrix.setScale(horizontal ? w : h, 1f);
            if (!horizontal) matrix.postRotate(-90);
            matrix.postTranslate(x, horizontal ? y : y + h);
            fill.setLocalMatrix(matrix);
            paint.setShader(fill);
        }
        box(c, x, y, w, h, r, start);
        paint.setShader(null);
    }

    private void box(Canvas c, float x, float y, float w, float h, float r, int color) {
        paint.setColor(color);
        c.drawRoundRect(x, y, x + w, y + h, r, r, paint);
    }

    private void button(Canvas c, int id, float x, float y, boolean active) {
        if (active) colorBox(c, x - 20, y - 20, 40, 40, 20, false);
        else box(c, x - 20, y - 20, 40, 40, 20, TRACK);
        icon(c, id, x, y, active ? contrast(start) : TEXT);
    }

    private static int contrast(int color) {
        return android.graphics.Color.luminance(color) > .35f ? PANEL : TEXT;
    }

    private void icon(Canvas c, int id, float x, float y, int color) {
        int save = c.save();
        c.translate(x - 12, y - 12);
        stroke.setColor(color);
        c.drawPath(icons[id], stroke);
        c.restoreToCount(save);
    }

    private void label(Canvas c, String text, float x, float y) {
        label(c, text, x, y, TEXT);
    }

    private void label(Canvas c, String text, float x, float y, int color) {
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(color);
        paint.setTextSize(14);
        c.drawText(text, x, y, paint);
    }
}
