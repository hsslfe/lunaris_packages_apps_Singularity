package org.lunaris.settings.fragments;

import androidx.preference.Preference;

import com.android.settings.R;
import com.android.settings.gestures.SystemNavigationGestureSettings;

import org.lunaris.settings.fragments.lockscreen.PulseSettings;

/** Extend the Singularity entry point without changing the platform navigation page. */
public final class NavigationSettings extends SystemNavigationGestureSettings {
    @Override
    public void updateCandidates() {
        super.updateCandidates();
        Preference arrow = new Preference(getPreferenceScreen().getContext());
        arrow.setKey("lunaris_back_arrow_picker");
        arrow.setTitle(R.string.lba_title);
        arrow.setSummary(R.string.lba_summary);
        arrow.setFragment(org.lunaris.settings.backarrow.BackArrowSettingsFragment.class.getName());
        arrow.setOrder(199);
        getPreferenceScreen().addPreference(arrow);

        Preference pulse = new Preference(getPreferenceScreen().getContext());
        pulse.setKey("navigation_pulse");
        pulse.setTitle(R.string.pulse_settings_title);
        pulse.setSummary(R.string.pulse_navigation_summary);
        pulse.setFragment(PulseSettings.class.getName());
        pulse.setOrder(200);
        getPreferenceScreen().addPreference(pulse);
    }
}
