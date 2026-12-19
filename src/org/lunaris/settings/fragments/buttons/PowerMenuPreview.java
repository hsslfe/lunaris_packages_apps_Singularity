// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.buttons;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.core.graphics.PathParser;

import com.android.settings.R;
import org.lunaris.settings.utils.PreviewSpring;

/** Decorative power menu samples. No buttons, gestures or global actions are registered. */
public final class PowerMenuPreview extends View {
    private static final int LEGACY = 0, GRID = 1, SLIDER = 2;
    private static final int WHITE = 0xfff3f3f8;
    private static final int RED = 0xfff64046;
    private static final int BLUE = 0xff4685ed;
    private static final int TILE = 0xff24242b;
    private static final int EMERGENCY = 0, LOCK = 1, OFF = 2, RESTART = 3, CAPTURE = 4, ROBOT = 5;

    private final PreviewSpring spring = new PreviewSpring(this);
    private boolean motionEnabled;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path[] icons = {
        icon("M12 7V13 M12 16V17 M8 7Q4 12 8 17 M16 7Q20 12 16 17 "
                + "M5 4Q-2 12 5 20 M19 4Q26 12 19 20"),
        icon("M5 10H19V21H5Z M8 10V7A4 4 0 0 1 16 7V10 M12 14V17"),
        icon("M12 2V11 M6 5A9 9 0 1 0 18 5"),
        icon("M12 4A8.5 8.5 0 1 1 5 8 M16 1L12 4L16 8"),
        icon("M6 2H18V22H6Z M9 9V6H12 M12 18H15V15"),
        icon("M2 17A10 10 0 0 1 22 17Z M7 8L4 4 M17 8L20 4 M8 13V14 M16 13V14")
    };
    private final String[] actions;
    private final String options, systemUi, recovery, restartOptions, more;
    private final int accent, onAccent;

    // Preserve the current blend when another style is tapped mid-transition.
    private final float[] weights = {0f, 1f, 0f};
    private final float[] initial = new float[3];
    private int selected = GRID;
    private final ValueAnimator transition = ValueAnimator.ofFloat(0f, 1f);

    public PowerMenuPreview(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        actions = new String[] {
            context.getString(R.string.power_menu_emergency_title),
            context.getString(R.string.power_menu_lockdown_title),
            context.getString(R.string.power_preview_off),
            context.getString(R.string.power_preview_restart),
            context.getString(R.string.power_menu_screenshot_title)
        };
        options = context.getString(R.string.power_preview_options);
        systemUi = context.getString(R.string.power_preview_system_ui);
        recovery = context.getString(R.string.power_preview_recovery);
        restartOptions = context.getString(R.string.power_preview_restart_options);
        more = context.getString(R.string.power_preview_more);
        accent = context.getColor(android.R.color.system_accent1_200);
        onAccent = context.getColor(android.R.color.system_accent1_900);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        paint.setTextAlign(Paint.Align.CENTER);
        transition.setDuration(180);
        transition.setInterpolator(new DecelerateInterpolator());
        transition.addUpdateListener(a -> blend(a.getAnimatedFraction()));
    }

    private static Path icon(String data) {
        return PathParser.createPathFromPathData(data);
    }

    public void setMotionEnabled(boolean enabled) {
        motionEnabled = enabled;
        showStyle(selected, false);
        if (enabled) spring.play();
    }

    public void showStyle(int style, boolean animate) {
        if (animate && style == selected) return;
        transition.cancel();
        spring.stop();
        selected = style;
        if (!animate || motionEnabled || !ValueAnimator.areAnimatorsEnabled()) {
            blend(1f);
            if (animate && motionEnabled) spring.play();
            return;
        }
        System.arraycopy(weights, 0, initial, 0, weights.length);
        transition.start();
    }

    private void blend(float fraction) {
        for (int i = 0; i < weights.length; i++) {
            weights[i] = initial[i] * (1f - fraction) + (i == selected ? fraction : 0f);
        }
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        showStyle(selected, false);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        int save = c.save();
        c.scale(getWidth() / 360f, getHeight() / 720f);
        c.drawColor(0xff060608);
        for (int i = 0; i < 7; i++) {
            int y = 78 + i * 82;
            box(c, 18, y, 324, 76, 14, 0xff101013);
            box(c, 34, y + 23, 30, 30, 15, 0xff202025);
            box(c, 79, y + 25, 107 + i % 3 * 22, 9, 5, 0xff242429);
            box(c, 79, y + 45, 70, 6, 3, 0xff1a1a1f);
        }
        for (int i = 0; i < weights.length; i++) {
            if (i != selected) drawMenu(c, i);
        }
        drawMenu(c, selected);
        box(c, 132, 697, 96, 5, 3, WHITE);
        c.restoreToCount(save);
    }

    private void drawMenu(Canvas c, int style) {
        float weight = weights[style];
        if (weight <= 0f) return;
        int save = c.save();
        float offset = spring.offset(false);
        c.translate(48f * offset, -24f * offset);
        c.scale(1f - .32f * offset, 1f - .21f * offset, 270, 327);
        weight *= spring.opacity();
        if (weight < 1f) {
            float scale = .975f + .025f * weight;
            c.scale(scale, scale, 180, 360);
            c.saveLayerAlpha(0, 0, 360, 720, Math.round(weight * 255));
        }
        if (style == SLIDER) sliders(c);
        else tiles(c, style == LEGACY);
        c.restoreToCount(save);
    }

