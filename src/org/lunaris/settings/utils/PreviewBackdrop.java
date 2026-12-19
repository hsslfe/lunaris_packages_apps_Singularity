// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.utils;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;
import android.graphics.drawable.GradientDrawable;

/** Liquid Island's outer preview surface, independent of the simulated display. */
public final class PreviewBackdrop extends GradientDrawable {
    private final View phone;
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius;

    public PreviewBackdrop(Context context) {
        this(context, null);
    }

    public PreviewBackdrop(Context context, View phone) {
        this.phone = phone;
        float density = context.getResources().getDisplayMetrics().density;
        setGradientType(RADIAL_GRADIENT);
        int tone = context.getColor(android.R.color.system_accent1_600);
        radius = 18f * density;
        if (phone != null) {
            glow.setColor(0x10ffffff);
            glow.setShadowLayer(10f * density, 0f, 0f, 0x24ffffff);
            phone.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> invalidateSelf());
            // Keep a tinted floor even at the far corners of tall charging cards.
            setGradientCenter(.5f, .42f);
            setColors(new int[] {
                    androidx.core.graphics.ColorUtils.blendARGB(0xff0b0e14, tone, .38f),
                    androidx.core.graphics.ColorUtils.blendARGB(0xff0b0e14, tone, .21f),
                    androidx.core.graphics.ColorUtils.blendARGB(0xff0b0e14, tone, .12f)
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
    public void draw(Canvas canvas) {
        super.draw(canvas);
        if (phone == null || phone.getVisibility() != View.VISIBLE || phone.getWidth() == 0) return;
        // The miniature phone is a direct child of the card. Leave its content untouched.
        canvas.drawRoundRect(phone.getLeft(), phone.getTop(), phone.getRight(), phone.getBottom(),
                radius, radius, glow);
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        setGradientRadius(Math.max(1f, phone != null
                ? Math.max(bounds.width(), bounds.height()) * .9f : bounds.width() * .58f));
        super.onBoundsChange(bounds);
    }
}
