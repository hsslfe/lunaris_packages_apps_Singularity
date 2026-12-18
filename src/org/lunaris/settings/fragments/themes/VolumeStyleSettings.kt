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
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.google.android.material.button.MaterialButtonToggleGroup
import org.lunaris.settings.utils.PhoneHeader
import org.lunaris.settings.utils.PreviewPage
import org.lunaris.settings.utils.SystemUtils

class VolumeStyleSettings : SettingsPreferenceFragment() {
    private lateinit var styles: PreferenceCategory
    private var preview: VolumePanelPreview? = null
    private var expanded = false
    private var selected = 0
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (isResumed) refresh()
        }
    }

    override fun getMetricsCategory() = MetricsEvent.LUNARIS

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.volume_style_settings)
        expanded = savedInstanceState?.getBoolean("expanded") ?: false
        styles = requireNotNull(findPreference<PreferenceCategory>("volume_styles"))
        val resolver = requireContext().contentResolver
        resources.getTextArray(R.array.volume_dialog_type_entries).forEachIndexed { index, label ->
            styles.addPreference(CheckBoxPreference(requireContext()).apply {
                key = "volume_style_$index"
                title = label
                isPersistent = false
                widgetLayoutResource = R.layout.unlock_radio
                setOnPreferenceChangeListener { _, _ ->
                    if (selected != index && Settings.System.putIntForUser(resolver,
                            "volume_dialog_type", index, UserHandle.USER_CURRENT)) {
                        refresh()
                        SystemUtils.showSystemUiRestartDialog(requireActivity())
                    }
                    false
                }
            })
        }
        refresh()
    }

    private fun refresh() {
        val resolver = requireContext().contentResolver
        fun read(key: String, fallback: Int = 0) =
            Settings.System.getIntForUser(resolver, key, fallback, UserHandle.USER_CURRENT)
        selected = read("volume_dialog_type").takeIf { it in 0..2 } ?: 0
        for (i in 0 until styles.preferenceCount) {
            (styles.getPreference(i) as CheckBoxPreference).isChecked = i == selected
        }
        findPreference<Preference>("volume_options")?.isVisible = selected != 2
        findPreference<Preference>("compose_volume_style")?.isVisible = selected == 0
        findPreference<Preference>("compose_volume_compact_pill")?.isVisible = selected == 0
        findPreference<Preference>("show_volume_percentage")?.isVisible = selected == 1
        preview?.configure(selected, read("compose_volume_style", 2),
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
        view.requireViewById<View>(R.id.volume_preview_replay).setOnClickListener {
            player.replay()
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
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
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
