// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.utils;

import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import android.view.WindowInsets;

import com.android.settings.R;
import com.google.android.material.appbar.AppBarLayout;

/** Keep preview pages within the collapsed Settings viewport. */
public final class PreviewPage {
    private PreviewPage() {}

    public static void attach(Activity activity, View page) {
        View header = activity.findViewById(R.id.app_bar);
        if (header instanceof AppBarLayout) {
            AppBarLayout bar = (AppBarLayout) header;
            bar.setExpanded(false, false);
            // The host may restore its expanded state when the toolbar is first measured.
            page.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int t, int r, int b,
                        int oldL, int oldT, int oldR, int oldB) {
                    v.removeOnLayoutChangeListener(this);
                    bar.setExpanded(false, false);
                }
            });
        }
        // Compose pages already apply navigation bar insets to their own content.
        if (page instanceof androidx.compose.ui.platform.ComposeView) return;
        int bottom = page.getPaddingBottom();
        page.setOnApplyWindowInsetsListener((v, insets) -> {
            int nav = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(),
                    bottom + nav + Math.round(8 * v.getResources().getDisplayMetrics().density));
            return insets;
        });
    }

    // Explicit local bounds also crop translated rows during overscroll and item animations.
    public static void clip(View list) {
        list.setNestedScrollingEnabled(false);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                v.setClipBounds(new Rect(0, 0, r - l, b - t)));
    }
}
