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
import com.android.internal.logging.nano.MetricsProto.MetricsEvent;

/** Visibility rules for independent Now Bar pill appearance controls. */
public abstract class NowBarAppearanceSettings extends NowBarPreviewFragment {
    @Override protected String previewProfile() { return contourProfile(); }

    private static final String PREFIX = "now_bar_fx_";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ContentObserver observer = new ContentObserver(handler) {
        @Override public void onChange(boolean selfChange) { refreshVisibility(); }
    };
    private boolean observing;
    protected abstract int xmlResource();
    protected String contourProfile() { return "music"; }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        addPreferencesFromResource(xmlResource());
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
        String prefix = contourProfile() + "_";
        String[] contourKeys = {"outline_style", "outline_auto", "outline_animated",
                "inner_glow", "inner_glow_auto", "inner_glow_follows_outline",
                "outer_glow", "outer_glow_auto", "outer_glow_follows_outline"};
        for (String key : contourKeys) {
            getContentResolver().registerContentObserver(Settings.System.getUriFor(PREFIX + prefix + key),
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

    private int read(String key) { return read(key, 0); }

    private int read(String key, int fallback) {
        return Settings.System.getIntForUser(getContentResolver(), PREFIX + key, fallback,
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
        String profile = contourProfile() + "_";
        int outline = read(profile + "outline_style");
        boolean custom = outline >= 2 && outline <= 4;
        boolean gradient = outline == 3 || outline == 4;
        boolean auto = read(profile + "outline_auto", 1) != 0;
        visible(custom, profile + "outline_width", profile + "outline_opacity", profile + "outline_auto");
        visible(custom && !auto, profile + "outline_start");
        visible(gradient && !auto, profile + "outline_end");
        visible(outline == 3, profile + "outline_gradient_type");
        visible(gradient, profile + "outline_angle", profile + "outline_animated");
        visible(gradient && read(profile + "outline_animated") != 0, profile + "outline_speed");
        for (String layer : new String[]{"inner", "outer"}) {
            String prefix = profile + layer + "_glow";
            boolean on = read(prefix) != 0;
            boolean follows = custom && read(prefix + "_follows_outline") != 0;
            visible(on && custom, prefix + "_follows_outline");
            visible(on && !follows, prefix + "_auto");
            visible(on && !follows && read(prefix + "_auto", 1) == 0, prefix + "_color");
            visible(on, prefix + "_strength", prefix + "_radius");
        }
        if (!"music".equals(contourProfile())) return;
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
