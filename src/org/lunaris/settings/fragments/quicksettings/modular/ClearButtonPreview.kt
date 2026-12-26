// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.quicksettings.modular

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.provider.Settings
import android.util.AttributeSet
import android.view.View

class ClearButtonPreview(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var angle = 0f
    private var spin: ValueAnimator? = null
    var pill = false
        set(value) {
            field = value
            invalidate()
        }

    init {
        setOnClickListener {
            spin?.cancel()
            spin = ValueAnimator.ofFloat(angle % 90f, -24f, 90f).apply {
                duration = 330L
                addUpdateListener {
                    angle = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        pill = Settings.Secure.getInt(context.contentResolver, "lunaris_modular_clear_pill", 0) != 0
    }

    override fun onDetachedFromWindow() {
        spin?.cancel()
        angle = 0f
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val radius = height * .46f
        val half = if (pill) width * .46f else radius
        canvas.translate(width / 2f, height / 2f)
        val scale = 1f - .08f * (-angle / 24f).coerceIn(0f, 1f)
        canvas.scale(scale, scale)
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
