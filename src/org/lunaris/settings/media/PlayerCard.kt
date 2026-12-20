// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.media

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.android.settings.R
import com.android.systemui.media.controls.shared.MediaSeekBarStyle
import kotlin.math.roundToInt

/** Changing a layout moves the same timeline and transport controls without restarting playback. */
internal class PlayerCard(context: Context, private val surface: PlayerSurface) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(n: Int) = (density * n).roundToInt()
    private val accent = context.getColor(android.R.color.system_accent1_200)
    private val ink = context.getColor(android.R.color.system_accent1_900)
    private val art = PlayerArtwork(context)
    private val scrim = View(context).apply { setBackgroundColor(0x78000000) }
    val player = MediaPlayerPreview(context)
    private var layoutStyle = -1

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    init {
        background = rounded(Color.BLACK, 26)
        clipToOutline = true
        addView(art, MATCH_PARENT, MATCH_PARENT)
        addView(scrim, MATCH_PARENT, MATCH_PARENT)
        addView(player, MATCH_PARENT, WRAP_CONTENT)
        foreground = rounded(Color.TRANSPARENT, 26).apply { setStroke(dp(1), 0x32ffffff) }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // A plain MATCH_PARENT view consumes the entire AT_MOST height in FrameLayout.
        // Only the controls determine the card size. Both decorative layers follow it.
        measureChildWithMargins(player, widthMeasureSpec, 0, heightMeasureSpec, 0)
        setMeasuredDimension(player.measuredWidthAndState, player.measuredHeightAndState)
        val width = MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY)
        val height = MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY)
        art.measure(width, height)
        scrim.measure(width, height)
    }

    fun setPreviewDim(percent: Int) {
        scrim.setBackgroundColor(Color.argb(66 + percent.coerceIn(0, 100) * 17 / 10, 0, 0, 0))
    }

    fun render(style: Int, appearance: Int, seekbar: MediaSeekBarStyle) {
        art.show(appearance)
        if (layoutStyle == style) {
            player.select(seekbar)
            return
        }
        layoutStyle = style
        for (child in listOf(player.elapsed, player.track, player.toggle)) {
            (child.parent as? ViewGroup)?.removeView(child)
        }
        player.removeAllViews()
        player.toggle.background = rounded(accent, 24)
        player.toggle.imageTintList = ColorStateList.valueOf(ink)
        if (surface == PlayerSurface.LOCKSCREEN) lockLayout(style) else dynamicLayout(style)
        // Some tracks stop their animators when detached. Bind after the new row is attached.
        player.select(seekbar, rebind = true)
    }

    private fun row() = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
    }

    private fun flexible(height: Int = WRAP_CONTENT, margin: Int = 0) =
        LinearLayout.LayoutParams(0, height, 1f).apply { setMargins(dp(margin), 0, dp(margin), 0) }

    private fun artwork(radius: Int) = PlayerArtwork(context).apply {
        background = rounded(Color.BLACK, radius)
        clipToOutline = true
    }

    private fun metadata(single: Boolean = false) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setRenderEffect(RenderEffect.createBlurEffect(2f * density, 2f * density, Shader.TileMode.DECAL))
        fun line(width: Float, height: Int) {
            val holder = row().apply {
                weightSum = 1f
                addView(View(context).apply { background = rounded(0x87ffffff.toInt(), 6) },
                    LinearLayout.LayoutParams(0, dp(height), width))
            }
            addView(holder, LinearLayout.LayoutParams(MATCH_PARENT, dp(height)).apply {
                if (childCount > 0) topMargin = dp(7)
            })
        }
        line(if (single) .94f else .86f, 10)
        if (!single) line(.56f, 8)
    }

    private fun output() = player.control(R.drawable.ic_cast, R.string.lunaris_player_output, false).apply {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
    }

    private fun caption(label: Int) = TextView(context).apply {
        setText(label)
        textSize = 12f
        setTextColor(Color.WHITE)
        setSingleLine()
    }

    private fun timeline() = row().apply {
        addView(player.elapsed)
        addView(player.track, flexible(dp(48), 6))
        addView(player.timeLabel().apply {
            text = DateUtils.formatElapsedTime(MediaPlayerPreview.DURATION / 1000L)
        })
    }

    private fun skip(forward: Boolean, circle: Boolean) = player.control(
        if (forward) android.R.drawable.ic_media_next else android.R.drawable.ic_media_previous,
        if (forward) R.string.seek_preview_forward else R.string.seek_preview_back, circle
    ).apply { setOnClickListener { player.skip(forward) } }

    private fun option(like: Boolean, circle: Boolean) = player.control(
        if (like) R.drawable.seek_preview_like else R.drawable.seek_preview_shuffle,
        if (like) R.string.seek_preview_like else R.string.seek_preview_shuffle, circle
    ).apply {
        setOnClickListener {
            isSelected = !isSelected
            imageTintList = ColorStateList.valueOf(if (isSelected) accent else Color.WHITE)
        }
    }

    private fun controls(vararg buttons: View) = row().apply {
        for (button in buttons) {
            val size = dp(if (button === player.toggle) 46 else 40)
            addView(FrameLayout(context).apply {
                addView(button, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
            }, flexible(dp(48)))
        }
    }

    private fun dynamicLayout(style: Int) {
        val circles = style != 3
        if (style == 2) {
            player.addView(row().apply {
                addView(caption(R.string.dynamic_bar_event_now_playing), flexible())
                addView(output(), dp(38), dp(38))
            })
            player.addView(metadata(single = true))
        } else {
            player.addView(row().apply {
                addView(artwork(12), dp(54), dp(54))
                addView(metadata(), flexible(margin = 12))
            })
        }
        player.addView(timeline())
        player.addView(controls(option(true, circles), skip(false, circles), player.toggle,
            skip(true, circles), option(false, circles)))
    }

    private fun sourceIcon() = android.widget.ImageView(context).apply {
        setImageResource(R.drawable.seek_preview_play)
        imageTintList = ColorStateList.valueOf(ink)
        background = rounded(accent, 14)
        setPadding(dp(4), dp(4), dp(4), dp(4))
    }

    private fun lockLayout(style: Int) {
        if (style != 0) {
            player.toggle.background = rounded(0x35ffffff, 24)
            player.toggle.imageTintList = ColorStateList.valueOf(Color.WHITE)
        }
        when (style) {
            0 -> {
                player.addView(row().apply {
                    addView(sourceIcon(), dp(24), dp(24))
                    addView(android.widget.Space(context), flexible(height = 0))
                    addView(row().apply {
                        background = rounded(0x30ffffff, 18)
                        setPadding(dp(10), 0, dp(4), 0)
                        addView(caption(R.string.lunaris_player_device))
                        addView(output(), dp(36), dp(36))
                    })
                })
                player.addView(row().apply {
                    setPadding(0, dp(10), 0, dp(6))
                    addView(metadata(), flexible())
                    player.toggle.background = rounded(accent, 16)
                    addView(player.toggle, dp(64), dp(48))
                })
                player.addView(row().apply {
                    addView(skip(false, false), dp(38), dp(38))
                    addView(player.track, flexible(dp(48)))
                    addView(skip(true, false), dp(38), dp(38))
                    addView(option(true, false), dp(38), dp(38))
                    addView(option(false, false), dp(38), dp(38))
                })
            }
            1 -> player.addView(row().apply {
                val cover = dp(if (resources.configuration.screenWidthDp < 360) 86 else 112)
                addView(artwork(16), cover, cover)
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), 0, 0, 0)
                    addView(row().apply {
                        addView(metadata(), flexible())
                        addView(output(), dp(38), dp(38))
                    })
                    addView(controls(skip(false, false), player.toggle, skip(true, false)))
                    addView(timeline())
                }, flexible())
            })
            2 -> {
                player.addView(row().apply {
                    addView(caption(R.string.lunaris_player_device), flexible())
                    addView(output(), dp(38), dp(38))
                })
                player.addView(metadata(single = true))
                player.addView(timeline())
                player.addView(controls(option(true, false), skip(false, false),
                    player.toggle, skip(true, false), option(false, false)))
            }
            3 -> {
                player.addView(row().apply {
                    addView(artwork(10), dp(44), dp(44))
                    addView(metadata(), flexible(margin = 12))
                    addView(sourceIcon(), dp(22), dp(22))
                })
                player.addView(timeline())
                player.addView(controls(View(context), skip(false, false), player.toggle,
                    skip(true, false), output()))
            }
        }
    }
}
