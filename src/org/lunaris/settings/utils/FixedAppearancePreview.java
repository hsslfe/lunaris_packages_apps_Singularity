/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.utils;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.TypedArray;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import com.android.settings.R;
import java.util.function.Consumer;

/** Bottom-docked, view-lifecycle-owned appearance preview outside the preference list. */
public final class FixedAppearancePreview {
    private LinearLayout root;
    private FrameLayout dock;
    private View content;
    private int layout;
    private Consumer<View> renderer;
    private ViewTreeObserver observer;
    private final Rect visible = new Rect();
    private final ViewTreeObserver.OnPreDrawListener position = () -> {
        if (root != null && dock != null && root.getLocalVisibleRect(visible)) {
            // The expanded collapsing toolbar can extend the list beyond the viewport.
            float y = -Math.max(0, root.getHeight() - visible.bottom);
            if (dock.getTranslationY() != y) dock.setTranslationY(y);
        }
        return true;
    };

    public void attach(View fragmentView) {
        detach();
        View container = fragmentView.findViewById(R.id.container_material);
        if (!(container instanceof LinearLayout)) return;
        LinearLayout parent = (LinearLayout) container;
        View list = parent.findViewById(android.R.id.list_container);
        if (list == null || list.getParent() != parent
                || parent.getOrientation() != LinearLayout.VERTICAL) return;
        root = parent;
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
        if (root == null || layout == 0 || renderer == null) return;
        if (dock == null) {
            Context context = root.getContext();
            dock = new FrameLayout(context);
            dock.setElevation(dp(context, 3));
            TypedArray a = context.obtainStyledAttributes(new int[]{android.R.attr.colorBackground});
            int base;
            try {
                boolean night = (context.getResources().getConfiguration().uiMode
                        & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
                base = a.getColor(0, night ? 0xff101014 : 0xfff5f5f8);
            } finally {
                a.recycle();
            }
            GradientDrawable background = new GradientDrawable();
            background.setColor(base | 0xff000000);
            background.setCornerRadius(dp(context, 20));
            dock.setBackground(background);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(context, 12), dp(context, 4), dp(context, 12), dp(context, 8));
            View list = root.findViewById(android.R.id.list_container);
            root.addView(dock, root.indexOfChild(list) + 1, lp);
            observer = root.getViewTreeObserver();
            observer.addOnPreDrawListener(position);
        }
        if (content == null) {
            content = LayoutInflater.from(dock.getContext()).inflate(layout, dock, false);
            dock.addView(content);
        }
        refresh();
    }

    public void detach() {
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(position);
        observer = null;
        if (dock != null && dock.getParent() instanceof ViewGroup) {
            ((ViewGroup) dock.getParent()).removeView(dock);
        }
        dock = null;
        content = null;
        root = null;
    }
}
