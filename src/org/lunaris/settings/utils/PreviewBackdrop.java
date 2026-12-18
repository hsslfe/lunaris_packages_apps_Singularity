// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.utils;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;

/** Liquid Island's outer preview surface, independent of the simulated display. */
public final class PreviewBackdrop extends GradientDrawable {
    public PreviewBackdrop(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        setGradientType(RADIAL_GRADIENT);
        setGradientCenter(.5f, .13f);
        setColors(new int[] {
                context.getColor(android.R.color.system_accent1_600), 0xff151e31, 0xff040508
        });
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