    private void tiles(Canvas c, boolean legacy) {
        box(c, 43, 127, 274, 466, 30, legacy ? 0xf0121b29 : 0xff15151a);
        if (!legacy) outline(c, 43, 127, 274, 466, 30, 0xff646778);
        int side = legacy ? 94 : 106;
        for (int i = 0; i < 4; i++) {
            int x = 117 + (i % 2) * 126;
            int y = 207 + (i / 2) * (legacy ? 144 : 158);
            int action = spring.beginItem(c, i, x, y, 20);
            box(c, x - side / 2, y - side / 2, side, side, legacy ? 47 : 29,
                    i == EMERGENCY ? RED : TILE);
            if (i == EMERGENCY && !legacy) box(c, x - 25, y - 25, 50, 50, 25, WHITE);
            glyph(c, i, x, y, i == EMERGENCY ? (legacy ? 0xff481318 : RED) : WHITE);
            label(c, actions[i], x, y + side / 2 + 25, 16, 119, WHITE);
            c.restoreToCount(action);
        }
        int capture = spring.beginItem(c, 4, 180, legacy ? 495 : 525, 20);
        if (legacy) {
            box(c, 133, 448, 94, 94, 47, TILE);
            glyph(c, CAPTURE, 180, 495, WHITE);
            label(c, actions[CAPTURE], 180, 567, 16, 224, WHITE);
        } else {
            box(c, 65, 472, 230, 1, 0, 0xff45454c);
            box(c, 65, 491, 230, 69, 34, TILE);
            glyph(c, CAPTURE, 104, 525, WHITE);
            label(c, actions[CAPTURE], 201, 531, 17, 149, WHITE);
        }
        c.restoreToCount(capture);
    }

    private void sliders(Canvas c) {
        label(c, options, 180, 94, 26, 300, WHITE);
        slider(c, 0, 105, RED, OFF, actions[RESTART], actions[OFF]);
        slider(c, 1, 255, BLUE, ROBOT, systemUi, recovery);
        pill(c, 2, restartOptions, 475, 212, accent, onAccent);
        pill(c, 3, more, 541, 196, accent, onAccent);
        pill(c, 4, actions[EMERGENCY], 607, 161, RED, WHITE);
    }

    private void slider(Canvas c, int index, int x, int color, int symbol, String top, String bottom) {
        int track = spring.beginItem(c, index, x, 296, 20);
        label(c, top, x, 151, 16, 134, WHITE);
        box(c, x - 40, 169, 80, 254, 40, color & 0x40ffffff);
        outline(c, x - 40, 169, 80, 254, 40, color & 0xafffffff);
        box(c, x - 36, 260, 72, 72, 36, color);
        int icon = spring.beginItem(c, index + 1, x, 296, 5);
        glyph(c, symbol, x, 296, WHITE);
        c.restoreToCount(icon);
        stroke.setColor(color);
        for (int i = 0; i < 2; i++) {
            int y = 191 + i * 8;
            c.drawLine(x - 7, y + 6, x, y, stroke);
            c.drawLine(x, y, x + 7, y + 6, stroke);
            y = 401 - i * 8;
            c.drawLine(x - 7, y - 6, x, y, stroke);
            c.drawLine(x, y, x + 7, y - 6, stroke);
        }
        label(c, bottom, x, 450, 16, 134, WHITE);
        c.restoreToCount(track);
    }

    private void pill(Canvas c, int index, String text, int y, int width, int color, int foreground) {
        int action = spring.beginItem(c, index, 180, y + 25, 20);
        box(c, 180 - width / 2f, y, width, 50, 25, color);
        label(c, text, 180, y + 31, 17, width - 24, foreground);
        c.restoreToCount(action);
    }

    private void glyph(Canvas c, int id, int x, int y, int color) {
        int save = c.save();
        c.translate(x - 15, y - 15);
        c.scale(1.25f, 1.25f);
        stroke.setStrokeWidth(2f);
        stroke.setColor(color);
        c.drawPath(icons[id], stroke);
        c.restoreToCount(save);
    }

    private void outline(Canvas c, int x, int y, int w, int h, int radius, int color) {
        stroke.setColor(color);
        stroke.setStrokeWidth(1.5f);
        c.drawRoundRect(x, y, x + w, y + h, radius, radius, stroke);
    }

    private void box(Canvas c, float x, float y, float w, float h, float radius, int color) {
        paint.setColor(color);
        c.drawRoundRect(x, y, x + w, y + h, radius, radius, paint);
    }

    private void label(Canvas c, String text, int x, int y, int size, int width, int color) {
        paint.setColor(color);
        paint.setTextSize(size);
        float measured = paint.measureText(text);
        if (measured > width) paint.setTextSize(size * width / measured);
        c.drawText(text, x, y, paint);
    }
}
