/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.settings.fragments.statusbar

import android.app.AlertDialog
import android.content.ComponentName
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.SweepGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.widget.ImageView
import org.json.JSONObject
import android.os.Bundle
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.SwitchPreferenceCompat
import com.android.internal.util.lunaris.LunarisBarSettings
import com.android.settings.R
import org.lunaris.settings.preferences.colorpicker.ColorPickerPreference
import org.lunaris.settings.preferences.colorpicker.LunarisBarColorPickerPreference

class DynamicIslandSettings : LunarisBarPreferenceFragment() {
    private val fixedPreview = org.lunaris.settings.utils.FixedAppearancePreview()
    private var page = "main"
    private var selectedFeature = "notification"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = arguments?.getString("page") ?: "main"
        selectedFeature = savedInstanceState?.getString("selected_feature") ?: "notification"
        addPreferencesFromResource(when (page) {
            "appearance" -> R.xml.lunaris_bar_appearance
            "colors" -> R.xml.lunaris_bar_colors
            "color_profile" -> R.xml.lunaris_bar_color_profile
            "motion" -> R.xml.lunaris_bar_motion
            "media" -> R.xml.lunaris_bar_media
            "gestures" -> R.xml.lunaris_bar_gestures
            "features" -> R.xml.lunaris_bar_features
            "feature_style" -> R.xml.lunaris_bar_feature_style
            else -> R.xml.dynamic_island_settings
        })
        if (page == "color_profile") preferenceScreen.title = profileTitle(profilePart(), profileSuffix())
        requireActivity().title = preferenceScreen.title
        refreshPreferences()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("selected_feature", selectedFeature)
        super.onSaveInstanceState(outState)
    }

    override fun refreshPreferences() {
        val options = when (page) {
            "appearance" -> lunarisBarAppearanceOptions
            "motion" -> lunarisBarMotionOptions + listOf(
                LunarisBarOption(LunarisBarSettings.ALTERNATIVE_ANIMATION, default = 1, system = true),
                LunarisBarOption(LunarisBarSettings.ALTERNATIVE_MEDIA, default = 1, system = true),
                LunarisBarOption(LunarisBarSettings.ALTERNATIVE_FLASHLIGHT, default = 1, system = true),
            )
            "media" -> lunarisBarMediaOptions
            "features" -> lunarisBarFeatureOptions
            "main" -> listOf(LunarisBarOption("status_bar_show_dynamic_island", system = true))
            else -> emptyList()
        }
        for (option in options) {
            val preference = findPreference<Preference>(option.key) ?: continue
            preference.isVisible = editor.available(option)
            bindOption(preference, option.copy(default = editor.defaultValue(option)), editor.read(option)) {
                changed(editor.set(option, it))
            }
        }
        when (page) {
            "main" -> findPreference<Preference>("reset_all")?.setOnPreferenceClickListener {
                showDialog(AlertDialog.Builder(requireContext())
                    .setTitle(R.string.lunaris_bar_reset_all)
                    .setMessage(R.string.lunaris_bar_reset_all_message)
                    .setPositiveButton(R.string.lunaris_bar_reset) { _, _ -> changed(editor.resetAll()) }
                    .setNegativeButton(R.string.lunaris_bar_cancel, null))
                true
            }
            "appearance" -> {
                bindOutlineColor()
                val preference = requireNotNull(findPreference<SwitchPreferenceCompat>("screen_profile"))
                val width = LunarisBarSettings.screenWidth(requireContext())
                val height = LunarisBarSettings.screenHeight(requireContext())
                preference.isChecked = editor.config.hasScreenProfile(width, height)
                preference.summary = getString(R.string.lunaris_bar_screen_profile_description) + "\n$width × $height dp"
                preference.setOnPreferenceChangeListener { _, next -> changed(editor.screenProfile(next as Boolean)) }
            }
            "colors" -> buildColors()
            "color_profile" -> buildColorProfile()
            "media" -> buildMediaColors()
            "gestures" -> bindGestures()
            "feature_style" -> buildFeatureStyle()
        }
    }

    private fun bindOutlineColor() {
        val preference = requireNotNull(
            findPreference<LunarisBarColorPickerPreference>("outline_color"),
        )
        val value = editor.config.integer("outline_color", 0, Int.MIN_VALUE, Int.MAX_VALUE)
        preference.onPreferenceChangeListener = null
        preference.setAutoSummaryEnabled(false)
        preference.setDefaultValue(0)
        preference.setNewPreviewColor(value)
        preference.summary = if (value == 0) getString(R.string.lunaris_bar_outline_color_default)
            else ColorPickerPreference.convertToRGB(value)
        preference.setOnPreferenceChangeListener { _, next ->
            changed(editor.put("outline_color" to (next as Int)))
        }
    }

    override fun onViewCreated(view: android.view.View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (page == "color_profile") fixedPreview.attach(view)
    }

    override fun onDestroyView() {
        fixedPreview.detach()
        findPreference<LunarisBarColorPickerPreference>("outline_color")?.dismissDialog()
        super.onDestroyView()
    }

    override fun onUserChanged() {
        findPreference<LunarisBarColorPickerPreference>("outline_color")?.dismissDialog()
        super.onUserChanged()
    }

    private fun colorGroup(): PreferenceGroup = requireNotNull(findPreference<PreferenceGroup>("colors")).also { it.removeAll() }

    private fun profilePart() = if (arguments?.getString("part") == "capsule") "capsule" else "mini"
    private fun profileSuffix() = if (arguments?.getString("suffix") == "night") "night" else "day"

    private fun profileTitle(part: String, suffix: String): String =
        label("fx_profile_${part}_${suffix}")

    private fun profileGroup(key: String): PreferenceGroup =
        requireNotNull(findPreference<PreferenceGroup>(key)).also { it.removeAll() }

    private fun buildColors() {
        for (suffix in listOf("day", "night")) {
            val group = profileGroup("shared_$suffix")
            option(group, LunarisBarOption("outline_$suffix", default = if (suffix == "night") 1 else 0))
            option(group, LunarisBarOption("shadow_$suffix", default = if (suffix == "night") 0 else 1))
        }
    }

    private fun buildColorProfile() {
        val part = profilePart()
        val suffix = profileSuffix()
        val night = suffix == "night"
        fixedPreview.set(R.layout.lunaris_bar_color_preview) { view ->
            view.findViewById<ImageView>(R.id.lunaris_bar_preview_image)?.apply {
                val height = ((if (part == "mini") 80 else 112) *
                    resources.displayMetrics.density).toInt()
                if (layoutParams.height != height) {
                    layoutParams = layoutParams.apply { this.height = height }
                }
                setImageBitmap(createProfilePreview(part, suffix))
            }
        }
        val palette = profileGroup("profile_palette")
        option(palette, LunarisBarOption("${part}_palette_$suffix", "choice", 4, choices = lunarisBarPalettes))
        option(palette, LunarisBarOption("${part}_opacity_$suffix", "slider", 100, 10, 100))
        for (role in listOf("background", "foreground")) {
            val key = "${part}_${role}_$suffix"
            val fallback = if (role == "background") Color.BLACK else Color.WHITE
            color(palette, key, role, editor.config.color(part == "mini", night, role == "foreground"), fallback) {
                changed(editor.put(key to it, "${part}_palette_$suffix" to 6))
            }
        }
        buildSurfaceEffects(part, suffix)
        val actions = requireNotNull(findPreference<PreferenceGroup>("profile_actions"))
        val linkKey = "fx_link_$suffix"
        option(actions, LunarisBarOption(linkKey), if (editor.config.enabled(linkKey, false)) 1 else 0) { value ->
            if (value == 0) changed(editor.put(linkKey to false))
            else {
                val other = if (part == "mini") "capsule" else "mini"
                showDialog(AlertDialog.Builder(requireContext())
                    .setTitle(label("fx_link"))
                    .setMessage(label("fx_link_confirm"))
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        val values = profileValues(part, suffix)
                        changed(editor.put(linkKey to true, *values.map {
                            "${other}_${it.key}_$suffix" to it.value
                        }.toTypedArray()))
                    }.setNegativeButton(R.string.lunaris_bar_cancel, null))
                false
            }
        }.apply {
            title = label("fx_link")
            summary = label("fx_link_description")
        }
        action(actions, "copy_profile", "fx_copy_profile") {
            val profiles = listOf("mini" to "day", "capsule" to "day", "mini" to "night", "capsule" to "night")
                .filter { it != (part to suffix) }
            choose(label("fx_copy_profile"), profiles.map { profileTitle(it.first, it.second) }) { index ->
                val (sourcePart, sourceSuffix) = profiles[index]
                changed(applyProfile(part, suffix, profileValues(sourcePart, sourceSuffix)))
            }
        }.summary = label("fx_copy_profile_description")
        val slots = listOf("fx_saved_appearance", "fx_saved_appearance_2", "fx_saved_appearance_3")
        fun slotTitle(index: Int): String {
            val id = if (editor.config.text(slots[index], "").isEmpty()) R.string.lunaris_bar_fx_preset_empty
                else R.string.lunaris_bar_fx_preset_saved
            return getString(id, index + 1)
        }
        action(actions, "save_preset", "fx_save_preset") {
            choose(label("fx_save_preset"), slots.indices.map(::slotTitle)) { index ->
                val save = {
                    changed(editor.put(slots[index] to JSONObject(profileValues(part, suffix)).toString()))
                }
                if (editor.config.text(slots[index], "").isEmpty()) save()
                else showDialog(AlertDialog.Builder(requireContext())
                    .setTitle(label("fx_save_preset")).setMessage(label("fx_overwrite_preset"))
                    .setPositiveButton(android.R.string.ok) { _, _ -> save() }
                    .setNegativeButton(R.string.lunaris_bar_cancel, null))
            }
        }
        val filledSlots = slots.indices.filter { editor.config.text(slots[it], "").isNotEmpty() }
        action(actions, "restore_preset", "fx_restore_preset") {
            choose(label("fx_restore_preset"), filledSlots.map(::slotTitle)) { index ->
                confirmImport(part, suffix, editor.config.text(slots[filledSlots[index]], ""))
            }
        }.isEnabled = filledSlots.isNotEmpty()
        action(actions, "export_profile", "fx_export_profile") {
            requireContext().getSystemService(android.content.ClipboardManager::class.java)
                ?.setPrimaryClip(android.content.ClipData.newPlainText(
                    label("fx_export_profile"), JSONObject(profileValues(part, suffix)).toString()))
        }
        action(actions, "import_profile", "fx_import_profile") {
            val input = android.widget.EditText(requireContext()).apply {
                hint = label("fx_import_profile_hint")
                filters = arrayOf(android.text.InputFilter.LengthFilter(8192))
            }
            showDialog(AlertDialog.Builder(requireContext()).setTitle(label("fx_import_profile"))
                .setView(input).setPositiveButton(android.R.string.ok) { _, _ ->
                    confirmImport(part, suffix, input.text.toString())
                }.setNegativeButton(R.string.lunaris_bar_cancel, null))
        }
    }

    private fun profileValues(part: String, suffix: String): Map<String, Any> = buildMap {
        put("palette", editor.config.integer("${part}_palette_$suffix", 4, 0, 20))
        put("opacity", editor.config.integer("${part}_opacity_$suffix", 100, 10, 100))
        put("background", editor.config.color(part == "mini", suffix == "night", false))
        put("foreground", editor.config.color(part == "mini", suffix == "night", true))
        for ((name, default) in effectDefaults()) {
            val key = "${part}_fx_${name}_$suffix"
            put("fx_$name", if (default is Boolean) editor.config.enabled(key, default)
                else editor.config.integer(key, default as Int, Int.MIN_VALUE, Int.MAX_VALUE))
        }
    }

    private fun applyProfile(part: String, suffix: String, values: Map<String, Any>): Boolean =
        editor.put(*values.map { "${part}_${it.key}_$suffix" to it.value }.toTypedArray())

    private fun confirmImport(part: String, suffix: String, raw: String) {
        val values = runCatching {
            require(raw.length <= 8192)
            val json = JSONObject(raw)
            val expected = profileValues(part, suffix)
            require(json.has("palette") && json.has("fx_background_style"))
            expected.mapNotNull { (name, value) ->
                if (!json.has(name)) null else name to if (value is Boolean) json.getBoolean(name)
                    else validateProfileNumber(name, json.getInt(name))
            }.toMap()
        }.getOrElse {
            android.widget.Toast.makeText(requireContext(), label("fx_invalid_profile"), android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        showDialog(AlertDialog.Builder(requireContext()).setTitle(label("fx_import_profile"))
            .setMessage(profileTitle(part, suffix))
            .setPositiveButton(android.R.string.ok) { _, _ -> changed(applyProfile(part, suffix, values)) }
            .setNegativeButton(R.string.lunaris_bar_cancel, null))
    }

    private fun validateProfileNumber(name: String, value: Int): Int = when (name) {
        "palette" -> value.coerceIn(0, 20)
        "opacity" -> value.coerceIn(10, 100)
        "fx_background_style", "fx_outline_style" -> value.coerceIn(0, 6)
        "fx_background_gradient_type", "fx_outline_gradient_type" -> value.coerceIn(0, 2)
        "fx_reflection_position" -> value.coerceIn(0, 3)
        "fx_outline_width" -> value.coerceIn(0, 30)
        "fx_outline_speed" -> value.coerceIn(1, 10)
        "fx_glow_radius" -> value.coerceIn(0, 24)
        "fx_background_angle", "fx_outline_angle" -> value.coerceIn(0, 360)
        "fx_gradient_strength", "fx_reflection", "fx_frost_strength",
        "fx_outline_opacity", "fx_glow_strength" -> value.coerceIn(0, 100)
        else -> value // ARGB color
    }

    // Local sample updated by the same settings observer; never starts media polling.
    private fun createProfilePreview(part: String, suffix: String): Bitmap {
        val values = profileValues(part, suffix)
        fun number(key: String, fallback: Int) = (values[key] as? Int) ?: fallback
        fun flag(key: String) = values["fx_$key"] == true
        fun tint(key: String, fallback: Int) = number("fx_$key", 0).takeIf { it != 0 } ?: fallback
        val bitmap = Bitmap.createBitmap(600, 280, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // Keep a neutral, rounded sample surface for the selected theme,
        // even when editing light mode from a dark Settings screen.
        paint.color = if (suffix == "night") 0xFF17171C.toInt() else 0xFFE5E5EB.toInt()
        canvas.drawRoundRect(RectF(0f, 0f, 600f, 280f), 28f, 28f, paint)
        val mini = part == "mini"
        val bounds = if (mini) RectF(100f, 92f, 500f, 188f) else RectF(45f, 40f, 555f, 240f)
        val radius = if (mini) 48f else 44f
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        fun shader(colors: IntArray, angle: Int, type: Int): Shader {
            val rad = Math.toRadians(angle.toDouble())
            val dx = kotlin.math.cos(rad).toFloat()
            val dy = kotlin.math.sin(rad).toFloat()
            val span = (kotlin.math.abs(dx) * bounds.width() + kotlin.math.abs(dy) * bounds.height()) / 2
            return when (type) {
                1 -> RadialGradient(cx + dx * bounds.width() * 0.2f, cy + dy * bounds.height() * 0.2f,
                    bounds.width() * 0.65f, colors, null, Shader.TileMode.CLAMP)
                2 -> SweepGradient(cx, cy, colors + colors.first(), null).apply {
                    setLocalMatrix(android.graphics.Matrix().apply { setRotate(angle.toFloat(), cx, cy) })
                }
                else -> LinearGradient(cx - dx * span, cy - dy * span,
                    cx + dx * span, cy + dy * span, colors, null, Shader.TileMode.CLAMP)
            }
        }
        val style = number("fx_background_style", 0)
        val palette = number("palette", 4)
        val base = if (palette == 6) number("background", Color.BLACK) else paletteColor(palette, false)
        val foreground = if (style in listOf(2, 3, 6)) Color.WHITE
            else if (palette == 6) number("foreground", Color.WHITE) else paletteColor(palette, true)
        val start = tint("outline_start", 0xFFB5B5C0.toInt())
        val end = tint("outline_end", 0xFF8A83C7.toInt())
        val outline = number("fx_outline_style", 0)
        val outlineColors = if (outline == 2) intArrayOf(start, start)
            else if (flag("outline_three_colors")) intArrayOf(start, tint("outline_middle", 0xFFC4A5F5.toInt()), end)
            else intArrayOf(start, end)
        fun drawGlow() {
            paint.style = Paint.Style.STROKE
            paint.color = tint("glow_color", 0xFF9B79FF.toInt())
            if (flag("glow_follows_outline")) paint.shader = shader(outlineColors,
                number("fx_outline_angle", 135), number("fx_outline_gradient_type", 0))
            for (i in 12 downTo 1) {
                paint.strokeWidth = number("fx_glow_radius", 8).coerceIn(0, 24) * i / 6f
                paint.alpha = (number("fx_glow_strength", 45).coerceIn(0, 100) * (1f - i / 16f) * 0.5f).toInt()
                if (paint.strokeWidth > 0f) canvas.drawRoundRect(bounds, radius, radius, paint)
            }
            paint.shader = null
            paint.alpha = 255
            paint.style = Paint.Style.FILL
        }
        if (flag("outer_glow")) drawGlow()
        val strength = number("fx_gradient_strength", 65).coerceIn(0, 100) / 100f
        fun mix(from: Int, to: Int) = androidx.core.graphics.ColorUtils.blendARGB(from, to, strength)
        val colors = when (style) {
            2 -> intArrayOf(mix(0xFF171719.toInt(), 0xFF777777.toInt()), 0xFF08080A.toInt(),
                mix(0xFF111113.toInt(), 0xFF555555.toInt()))
            3 -> intArrayOf(mix(0xFF171719.toInt(), 0xFFAB5A40.toInt()), 0xFF101016.toInt(),
                mix(0xFF111113.toInt(), 0xFF424E88.toInt()))
            4 -> intArrayOf(mix(base, tint("background_start", 0xFF375C73.toInt())),
                if (flag("background_three_colors")) mix(base, tint("background_middle", 0xFF705080.toInt())) else base,
                mix(base, tint("background_end", 0xFF43335F.toInt())))
            6 -> intArrayOf(0xFF626267.toInt(), 0xFF101012.toInt(), 0xFF38383D.toInt())
            else -> intArrayOf(base, base)
        }
        paint.shader = shader(colors, number("fx_background_angle", 135),
            if (style == 4) number("fx_background_gradient_type", 0) else 0)
        val opacity = number("opacity", 100).coerceIn(10, 100) / 100f
        val frost = if (style == 5) 0.80f - number("fx_frost_strength", 65).coerceIn(0, 100) * 0.0062f else 1f
        paint.alpha = (opacity * frost * 255).toInt()
        canvas.drawRoundRect(bounds, radius, radius, paint)
        paint.shader = null
        paint.alpha = 255
        if (style in listOf(2, 3, 4, 6)) {
            val reflection = number("fx_reflection", 50).coerceIn(0, 100) / 100f
            val position = number("fx_reflection_position", 0)
            val top = if (position == 2) 0 else (reflection * 64 * opacity).toInt()
            val bottom = if (position == 1) 0 else (reflection * 25 * opacity).toInt()
            paint.shader = LinearGradient(
                if (position == 3) bounds.left else cx, if (position == 3) cy else bounds.top,
                if (position == 3) bounds.right else cx, if (position == 3) cy else bounds.bottom,
                intArrayOf(Color.argb(top, 255, 255, 255), Color.TRANSPARENT,
                    Color.TRANSPARENT, Color.argb(bottom, 255, 255, 255)),
                floatArrayOf(0f, 0.20f, 0.82f, 1f), Shader.TileMode.CLAMP)
            canvas.drawRoundRect(bounds, radius, radius, paint)
            paint.shader = null
        }
        if (flag("inner_glow")) {
            canvas.save()
            canvas.clipPath(android.graphics.Path().apply { addRoundRect(bounds, radius, radius, android.graphics.Path.Direction.CW) })
            drawGlow()
            canvas.restore()
        }
        if (outline in 2..6) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = number("fx_outline_width", 10).coerceIn(0, 30) / 5f
            paint.shader = shader(outlineColors, number("fx_outline_angle", 135), number("fx_outline_gradient_type", 0))
            paint.alpha = number("fx_outline_opacity", 100).coerceIn(0, 100) * 255 / 100
            if (paint.strokeWidth > 0) canvas.drawRoundRect(bounds, radius, radius, paint)
            paint.shader = null
            paint.alpha = 255
            paint.style = Paint.Style.FILL
        }
        paint.color = 0xFF8176A8.toInt()
        canvas.drawRoundRect(RectF(bounds.left + 22, bounds.top + 20, bounds.left + 78, bounds.top + 76), 16f, 16f, paint)
        paint.color = foreground
        paint.textSize = 23f
        canvas.drawText(label("fx_preview_activity"), bounds.left + 97, bounds.top + 44, paint)
        paint.alpha = 180
        paint.textSize = 17f
        canvas.drawText(label("fx_preview_subtitle"), bounds.left + 97, bounds.top + 67, paint)
        paint.alpha = 255
        if (!mini) {
            canvas.drawRoundRect(RectF(bounds.left + 25, bounds.bottom - 75, bounds.right - 25, bounds.bottom - 68), 4f, 4f, paint)
            canvas.drawCircle(cx, bounds.bottom - 35, 18f, paint)
        }
        return bitmap
    }

    private fun buildSurfaceEffects(part: String, suffix: String) {
        var parent = profileGroup("profile_background")
        fun key(name: String) = "${part}_fx_${name}_$suffix"
        fun choice(name: String, choices: List<String>) {
            option(parent, LunarisBarOption(key(name), "choice", 0, choices = choices))
                .title = label("fx_$name")
        }
        fun slider(name: String, fallback: Int, max: Int) {
            option(parent, LunarisBarOption(key(name), "slider", fallback, 0, max))
                .title = label("fx_$name")
        }
        fun toggle(name: String, fallback: Boolean = false) {
            option(parent, LunarisBarOption(key(name), default = if (fallback) 1 else 0))
                .title = label("fx_$name")
        }
        fun tint(name: String, fallback: Int) {
            val value = editor.config.integer(key(name), 0, Int.MIN_VALUE, Int.MAX_VALUE)
            color(parent, key(name), "fx_$name", if (value == 0) fallback else value, fallback) {
                changed(editor.put(key(name) to it))
            }
        }
        fun selected(name: String, max: Int) = editor.config.integer(key(name), 0, 0, max)
        val background = selected("background_style", 6)
        val outline = selected("outline_style", 6)
        val accent = 0xFF9B79FF.toInt()
        choice("background_style", listOf(
            "fx_inherit", "fx_solid", "fx_black_glass", "fx_artwork_gradient",
            "fx_custom_gradient", "fx_frosted_glass", "fx_titanium",
        ))
        if (background == 4) {
            tint("background_start", 0xFF375C73.toInt())
            tint("background_end", 0xFF43335F.toInt())
            toggle("background_three_colors")
            if (editor.config.enabled(key("background_three_colors"), false)) tint("background_middle", 0xFF705080.toInt())
            choice("background_gradient_type", listOf("fx_linear", "fx_radial", "fx_sweep"))
        }
        if (background in listOf(2, 3, 4, 6)) slider("background_angle", 135, 360)
        if (background in 2..4) slider("gradient_strength", 65, 100)
        if (background in listOf(2, 3, 4, 6)) {
            slider("reflection", 50, 100)
            choice("reflection_position", listOf("fx_both_edges", "fx_top_edge", "fx_bottom_edge", "fx_side_edges"))
        }
        if (background == 5) slider("frost_strength", 65, 100)

        parent = profileGroup("profile_outline")
        choice("outline_style", listOf(
            "fx_inherit", "fx_none", "fx_solid", "fx_gradient", "fx_titanium",
            "fx_glass_reflection", "fx_activity_progress",
        ))
        if (outline in 2..6) {
            slider("outline_width", (editor.config.outlineWidth * 10).toInt(), 30)
            slider("outline_opacity", 100, 100)
        }
        if (outline in 2..5) {
            toggle("outline_activity_colors")
            if (!editor.config.enabled(key("outline_activity_colors"), false)) toggle("outline_auto")
            if (!editor.config.enabled(key("outline_activity_colors"), false) &&
                !editor.config.enabled(key("outline_auto"), false)) {
                tint("outline_start", editor.config.outlineColor.takeIf { it != 0 } ?: Color.GRAY)
                if (outline >= 3) tint("outline_end", 0xFF8A83C7.toInt())
                if (outline == 3) {
                    toggle("outline_three_colors")
                    if (editor.config.enabled(key("outline_three_colors"), false)) tint("outline_middle", 0xFFC4A5F5.toInt())
                }
            }
            if (outline >= 3) {
                if (outline == 3) choice("outline_gradient_type", listOf("fx_linear", "fx_radial", "fx_sweep"))
                slider("outline_angle", 135, 360)
                toggle("outline_animated")
                if (editor.config.enabled(key("outline_animated"), false)) {
                    option(parent, LunarisBarOption(key("outline_speed"), "slider", 5, 1, 10)).title = label("fx_outline_speed")
                }
            }
        }
        parent = profileGroup("profile_progress")
        parent.isVisible = outline == 6
        if (outline == 6) {
            toggle("outline_activity_colors")
            if (!editor.config.enabled(key("outline_activity_colors"), false)) toggle("outline_auto")
            if (!editor.config.enabled(key("outline_activity_colors"), false) &&
                !editor.config.enabled(key("outline_auto"), false)) tint("progress_color", accent)
            tint("track_color", 0xFF404040.toInt())
            toggle("progress_reverse")
            toggle("progress_animate", true)
            toggle("call_pulse", true)
        }

        parent = profileGroup("profile_glow")
        toggle("inner_glow")
        toggle("outer_glow")
        if (editor.config.enabled(key("inner_glow"), false) ||
            editor.config.enabled(key("outer_glow"), false)
        ) {
            toggle("glow_follows_outline")
            if (!editor.config.enabled(key("glow_follows_outline"), false)) {
                toggle("glow_activity_colors")
                if (!editor.config.enabled(key("glow_activity_colors"), false)) toggle("glow_auto")
                if (!editor.config.enabled(key("glow_activity_colors"), false) &&
                    !editor.config.enabled(key("glow_auto"), false)) tint("glow_color", accent)
            }
            slider("glow_strength", 45, 100)
            slider("glow_radius", 8, 24)
        }

        parent = profileGroup("profile_actions")
        template(parent, "action", key("reset_effects"), "fx_reset_effects")
            .setOnPreferenceClickListener {
                showDialog(AlertDialog.Builder(requireContext())
                    .setTitle(label("fx_reset_effects"))
                    .setMessage(label("fx_reset_effects_message"))
                    .setPositiveButton(R.string.lunaris_bar_reset) { _, _ ->
                        val defaults = effectDefaults()
                        changed(editor.put(*defaults.map { key(it.key) to it.value }.toTypedArray()))
                    }
                    .setNegativeButton(R.string.lunaris_bar_cancel, null))
                true
            }
    }

    private fun effectDefaults(): Map<String, Any> = linkedMapOf(
        "background_style" to 0, "background_start" to 0,
        "background_end" to 0, "background_angle" to 135,
        "gradient_strength" to 65, "reflection" to 50, "frost_strength" to 65,
        "outline_style" to 0, "outline_start" to 0, "outline_end" to 0,
        "outline_width" to (editor.config.outlineWidth * 10).toInt(),
        "outline_opacity" to 100, "outline_angle" to 135, "outline_auto" to false,
        "inner_glow" to false, "outer_glow" to false, "glow_auto" to false,
        "glow_color" to 0, "glow_strength" to 45, "glow_radius" to 8,
        "progress_color" to 0, "track_color" to 0, "progress_reverse" to false,
        "progress_animate" to true, "call_pulse" to true,
        "background_three_colors" to false, "background_middle" to 0,
        "background_gradient_type" to 0, "outline_three_colors" to false,
        "outline_middle" to 0, "outline_gradient_type" to 0, "outline_animated" to false,
        "outline_speed" to 5, "glow_follows_outline" to false,
        "reflection_position" to 0, "outline_activity_colors" to false,
        "glow_activity_colors" to false,
    )

    private fun buildMediaColors() {
        val parent = colorGroup()
        val parts = buildList {
            if (!editor.alternative(LunarisBarSettings.ALTERNATIVE_MEDIA)) add("media")
            if (editor.config.enabled("media_mini", true) && editor.config.enabled("media_mini_custom", false)) {
                add("media_mini_left")
                add("media_mini_right")
            }
        }
        parent.isVisible = parts.isNotEmpty()
        for (suffix in listOf("day", "night")) {
            val theme = category(parent, suffix, if (suffix == "day") "light" else "dark")
            for (part in parts) {
                val palette = "${part}_palette_$suffix"
                option(theme, LunarisBarOption(palette, "choice",
                    editor.config.integer("${part}_palette", if (part == "media") 4 else 0, 0, 20), choices = lunarisBarPalettes))
                val roles = if (part == "media") listOf("background_color", "foreground_color") +
                    (if (editor.config.mediaBackground in listOf(3, 4)) listOf("accent_color") else emptyList())
                    else listOf("background", "foreground")
                for (role in roles) {
                    val key = "${part}_${role}_$suffix"
                    val fallback = if (role.startsWith("background")) Color.BLACK else Color.WHITE
                    color(theme, key, key, configColor(key, "${part}_$role", fallback), fallback) {
                        val change = if (part == "media") "media_artwork_colors" to false else "media_mini_custom" to true
                        changed(editor.put(key to it, palette to 6, change))
                    }
                }
            }
        }
    }

    private fun configColor(key: String, legacy: String, fallback: Int): Int =
        editor.config.integer(key, editor.config.integer(legacy, fallback, Int.MIN_VALUE, Int.MAX_VALUE), Int.MIN_VALUE, Int.MAX_VALUE)

    private fun bindGestures() {
        for ((key, fallback) in listOf(
            "gesture_tap" to "expand", "gesture_double_tap" to "none",
            "gesture_long_press" to "open_app", "gesture_swipe_left" to "next_card",
            "gesture_swipe_right" to "previous_card", "gesture_swipe_up" to "expand",
            "gesture_swipe_down" to "notifications",
        )) {
            val preference = requireNotNull(findPreference<Preference>(key))
            val action = editor.config.text(key, fallback)
            val cards = editor.config.cards.filter { it.isEnabled }
            preference.summary = cards.firstOrNull { "card:${it.id}" == action }?.title ?: actionLabel(action)
            preference.setOnPreferenceClickListener {
                val actions = lunarisBarGestureActions + "choose_app" + cards.map { "card:${it.id}" }
                choose(label(key), lunarisBarGestureActions.map(::label) + label("choose_app") + cards.map { it.title }, actions.indexOf(action)) { index ->
                    if (actions[index] == "choose_app") chooseApp { _, value -> changed(editor.put(key to value)) }
                    else changed(editor.put(key to actions[index]))
                }
                true
            }
        }
    }

    private fun actionLabel(action: String): String {
        if (!action.startsWith("app:")) return label(action)
        val component = ComponentName.unflattenFromString(action.removePrefix("app:")) ?: return action
        return runCatching { requireContext().packageManager.getActivityInfo(component, 0).loadLabel(requireContext().packageManager).toString() }.getOrDefault(component.packageName)
    }

    private fun buildFeatureStyle() {
        val features = listOf("charging", "unlock", "bluetooth", "hotspot", "vpn", "ringer", "call",
            "notification", "ongoing", "timer", "recording", "nowplaying", "alarm", "stopwatch",
            "screenrecord", "flashlight", "livescore", "privacy", "screenshare")
        val selected = requireNotNull(findPreference<ListPreference>("selected_feature"))
        selected.entries = features.map(::label).toTypedArray()
        selected.entryValues = features.toTypedArray()
        selected.value = selectedFeature
        selected.summary = selected.entry
        selected.setOnPreferenceChangeListener { _, value -> selectedFeature = value.toString(); scheduleRefresh(); true }
        val parent = requireNotNull(findPreference<PreferenceGroup>("style"))
        parent.removeAll()
        val prefix = "feature_$selectedFeature"
        val alternativeFlashlight = selectedFeature == "flashlight" && editor.alternative(LunarisBarSettings.ALTERNATIVE_FLASHLIGHT)
        val hasProgress = selectedFeature in listOf("charging", "bluetooth", "notification", "ongoing", "timer")
        val shapes = buildList {
            add("mini_shape")
            if (editor.config.integer("${prefix}_right_content", 0, 0, 3) == 1) add("right_shape")
            if (!alternativeFlashlight) add("card_icon_shape")
            if (selectedFeature != "unlock") add("card_button_shape")
        }
        for (shape in shapes) option(parent, LunarisBarOption("${prefix}_$shape", "choice", choices = listOf("inherit") + lunarisBarShapeNames))
        option(parent, LunarisBarOption("${prefix}_left_content", "choice", choices = listOf("app_icon", "none")))
        option(parent, LunarisBarOption("${prefix}_right_content", "choice",
            choices = if (hasProgress) listOf("text", "app_icon", "progress", "none") else listOf("text", "app_icon", "none"),
            values = if (hasProgress) emptyList() else listOf(0, 1, 3)))
        option(parent, LunarisBarOption("${prefix}_haptics", default = 1))
        if (selectedFeature == "bluetooth") option(parent, LunarisBarOption("feature_bluetooth_show_battery", default = 1))
        val parts = buildList {
            add("")
            if (editor.config.integer("${prefix}_left_content", 0, 0, 2) != 2) add("left_")
            if (editor.config.integer("${prefix}_right_content", 0, 0, 3) != 3) add("right_")
            if (hasProgress || (selectedFeature == "flashlight" && !alternativeFlashlight)) {
                add("progress_")
                add("track_")
            }
        }
        val colors = colorGroup()
        for (suffix in listOf("day", "night")) {
            val theme = category(colors, suffix, if (suffix == "day") "light" else "dark")
            for (part in parts) {
                val inherits = part in listOf("", "left_", "right_")
                val palette = "${prefix}_${part}palette"
                val default = when (part) { "progress_" -> 5; "track_" -> 2; else -> 0 }
                option(theme, LunarisBarOption("${palette}_$suffix", "choice",
                    editor.config.integer(palette, default, 0, if (inherits) 21 else 20),
                    choices = (if (inherits) listOf("inherit") else emptyList()) + lunarisBarPalettes))
                val roles = if (part in listOf("progress_", "track_")) listOf("background") else listOf("background", "foreground")
                for (role in roles) {
                    val key = "${prefix}_${part}${role}_$suffix"
                    val fallback = paletteColor(if (part == "progress_") 5 else if (part == "track_") 2 else 4, role == "foreground")
                    color(theme, key, key, configColor(key, "${prefix}_${part}$role", fallback), fallback) {
                        changed(editor.put(key to it, "${palette}_$suffix" to if (inherits) 7 else 6))
                    }
                }
            }
        }
    }
}
