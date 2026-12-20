// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.media

import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import androidx.preference.CheckBoxPreference
import androidx.preference.PreferenceCategory
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.systemui.media.controls.shared.MediaSeekBarStyle
import org.lunaris.settings.utils.PreviewPage

class MediaSeekBarSettings : SettingsPreferenceFragment() {
    private lateinit var styles: PreferenceCategory
    private var preview: MediaPlayerPreview? = null
    private var position = 84_000
    private var playing = true

    // Only allow the known System settings, even for an externally supplied bundle.
    private val setting by lazy {
        when (val key = arguments?.getString("style_setting")) {
            MediaSeekBarStyle.QS_SETTING, MediaSeekBarStyle.LOCKSCREEN_SETTING,
            MediaSeekBarStyle.ISLAND_SETTING, MediaSeekBarStyle.DYNAMIC_SETTING,
            MediaSeekBarStyle.NOW_PLAYING_SETTING, MediaSeekBarStyle.NOW_BAR_SETTING -> requireNotNull(key)
            else -> MediaSeekBarStyle.NOTIFICATION_SETTING
        }
    }

    override fun getMetricsCategory() = MetricsEvent.LUNARIS

    override fun onCreatePreferences(state: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.media_seekbar_settings)
        styles = requireNotNull(findPreference<PreferenceCategory>("seekbar_styles"))
        val labels = resources.getTextArray(R.array.media_seekbar_style_entries)
        val values = resources.getStringArray(R.array.media_seekbar_style_values)
        labels.forEachIndexed { index, label ->
            val value = values[index].toInt()
            styles.addPreference(CheckBoxPreference(requireContext()).apply {
                key = "seekbar_style_$value"
                title = label
                isPersistent = false
                widgetLayoutResource = R.layout.unlock_radio
                setOnPreferenceChangeListener { _, _ ->
                    if (!isChecked && Settings.System.putIntForUser(
                            context.contentResolver, setting, value, UserHandle.USER_CURRENT)) {
                        select(MediaSeekBarStyle.fromValue(value))
                    }
                    false
                }
            })
        }
    }

    private fun select(style: MediaSeekBarStyle) {
        for (i in 0 until styles.preferenceCount) {
            val row = styles.getPreference(i) as CheckBoxPreference
            row.isChecked = row.key == "seekbar_style_${style.value}"
        }
        preview?.select(style)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val preferences = super.onCreateView(inflater, container, state)
        val player = PlayerCard(inflater.context, PlayerSurface.DYNAMIC)
        player.render(style = 1, appearance = 1, seekbar = MediaSeekBarStyle.PLAIN)
        preview = player.player
        return LinearLayout(inflater.context).apply {
            orientation = LinearLayout.VERTICAL
            PreviewPage.attach(requireActivity(), this)
            PreviewPage.clip(preferences)
            val margin = (16 * resources.displayMetrics.density).toInt()
            addView(player, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                setMargins(margin, margin / 2, margin, resources.getDimensionPixelSize(R.dimen.preview_list_gap))
                gravity = android.view.Gravity.CENTER_HORIZONTAL
            })
            addView(preferences, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
    }

    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        requireActivity().setTitle(R.string.media_seekbar_style_title)
        listView?.apply {
            setPaddingRelative(paddingStart, 0, paddingEnd, paddingBottom)
            clipToPadding = true
            isNestedScrollingEnabled = false
            itemAnimator = null
        }
        position = state?.getInt("position", position) ?: position
        playing = state?.getBoolean("playing", playing) ?: playing
    }

    override fun onResume() {
        super.onResume()
        select(MediaSeekBarStyle.fromValue(Settings.System.getIntForUser(
            requireContext().contentResolver, setting, 0, UserHandle.USER_CURRENT)))
        preview?.resume(position, playing)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("position", preview?.position ?: position)
        outState.putBoolean("playing", preview?.playing ?: playing)
        super.onSaveInstanceState(outState)
    }

    override fun onPause() {
        preview?.let {
            it.suspendPlayback()
            position = it.position
            playing = it.playing
        }
        super.onPause()
    }

    override fun onDestroyView() {
        preview?.suspendPlayback()
        preview = null
        super.onDestroyView()
    }
}
