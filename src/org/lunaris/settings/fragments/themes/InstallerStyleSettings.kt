// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.themes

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
import androidx.core.view.doOnPreDraw
import androidx.preference.CheckBoxPreference
import androidx.preference.PreferenceCategory
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import org.lunaris.settings.utils.PhoneHeader
import org.lunaris.settings.utils.PreviewPage

class InstallerStyleSettings : SettingsPreferenceFragment() {
    private lateinit var styles: PreferenceCategory
    private var preview: InstallerPreview? = null
    private var pending = true
    private var selected = 1

    override fun getMetricsCategory() = MetricsEvent.LUNARIS

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.installer_style_settings)
        styles = requireNotNull(findPreference<PreferenceCategory>("installer_styles"))
        pending = savedInstanceState?.getBoolean("pending", true) ?: true
        val resolver = requireContext().contentResolver
        val labels = resources.getTextArray(R.array.package_installer_style_entries)
        labels.forEachIndexed { index, label ->
            styles.addPreference(CheckBoxPreference(requireContext()).apply {
                key = "installer_style_$index"
                title = label
                isPersistent = false
                widgetLayoutResource = R.layout.unlock_radio
                setOnPreferenceChangeListener { _, _ ->
                    if (selected != index && Settings.Secure.putIntForUser(resolver,
                            "package_installer_style", index, UserHandle.USER_CURRENT)) {
                        select(index)
                        replay()
                    }
                    false
                }
            })
        }
    }

    private fun select(style: Int) {
        selected = style.takeIf { it in 0 until styles.preferenceCount } ?: 1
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
            val phone = PhoneHeader(context, listView, maxScale = 1.32f)
            inflater.inflate(R.layout.unlock_phone, phone, true)
            addView(phone, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            inflater.inflate(R.layout.system_animation_replay, this, true)
            addView(preferences, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().setTitle(R.string.package_installer_style_title)
        listView?.apply {
            setPaddingRelative(paddingStart, 0, paddingEnd, paddingBottom)
            clipToPadding = true
            isNestedScrollingEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            itemAnimator = null
        }
        val scene = view.requireViewById<FrameLayout>(R.id.unlock_scene)
        val player = InstallerPreview(scene.context)
        preview = player
        scene.addView(player, MATCH_PARENT, MATCH_PARENT)
        view.requireViewById<View>(R.id.unlock_replay).setOnClickListener { replay() }
    }

    private fun replay() {
        val player = preview ?: return
        if (!isResumed || !player.isLaidOut) return
        pending = false
        player.play(selected)
    }

    override fun onResume() {
        super.onResume()
        select(Settings.Secure.getIntForUser(requireContext().contentResolver,
            "package_installer_style", 1, UserHandle.USER_CURRENT))
        val player = preview ?: return
        player.prepare(selected, pending)
        if (!pending) return
        // Present the initial scene before starting the clock. A tap can consume pending first.
        player.doOnPreDraw {
            player.postOnAnimation {
                if (pending && preview === player && player.isShown) replay()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("pending", pending)
    }

    override fun onPause() {
        preview?.stop()
        super.onPause()
    }

    override fun onDestroyView() {
        preview = null
        super.onDestroyView()
    }
}
