/*
 * SPDX-FileCopyrightText: DerpFest AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.fragments.themes

import android.content.Context
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import androidx.preference.Preference
import com.android.internal.graphics.EdgeLightRenderer
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable

@SearchIndexable
class EdgeLightSettings : SettingsPreferenceFragment() {
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { updateControls() }
    }

    override fun onViewCreated(view: android.view.View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        org.lunaris.settings.fragments.preview.PreviewPanel.install(this, "edge_light_style") {
            updateControls()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        migrateTriggerSettings()
        addPreferencesFromResource(R.xml.edge_light_settings)
        updateControls()
    }

    // Migrate only absent keys so existing users keep their trigger and pulse count.
    private fun migrateTriggerSettings() {
        val resolver = requireContext().contentResolver
        val user = UserHandle.USER_CURRENT
        fun read(key: String, fallback: Int) = Settings.System.getIntForUser(resolver, key, fallback, user)
        fun seed(key: String, value: Int) {
            if (Settings.System.getStringForUser(resolver, key, user) == null) {
                Settings.System.putIntForUser(resolver, key, value, user)
            }
        }
        val unlockOnly = read("edge_light_display_mode", 0) != 0 &&
            read("edge_light_trigger_unlock_only", 0) == 1
        val count = read("edge_light_pulse_count", 3).coerceIn(1, 5)
        seed("edge_light_trigger_unlock", 1)
        seed("edge_light_trigger_call", 0)
        seed("edge_light_trigger_notification", if (unlockOnly) 0 else 1)
        for (event in listOf("unlock", "call", "notification")) {
            seed("edge_light_${event}_pulse_count", count)
        }
    }

    override fun onResume() {
        super.onResume()
        WATCHED_KEYS.forEach {
            requireContext().contentResolver.registerContentObserver(
                Settings.System.getUriFor(it), false, observer, UserHandle.USER_ALL,
            )
        }
        updateControls()
    }

    override fun onPause() {
        requireContext().contentResolver.unregisterContentObserver(observer)
        super.onPause()
    }

    private fun updateControls() {
        fun option(key: String) = findPreference<androidx.preference.ListPreference>(key)?.value
        val style = EdgeLightRenderer.normalizeStyle(option("edge_light_style") ?: "default")
        val design = EdgeLightRenderer.isDesign(style)
        val mode = option("edge_light_color_mode")
        val effect = EdgeLightRenderer.normalizeEffect(option("edge_light_animation_effect") ?: "none")
        fun show(key: String, visible: Boolean) {
            findPreference<Preference>(key)?.isVisible = visible
        }
        show("edge_light_stroke_width", EdgeLightRenderer.usesStrokeWidth(style))
        show("edge_light_side", style == "default")
        show("edge_light_animation_effect", !design)
        show("edge_light_animation_speed", design || effect != "none" || mode == "rainbow")
        show("edge_light_animation_direction", design)
        show("edge_light_design_length", design && style in LENGTH_STYLES)
        show("edge_light_design_size", design && style in SIZE_STYLES)
        show("edge_light_design_density", design && style != "side_lights")
        show("edge_light_custom_color", mode == "custom")

    }

    override fun getMetricsCategory(): Int = MetricsEvent.LUNARIS

    companion object {
        @JvmField val TAG = "EdgeLightSettings"
        private val WATCHED_KEYS = arrayOf(
            "edge_light_style", "edge_light_color_mode", "edge_light_display_mode",
            "edge_light_animation_effect",
        )
        private val LENGTH_STYLES = setOf(
            "chase_around", "mirror_rain", "corner_out", "fire_dance", "side_ripples",
            "flat_ripples", "flat_streaks", "side_streaks", "waves_around", "lights_around",
            "side_lights", "snow_particles", "bubble_particles", "dot_particles",
        )
        private val SIZE_STYLES = setOf(
            "fire_dance", "flat_bars", "side_bars", "bars_around", "flat_flutter",
            "side_flutter", "flat_waves", "side_waves", "waves_around", "strings_around",
            "side_braids", "side_lights", "serial_lights", "serials_around", "snow_particles",
            "bubble_particles", "dot_particles",
        )
        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER: BaseSearchIndexProvider =
            object : BaseSearchIndexProvider(R.xml.edge_light_settings) {
                override fun getNonIndexableKeys(context: Context): List<String> =
                    super.getNonIndexableKeys(context)
            }
    }
}
