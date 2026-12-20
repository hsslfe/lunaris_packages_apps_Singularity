/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.settings.utils;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** One finite clock for the preview panel and its staggered children. */
public final class PreviewSpring {
    private static final int DURATION = 1260;
    private final ValueAnimator clock = ValueAnimator.ofFloat(0f, 1f);
    private final View owner;
    private float time = 1f;

    public PreviewSpring(View owner) {
        this.owner = owner;
        clock.setDuration(DURATION);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(a -> {
            time = a.getAnimatedFraction();
            owner.invalidate();
        });
    }

    public void play() {
        stop();
        if (!ValueAnimator.areAnimatorsEnabled() || !owner.isAttachedToWindow()) return;
        time = 0f;
        clock.start();
    }

    public void stop() {
        clock.cancel();
        time = 1f;
        owner.invalidate();
    }

    private static float remaining(float t, float decay, float frequency) {
        if (t >= 1f) return 0f;
        return (float) (Math.exp(-decay * t) * (Math.cos(frequency * t)
                + decay / frequency * Math.sin(frequency * t)));
    }

    public float offset(boolean expanded) {
        return remaining(time, expanded ? 4.3f : 4.8f, 11.5f);
    }

    // Show a small final volume step without touching a real stream.
    public float level(int percent) {
        float t = Math.max(0f, (time * DURATION - 740f) / 520f);
        return percent / 100f - .08f * remaining(t, 4.7f, 6f);
    }

    public float opacity() {
        float t = Math.min(1f, time / .35f);
        return t * t * (3f - 2f * t);
    }

    // Caller restores the canvas after drawing the complete action or slider.
    public int beginItem(Canvas c, int index, float x, float y, float lift) {
        int save = c.save();
        float t = Math.max(0f, (time * DURATION - 100 - 120 * index) / 660f);
        if (t >= 1f) return save;
        float offset = remaining(t, 5f, 10f);
        float scale = 1f - .18f * offset;
        c.translate(0, lift * offset);
        c.scale(scale, scale, x, y);
        if (t < .45f) c.saveLayerAlpha(null, Math.round(255 * t / .45f));
        return save;
    }
}
