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
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.recyclerview.widget.RecyclerView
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
import com.google.android.material.tabs.TabLayout
import org.json.JSONObject
import org.lunaris.settings.preferences.CustomSeekBarPreference
import org.lunaris.settings.utils.FixedAppearancePreview
import org.lunaris.settings.utils.toArgb

class NotchStyleSettings : SettingsPreferenceFragment() {
    private val dock = FixedAppearancePreview()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var settings: JSONObject
    private var lockTab = false
    private val followsHome get() = settings.optBoolean("followHome", true)
    private val config: JSONObject
        get() = if (lockTab && !followsHome) settings.getJSONObject("lockProfile") else settings
    private lateinit var designs: Array<String>
    private var picker: AlertDialog? = null
    private val switches = mapOf(
        "enabled" to false,
        "camera_ring" to true,
        "shuffle" to false,
        "lock" to true,
        "separate" to false,
        "glow" to false,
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
    private var previewPending = false
    private val previewFrame = Runnable {
        previewPending = false
        dock.refresh()
    }

    private fun refreshPreview() {
        if (previewPending) view?.removeCallbacks(previewFrame)
        previewFrame.run()
    }

    private val save = Runnable {
        Settings.Secure.putString(requireContext().contentResolver, NotchStyleView.KEY,
            settings.toString())
    }

    private fun row(name: String) = findPreference<Preference>("notch_" + name)!!
    private fun enabled(name: String) = config.optBoolean(name, switches.getValue(name))
    private fun selected() = config.optInt("style", 29)
        .coerceIn(NotchStyleView.FIRST, NotchStyleView.LAST)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.notch_style)
        lockTab = savedInstanceState?.getBoolean("lockTab") == true
        settings = NotchStyleView.parse(Settings.Secure.getString(requireContext().contentResolver,
            NotchStyleView.KEY))
        // Earlier builds used the island switch for both bars.
        if (!settings.has("dynamic")) settings.put("dynamic", settings.optBoolean("island", true))
        // Preserve the old opt-out as an independent, disabled lock screen.
        if (!settings.has("followHome") && !settings.optBoolean("keyguard", true)) {
            settings.put("followHome", false)
            settings.put("lockProfile", copyHome().put("enabled", false))
        }
        if (!followsHome && settings.optJSONObject("lockProfile") == null) {
            settings.put("lockProfile", copyHome())
        }
        designs = resources.getStringArray(R.array.lunaris_notch_designs)
        row("follow").setOnPreferenceChangeListener { _, value ->
            if (value == false && settings.optJSONObject("lockProfile") == null) {
                settings.put("lockProfile", copyHome())
            }
            settings.put("followHome", value)
            bindProfile()
            main.removeCallbacks(save)
            save.run()
            refreshPreview()
            true
        }
        switches.keys.forEach { listen(row(it), it) }
        sliders.keys.forEach { listen(row(it), it) }
        for (key in listOf("color", "direction", "animation")) {
            val pref = row(key) as ListPreference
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
        bindProfile()
    }

    private fun copyHome() = JSONObject(settings.toString()).apply {
        remove("followHome")
        remove("keyguard")
        remove("lockProfile")
    }

