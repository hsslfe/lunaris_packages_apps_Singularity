// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.media

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.android.internal.graphics.ColorUtils
import com.android.settings.R
import com.android.systemui.media.controls.shared.MediaSeekBarStyle
import com.android.systemui.media.controls.ui.drawable.SquigglyProgress
import com.android.systemui.media.controls.ui.view.ArtworkStyleSeekBar
import com.android.systemui.media.controls.ui.view.CometTrailSeekBar
import com.android.systemui.media.controls.ui.view.CosSeekBar
import com.android.systemui.media.controls.ui.view.GlowingSeekBar
import com.android.systemui.media.controls.ui.view.GradientWaveSeekBar
import com.android.systemui.media.controls.ui.view.WaveformTrack
import kotlin.math.roundToInt

/** A local timeline. No session, audio focus, artwork lookup or media transport commands. */
internal class MediaPlayerPreview(context: Context, customLayout: Boolean = false) : LinearLayout(context),
    SeekBar.OnSeekBarChangeListener {
    private val density = resources.displayMetrics.density
    private fun dp(n: Int) = (n * density).roundToInt()
    private val accent = context.getColor(android.R.color.system_accent1_100)
    val track = FrameLayout(context)
    val elapsed = timeLabel()
    val toggle: ImageButton
    private var bar: SeekBar? = null
    private var selected: MediaSeekBarStyle? = null
    private var active = false
    private var visible = false
    private var dragging = false
    private var lastTick = 0L
    private var lastSecond = -1
    var position = 84_000
        private set
    var playing = true
        private set

    fun timeLabel() = TextView(context).apply {
        textSize = 12f
        setTextColor(0xffededed.toInt())
        fontFeatureSettings = "tnum"
        setSingleLine()
    }

    private fun placeholder() = View(context).apply {
        background = GradientDrawable().apply {
            cornerRadius = dp(9).toFloat()
            setColor(0x42ffffff)
        }
    }

    fun control(icon: Int, label: Int, circle: Boolean = true) =
        ImageButton(context).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            contentDescription = context.getString(label)
            background = if (circle) GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x21ffffff)
            } else null
            setPadding(dp(11), dp(11), dp(11), dp(11))
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        }

    init {
        orientation = VERTICAL
        setPadding(dp(14), dp(14), dp(14), dp(10))
        toggle = control(android.R.drawable.ic_media_pause, R.string.seek_preview_pause)
        toggle.setOnClickListener {
            playing = !playing
            sync()
        }
        if (!customLayout) buildSeekbarCard()
        seek(position)
    }

    private fun buildSeekbarCard() {
        val tint = context.getColor(android.R.color.system_accent1_300)
        val dark = 0xff101115.toInt()
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
            ColorUtils.blendARGB(dark, tint, .26f),
            ColorUtils.blendARGB(dark, tint, .08f),
            dark,
        )).apply {
            cornerRadius = dp(26).toFloat()
            setStroke(dp(1), ColorUtils.setAlphaComponent(accent, 66))
        }
        val info = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setRenderEffect(RenderEffect.createBlurEffect(2f * density, 2f * density, Shader.TileMode.DECAL))
            addView(placeholder(), dp(44), dp(44))
            val lines = LinearLayout(context).apply {
                orientation = VERTICAL
                addView(placeholder(), LayoutParams(MATCH_PARENT, dp(10)))
                val second = LinearLayout(context).apply {
                    addView(placeholder(), LayoutParams(0, dp(8), .55f))
                    weightSum = 1f
                }
                addView(second, LayoutParams(MATCH_PARENT, dp(8)).apply { topMargin = dp(7) })
            }
            addView(lines, LayoutParams(0, WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
                marginEnd = dp(28)
            })
        }
        addView(info, MATCH_PARENT, WRAP_CONTENT)
        addView(LinearLayout(context).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
            addView(elapsed)
            addView(track, LayoutParams(0, dp(48), 1f).apply {
                setMargins(dp(8), 0, dp(8), 0)
            })
            addView(timeLabel().apply { text = DateUtils.formatElapsedTime(DURATION / 1000L) })
        }, MATCH_PARENT, WRAP_CONTENT)
        val buttons = LinearLayout(context).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
        }
        fun button(view: ImageButton) {
            buttons.addView(FrameLayout(context).apply {
                addView(view, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER))
            }, LayoutParams(0, dp(48), 1f))
        }
        fun option(icon: Int, label: Int) = control(icon, label, false).apply {
            setOnClickListener {
                isSelected = !isSelected
                imageTintList = ColorStateList.valueOf(if (isSelected) accent else Color.WHITE)
            }
        }
        button(option(R.drawable.seek_preview_like, R.string.seek_preview_like))
        button(control(android.R.drawable.ic_media_previous, R.string.seek_preview_back).apply {
            setOnClickListener { skip(false) }
        })
        button(toggle)
        button(control(android.R.drawable.ic_media_next, R.string.seek_preview_forward).apply {
            setOnClickListener { skip(true) }
        })
        button(option(R.drawable.seek_preview_shuffle, R.string.seek_preview_shuffle))
        addView(buttons, MATCH_PARENT, WRAP_CONTENT)
    }

    fun skip(forward: Boolean) {
        seek(if (forward) (position + 15000) % DURATION else (position - 15000).coerceAtLeast(0))
    }

    fun select(style: MediaSeekBarStyle, rebind: Boolean = false) {
        if (!rebind && selected == style) return
        selected = style
        dragging = false
        bar?.setOnSeekBarChangeListener(null)
        animateTrack(false)
        track.removeAllViews()
        val next = when (style) {
            MediaSeekBarStyle.PLAIN -> SeekBar(context)
            MediaSeekBarStyle.WAVEFORM -> WaveformTrack(context).apply {
                setWaveformColor(accent)
                setThumbColor(accent)
            }
            MediaSeekBarStyle.GRADIENT_WAVE -> GradientWaveSeekBar(context)
            MediaSeekBarStyle.GLOWING -> GlowingSeekBar(context).apply { setBarColor(accent) }
            MediaSeekBarStyle.COS -> CosSeekBar(context).apply { setBarColor(accent) }
            MediaSeekBarStyle.COMET_TRAIL -> CometTrailSeekBar(context).apply { setBarColor(accent) }
            MediaSeekBarStyle.DUAL_TONE_GLASS, MediaSeekBarStyle.SOFT_GRADIENT,
            MediaSeekBarStyle.SEGMENTED_BARS -> ArtworkStyleSeekBar(context, style).apply {
                setBarColor(accent)
            }
            else -> SeekBar(context).apply {
                progressDrawable = SquigglyProgress().apply {
                    waveLength = 20f * density
                    lineAmplitude = 1.5f * density
                    phaseSpeed = 8f * density
                    strokeWidth = 2f * density
                }
            }
        }
        next.apply {
            max = DURATION
            progress = position
            splitTrack = false
            setPadding(dp(6), 0, dp(6), 0)
            progressTintList = ColorStateList.valueOf(accent)
            thumbTintList = ColorStateList.valueOf(accent)
            contentDescription = context.getString(R.string.media_seekbar_style_title)
            setOnSeekBarChangeListener(this@MediaPlayerPreview)
        }
        bar = next
        track.addView(next, MATCH_PARENT, MATCH_PARENT)
        sync()
    }

    private fun animateTrack(run: Boolean) {
        when (val view = bar) {
            is WaveformTrack -> if (run) view.startWaveAnimation() else view.stopWaveAnimation()
            is ArtworkStyleSeekBar -> { view.isScrubbing = dragging; view.setPlaybackState(run, run) }
            is GlowingSeekBar -> { view.isScrubbing = dragging; view.setPlaybackState(run, run) }
            is CosSeekBar -> { view.isScrubbing = dragging; view.setPlaybackState(run, run) }
            is CometTrailSeekBar -> { view.isScrubbing = dragging; view.setPlaybackState(run, run) }
            is GradientWaveSeekBar -> { view.isScrubbing = dragging; view.setPlaybackState(run, run) }
            else -> (view?.progressDrawable as? SquigglyProgress)?.animate = run
        }
    }

    private fun seek(value: Int) {
        position = value
        if (!dragging) bar?.progress = value
        if (lastSecond != value / 1000) {
            lastSecond = value / 1000
            elapsed.text = DateUtils.formatElapsedTime(lastSecond.toLong())
        }
    }

    private val running get() = active && visible && playing && !dragging
    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val now = SystemClock.uptimeMillis()
            seek(((position + now - lastTick) % DURATION).toInt())
            lastTick = now
            postDelayed(this, 100L)
        }
    }

    private fun sync() {
        removeCallbacks(tick)
        toggle.setImageResource(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
        toggle.contentDescription = context.getString(
            if (playing) R.string.seek_preview_pause else R.string.seek_preview_play)
        animateTrack(running && android.animation.ValueAnimator.areAnimatorsEnabled())
        if (running) {
            lastTick = SystemClock.uptimeMillis()
            postDelayed(tick, 100L)
        }
    }

    fun resume(value: Int, play: Boolean) {
        seek(value)
        playing = play
        active = true
        sync()
    }

    fun suspendPlayback() {
        active = false
        dragging = false
        sync()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visible = isVisible
        sync()
    }

    override fun onDetachedFromWindow() {
        visible = false
        sync()
        super.onDetachedFromWindow()
    }

    override fun onStartTrackingTouch(seekBar: SeekBar) {
        dragging = true
        sync()
    }

    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
        if (fromUser) seek(progress)
    }

    override fun onStopTrackingTouch(seekBar: SeekBar) {
        dragging = false
        sync()
    }

    companion object {
        const val DURATION = 216_000
    }
}
