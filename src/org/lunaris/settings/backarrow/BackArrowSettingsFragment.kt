// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.backarrow

import android.app.AlertDialog
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import androidx.core.graphics.ColorUtils
import com.android.internal.logging.nano.MetricsProto
import com.android.settings.R
import com.android.settings.core.InstrumentedFragment
import com.android.settingslib.backarrow.*
import org.lunaris.settings.preferences.colorpicker.ColorPickerDialog
import org.lunaris.settings.utils.PreviewBackdrop
import org.lunaris.settings.utils.PreviewPage
import kotlin.math.roundToInt

class BackArrowSettingsFragment : InstrumentedFragment() {
    private var picker: ArrowPicker? = null

    override fun getMetricsCategory() = MetricsProto.MetricsEvent.LUNARIS

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?) =
        inflater.inflate(R.layout.lunaris_back_arrow, container, false)

    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        requireActivity().setTitle(R.string.lba_title)
        PreviewPage.attach(requireActivity(), view)
        picker = ArrowPicker(view, state)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        picker?.save(outState)
    }

    override fun onPause() {
        picker?.preview?.stop()
        super.onPause()
    }

    override fun onDestroyView() {
        picker?.dispose()
        picker = null
        super.onDestroyView()
    }
}

// Keep references to controls and dialogs scoped to this instance of the fragment view.
private class ArrowPicker(root: View, state: Bundle?) {
    private val ctx = root.context
    private val res = ctx.resources
    private val resolver = ctx.contentResolver
    private val night = res.configuration.isNightModeActive
    private val accent = ctx.getColor(if (night) android.R.color.system_accent1_200
        else android.R.color.system_accent1_600)
    private val ink = if (night) Color.WHITE else Color.BLACK
    private val onAccent = if (night) ctx.getColor(android.R.color.system_accent1_900) else Color.WHITE
    private val surface = if (night) ColorUtils.blendARGB(
        ctx.getColor(android.R.color.system_surface_bright_dark), Color.BLACK, .20f)
        else ctx.getColor(android.R.color.system_surface_bright_light)
    private val tileColor = ColorUtils.blendARGB(surface, Color.BLACK, if (night) .32f else .06f)
    private val styles = BackArrowStyle.entries.filterNot { it == BackArrowStyle.NONE }
    private val names = res.getStringArray(R.array.lba_names)
    private val details = res.getStringArray(R.array.lba_details)
    private val colors = res.getStringArray(R.array.lba_colors)
    private val rims = res.getStringArray(R.array.lba_rims)
    private val enabled = Settings.Secure.getInt(resolver, Settings.Secure.BACK_GESTURE_ARROW, 1) != 0
    private val backgrounds = Settings.Secure.getInt(resolver,
        Settings.Secure.SHOW_BACK_GESTURE_BACKGROUND, 1) != 0
    private val list = root.requireViewById<LinearLayout>(R.id.lba_list)
    private val applyButton = root.requireViewById<Button>(R.id.lba_apply)
    private val title = label(21, Color.WHITE)
    private val summary = label(14, 0xffd8deeb.toInt())
    private val slowButton = button(R.string.lba_slow)
    private val leftButton = button(R.string.lba_left)
    private val rightButton = button(R.string.lba_right)
    private val tiles = mutableListOf<Triple<LinearLayout, ArrowPreview, TextView>>()
    private val speeds = res.getStringArray(R.array.lba_speeds)
    private val speedLabel = label(14, accent)
    private val tint = label(14, accent)
    private val indicator = label(14, accent)
    private val rim = label(14, accent)
    private val color = label(14, accent)
    private val hint = label(14)
    private val outline = column()
    private val stroke = column()
    private val more = column()
    private val waveControls = column()
    private lateinit var waveTile: ArrowPreview
    private var dialog: Dialog? = null
    private var savedStyle = Settings.Secure.getString(resolver, BackArrowSettings.KEY)
    private var saved = ArrowOptions.parse(savedStyle)
    private var savedOpacity = Settings.Secure.getString(resolver, BackArrowSettings.BACKGROUND_OPACITY)
        ?.toIntOrNull()?.coerceIn(0, 100)
    private var opacity = state?.getInt("opacity", -1)?.takeIf { it in 0..100 } ?: savedOpacity
    private val opacityBar: SeekBar
    private var draft = ArrowOptions.parse(state?.getString("draft") ?: savedStyle)
    private var tileDirection: Boolean? = null
    private var fromLeft = state?.getBoolean("left") ?: false
    private var slow = state?.getBoolean("slow") ?: false
    val preview = ArrowPreview(ctx)

