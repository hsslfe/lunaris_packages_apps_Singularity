// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.notifications

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.dynamicanimation.animation.FloatValueHolder
import com.android.settings.R
import com.android.systemui.statusbar.notification.liquidisland.IslandGlassMode
import com.android.systemui.statusbar.notification.liquidisland.LiquidDropRenderer
import com.android.systemui.statusbar.notification.liquidisland.LiquidShape
import org.lunaris.settings.utils.PreviewBackdrop
import kotlin.math.min
import kotlin.math.roundToInt

/** A local sample using the same shape and shader as the SystemUI window. */
class LiquidIslandPreview(context: Context, private val replay: View) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(n: Int) = (density * n).roundToInt()
    private val shape = LiquidShape()
    private val renderer = LiquidDropRenderer(3f * density)
    private val glass = IslandGlassMode(context) { if (style == 0 && progress > 0f) invalidate() }
    private var watchingGlass = false
    private val wallpaper = PreviewBackdrop.forLiquidIsland(context)
    private val blurred = RenderNode("Island preview wallpaper")
    private val clip = Path()
    private val rect = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val row = TextView(context)
    private val entrance = PathInterpolator(.25f, .1f, .25f, 1f)
    private val exit = PathInterpolator(.45f, 0f, .8f, .4f)
    private var animator: ValueAnimator? = null
    private var progress = 0f
    private var wobble = 0f
    private var active = false
    private var style = 0
    private var offset = 0
    private var timeout = 0L
    private val spring = SpringAnimation(FloatValueHolder(0f)).apply {
        spring = SpringForce(0f).setStiffness(380f).setDampingRatio(.32f)
        minimumVisibleChange = .001f
        addUpdateListener { _, value, _ ->
            wobble = value
            frame()
        }
    }
    private val start = Runnable { animateDrop(true) }
    private val dismiss = Runnable { animateDrop(false) }
    private val reload = Runnable { if (active) refresh(110) }
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (!active) return
            removeCallbacks(reload)
            postOnAnimation(reload)
        }
    }

    init {
        background = wallpaper
        clipToOutline = true
        foreground = GradientDrawable().apply {
            cornerRadius = 22f * density
            setColor(Color.TRANSPARENT)
            setStroke(dp(1).coerceAtLeast(1),
                (context.getColor(android.R.color.system_accent1_200) and 0xffffff) or 0xb0000000.toInt())
        }
        row.apply {
            text = context.getString(R.string.drop_preview_message).replace(" · ", "\n")
            textSize = 12f
            setTextColor(Color.WHITE)
            isSingleLine = false
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = false
            setPaddingRelative(dp(8), 0, dp(12), 0)
            compoundDrawablePadding = dp(8)
            val avatar = context.getDrawable(android.R.drawable.ic_menu_myplaces)!!.mutate()
            avatar.setTint(Color.WHITE)
            val circle = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(AVATAR_COLOR)
            }
            val icon = android.graphics.drawable.LayerDrawable(arrayOf(circle, avatar))
            icon.setLayerInset(1, dp(5), dp(5), dp(5), dp(5))
            icon.setBounds(0, 0, dp(29), dp(29))
            setCompoundDrawablesRelative(icon, null, null, null)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            alpha = 0f
        }
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(44), Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            .apply { setMargins(dp(12), 0, dp(12), 0) })
        replay.setOnClickListener { refresh(0) }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val available = MeasureSpec.getSize(heightSpec)
        val h = min(available, (available * .34f).roundToInt().coerceIn(dp(100), dp(184)))
        val params = row.layoutParams as LayoutParams
        params.width = (MeasureSpec.getSize(widthSpec) - dp(24)).coerceIn(1, dp(340))
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        blurred.discardDisplayList()
        if (active) refresh(180)
    }

    fun resumePreview() {
        if (active) return
        active = true
        for (key in arrayOf(Settings.System.HEADS_UP_LIQUID_ISLAND,
                Settings.System.HEADS_UP_LIQUID_ISLAND_STYLE,
                Settings.System.HEADS_UP_LIQUID_ISLAND_TIMEOUT, Settings.System.HEADS_UP_TIMEOUT,
                OFFSET)) {
            context.contentResolver.registerContentObserver(Settings.System.getUriFor(key), false,
                observer, UserHandle.USER_CURRENT)
        }
        refresh(180)
    }

    fun pausePreview() {
        if (!active) return
        active = false
        context.contentResolver.unregisterContentObserver(observer)
        observeGlass(false)
        reset()
    }

    private fun observeGlass(enabled: Boolean) {
        if (watchingGlass == enabled) return
        watchingGlass = enabled
        if (enabled) {
            glass.start()
        } else {
            glass.stop()
            blurred.discardDisplayList()
        }
    }

    private fun reset() {
        removeCallbacks(reload)
        removeCallbacks(start)
        removeCallbacks(dismiss)
        animator?.run {
            removeAllListeners()
            removeAllUpdateListeners()
            cancel()
        }
        animator = null
        spring.cancel()
        wobble = 0f
        progress = 0f
        row.alpha = 0f
        invalidate()
    }

    private fun read(key: String, fallback: Int = 0) =
        Settings.System.getIntForUser(context.contentResolver, key, fallback, UserHandle.USER_CURRENT)

    private fun refresh(delay: Long) {
        reset()
        val enabled = read(Settings.System.HEADS_UP_LIQUID_ISLAND) != 0
        replay.isEnabled = enabled
        replay.alpha = if (enabled) 1f else .45f
        if (!enabled || !active) {
            observeGlass(false)
            return
        }
        style = read(Settings.System.HEADS_UP_LIQUID_ISLAND_STYLE).coerceIn(0, 2)
        observeGlass(style == 0)
        offset = read(OFFSET).coerceIn(0, 96)
        val seconds = read(Settings.System.HEADS_UP_LIQUID_ISLAND_TIMEOUT)
        val duration = if (seconds > 0) seconds else read(Settings.System.HEADS_UP_TIMEOUT, 5)
        val millis = duration.coerceIn(1, Int.MAX_VALUE / 1000) * 1000
        timeout = if (seconds == -1) -1 else context.getSystemService(AccessibilityManager::class.java)
            ?.getRecommendedTimeoutMillis(millis, AccessibilityManager.FLAG_CONTENT_TEXT or
                AccessibilityManager.FLAG_CONTENT_ICONS or AccessibilityManager.FLAG_CONTENT_CONTROLS)
            ?.toLong() ?: millis.toLong()
        postDelayed(start, delay)
    }

    private fun animateDrop(enter: Boolean) {
        if (!active || !isAttachedToWindow || row.width <= 0) return
        if (enter && timeout > 0) postDelayed(dismiss, timeout)
        val target = if (enter) 1f else 0f
        if (!ValueAnimator.areAnimatorsEnabled()) {
            progress = target
            frame()
            return
        }
        var landed = false
        animator = ValueAnimator.ofFloat(progress, target).apply {
            duration = if (enter) 680L else 520L
            interpolator = if (enter) entrance else exit
            addUpdateListener {
                progress = it.animatedValue as Float
                if (enter && !landed && progress >= .9f) {
                    landed = true
                    spring.setStartValue(0f).setStartVelocity(2.4f).start()
                }
                frame()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    animator = null
                }
            })
            start()
        }
    }

    private fun frame() {
        val h = row.height.toFloat()
        val space = (height - h - dp(10)).coerceAtLeast(0f)
        val top = dp(28) + offset / 96f * (space - dp(28)).coerceIn(0f, dp(96).toFloat())
        shape.updateDrop(progress, width / 2f, dp(16).toFloat(), 7f * density,
            width / 2f, top, row.width * (1f + .045f * wobble), h * (1f - .06f * wobble),
            h / 2f, h)
        val x = ((progress - .8f) / .2f).coerceIn(0f, 1f)
        row.alpha = x * x * (3f - 2f * x)
        row.translationY = shape.bodyCenterY - h / 2f
        row.scaleX = .9f + .1f * row.alpha
        row.scaleY = row.scaleX
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        paint.color = Color.BLACK
        canvas.drawCircle(width / 2f, dp(16).toFloat(), 6.5f * density, paint)
        if (progress <= 0f || shape.isEmpty) return
        rect.set(shape.bodyLeft, shape.bodyTop, shape.bodyRight, shape.bodyBottom)
        clip.rewind()
        clip.addRoundRect(rect, shape.bodyRadius, shape.bodyRadius, Path.Direction.CW)
        if (style == 0 && glass.blurDisabled) {
            renderer.drawGlass(canvas, shape, progress)
        } else if (style == 0) {
            if (progress > .86f && canvas.isHardwareAccelerated) {
                if (!blurred.hasDisplayList()) {
                    blurred.setPosition(0, 0, width, height)
                    blurred.setRenderEffect(RenderEffect.createBlurEffect(
                        20f * density, 20f * density, Shader.TileMode.CLAMP))
                    wallpaper.draw(blurred.beginRecording())
                    blurred.endRecording()
                }
                val save = canvas.save()
                canvas.clipPath(clip)
                canvas.drawRenderNode(blurred)
                canvas.restoreToCount(save)
            }
            renderer.draw(canvas, shape, 0xaa1a1c23.toInt(), .12f, .22f)
        } else {
            renderer.draw(canvas, shape, if (style == 1) 0xff101114.toInt() else 0xff298547.toInt(),
                .07f, .16f)
        }
        if (row.alpha > 0f) {
            val save = canvas.save()
            canvas.clipPath(clip)
            super.dispatchDraw(canvas)
            canvas.restoreToCount(save)
        }
    }

    private companion object {
        const val OFFSET = "heads_up_liquid_island_vertical_offset"
        const val AVATAR_COLOR = 0xff4167a5.toInt()
    }
}
