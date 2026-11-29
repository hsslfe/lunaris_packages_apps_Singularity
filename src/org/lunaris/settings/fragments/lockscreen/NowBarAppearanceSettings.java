/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.fragments.lockscreen;

import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.Settings;
import androidx.preference.Preference;
import org.lunaris.settings.preferences.SystemSettingSeekBarPreference;
import com.android.internal.logging.nano.MetricsProto.MetricsEvent;
import com.android.settings.SettingsPreferenceFragment;

/** Visibility rules for Now Bar music appearance controls. */
public abstract class NowBarAppearanceSettings extends SettingsPreferenceFragment {
    private static final String PREFIX = "now_bar_fx_";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ContentObserver observer = new ContentObserver(handler) {
        @Override public void onChange(boolean selfChange) { refreshVisibility(); }
    };
    private boolean observing;
    protected abstract int xmlResource();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        addPreferencesFromResource(xmlResource());
        // Match the continuous width slider in the main Now Bar screen.
        final SystemSettingSeekBarPreference width = findPreference("now_bar_music_width");
        if (width != null) {
            width.setInterval(1);
            width.setMin(120);
            width.setMax(420);
            width.setUpdatesContinuously(true);
        }
        refreshVisibility();
    }

    @Override public void onResume() {
        super.onResume();
        String[] keys = {"edge_gradient", "edge_blur", "edge_custom",
                "media_progress", "progress_custom"};
        for (String key : keys) {
            getContentResolver().registerContentObserver(Settings.System.getUriFor(PREFIX + key),
                    false, observer, UserHandle.USER_ALL);
        }
        observing = true;
        refreshVisibility();
    }

    @Override public void onPause() {
        if (observing) {
            getContentResolver().unregisterContentObserver(observer);
            observing = false;
        }
        super.onPause();
    }

    private int read(String key) {
        return Settings.System.getIntForUser(getContentResolver(), PREFIX + key, 0,
                UserHandle.USER_CURRENT);
    }

    private void visible(boolean show, String... keys) {
        for (String key : keys) {
            Preference preference = findPreference(PREFIX + key);
            if (preference != null) preference.setVisible(show);
        }
    }

    private void refreshVisibility() {
        if (!isAdded()) return;
        boolean edge = read("edge_gradient") != 0;
        visible(edge, "edge_blur", "edge_intensity", "edge_width", "edge_angle",
                "edge_custom", "edge_transition");
        visible(edge && read("edge_blur") != 0, "edge_blur_radius");
        visible(edge && read("edge_custom") != 0, "edge_start", "edge_end");
        int progressStyle = read("media_progress");
        boolean progress = progressStyle != 0;
        visible(progress, "progress_width", "progress_offset", "progress_opacity", "progress_custom", "progress_glow");
        visible(progress && read("progress_custom") != 0, "progress_color");
        visible(progressStyle == 2 || progressStyle == 4 || progressStyle == 5, "progress_animate");
    }

    @Override public int getMetricsCategory() { return MetricsEvent.VIEW_UNKNOWN; }
}
