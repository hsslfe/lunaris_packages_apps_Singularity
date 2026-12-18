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

class MediaSeekBarPreference(context: Context, attrs: AttributeSet) : Preference(context, attrs) {
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = updateSummary()
    }

    private fun updateSummary() {
        val style = MediaSeekBarStyle.fromValue(Settings.System.getIntForUser(
            context.contentResolver, key, 0, UserHandle.USER_CURRENT))
        summary = context.resources.getTextArray(R.array.media_seekbar_style_entries)[style.value]
    }

    override fun onAttached() {
        super.onAttached()
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor(key), false, observer, UserHandle.USER_CURRENT)
        updateSummary()
    }

    override fun onDetached() {
        context.contentResolver.unregisterContentObserver(observer)
        super.onDetached()
    }
}