    private fun bindProfile() {
        (row("follow") as TwoStatePreference).isChecked = followsHome
        switches.keys.forEach { (row(it) as TwoStatePreference).isChecked = enabled(it) }
        sliders.forEach { (key, default) ->
            (row(key) as CustomSeekBarPreference).setValue(config.optInt(key, default), false)
        }
        for (key in listOf("color", "direction", "animation")) {
            val pref = row(key) as ListPreference
            pref.setValueIndex(config.optInt(key).coerceIn(0, pref.entries.lastIndex))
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
        if (dragging) {
            main.postDelayed(save, 90)
            val root = view ?: return
            if (!previewPending) {
                previewPending = true
                root.postOnAnimation(previewFrame)
            }
        } else {
            save.run()
            refresh()
            refreshPreview()
        }
    }

    private fun refresh() {
        val independent = !lockTab || !followsHome
        row("follow").isVisible = lockTab
        row("enabled").isVisible = independent
        row("enabled").setTitle(if (lockTab) R.string.lunaris_notch_lock_enabled
            else R.string.lunaris_notch_enabled)
        row("shuffle").setTitle(if (lockTab) R.string.lunaris_notch_lock_shuffle
            else R.string.lunaris_notch_shuffle)
        for (key in listOf("home", "apps", "fullscreen")) row(key).isVisible = !lockTab
        val on = independent && enabled("enabled")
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
            val preview = content.findViewById<NotchStyleView>(R.id.notch_artwork)!!
            preview.setAnchor(radius, 0f)
            preview.apply(config, selected(), Color.WHITE)
        }
        // The dock clips the stationary list container. Let Settings spring the rows inside it.
        val rows = requireNotNull(listView)
        rows.overScrollMode = View.OVER_SCROLL_ALWAYS
        rows.itemAnimator = null
        val tabs = view.findViewById<TabLayout>(R.id.notch_tabs) ?: return
        val swipe = ProfileSwipe(tabs)
        rows.addOnItemTouchListener(swipe)
        view.findViewById<View>(R.id.notch_artwork)?.setOnTouchListener { _, event ->
            swipe.handle(event)
            true
        }
        tabs.getTabAt(if (lockTab) 1 else 0)?.select()
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                rows.stopScroll()
                val forward = tab.position == 1
                val rtl = rows.layoutDirection == View.LAYOUT_DIRECTION_RTL
                rows.animate().cancel()
                rows.translationX = (if (forward != rtl) 32f else -32f) * density
                rows.animate().translationX(0f).setDuration(200L)
                    .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
                lockTab = forward
                bindProfile()
                rows.adapter?.notifyDataSetChanged()
                rows.scrollToPosition(0)
                refreshPreview()
            }

            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
    }

    private class ProfileSwipe(private val tabs: TabLayout) :
        RecyclerView.SimpleOnItemTouchListener() {
        private val slop = ViewConfiguration.get(tabs.context).scaledTouchSlop
        private val distance = 48f * tabs.resources.displayMetrics.density
        private var startX = 0f
        private var startY = 0f
        private var tracking = false
        private var horizontal = false

        override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                val row = rv.findChildViewUnder(e.x, e.y)
                if (row != null && hasSlider(row)) {
                    tracking = false
                    return false
                }
            }
            return handle(e)
        }

        private fun hasSlider(view: View): Boolean = when (view) {
            is android.widget.SeekBar, is com.google.android.material.slider.Slider -> true
            is ViewGroup -> (0 until view.childCount).any { hasSlider(view.getChildAt(it)) }
            else -> false
        }

        override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
            handle(e)
        }

        fun handle(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.x
                    startY = event.y
                    tracking = true
                    horizontal = false
                }
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> tracking = false
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (tracking) {
                    val dx = event.x - startX
                    val dy = kotlin.math.abs(event.y - startY)
                    if (!horizontal && dy > slop && dy >= kotlin.math.abs(dx)) tracking = false
                    if (tracking && kotlin.math.abs(dx) > maxOf(slop.toFloat(), dy * 1.5f)) {
                        horizontal = true
                    }
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        if (tracking && horizontal && kotlin.math.abs(dx) >= distance) {
                            val rtl = tabs.layoutDirection == View.LAYOUT_DIRECTION_RTL
                            val next = if ((dx < 0) != rtl) 1 else 0
                            if (tabs.selectedTabPosition != next) tabs.getTabAt(next)?.select()
                        }
                        tracking = false
                    }
                }
            }
            return tracking && horizontal
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("lockTab", lockTab)
    }

    private fun showDesigns() {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val gap = (8 * d).toInt()
        val showCameraRing = enabled("camera_ring")
        val selectedId = selected()
        val outline = ctx.getColor(android.R.color.system_accent1_200)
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
                val item = convertView as? NotchStyleView ?: NotchStyleView(ctx).apply {
                    layoutParams = android.widget.AbsListView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, (64*d).toInt())
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                    background = GradientDrawable().apply {
                        cornerRadius = 14*d
                        setColor(0xff15171a.toInt())
                    }
                }
                val id = getItemId(position).toInt()
                item.contentDescription = getItem(position)
                item.isActivated = id == selectedId
                (item.background as GradientDrawable).setStroke(
                    if (item.isActivated) (2*d).toInt() else 0, outline)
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
        if (previewPending) refreshPreview()
        if (main.hasCallbacks(save)) {
            main.removeCallbacks(save)
            save.run()
        }
        super.onPause()
    }

    override fun onDestroyView() {
        picker?.dismiss()
        picker = null
        view?.removeCallbacks(previewFrame)
        previewPending = false
        dock.detach()
        super.onDestroyView()
    }

    override fun getMetricsCategory(): Int = MetricsEvent.LUNARIS
}
