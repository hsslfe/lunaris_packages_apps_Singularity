// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.media

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RenderEffect
import android.graphics.Shader
import android.view.View
import com.android.internal.graphics.ColorUtils

/** Local sample cover. Cache paths and shaders so the seekbar never regenerates artwork. */
internal class PlayerArtwork(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tint = context.getColor(android.R.color.system_accent1_300)
    private val dusk = context.getColor(android.R.color.system_accent1_800)
    private val night = ColorUtils.blendARGB(dusk, Color.BLACK, .67f)
    private val sun = 0xffffad91.toInt()
    private val far = Path()
    private val near = Path()
    private var sky: Shader? = null
    private var glow: Shader? = null
    private var solidGradient: Shader? = null
    private var mode = 0

    fun show(value: Int) {
        if (mode == value) return
        mode = value
        val blur = 14f * resources.displayMetrics.density
        setRenderEffect(if (value == 1) RenderEffect.createBlurEffect(
            blur, blur, Shader.TileMode.CLAMP) else null)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w == 0 || h == 0) return
        solidGradient = LinearGradient(0f, 0f, 0f, h.toFloat(), dusk, night, Shader.TileMode.CLAMP)
        sky = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(
            dusk, tint, sun, night), floatArrayOf(0f, .31f, .58f, 1f), Shader.TileMode.CLAMP)
        glow = RadialGradient(w * .84f, h * .04f, w * .83f,
            intArrayOf(sun, tint, dusk, night), null, Shader.TileMode.CLAMP)
        far.reset()
        far.moveTo(0f, .57f*h)
        far.lineTo(.21f*w, .36f*h)
        far.lineTo(.52f*w, .65f*h)
        far.lineTo(.82f*w, .39f*h)
        far.lineTo(w.toFloat(), .58f*h)
        far.lineTo(w.toFloat(), h.toFloat())
        far.lineTo(0f, h.toFloat())
        far.close()
        near.reset()
        near.moveTo(0f, .46f*h)
        near.lineTo(.38f*w, .77f*h)
        near.lineTo(.49f*w, .70f*h)
        near.lineTo(.61f*w, .78f*h)
        near.lineTo(w.toFloat(), .51f*h)
        near.lineTo(w.toFloat(), h.toFloat())
        near.lineTo(0f, h.toFloat())
        near.close()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        when (mode) {
            0, 1 -> {
                paint.shader = sky
                canvas.drawRect(0f, 0f, w, h, paint)
                paint.shader = null
                paint.color = sun
                canvas.drawCircle(w * .64f, h * .39f, h * .19f, paint)
                paint.color = dusk
                canvas.drawPath(far, paint)
                paint.color = night
                canvas.drawPath(near, paint)
            }
            2, 4 -> {
                paint.shader = if (mode == 2) glow else solidGradient
                canvas.drawRect(0f, 0f, w, h, paint)
                paint.shader = null
            }
            3 -> canvas.drawColor(dusk)
        }
    }
}
