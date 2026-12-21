// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.themes;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.animation.LinearInterpolator;

import com.android.settings.R;

/** Draws an inert, self-contained sample. Only the enclosing style picker persists a value. */
public final class InstallerPreview extends View {
    private static final int AOSP = 0, DIALOG = 1, SHEET = 2;
    private static final int PREPARE = 0, CONFIRM = 1, INSTALL = 2, DONE = 3;
    private static final int ENTER = 240, ASK = 1140, ACCEPT = 2460, FINISH = 4260;
    private static final int DISMISS = 5460, RETURN = 5900, END = 6220;
    private static final int SELECT = 100, BLEND = 220, PRESS = ACCEPT - 130, EXIT = 260;
    private static final int[][] HEIGHTS = {
        {160, 230, 174, 184},
        {236, 482, 384, 406},
        {306, 566, 448, 492}
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wave = new Path();
    private final String[] titles, captions;
    private final String app, cancel, install, done, delete, packageId, size, version, target;
    private final int background, surface, card, ink, muted, accent, onAccent, tonal, onTonal;
    private int style = DIALOG;
    private int elapsed = END;
    private ValueAnimator clock;

    public InstallerPreview(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        boolean dark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        background = dark ? 0xff101114 : 0xffededf1;
        surface = dark ? 0xff1b1b1f : 0xfffaf9ff;
        card = dark ? 0xff26262b : 0xffeaeaf0;
        ink = dark ? 0xffeeeeF4 : 0xff19191e;
        muted = dark ? 0xffbfc0c9 : 0xff55565f;
        accent = context.getColor(dark ? android.R.color.system_accent1_200
                : android.R.color.system_accent1_600);
        onAccent = context.getColor(dark ? android.R.color.system_accent1_800
                : android.R.color.system_accent1_0);
        tonal = context.getColor(dark ? android.R.color.system_accent2_700
                : android.R.color.system_accent2_100);
        onTonal = context.getColor(dark ? android.R.color.system_accent2_100
                : android.R.color.system_accent2_900);
        titles = getResources().getStringArray(R.array.installer_preview_stages);
        captions = getResources().getStringArray(R.array.installer_preview_captions);
        app = context.getString(R.string.installer_preview_app);
        cancel = context.getString(android.R.string.cancel);
        install = context.getString(R.string.installer_preview_install);
        done = context.getString(R.string.installer_preview_done);
        delete = context.getString(R.string.installer_preview_delete);
        packageId = context.getString(R.string.installer_preview_package);
        size = context.getString(R.string.installer_preview_size);
        version = context.getString(R.string.installer_preview_version);
        target = context.getString(R.string.installer_preview_target);
    }

    public void prepare(int selection, boolean opening) {
        style = selection;
        stop();
        if (opening && ValueAnimator.areAnimatorsEnabled()) elapsed = 0;
    }

    public void play(int selection) {
        prepare(selection, true);
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        clock = ValueAnimator.ofInt(0, END);
        clock.setDuration(END);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(a -> {
            int next = frameTime((int) a.getAnimatedValue());
            if (next != elapsed) {
                elapsed = next;
                invalidate();
            }
        });
        clock.start();
    }

    // Map each stationary interval to its first frame. The animator still owns the
    // timeline, including the system duration scale and both progress animations.
    private static int frameTime(int time) {
        if (time < SELECT) return 0;
        if (time < ENTER) return SELECT;
        if (time >= ASK + BLEND && time < ACCEPT) {
            return time > PRESS ? PRESS + 1 : ASK + BLEND;
        }
        if (time >= FINISH + BLEND && time < DISMISS) return FINISH + BLEND;
        if (time >= DISMISS + EXIT && time < RETURN) return DISMISS + EXIT;
        return time;
    }

    public void stop() {
        if (clock != null) clock.cancel();
        clock = null;
        elapsed = END;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    private float step(int start, int duration) {
        float u = Math.max(0f, Math.min(1f, (elapsed - start) / (float) duration));
        return u * u * (3 - 2 * u);
    }

    @Override
    protected void onDraw(Canvas c) {
        int save = c.save();
        c.scale(getWidth() / 360f, getHeight() / 720f);
        files(c);
        float visible = step(ENTER, 270) - step(DISMISS, EXIT) + step(RETURN, END - RETURN);
        if (visible > 0f) {
            c.drawColor(Math.round(visible * 110) << 24);
            int stage = elapsed >= RETURN ? CONFIRM : elapsed >= FINISH ? DONE
                    : elapsed >= ACCEPT ? INSTALL : elapsed >= ASK ? CONFIRM : PREPARE;
            int change = stage == DONE ? FINISH : stage == INSTALL ? ACCEPT : ASK;
            float blend = stage == PREPARE || elapsed >= RETURN ? 1f : step(change, BLEND);
            int[] heights = HEIGHTS[style];
            float h = heights[stage];
            if (blend < 1f) h += (heights[stage - 1] - h) * (1f - blend);
            int layer = c.save();
            if (style == SHEET) {
                c.translate(0, 720 - h * visible);
                box(c, 0, 0, 360, h + 36, 30, surface);
                box(c, 157, 15, 46, 5, 3, muted);
            } else {
                if (visible < 1f) c.saveLayerAlpha(0, 0, 360, 720, Math.round(visible * 255));
                float scale = .91f + .09f * visible;
                c.scale(scale, scale, 180, 360);
                c.translate(0, (720 - h) / 2);
                box(c, 18, 0, 324, h, 26, surface);
            }
            c.clipRect(0, 0, 360, h);
            if (blend < .5f) {
                content(c, stage - 1, 1 - blend * 2);
            } else {
                content(c, stage, blend * 2 - 1);
            }
            c.restoreToCount(layer);
        }
        box(c, 136, 700, 88, 5, 3, ink);
        c.restoreToCount(save);
    }

    private void files(Canvas c) {
        c.drawColor(background);
        for (int i = 0; i < 6; i++) {
            int y = 86 + 92 * i;
            boolean selected = i == 1 && elapsed >= SELECT && elapsed < ENTER + 100;
            box(c, 14, y, 332, 86, 17, selected ? tonal : card);
            box(c, 32, y + 23, 40, 40, 20, surface);
            box(c, 44, y + 32, 16, 22, 3, muted);
            if (i == 1) {
                label(c, "Notes.apk", 90, y + 40, 17, ink, 190, false);
            } else {
                box(c, 90, y + 28, 120 + i % 3 * 23, 10, 5, muted);
            }
            box(c, 90, y + 51, 84, 7, 4, muted);
        }
    }

    private void content(Canvas c, int stage, float opacity) {
        int save = c.save();
        if (opacity < 1f) c.saveLayerAlpha(0, 0, 360, 720, Math.round(opacity * 255));
        if (style == AOSP) classic(c, stage);
        else if (style == DIALOG) dialog(c, stage);
        else sheet(c, stage);
        c.restoreToCount(save);
    }

    private void classic(Canvas c, int stage) {
        label(c, titles[stage], 42, 44, 23, ink, 275, false);
        if (stage == PREPARE) {
            progress(c, 76);
            button(c, cancel, 217, 96, 101, false);
            return;
        }
        appRow(c, 44, 68);
        if (stage == CONFIRM) {
            checkbox(c, 131);
            button(c, cancel, 106, 166, 100, false);
            button(c, install, 216, 166, 104, true);
        } else if (stage == INSTALL) {
            progress(c, 139);
        } else {
            button(c, done, 218, 124, 100, false);
        }
    }

    private void dialog(Canvas c, int stage) {
        badge(c, 42, 22, stage == DONE, false);
        label(c, titles[stage], 42, 108, 24, ink, 275, false);
        label(c, captions[stage], 42, 134, 14, muted, 275, false);
        if (stage == PREPARE) {
            progress(c, 156);
            button(c, cancel, 42, 177, 276, false);
            return;
        }
        box(c, 38, 153, 284, 184, 18, card);
        appRow(c, 52, 165);
        field(c, packageId, "com.example.notes", 54, 231, 245, false);
        field(c, size, "39.78 MB", 54, 271, 125, false);
        field(c, version, "2.2.6", 195, 271, 105, false);
        field(c, target, "API 30", 54, 311, 200, false);
        if (stage == CONFIRM) {
            box(c, 38, 347, 284, 46, 14, card);
            checkbox(c, 370);
            button(c, cancel, 38, 412, 136, false);
            button(c, install, 186, 412, 136, true);
        } else if (stage == INSTALL) {
            progress(c, 359);
        } else {
            button(c, done, 38, 349, 284, false);
        }
    }

    private void sheet(Canvas c, int stage) {
        badge(c, 150, 42, stage == DONE, stage != PREPARE && stage != DONE);
        label(c, titles[stage], 180, 140, 24, ink, 315, true);
        if (stage == PREPARE) {
            label(c, captions[stage], 180, 168, 15, muted, 310, true);
            progress(c, 195);
            button(c, cancel, 24, 219, 312, false);
            return;
        }
        label(c, app, 180, 170, 19, ink, 300, true);
        label(c, captions[stage], 180, 194, 14, muted, 315, true);
        if (stage == INSTALL) progress(c, 222);
        int y = stage == INSTALL ? 244 : 217;
        box(c, 20, y, 320, 70, 18, card);
        field(c, packageId, "com.example.notes", 180, y + 29, 295, true);
        tile(c, 20, y + 78, size, "39.78 MB");
        tile(c, 129, y + 78, version, "2.2.6");
        tile(c, 238, y + 78, target, "API 30");
        if (stage == CONFIRM) {
            checkbox(c, 405);
            button(c, install, 22, 442, 316, true);
            label(c, cancel, 180, 521, 16, accent, 280, true);
        } else if (stage == DONE) {
            button(c, done, 22, 400, 316, false);
        }
    }

    private void field(Canvas c, String key, String value, int x, int y, int width, boolean center) {
        label(c, key, x, y, 13, muted, width, center);
        label(c, value, x, y + 17, 15, ink, width, center);
    }

    private void tile(Canvas c, int x, int y, String key, String value) {
        box(c, x, y, 102, 76, 17, card);
        field(c, key, value, x + 51, y + 32, 92, true);
    }

    private void appRow(Canvas c, int x, int y) {
        notes(c, x, y);
        label(c, app, x + 58, y + 29, 20, ink, 192, false);
    }

    private void notes(Canvas c, int x, int y) {
        box(c, x, y, 44, 44, 14, accent);
        for (int i = 0; i < 3; i++) box(c, x + 11, y + 13 + 7 * i, i == 2 ? 14 : 22, 3, 2, onAccent);
    }

    private void badge(Canvas c, int x, int y, boolean success, boolean notes) {
        box(c, x, y, 60, 60, 19, success ? accent : tonal);
        if (notes) {
            notes(c, x + 8, y + 8);
            return;
        }
        paint.setColor(success ? onAccent : onTonal);
        paint.setStrokeWidth(4f);
        if (success) {
            c.drawLine(x + 16, y + 30, x + 26, y + 40, paint);
            c.drawLine(x + 25, y + 40, x + 45, y + 20, paint);
        } else {
            c.drawLine(x + 30, y + 15, x + 30, y + 35, paint);
            c.drawLine(x + 20, y + 25, x + 30, y + 35, paint);
            c.drawLine(x + 30, y + 35, x + 40, y + 25, paint);
            c.drawLine(x + 17, y + 43, x + 43, y + 43, paint);
        }
    }

    private void checkbox(Canvas c, int y) {
        int x = style == AOSP ? 44 : 284;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        box(c, x, y - 9, 18, 18, 3, muted);
        paint.setStyle(Paint.Style.FILL);
        label(c, delete, style == AOSP ? 73 : 54, y + 5, 15, ink, 220, false);
    }

    private void button(Canvas c, String text, int x, int y, int width, boolean primary) {
        boolean pressed = primary && elapsed > PRESS && elapsed < ACCEPT;
        box(c, x, y, width, 44, 22, primary ? accent : tonal);
        if (pressed) box(c, x, y, width, 44, 22, 0x25000000);
        label(c, text, x + width / 2f, y + 28, 16, primary ? onAccent : onTonal, width - 14, true);
    }

    private void progress(Canvas c, int y) {
        int x = style == SHEET ? 22 : 42;
        int width = 360 - 2 * x;
        box(c, x, y - 2, width, 4, 2, tonal);
        float phase = (elapsed % 1100) / 1100f;
        float left = x + width * Math.max(0f, 1.5f * phase - .5f);
        float right = x + width * Math.min(1f, 1.5f * phase);
        if (style == AOSP) {
            box(c, left, y - 2, right - left, 4, 2, accent);
            return;
        }
        wave.rewind();
        for (float i = left; i <= right; i += 2f) {
            float offset = 4f * (float) Math.sin((i - elapsed * .12f) * .28f);
            if (i == left) wave.moveTo(i, y + offset);
            else wave.lineTo(i, y + offset);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3f);
        paint.setColor(accent);
        c.drawPath(wave, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void box(Canvas c, float x, float y, float w, float h, float radius, int color) {
        paint.setColor(color);
        c.drawRoundRect(x, y, x + w, y + h, radius, radius, paint);
    }

    private void label(Canvas c, String text, float x, int y, int sp, int color, int width,
            boolean center) {
        paint.setTextAlign(center ? Paint.Align.CENTER : Paint.Align.LEFT);
        paint.setColor(color);
        paint.setTextSize(sp);
        float measured = paint.measureText(text);
        if (measured > width) paint.setTextSize(sp * width / measured);
        c.drawText(text, x, y, paint);
    }
}
