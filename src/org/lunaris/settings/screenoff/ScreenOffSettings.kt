/*
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.screenoff
import org.lunaris.settings.utils.PreviewBackdrop

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.android.internal.logging.nano.MetricsProto
import com.android.internal.lunaris.ScreenOffShaders
import com.android.settings.R
import com.android.settings.core.InstrumentedFragment
import org.lunaris.settings.charging.ChargingUi
import org.lunaris.settings.utils.PreviewPage
import kotlin.math.roundToInt

class ScreenOffSettings : InstrumentedFragment() {
    private data class Selection(val style: Int, val speed: Int, val shuffle: Boolean)

    private var preview: ScreenOffPreview? = null
    private var fullScreen: FullScreenPreview? = null
    private var selection: Selection? = null

    override fun getMetricsCategory() = MetricsProto.MetricsEvent.LUNARIS

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        inflater.inflate(R.layout.lunaris_screen_off, container, false)

    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        requireActivity().setTitle(R.string.screen_off_animation_title)
        PreviewPage.attach(requireActivity(), view)
        val context = view.context
        val ui = ChargingUi(context)
        fun dp(n: Int) = (n * ui.density).roundToInt()
        fun <T : View> child(id: Int): T = view.requireViewById(id)
        val names = context.resources.getStringArray(R.array.screen_off_animation_entries)
        val ids = values(context)
        val descriptions = context.resources.getStringArray(R.array.lunaris_off_descriptions)
        val title = child<TextView>(R.id.off_title)
        val description = child<TextView>(R.id.off_description)
        val shuffle = child<TextView>(R.id.off_shuffle)
        val tryFull = child<TextView>(R.id.off_try)
        val trial = FullScreenPreview(requireActivity(), viewLifecycleOwner) {
            if (isResumed) preview?.resume()
        }
        fullScreen = trial
        val speeds = child<LinearLayout>(R.id.off_speeds)
        val tabs = child<LinearLayout>(R.id.off_tabs)
        val rows = child<GridLayout>(R.id.off_list)
        val scroll = child<ScrollView>(R.id.off_scroll)
        scroll.isSaveEnabled = false
        val options = child<LinearLayout>(R.id.off_options)
        val viewport = child<ViewGroup>(R.id.off_viewport)
        val applyButton = child<Button>(R.id.off_apply)
        val content = child<LinearLayout>(R.id.off_content)
        val stage = child<LinearLayout>(R.id.off_stage)
        val display = child<View>(R.id.off_display)
        val error = child<View>(R.id.off_error)
        val night = context.resources.configuration.isNightModeActive
        val accent = context.getColor(if (night) android.R.color.system_accent1_200
            else android.R.color.system_accent1_600)
        val outline = if (night) 0x45ffffff else 0x33000000
        val onAccent = if (night) context.getColor(android.R.color.system_accent1_900) else Color.WHITE
        val cornerDp = 28
        val gridColor = context.getColor(if (night) android.R.color.system_surface_bright_dark else android.R.color.system_surface_bright_light)
        val surface = if (night) {
            androidx.core.graphics.ColorUtils.blendARGB(gridColor, Color.BLACK, 0.20f)
        } else gridColor
        rows.background = ui.shape(surface, 0, cornerDp.toFloat(), 0f)
        tabs.background = ui.shape(surface, 0, 28f, 0f)
        tabs.setPadding(dp(4), dp(4), dp(4), dp(4))
        val tileColor = androidx.core.graphics.ColorUtils.blendARGB(
            surface, Color.BLACK, if (night) .32f else .06f)
        val halfGap = dp(4)
        rows.setPadding(dp(8), dp(8), dp(8), dp(8))
        stage.background = PreviewBackdrop.forAnimation(stage.context)
        PreviewPage.clip(viewport, 0, cornerDp)
        child<View>(R.id.off_frame).background = ui.shape(0xff100e10.toInt(), 0x55ffffff, 18f, 1f)
        display.background = ui.shape(Color.BLACK, 0, 15f, 0f)
        for (action in listOf(shuffle, tryFull)) {
            action.isFocusable = true
            action.isSingleLine = true
            action.setPaddingRelative(dp(3), 0, dp(3), 0)
            action.setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        fun styleButton(button: TextView, selected: Boolean) {
            button.isSelected = selected
            button.setTextColor(if (selected) Color.BLACK else Color.WHITE)
            button.background = if (selected) ui.shape(ui.accent, 0, 18f, 0f)
                else ui.shape(0x44000000, 0x66ffffff, 18f, 1f)
        }
        styleButton(tryFull, false)
        rows.isSaveEnabled = false

        // In a short landscape window place the list alongside the fixed preview.
        content.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val w = r - l
            val h = b - t
            if (w <= 0 || h <= 0) return@addOnLayoutChangeListener
            val wide = w >= dp(540) && h < dp(440)
            val target = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            if (content.orientation != target) {
                content.orientation = target
                stage.layoutParams = LinearLayout.LayoutParams(
                    if (wide) (w * 0.58f).roundToInt() else -1, if (wide) -1 else -2)
                options.layoutParams = LinearLayout.LayoutParams(
                    if (wide) 0 else -1, if (wide) -1 else 0, 1f).apply {
                    if (wide) marginStart = dp(12) else topMargin = dp(12)
                }
            }
            val available = if (wide) h - dp(30) else h - dp(190)
            val ph = available.coerceIn(dp(96), dp(255))
            val pw = (ph * 115f / 255f).roundToInt()
            if (display.layoutParams.height != ph || display.layoutParams.width != pw) {
                display.layoutParams = display.layoutParams.apply { width = pw; height = ph }
            }
            child<View>(R.id.off_speed_label).visibility = if (ph < dp(185)) View.GONE else View.VISIBLE
        }

        var showing = 0
        fun describe(id: Int) {
            showing = id
            val index = ids.indexOf(id).coerceAtLeast(0)
            title.text = names[index]
            description.text = descriptions[index]
        }
        val images = mutableMapOf<Int, ImageView>()
        preview = ScreenOffPreview(child(R.id.off_preview), ::describe, ids, { id, bitmap ->
            images[id]?.setImageBitmap(bitmap)
        }) {
            error.visibility = if (it) View.VISIBLE else View.GONE
        }

        var saved = read(context)
        var current = selection ?: if (state?.containsKey(KEY_STYLE) == true &&
            state.getInt(KEY_STYLE) in ids) {
            Selection(state.getInt(KEY_STYLE), state.getInt(ScreenOffShaders.SPEED),
                state.getBoolean(ScreenOffShaders.SHUFFLE))
        } else saved
        val rates = intArrayOf(ScreenOffShaders.QUICK, ScreenOffShaders.NORMAL, ScreenOffShaders.SLOW)
        val labels = intArrayOf(R.string.lunaris_off_quick, R.string.lunaris_off_normal,
            R.string.lunaris_off_slow)
        val buttons = labels.mapIndexed { i, label ->
            TextView(context).apply {
                setText(label)
                gravity = Gravity.CENTER
                isFocusable = true
                isSingleLine = true
                setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, TypedValue.COMPLEX_UNIT_SP)
                speeds.addView(this, LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                    if (i != 0) marginStart = dp(4)
                })
            }
        }
        val selectors = listOf(R.string.off_tab_lunaris, R.string.off_tab_rr).map { label ->
            TextView(context).apply {
                setText(label)
                gravity = Gravity.CENTER
                isFocusable = true
                textSize = 14f
                minimumHeight = dp(48)
                tabs.addView(this, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
        val cards = ids.mapIndexed { index, style ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isFocusable = true
                contentDescription = names[index]
                background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_selected),
                        ui.shape(tileColor, accent, 18f, 2f))
                    addState(intArrayOf(), ui.shape(tileColor, 0, 18f, 0f))
                }
                setPadding(0, dp(6), 0, dp(6))
            }
            val image = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                background = ui.shape(Color.BLACK, 0, 9f, 0f)
                foreground = ui.shape(Color.TRANSPARENT, outline, 9f, 1f)
                clipToOutline = true
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            images[style] = image
            card.addView(image, LinearLayout.LayoutParams(dp(46), dp(82)))
            card.addView(TextView(context).apply {
                text = names[index]
                setPadding(dp(4), dp(6), dp(4), 0)
                textSize = 11f
                gravity = Gravity.CENTER
                includeFontPadding = false
            }, LinearLayout.LayoutParams(-1, -2))
            card
        }
        fun showTab(rr: Boolean) {
            selectors.forEachIndexed { index, tab ->
                tab.isSelected = (index == 1) == rr
                tab.setTextColor(if (tab.isSelected) onAccent else ui.foreground)
                tab.background = if (tab.isSelected) ui.shape(accent, 0, 24f, 0f) else null
            }
            rows.removeAllViews()
            cards.forEachIndexed { index, card ->
                if (ScreenOffShaders.isStyle(ids[index]) == rr) {
                    rows.addView(card, GridLayout.LayoutParams().apply {
                        width = 0
                        setMargins(halfGap, halfGap, halfGap, halfGap)
                        rowSpec = GridLayout.spec(GridLayout.UNDEFINED, GridLayout.FILL)
                        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    })
                }
            }
            scroll.scrollTo(0, 0)
        }
        selectors.forEachIndexed { i, tab -> tab.setOnClickListener { showTab(i == 1) } }
        // Restore the selected family and preview, but always start at the tabs.
        showTab(ScreenOffShaders.isStyle(current.style))
        fun render() {
            selection = current
            describe(current.style)
            styleButton(shuffle, current.shuffle)
            shuffle.stateDescription = getString(if (current.shuffle)
                R.string.off_shuffle_on else R.string.off_shuffle_off)
            buttons.forEachIndexed { i, button -> styleButton(button, current.speed == rates[i]) }
            cards.forEachIndexed { index, card ->
                card.isSelected = !current.shuffle && ids[index] == current.style
            }
            applyButton.isEnabled = current != saved
            applyButton.setText(if (current == saved) R.string.charging_applied else R.string.charging_apply)
            preview?.update(current.style, current.speed, current.shuffle)
        }
        cards.forEachIndexed { i, row ->
            row.setOnClickListener {
                current = current.copy(style = ids[i], shuffle = false)
                render()
            }
        }
        buttons.forEachIndexed { i, button ->
            button.setOnClickListener {
                current = current.copy(speed = rates[i])
                render()
            }
        }
        shuffle.setOnClickListener {
            current = current.copy(shuffle = !current.shuffle)
            render()
        }
        tryFull.setOnClickListener {
            preview?.pause()
            trial.play(showing, current.speed)
        }
        applyButton.setOnClickListener {
            fun put(key: String, value: Int) = Settings.System.putIntForUser(
                context.contentResolver, key, value, UserHandle.USER_CURRENT)
            val success = try {
                put(ScreenOffShaders.SPEED, current.speed) &&
                    put(KEY_STYLE, current.style) &&
                    put(ScreenOffShaders.SHUFFLE, if (current.shuffle) 1 else 0)
            } catch (_: SecurityException) {
                false
            }
            saved = read(context)
            if (!success || saved != current) {
                Toast.makeText(context, R.string.lunaris_off_failure, Toast.LENGTH_SHORT).show()
            }
            render()
        }
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        selection?.let {
            outState.putInt(KEY_STYLE, it.style)
            outState.putInt(ScreenOffShaders.SPEED, it.speed)
            outState.putBoolean(ScreenOffShaders.SHUFFLE, it.shuffle)
        }
    }

    override fun onResume() {
        super.onResume()
        preview?.resume()
    }

    override fun onPause() {
        preview?.pause()
        fullScreen?.dismiss(resume = false)
        super.onPause()
    }

    override fun onDestroyView() {
        fullScreen = null
        preview = null
        super.onDestroyView()
    }

    companion object {
        private const val KEY_STYLE = "screen_off_animation"

        private fun values(context: Context) =
            context.resources.getStringArray(R.array.screen_off_animation_values).map { it.toInt() }

        private fun read(context: Context) = with(context.contentResolver) {
            Selection(ScreenOffShaders.readStyle(this), ScreenOffShaders.speed(this),
                ScreenOffShaders.shuffles(this))
        }

        @JvmStatic fun summary(context: Context): String {
            val saved = read(context)
            if (saved.shuffle) return context.getString(R.string.lunaris_off_shuffle)
            val index = values(context).indexOf(saved.style).coerceAtLeast(0)
            return context.resources.getStringArray(R.array.screen_off_animation_entries)[index]
        }
    }
}
