/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.fragments.statusbar

import android.content.Context
import android.graphics.Canvas
import android.graphics.Picture
import android.util.AttributeSet
import android.view.View
import kotlin.math.roundToInt

/** Width-aware, transparent vector preview. No fixed-size bitmap or background panel. */
class IslandAppearancePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    private var preview: Picture? = null

    fun setPreview(picture: Picture) {
        val old = preview
        preview = picture
        if (old?.width != picture.width || old?.height != picture.height) requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val density = resources.displayMetrics.density
        val pictureWidth = preview?.width ?: 344
        val pictureHeight = preview?.height ?: 100
        val w = resolveSize((pictureWidth * density).roundToInt(), widthMeasureSpec)
        val scale = minOf(w.toFloat() / pictureWidth, density * 1.15f)
        val h = resolveSize((pictureHeight * scale).roundToInt(), heightMeasureSpec)
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val picture = preview ?: return
        if (width <= 0 || height <= 0) return
        val scale = minOf(width.toFloat() / picture.width, height.toFloat() / picture.height,
            resources.displayMetrics.density * 1.15f)
        val save = canvas.save()
        canvas.translate((width - picture.width * scale) / 2f, (height - picture.height * scale) / 2f)
        canvas.scale(scale, scale)
        canvas.drawPicture(picture)
        canvas.restoreToCount(save)
    }
}
