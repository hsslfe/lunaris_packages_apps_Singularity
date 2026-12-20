// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.themes

import android.animation.AnimatorSet
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.animation.AnimationUtils
import android.view.animation.LinearInterpolator
import android.view.animation.Transformation
import androidx.core.graphics.PathParser
import kotlin.math.roundToInt

/** Two decorative pages sharing the ROM's activity transforms. No audio or input. */
internal class TransitionPreview(context: Context) : View(context) {
    private val accent = context.getColor(android.R.color.system_accent1_200)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val parentFrame = Transformation()
    private val childFrame = Transformation()
    private val corners = Path()
    private var playback: AnimatorSet? = null
    private var showDetail = false
    private var highlight = false

    // Resolve dp translations at device scale before reducing the result to the phone shell.
    private val pageWidth = (360 * resources.displayMetrics.density).roundToInt()
    private val pageHeight = pageWidth * 2

    fun play(style: Int) {
        stop()
        if (!ValueAnimator.areAnimatorsEnabled()) return
        highlight = true
        playback = AnimatorSet().apply {
            playSequentially(transition(style, true), transition(style, false))
            start()
        }
    }

    private fun transition(style: Int, opening: Boolean): ValueAnimator {
        fun page(entering: Boolean) =
            AnimationUtils.createActivityPreviewAnimation(context, style, opening, entering).apply {
                initialize(pageWidth, pageHeight, pageWidth, pageHeight)
                startTime = 0L
            }

        val list = page(!opening)
        val detail = page(opening)
        val length = maxOf(list.computeDurationHint(), detail.computeDurationHint())
        return ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = if (opening) 200L else 750L
            duration = length
            interpolator = LinearInterpolator()
            addUpdateListener { clock ->
                val time = (clock.animatedFraction * length).toLong()
                parentFrame.clear()
                childFrame.clear()
                showDetail = opening || clock.animatedFraction < 1f
                if (showDetail) {
                    list.getTransformation(time, parentFrame)
                    detail.getTransformation(time, childFrame)
                } else {
                    highlight = false
                }
                invalidate()
            }
        }
    }

    fun stop() {
        playback?.cancel()
        playback = null
        showDetail = false
        highlight = false
        parentFrame.clear()
        childFrame.clear()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val save = canvas.save()
        canvas.scale(width / pageWidth.toFloat(), height / pageHeight.toFloat())
        drawPage(canvas, parentFrame, false)
        if (showDetail) drawPage(canvas, childFrame, true)
        canvas.restoreToCount(save)
        bar(canvas, width * .38f, height * .974f, width * .24f, height * .006f, 0xffeeeeee.toInt())
    }

    private fun drawPage(canvas: Canvas, frame: Transformation, detail: Boolean) {
        if (frame.alpha <= 0f) return
        val save = canvas.save()
        canvas.concat(frame.matrix)
        if (frame.hasClipRect()) canvas.clipRect(frame.clipRect)
        canvas.scale(pageWidth / 360f, pageHeight / 720f)
        if (detail) {
            canvas.clipPath(corners)
        } else {
            canvas.clipRect(0f, 0f, 360f, 720f)
        }
        if (frame.alpha < 1f) {
            canvas.saveLayerAlpha(0f, 0f, 360f, 720f, (255 * frame.alpha).roundToInt())
        }
        if (detail) drawSound(canvas) else drawSettings(canvas)
        canvas.restoreToCount(save)
    }

    private fun bar(c: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int,
            radius: Float = h / 2) {
        paint.color = color
        c.drawRoundRect(x, y, x + w, y + h, radius, radius, paint)
    }

    private val icons = arrayOf(
        "M2 9 Q12 0 22 9 M5 12 Q12 6 19 12 M8 15 Q12 12 16 15 M12 19h.1",
        "M6 6L17 17L12 22V2L17 7L6 18",
        "M5 17H19L17 14V10C17 2 7 2 7 10V14Z M10 20H14",
        "M3 9H7L12 5V19L7 15H3Z M15 9Q18 12 15 15 M18 6Q24 12 18 18",
        "M7 5H17V21H7Z M10 2H14 M10 16H14 M10 13H14",
        "M8 8A4 4 0 1 0 16 8A4 4 0 1 0 8 8 M4 20C4 13 20 13 20 20Z",
        "M12 2L21 6Q21 17 12 22Q3 17 3 6Z"
    ).map { requireNotNull(PathParser.createPathFromPathData(it)) }
    private val arrow = requireNotNull(PathParser.createPathFromPathData("M44 65H26L33 58M26 65L33 72"))
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val lengths = floatArrayOf(102f, 130f, 85f, 108f, 73f, 121f, 90f)
    private val waveform = floatArrayOf(4f, 8f, 13f, 21f, 32f, 43f, 54f, 65f, 74f)

    init {
        corners.addRoundRect(0f, 0f, 360f, 720f, 28f, 28f, Path.Direction.CW)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun drawSettings(c: Canvas) {
        c.drawColor(0xff16171b.toInt())
        bar(c, 26f, 60f, 108f, 12f, 0xffc0c2ca.toInt())
        for (i in icons.indices) {
            val y = 135f + i * 82f
            val active = i == 3 && highlight
            if (active) bar(c, 15f, y - 29f, 330f, 58f, accent and 0x24ffffff)
            bar(c, 26f, y - 18f, 36f, 36f, 0xff303136.toInt())
            stroke.color = if (active) accent else 0xffb8bac2.toInt()
            val save = c.save()
            c.translate(32f, y - 12f)
            c.drawPath(icons[i], stroke)
            c.restoreToCount(save)
            bar(c, 78f, y - 9f, lengths[i], 7f, if (active) accent else 0xffa1a3ac.toInt())
            bar(c, 78f, y + 5f, lengths[i] + 33f, 5f, 0xff595c67.toInt())
            stroke.color = 0xff838592.toInt()
            c.drawLine(311f, y - 5, 316f, y, stroke)
            c.drawLine(316f, y, 311f, y + 5, stroke)
        }
    }

    private fun drawSound(c: Canvas) {
        c.drawColor(0xff090a0e.toInt())
        stroke.color = accent
        c.drawPath(arrow, stroke)
        bar(c, 26f, 107f, 168f, 13f, 0xffcaccd4.toInt())
        for (i in -8..8) {
            val h = waveform[8 - kotlin.math.abs(i)]
            bar(c, 177.5f + 13f * i, 208f - h / 2, 5f, h, accent)
        }
        bar(c, 20f, 288f, 320f, 128f, 0xff1b1c21.toInt(), 18f)
        bar(c, 38f, 352f, 284f, 1f, 0xff383a42.toInt())
        for (i in 0..1) {
            val y = 320f + 64f * i
            bar(c, 40f, y - 4f, 110f, 8f, 0xff83858d.toInt())
            bar(c, 277f, y - 11f, 44f, 22f, if (i == 0) accent else 0xff46484e.toInt())
            bar(c, 302f - 22f * i, y - 8f, 16f, 16f, if (i == 0) -1 else 0xffbfc1c8.toInt())
        }
    }
}
