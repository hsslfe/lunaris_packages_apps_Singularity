// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.preview;

import android.app.AlertDialog;
import android.content.Context;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import org.lunaris.settings.preferences.LineageSecureSettingsStore;
import android.widget.Switch;
import android.widget.TextView;

import com.android.settings.R;

import org.lunaris.settings.preferences.SystemSettingListPreference;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Preview shared-page choices without replacing the host's change listener or data store. */
public final class EffectPreference extends SystemSettingListPreference {
    private AlertDialog dialog;
    private int selection;
    private final Map<String, Object> options = new HashMap<>();

    public EffectPreference(Context context, AttributeSet attrs) { super(context, attrs); }

    private int read(String key, int fallback) {
        return Settings.System.getInt(getContext().getContentResolver(), key, fallback);
    }

    private int dp(int value) {
        return Math.round(getContext().getResources().getDisplayMetrics().density * value);
    }

    @Override protected void onClick() {
        if (dialog != null || getEntries() == null) return;
        Context context = getContext();
        options.clear();
        selection = Math.max(0, findIndexOfValue(getValue()));
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        EffectView sample = new EffectView(context, getKey());
        int height = Math.min(dp(168), context.getResources().getDisplayMetrics().heightPixels/5);
        root.addView(sample, -1, height);
        ScrollView scroll = new ScrollView(context);
        LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setPadding(dp(16), 0, dp(16), dp(8));
        scroll.addView(controls);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1));
        boolean off = EffectView.OFF.equals(getKey());
        int speed = read(EffectView.SPEED, 0);
        boolean shuffle = read(EffectView.SHUFFLE, 0) == 1;
        options.put(EffectView.SPEED, speed);
        options.put(EffectView.SHUFFLE, shuffle);
        if (EffectView.MEDIA.equals(getKey())) {
            options.put("media_squiggle_animation", Settings.Secure.getInt(
                    context.getContentResolver(), "media_squiggle_animation", 1));
        }
        boolean volume = EffectView.VOLUME.equals(getKey());
        LineageSecureSettingsStore lineage = new LineageSecureSettingsStore(context.getContentResolver());
        String left = "volume_panel_on_left";
        String position = "volume_panel_vertical_position";
        if (volume) {
            options.put(left, lineage.getBoolean(left, false));
            options.put(position, Settings.Secure.getInt(context.getContentResolver(), position, 50));
        }
        Map<String, Object> initial = new HashMap<>(options);
        Runnable refresh = () -> {
            sample.update(selection, options);
            if (dialog != null && dialog.isShowing()) {
                boolean dirty = findIndexOfValue(getValue()) != selection ||
                        !initial.equals(options);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(dirty);
            }
        };
        if (off) {
            TextView title = new TextView(context);
            title.setText(R.string.lunaris_preview_speed);
            controls.addView(title);
            RadioGroup speeds = new RadioGroup(context);
            speeds.setOrientation(LinearLayout.HORIZONTAL);
            int[] names = {R.string.lunaris_preview_quick, R.string.pulse_speed_normal,
                    R.string.pulse_speed_slow};
            int[] values = {1, 0, 2};
            for (int i=0;i<3;i++) {
                RadioButton button = new RadioButton(context);
                button.setId(View.generateViewId());
                button.setText(names[i]);
                button.setMinHeight(dp(48));
                int value = values[i];
                button.setChecked(speed==value);
                button.setOnClickListener(v -> {
                    options.put(EffectView.SPEED,value);
                    refresh.run();
                });
                speeds.addView(button,new RadioGroup.LayoutParams(0,-2,1));
            }
            controls.addView(speeds);
            Switch toggle = new Switch(context);
            toggle.setText(R.string.lunaris_preview_shuffle);
            toggle.setMinHeight(dp(48));
            toggle.setChecked(shuffle);
            toggle.setOnCheckedChangeListener((v, checked) -> {
                options.put(EffectView.SHUFFLE,checked);
                refresh.run();
            });
            controls.addView(toggle);
            TextView summary = new TextView(context);
            summary.setText(R.string.lunaris_preview_shuffle_summary);
            controls.addView(summary);
        }
        RadioGroup choices = new RadioGroup(context);
        for (int i=0;i<getEntries().length;i++) {
            int index = i;
            RadioButton choice = new RadioButton(context);
            choice.setId(View.generateViewId());
            choice.setGravity(Gravity.CENTER_VERTICAL);
            choice.setMinHeight(dp(48));
            choice.setText(getEntries()[i]);
            choice.setChecked(selection==index);
            choice.setOnClickListener(v -> {
                selection = index;
                refresh.run();
            });
            choices.addView(choice, -1,-2);
        }
        controls.addView(choices);
        if (volume) {
            Switch side = new Switch(context);
            side.setText(R.string.volume_panel_on_left_title);
            side.setChecked((boolean) options.get(left));
            side.setMinHeight(dp(48));
            side.setOnCheckedChangeListener((v,checked) -> {
                options.put(left,checked);
                refresh.run();
            });
            controls.addView(side);
            TextView description = new TextView(context);
            description.setText(R.string.volume_panel_vertical_position_title);
            controls.addView(description);
            SeekBar slider = new SeekBar(context);
            slider.setContentDescription(description.getText());
            slider.setMax(100);
            slider.setProgress((int) options.get(position));
            slider.setMinimumHeight(dp(48));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int value, boolean user) {
                    if (user) {
                        options.put(position,value);
                        refresh.run();
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar bar) {}
                @Override public void onStopTrackingTouch(SeekBar bar) {}
            });
            controls.addView(slider);
        }
        dialog = new AlertDialog.Builder(context)
                .setTitle(getTitle()).setView(root)
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(R.string.apply,(d,which) -> {
                    String value = getEntryValues()[selection].toString();
                    if (!Objects.equals(getValue(),value)) {
                        if (!callChangeListener(value)) return;
                        setValue(value);
                    }
                    if (volume) {
                        if (!Objects.equals(initial.get(left),options.get(left)))
                            lineage.putBoolean(left,(boolean) options.get(left));
                        if (!Objects.equals(initial.get(position),options.get(position)))
                            Settings.Secure.putInt(context.getContentResolver(),position,(int) options.get(position));
                    }
                    if (off) {
                        Settings.System.putInt(context.getContentResolver(),EffectView.SPEED,
                                (int) options.get(EffectView.SPEED));
                        Settings.System.putInt(context.getContentResolver(),EffectView.SHUFFLE,
                                (boolean) options.get(EffectView.SHUFFLE) ? 1 : 0);
                    }
                }).create();
        dialog.setOnDismissListener(d -> { if (dialog==d) dialog=null; });
        dialog.show();
        refresh.run();
    }

    @Override public void onDetached() {
        if (dialog != null) dialog.dismiss();
        dialog = null;
        super.onDetached();
    }
}
