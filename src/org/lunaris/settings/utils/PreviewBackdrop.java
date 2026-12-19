// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.utils;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;

/** Liquid Island's outer preview surface, independent of the simulated display. */
public final class PreviewBackdrop extends GradientDrawable {
    private final boolean soft;

    public PreviewBackdrop(Context context) {
        this(context, false);
    }

    public PreviewBackdrop(Context context, boolean soft) {
        this.soft = soft;
        float density = context.getResources().getDisplayMetrics().density;
        setGradientType(RADIAL_GRADIENT);
        int tone = context.getColor(android.R.color.system_accent1_600);
        if (soft) {
            // Keep a tinted floor even at the far corners of tall charging cards.
            setGradientCenter(.5f, .30f);
            setColors(new int[] {
                    androidx.core.graphics.ColorUtils.blendARGB(0xff101217, tone, .46f),
                    androidx.core.graphics.ColorUtils.blendARGB(0xff101217, tone, .24f),
                    androidx.core.graphics.ColorUtils.blendARGB(0xff101217, tone, .13f)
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
        setGradientRadius(Math.max(1f, soft
                ? Math.max(bounds.width(), bounds.height()) * .9f : bounds.width() * .58f));
        super.onBoundsChange(bounds);
    }
}
