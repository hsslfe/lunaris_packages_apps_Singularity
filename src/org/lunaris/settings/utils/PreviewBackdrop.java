// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.utils;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;

/** Outer preview surface, independent of the simulated display. */
public final class PreviewBackdrop extends GradientDrawable {
    private final boolean animationCard;

    public PreviewBackdrop(Context context) {
        this(context, false);
    }

    public static PreviewBackdrop forAnimation(Context context) {
        return new PreviewBackdrop(context, true);
    }

    private PreviewBackdrop(Context context, boolean animationCard) {
        this.animationCard = animationCard;
        float density = context.getResources().getDisplayMetrics().density;
        setGradientType(RADIAL_GRADIENT);
        int tone = context.getColor(android.R.color.system_accent1_600);
        if (animationCard) {
            // Keep a muted violet center and navy edges even with a neutral system palette.
            setGradientCenter(.46f, .36f);
            setColors(new int[] {
                    androidx.core.graphics.ColorUtils.blendARGB(0xff25203f, tone, .12f),
                    androidx.core.graphics.ColorUtils.blendARGB(0xff141b34, tone, .09f),
                    androidx.core.graphics.ColorUtils.blendARGB(0xff0c1123, tone, .06f)
            });
        } else {
            setGradientCenter(.5f, .13f);
            setColors(new int[] {tone, 0xff151e31, 0xff040508});
        }
        setCornerRadius(22f * density);
        int accent = context.getColor(android.R.color.system_accent1_200);
        setStroke(Math.max(1, Math.round(density)), (accent & 0xffffff) | 0xb0000000);
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        setGradientRadius(Math.max(1f, animationCard
                ? Math.max(bounds.width(), bounds.height()) * .9f : bounds.width() * .58f));
        super.onBoundsChange(bounds);
    }
}
