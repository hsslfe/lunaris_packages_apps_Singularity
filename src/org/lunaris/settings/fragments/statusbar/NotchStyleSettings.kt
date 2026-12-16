/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.fragments.statusbar

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.GridView
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.TwoStatePreference
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.internal.widget.NotchStyleView
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import org.json.JSONObject
import org.lunaris.settings.preferences.CustomSeekBarPreference
import org.lunaris.settings.utils.FixedAppearancePreview
import org.lunaris.settings.utils.toArgb

class NotchStyleSettings : SettingsPreferenceFragment() {
    private val dock = FixedAppearancePreview()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var config: JSONObject
    private lateinit var designs: Array<String>
    private var picker: AlertDialog? = null
    private val switches = mapOf(
        "enabled" to false,
        "camera_ring" to true,
        "shuffle" to false,
        "lock" to true,
        "separate" to false,
        "glow" to false,
        "keyguard" to true,
        "home" to true,
        "apps" to true,
        "shade" to false,
        "fullscreen" to false,
        "landscape" to false,
        "dynamic" to true,
        "ring" to true,
        "island" to true,
        "camera" to true,
    )
    private val sliders = mapOf(
        "size" to 100,
        "width" to 100,
        "height" to 100,
        "x" to 0,
        "y" to 0,
        "opacity" to 100,
        "intensity" to 55,
        "radius" to 8,
        "speed" to 100,
    )
    private val colors = mapOf("custom" to 0xff65daca.toInt(), "night" to 0xff65daca.toInt(),
        "end" to 0xff7faaff.toInt())
    private val save = Runnable {
        Settings.Secure.putString(requireContext().contentResolver, NotchStyleView.KEY,
            config.toString())
    }

