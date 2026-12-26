// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.quicksettings.modular

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.provider.Settings
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

class ClearButtonPreview(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var angle = 0f
    private var compression = 0f
    private var spin: ValueAnimator? = null
    var pill = false
        set(value) {
            field = value
            invalidate()
        }

    init {
        setOnClickListener { animateButton(down = false, clicked = true) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> animateButton(down = true, clicked = false)
            MotionEvent.ACTION_CANCEL -> animateButton(down = false, clicked = false)
            MotionEvent.ACTION_UP -> if (!isPressed) animateButton(down = false, clicked = false)
        }
        return super.onTouchEvent(event)
    }

    private fun animateButton(down: Boolean, clicked: Boolean) {
        spin?.cancel()
        val initial = compression
        val peak = maxOf(initial, 0.82f)
        val origin = (angle + 45f) % 90f - 45f
        val target = if (down) -24f else if (clicked) 90f else 0f
        fun ease(t: Float) = t * t * (3f - 2f * t)
        spin = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (down) 90L else if (clicked) 320L else 155L
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener {
                val t = it.animatedFraction
                angle = origin + (target - origin) * ease(t)
                compression = when {
                    down -> initial + (1f - initial) * ease(t)
                    !clicked -> initial * (1f - ease(t))
                    t < .16f -> initial + (peak - initial) * ease(t / .16f)
                    t < .60f -> peak - (peak + .22f) * ease((t - .16f) / .44f)
                    else -> -.22f * (1f - ease((t - .60f) / .40f))
                }
                invalidate()
            }
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        pill = Settings.Secure.getInt(context.contentResolver, "lunaris_modular_clear_pill", 0) != 0
    }

    override fun onDetachedFromWindow() {
        spin?.cancel()
        angle = 0f
        compression = 0f
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val radius = height * .46f
        val half = if (pill) width * .46f else radius
        canvas.translate(width / 2f, height / 2f)
        canvas.scale(1f - .05f * compression, 1f - .115f * compression)
        paint.color = context.getColor(android.R.color.system_accent1_200)
        canvas.drawRoundRect(-half, -radius, half, radius, radius, radius, paint)
        canvas.rotate(angle)
        paint.color = context.getColor(android.R.color.system_accent1_900)
        paint.strokeWidth = resources.displayMetrics.density * 2f
        val r = radius * .27f
        canvas.drawLine(-r, -r, r, r, paint)
        canvas.drawLine(-r, r, r, -r, paint)
    }
}
