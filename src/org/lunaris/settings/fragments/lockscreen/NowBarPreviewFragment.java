// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.lockscreen;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import org.lunaris.settings.utils.PreviewPage;

public abstract class NowBarPreviewFragment extends SettingsPreferenceFragment {
    private NowBarPreview preview;

    protected abstract String previewProfile();

    @Override
    public void onViewCreated(View view, Bundle state) {
        super.onViewCreated(view, state);
        PreviewPage.attach(requireActivity(), view);
        ViewGroup viewport = view.requireViewById(android.R.id.list_container);
        viewport.setClipChildren(true);
        viewport.setClipToPadding(true);
        PreviewPage.clip(viewport);
        getListView().setNestedScrollingEnabled(false);
        getListView().setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        getListView().setItemAnimator(null);
        View header = setPinnedHeaderView(R.layout.now_bar_preview);
        NowBarPreview card = header.requireViewById(R.id.now_bar_preview);
        preview = card;
        card.configure(previewProfile());
        int fullHeight = card.getLayoutParams().height;
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int available = b - t - v.getPaddingTop() - v.getPaddingBottom();
            int height = Math.max(0, Math.min(fullHeight, available / 2
                    - header.getPaddingTop() - header.getPaddingBottom()));
            if (card.getLayoutParams().height != height) {
                card.getLayoutParams().height = height;
                card.requestLayout();
            }
        });
    }

    @Override public void onResume() {
        super.onResume();
        if (preview != null) preview.startPreview();
    }

    @Override public void onPause() {
        if (preview != null) preview.stopPreview();
        super.onPause();
    }

    @Override public void onDestroyView() {
        if (preview != null) preview.stopPreview();
        preview = null;
        super.onDestroyView();
    }
}
