// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.media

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
import androidx.preference.PreferenceCategory
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import org.lunaris.settings.utils.PreviewPage

class MediaPlayerSettings : SettingsPreferenceFragment() {
    private val surface by lazy {
        PlayerSurface.entries.firstOrNull { it.prefix == arguments?.getString("player_surface") }
            ?: PlayerSurface.DYNAMIC
    }
    private val rows = mutableMapOf<String, MutableMap<Int, CheckBoxPreference>>()
    private var card: PlayerCard? = null
    private var position = 84_000
    private var playing = true
    private val refreshCard = Runnable { if (isResumed) refresh() }
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scheduleRefresh()
        }
    }

    override fun getMetricsCategory() = MetricsEvent.LUNARIS

    override fun onCreatePreferences(state: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.lunaris_media_player)
        addOptions("player_styles", surface.styleKey, surface.entries, surface.values)
        addOptions("player_backgrounds", surface.appearanceKey,
            R.array.media_player_appearance_entries, R.array.media_player_appearance_values)
    }

    private fun addOptions(group: String, setting: String, labels: Int, values: Int) {
        val category = requireNotNull(findPreference<PreferenceCategory>(group))
        val ids = resources.getStringArray(values)
        val options = mutableMapOf<Int, CheckBoxPreference>()
        rows[setting] = options
        resources.getTextArray(labels).forEachIndexed { index, label ->
            val value = ids[index].toInt()
            val row = CheckBoxPreference(requireContext()).apply {
                key = "${setting}_$value"
                title = label
                isPersistent = false
                widgetLayoutResource = R.layout.unlock_radio
                setOnPreferenceChangeListener { _, _ ->
                    if (!isChecked && Settings.System.putIntForUser(context.contentResolver,
                            setting, value, UserHandle.USER_CURRENT)) scheduleRefresh()
                    false
                }
            }
            options[value] = row
            category.addPreference(row)
        }
    }

    // Local choices and provider notifications often describe the same update.
    private fun scheduleRefresh() {
        val root = view ?: return
        if (!isResumed) return
        root.removeCallbacks(refreshCard)
        root.postOnAnimation(refreshCard)
    }

    private fun refresh() {
        val context = requireContext()
        val style = surface.style(context)
        val appearance = surface.appearance(context)
        rows.forEach { (key, options) ->
            val current = if (key == surface.styleKey) style else appearance
            options.forEach { (id, row) -> row.isChecked = id == current }
        }
        card?.render(style, appearance, surface.seekbar(context))
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val preferences = super.onCreateView(inflater, container, state)
        val player = PlayerCard(inflater.context, surface)
        card = player
        return LinearLayout(inflater.context).apply {
            orientation = LinearLayout.VERTICAL
            PreviewPage.attach(requireActivity(), this)
            val viewport = FrameLayout(context).apply {
                PreviewPage.clip(this)
                addView(preferences, MATCH_PARENT, MATCH_PARENT)
            }
            val margin = (16 * resources.displayMetrics.density).toInt()
            addView(player, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                setMargins(margin, margin / 2, margin,
                    resources.getDimensionPixelSize(R.dimen.preview_list_gap))
            })
            addView(viewport, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
    }

    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        requireActivity().setTitle(R.string.lunaris_media_player_title)
        listView?.apply {
            setPaddingRelative(paddingStart, 0, paddingEnd, paddingBottom)
            clipToPadding = true
            isNestedScrollingEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            itemAnimator = null
        }
        position = state?.getInt("position", position) ?: position
        playing = state?.getBoolean("playing", playing) ?: playing
    }

    override fun onResume() {
        super.onResume()
        val resolver = requireContext().contentResolver
        for (key in listOf(surface.styleKey, surface.appearanceKey, surface.seekbarKey)) {
            resolver.registerContentObserver(Settings.System.getUriFor(key), false,
                observer, UserHandle.USER_CURRENT)
        }
        resolver.registerContentObserver(Settings.Secure.getUriFor(surface.animationKey),
            false, observer, UserHandle.USER_CURRENT)
        refresh()
        card?.player?.resume(position, playing)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("position", card?.player?.position ?: position)
        outState.putBoolean("playing", card?.player?.playing ?: playing)
        super.onSaveInstanceState(outState)
    }

    override fun onPause() {
        view?.removeCallbacks(refreshCard)
        requireContext().contentResolver.unregisterContentObserver(observer)
        card?.player?.let {
            it.suspendPlayback()
            position = it.position
            playing = it.playing
        }
        super.onPause()
    }

    override fun onDestroyView() {
        card = null
        super.onDestroyView()
    }
}
