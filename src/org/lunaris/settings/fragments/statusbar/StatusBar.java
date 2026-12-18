/*
 * Copyright (C) 2016-2025 crDroid Android Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.lunaris.settings.fragments.statusbar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Resources;
import android.net.Uri;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.MediaStore;
import android.provider.SearchIndexableResource;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;
import androidx.preference.Preference.OnPreferenceChangeListener;
import androidx.preference.SwitchPreferenceCompat;

import com.android.internal.logging.nano.MetricsProto;
import com.android.internal.widget.NotchStyleView;
import com.android.settingslib.PrimarySwitchPreference;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import org.lunaris.settings.preferences.SecureSettingPrimarySwitchPreference;
import org.lunaris.settings.preferences.SystemSettingListPreference;
import org.lunaris.settings.preferences.SystemSettingPrimarySwitchPreference;
import org.lunaris.settings.preferences.colorpicker.ColorPickerPreference;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import org.lunaris.settings.fragments.statusbar.BatteryBar;
import org.lunaris.settings.fragments.statusbar.Clock;
import org.lunaris.settings.preferences.SystemSettingSeekBarPreference;
import org.lunaris.settings.utils.DeviceUtils;
import org.lunaris.settings.utils.SystemUtils;
import org.lunaris.settings.utils.TelephonyUtils;
import org.lunaris.settings.utils.StatusBarLogoImageUtils;

import lineageos.preference.LineageSystemSettingListPreference;
import lineageos.providers.LineageSettings;

import com.android.internal.util.lunaris.OmniJawsClient;
import com.android.internal.util.lunaris.VibrationUtils;

import java.util.List;

@SearchIndexable
public class StatusBar extends SettingsPreferenceFragment implements
        Preference.OnPreferenceChangeListener {

    public static final String TAG = "StatusBar";

    private static final String STATUS_BAR_CLOCK_STYLE = "status_bar_clock";
    private static final String QUICK_PULLDOWN = "qs_quick_pulldown";
    private static final String LOGO_COLOR = "status_bar_logo_color";
    private static final String LOGO_COLOR_PICKER = "status_bar_logo_color_picker";
    private static final String LOGO_CUSTOM_STYLE = "status_bar_logo_style";
    private static final String STATUS_BAR_ICON_ORDER_LEGACY = "status_bar_icon_order_legacy";
    private static final String LOGO_CUSTOM_IMAGE = "status_bar_logo_custom_image";
    private static final String STATUS_BAR_CARRIER_KEY = "status_bar_carrier_key";
    private static final String COLOROS_IMS_ICONS = "status_bar_coloros_ims_icons";
    private static final String CARRIER_NAME = "lockscreen_show_carrier";
    private static final String CUSTOM_CARRIER_LABEL = "lockscreen_show_custom_carrier_text";
    private static final String NOTCH_STYLE = "lunaris_notch_style_settings";
    private static final String DYNAMIC_ISLAND = "status_bar_show_dynamic_island";

    private static final int PULLDOWN_DIR_NONE = 0;
    private static final int PULLDOWN_DIR_RIGHT = 1;
    private static final int PULLDOWN_DIR_LEFT = 2;
    private static final int PULLDOWN_DIR_ALWAYS = 3;

    private static final int STYLE_NEON_RING = 5;
    private static final String NEON_RING_ENABLED = "status_bar_battery_neon_ring";
    private ListPreference mBatteryStyle;
    private ListPreference mRingColorMode;

    private static final int LOGO_STYLE_CUSTOM = 33;
    private static final int LOGO_CUSTOM_IMAGE_REQUEST = 3001;

    private LineageSystemSettingListPreference mStatusBarClock;
    private LineageSystemSettingListPreference mQuickPulldown;
    private SystemSettingListPreference mLogoColor;
    private ColorPickerPreference mLogoColorPicker;
    private SwitchPreferenceCompat mStatusBarIconOrderLegacy;
    private Preference mLogoCustomImage;
    private Preference mLogoStyle;
    private Preference mCustomCarrierTextPref;
    private String mCustomCarrierText;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        migrateWeatherPosition(requireContext().getContentResolver());
        addPreferencesFromResource(R.xml.lunaris_settings_status_bar);

        // The switch shares a JSON document with the detailed editor. Always merge
        // against the latest value so changing it preserves the design and motion.
        PrimarySwitchPreference notch = findPreference(NOTCH_STYLE);
        notch.setOnPreferenceChangeListener((preference, value) -> {
            ContentResolver cr = requireContext().getContentResolver();
            org.json.JSONObject config = NotchStyleView.parse(
                    Settings.Secure.getString(cr, NotchStyleView.KEY));
            try {
                config.put("enabled", (boolean) value);
                return Settings.Secure.putString(cr, NotchStyleView.KEY, config.toString());
            } catch (org.json.JSONException | SecurityException e) {
                android.util.Log.w("StatusBar", "Could not save notch style", e);
                return false;
            }
        });

        ContentResolver resolver = getActivity().getContentResolver();
        Context mContext = getActivity().getApplicationContext();

        final PreferenceScreen prefScreen = getPreferenceScreen();

        ListPreference weather = findPreference("status_bar_weather");
        ListPreference screens = findPreference("status_bar_weather_screens");
        updateWeatherVisibility(weather.getValue(), screens.getValue());
        screens.setOnPreferenceChangeListener((preference, value) -> {
            updateWeatherVisibility(weather.getValue(), String.valueOf(value));
            return true;
        });
        weather.setOnPreferenceChangeListener((preference, value) -> {
            updateWeatherVisibility(String.valueOf(value), screens.getValue());
            return true;
        });

        mBatteryStyle = findPreference(LineageSettings.System.STATUS_BAR_BATTERY_STYLE);
        mBatteryStyle.setOnPreferenceChangeListener(this);
        mRingColorMode = findPreference("status_bar_battery_ring_color");
        mRingColorMode.setOnPreferenceChangeListener(this);

        mStatusBarClock =
                (LineageSystemSettingListPreference) findPreference(STATUS_BAR_CLOCK_STYLE);

        // Adjust status bar preferences for RTL
        if (getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) {
            if (DeviceUtils.hasCenteredCutout(mContext)) {
                mStatusBarClock.setEntries(R.array.status_bar_clock_position_entries_notch_rtl);
                mStatusBarClock.setEntryValues(R.array.status_bar_clock_position_values_notch_rtl);
            } else {
                mStatusBarClock.setEntries(R.array.status_bar_clock_position_entries_rtl);
                mStatusBarClock.setEntryValues(R.array.status_bar_clock_position_values_rtl);
            }
        } else if (DeviceUtils.hasCenteredCutout(mContext)) {
            mStatusBarClock.setEntries(R.array.status_bar_clock_position_entries_notch);
            mStatusBarClock.setEntryValues(R.array.status_bar_clock_position_values_notch);
        }

        mQuickPulldown =
                (LineageSystemSettingListPreference) findPreference(QUICK_PULLDOWN);
        mQuickPulldown.setOnPreferenceChangeListener(this);
        updateQuickPulldownSummary(mQuickPulldown.getIntValue(0));

        mLogoColor = (SystemSettingListPreference) findPreference(LOGO_COLOR);
        int logoColor = Settings.System.getIntForUser(resolver,
                Settings.System.STATUS_BAR_LOGO_COLOR, 0, UserHandle.USER_CURRENT);
        mLogoColor.setValue(String.valueOf(logoColor));
        mLogoColor.setSummary(mLogoColor.getEntry());
        mLogoColor.setOnPreferenceChangeListener(this);
        mLogoColorPicker = (ColorPickerPreference) findPreference(LOGO_COLOR_PICKER);
        int logoColorPicker = Settings.System.getInt(resolver,
                Settings.System.STATUS_BAR_LOGO_COLOR_PICKER, 0xFFFFFFFF);
        mLogoColorPicker.setNewPreviewColor(logoColorPicker);
        String logoColorPickerHex = String.format("#%08x", (0xFFFFFFFF & logoColorPicker));
        if (logoColorPickerHex.equals("#ffffffff")) {
            mLogoColorPicker.setSummary(R.string.default_string);
        } else {
            mLogoColorPicker.setSummary(logoColorPickerHex);
        }
        mLogoColorPicker.setOnPreferenceChangeListener(this);
        updateColorPrefs(logoColor);

        mStatusBarIconOrderLegacy = findPreference(STATUS_BAR_ICON_ORDER_LEGACY);
        if (mStatusBarIconOrderLegacy != null) {
            mStatusBarIconOrderLegacy.setOnPreferenceChangeListener(this);
        }

        mLogoStyle = findPreference(LOGO_CUSTOM_STYLE);
        if (mLogoStyle != null) {
            mLogoStyle.setOnPreferenceChangeListener(this);
        }

        mLogoCustomImage = findPreference(LOGO_CUSTOM_IMAGE);
        updateCustomImagePrefVisibility();

        // Adjust status bar preferences for RTL
        if (getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) {
            mQuickPulldown.setEntries(R.array.status_bar_quick_qs_pulldown_entries_rtl);
            mQuickPulldown.setEntryValues(R.array.status_bar_quick_qs_pulldown_values_rtl);
        }

        if (!TelephonyUtils.isVoiceCapable(mContext)) {
            findPreference(COLOROS_IMS_ICONS).setVisible(false);
            Preference carrierCategory = findPreference(STATUS_BAR_CARRIER_KEY);
            if (carrierCategory != null) {
                prefScreen.removePreference(carrierCategory);
            }
        } else {
            mCustomCarrierTextPref = findPreference(CUSTOM_CARRIER_LABEL);
            updateCustomCarrierTextSummary();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        PrimarySwitchPreference notch = findPreference(NOTCH_STYLE);
        notch.setChecked(NotchStyleView.parse(Settings.Secure.getString(
                requireContext().getContentResolver(), NotchStyleView.KEY)).optBoolean("enabled"));
        Preference service = findPreference("sb_weather_service");
        final android.content.pm.PackageManager pm = requireContext().getPackageManager();
        Intent settings = new Intent(Intent.ACTION_MAIN).setClassName(
                OmniJawsClient.SERVICE_PACKAGE, "org.omnirom.omnijaws.ui.WeatherSettingsActivity");
        if (settings.resolveActivityInfo(pm, 0) == null) {
            settings = OmniJawsClient.get().getSettingsIntent();
        }
        boolean available = settings.resolveActivityInfo(pm, 0) != null;
        service.setEnabled(available);
        service.setIntent(available ? settings : null);
        service.setSummary(available ? R.string.sb_weather_service_summary
                : R.string.sb_weather_service_missing);
        findPreference("status_bar_weather").setEnabled(available);
        findPreference("status_bar_weather_position").setEnabled(available);
        findPreference("status_bar_weather_screens").setEnabled(available);
        findPreference("status_bar_weather_horizontal_offset").setEnabled(available);
        findPreference("status_bar_weather_lock_horizontal_offset").setEnabled(available);
        findPreference("status_bar_weather_lock_vertical_offset").setEnabled(available);
        findPreference("status_bar_weather_vertical_offset").setEnabled(available);
        findPreference("status_bar_weather_text_size").setEnabled(available);
        findPreference("status_bar_weather_icon_size").setEnabled(available);

        final ContentResolver resolver = requireContext().getContentResolver();
        final int style = Settings.System.getIntForUser(resolver, NEON_RING_ENABLED,
                0, UserHandle.USER_CURRENT) != 0 ? STYLE_NEON_RING :
                LineageSettings.System.getIntForUser(resolver,
                        LineageSettings.System.STATUS_BAR_BATTERY_STYLE, 0, UserHandle.USER_CURRENT);
        updateBatteryStyle(style);
        for (String key : new String[] { DYNAMIC_ISLAND, "network_speed_enabled" }) {
            SystemSettingPrimarySwitchPreference preference = findPreference(key);
            if (preference != null) {
                preference.loadValue();
            }
        }
        for (String key : new String[] {
                "status_bar_show_lyric", "ax_dynamic_bar_enabled",
                "cutout_progress_enabled", "lunaris_heads_up_drop_enabled" }) {
            SecureSettingPrimarySwitchPreference preference = findPreference(key);
            if (preference != null) {
                preference.loadValue();
            }
        }
    }

    private void updateBatteryStyle(int style) {
        mBatteryStyle.setValue(String.valueOf(style));
        mBatteryStyle.setSummary(mBatteryStyle.getEntry());
        boolean neon = style == STYLE_NEON_RING;
        mRingColorMode.setVisible(neon);
        findPreference("status_bar_battery_ring_spark").setVisible(neon);
        findPreference("status_bar_battery_ring_spark_always").setVisible(neon);
        findPreference("status_bar_battery_ring_spark_color").setVisible(neon);
        findPreference("status_bar_battery_ring_custom_color").setVisible(
                neon && "3".equals(mRingColorMode.getValue()));
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        ContentResolver resolver = getActivity().getContentResolver();
        if (preference == mRingColorMode) {
            findPreference("status_bar_battery_ring_custom_color").setVisible("3".equals(newValue));
            return true;
        }
        if (preference == mBatteryStyle) {
            final int style = Integer.parseInt((String) newValue);
            // The Lineage provider accepts only its standard style IDs.
            if (style != STYLE_NEON_RING && !LineageSettings.System.putIntForUser(resolver,
                    LineageSettings.System.STATUS_BAR_BATTERY_STYLE, style, UserHandle.USER_CURRENT)) {
                return false;
            }
            if (!Settings.System.putIntForUser(resolver, NEON_RING_ENABLED,
                    style == STYLE_NEON_RING ? 1 : 0, UserHandle.USER_CURRENT)) {
                return false;
            }
            updateBatteryStyle(style);
            return true;
        }
        if (preference == mQuickPulldown) {
            int value = Integer.parseInt((String) newValue);
            updateQuickPulldownSummary(value);
            return true;
        } else if (preference == mLogoColor) {
            int logoColor = Integer.valueOf((String) newValue);
            int index = mLogoColor.findIndexOfValue((String) newValue);
            Settings.System.putIntForUser(resolver,
                    Settings.System.STATUS_BAR_LOGO_COLOR, logoColor, UserHandle.USER_CURRENT);
            mLogoColor.setSummary(mLogoColor.getEntries()[index]);
            updateColorPrefs(logoColor);
            return true;
        } else if (preference.getKey() != null
                && preference.getKey().equals(LOGO_CUSTOM_STYLE)) {
            int newStyle = Integer.parseInt(String.valueOf(newValue));
            updateCustomImagePrefVisibility(newStyle);
            return true;
        } else if (preference == mLogoColorPicker) {
            String hex = ColorPickerPreference.convertToARGB(
                    Integer.valueOf(String.valueOf(newValue)));
            if (hex.equals("#ffffffff")) {
                preference.setSummary(R.string.default_string);
            } else {
                preference.setSummary(hex);
            }
            int intHex = ColorPickerPreference.convertToColorInt(hex);
            Settings.System.putInt(resolver,
                    Settings.System.STATUS_BAR_LOGO_COLOR_PICKER, intHex);
            return true;
        } else if (preference == mStatusBarIconOrderLegacy) {
            SystemUtils.showSystemUiRestartDialog(getActivity());
            return true;
        }
        return false;
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == LOGO_CUSTOM_IMAGE_REQUEST
                && resultCode == Activity.RESULT_OK
                && data != null) {
            Uri imgUri = data.getData();
            if (imgUri != null) {
                String savedPath = StatusBarLogoImageUtils.saveLogoImage(
                        getActivity(), imgUri);
                if (savedPath != null) {
                    Settings.System.putStringForUser(
                            getActivity().getContentResolver(),
                            Settings.System.STATUS_BAR_LOGO_CUSTOM_IMAGE_URI,
                            savedPath,
                            UserHandle.USER_CURRENT);
                    updateCustomImagePrefSummary(savedPath);
                } else {
                    Toast.makeText(getContext(),
                            R.string.qs_header_image_error,
                            Toast.LENGTH_SHORT).show();
                }
            }
        }
    }

    private void updateCustomImagePrefVisibility() {
        if (mLogoCustomImage == null) return;
        int currentStyle = Settings.System.getIntForUser(
                getActivity().getContentResolver(),
                Settings.System.STATUS_BAR_LOGO_STYLE, 0,
                UserHandle.USER_CURRENT);
        updateCustomImagePrefVisibility(currentStyle);
    }

    private void updateCustomImagePrefVisibility(int style) {
        if (mLogoCustomImage == null) return;
        mLogoCustomImage.setVisible(style == LOGO_STYLE_CUSTOM);
        if (style == LOGO_STYLE_CUSTOM) {
            String path = Settings.System.getStringForUser(
                    getActivity().getContentResolver(),
                    Settings.System.STATUS_BAR_LOGO_CUSTOM_IMAGE_URI,
                    UserHandle.USER_CURRENT);
            updateCustomImagePrefSummary(path);
        }
    }

    private void updateCustomImagePrefSummary(String path) {
        if (mLogoCustomImage == null) return;
        mLogoCustomImage.setSummary(
                path != null && !path.isEmpty()
                        ? path
                        : getString(R.string.status_bar_logo_custom_image_pick_summary));
    }

    private void updateQuickPulldownSummary(int value) {
        String summary="";
        switch (value) {
            case PULLDOWN_DIR_NONE:
                summary = getResources().getString(
                    R.string.status_bar_quick_qs_pulldown_off);
                break;
            case PULLDOWN_DIR_ALWAYS:
                summary = getResources().getString(
                    R.string.status_bar_quick_qs_pulldown_always);
                break;
            case PULLDOWN_DIR_LEFT:
            case PULLDOWN_DIR_RIGHT:
                summary = getResources().getString(
                    R.string.status_bar_quick_qs_pulldown_summary,
                    getResources().getString(value == PULLDOWN_DIR_LEFT
                        ? R.string.status_bar_quick_qs_pulldown_summary_left
                        : R.string.status_bar_quick_qs_pulldown_summary_right));
                break;
        }
        mQuickPulldown.setSummary(summary);
    }

    private void updateColorPrefs(int logoColor) {
        if (mLogoColor != null) {
            mLogoColorPicker.setEnabled(logoColor == 2);
        }
    }

    @Override
    public boolean onPreferenceTreeClick(Preference preference) {
        if (preference != null && preference.getKey() != null) {
            VibrationUtils.triggerVibration(getContext(), 3);
        }
        if (preference == mLogoCustomImage) {
            try {
                Intent intent = new Intent(Intent.ACTION_PICK,
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
                intent.setType("image/*");
                startActivityForResult(intent, LOGO_CUSTOM_IMAGE_REQUEST);
            } catch (Exception e) {
                Toast.makeText(getContext(),
                        R.string.quick_settings_header_needs_gallery,
                        Toast.LENGTH_LONG).show();
            }
            return true;
        }
        if (CUSTOM_CARRIER_LABEL.equals(preference.getKey())) {
            final ContentResolver resolver = getActivity().getContentResolver();

            AlertDialog.Builder alert = new AlertDialog.Builder(getActivity());
            alert.setTitle(R.string.custom_carrier_label_title);
            alert.setMessage(R.string.custom_carrier_label_dialog_message);

            LinearLayout container = new LinearLayout(getActivity());
            container.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(55, 20, 55, 20);

            final EditText input = new EditText(getActivity());
            input.setText(TextUtils.isEmpty(mCustomCarrierText) ? "" : mCustomCarrierText);
            input.setSelection(input.getText().length());
            input.setLayoutParams(lp);
            input.setGravity(Gravity.START | Gravity.TOP);
            container.addView(input);
            alert.setView(container);

            alert.setPositiveButton(getString(android.R.string.ok),
                    new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            String value = input.getText().toString();
                            Settings.System.putStringForUser(resolver,
                                    CUSTOM_CARRIER_LABEL, value, UserHandle.USER_CURRENT);
                            updateCustomCarrierTextSummary();
                        }
                    });
            alert.setNegativeButton(getString(android.R.string.cancel), null);
            alert.show();
            return true;
        }
        return super.onPreferenceTreeClick(preference);
    }

    private void updateCustomCarrierTextSummary() {
        if (mCustomCarrierTextPref == null) return;
        mCustomCarrierText = Settings.System.getStringForUser(
                getActivity().getContentResolver(),
                CUSTOM_CARRIER_LABEL, UserHandle.USER_CURRENT);
        if (TextUtils.isEmpty(mCustomCarrierText)) {
            mCustomCarrierTextPref.setSummary(R.string.custom_carrier_label_summary);
        } else {
            mCustomCarrierTextPref.setSummary(mCustomCarrierText);
        }
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.LUNARIS;
    }

    // The old order applied only on the start side. Migrate before inflating the list
    // so its summary and checked entry agree with SystemUI on the first visit.
    private static void migrateWeatherPosition(ContentResolver resolver) {
        final int user = UserHandle.USER_CURRENT;
        final String legacyKey = "status_bar_weather_order";
        final String positionKey = "status_bar_weather_position";
        int order = Settings.System.getIntForUser(resolver, legacyKey, 0, user);
        if (order != 1 && order != 2) return;
        if (Settings.System.getIntForUser(resolver, positionKey, 0, user) == 0) {
            int position = order == 1 ? 3 : 2;
            if (!Settings.System.putIntForUser(resolver, positionKey, position, user)) return;
        }
        Settings.System.putIntForUser(resolver, legacyKey, 0, user);
    }

    private void updateWeatherVisibility(String mode, String screens) {
        boolean enabled = !"0".equals(mode);
        boolean home = enabled && !"1".equals(screens);
        boolean lock = enabled && !"0".equals(screens);
        findPreference("status_bar_weather_position").setVisible(enabled);
        findPreference("status_bar_weather_screens").setVisible(enabled);
        findPreference("status_bar_weather_horizontal_offset").setVisible(home);
        findPreference("status_bar_weather_vertical_offset").setVisible(home);
        findPreference("status_bar_weather_lock_horizontal_offset").setVisible(lock);
        findPreference("status_bar_weather_lock_vertical_offset").setVisible(lock);
        findPreference("status_bar_weather_text_size").setVisible("1".equals(mode) || "2".equals(mode));
        findPreference("status_bar_weather_icon_size").setVisible("1".equals(mode) || "3".equals(mode));
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.lunaris_settings_status_bar) {

                @Override
                public List<String> getNonIndexableKeys(Context context) {
                    List<String> keys = super.getNonIndexableKeys(context);

                    int mode = Settings.System.getIntForUser(context.getContentResolver(),
                            "status_bar_weather", 0, UserHandle.USER_CURRENT);
                    if (mode == 0) keys.add("status_bar_weather_position");
                    int screens = Settings.System.getIntForUser(context.getContentResolver(),
                            "status_bar_weather_screens", 0, UserHandle.USER_CURRENT);
                    if (mode == 0) keys.add("status_bar_weather_screens");
                    if (mode == 0 || screens == 1) {
                        keys.add("status_bar_weather_horizontal_offset");
                        keys.add("status_bar_weather_vertical_offset");
                    }
                    if (mode == 0 || screens == 0) {
                        keys.add("status_bar_weather_lock_horizontal_offset");
                        keys.add("status_bar_weather_lock_vertical_offset");
                    }
                    if (mode == 0 || mode == 3) keys.add("status_bar_weather_text_size");
                    if (mode == 0 || mode == 2) keys.add("status_bar_weather_icon_size");
                    if (!TelephonyUtils.isVoiceCapable(context)) {
                        keys.add(COLOROS_IMS_ICONS);
                        keys.add(CARRIER_NAME);
                        keys.add(CUSTOM_CARRIER_LABEL);
                    }
                    return keys;
                }
            };
}
