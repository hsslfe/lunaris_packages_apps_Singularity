package org.lunaris.settings.fragments.lockscreen

import android.content.Context
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings.Secure
import android.util.AttributeSet
import android.view.View
import android.widget.TextView
import com.android.settings.R
import com.android.settingslib.pulse.PulseRenderSettings
import com.android.settingslib.pulse.PulseRenderer
import kotlin.math.cos
import kotlin.math.sin

/** Feed a synthetic beat to SystemUI's renderer without starting audio capture or haptics. */
class PulsePreviewView(context: Context, attrs: AttributeSet) : View(context, attrs), PulseRenderSettings {
    private val keys = arrayOf(
        "lockscreen_pulse_enabled", "pulse_renderer", "pulse_color", "pulse_custom_color", "pulse_rounded_bars",
        "pulse_bar_count", "pulse_height_multiplier", "pulse_capture_mode",
        "pulse_show_when_unlocked", "pulse_above_navigation_bar", "media_player_pulse_enabled"
    )
    private val modes = resources.getStringArray(R.array.pulse_renderer_values)
    private val labels = resources.getStringArray(R.array.pulse_renderer_entries)
    private val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (observing && !refreshPending) {
                refreshPending = true
                postOnAnimation(refreshSettings)
            }
        }
    }
    private var refreshPending = false
    private val refreshSettings = Runnable {
        refreshPending = false
        if (observing) refresh()
    }
    private val nextFrame = Runnable { if (observing && renderer != null) invalidate() }
    private var renderer: PulseRenderer? = null
    private var observing = false
    private var resumed = false
    private var visible = false
    private var mode = "solid"
    private var palette = "lavalamp"
    private var tint = Color.WHITE
    private var rounded = false
    private var bars = FloatArray(0)
    private var waves = DoubleArray(0)
    private var pulseEnabled = false
    private var scale = 1f
    private var amplitude = false
    private var player = false
    private var navigation = false
    private var overNavigation = false

    fun setPreviewActive(active: Boolean) {
        resumed = active
        updatePlayback()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visible = isVisible
        updatePlayback()
    }

    override fun onDetachedFromWindow() {
        visible = false
        updatePlayback()
        super.onDetachedFromWindow()
    }

    private fun updatePlayback() {
        val active = resumed && visible && isAttachedToWindow
        if (active == observing) return
        observing = active
        if (active) {
            keys.forEach {
                context.contentResolver.registerContentObserver(Secure.getUriFor(it), false, observer)
            }
            refresh()
        } else {
            removeCallbacks(refreshSettings)
            removeCallbacks(nextFrame)
            refreshPending = false
            context.contentResolver.unregisterContentObserver(observer)
            renderer?.cleanup()
            renderer = null
            invalidate()
        }
    }

    private fun refresh() {
        val resolver = context.contentResolver
        fun value(key: String, fallback: Int = 0) = Secure.getInt(resolver, key, fallback)
        val index = modes.indexOf(Secure.getString(resolver, "pulse_renderer")).coerceAtLeast(0)
        mode = modes[index]
        palette = Secure.getString(resolver, "pulse_color") ?: "lavalamp"
        tint = value("pulse_custom_color", Color.WHITE)
        rounded = value("pulse_rounded_bars") != 0
        val count = value("pulse_bar_count", 32).coerceIn(8, 64)
        pulseEnabled = value("lockscreen_pulse_enabled") != 0
        val useAmplitude = value("pulse_capture_mode") == 1
        if (bars.size != count || useAmplitude != amplitude) {
            amplitude = useAmplitude
            bars = FloatArray(count)
            // Each component has a fixed spatial phase. Only its time phase changes.
            waves = DoubleArray(count * 4)
            for (i in bars.indices) {
                val x = i.toDouble() / count
                val first = if (amplitude) 17 * x else 23 * x
                val second = if (amplitude) 34 * x else 2.3 * i
                waves[4 * i] = sin(first)
                waves[4 * i + 1] = cos(first)
                waves[4 * i + 2] = sin(second)
                waves[4 * i + 3] = cos(second)
            }
        }
        player = value("media_player_pulse_enabled") != 0
        navigation = !player && value("pulse_show_when_unlocked") != 0
        overNavigation = navigation && value("pulse_above_navigation_bar") != 0
        scale = if (player) 1f else value("pulse_height_multiplier", 100).coerceIn(0, 200) / 100f
        val label = when {
            player -> R.string.pulse_preview_player
            navigation -> R.string.pulse_preview_nav
            else -> R.string.pulse_preview_lock
        }
        (parent as View).findViewById<TextView>(R.id.pulse_preview_style)?.text =
            resources.getString(label, labels[index])
        // Some styles cache geometry and paint caps when first sized.
        renderer?.cleanup()
        renderer = if (isPulseEnabled()) PulseRenderer(context, this).also {
            it.onMediaColorsChanged(context.getColor(android.R.color.system_accent2_200))
        } else null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        removeCallbacks(nextFrame)
        val pulse = renderer ?: return
        val h = height
        if (h <= 0 || width <= 0) return
        val dp = displayDensity()
        val topInset = minOf(8f * dp, h * 0.1f)
        val limit = h - topInset
        // The miniature has a full-size gesture handle. Give 10% a visible beat
        // above it, then interpolate to the tallest sample without flattening peaks.
        val sampleHeight = if (navigation) {
            val low = minOf(52f * dp, limit * 0.65f)
            val high = limit / 0.81f // maximum of the synthetic frequency mix
            if (scale <= 0.1f) low * (scale / 0.1f)
            else low + (high - low) * ((scale - 0.1f) / 1.9f)
        } else {
            h * scale
        }
        // 12 complete cycles per 50 seconds, at the original redraw cadence.
        val t = (SystemClock.uptimeMillis() % 50000L) * (24.0 * Math.PI / 50000.0)
        val beat = (1 + sin(4 * t)) * 0.5
        val a = if (amplitude) -3 * t else 3 * t
        val b = if (amplitude) 5 * t else -7 * t
        val sinA = sin(a)
        val cosA = cos(a)
        val sinB = sin(b)
        val cosB = cos(b)
        for (i in bars.indices) {
            val j = i * 4
            val first = waves[j] * cosA + waves[j + 1] * sinA
            val second = waves[j + 2] * cosB + waves[j + 3] * sinB
            val wave = if (amplitude) {
                0.36 + 0.21 * first + 0.13 * second
            } else {
                0.32 + 0.15 * first + 0.12 * second + 0.22 * beat * (1 - i.toDouble() / bars.size)
            }
            bars[i] = (sampleHeight * wave * (0.65 + beat * 0.35)).toFloat()
                .coerceIn(0f, limit)
        }
        pulse.updateHeights(bars)
        // SystemUI changes window stacking, not the vertical position of the bars.
        if (overNavigation) drawHandle(canvas)
        // Bound glow, particles and stroke caps as well as the bar coordinates.
        val checkpoint = canvas.save()
        canvas.clipRect(0f, topInset, width.toFloat(), h.toFloat())
        pulse.onDraw(canvas, width, h)
        canvas.restoreToCount(checkpoint)
        if (!player && !overNavigation) drawHandle(canvas)
        postDelayed(nextFrame, 33L)
    }

    private fun drawHandle(canvas: Canvas) {
        val dp = displayDensity()
        val mid = width / 2f
        val half = minOf(54 * dp, width * 0.3f)
        canvas.drawRoundRect(mid - half, height - 14 * dp, mid + half, height - 10 * dp,
            2 * dp, 2 * dp, handle)
    }

    override fun isPulseEnabled() = pulseEnabled
    override fun getStyleMode() = mode
    override fun getColorMode() = palette
    override fun getCustomColor() = tint
    override fun getBarCount() = bars.size
    override fun isRoundedBarsEnabled() = rounded
    override fun displayDensity() = resources.displayMetrics.density
}
