// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.buttons

import android.os.Bundle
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
import androidx.preference.TwoStatePreference
import androidx.preference.PreferenceCategory
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import org.lunaris.settings.utils.PhoneHeader
import org.lunaris.settings.utils.PreviewPage

class PowerMenuStyleSettings : SettingsPreferenceFragment() {
    private lateinit var animations: TwoStatePreference
    private lateinit var styles: PreferenceCategory
    private var preview: PowerMenuPreview? = null
    private var selected = 1

    override fun getMetricsCategory() = MetricsEvent.LUNARIS

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.power_menu_style_settings)
        animations = requireNotNull(findPreference<TwoStatePreference>("lunaris_power_menu_animations"))
        animations.setOnPreferenceChangeListener { _, enabled ->
            preview?.setMotionEnabled(enabled == true)
            true
        }
        styles = requireNotNull(findPreference<PreferenceCategory>("power_menu_styles"))
        val resolver = requireContext().contentResolver
        val labels = resources.getTextArray(R.array.power_menu_compose_style_entries)
        labels.forEachIndexed { index, label ->
            styles.addPreference(CheckBoxPreference(requireContext()).apply {
                key = "power_menu_style_$index"
                title = label
                isPersistent = false
                widgetLayoutResource = R.layout.unlock_radio
                setOnPreferenceChangeListener { _, _ ->
                    if (selected != index && Settings.Secure.putIntForUser(resolver,
                            "power_menu_compose_style", index, UserHandle.USER_CURRENT)) {
                        select(index, animate = true)
                    }
                    false
                }
            })
        }
    }

    private fun select(style: Int, animate: Boolean = false) {
        selected = style.takeIf { it in 0 until styles.preferenceCount } ?: 1
        preview?.showStyle(selected, animate)
        for (i in 0 until styles.preferenceCount) {
            (styles.getPreference(i) as CheckBoxPreference).isChecked = i == selected
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val preferences = super.onCreateView(inflater, container, state)
        return LinearLayout(inflater.context).apply {
            orientation = LinearLayout.VERTICAL
            PreviewPage.attach(requireActivity(), this)
            PreviewPage.clip(preferences)
            val phone = PhoneHeader(context, listView, maxScale = 1.30f)
            inflater.inflate(R.layout.unlock_phone, phone, true)
            // There is no action row here. Keep the gap outside the scaled phone.
            val shell = phone.getChildAt(0)
            shell.setPaddingRelative(shell.paddingStart, shell.paddingTop, shell.paddingEnd, 0)
            addView(phone, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                bottomMargin = resources.getDimensionPixelSize(R.dimen.preview_list_gap)
            })
            addView(preferences, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().setTitle(R.string.power_menu_compose_style_title)
        listView?.apply {
            setPaddingRelative(paddingStart, 0, paddingEnd, paddingBottom)
            clipToPadding = true
            isNestedScrollingEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            itemAnimator = null
        }
        val scene = view.requireViewById<FrameLayout>(R.id.unlock_scene)
        val player = PowerMenuPreview(scene.context)
        preview = player
        scene.addView(player, MATCH_PARENT, MATCH_PARENT)
    }

    override fun onResume() {
        super.onResume()
        select(Settings.Secure.getIntForUser(requireContext().contentResolver,
            "power_menu_compose_style", 1, UserHandle.USER_CURRENT))
        preview?.setMotionEnabled(animations.isChecked)
    }

    override fun onPause() {
        preview?.showStyle(selected, false)
        super.onPause()
    }

    override fun onDestroyView() {
        preview = null
        super.onDestroyView()
    }
}
