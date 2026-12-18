// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.unlock

import android.content.Context
import android.graphics.drawable.BitmapDrawable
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
import androidx.core.view.doOnLayout
import androidx.lifecycle.lifecycleScope
import androidx.preference.CheckBoxPreference
import androidx.preference.PreferenceCategory
import androidx.preference.TwoStatePreference
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.lunaris.waterripple.WaterRippleView
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lunaris.settings.screenoff.ScreenOffScene
import org.lunaris.settings.utils.PreviewPage
import kotlin.math.roundToInt

class UnlockAnimationSettings : SettingsPreferenceFragment() {
    private lateinit var ripple: TwoStatePreference
    private lateinit var highRate: TwoStatePreference
    private lateinit var fullscreen: TwoStatePreference
    private lateinit var styles: PreferenceCategory
    private var selected = 0
    private var actions: View? = null
    private var player: UnlockPreview? = null
    private var pending = true
    private var ready = false

    override fun getMetricsCategory() = MetricsEvent.LUNARIS

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.unlock_animation)
        ripple = requireNotNull(findPreference<TwoStatePreference>("enable_ripple_effect"))
        highRate = requireNotNull(findPreference<TwoStatePreference>("lockscreen_unlock_effect_hfr"))
        fullscreen = requireNotNull(findPreference<TwoStatePreference>("lockscreen_water_ripple_fullscreen"))
        styles = requireNotNull(findPreference<PreferenceCategory>("unlock_styles"))
        pending = savedInstanceState?.getBoolean("pending", true) ?: true
        val resolver = requireContext().contentResolver
        val legacy = Settings.System.getIntForUser(resolver,
            Settings.System.LOCKSCREEN_WATER_RIPPLE_ENABLED, 0, UserHandle.USER_CURRENT)
        val names = resources.getTextArray(R.array.lockscreen_unlock_animation_entries)
        selected = Settings.System.getIntForUser(resolver, Settings.System.LOCKSCREEN_UNLOCK_ANIMATION,
            if (legacy == 1) 1 else 0, UserHandle.USER_CURRENT).takeIf { it in names.indices } ?: 0
        names.forEachIndexed { index, label ->
            val option = CheckBoxPreference(requireContext()).apply {
                key = "unlock_style_$index"
                title = label
                isPersistent = false
                widgetLayoutResource = R.layout.unlock_radio
                setOnPreferenceChangeListener { _, _ ->
                    if (selected != index && Settings.System.putIntForUser(resolver,
                            Settings.System.LOCKSCREEN_UNLOCK_ANIMATION, index, UserHandle.USER_CURRENT)) {
                        selected = index
                        updateControls()
                        replay()
                    }
                    // Radio selection is committed as a group, including taps on the active row.
                    false
                }
            }
            styles.addPreference(option)
        }
        listOf(ripple, highRate, fullscreen).forEach { preference ->
            preference.setOnPreferenceClickListener {
                updateControls()
                replay()
                true
            }
        }
        updateControls()
    }

    private fun updateControls() {
        val enabled = ripple.isChecked
        actions?.visibility = if (enabled) View.VISIBLE else View.GONE
        highRate.isVisible = enabled
        fullscreen.isVisible = enabled && selected == WaterRippleView.EFFECT_WATER
        styles.isVisible = enabled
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
            val phone = PhoneHeader(context)
            inflater.inflate(R.layout.unlock_phone, phone, true)
            addView(phone, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            inflater.inflate(R.layout.unlock_actions, this, true)
            addView(preferences, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().setTitle(R.string.lockscreen_unlock_animation_title)
        listView?.apply {
            isNestedScrollingEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            itemAnimator = null
        }
        val scene = view.requireViewById<FrameLayout>(R.id.unlock_scene)
        val full = view.requireViewById<View>(R.id.unlock_full)
        actions = full.parent as View
        player = UnlockPreview(requireActivity(), viewLifecycleOwner, scene)
        full.setOnClickListener { play(true) }
        view.requireViewById<View>(R.id.unlock_replay).setOnClickListener { replay() }
        updateControls()
        val owner = viewLifecycleOwner
        scene.doOnLayout {
            val app = scene.context.applicationContext
            val w = scene.width.coerceAtLeast(1)
            val h = scene.height.coerceAtLeast(1)
            owner.lifecycleScope.launch {
                val bitmap = withContext(Dispatchers.IO) {
                    try {
                        ScreenOffScene.build(app, w, h,
                            app.getColor(android.R.color.system_accent1_600),
                            app.getColor(android.R.color.system_neutral1_900))
                    } catch (_: RuntimeException) {
                        // A live wallpaper may not be drawable into a software canvas.
                        null
                    }
                }
                if (bitmap != null) scene.background = BitmapDrawable(resources, bitmap)
                ready = true
                playPending()
            }
        }
    }

    private fun replay() {
        pending = ripple.isChecked
        if (!pending) player?.stop()
        playPending()
    }

    private fun playPending() {
        if (pending && ready && isResumed) {
            pending = false
            play(false)
        }
    }

    private fun play(full: Boolean) {
        if (!ripple.isChecked || !isResumed) return
        pending = false
        player?.play(full, selected, highRate.isChecked, fullscreen.isChecked)
    }

    override fun onResume() {
        super.onResume()
        playPending()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("pending", pending)
    }

    override fun onPause() {
        player?.stop()
        super.onPause()
    }

    override fun onDestroyView() {
        player?.stop()
        player = null
        actions = null
        ready = false
        super.onDestroyView()
    }

    // Scale the whole shell, leaving the controls and scrolling viewport at native size.
    private class PhoneHeader(context: Context) : FrameLayout(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            val height = measuredHeight.coerceAtLeast(1)
            val scale = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) 1f
                else minOf(1f, MeasureSpec.getSize(heightMeasureSpec) * .49f / height)
            getChildAt(0).apply {
                pivotY = 0f
                scaleX = scale
                scaleY = scale
            }
            setMeasuredDimension(measuredWidth, (height * scale).roundToInt())
        }
    }
}
