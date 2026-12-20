/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.fragments.notifications;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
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
import com.android.internal.util.lunaris.VibrationUtils;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import java.util.List;

import org.lunaris.settings.utils.PreviewPage;

@SearchIndexable
public class LiquidIslandSettings extends SettingsPreferenceFragment {

    private LiquidIslandPreview mPreview;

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

        mPreview = new LiquidIslandPreview(context, replay);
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
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.liquid_island_settings);
    }

    @Override
    public boolean onPreferenceTreeClick(Preference preference) {
        if (preference != null && preference.getKey() != null) {
            VibrationUtils.triggerVibration(getContext(), 3);
        }
        return super.onPreferenceTreeClick(preference);
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.LUNARIS;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.liquid_island_settings) {

                @Override
                public List<String> getNonIndexableKeys(Context context) {
                    List<String> keys = super.getNonIndexableKeys(context);
                    keys.add("heads_up_liquid_island");
                    return keys;
                }
            };
}
