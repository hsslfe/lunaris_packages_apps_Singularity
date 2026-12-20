/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.fragments.lockscreen;

import com.android.settings.R;

public final class NowBarOtherAppearanceSettings extends NowBarAppearanceSettings {
    @Override protected int xmlResource() { return R.xml.lunaris_now_bar_other_appearance; }
    @Override protected String contourProfile() { return "other"; }
}