    init {
        val header = root.requireViewById<LinearLayout>(R.id.lba_header)
        val viewport = root.requireViewById<FrameLayout>(R.id.lba_viewport)
        PreviewPage.clip(viewport, 0, 28)
        val config = res.configuration
        val wide = config.screenWidthDp >= 560 && config.screenHeightDp < 520
        if (wide) {
            (root as LinearLayout).orientation = LinearLayout.HORIZONTAL
            header.layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            viewport.layoutParams = LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply {
                marginStart = dp(12)
            }
        }
        val compact = config.screenHeightDp < 570 || config.fontScale > 1.25f ||
            config.screenWidthDp < 330
        val stage = LinearLayout(ctx).apply {
            background = PreviewBackdrop.forAnimation(ctx)
            gravity = Gravity.CENTER_VERTICAL
            pad(12)
        }
        val description = column()
        title.setAutoSizeTextTypeUniformWithConfiguration(12, 21, 1, TypedValue.COMPLEX_UNIT_SP)
        title.maxLines = 1
        description.addView(title, params().apply { height = dp(32) })
        description.addView(summary, params(6))
        summary.setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, TypedValue.COMPLEX_UNIT_SP)
        summary.layoutParams.height = dp(72)
        if (compact) summary.visibility = View.GONE
        description.addView(slowButton, params(10))
        stage.addView(description, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        preview.background = shape(0xff0a0e15.toInt(), 18, 0x55ffffff)
        preview.clipToOutline = true
        preview.contentDescription = ctx.getString(R.string.lba_preview)
        preview.setOnClickListener { preview.play(slow) }
        stage.addView(preview, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply {
            marginStart = dp(12)
        })
        header.addView(stage, params().apply { height = dp(if (compact) 128 else 208) })
        val edges = LinearLayout(ctx).apply {
            pad(4)
            background = shape(surface, 28)
        }
        for (tab in listOf(leftButton, rightButton)) {
            edges.addView(tab, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            tab.setOnClickListener {
                fromLeft = tab == leftButton
                render()
            }
        }
        header.addView(edges, params(12))
        // Leave at least one full row reachable in short split-screen windows.
        if (!wide && config.screenHeightDp < 400) {
            (root as LinearLayout).removeView(header)
            list.addView(header, 0)
        }
        slowButton.setOnClickListener {
            slow = !slow
            render()
        }
        list.removeView(applyButton)
        if (!enabled) list.addView(label(14, accent).apply { setText(R.string.lba_disabled) })
        group(0, column().apply {
            for (rowStyles in styles.chunked(3)) {
                val row = LinearLayout(ctx)
                rowStyles.forEach { style ->
                    val icon = ArrowPreview(ctx, true)
                    if (style == BackArrowStyle.WAVE) waveTile = icon
                    val caption = label(14).apply {
                        text = names[style.ordinal]
                        gravity = Gravity.CENTER
                    }
                    val tile = column().apply {
                        gravity = Gravity.CENTER
                        setPadding(dp(2), dp(8), dp(2), dp(12))
                        addView(icon, LinearLayout.LayoutParams(MATCH_PARENT, dp(48)))
                        addView(caption)
                        isFocusable = true
                        setOnClickListener {
                            draft = draft.copy(style = style)
                            render()
                        }
                    }
                    tiles.add(Triple(tile, icon, caption))
                    row.addView(tile, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply {
                        setMargins(dp(4), dp(4), dp(4), dp(4))
                    })
                }
                repeat(3 - rowStyles.size) {
                    row.addView(Space(ctx), LinearLayout.LayoutParams(0, 0, 1f))
                }
                addView(row)
            }
        })
        group(R.string.lba_more, more)
        more.choice(R.string.lba_scheme, tint) {
            select(R.string.lba_scheme, colors, draft.tint.ordinal) {
                draft = draft.copy(tint = BackArrowTint.entries[it])
                render()
            }
        }
        more.choice(R.string.lba_color, indicator) {
            chooseColor(R.string.lba_color, colors.first(), draft.indicatorColor,
                monet = draft.monetIndicator) { color, monet ->
                draft = draft.copy(indicatorColor = color, monetIndicator = monet)
            }
        }
        more.slider(R.string.lba_size, 80, 130, draft.size, { "$it%" }) {
            draft = draft.copy(size = it)
        }
        more.addView(waveControls)
        waveControls.slider(R.string.lba_wave_height, BackArrowSettings.MIN_WAVE,
                BackArrowSettings.MAX_WAVE, draft.waveHeight, { "$it%" }) {
            draft = draft.copy(waveHeight = it)
        }
        waveControls.slider(R.string.lba_wave_width, BackArrowSettings.MIN_WAVE,
                BackArrowSettings.MAX_WAVE, draft.waveWidth, { "$it%" }) {
            draft = draft.copy(waveWidth = it)
        }
        more.choice(R.string.lba_speed, speedLabel) {
            select(R.string.lba_speed, speeds, (draft.speed - 80) / 20) {
                draft = draft.copy(speed = 80 + 20 * it)
                render()
            }
        }
        val section = column()
        group(R.string.lba_outline, section)
        hint.pad(10)
        section.addView(hint)
        section.addView(outline)
        opacityBar = outline.slider(R.string.lba_opacity, 0, 100, displayedOpacity(), { "$it%" }) {
            opacity = it
            preview.setBackgroundOpacity(it)
        }
        outline.choice(R.string.lba_rim, rim) {
            select(R.string.lba_rim, rims, draft.rim.ordinal) {
                draft = draft.copy(rim = Rim.entries[it])
                render()
            }
        }
        outline.addView(stroke)
        stroke.choice(R.string.lba_paint, color) {
            chooseColor(R.string.lba_paint, ctx.getString(R.string.lba_accent), draft.color) { selected, _ ->
                draft = draft.copy(color = selected)
            }
        }
        stroke.slider(R.string.lba_width, 1, 8, draft.width, { "${it * .5f} dp" }) {
            draft = draft.copy(width = it)
        }
        list.addView(applyButton, params(16))
        applyButton.setOnClickListener {
            // An opacity-only edit must leave the original, unconfigured gesture intact.
            val percent = opacity
            if (percent != null && percent != savedOpacity) {
                if (!Settings.Secure.putInt(resolver, BackArrowSettings.BACKGROUND_OPACITY, percent)) {
                    Toast.makeText(ctx, R.string.lba_error, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                savedOpacity = percent
            }
            if (draft != saved) {
                val value = draft.encode()
                if (!Settings.Secure.putString(resolver, BackArrowSettings.KEY, value)) {
                    Toast.makeText(ctx, R.string.lba_error, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                savedStyle = value
                saved = draft
            }
            updateAction()
        }
        render(state == null)
    }

    private fun displayedOpacity(): Int =
        opacity ?: if (savedStyle.isNullOrBlank() && draft == saved) {
            BackArrowSettings.ORIGINAL_OPACITY
        } else {
            BackArrowSettings.defaultOpacity(draft)
        }

    private fun render(play: Boolean = true) {
        title.text = names[draft.style.ordinal]
        summary.text = details[draft.style.ordinal]
        for (tab in listOf(leftButton, rightButton)) {
            val active = (tab == leftButton) == fromLeft
            tab.isSelected = active
            tab.background = shape(if (active) accent else Color.TRANSPARENT, 24)
            tab.setTextColor(if (active) onAccent else ink)
        }
        slowButton.isSelected = slow
        slowButton.background = shape(if (slow) accent else 0x44000000, 24, 0x55ffffff)
        slowButton.setTextColor(if (slow) onAccent else Color.WHITE)
        tiles.forEachIndexed { index, (tile, icon, caption) ->
            val style = styles[index]
            val selected = draft.style == style
            if (tileDirection == fromLeft && tile.isSelected == selected) return@forEachIndexed
            tile.isSelected = selected
            tile.background = shape(if (selected) accent else tileColor, 18)
            caption.setTextColor(if (selected) onAccent else ink)
            icon.show(ArrowOptions(style, if (selected) BackArrowTint.MONO else BackArrowTint.AUTO),
                fromLeft, backgrounds, if (selected) !night else night)
        }
        waveControls.visibility = if (draft.style == BackArrowStyle.WAVE) View.VISIBLE else View.GONE
        waveTile.updateGeometry(draft)
        tileDirection = fromLeft
        speedLabel.text = speeds[(draft.speed - 80) / 20]
        tint.text = colors[draft.tint.ordinal]
        indicator.text = if (draft.monetIndicator) colors[BackArrowTint.THEME.ordinal]
            else draft.indicatorColor?.let { "#%06X".format(it and 0xffffff) } ?: colors.first()
        rim.text = rims[draft.rim.ordinal]
        color.text = draft.color?.let { "#%06X".format(it and 0xffffff) }
            ?: ctx.getString(R.string.lba_accent)
        val canOutline = backgrounds && draft.style.hasBackground
        hint.setText(if (backgrounds) R.string.lba_bare else R.string.lba_hidden)
        hint.visibility = if (canOutline) View.GONE else View.VISIBLE
        outline.visibility = if (canOutline) View.VISIBLE else View.GONE
        stroke.visibility = if (draft.rim == Rim.OFF) View.GONE else View.VISIBLE
        updatePreview()
        if (play) preview.play(slow)
        updateAction()
    }

    private fun updatePreview() {
        opacityBar.progress = displayedOpacity()
        val original = savedStyle.isNullOrBlank() && draft == saved
        preview.setBackgroundOpacity(if (original) opacityBar.progress else opacity)
        preview.show(draft, fromLeft, backgrounds)
    }

    private fun updateAction() {
        val changed = saved != draft || opacity != savedOpacity
        applyButton.isEnabled = changed
        applyButton.setText(if (changed) R.string.charging_apply else R.string.charging_applied)
    }

    private fun group(name: Int, body: LinearLayout) {
        if (name != 0) list.addView(label(15, accent).apply {
            setText(name)
            setPaddingRelative(dp(8), dp(12), dp(8), dp(10))
        })
        body.background = shape(surface, 28)
        val vertical = dp(if (name == 0) 10 else 4)
        body.setPadding(dp(10), vertical, dp(10), vertical)
        list.addView(body, params())
    }

    private fun LinearLayout.choice(name: Int, value: TextView, clicked: () -> Unit) {
        val row = column().apply {
            minimumHeight = dp(62)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(6))
            addView(label(16).apply { setText(name) })
            addView(value, params(3))
            isFocusable = true
            setOnClickListener { clicked() }
        }
        addView(row, params())
    }

    private fun chooseColor(
        name: Int,
        defaultLabel: String,
        current: Int?,
        monet: Boolean? = null,
        update: (Int?, Boolean) -> Unit,
    ) {
        val custom = ctx.getString(R.string.lba_custom)
        val choices = if (monet == null) arrayOf(defaultLabel, custom)
            else arrayOf(defaultLabel, colors[BackArrowTint.THEME.ordinal], custom)
        val selected = when {
            monet == true -> 1
            current != null -> choices.lastIndex
            else -> 0
        }
        select(name, choices, selected) { index ->
            if (index != choices.lastIndex) {
                update(null, index == 1)
                render()
            } else {
                dialog = ColorPickerDialog(ctx, current ?: accent).apply {
                    setAlphaSliderVisible(false)
                    setOnColorChangedListener { chosen ->
                        update(chosen or Color.BLACK, false)
                        render()
                    }
                    showWithTheme()
                }
            }
        }
    }

    private fun Dialog.showWithTheme() {
        show()
        if (night) {
            window?.setBackgroundDrawable(android.graphics.drawable.InsetDrawable(
                shape(Color.BLACK, 28), dp(16)))
        }
    }

    private fun select(name: Int, values: Array<String>, index: Int, change: (Int) -> Unit) {
        dialog = AlertDialog.Builder(ctx).setTitle(name)
            .setSingleChoiceItems(values, index) { d, which ->
                d.dismiss()
                change(which)
            }.setNegativeButton(android.R.string.cancel, null).create().also { it.showWithTheme() }
    }

    private fun LinearLayout.slider(name: Int, low: Int, high: Int, initial: Int,
            format: (Int) -> String, change: (Int) -> Unit): SeekBar {
        val row = column()
        row.setPadding(dp(10), dp(6), dp(10), dp(6))
        row.addView(label(16).apply { setText(name) })
        val value = label(14, accent).apply { text = format(initial) }
        row.addView(value, params(3))
        val slider = SeekBar(ctx).apply {
            min = low
            max = high
            progress = initial
            minimumHeight = dp(48)
            contentDescription = ctx.getString(name)
            stateDescription = value.text
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(bar: SeekBar) = preview.stop()
                override fun onStopTrackingTouch(bar: SeekBar) = preview.play(slow)
                override fun onProgressChanged(bar: SeekBar, pos: Int, fromUser: Boolean) {
                    value.text = format(pos)
                    bar.stateDescription = value.text
                    if (!fromUser) return
                    change(pos)
                    // Geometry changes reuse the current pose, palette and rim effect.
                    when (name) {
                        R.string.lba_size, R.string.lba_wave_height, R.string.lba_wave_width -> {
                            preview.updateGeometry(draft)
                            waveTile.updateGeometry(draft)
                        }
                        R.string.lba_opacity -> Unit
                        else -> updatePreview()
                    }
                    updateAction()
                }
            })
        }
        row.addView(slider, params())
        addView(row, params())
        return slider
    }

    private fun dp(n: Int) = (n * res.displayMetrics.density).roundToInt()
    private fun View.pad(n: Int) = setPadding(dp(n), dp(n), dp(n), dp(n))
    private fun column() = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private fun params(top: Int = 0) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        .apply { topMargin = dp(top) }
    private fun shape(fill: Int, radius: Int, border: Int = 0) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (border != 0) setStroke(dp(1), border)
    }
    private fun label(size: Int, color: Int = ink) = TextView(ctx).apply {
        textSize = size.toFloat()
        setTextColor(color)
    }
    private fun button(name: Int) = label(14).apply {
        setText(name)
        maxLines = 1
        setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, TypedValue.COMPLEX_UNIT_SP)
        gravity = Gravity.CENTER
        isFocusable = true
        minimumHeight = dp(48)
        setPadding(dp(4), 0, dp(4), 0)
    }

    fun save(state: Bundle) {
        state.putString("draft", draft.encode())
        state.putInt("opacity", opacity ?: -1)
        state.putBoolean("left", fromLeft)
        state.putBoolean("slow", slow)
    }

    fun dispose() {
        dialog?.dismiss()
        preview.stop()
    }
}
