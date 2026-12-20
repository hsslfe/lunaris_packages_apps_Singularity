/*
 * Copyright (C) 2022 Project Kaleidoscope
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

import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;
import android.widget.Toast;

import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;

import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto;

import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;

public class StatusbarLyricSettings extends SettingsPreferenceFragment {

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        addPreferencesFromResource(R.xml.status_bar_lyric_settings);
        final ListPreference sources = findPreference("status_bar_lyric_sources");
        final EditTextPreference custom = findPreference("status_bar_lyric_custom_sources");
        if (sources != null && custom != null) {
            custom.setText(Settings.Secure.getStringForUser(getContentResolver(),
                    custom.getKey(), UserHandle.USER_CURRENT));
            custom.setVisible("custom".equals(sources.getValue()));
            sources.setOnPreferenceChangeListener((preference, value) -> {
                custom.setVisible("custom".equals(value));
                return true;
            });
            custom.setOnPreferenceChangeListener((preference, value) -> {
                final String input = String.valueOf(value).trim();
                if (!validSources(input)) {
                    Toast.makeText(requireContext(), R.string.shared_lyric_invalid_sources,
                            Toast.LENGTH_SHORT).show();
                    return false;
                }
                return Settings.Secure.putStringForUser(getContentResolver(), custom.getKey(),
                        input, UserHandle.USER_CURRENT);
            });
        }
    }

    private static boolean validSources(String input) {
        if (input.isEmpty()) return true;
        String[] endpoints = input.split(";", -1);
        if (endpoints.length > 4) return false;
        for (String endpoint : endpoints) {
            try {
                java.net.URI uri = new java.net.URI(endpoint.trim());
                if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                        || uri.getUserInfo() != null || uri.getQuery() != null
                        || uri.getFragment() != null) return false;
            } catch (java.net.URISyntaxException e) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.LUNARIS;
    }
}
