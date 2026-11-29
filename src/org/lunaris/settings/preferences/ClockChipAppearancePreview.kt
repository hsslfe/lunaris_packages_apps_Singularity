/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.preferences

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.UserHandle
import android.provider.Settings
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.android.settings.R
import kotlin.math.roundToInt

class ClockChipAppearancePreview @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : Preference(context, attrs) {
    init { layoutResource = R.layout.clock_chip_appearance_preview }

    fun refreshPreview() { notifyChanged() }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val clock = holder.findViewById(R.id.clock_chip_preview_sample) as ClockChipPreviewText
        fun read(key: String, default: Int) = Settings.System.getIntForUser(
            context.contentResolver, key, default, UserHandle.USER_CURRENT)
        val style = read("statusbar_clock_chip", 0)
        val config = ClockChipAppearance.read(context, style)
        val density = context.resources.displayMetrics.density
        val resources = try { context.packageManager.getResourcesForApplication("com.android.systemui") }
            catch (_: android.content.pm.PackageManager.NameNotFoundException) { null }
        fun dimension(name: String, fallback: Int): Int {
            val id = resources?.getIdentifier(name, "dimen", "com.android.systemui") ?: 0
            return if (id != 0) resources?.getDimensionPixelSize(id) ?: fallback else fallback
        }
        val original = if (style in 1..12 && resources != null) {
            val id = resources.getIdentifier("sb_date_bg" + style, "drawable", "com.android.systemui")
            try { if (id != 0) resources.getDrawable(id, null).mutate() else null }
            catch (_: android.content.res.Resources.NotFoundException) { null }
        } else null
        clock.background = config.wrap(context, original, style,
            dimension("chip_corner_radius", (12 * density).roundToInt()).toFloat(),
            read("statusbar_clock_chip_gradient_start_color", 0xffff6b6b.toInt()),
            read("statusbar_clock_chip_gradient_end_color", 0xff4ecdc4.toInt()),
            read("statusbar_clock_chip_gradient_angle", 0).toFloat())
        val horizontal = if (style == 0) 0 else if (config.paddingX < 0)
            dimension("status_bar_clock_chip_lr_padding", (6 * density).roundToInt())
            else (config.paddingX * density).roundToInt()
        val vertical = if (style == 0) 0 else if (config.paddingY < 0)
            dimension("status_bar_clock_chip_tb_padding", (2 * density).roundToInt())
            else (config.paddingY * density).roundToInt()
        clock.setPadding(horizontal, vertical, horizontal, vertical)
        clock.translationX = if (style == 0) 0f else config.offsetX * density
        clock.translationY = if (style == 0) 0f else config.offsetY * density
        val color = TypedValue()
        context.theme.resolveAttribute(android.R.attr.textColorPrimary, color, true)
        val normal = if (color.resourceId != 0)
            context.getColorStateList(color.resourceId)?.defaultColor ?: color.data else color.data
        clock.setTextColor(if (style in 1..12 && style != 2 && style != 8) Color.WHITE else normal)
        clock.setMaskMode(style == 13 && read("statusbar_clock_chip_gradient_mask_text", 0) == 1)
    }
}

class ClockChipPreviewText @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : TextView(context, attrs) {
    private val mask = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    private var maskMode = false
    fun setMaskMode(enabled: Boolean) {
        maskMode = enabled
        setLayerType(if (enabled) View.LAYER_TYPE_SOFTWARE else View.LAYER_TYPE_NONE, null)
        invalidate()
    }
    override fun onDraw(canvas: Canvas) {
        if (!maskMode) { super.onDraw(canvas); return }
        val previous = paint.xfermode
        val color = paint.color
        paint.color = Color.WHITE
        paint.xfermode = mask
        super.onDraw(canvas)
        paint.xfermode = previous
        paint.color = color
    }
}
