/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.fragments.statusbar

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Picture
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.LinearInterpolator
import kotlin.math.roundToInt

/** Only the pill casts a shadow. Its transparent margins reserve room for the effects. */
class IslandAppearancePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    internal class Sample(
        val picture: Picture,
        val bounds: RectF,
        val radius: Float,
        val elevationDp: Int,
        val rotationMs: Long,
        val draw: (Canvas, Float) -> Unit,
    )

    private var sample: Sample? = null
    private var rotationAnimator: ValueAnimator? = null
    private var degrees = 0f

    init {
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val item = sample
                if (item == null || width == 0 || height == 0) {
                    outline.setEmpty()
                    return
                }
                val scale = previewScale(item.picture)
                val dx = (width - item.picture.width * scale) / 2f
                val dy = (height - item.picture.height * scale) / 2f
                val rect = item.bounds
                outline.setRoundRect(
                    (dx + rect.left * scale).roundToInt(),
                    (dy + rect.top * scale).roundToInt(),
                    (dx + rect.right * scale).roundToInt(),
                    (dy + rect.bottom * scale).roundToInt(),
                    item.radius * scale,
                )
                outline.alpha = 1f
            }
        }
    }

    internal fun setPreview(item: Sample) {
        val old = sample?.picture
        sample = item
        if (old == null || old.width != item.picture.width || old.height != item.picture.height) requestLayout()
        updateShadow()
        updateAnimation()
        invalidate()
    }

    private fun previewScale(picture: Picture) = minOf(
        width.toFloat() / picture.width, height.toFloat() / picture.height,
        resources.displayMetrics.density * 1.15f,
    )

    private fun updateShadow() {
        val item = sample ?: return
        elevation = item.elevationDp * previewScale(item.picture)
        invalidateOutline()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateShadow()
    }

    private fun updateAnimation() {
        val period = sample?.rotationMs ?: 0L
        if (period == 0L || !isAttachedToWindow || !isShown || windowVisibility != VISIBLE ||
            !ValueAnimator.areAnimatorsEnabled()) {
            stopAnimation()
            return
        }
        if (rotationAnimator?.duration == period) return
        stopAnimation()
        rotationAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = period
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                // The sample draws whole degrees, even on high-refresh displays.
                val next = (it.animatedValue as Float).toInt().toFloat()
                if (degrees != next) {
                    degrees = next
                    invalidate()
                }
            }
            start()
        }
    }

    private fun stopAnimation() {
        rotationAnimator?.cancel()
        rotationAnimator = null
        degrees = 0f
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) updateAnimation() else stopAnimation()
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val density = resources.displayMetrics.density
        val pictureWidth = sample?.picture?.width ?: 344
        val pictureHeight = sample?.picture?.height ?: 100
        val w = resolveSize((pictureWidth * density).roundToInt(), widthMeasureSpec)
        val scale = minOf(w.toFloat() / pictureWidth, density * 1.15f)
        val h = resolveSize((pictureHeight * scale).roundToInt(), heightMeasureSpec)
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val item = sample ?: return
        val picture = item.picture
        if (width <= 0 || height <= 0) return
        val scale = previewScale(picture)
        val save = canvas.save()
        canvas.translate((width - picture.width * scale) / 2f, (height - picture.height * scale) / 2f)
        canvas.scale(scale, scale)
        item.draw(canvas, degrees)
        canvas.restoreToCount(save)
    }
}
