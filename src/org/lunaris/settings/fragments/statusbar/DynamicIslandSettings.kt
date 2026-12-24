/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.settings.fragments.statusbar

import android.app.AlertDialog
import android.content.ComponentName
import android.graphics.Color
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Picture
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.SweepGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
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
            if (option.key == "media_background") {
                preference.isEnabled = !editor.isMorph
                if (editor.isMorph) preference.setSummary(R.string.lunaris_bar_media_background_morph)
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
            "media" -> {
                bindEqualizerColor()
                buildMediaColors()
            }
            "gestures" -> bindGestures()
            "feature_style" -> buildFeatureStyle()
        }
    }

    private fun bindEqualizerColor() {
        val preference = findPreference<LunarisBarColorPickerPreference>("equalizer_bar_color") ?: return
        val value = editor.config.integer("equalizer_bar_color", Color.WHITE, Int.MIN_VALUE, Int.MAX_VALUE)
        preference.onPreferenceChangeListener = null
        preference.isVisible = editor.available(LunarisBarOption("equalizer_bar_color")) &&
            editor.config.integer("equalizer_bar_color_mode", 0, 0, 1) == 1
        preference.setAutoSummaryEnabled(false)
        preference.setDefaultValue(Color.WHITE)
        preference.setNewPreviewColor(value)
        preference.summary = ColorPickerPreference.convertToRGB(value)
        preference.setOnPreferenceChangeListener { _, next ->
            changed(editor.put("equalizer_bar_color" to (next as Int)))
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
        if (page == "color_profile") fixedPreview.attachIsland(view)
    }

    override fun onDestroyView() {
        fixedPreview.detach()
        findPreference<LunarisBarColorPickerPreference>("outline_color")?.dismissDialog()
        findPreference<LunarisBarColorPickerPreference>("equalizer_bar_color")?.dismissDialog()
        super.onDestroyView()
    }

    override fun onUserChanged() {
        findPreference<LunarisBarColorPickerPreference>("outline_color")?.dismissDialog()
        findPreference<LunarisBarColorPickerPreference>("equalizer_bar_color")?.dismissDialog()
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
            view.findViewById<IslandAppearancePreviewView>(R.id.lunaris_bar_preview_image)
                ?.setPreview(createProfilePreview(part, suffix))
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
                        changed(editor.put(linkKey to true, *values.filterKeys { barEffectOwner(it) == null }.map {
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
        for ((name, default) in effectDefaults(part)) {
            val key = "${part}_fx_${name}_$suffix"
            val legacy = sharedGlowKey(name)?.let { "${part}_fx_${it}_$suffix" }
            put("fx_$name", if (default is Boolean) editor.config.enabled(key,
                legacy?.let { editor.config.enabled(it, default) } ?: default)
                else validateProfileNumber("fx_$name", editor.config.integer(key,
                    legacy?.let { editor.config.integer(it, default as Int, Int.MIN_VALUE, Int.MAX_VALUE) }
                        ?: default as Int, Int.MIN_VALUE, Int.MAX_VALUE)))
        }
    }

    private fun sharedGlowKey(name: String): String? {
        val base = name.removePrefix("inner_").removePrefix("outer_")
        return base.takeIf { it != name && it in setOf(
            "glow_color", "glow_strength", "glow_radius", "glow_auto",
            "glow_activity_colors", "glow_follows_outline",
        ) }
    }

    private fun applyProfile(part: String, suffix: String, values: Map<String, Any>): Boolean =
        editor.put(*values.filterKeys { (barEffectOwner(it) ?: part) == part }
            .map { "${part}_${it.key}_$suffix" to it.value }.toTypedArray())

    private fun confirmImport(part: String, suffix: String, raw: String) {
        val values = runCatching {
            require(raw.length <= 8192)
            val json = JSONObject(raw)
            val expected = profileValues(part, suffix)
            require(json.has("palette") && json.has("fx_background_style"))
            expected.mapNotNull { (name, value) ->
                val legacy = sharedGlowKey(name.removePrefix("fx_"))?.let { "fx_$it" }
                val source = if (json.has(name)) name else legacy?.takeIf { json.has(it) }
                if (source == null) null else name to if (value is Boolean) json.getBoolean(source)
                    else validateProfileNumber(name, json.getInt(source))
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
        "fx_background_style" -> when (value) {
            0, 1, 3, 4, 6 -> value
            2, 5 -> 1
            else -> 0
        }
        "fx_outline_style" -> when (value) {
            0, 1, 2, 3, 4, 6 -> value
            5 -> 3
            else -> 0
        }
        "fx_background_gradient_type", "fx_outline_gradient_type" -> value.coerceIn(0, 2)
        "fx_outline_width" -> value.coerceIn(0, 30)
        "fx_outline_speed" -> value.coerceIn(1, 10)
        "fx_glow_radius", "fx_inner_glow_radius", "fx_outer_glow_radius" -> value.coerceIn(0, 24)
        "fx_outer_glow_target" -> value.coerceIn(0, 3)
        "fx_background_angle", "fx_outline_angle" -> value.coerceIn(0, 360)
        "fx_gradient_strength",
        "fx_outline_opacity", "fx_glow_strength", "fx_inner_glow_strength",
        "fx_outer_glow_strength" -> value.coerceIn(0, 100)
        else -> value // ARGB color
    }

    // Local sample updated by the same settings observer; never starts media polling.
    private fun createProfilePreview(part: String, suffix: String): IslandAppearancePreviewView.Sample {
        val values = profileValues(part, suffix)
        fun number(key: String, fallback: Int) = (values[key] as? Int) ?: fallback
        fun flag(key: String) = values["fx_$key"] == true
        fun tint(key: String, fallback: Int) = number("fx_$key", 0).takeIf { it != 0 } ?: fallback
        val mini = part == "mini"
        val night = suffix == "night"
        val picture = Picture()
        val settings = editor.config
        val elevation = if (!settings.shadow(night)) 0
            else if (mini) minOf(4, settings.shadowElevation) else settings.shadowElevation
        val progress = 0.58f
        val height = if (mini) 104 else 214
        val canvas = picture.beginRecording(344, height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        // Transparent canvas: show the Island directly on the Settings surface.
        // Reserve space for the maximum 24dp halo without shrinking the artwork
        // into the old fixed-height bitmap.
        val bounds = if (mini) RectF(48f, 25f, 296f, 79f)
            else RectF(24f, 24f, 320f, 182f)
        val radius = if (mini) 27f else 28f
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val path = android.graphics.Path().apply {
            addRoundRect(bounds, radius, radius, android.graphics.Path.Direction.CW)
        }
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
        val base = if (palette == 6) number("background", Color.BLACK)
            else paletteColor(palette, false)
        val foreground = if (palette == 6) number("foreground", Color.WHITE)
            else if (style == 3 || style == 6) Color.WHITE else paletteColor(palette, true)
        val accent = paletteColor(5, false)
        val syncMusic = mini && flag("sync_music")
        val automaticOutline = syncMusic || flag("outline_auto") || flag("outline_activity_colors")
        val sampleAccent = if (syncMusic || flag("outline_activity_colors")) 0xFF6AAEFF.toInt() else accent
        val inheritedOutline = settings.outlineColor.takeIf { it != 0 }
            ?: androidx.core.graphics.ColorUtils.setAlphaComponent(foreground, if (night) 56 else 36)
        val start = if (automaticOutline) sampleAccent else tint("outline_start", inheritedOutline)
        val end = if (syncMusic) 0xFFE395D7.toInt() else if (automaticOutline)
            androidx.core.graphics.ColorUtils.blendARGB(sampleAccent, Color.WHITE, 0.35f)
            else tint("outline_end", 0xFF8A83C7.toInt())
        val outline = if (syncMusic) 3 else number("fx_outline_style", 0)
        val progressColor = if (automaticOutline) sampleAccent else tint("progress_color", accent)
        val outlineColors = when (outline) {
            2 -> intArrayOf(start, start)
            4 -> intArrayOf(start, 0xFFE0E0E0.toInt(), 0xFF535359.toInt(), 0xFFB5B5BC.toInt(), end)
            6 -> intArrayOf(progressColor, progressColor)
            else -> if (flag("outline_three_colors") && !automaticOutline)
                intArrayOf(start, tint("outline_middle", 0xFFC4A5F5.toInt()), end)
                else intArrayOf(start, end)
        }
        val width = when (outline) {
            0 -> if (settings.outline(night)) settings.outlineWidth else 0f
            1 -> 0f
            else -> number("fx_outline_width", 10) / 10f
        }
        val opacity = if (outline == 0) 1f else number("fx_outline_opacity", 100) / 100f
        val angle = number("fx_outline_angle", 135)
        val type = if (outline == 3) number("fx_outline_gradient_type", 0) else 0
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            // SystemUI clips the outer half of the centered stroke.
            strokeWidth = width * 2f
        }
        val segment = Path()
        if (outline == 6) {
            val measure = PathMeasure(path, true)
            val distance = measure.length * progress
            val from = if (flag("progress_reverse")) measure.length - distance else 0f
            measure.getSegment(from, from + distance, segment, true)
        }
        val track = tint("track_color", 0xFF404040.toInt())
        fun drawStroke(target: Canvas, contour: Path, color: Int, brush: Shader? = null) {
            stroke.shader = brush
            stroke.color = color
            stroke.alpha = (Color.alpha(color) * opacity).toInt()
            target.drawPath(contour, stroke)
        }
        fun glowLayer(inner: Boolean): ((Canvas, Shader) -> Unit)? {
            val layer = if (inner) "inner" else "outer"
            val glowRadius = number("fx_${layer}_glow_radius", 8).coerceIn(0, 24)
            val strength = number("fx_${layer}_glow_strength", 45).coerceIn(0, 100) / 100f
            if (glowRadius == 0 || strength == 0f) return null
            val color = when {
                flag("${layer}_glow_activity_colors") -> 0xFF6AAEFF.toInt()
                flag("${layer}_glow_auto") -> accent
                else -> tint("${layer}_glow_color", accent)
            }
            val follows = syncMusic || (flag("${layer}_glow_follows_outline") && outline in 2..6)
            val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                this.color = color
            }
            return { output, outlineShader ->
                val save = output.save()
                if (inner) output.clipPath(path) else output.clipOutPath(path)
                if (follows) halo.shader = outlineShader
                for (i in 12 downTo 1) {
                    val fraction = i / 12f
                    halo.strokeWidth = glowRadius * 2f * fraction
                    halo.alpha = (255 * strength * (if (inner) 0.17f else 0.13f) *
                        (1f - fraction * 0.70f)).toInt()
                    output.drawPath(path, halo)
                }
                output.restoreToCount(save)
            }
        }
        // Preview the configured appearance independently of media playback exclusions.
        val showOuter = syncMusic || (flag("outer_glow") &&
            (!mini || (number("fx_outer_glow_target", 3) and 1) != 0))
        val outerGlow = if (showOuter) glowLayer(false) else null
        val innerGlow = if (flag("inner_glow")) glowLayer(true) else null
        val visibleBrush = opacity > 0f || (syncMusic && (outerGlow != null || innerGlow != null)) ||
            (outerGlow != null && flag("outer_glow_follows_outline")) ||
            (innerGlow != null && flag("inner_glow_follows_outline"))
        val period = if (outline in 3..4 && width > 0f && visibleBrush &&
            flag("outline_animated") && outlineColors.any { it != outlineColors.first() })
            number("fx_outline_speed", 5) * 1000L else 0L
        val strength = number("fx_gradient_strength", 65).coerceIn(0, 100) / 100f
        fun mix(from: Int, to: Int) = androidx.core.graphics.ColorUtils.blendARGB(from, to, strength)
        val colors = when (style) {
            3 -> intArrayOf(mix(0xFF171719.toInt(), 0xFFAB5A40.toInt()), 0xFF101016.toInt(),
                mix(0xFF111113.toInt(), 0xFF424E88.toInt()))
            4 -> intArrayOf(mix(base, tint("background_start", 0xFF375C73.toInt())),
                if (flag("background_three_colors")) mix(base, tint("background_middle", 0xFF705080.toInt())) else base,
                mix(base, tint("background_end", 0xFF43335F.toInt())))
            6 -> intArrayOf(0xFF26262A.toInt(), 0xFF141417.toInt(), 0xFF09090B.toInt(),
                0xFF19191D.toInt(), 0xFF303035.toInt())
            else -> intArrayOf(base, base)
        }
        paint.color = base
        if (style in listOf(3, 4, 6)) paint.shader = shader(colors, number("fx_background_angle", 135),
            if (style == 4) number("fx_background_gradient_type", 0) else 0)
        paint.alpha = number("opacity", 100).coerceIn(10, 100) * 255 / 100
        canvas.drawPath(path, paint)
        paint.shader = null
        paint.alpha = 255
        // A clean, representative activity with readable dp-sized controls.
        // The sample is intentionally local; it never starts media polling.
        val iconSize = if (mini) 30f else 42f
        val iconX = bounds.left + if (mini) 10f else 14f
        val iconY = bounds.top + if (mini) 12f else 14f
        paint.color = androidx.core.graphics.ColorUtils.blendARGB(0xFF5A73AD.toInt(), accent, 0.35f)
        canvas.drawRoundRect(RectF(iconX, iconY, iconX + iconSize, iconY + iconSize), 9f, 9f, paint)
        paint.color = Color.WHITE
        val noteX = iconX + iconSize * 0.48f
        val noteY = iconY + iconSize * 0.68f
        canvas.drawOval(RectF(noteX - 7f, noteY - 3.5f, noteX + 1f, noteY + 3.5f), paint)
        canvas.drawRoundRect(RectF(noteX - 0.5f, iconY + 6f, noteX + 2f, noteY), 1f, 1f, paint)
        canvas.drawRoundRect(RectF(noteX, iconY + 6f, noteX + 9f, iconY + 9f), 1f, 1f, paint)
        val textX = iconX + iconSize + 10f
        val textLimit = bounds.right - textX - 14f - if (mini) 30f else 0f
        fun text(value: String, size: Float, y: Float, medium: Boolean, alpha: Int) {
            paint.color = foreground
            paint.alpha = alpha
            paint.textSize = size
            paint.typeface = android.graphics.Typeface.create(if (medium) "sans-serif-medium" else "sans-serif", 0)
            val text = android.text.TextUtils.ellipsize(value, android.text.TextPaint(paint),
                textLimit.coerceAtLeast(1f), android.text.TextUtils.TruncateAt.END)
            canvas.drawText(text.toString(), textX, y, paint)
            paint.alpha = 255
        }
        text(label("fx_preview_activity"), if (mini) 13f else 16f,
            iconY + if (mini) 12f else 17f, true, 255)
        text(label("fx_preview_subtitle"), if (mini) 10f else 12f,
            iconY + if (mini) 25f else 34f, false, 180)
        paint.color = foreground
        if (mini) {
            val heights = floatArrayOf(9f, 18f, 13f, 7f)
            for (i in heights.indices) {
                val h = heights[i]
                val x = bounds.right - 28f + i * 4f
                canvas.drawRoundRect(RectF(x, cy - h / 2, x + 2.5f, cy + h / 2), 1.25f, 1.25f, paint)
            }
        } else {
            val left = bounds.left + 16f
            val right = bounds.right - 16f
            val y = bounds.top + 80f
            paint.alpha = 55
            canvas.drawRoundRect(RectF(left, y, right, y + 4f), 2f, 2f, paint)
            paint.alpha = 255
            val filled = left + (right - left) * progress
            canvas.drawRoundRect(RectF(left, y, filled, y + 4f), 2f, 2f, paint)
            canvas.drawCircle(filled, y + 2f, 3.5f, paint)
            val controlsY = bounds.bottom - 31f
            paint.alpha = 34
            canvas.drawCircle(cx, controlsY, 20f, paint)
            paint.alpha = 255
            canvas.drawRoundRect(RectF(cx - 5f, controlsY - 8f, cx - 1.5f, controlsY + 8f), 1.5f, 1.5f, paint)
            canvas.drawRoundRect(RectF(cx + 1.5f, controlsY - 8f, cx + 5f, controlsY + 8f), 1.5f, 1.5f, paint)
            fun skip(x: Float, direction: Float) {
                val triangle = android.graphics.Path().apply {
                    moveTo(x - direction * 6f, controlsY - 7f)
                    lineTo(x + direction * 5f, controlsY)
                    lineTo(x - direction * 6f, controlsY + 7f)
                    close()
                }
                canvas.drawPath(triangle, paint)
                val bar = x + direction * 7f
                canvas.drawRoundRect(RectF(bar - 1f, controlsY - 7f, bar + 1f, controlsY + 7f), 1f, 1f, paint)
            }
            skip(cx - 58f, -1f)
            skip(cx + 58f, 1f)
        }
        picture.endRecording()
        // Keep the brush and both glow layers in sync without allocating a shader per frame.
        val transform = android.graphics.Matrix()
        val brush = shader(outlineColors, if (period > 0L) 0 else angle, type)
        var lastAngle = -1
        return IslandAppearancePreviewView.Sample(picture, bounds, radius, elevation, period) { target, rotation ->
            val currentAngle = (angle + rotation.toInt()) % 360
            if (period > 0L && currentAngle != lastAngle) {
                lastAngle = currentAngle
                if (type == 2) {
                    transform.setRotate(currentAngle.toFloat(), cx, cy)
                } else {
                    val radians = Math.toRadians(currentAngle.toDouble())
                    val dx = kotlin.math.cos(radians).toFloat()
                    val dy = kotlin.math.sin(radians).toFloat()
                    if (type == 1) {
                        // The radial brush starts one fifth of the width to the right.
                        transform.setTranslate((dx - 1f) * bounds.width() * 0.2f,
                            dy * bounds.height() * 0.2f)
                    } else {
                        val scale = kotlin.math.abs(dx) +
                            kotlin.math.abs(dy) * bounds.height() / bounds.width()
                        transform.setScale(scale, 1f, cx, cy)
                        transform.postRotate(currentAngle.toFloat(), cx, cy)
                    }
                }
                brush.setLocalMatrix(transform)
            }
            outerGlow?.invoke(target, brush)
            target.drawPicture(picture)
            innerGlow?.invoke(target, brush)
            if (width > 0f && opacity > 0f) {
                val save = target.save()
                target.clipPath(path)
                when (outline) {
                    0 -> drawStroke(target, path, inheritedOutline)
                    6 -> {
                        drawStroke(target, path, track)
                        drawStroke(target, segment, progressColor)
                    }
                    else -> drawStroke(target, path, Color.WHITE, brush)
                }
                target.restoreToCount(save)
            }
        }
    }

    private fun buildSurfaceEffects(part: String, suffix: String) {
        // Both outline groups reuse the activity-color rows. Clear both before
        // binding either, so a style change cannot depend on the refresh order.
        val outlineGroup = profileGroup("profile_outline")
        val progressGroup = profileGroup("profile_progress")
        var parent = profileGroup("profile_background")
        fun key(name: String) = "${part}_fx_${name}_$suffix"
        fun choice(name: String, choices: List<String>, ids: List<Int> = emptyList()) {
            val spec = LunarisBarOption(key(name), "choice", 0, choices = choices, values = ids)
            val index = if (ids.isEmpty()) editor.read(spec) else {
                val saved = editor.config.integer(key(name), 0, 0, 6)
                ids.indexOf(validateProfileNumber("fx_$name", saved)).coerceAtLeast(0)
            }
            option(parent, spec, index).title = label("fx_$name")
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
        fun selected(name: String, max: Int) =
            validateProfileNumber("fx_$name", editor.config.integer(key(name), 0, 0, max))
        val background = selected("background_style", 6)
        val outline = selected("outline_style", 6)
        val accent = 0xFF9B79FF.toInt()
        choice("background_style", listOf(
            "fx_inherit", "fx_solid", "fx_artwork_gradient",
            "fx_custom_gradient", "fx_titanium",
        ), listOf(0, 1, 3, 4, 6))
        if (background == 4) {
            tint("background_start", 0xFF375C73.toInt())
            tint("background_end", 0xFF43335F.toInt())
            toggle("background_three_colors")
            if (editor.config.enabled(key("background_three_colors"), false)) tint("background_middle", 0xFF705080.toInt())
            choice("background_gradient_type", listOf("fx_linear", "fx_radial", "fx_sweep"))
        }
        if (background in listOf(3, 4, 6)) slider("background_angle", 135, 360)
        if (background in 3..4) slider("gradient_strength", 65, 100)

        parent = outlineGroup
        if (part == "mini") {
            option(parent, LunarisBarOption(key("sync_music"), default = 0)).apply {
                title = label("fx_sync_music")
                summary = label("fx_sync_music_description")
            }
        }
        choice("outline_style", listOf(
            "fx_inherit", "fx_none", "fx_solid", "fx_gradient", "fx_titanium",
            "fx_activity_progress",
        ), listOf(0, 1, 2, 3, 4, 6))
        if (outline in 2..6) {
            slider("outline_width", (editor.config.outlineWidth * 10).toInt(), 30)
            slider("outline_opacity", 100, 100)
        }
        if (outline in 2..4) {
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
        parent = progressGroup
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

        for (layer in listOf("inner", "outer")) {
            parent = profileGroup("profile_${layer}_glow")
            val prefix = "${layer}_glow"
            toggle(prefix)
            if (!editor.config.enabled(key(prefix), false)) continue
            if (part == "capsule") {
                toggle("${prefix}_disable_music")
            }
            if (layer == "outer" && part == "mini") {
                option(parent, LunarisBarOption(key("outer_glow_target"), "choice", default = 3,
                    choices = listOf("off", "fx_glow_main_chip", "fx_glow_side_chip", "fx_glow_both_chips")))
                    .title = label("fx_outer_glow_target")
            }
            fun oldFlag(name: String) = editor.config.enabled(key("glow_$name"), false)
            fun layerFlag(name: String) = editor.config.enabled(key("${prefix}_$name"), oldFlag(name))
            fun layerToggle(name: String) = toggle("${prefix}_$name", oldFlag(name))
            layerToggle("follows_outline")
            if (!layerFlag("follows_outline")) {
                layerToggle("activity_colors")
                if (!layerFlag("activity_colors")) layerToggle("auto")
                if (!layerFlag("activity_colors") && !layerFlag("auto")) {
                    val inherited = editor.config.integer(key("glow_color"), 0, Int.MIN_VALUE, Int.MAX_VALUE)
                    val current = editor.config.integer(key("${prefix}_color"), inherited, Int.MIN_VALUE, Int.MAX_VALUE)
                    color(parent, key("${prefix}_color"), "fx_${prefix}_color",
                        current.takeIf { it != 0 } ?: accent, inherited.takeIf { it != 0 } ?: accent) {
                        changed(editor.put(key("${prefix}_color") to it))
                    }
                }
            }
            slider("${prefix}_strength", editor.config.integer(key("glow_strength"), 45, 0, 100), 100)
            slider("${prefix}_radius", editor.config.integer(key("glow_radius"), 8, 0, 24), 24)
        }

        parent = profileGroup("profile_actions")
        template(parent, "action", key("reset_effects"), "fx_reset_effects")
            .setOnPreferenceClickListener {
                showDialog(AlertDialog.Builder(requireContext())
                    .setTitle(label("fx_reset_effects"))
                    .setMessage(label("fx_reset_effects_message"))
                    .setPositiveButton(R.string.lunaris_bar_reset) { _, _ ->
                        val defaults = effectDefaults(part)
                        changed(editor.put(*defaults.map { key(it.key) to it.value }.toTypedArray()))
                    }
                    .setNegativeButton(R.string.lunaris_bar_cancel, null))
                true
            }
    }

    private fun effectDefaults(part: String): Map<String, Any> = linkedMapOf<String, Any>(
        "background_style" to 0, "background_start" to 0,
        "background_end" to 0, "background_angle" to 135,
        "gradient_strength" to 65,
        "outline_style" to 0, "outline_start" to 0, "outline_end" to 0,
        "outline_width" to (editor.config.outlineWidth * 10).toInt(),
        "outline_opacity" to 100, "outline_angle" to 135, "outline_auto" to false,
        "inner_glow" to false, "outer_glow" to false, "outer_glow_target" to 3,
        "glow_auto" to false,
        "glow_color" to 0, "glow_strength" to 45, "glow_radius" to 8,
        "progress_color" to 0, "track_color" to 0, "progress_reverse" to false,
        "progress_animate" to true, "call_pulse" to true,
        "background_three_colors" to false, "background_middle" to 0,
        "background_gradient_type" to 0, "outline_three_colors" to false,
        "outline_middle" to 0, "outline_gradient_type" to 0, "outline_animated" to false,
        "outline_speed" to 5, "glow_follows_outline" to false,
        "outline_activity_colors" to false,
        "glow_activity_colors" to false,
        "inner_glow_auto" to false, "inner_glow_activity_colors" to false,
        "inner_glow_follows_outline" to false, "inner_glow_color" to 0,
        "inner_glow_strength" to 45, "inner_glow_radius" to 8,
        "outer_glow_auto" to false, "outer_glow_activity_colors" to false,
        "outer_glow_follows_outline" to false, "outer_glow_color" to 0,
        "outer_glow_strength" to 45, "outer_glow_radius" to 8,
    ).apply {
        if (part == "mini") put("sync_music", false)
        if (part == "capsule") {
            put("inner_glow_disable_music", false)
            put("outer_glow_disable_music", false)
        }
    }

    private fun buildMediaColors() {
        val parent = colorGroup()
        val parts = buildList {
            if (!editor.isGlassGlow) add("media")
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
            "screenrecord", "flashlight", "livescore", "privacy", "screenshare",
            "weather", "weatheralert", "calendar", "steps", "recentapps")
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
        val isInfo = selectedFeature in listOf("weather", "weatheralert", "calendar", "steps")
        val shapes = buildList {
            add("mini_shape")
            if (editor.config.integer("${prefix}_right_content", 0, 0, 3) == 1) add("right_shape")
            if (!alternativeFlashlight) add("card_icon_shape")
            if (selectedFeature != "unlock") add("card_button_shape")
        }
        for (shape in shapes) option(parent, LunarisBarOption("${prefix}_$shape", "choice", choices = listOf("inherit") + lunarisBarShapeNames))
        option(parent, LunarisBarOption("${prefix}_left_content", "choice", choices = listOf("app_icon", "none")))
        option(parent, LunarisBarOption("${prefix}_right_content", "choice",
            choices = if (hasProgress) listOf("text", "app_icon", "progress", "none")
                else if (isInfo) listOf("text", "none") else listOf("text", "app_icon", "none"),
            values = if (hasProgress) emptyList() else if (isInfo) listOf(0, 3) else listOf(0, 1, 3)))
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
