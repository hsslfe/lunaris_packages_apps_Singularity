// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.preview

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceDataStore
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.TwoStatePreference
import com.android.settings.R
import org.lunaris.settings.fragments.themes.EdgeLightPreviewView
import org.lunaris.settings.preferences.CustomSeekBarPreference
import org.lunaris.settings.preferences.colorpicker.ColorPickerPreference

/** Keep the preview outside the recycler so it cannot scroll away or be rebound. */
object PreviewPanel {
    @JvmStatic
    fun install(host: PreferenceFragmentCompat, key: String, changed: Runnable? = null) {
        val list = host.listView
        val parent = list.parent as? ViewGroup ?: return
        val context = list.context
        val index = parent.indexOfChild(list)
        val layout = list.layoutParams
        val group = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = true
        }
        val edge = key == "edge_light_style"
        val sample = if (edge) null else EffectView(context, key)
        val screen = host.preferenceScreen ?: return
        val style = screen.findPreference<ListPreference>(key) ?: return
        val dp = context.resources.displayMetrics.density
        val height = minOf((168*dp).toInt(), context.resources.displayMetrics.heightPixels/5)
        val header = sample ?: host.layoutInflater.inflate(R.layout.edge_light_preview, group, false)
        val edgeView = if (edge) header.findViewById<EdgeLightPreviewView>(R.id.edge_light_preview) else null
        group.addView(header, -1, if (edge) -2 else height)
        parent.removeView(list)
        list.clipChildren = true
        list.clipToPadding = true
        group.addView(list, -1, 0)
        (list.layoutParams as LinearLayout.LayoutParams).weight = 1f
        val applyButton = Button(context).apply {
            setText(R.string.apply)
            isEnabled = false
            isAllCaps = false
            minHeight = (48*dp).toInt()
        }
        group.addView(applyButton, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins((16*dp).toInt(), 0, (16*dp).toInt(), (6*dp).toInt())
        })
        parent.addView(group, index, layout)

        val stores = mutableMapOf<Preference, PreferenceDataStore>()
        val saved = mutableMapOf<String, Any>()
        val values = mutableMapOf<String, Any>()
        val actions = setOf("screenshot","airplane","users","lockdown","emergency","devicecontrols","onthego")
        val switches = mutableListOf<TwoStatePreference>()
        val listeners = mutableMapOf<Preference, Preference.OnPreferenceChangeListener?>()
        val clickListeners = mutableMapOf<Preference, Preference.OnPreferenceClickListener?>()
        val persistent = mutableMapOf<Preference, Boolean>()
        var restoring = false
        fun redraw(last: String? = null) {
            if (restoring) return
            applyButton.isEnabled = values != saved
            val state = values.toMutableMap()
            switches.forEach { state[it.key] = it.isChecked }
            state["actions"] = switches.count { it.isChecked && it.key in actions && it.isVisible }
            sample?.update(style.findIndexOfValue(values[key]?.toString()), state)
            edgeView?.preview(state, last)
            changed?.run()
        }

        // Preserve the real stores and the fragment's validation and dependency callbacks.
        // Only visual settings are staged. Master switches and feature triggers stay live.
        fun bind(p: Preference) {
            if (p is PreferenceGroup) {
                for (i in 0 until p.preferenceCount) bind(p.getPreference(i))
                return
            }
            val name = p.key ?: return
            if (p is TwoStatePreference && (name in actions ||
                    name == "pulse_rounded_bars" || name == "lunaris_heads_up_drop_exit")) {
                switches.add(p)
                saved[name] = p.isChecked
                values[name] = p.isChecked
                if (p is PreviewSwitch) {
                    p.setEditing(true)
                } else {
                    // The power menu normally persists through onPreferenceTreeClick.
                    persistent[p] = p.isPersistent
                    p.isPersistent = false
                    clickListeners[p] = p.onPreferenceClickListener
                    p.setOnPreferenceClickListener { true }
                }
                val previous = p.onPreferenceChangeListener
                listeners[p] = previous
                p.setOnPreferenceChangeListener { pref, value ->
                    val accepted = previous?.onPreferenceChange(pref, value) ?: true
                    if (accepted) {
                        values[name] = value
                        group.post { if (group.isAttachedToWindow) redraw() }
                    }
                    accepted
                }
                return
            }
            if (name in setOf("pulse_bass_haptics", "pulse_capture_mode","edge_light_display_mode",
                    "heads_up_liquid_island_timeout")) return
            val backing = p.preferenceDataStore ?: return
            val initial: Any = when (p) {
                is ListPreference -> p.value ?: return
                is CustomSeekBarPreference -> {
                    p.setUpdatesContinuously(true)
                    p.value
                }
                is ColorPickerPreference -> backing.getInt(name, android.graphics.Color.WHITE)
                else -> return
            }
            stores[p] = backing
            saved[name] = initial
            values[name] = initial
            p.preferenceDataStore = object : PreferenceDataStore() {
                override fun getInt(k: String, fallback: Int) = values[k] as? Int ?: fallback
                override fun getString(k: String, fallback: String?) = values[k] as? String ?: fallback
                override fun putInt(k: String, v: Int) { values[k] = v; redraw(k) }
                override fun putString(k: String, v: String?) {
                    if (v != null) { values[k] = v; redraw(k) }
                }
            }
        }
        bind(screen)
        applyButton.setOnClickListener {
            stores.forEach { (pref, store) ->
                val name = pref.key
                val value = values[name]
                if (value != saved[name]) {
                    when (value) {
                        is Int -> store.putInt(name, value)
                        is String -> store.putString(name, value)
                    }
                }
            }
            switches.forEach { pref ->
                if (values[pref.key] != saved[pref.key]) {
                    if (pref is PreviewSwitch) pref.commitSelection()
                    else host.onPreferenceTreeClick(pref)
                }
            }
            saved.putAll(values)
            redraw()
        }
        host.viewLifecycleOwner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                header.visibility = View.VISIBLE
                sample?.pause(false)
                redraw()
            }
            override fun onPause(owner: LifecycleOwner) {
                sample?.pause(true)
                header.visibility = View.INVISIBLE
            }
            override fun onDestroy(owner: LifecycleOwner) {
                restoring = true
                switches.forEach { pref ->
                    if (values[pref.key] != saved[pref.key]) pref.isChecked = saved[pref.key] as Boolean
                    if (pref is PreviewSwitch) pref.setEditing(false)
                }
                persistent.forEach { (p, wasPersistent) -> p.isPersistent = wasPersistent }
                clickListeners.forEach { (p, l) -> p.onPreferenceClickListener = l }
                listeners.forEach { (p, l) -> p.onPreferenceChangeListener = l }
                stores.forEach { (p, store) ->
                    val old = saved[p.key]
                    if (old != values[p.key]) {
                        when (p) {
                            is ListPreference -> p.value = old as String
                            is CustomSeekBarPreference -> p.setValue(old as Int)
                            is ColorPickerPreference -> p.setNewPreviewColor(old as Int)
                        }
                    }
                    p.preferenceDataStore = store
                }
            }
        })
    }
}
