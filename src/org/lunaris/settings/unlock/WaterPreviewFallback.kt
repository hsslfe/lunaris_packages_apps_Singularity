// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.unlock

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.animation.doOnEnd
import kotlin.math.hypot
import kotlin.math.max

/** In-window rendering for devices where a separate EGL preview layer cannot start. */
internal class WaterPreviewFallback(
    context: Context,
    private val origin: Point,
    private val watercolor: Boolean,
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ripple = RadialGradient(0f, 0f, 1f,
        intArrayOf(0x00000000, 0x00228cbc, 0x671871ab, 0xb9e6ffff.toInt(),
            0x743ad4ff, 0x001b93df),
        floatArrayOf(0f, .72f, .84f, .88f, .91f, 1f), Shader.TileMode.CLAMP)
    private val pigments = intArrayOf(0x468cff, 0xa379ff, 0xff6394, 0x27dec0, 0xffae67)
        .map { color ->
            RadialGradient(0f, 0f, 1f, intArrayOf(color or 0xbd000000.toInt(),
                color or 0x85000000.toInt(), color), floatArrayOf(0f, .59f, 1f),
                Shader.TileMode.CLAMP)
        }
    private var fraction = 0f
    private var animator: ValueAnimator? = null

    fun start(durationMs: Long, done: Runnable) {
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = LinearInterpolator()
            addUpdateListener {
                fraction = it.animatedFraction
                invalidate()
            }
            doOnEnd { done.run() }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.removeAllListeners()
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val reach = hypot(max(origin.x, width - origin.x).toFloat(),
            max(origin.y, height - origin.y).toFloat())
        val saved = canvas.save()
        canvas.translate(origin.x.toFloat(), origin.y.toFloat())
        val fade = ((1f - fraction) * 2.6f).coerceIn(0f, 1f)
        if (watercolor) {
            val spread = reach * fraction * (2f - fraction)
            for (i in pigments.indices) {
                canvas.rotate(137.5f)
                val radius = spread * (.43f + i * .045f)
                val layer = canvas.save()
                canvas.translate(spread * .42f, 0f)
                canvas.scale(radius, radius * .81f)
                paint.shader = pigments[i]
                paint.alpha = (220 * fade).toInt()
                canvas.drawCircle(0f, 0f, 1f, paint)
                canvas.restoreToCount(layer)
            }
        } else {
            paint.shader = ripple
            for (i in 0..2) {
                val t = fraction - i * .105f
                if (t <= 0f) continue
                val radius = reach * 1.2f * t * (2f - t)
                val layer = canvas.save()
                canvas.scale(radius, radius)
                paint.alpha = ((255 - 56 * i) * fade).toInt()
                canvas.drawCircle(0f, 0f, 1f, paint)
                canvas.restoreToCount(layer)
            }
        }
        canvas.restoreToCount(saved)
    }
}
