// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.utils;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;

import androidx.core.graphics.ColorUtils;

/** Outer preview surface, independent of the simulated display. */
public final class PreviewBackdrop extends GradientDrawable {
    public PreviewBackdrop(Context context) {
        this(context, islandColors(context), true);
    }

    public static PreviewBackdrop forAnimation(Context context) {
        int tone = context.getColor(android.R.color.system_accent1_600);
        int[] colors = tintStops(tone, 0xff2c394e, 0xff101929, 0xff090d16);
        colors[0] = ColorUtils.blendARGB(colors[0], tone, .20f);
        colors[1] = ColorUtils.blendARGB(colors[1], tone, .08f);
        colors[2] = ColorUtils.blendARGB(colors[2], tone, .03f);
        return new PreviewBackdrop(context, colors, true);
    }

    // The drop previews draw their outline above the glass, outside the blur source.
    public static PreviewBackdrop forLiquidIsland(Context context) {
        return new PreviewBackdrop(context, islandColors(context), false);
    }

    public static PreviewBackdrop forHeadsUpDrop(Context context) {
        int tone = context.getColor(android.R.color.system_accent1_700);
        return new PreviewBackdrop(context, tintStops(tone, tone, 0xff111625, 0xff040508), false);
    }

    private static int[] islandColors(Context context) {
        int tone = context.getColor(android.R.color.system_accent1_600);
        return tintStops(tone, tone, 0xff151e31, 0xff040508);
    }

    /** Keep the original blue stops exactly. For other palettes, change hue at constant L*. */
    private static int[] tintStops(int tone, int... stops) {
        float[] hsv = new float[3];
        Color.colorToHSV(tone, hsv);
        if (hsv[0] >= 200f && hsv[0] <= 235f && hsv[1] >= .10f) return stops;

        double[] lab = new double[3];
        ColorUtils.colorToLAB(tone, lab);
        // Fade towards grayscale for low-chroma Monet palettes instead of amplifying noise.
        double chroma = Math.max(18.0, Math.hypot(lab[1], lab[2]));
        double a = lab[1] / chroma;
        double b = lab[2] / chroma;
        for (int i = 0; i < stops.length; i++) {
            if (stops[i] == tone) continue;
            ColorUtils.colorToLAB(stops[i], lab);
            double depth = Math.hypot(lab[1], lab[2]);
            stops[i] = ColorUtils.LABToColor(lab[0], a * depth, b * depth);
        }
        return stops;
    }

    private PreviewBackdrop(Context context, int[] colors, boolean drawOutline) {
        float density = context.getResources().getDisplayMetrics().density;
        setGradientType(RADIAL_GRADIENT);
        setGradientCenter(.5f, .13f);
        setColors(colors);
        setCornerRadius(22f * density);
        if (drawOutline) {
            int accent = context.getColor(android.R.color.system_accent1_200);
            setStroke(Math.max(1, Math.round(density)), ColorUtils.setAlphaComponent(accent, 176));
        }
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        setGradientRadius(Math.max(1f, bounds.width() * .58f));
        super.onBoundsChange(bounds);
    }
}
