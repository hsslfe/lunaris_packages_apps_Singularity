/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.utils;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import com.android.settings.R;
import java.util.function.Consumer;

/** Top-docked, view-lifecycle-owned appearance preview outside the preference list. */
public final class FixedAppearancePreview {
    private LinearLayout root;
    private ViewGroup listContainer;
    private boolean originalClipChildren;
    private boolean originalClipToPadding;
    private FrameLayout dock;
    private View content;
    private int layout;
    private boolean island;
    private Consumer<View> renderer;

    public void attach(View fragmentView) {
        attach(fragmentView, false);
    }

    public void attachIsland(View fragmentView) {
        attach(fragmentView, true);
    }

    private void attach(View fragmentView, boolean framedIsland) {
        detach();
        island = framedIsland;
        View container = fragmentView.findViewById(R.id.container_material);
        if (!(container instanceof LinearLayout)) return;
        LinearLayout parent = (LinearLayout) container;
        View list = parent.findViewById(android.R.id.list_container);
        if (!(list instanceof ViewGroup) || list.getParent() != parent
                || parent.getOrientation() != LinearLayout.VERTICAL) return;
        root = parent;
        android.content.Context host = parent.getContext();
        while (host instanceof android.content.ContextWrapper && !(host instanceof android.app.Activity)) {
            host = ((android.content.ContextWrapper) host).getBaseContext();
        }
        if (host instanceof android.app.Activity) {
            PreviewPage.attach((android.app.Activity) host, parent);
        }
        PreviewPage.clip(list);
        View rows = list.findViewById(R.id.recycler_view);
        if (rows != null) {
            if (island) {
                // Settings translates the RecyclerView during spring overscroll.
                // Only the stationary container above should clip the animation.
                rows.setNestedScrollingEnabled(false);
                rows.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
            } else {
                PreviewPage.clip(rows);
            }
        }
        listContainer = (ViewGroup) list;
        originalClipChildren = listContainer.getClipChildren();
        originalClipToPadding = listContainer.getClipToPadding();
        // Keep scrolling preferences inside their own viewport below the preview.
        listContainer.setClipChildren(true);
        listContainer.setClipToPadding(true);
        mount();
    }

    public void set(int resource, Consumer<View> bind) {
        if (layout != resource) {
            if (dock != null && content != null) dock.removeView(content);
            content = null;
        }
        layout = resource;
        renderer = bind;
        mount();
    }

    public void refresh() {
        if (content != null && renderer != null) renderer.accept(content);
    }

    private int dp(Context context, float value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }

    private void mount() {
        if (root == null || listContainer == null || layout == 0 || renderer == null) return;
        if (dock == null) {
            Context context = root.getContext();
            dock = new FrameLayout(context);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (island) {
                lp.setMargins(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
                // Keep the Pulse stroke above the glow, without covering the Settings surface.
                Drawable outline = context.getDrawable(R.drawable.pulse_preview_background);
                if (outline instanceof GradientDrawable) {
                    ((GradientDrawable) outline.mutate()).setColor(Color.TRANSPARENT);
                    dock.setForeground(outline);
                }
            } else {
                lp.setMargins(dp(context, 12), dp(context, 4), dp(context, 12), dp(context, 20));
            }
            // A normal sibling before the list reserves space in layout. No
            // translation, elevated overlay or per-frame positioning is needed.
            root.addView(dock, root.indexOfChild(listContainer), lp);
        }
        if (content == null) {
            content = LayoutInflater.from(dock.getContext()).inflate(layout, dock, false);
            dock.addView(content);
        }
        refresh();
    }

    public void detach() {
        if (dock != null && dock.getParent() instanceof ViewGroup) {
            ((ViewGroup) dock.getParent()).removeView(dock);
        }
        if (listContainer != null) {
            listContainer.setClipChildren(originalClipChildren);
            listContainer.setClipToPadding(originalClipToPadding);
        }
        dock = null;
        content = null;
        listContainer = null;
        root = null;
    }
}
