// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.themes

import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.preference.CheckBoxPreference
import android.widget.Button
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.TwoStatePreference
import com.android.settingslib.widget.LayoutPreference
import androidx.preference.PreferenceCategory
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.google.android.material.button.MaterialButtonToggleGroup
import org.lunaris.settings.utils.PhoneHeader
import org.lunaris.settings.utils.PreviewPage
import org.lunaris.settings.utils.SystemUtils

class VolumeStyleSettings : SettingsPreferenceFragment() {
    private lateinit var animations: TwoStatePreference
    private lateinit var styles: PreferenceCategory
    private var preview: VolumePanelPreview? = null
    private var expanded = false
    private val draft = Bundle()
    private lateinit var applyButton: Button
    private val options = listOf("compose_volume_style", "compose_volume_compact_pill",
        "show_volume_percentage")
    private val typeKey = "volume_dialog_type"

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (isResumed) refresh()
        }
    }

    override fun getMetricsCategory() = MetricsEvent.LUNARIS

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.volume_style_settings)
        expanded = savedInstanceState?.getBoolean("expanded") ?: false
        animations = requireNotNull(findPreference<TwoStatePreference>("lunaris_volume_panel_animations"))
        animations.setOnPreferenceChangeListener { _, enabled ->
            preview?.setMotionEnabled(enabled == true)
            true
        }
        styles = requireNotNull(findPreference<PreferenceCategory>("volume_styles"))
        savedInstanceState?.getBundle("draft")?.let { draft.putAll(it) }
        applyButton = requireNotNull(findPreference<LayoutPreference>("volume_apply"))
            .findViewById<Button>(R.id.volume_apply_button)!!
        applyButton.setOnClickListener { applyChanges() }
        for (key in options) {
            requireNotNull(findPreference<Preference>(key)).setOnPreferenceChangeListener { _, value ->
                val next = if (value is Boolean) (if (value) 1 else 0) else value.toString().toInt()
                select(key, next)
                false
            }
        }
        resources.getTextArray(R.array.volume_dialog_type_entries).forEachIndexed { index, label ->
            styles.addPreference(CheckBoxPreference(requireContext()).apply {
                key = "volume_style_$index"
                title = label
                isPersistent = false
                widgetLayoutResource = R.layout.unlock_radio
                setOnPreferenceChangeListener { _, _ ->
                    select(typeKey, index)
                    false
                }
            })
        }
        refresh()
    }

    private fun current(key: String): Int = Settings.System.getIntForUser(
        requireContext().contentResolver, key, if (key == "compose_volume_style") 2 else 0,
        UserHandle.USER_CURRENT)

    private fun select(key: String, value: Int) {
        if (value == current(key)) draft.remove(key) else draft.putInt(key, value)
        refresh()
        preview?.setMotionEnabled(animations.isChecked)
    }

    private fun applyChanges() {
        val resolver = requireContext().contentResolver
        var restart = false
        // Write the panel options before making the new panel active.
        for (key in options + typeKey) {
            if (!draft.containsKey(key)) continue
            val value = draft.getInt(key)
            if (value != current(key)) {
                if (!Settings.System.putIntForUser(resolver, key, value, UserHandle.USER_CURRENT)) break
                restart = key == typeKey
            }
            draft.remove(key)
        }
        refresh()
        if (restart) SystemUtils.showSystemUiRestartDialog(requireActivity())
    }

    private fun refresh() {
        fun read(key: String) = draft.getInt(key, current(key))
        val selected = read(typeKey).takeIf { it in 0..2 } ?: 0
        findPreference<ListPreference>("compose_volume_style")?.value =
            read("compose_volume_style").toString()
        for (key in options.drop(1)) {
            findPreference<TwoStatePreference>(key)?.isChecked = read(key) != 0
        }
        val pending = draft.keySet().any { read(it) != current(it) }
        applyButton.isEnabled = pending
        applyButton.setText(if (pending) R.string.charging_apply else R.string.charging_applied)
        for (i in 0 until styles.preferenceCount) {
            (styles.getPreference(i) as CheckBoxPreference).isChecked = i == selected
        }
        findPreference<Preference>("volume_options")?.isVisible = selected != 2
        findPreference<Preference>("compose_volume_style")?.isVisible = selected == 0
        findPreference<Preference>("compose_volume_compact_pill")?.isVisible = selected == 0
        findPreference<Preference>("show_volume_percentage")?.isVisible = selected == 1
        preview?.configure(selected, read("compose_volume_style"),
            read("compose_volume_compact_pill") != 0, read("show_volume_percentage") != 0, expanded)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val preferences = super.onCreateView(inflater, container, state)
        return LinearLayout(inflater.context).apply {
            orientation = LinearLayout.VERTICAL
            PreviewPage.attach(requireActivity(), this)
            PreviewPage.clip(preferences)
            val phone = PhoneHeader(context)
            inflater.inflate(R.layout.unlock_phone, phone, true)
            addView(phone, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            inflater.inflate(R.layout.volume_preview_controls, this, true)
            addView(preferences, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().setTitle(R.string.volume_dialog_type_title)
        listView?.apply {
            setPaddingRelative(paddingStart, 0, paddingEnd, paddingBottom)
            clipToPadding = true
            isNestedScrollingEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            itemAnimator = null
        }
        val scene = view.requireViewById<FrameLayout>(R.id.unlock_scene)
        val player = VolumePanelPreview(scene.context)
        preview = player
        scene.addView(player, MATCH_PARENT, MATCH_PARENT)
        val group = view.requireViewById<MaterialButtonToggleGroup>(R.id.volume_preview_mode)
        group.check(if (expanded) R.id.volume_preview_expanded else R.id.volume_preview_normal)
        group.addOnButtonCheckedListener { _, id, checked ->
            if (checked) {
                expanded = id == R.id.volume_preview_expanded
                player.switchMode(expanded)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val resolver = requireContext().contentResolver
        for (key in listOf("volume_dialog_type", "compose_volume_style",
                "compose_volume_compact_pill", "show_volume_percentage",
                Settings.System.VOLUME_SLIDER_GRADIENT, Settings.System.CUSTOM_GRADIENT_COLOR_MODE,
                Settings.System.CUSTOM_GRADIENT_START_COLOR, Settings.System.CUSTOM_GRADIENT_END_COLOR)) {
            resolver.registerContentObserver(Settings.System.getUriFor(key), false, observer,
                UserHandle.USER_CURRENT)
        }
        refresh()
        preview?.setMotionEnabled(animations.isChecked)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBundle("draft", Bundle(draft))
        outState.putBoolean("expanded", expanded)
    }

    override fun onPause() {
        requireContext().contentResolver.unregisterContentObserver(observer)
        preview?.stop()
        super.onPause()
    }

    override fun onDestroyView() {
        preview = null
        super.onDestroyView()
    }
}
