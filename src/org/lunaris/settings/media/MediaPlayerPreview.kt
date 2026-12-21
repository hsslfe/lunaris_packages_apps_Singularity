// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.media

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.format.DateUtils
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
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
internal class MediaPlayerPreview(context: Context) : LinearLayout(context),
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
    private var showingPause = true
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
        toggle = control(R.drawable.seek_preview_pause, R.string.seek_preview_pause)
        toggle.setOnClickListener {
            playing = !playing
            sync()
        }
        seek(position)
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
        if (showingPause != playing) {
            showingPause = playing
            toggle.setImageResource(if (playing) R.drawable.seek_preview_pause else R.drawable.seek_preview_play)
            toggle.contentDescription = context.getString(
                if (playing) R.string.seek_preview_pause else R.string.seek_preview_play)
        }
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
