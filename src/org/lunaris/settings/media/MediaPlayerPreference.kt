// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.media

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.util.AttributeSet
import androidx.preference.Preference
import com.android.settings.R
import com.android.systemui.media.controls.shared.MediaSeekBarStyle

internal enum class PlayerSurface(
    val prefix: String, val entries: Int, val values: Int, val defaultValue: Int,
    val seekbarKey: String,
) {
    DYNAMIC("ax_dynamic_bar", R.array.dynamic_bar_media_player_style_entries,
        R.array.dynamic_bar_media_player_style_values, 1, MediaSeekBarStyle.DYNAMIC_SETTING),
    LOCKSCREEN("lockscreen", R.array.lockscreen_media_player_style_entries,
        R.array.lockscreen_media_player_style_values, 0, MediaSeekBarStyle.LOCKSCREEN_SETTING);

    val styleKey = prefix + "_media_player_style"
    val appearanceKey = prefix + "_media_player_appearance"
    val animationKey = MediaSeekBarStyle.animationKey(seekbarKey)

    fun read(context: Context, key: String, fallback: Int = defaultValue) =
        Settings.System.getIntForUser(context.contentResolver, key, fallback, UserHandle.USER_CURRENT)

    fun style(context: Context) =
        read(context, styleKey).takeIf { it in defaultValue..3 } ?: defaultValue

    fun appearance(context: Context) =
        read(context, appearanceKey).takeIf { it in 0..4 } ?: defaultValue

    fun seekbar(context: Context): MediaSeekBarStyle {
        val enabled = Settings.Secure.getIntForUser(context.contentResolver, animationKey,
            1, UserHandle.USER_CURRENT) != 0
        return if (enabled) MediaSeekBarStyle.fromValue(read(context, seekbarKey, 0))
            else MediaSeekBarStyle.PLAIN
    }
}

class MediaPlayerPreference(context: Context, attrs: AttributeSet) : Preference(context, attrs) {
    private val surface by lazy { PlayerSurface.entries.first { it.styleKey == key } }
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    private fun refresh() {
        val res = context.resources
        val index = res.getStringArray(surface.values).indexOf(surface.style(context).toString())
        summary = context.getString(R.string.lunaris_player_summary,
            res.getTextArray(surface.entries)[index.coerceAtLeast(0)],
            res.getTextArray(R.array.media_player_appearance_entries)[surface.appearance(context)])
    }

    override fun onAttached() {
        super.onAttached()
        for (setting in listOf(surface.styleKey, surface.appearanceKey)) {
            context.contentResolver.registerContentObserver(Settings.System.getUriFor(setting),
                false, observer, UserHandle.USER_CURRENT)
        }
        refresh()
    }

    override fun onDetached() {
        context.contentResolver.unregisterContentObserver(observer)
        super.onDetached()
    }
}