    private fun row(name: String) = findPreference<Preference>("notch_" + name)!!
    private fun enabled(name: String) = config.optBoolean(name, switches.getValue(name))
    private fun selected() = config.optInt("style", 29)
        .coerceIn(NotchStyleView.FIRST, NotchStyleView.LAST)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.notch_style)
        config = NotchStyleView.parse(Settings.Secure.getString(requireContext().contentResolver,
            NotchStyleView.KEY))
        // Earlier builds used the island switch for both bars.
        if (!config.has("dynamic")) config.put("dynamic", config.optBoolean("island", true))
        designs = resources.getStringArray(R.array.lunaris_notch_designs)
        switches.forEach { (key, _) ->
            val pref = row(key) as TwoStatePreference
            pref.isChecked = enabled(key)
            listen(pref, key)
        }
        sliders.forEach { (key, default) ->
            val pref = row(key) as CustomSeekBarPreference
            pref.setValue(config.optInt(key, default))
            listen(pref, key)
        }
        for (key in listOf("color", "direction", "animation")) {
            val pref = row(key) as ListPreference
            pref.setValueIndex(config.optInt(key).coerceIn(0, pref.entries.lastIndex))
            pref.summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
            listen(pref, key)
        }
        colors.keys.forEach { key ->
            row(key).setOnPreferenceClickListener {
                val dialog = CutoutProgressColorPickerDialogFragment.newInstance(
                    it.title.toString(), hex(key), key)
                bindColor(dialog, key)
                dialog.show(parentFragmentManager, CutoutProgressColorPickerDialogFragment.TAG)
                true
            }
        }
        row("style").setOnPreferenceClickListener { showDesigns(); true }
        row("reset").setOnPreferenceClickListener {
            for (key in listOf("size", "width", "height", "x", "y")) {
                config.remove(key)
                (row(key) as CustomSeekBarPreference).setValue(sliders.getValue(key))
            }
            config.put("lock", true)
            (row("lock") as TwoStatePreference).isChecked = true
            changed()
            true
        }
        refresh()
    }

    private fun listen(pref: Preference, key: String) {
        pref.setOnPreferenceChangeListener { _, value ->
            config.put(key, if (value is String) value.toInt() else value)
            changed(pref is CustomSeekBarPreference)
            true
        }
    }

    private fun changed(dragging: Boolean = false) {
        main.removeCallbacks(save)
        if (dragging) main.postDelayed(save, 90) else save.run()
        if (!dragging) refresh()
        dock.refresh()
    }

    private fun refresh() {
        val on = enabled("enabled")
        for (category in listOf("art", "geometry", "colors", "motion", "visibility")) {
            row(category).isVisible = on
        }
        row("style").summary = designs[selected() - NotchStyleView.FIRST]
        row("width").isVisible = !enabled("lock")
        row("height").isVisible = !enabled("lock")
        val custom = config.optInt("color") in 2..3
        val gradient = config.optInt("color") == 3
        row("custom").isVisible = custom
        row("custom").setTitle(if (enabled("separate")) R.string.lunaris_notch_light
            else R.string.lunaris_notch_custom)
        row("separate").isVisible = custom
        row("night").isVisible = custom && enabled("separate")
        row("end").isVisible = gradient
        row("direction").isVisible = gradient
        row("radius").isVisible = enabled("glow")
        row("intensity").isVisible = enabled("glow")
        row("speed").isVisible = config.optInt("animation") != 0
        colors.keys.forEach { row(it).summary = "#" + hex(it) }
    }

    private fun hex(key: String) = String.format("%06X",
        config.optInt(key, colors.getValue(key)) and 0xffffff)

    private fun bindColor(dialog: CutoutProgressColorPickerDialogFragment, key: String) {
        dialog.setOnColorSelectedListener {
            config.put(key, it.toArgb())
            changed()
        }
    }

    override fun onResume() {
        super.onResume()
        val dialog = parentFragmentManager.findFragmentByTag(
            CutoutProgressColorPickerDialogFragment.TAG) as? CutoutProgressColorPickerDialogFragment
        dialog?.settingKey?.let { key -> if (key in colors) bindColor(dialog, key) }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val wm = requireContext().getSystemService(WindowManager::class.java)!!
        val hole = wm.maximumWindowMetrics.windowInsets.displayCutout?.boundingRects
            ?.minByOrNull { it.width() * it.height() }
        val density = resources.displayMetrics.density
        val radius = hole?.let { minOf(it.width(), it.height()) / (2f * density) } ?: 8f
        if (hole == null) row("enabled").summary = getString(R.string.lunaris_notch_incompatible)
        dock.attach(view)
        dock.set(R.layout.notch_preview) { content ->
            val preview = content as NotchStyleView
            preview.setAnchor(radius, 0f)
            preview.apply(config, selected(), Color.WHITE)
        }
    }

    private fun showDesigns() {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val gap = (8 * d).toInt()
        val showCameraRing = enabled("camera_ring")
        val list = GridView(ctx).apply {
            numColumns = 3
            horizontalSpacing = gap
            verticalSpacing = gap
            setPadding(gap * 2, gap, gap * 2, gap)
            clipToPadding = true
            org.lunaris.settings.utils.PreviewPage.clip(this)
        }
        list.adapter = object : BaseAdapter() {
            override fun getCount() = designs.size
            override fun getItem(position: Int) = designs[position]
            override fun getItemId(position: Int) = (position + NotchStyleView.FIRST).toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val item = convertView as? NotchStyleView ?: NotchStyleView(ctx)
                val id = getItemId(position).toInt()
                item.layoutParams = android.widget.AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, (64*d).toInt())
                item.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                item.contentDescription = getItem(position)
                item.isActivated = id == selected()
                item.background = GradientDrawable().apply {
                    cornerRadius = 14*d
                    setColor(0xff15171a.toInt())
                    if (id == selected()) setStroke((2*d).toInt(),
                        ctx.getColor(android.R.color.system_accent1_200))
                }
                item.thumbnail(id, showCameraRing)
                return item
            }
        }
        list.setOnItemClickListener { _, _, _, id ->
            config.put("style", id.toInt())
            changed()
            picker?.dismiss()
        }
        picker = AlertDialog.Builder(ctx).setTitle(R.string.lunaris_notch_style)
            .setView(android.widget.FrameLayout(ctx).apply {
                setPadding(0, gap, 0, gap)
                addView(list, ViewGroup.LayoutParams(-1, -1))
            }).setNegativeButton(android.R.string.cancel, null).show()
        list.setSelection(selected() - NotchStyleView.FIRST)
    }

    override fun onPause() {
        if (main.hasCallbacks(save)) {
            main.removeCallbacks(save)
            save.run()
        }
        super.onPause()
    }

    override fun onDestroyView() {
        picker?.dismiss()
        picker = null
        dock.detach()
        super.onDestroyView()
    }

    override fun getMetricsCategory(): Int = MetricsEvent.LUNARIS
}
