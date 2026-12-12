// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.preview;

import android.content.Context;
import android.util.AttributeSet;

import org.lunaris.settings.preferences.SecureSettingSwitchPreference;

/** The Lineage switch writes directly, bypassing PreferenceDataStore. */
public final class PreviewSwitch extends SecureSettingSwitchPreference {
    private boolean editing;

    public PreviewSwitch(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setEditing(boolean value) { editing = value; }

    @Override protected void putBoolean(String key, boolean value) {
        if (!editing) super.putBoolean(key, value);
    }

    public void commitSelection() {
        super.putBoolean(getKey(), isChecked());
    }
}
