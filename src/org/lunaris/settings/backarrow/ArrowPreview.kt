// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.backarrow

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import com.android.settingslib.backarrow.*

/** The tiles show the resting pose. Only the main display runs the gesture simulation. */
internal class ArrowPreview(context: Context, private val tile: Boolean = false) : View(context) {
    private val renderer = BackArrowRenderer()
    private val palette = BackArrowPalette()
    private val frame = BackArrowFrame()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dp = resources.displayMetrics.density
    private val demo = BackArrowDemo(0, 0f, 3.4f, 2.75f)
    private var options = ArrowOptions()
    private var left = false
    private var animator: ValueAnimator? = null

    fun show(value: ArrowOptions, fromLeft: Boolean, backgroundEnabled: Boolean, dark: Boolean = true) {
        options = value
        left = fromLeft
        palette.set(context, value.style, value.tint, dark)
        renderer.configure(value, context.getColor(com.android.internal.R.color.materialColorPrimary),
            backgroundEnabled)
        if (animator == null) {
            demo.rest()
            demo.sim.fill(frame)
        }
        invalidate()
    }

    fun play(slow: Boolean) {
        stop()
        if (!ValueAnimator.areAnimatorsEnabled() || options.style == BackArrowStyle.NONE) return
        demo.restart()
        var steps = 0
        animator = ValueAnimator.ofInt(0, 156).apply {
            duration = (if (slow) 2100L else 950L) * 100 / options.speed
            interpolator = LinearInterpolator()
            addUpdateListener {
                val target = it.animatedValue as Int
                while (steps < target) {
                    demo.step(1f / 120f)
                    steps++
                }
                demo.sim.fill(frame)
                invalidate()
            }
            start()
        }
    }

    fun stop() {
        animator?.cancel()
        animator = null
        demo.rest()
        demo.sim.fill(frame)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val middle = height * .5f
        if (!tile) {
            paint.style = Paint.Style.FILL
            repeat(4) { row ->
                val y = height * (row + .5f) / 4
                paint.color = 0x20ffffff
                canvas.drawCircle(width * .15f, y, 7 * dp, paint)
                canvas.drawRoundRect(width * .26f, y - 7 * dp, width * .62f, y - 2 * dp,
                    3 * dp, 3 * dp, paint)
                paint.color = 0x11ffffff
                canvas.drawRoundRect(width * .26f, y + 2 * dp, width * .77f, y + 6 * dp,
                    2 * dp, 2 * dp, paint)
            }
        }
        if (options.style == BackArrowStyle.NONE) {
            if (tile) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2 * dp
                paint.color = palette.mono
                val x = width / 2f
                canvas.drawCircle(x, middle, 11 * dp, paint)
                canvas.drawLine(x - 8 * dp, middle + 8 * dp, x + 8 * dp, middle - 8 * dp, paint)
            }
            return
        }
        val unit = if (tile) minOf(.67f * dp, width / 105f)
            else minOf(dp * options.size / 100f, width / 100f, height / 64f)
        frame.room = width / unit
        val center = frame.translation + frame.width / 2f
        val inset = if (tile && options.style != BackArrowStyle.WAVE) width / 2f - unit *
            (center + if (options.style == BackArrowStyle.ARROW) 13f else 0f) else 0f
        canvas.save()
        canvas.translate(if (left) inset else width - inset, middle)
        canvas.scale(if (left) unit else -unit, unit)
        renderer.draw(canvas, options.style, frame, palette, left != (layoutDirection == LAYOUT_DIRECTION_RTL))
        canvas.restore()
    }
}
