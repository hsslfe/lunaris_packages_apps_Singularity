// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.lockscreen

import android.animation.ValueAnimator
import android.content.Context
import android.database.ContentObserver
import android.graphics.*
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import com.android.settings.R
import com.android.systemui.media.controls.shared.MediaSeekBarStyle
import org.lunaris.settings.media.PlayerCard
import org.lunaris.settings.media.PlayerSurface
import org.lunaris.settings.utils.PreviewBackdrop
import org.xmlpull.v1.XmlPullParser
import kotlin.math.*

/** The compact demo never reads a media session or starts a real activity. */
class NowBarPreview(context: Context, attrs: AttributeSet) : FrameLayout(context, attrs) {
    private var mainPage = false
    private var hotspot = false
    private var profile = "music"
    private val resolver = context.contentResolver
    private val values = mutableMapOf<String, Int>()
    private val effects = mutableMapOf<String, Int>()
    private val contours = mutableMapOf<String, Int>()
    private val keys = mutableSetOf<String>()
    private var configured = false
    private var active = false
    private var previewVisible = false
    private var playing = true
    private var positionMs = 84000
    private var lastTick = 0L
    private var renderTimeMs = SystemClock.uptimeMillis()
    private var expanded: PlayerCard? = null
    private var notifications = false
    private val accent = context.getColor(android.R.color.system_accent1_200)
    private val title = context.getString(R.string.now_bar_demo_title)
    private val artist = context.getString(R.string.now_bar_demo_artist)
    private val artistLine = "$title · $artist"
    private val notificationLabel = context.getString(R.string.now_bar_demo_notifications)
    private val hotspotLabel = context.getString(R.string.now_bar_demo_hotspot)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pill = RectF()
    private val path = Path()
    private val matrix = Matrix()
    private val controls = FloatArray(3)
    private var scale = 1f
    private var downX = 0f
    private var downY = 0f
    private var phase = 0f
    private var motionMs = 0L
    private val waveEase = android.view.animation.PathInterpolator(.4f, 0f, .2f, 1f)
    private var animate = false
    private var transitionStart = 0L
    private val frame = Runnable {
        if (active && previewVisible) invalidate()
    }
    private val update = Runnable {
        if (active) {
            refreshExpanded()
            invalidate()
        }
    }
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            if (!active) return
            shaders.clear()
            val key = uri?.lastPathSegment
            if (key == null) keys.forEach(::read) else read(key)
            if (mainPage && key?.startsWith("now_bar_expanded_") == true) expand()
            if (mainPage && key == "now_bar" && !enabledDemo()) collapse()
            removeCallbacks(update)
            postOnAnimation(update)
        }
    }

    fun configure(page: String) {
        mainPage = page == "main"
        hotspot = page == "other"
        profile = if (hotspot) "other" else "music"
        background = PreviewBackdrop.forAnimation(context)
        setWillNotDraw(false)
        // Collect hidden and dependent preferences too, even after a preset rebuilds the list.
        val appearance = if (hotspot) R.xml.lunaris_now_bar_other_appearance
            else R.xml.lunaris_now_bar_music_appearance
        for (id in intArrayOf(R.xml.lunaris_now_bar, appearance)) {
            resources.getXml(id).use { xml ->
                while (xml.next() != XmlPullParser.END_DOCUMENT) {
                    if (xml.eventType != XmlPullParser.START_TAG) continue
                    val key = xml.getAttributeValue("http://schemas.android.com/apk/res/android", "key")
                    if (key != null && key.startsWith("now_bar")) keys.add(key)
                }
            }
        }
        // The first frame must be complete even before the fragment reaches onResume.
        keys.forEach(::read)
        configured = true
        invalidate()
        contentDescription = if (hotspot) hotspotLabel else context.getString(R.string.now_bar_demo_toggle)
        if (!hotspot) setOnClickListener {
            when {
                expanded != null || notifications -> collapse()
                mainPage && !enabledDemo() -> return@setOnClickListener
                mainPage && setting("coloros_swipe_up", 1) == 0 -> notifications = true
                mainPage -> expand()
                else -> playing = !playing
            }
            invalidate()
        }
    }

    private fun read(key: String) {
        val raw = Settings.System.getStringForUser(resolver, key, UserHandle.USER_CURRENT)
        val value = raw?.toIntOrNull()
        // Split the observer keys once, instead of constructing prefixed strings while drawing.
        val name = key.removePrefix("now_bar_")
        val prefix = "fx_" + profile + "_"
        val map: MutableMap<String, Int>
        val local: String
        when {
            name.startsWith(prefix) -> {
                map = contours
                local = name.removePrefix(prefix)
            }
            name.startsWith("fx_") -> {
                map = effects
                local = name.removePrefix("fx_")
            }
            else -> {
                map = values
                local = name
            }
        }
        if (value == null) map.remove(local) else map[local] = value
    }

    private fun setting(key: String, default: Int = 0) = values[key] ?: default
    private fun fx(key: String, default: Int = 0) = effects[key] ?: default
    private fun contour(key: String, default: Int = 0) = contours[key] ?: default
    private fun enabledDemo() = !mainPage || values["now_bar"] == 1

    fun startPreview() {
        if (active) return
        active = true
        shaders.clear()
        for (key in keys) {
            resolver.registerContentObserver(Settings.System.getUriFor(key), false, observer)
            read(key)
        }
        lastTick = SystemClock.uptimeMillis()
        refreshExpanded()
        expanded?.player?.resume(positionMs, playing)
        invalidate()
    }

    fun stopPreview() {
        if (!active) return
        active = false
        resolver.unregisterContentObserver(observer)
        removeCallbacks(update)
        removeCallbacks(frame)
        expanded?.player?.let {
            positionMs = it.position
            playing = it.playing
            it.suspendPlayback()
        }
    }

    override fun onDetachedFromWindow() {
        stopPreview()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        previewVisible = isVisible
        lastTick = SystemClock.uptimeMillis()
        if (previewVisible) invalidate() else removeCallbacks(frame)
    }

    private fun expand() {
        if (expanded != null || !enabledDemo()) return
        notifications = false
        val card = PlayerCard(context, PlayerSurface.DYNAMIC)
        expanded = card
        addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        refreshExpanded()
        card.player.resume(positionMs, playing)
    }

    private fun refreshExpanded() {
        val card = expanded ?: return
        card.render(1, if (setting("expanded_cos_tile_bg") == 1) 2 else 1,
            MediaSeekBarStyle.fromValue(setting("media_seekbar_style")))
        val dim = if (setting("expanded_wallpaper_dim") == 1)
            setting("expanded_wallpaper_dim_amount", 75).coerceIn(0, 100) else 0
        card.setPreviewDim(dim)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val card = expanded ?: return
        val margin = (resources.displayMetrics.density * 8).roundToInt()
        val w = (measuredWidth - 2 * margin).coerceAtLeast(1)
        card.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val fit = ((measuredHeight - 2 * margin).coerceAtLeast(1).toFloat() /
            card.measuredHeight.coerceAtLeast(1)).coerceAtMost(1f)
        card.scaleX = fit
        card.scaleY = fit
    }

    private fun collapse() {
        notifications = false
        expanded?.let {
            positionMs = it.player.position
            playing = it.player.playing
            it.player.suspendPlayback()
            removeView(it)
            expanded = null
        }
        lastTick = SystemClock.uptimeMillis()
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (hotspot || !enabledDemo() || scale <= 0f) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
            }
            MotionEvent.ACTION_UP -> {
                val dy = (event.y - downY) / scale
                val dx = (event.x - downX) / scale
                val x = (downX - width / 2f) / scale
                val y = (downY - height / 2f) / scale
                when {
                    expanded != null || notifications -> collapse()
                    mainPage && dy < -18 && setting("coloros_swipe_up", 1) == 1 -> notifications = true
                    abs(dx) > 18 || abs(dy) > 18 -> return true
                    pill.contains(x, y) && abs(x - controls[1]) < 11 -> playing = !playing
                    pill.contains(x, y) && abs(x - controls[0]) < 10 -> skip(-15000)
                    pill.contains(x, y) && abs(x - controls[2]) < 10 -> skip(15000)
                    else -> performClick()
                }
                lastTick = SystemClock.uptimeMillis()
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> return true
        }
        return true
    }

    private fun skip(delta: Int) {
        positionMs = (positionMs + delta + 216000) % 216000
        transitionStart = renderTimeMs
    }

    private fun ink(color: Int, stroke: Float = 0f, shader: Shader? = null): Paint {
        paint.shader = shader
        paint.color = color
        paint.style = if (stroke > 0) Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        return paint
    }

    private fun alpha(color: Int, amount: Float) =
        (color and 0xffffff) or ((255 * amount.coerceIn(0f, 1f)).roundToInt() shl 24)

    private fun label(c: Canvas, text: String, x: Float, y: Float, size: Float, color: Int) {
        ink(color)
        paint.textSize = size
        c.drawText(text, x, y - (paint.ascent() + paint.descent()) / 2, paint)
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        // Pausing stops live work, not drawing: the outgoing fragment may still
        // be visible during Settings' transition, including after onDestroyView.
        removeCallbacks(frame)
        if (!configured || expanded != null || width == 0 || height == 0) return
        val uptime = SystemClock.uptimeMillis()
        if (active && previewVisible) {
            val elapsed = (uptime - lastTick).coerceAtLeast(0L)
            renderTimeMs += elapsed
            if (playing) {
                positionMs = ((positionMs + elapsed) % 216000).toInt()
                if (ValueAnimator.areAnimatorsEnabled()) motionMs += elapsed
            }
        }
        lastTick = uptime
        val now = renderTimeMs
        phase = now % 60000 / 1000f
        animate = false
        val w = setting("width", 180).coerceIn(120, 420).toFloat()
        val h = setting("height", 58).coerceIn(48, 96).toFloat()
        val lift = if (mainPage) setting("raise").coerceIn(0, 40) else 0
        val center = if (mainPage) 17f - lift / 2f else 0f
        val extra = if (mainPage) 136f else 44f
        scale = minOf(resources.displayMetrics.density * if (mainPage) 1f else 1.12f,
            width / (w + extra), height / (h + if (mainPage) 74f + lift else 42f))
        c.save()
        c.translate(width / 2f, height / 2f)
        c.scale(scale, scale)
        pill.set(-w / 2, center - h / 2, w / 2, center + h / 2)
        if (mainPage) shortcuts(c, w / 2 + 36, center + lift, pill.top - 34)
        if (enabledDemo()) {
            val radius = h * setting("corners", 100).coerceIn(20, 100) / 200f
            surface(c, radius)
            c.save()
            path.rewind()
            path.addRoundRect(pill, radius, radius, Path.Direction.CW)
            c.clipPath(path)
            controls.fill(Float.NaN)
            when {
                notifications -> label(c, notificationLabel,
                    -39f, center, 12f, Color.WHITE)
                hotspot -> {
                    paint.textSize = 13f
                    val left = -(paint.measureText(hotspotLabel) + 22) / 2f
                    for (i in 1..3) {
                        val r = i * 3.4f
                        c.drawArc(left + 9 - r, center + 4 - r, left + 9 + r, center + 4 + r,
                            220f, 100f, false, ink(Color.WHITE, 1.6f))
                    }
                    c.drawCircle(left + 9, center + 4, 1.3f, ink(Color.WHITE))
                    label(c, hotspotLabel, left + 22, center, 13f, Color.WHITE)
                }
                else -> {
                    val reserve = if (fx("media_progress") in 1..5 && fx("progress_opacity", 100) > 0)
                        min(6f, 2f + fx("progress_offset") / 2f) else 0f
                    music(c, center - reserve, now)
                }
            }
            c.restore()
        }
        c.restore()
        if (animate && ValueAnimator.areAnimatorsEnabled()) scheduleFrame(33L)
    }

    private fun scheduleFrame(delay: Long) {
        if (!active || !previewVisible) return
        removeCallbacks(frame)
        postDelayed(frame, delay)
    }

    private val shaders = mutableMapOf<String, Shader>()
    private val waveBottom = FloatArray(421) // Maximum pill width plus the end point.
    private val waveEnvelope = FloatArray(421)
    private fun gradient(id: String, first: Int, end: Int, angle: Float,
        type: Int = 0, titanium: Boolean = false): Shader {
        val cy = pill.centerY()
        val cached = shaders[id]
        if (cached != null && id == "progress") return cached
        val shader = shaders.getOrPut(id) {
            when {
                titanium -> LinearGradient(pill.left, cy, pill.right, cy,
                    intArrayOf(first, 0xffb5b5bc.toInt(), Color.WHITE, 0xffb5b5bc.toInt(), end),
                    null, Shader.TileMode.CLAMP)
                type == 1 -> RadialGradient(0f, cy, pill.width() * .65f,
                    first, end, Shader.TileMode.CLAMP)
                type == 2 -> SweepGradient(0f, cy, intArrayOf(first, end, first), null)
                else -> LinearGradient(pill.left, cy, pill.right, cy, first, end, Shader.TileMode.CLAMP)
            }
        }
        // Project onto the chosen axis so a vertical gradient spans the pill height.
        val radians = Math.toRadians(angle.toDouble())
        val dx = cos(radians).toFloat()
        val dy = sin(radians).toFloat()
        when {
            !titanium && type == 1 ->
                matrix.setTranslate(dx * pill.width() * .2f, dy * pill.height() * .2f)
            !titanium && type == 2 -> matrix.setRotate(angle, 0f, cy)
            else -> {
                matrix.setScale(abs(dx) + abs(dy) * pill.height() / pill.width(), 1f, 0f, cy)
                matrix.postRotate(angle, 0f, cy)
            }
        }
        shader.setLocalMatrix(matrix)
        return shader
    }

    private fun surface(c: Canvas, r: Float) {
        val tint = if (hotspot) 0xff77dcff.toInt() else accent
        val base = when (setting("color", 1)) {
            0 -> if (hotspot) 0xff104353.toInt() else 0xff293758.toInt()
            1 -> com.android.internal.graphics.ColorUtils.blendARGB(Color.BLACK, tint, .14f)
            else -> 0xff090a0f.toInt()
        }
        val opacity = setting("opacity", 100) / 100f
        val style = contour("outline_style")
        val auto = contour("outline_auto", 1) == 1
        val start = if (auto) tint else contour("outline_start").takeUnless { it == 0 } ?: tint
        val end = if (auto) {
            if (style == 4) tint else Color.WHITE
        } else contour("outline_end").takeUnless { it == 0 } ?: Color.WHITE
        var angle = contour("outline_angle", 135).toFloat()
        val rotating = style in 3..4 && contour("outline_animated") == 1 &&
            contour("outline_speed", 5) != 0 && (style == 4 || start != end)
        if (rotating) {
            angle += phase * contour("outline_speed", 5) * 12
        }
        val outline = if (style in 3..4) gradient("rim", start, end, angle,
            contour("outline_gradient_type"), style == 4) else null
        fun glow(inner: Boolean, size: Float, strength: Float, color: Int, shader: Shader?) {
            if (size <= 0 || strength <= 0) return
            if (rotating && shader != null && shader === outline) animate = true
            for (i in 1..10) {
                val d = (if (inner) 1 else -1) * i * size / 20
                val p = ink(color, size / 10 + .5f, shader)
                p.alpha = (strength * 140 * (1 - i / 11f)).toInt().coerceIn(0, 255)
                c.drawRoundRect(pill.left + d, pill.top + d, pill.right - d, pill.bottom - d,
                    max(0f, r - d), max(0f, r - d), p)
            }
        }
        fun layer(name: String, inner: Boolean) {
            if (contour(name) == 0) return
            val follow = style >= 2 && contour(name + "_follows_outline") != 0
            val color = when {
                follow -> start
                contour(name + "_auto", 1) != 0 -> tint
                else -> contour(name + "_color").takeUnless { it == 0 } ?: tint
            }
            glow(inner, contour(name + "_radius", 8).toFloat(),
                contour(name + "_strength", 45) / 100f, color, if (follow) outline else null)
        }
        when (setting("more")) {
            1 -> for (i in -1..1) c.drawCircle(i * 6f, pill.bottom + 6, 1.5f,
                ink(if (i == 0) tint else Color.GRAY))
            2 -> c.drawRoundRect(pill.left + 9, pill.top - 5, pill.right - 9, pill.top + 13,
                10f, 10f, ink(alpha(tint, .32f)))
            3 -> {
                val diameter = pill.height() + 12f
                val arc = ink(0x6bffffff, 2f)
                c.drawArc(pill.left - 6f, pill.top - 6f, pill.left - 6f + diameter,
                    pill.bottom + 6f, 162f, 36f, false, arc)
                c.drawArc(pill.right + 6f - diameter, pill.top - 6f, pill.right + 6f,
                    pill.bottom + 6f, -18f, 36f, false, arc)
            }
        }
        when (setting("shadow")) {
            1 -> glow(false, 12f, .65f, Color.BLACK, null)
            2 -> glow(false, 18f, .9f, tint, null)
        }
        layer("outer_glow", false)
        val glass = if (setting("material", 1) == 1) shaders.getOrPut("glass") {
            LinearGradient(0f, pill.top, 0f, pill.bottom, intArrayOf(
                com.android.internal.graphics.ColorUtils.blendARGB(base, tint, .24f),
                base, 0xff060b14.toInt()), null, Shader.TileMode.CLAMP)
        } else null
        c.drawRoundRect(pill, r, r, ink(alpha(base, opacity), shader = glass))
        layer("inner_glow", true)
        val inherited = setting("outline", 1)
        val stroke = when (style) {
            0 -> if (inherited == 0) 0f else .8f
            1 -> 0f
            else -> contour("outline_width", 10) / 10f
        }
        if (stroke > 0) {
            val color = if (style != 0) alpha(start, contour("outline_opacity", 100) / 100f)
                else if (inherited == 1) 0x66ffffff else tint
            if (Color.alpha(color) != 0) {
                if (rotating) animate = true
                c.drawRoundRect(pill, r, r, ink(color, stroke, outline))
            }
        }
        if (hotspot || notifications) return
        if (fx("edge_gradient") != 0) {
            val custom = fx("edge_custom") == 1
            val a = if (custom) fx("edge_start", tint) else 0xffffae89.toInt()
            val b = if (custom) fx("edge_end", accent) else 0xff7db5ff.toInt()
            val elapsed = renderTimeMs - transitionStart
            val transition = if (!custom && fx("edge_transition", 1) != 0 && elapsed < 600) {
                animate = true
                180f * (1 - elapsed / 600f)
            } else 0f
            val edge = gradient("edge", a, b, fx("edge_angle", 135) + transition)
            val intensity = fx("edge_intensity", 80) / 100f
            if (fx("edge_blur") == 1) {
                val radius = fx("edge_blur_radius", 5).toFloat()
                glow(false, radius, intensity, a, edge)
                glow(true, radius, intensity, a, edge)
            }
            c.drawRoundRect(pill, r, r, ink(alpha(a, intensity), fx("edge_width", 10) / 10f, edge))
        }
        val mode = fx("media_progress")
        if (mode in 1..5) {
            val edgeWidth = if (fx("edge_gradient") != 0) fx("edge_width", 10) / 10f else 0f
            progress(c, mode, r, max(stroke, edgeWidth))
        }
    }

    private fun progress(c: Canvas, mode: Int, r: Float, rim: Float) {
        val thickness = fx("progress_width", 15).coerceIn(5, 35) / 10f
        val opacity = fx("progress_opacity", 100) / 100f
        if (opacity <= 0f) return
        val custom = fx("progress_custom") == 1
        val color = if (custom) fx("progress_color", accent) else 0xffffad91.toInt()
        val end = if (custom) com.android.internal.graphics.ColorUtils.blendARGB(
            color, Color.WHITE, .35f) else accent
        val glow = fx("progress_glow") == 1
        val moving = playing && fx("progress_animate", 1) != 0 && mode in 2..5 && mode != 3 &&
            ValueAnimator.areAnimatorsEnabled()
        animate = animate || moving
        if (playing && (!animate || !ValueAnimator.areAnimatorsEnabled())) {
            scheduleFrame(250L)
        }
        val tau = (2 * PI).toFloat()
        val t = if (moving) (motionMs % 2200L) * tau / 1100f else 0f
        val fraction = (positionMs / 216000f).coerceIn(0f, 1f)
        val inset = (thickness + rim) / 2 + 1f + (if (glow) 1.5f else 0f)
        // Reserve space for rounded caps even when the pill corners are almost square.
        val half = pill.width() / 2 - max(r * .30f + thickness, inset + 1f)
        val length = half * 2
        val radius = max(0f, r - inset)
        val offset = fx("progress_offset").coerceIn(0, 12).toFloat()
        fun bottom(x: Float): Float {
            val dx = max(0f, abs(x) - pill.right + r)
            return pill.bottom - inset - offset - radius + sqrt(max(0f, radius * radius - dx * dx))
        }
        val brush = if (mode >= 4) gradient("progress", color, end, 0f) else null
        fun draw(active: Boolean, width: Float = thickness) {
            if (active && glow) c.drawPath(path, ink(alpha(color, .2f * opacity), width + 3, brush))
            val paint = if (active) ink(alpha(color, opacity), width, brush)
                else ink(alpha(Color.WHITE, .25f * opacity), width)
            c.drawPath(path, paint)
        }
        fun line(from: Float, to: Float, active: Boolean) {
            if (to <= from) return
            path.rewind()
            val samples = ceil((to - from) * 80).toInt().coerceAtLeast(1)
            for (i in 0..samples) {
                val f = from + (to - from) * i / samples
                val x = length * f - half
                val lift = if (active && mode == 2) (1 + sin(f * 4 * tau - t)) * 1.15f else 0f
                val y = bottom(x) - lift
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            draw(active)
        }
        when (mode) {
            3 -> {
                val count = (length / 10).toInt().coerceIn(6, 30)
                for (i in 0 until count) {
                    val from = (i + .16f) / count
                    val to = (i + .84f) / count
                    line(from, to, false)
                    line(from, min(to, fraction), true)
                }
            }
            5 -> {
                val count = (length / 4).toInt().coerceIn(12, 64)
                for (i in 0 until count) {
                    val f = (i + .5f) / count
                    val x = length * f - half
                    val y = bottom(x)
                    val level = abs(sin(i * 1.37f + t) * cos(i * .29f - t * .5f))
                    path.rewind()
                    path.moveTo(x, y)
                    path.lineTo(x, y - 1.5f - 3 * level)
                    draw(f <= fraction, min(thickness, length / count * .55f))
                }
            }
            else -> {
                line(0f, 1f, false)
                if (mode == 4 && playing && fraction > 0f) {
                    // Match the three tapered layers of SystemUI's compact gradient wave.
                    val played = length * fraction
                    val steps = ceil(played).toInt().coerceAtLeast(1)
                    val height = min(5.5f, pill.height() * .1f)
                    val phase = if (moving) (motionMs % 46542L) * 10 * tau / 46542f else 0f
                    val taper = min(19.2f, played / 2)
                    // The three layers share the same rounded baseline and taper.
                    for (i in 0..steps) {
                        val d = played * i / steps
                        val edge = (min(d, played - d) / taper).coerceIn(0f, 1f)
                        waveEnvelope[i] = edge * edge * (3 - 2 * edge)
                        waveBottom[i] = bottom(d - half) - thickness / 2
                    }
                    for (layer in 0..2) {
                        path.rewind()
                        for (i in 0..steps) {
                            val d = played * i / steps
                            val x = d - half
                            val envelope = waveEnvelope[i]
                            val pos = d * tau / ((128 + layer * 26) * .48f)
                            val crest = (cos(pos - phase + layer * 1.9f) + 1) / 2
                            val variation = .88f + .12f * sin(pos * .47f + layer + phase * .3f)
                            val lift = (.55f + .45f * crest) * variation * envelope *
                                height * (1 - layer * .22f)
                            val y = waveBottom[i] - lift
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        for (i in steps downTo 0) {
                            val x = played * i / steps - half
                            path.lineTo(x, waveBottom[i])
                        }
                        path.close()
                        c.drawPath(path, ink(alpha(color, opacity * (.80f + layer * .08f)), shader = brush))
                    }
                }
                line(0f, fraction, true)
            }
        }
    }

    private fun shortcuts(c: Canvas, x: Float, y: Float, top: Float) {
        val white = Color.WHITE
        c.save()
        c.scale(1.32f, 1.32f, 0f, top)
        c.drawRoundRect(-6f, top + 6, 6f, top + 15, 2f, 2f, ink(white))
        c.drawArc(-4f, top, 4f, top + 12, 180f, 180f, false, ink(white, 2f))
        c.restore()
        c.save()
        c.scale(1.28f, 1.28f, -x, y)
        c.drawRoundRect(-x - 10, y - 7, -x + 10, y + 7, 2f, 2f, ink(white))
        c.drawRect(-x - 5, y - 9, -x + 5, y - 6, paint)
        c.drawCircle(-x, y, 5f, ink(Color.BLACK))
        c.drawCircle(-x, y, 3f, ink(white))
        c.restore()
        c.save()
        c.scale(1.24f, 1.24f, x, y)
        c.drawRoundRect(x - 4, y - 4, x + 4, y + 10, 2f, 2f, paint)
        c.drawRect(x - 6, y - 10, x + 6, y - 7, paint)
        c.drawRect(x - 6, y - 6, x + 6, y - 3, paint)
        c.drawCircle(x, y + 5, 1.4f, ink(Color.BLACK))
        c.restore()
    }

    private fun music(c: Canvas, y: Float, now: Long) {
        val art = setting("art")
        val buttons = setting("buttons", 1)
        val wave = setting("wave") != 0
        var right = pill.right - 9
        if (wave && playing) {
            animate = true
            val beat = 1f - abs((motionMs % 840L) / 420f - 1f)
            val amp = .4f + .6f * waveEase.getInterpolation(beat)
            for (i in 3 downTo 1) {
                val half = (8f + i * 5f * amp) / 2f
                c.drawRoundRect(right - 1, y - half, right + 1, y + half, 1f, 1f, ink(Color.WHITE))
                right -= 3
            }
            right -= 4
        }
        if (buttons != 2) {
            val mid = right - if (buttons == 0) 31 else 12
            controls[1] = mid
            c.drawCircle(mid, y, 11f, ink(0x26ffffff))
            if (playing) {
                for (i in intArrayOf(-1, 1)) c.drawRect(mid + 2.6f * i - 1.3f, y - 4.5f,
                    mid + 2.6f * i + 1.3f, y + 4.5f, ink(Color.WHITE))
            } else triangle(c, mid, y, 1)
            if (buttons == 0) {
                for (i in intArrayOf(-1, 1)) {
                    val x = mid + 20 * i
                    controls[i + 1] = x
                    triangle(c, x, y, i)
                    c.drawLine(x + 5 * i, y - 4, x + 5 * i, y + 4, ink(Color.WHITE, 1.7f))
                }
            }
            right = mid - if (buttons == 0) 30 else 15
        }
        var left = pill.left + 7
        if (art != 3) {
            val size = min(pill.height() - 14 - (pill.centerY() - y), min(48f, (right - left) * .48f))
            val radius = when (art) { 0 -> size / 2; 1 -> size / 5; else -> 0f }
            val top = y - size / 2
            c.save()
            path.rewind()
            path.addRoundRect(left, top, left + size, top + size, radius, radius, Path.Direction.CW)
            c.clipPath(path)
            c.translate(left, top)
            c.scale(size, size)
            val sky = shaders.getOrPut("sky") {
                LinearGradient(0f, 0f, 0f, 1f, 0xffffc8ad.toInt(), 0xffe66e63.toInt(), Shader.TileMode.CLAMP)
            }
            c.drawRect(0f, 0f, 1f, 1f, ink(Color.WHITE, shader = sky))
            c.drawCircle(.51f, .48f, .19f, ink(0xffffdc9c.toInt()))
            for (i in 0..2) {
                val h = .53f + .11f * i
                path.rewind()
                path.moveTo(0f, h)
                path.lineTo(.2f, h - .04f)
                path.lineTo(.49f, h + .1f)
                path.lineTo(.85f, h - .06f)
                path.lineTo(1f, h)
                path.lineTo(1f, 1f)
                path.lineTo(0f, 1f)
                path.close()
                c.drawPath(path, ink(when (i) {
                    0 -> 0xff46567c.toInt()
                    1 -> 0xff204a70.toInt()
                    else -> 0xff0d2a4b.toInt()
                }))
            }
            c.restore()
            left += size + 5
        }
        if (left >= right) return
        val size = setting("text_size", 13).coerceIn(11, 17).toFloat()
        val lines = setting("text", 1)
        c.save()
        c.clipRect(left, pill.top, right, pill.bottom)
        fun line(text: String, baseline: Float, font: Float, color: Int) {
            paint.textSize = font
            val overflow = paint.measureText(text) - (right - left)
            val scroll = overflow > 0 && setting("scroll_text", 1) == 1
            val offset = if (scroll && ValueAnimator.areAnimatorsEnabled()) {
                animate = true
                overflow * ((now % 6000L) / 3000f - 1f).let { 1 - abs(it) }
            } else 0f
            label(c, text, left - offset, baseline, font, color)
        }
        if (lines == 1) {
            line(title, y - size * .52f, size, Color.WHITE)
            line(artist, y + size * .55f, size * .88f, 0xffc1c7d4.toInt())
        } else line(if (lines == 0) artistLine else title, y, size, Color.WHITE)
        c.restore()
    }

    private fun triangle(c: Canvas, x: Float, y: Float, direction: Int) {
        path.rewind()
        path.moveTo(x - 3 * direction, y - 5)
        path.lineTo(x + 4 * direction, y)
        path.lineTo(x - 3 * direction, y + 5)
        path.close()
        c.drawPath(path, ink(Color.WHITE))
    }
}
