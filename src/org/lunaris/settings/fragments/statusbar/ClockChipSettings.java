/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.lunaris.settings.fragments.statusbar;

import android.content.ContentResolver;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import androidx.preference.ListPreference;
import androidx.preference.TwoStatePreference;
import org.lunaris.settings.preferences.ClockChipAppearance;
import org.lunaris.settings.preferences.ClockChipAppearancePreview;
import android.graphics.Color;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;

import org.lunaris.settings.preferences.SystemSettingSeekBarPreference;
import org.lunaris.settings.preferences.colorpicker.SystemSettingColorPickerPreference;

public class ClockChipSettings extends SettingsPreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    private static final String TAG = "ClockChipSettings";

    private static final String KEY_CHIP_STYLE = "statusbar_clock_chip";
    private static final String KEY_GRADIENT_START_COLOR  = "statusbar_clock_chip_gradient_start_color";
    private static final String KEY_GRADIENT_END_COLOR = "statusbar_clock_chip_gradient_end_color";
    private static final String KEY_GRADIENT_ANGLE = "statusbar_clock_chip_gradient_angle";
    private static final String KEY_GRADIENT_MASK_TEXT = "statusbar_clock_chip_gradient_mask_text";

    private static final int CHIP_STYLE_CUSTOM_GRADIENT = 13;

    private static final int DEFAULT_GRADIENT_START_COLOR = 0xFFFF6B6B;
    private static final int DEFAULT_GRADIENT_END_COLOR = 0xFF4ECDC4;

    private Preference mChipStyle;
    private SystemSettingColorPickerPreference mGradientStartColor;
    private SystemSettingColorPickerPreference mGradientEndColor;
    private SystemSettingSeekBarPreference mGradientAngle;
    private Preference mGradientMaskText;
    private ClockChipAppearancePreview mPreview;
    private boolean mObserving;
    private final ContentObserver mObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange, Uri uri) { refreshAppearance(); }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.clock_chip_settings);

        final ContentResolver resolver = requireActivity().getContentResolver();

        mChipStyle = findPreference(KEY_CHIP_STYLE);
        mChipStyle.setOnPreferenceChangeListener(this);

        mGradientStartColor =
                (SystemSettingColorPickerPreference) findPreference(KEY_GRADIENT_START_COLOR);
        int startColor = Settings.System.getIntForUser(
                resolver,
                Settings.System.STATUSBAR_CLOCK_CHIP_GRADIENT_START_COLOR,
                DEFAULT_GRADIENT_START_COLOR,
                UserHandle.USER_CURRENT);
        mGradientStartColor.setNewPreviewColor(startColor);
        mGradientStartColor.setSummary(colorToHexSummary(startColor));
        mGradientStartColor.setOnPreferenceChangeListener(this);

        mGradientEndColor =
                (SystemSettingColorPickerPreference) findPreference(KEY_GRADIENT_END_COLOR);
        int endColor = Settings.System.getIntForUser(
                resolver,
                Settings.System.STATUSBAR_CLOCK_CHIP_GRADIENT_END_COLOR,
                DEFAULT_GRADIENT_END_COLOR,
                UserHandle.USER_CURRENT);
        mGradientEndColor.setNewPreviewColor(endColor);
        mGradientEndColor.setSummary(colorToHexSummary(endColor));
        mGradientEndColor.setOnPreferenceChangeListener(this);

        mGradientAngle =
                (SystemSettingSeekBarPreference) findPreference(KEY_GRADIENT_ANGLE);
        mGradientAngle.setOnPreferenceChangeListener(this);

        mGradientMaskText = findPreference(KEY_GRADIENT_MASK_TEXT);
        mGradientMaskText.setOnPreferenceChangeListener(this);

        int currentStyle = Settings.System.getIntForUser(
                resolver,
                Settings.System.STATUSBAR_CLOCK_CHIP,
                0,
                UserHandle.USER_CURRENT);
        mPreview = findPreference("clock_chip_appearance_preview");
        for (String profile : new String[]{"preset", "custom"}) {
            Preference reset = findPreference("clock_chip_reset_" + profile);
            if (reset != null) reset.setOnPreferenceClickListener(preference -> {
                resetAppearance("custom".equals(profile) ? CHIP_STYLE_CUSTOM_GRADIENT : 1);
                return true;
            });
        }
        updateGradientPrefsVisibility(currentStyle);
        refreshAppearance();
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        final ContentResolver resolver = requireActivity().getContentResolver();
        final String key = preference.getKey();

        if (KEY_CHIP_STYLE.equals(key)) {
            int style = (int) newValue;
            updateGradientPrefsVisibility(style);
            return true;
        } else if (KEY_GRADIENT_START_COLOR.equals(key)) {
            int color = (int) newValue;
            Settings.System.putIntForUser(
                    resolver,
                    Settings.System.STATUSBAR_CLOCK_CHIP_GRADIENT_START_COLOR,
                    color,
                    UserHandle.USER_CURRENT);
            return true;
        } else if (KEY_GRADIENT_END_COLOR.equals(key)) {
            int color = (int) newValue;
            Settings.System.putIntForUser(
                    resolver,
                    Settings.System.STATUSBAR_CLOCK_CHIP_GRADIENT_END_COLOR,
                    color,
                    UserHandle.USER_CURRENT);
            return true;
        } else if (KEY_GRADIENT_ANGLE.equals(key)) {
            int angle = (int) newValue;
            Settings.System.putIntForUser(
                    resolver,
                    Settings.System.STATUSBAR_CLOCK_CHIP_GRADIENT_ANGLE,
                    angle,
                    UserHandle.USER_CURRENT);
            return true;
        } else if (KEY_GRADIENT_MASK_TEXT.equals(key)) {
            int value = Integer.parseInt((String) newValue);
            Settings.System.putIntForUser(
                    resolver,
                    "statusbar_clock_chip_gradient_mask_text",
                    value,
                    UserHandle.USER_CURRENT);
            return true;
        }

        return false;
    }

    @Override
    public void onResume() {
        super.onResume();
        ContentResolver resolver = requireActivity().getContentResolver();
        for (Uri uri : ClockChipAppearance.uris()) {
            resolver.registerContentObserver(uri, false, mObserver, UserHandle.USER_CURRENT);
        }
        for (String key : new String[]{KEY_CHIP_STYLE, KEY_GRADIENT_START_COLOR,
                KEY_GRADIENT_END_COLOR, KEY_GRADIENT_ANGLE, KEY_GRADIENT_MASK_TEXT}) {
            resolver.registerContentObserver(Settings.System.getUriFor(key), false,
                    mObserver, UserHandle.USER_CURRENT);
        }
        mObserving = true;
        refreshAppearance();
    }

    @Override
    public void onPause() {
        if (mObserving) {
            requireActivity().getContentResolver().unregisterContentObserver(mObserver);
            mObserving = false;
        }
        super.onPause();
    }

    private void refreshAppearance() {
        if (!isAdded()) return;
        int style = Settings.System.getIntForUser(requireActivity().getContentResolver(),
                KEY_CHIP_STYLE, 0, UserHandle.USER_CURRENT);
        updateGradientPrefsVisibility(style);
        if (mPreview != null) mPreview.refreshPreview();
    }

    private void resetAppearance(int style) {
        ContentResolver resolver = requireActivity().getContentResolver();
        for (java.util.Map.Entry<String, Integer> entry :
                ClockChipAppearance.defaultsFor(style).entrySet()) {
            String key = entry.getKey();
            int value = entry.getValue();
            Settings.System.putIntForUser(resolver, key, value, UserHandle.USER_CURRENT);
            Preference preference = findPreference(key);
            if (preference instanceof ListPreference) {
                ((ListPreference) preference).setValue(Integer.toString(value));
            } else if (preference instanceof SystemSettingSeekBarPreference) {
                ((SystemSettingSeekBarPreference) preference).setValue(value);
            } else if (preference instanceof SystemSettingColorPickerPreference) {
                ((SystemSettingColorPickerPreference) preference).setNewPreviewColor(value);
            } else if (preference instanceof TwoStatePreference) {
                ((TwoStatePreference) preference).setChecked(value != 0);
            }
        }
        if (getListView() != null && getListView().getAdapter() != null) {
            getListView().getAdapter().notifyDataSetChanged();
        }
        refreshAppearance();
    }

    private void setVisible(String key, boolean visible) {
        Preference preference = findPreference(key);
        if (preference != null) preference.setVisible(visible);
    }

    private void updateGradientPrefsVisibility(int chipStyle) {
        boolean isGradient = (chipStyle == CHIP_STYLE_CUSTOM_GRADIENT);
        if (mGradientStartColor != null) mGradientStartColor.setVisible(isGradient);
        if (mGradientEndColor != null) mGradientEndColor.setVisible(isGradient);
        if (mGradientAngle != null) mGradientAngle.setVisible(isGradient);
        if (mGradientMaskText != null) mGradientMaskText.setVisible(isGradient);
        setVisible("clock_chip_appearance_preset", chipStyle > 0 && !isGradient);
        setVisible("clock_chip_appearance_custom", isGradient);
        if (chipStyle == 0) return;
        ClockChipAppearance appearance = ClockChipAppearance.read(requireContext(), chipStyle);
        String prefix = isGradient ? "statusbar_clock_chip_custom_appearance_"
                : "statusbar_clock_chip_appearance_";
        int mode = appearance.getBackgroundMode();
        setVisible(prefix + "background_color", mode == 2);
        for (String key : new String[]{"fill_start", "fill_end", "fill_angle"}) {
            setVisible(prefix + key, mode == 3);
        }
        int shape = appearance.getShape();
        setVisible(prefix + "radius", shape == 0 || shape == 1 || shape == 2
                || shape == 3 || shape == 8 || shape == 10);
        int outline = appearance.getOutlineMode();
        setVisible(prefix + "outline_color", outline == 1);
        for (String key : new String[]{"outline_start", "outline_end", "outline_angle"}) {
            setVisible(prefix + key, outline == 2);
        }
    }

    private static String colorToHexSummary(int color) {
        String hex = String.format("#%08x", (0xFFFFFFFFL & color));
        return hex.equalsIgnoreCase("#ffffffff") ? "" : hex;
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.LUNARIS;
    }
}
