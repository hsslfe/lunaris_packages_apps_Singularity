/*
 * SPDX-FileCopyrightText: crDroid Android Project
 * SPDX-License-Identifier: GPL-3.0
 */

package org.lunaris.settings.fragments.lockscreen

import android.animation.ValueAnimator
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.AnimationDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.doOnPreDraw
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment

class UdfpsAnimation : SettingsPreferenceFragment() {

    private var udfpsPkg = "com.lunaris.udfps.animations"
    private var udfpsRes: Resources? = null

    private var playOnEntry = false
    private val items = ArrayList<AnimItem>(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        playOnEntry = savedInstanceState == null
        requireActivity().setTitle(R.string.udfps_recog_animation_effect_title)
        loadResources()
    }

    private fun loadResources() {
        items.clear()
        val host = activity ?: return

        udfpsRes = try {
            host.packageManager.getResourcesForApplication(udfpsPkg)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

        val res = udfpsRes ?: return

        val stylesId = res.getIdentifier("udfps_animation_styles", "array", udfpsPkg)
        val previewsId = res.getIdentifier("udfps_animation_previews", "array", udfpsPkg)
        val titlesId = res.getIdentifier("udfps_animation_titles", "array", udfpsPkg)

        if (stylesId == 0 || previewsId == 0 || titlesId == 0) return

        val styles = res.getStringArray(stylesId)
        val previews = res.getStringArray(previewsId)
        val titles = res.getStringArray(titlesId)

        val count = minOf(styles.size, previews.size, titles.size)
        for (i in 0 until count) {
            items.add(
                AnimItem(
                    index = i,
                    animDrawableName = styles[i],
                    previewDrawableName = previews[i],
                    title = titles[i]
                )
            )
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.item_view, container, false)
        val rv = view.findViewById<RecyclerView>(R.id.recycler_view)

        val spanCount = if (resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE
        ) 4 else 3

        rv.layoutManager = GridLayoutManager(requireContext(), spanCount)

        val adapter = UdfpsAnimAdapter(
            contentResolver = requireContext().contentResolver,
            drawableLoader = { name -> getDrawableByName(name) }
        )
        rv.adapter = adapter
        adapter.submitList(items.toList())

        return view
    }

    override fun onResume() {
        super.onResume()
        if (!playOnEntry) return
        playOnEntry = false
        if (!ValueAnimator.areAnimatorsEnabled()) return
        val rv = requireView().requireViewById<RecyclerView>(R.id.recycler_view)
        val adapter = rv.adapter as? UdfpsAnimAdapter ?: return
        if (adapter.selectedPos !in items.indices) return
        // Bring the saved tile into view without clicking it or changing the setting.
        rv.scrollToPosition(adapter.selectedPos)
        rv.doOnPreDraw {
            if (isResumed && rv.isShown) adapter.previewSelection(rv)
        }
    }

    override fun onPause() {
        val rv = requireView().requireViewById<RecyclerView>(R.id.recycler_view)
        val adapter = rv.adapter as? UdfpsAnimAdapter
        if (adapter != null) {
            val holder = rv.findViewHolderForAdapterPosition(adapter.selectedPos)
            (holder as? UdfpsAnimAdapter.VH)?.clearAnimation()
        }
        super.onPause()
    }

    override fun getMetricsCategory(): Int = MetricsEvent.LUNARIS

    private fun getDrawableByName(drawableName: String): Drawable? {
        val res = udfpsRes ?: return null
        val id = res.getIdentifier(drawableName, "drawable", udfpsPkg)
        if (id == 0) return null
        return try {
            res.getDrawable(id, requireContext().theme)
        } catch (_: Resources.NotFoundException) {
            null
        }
    }

    companion object {
        @JvmStatic
        fun reset(context: Context) {
            val resolver: ContentResolver = context.contentResolver
            Settings.System.putIntForUser(
                resolver,
                Settings.System.UDFPS_ANIM_STYLE,
                0,
                UserHandle.USER_CURRENT
            )
        }
    }

    private data class AnimItem(
        val index: Int,
        val animDrawableName: String,
        val previewDrawableName: String,
        val title: String
    )

    private class UdfpsAnimAdapter(
        private val contentResolver: ContentResolver,
        private val drawableLoader: (String) -> Drawable?
    ) : ListAdapter<AnimItem, UdfpsAnimAdapter.VH>(DIFF) {

        var selectedPos = Settings.System.getIntForUser(
            contentResolver,
            Settings.System.UDFPS_ANIM_STYLE,
            0,
            UserHandle.USER_CURRENT
        )
            private set

        fun previewSelection(rv: RecyclerView) {
            val holder = rv.findViewHolderForAdapterPosition(selectedPos) as? VH ?: return
            val animation = drawableLoader(getItem(selectedPos).animDrawableName)
            if (animation is AnimationDrawable) holder.play(animation)
        }

        override fun onViewDetachedFromWindow(holder: VH) {
            holder.clearAnimation()
            super.onViewDetachedFromWindow(holder)
        }

        override fun onViewRecycled(holder: VH) {
            holder.clearAnimation()
            super.onViewRecycled(holder)
        }

        init {
            setHasStableIds(true)
        }

        override fun getItemId(position: Int): Long = getItem(position).index.toLong()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_option, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
            if (payloads.isNotEmpty() && payloads.all { it === SELECTION }) {
                holder.itemView.isActivated = position == selectedPos
                if (position != selectedPos) holder.clearAnimation()
                return
            }
            onBindViewHolder(holder, position)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = getItem(position)

            if (position != selectedPos) holder.clearAnimation()
            holder.image.setImageDrawable(drawableLoader(item.previewDrawableName))
            holder.name.text = item.title

            holder.itemView.isActivated = (position == selectedPos)

            holder.itemView.setOnClickListener {
                val old = selectedPos
                selectedPos = position
                if (old != selectedPos) {
                    if (old in currentList.indices) notifyItemChanged(old, SELECTION)
                    notifyItemChanged(selectedPos, SELECTION)
                }

                holder.play(drawableLoader(item.animDrawableName))
                // Replaying the saved effect does not need another settings write.
                if (old == position && Settings.System.getIntForUser(contentResolver,
                        Settings.System.UDFPS_ANIM_STYLE, 0, UserHandle.USER_CURRENT) == position) {
                    return@setOnClickListener
                }
                Settings.System.putIntForUser(
                    contentResolver,
                    Settings.System.UDFPS_ANIM_STYLE,
                    position,
                    UserHandle.USER_CURRENT
                )
            }
        }

        class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val name: TextView = itemView.findViewById(R.id.option_label)
            val image: ImageView = itemView.findViewById(R.id.option_thumbnail)

            fun clearAnimation() {
                (image.background as? AnimationDrawable)?.stop()
                image.background = null
            }

            fun play(drawable: Drawable?) {
                clearAnimation()
                image.background = drawable
                if (drawable is AnimationDrawable) {
                    drawable.isOneShot = true
                    drawable.stop()
                    drawable.start()
                }
            }
        }

        private companion object {
            val SELECTION = Any()
            val DIFF = object : DiffUtil.ItemCallback<AnimItem>() {
                override fun areItemsTheSame(oldItem: AnimItem, newItem: AnimItem): Boolean {
                    return oldItem.index == newItem.index
                }

                override fun areContentsTheSame(oldItem: AnimItem, newItem: AnimItem): Boolean {
                    return oldItem == newItem
                }
            }
        }
    }
}
