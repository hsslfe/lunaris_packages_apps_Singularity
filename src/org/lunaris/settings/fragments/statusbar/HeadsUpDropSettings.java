/*
 * Copyright (C) 2026 MistOS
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

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.preference.Preference;
import androidx.recyclerview.widget.RecyclerView;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;

import org.lunaris.settings.utils.PreviewPage;

public class HeadsUpDropSettings extends SettingsPreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    private static final String KEY_ORIGIN = "lunaris_heads_up_drop_origin";
    private static final String KEY_CUSTOM_X = "lunaris_heads_up_drop_custom_x";

    private static final int ORIGIN_CUSTOM = 6;

    private Preference mCustomX;
    private HeadsUpDropPreview mPreview;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle state) {
        View preferences = super.onCreateView(inflater, container, state);
        Context context = inflater.getContext();
        float density = getResources().getDisplayMetrics().density;
        int margin = Math.round(16 * density);
        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        PreviewPage.attach(requireActivity(), page);

        Button replay = new Button(context);
        replay.setText(R.string.unlock_replay);
        replay.setAllCaps(false);
        replay.setTextColor(context.getColor(android.R.color.system_accent1_100));
        replay.setMinWidth(Math.round(120 * density));
        replay.setMinHeight(Math.round(48 * density));
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(context.getColor(android.R.color.system_accent1_800));
        fill.setCornerRadius(32 * density);
        replay.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33ffffff), fill, null));

        mPreview = new HeadsUpDropPreview(context, replay);
        LinearLayout.LayoutParams card = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        card.setMargins(margin, margin / 2, margin, margin / 2);
        page.addView(mPreview, card);
        LinearLayout.LayoutParams button = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        button.gravity = Gravity.CENTER_HORIZONTAL;
        button.bottomMargin = margin / 2;
        page.addView(replay, button);

        // Clip a stationary parent so the spring translates only the rows inside it.
        FrameLayout viewport = new FrameLayout(context);
        PreviewPage.clip(viewport);
        viewport.addView(preferences, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        page.addView(viewport, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return page;
    }

    @Override
    public void onViewCreated(View view, Bundle state) {
        super.onViewCreated(view, state);
        RecyclerView rows = getListView();
        rows.setNestedScrollingEnabled(false);
        rows.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        rows.setItemAnimator(null);
        rows.setPaddingRelative(rows.getPaddingStart(), 0, rows.getPaddingEnd(),
                rows.getPaddingBottom());
        rows.setClipToPadding(true);
    }

    @Override
    public void onResume() {
        super.onResume();
        mPreview.resumePreview();
    }

    @Override
    public void onPause() {
        mPreview.pausePreview();
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        mPreview = null;
        super.onDestroyView();
    }

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        addPreferencesFromResource(R.xml.heads_up_drop_settings);

        for (String key : new String[] { KEY_ORIGIN }) {
            Preference pref = findPreference(key);
            if (pref != null) {
                pref.setOnPreferenceChangeListener(this);
            }
        }

        mCustomX = findPreference(KEY_CUSTOM_X);
        updateCustomXVisibility(Settings.Secure.getIntForUser(getContentResolver(), KEY_ORIGIN,
                0, UserHandle.USER_CURRENT));
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        String key = preference.getKey();
        if (KEY_ORIGIN.equals(key)) {
            try {
                updateCustomXVisibility(Integer.parseInt(String.valueOf(newValue)));
            } catch (NumberFormatException ignored) {
            }
        }
        return true;
    }

    private void updateCustomXVisibility(int origin) {
        if (mCustomX != null) {
            mCustomX.setVisible(origin == ORIGIN_CUSTOM);
        }
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.LUNARIS;
    }
}
