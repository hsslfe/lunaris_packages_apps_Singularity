// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.utils;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;

/** Outer preview surface, independent of the simulated display. */
public final class PreviewBackdrop extends GradientDrawable {
    public PreviewBackdrop(Context context) {
        this(context, false);
    }

    public static PreviewBackdrop forAnimation(Context context) {
        return new PreviewBackdrop(context, true);
    }

    private PreviewBackdrop(Context context, boolean animationCard) {
        float density = context.getResources().getDisplayMetrics().density;
        setGradientType(RADIAL_GRADIENT);
        int tone = context.getColor(android.R.color.system_accent1_600);
        setGradientCenter(.5f, .13f);
        if (animationCard) {
            // Tint the top highlight with Monet while keeping the base deep navy.
            setColors(new int[] {
                    androidx.core.graphics.ColorUtils.blendARGB(0xff2c394e, tone, .20f),
                    androidx.core.graphics.ColorUtils.blendARGB(0xff101929, tone, .08f),
                    androidx.core.graphics.ColorUtils.blendARGB(0xff090d16, tone, .03f)
            });
        } else {
            setColors(new int[] {tone, 0xff151e31, 0xff040508});
        }
        setCornerRadius(22f * density);
        int accent = context.getColor(android.R.color.system_accent1_200);
        setStroke(Math.max(1, Math.round(density)), (accent & 0xffffff) | 0xb0000000);
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        setGradientRadius(Math.max(1f, bounds.width() * .58f));
        super.onBoundsChange(bounds);
    }
}
