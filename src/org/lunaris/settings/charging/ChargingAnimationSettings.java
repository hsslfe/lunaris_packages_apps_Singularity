package org.lunaris.settings.charging;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.android.internal.logging.nano.MetricsProto;
import com.android.internal.util.lunaris.ThemeUtils;
import com.android.settings.R;
import com.android.settings.core.InstrumentedFragment;
import com.android.settings.core.SubSettingLauncher;
import com.android.settingslib.charging.BlissChargingAnimationView;
import com.android.settingslib.charging.ChargingSketchView;
import com.android.settingslib.charging.RrChargingStyles;
import com.android.settingslib.charging.RrChargingView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ChargingAnimationSettings extends InstrumentedFragment {
    private static final String SETTING = RrChargingStyles.SETTING;
    private static final String PREVIEW = RrChargingStyles.PREVIEW;
    private static final String OVERLAY_PREFIX = "com.android.systemui.charging_animation.";
    private static final String NONE = "none";
    private static final String RR = "rr";
    private static final String MAKERS = "makers";
    private static final String ROMS = "roms";
    private static final long REPLAY_MS = 700;

    private static final Style[] STYLES = {
        new Style("rr_neon", RR, R.string.charging_style_rr_neon, R.string.charging_source_rr),
        new Style("rr_defib", RR, R.string.charging_style_rr_defib, R.string.charging_source_rr),
        new Style("rr_pulse", RR, R.string.charging_style_rr_pulse, R.string.charging_source_rr),
        new Style("rr_lightning", RR, R.string.charging_style_rr_lightning,
                R.string.charging_source_rr),
        new Style("pixel", MAKERS, R.string.charging_style_pixel, R.string.charging_source_android),
        new Style("oneplus", MAKERS, R.string.charging_style_oneplus, R.string.charging_source_oneplus),
        new Style("oneui", MAKERS, R.string.charging_style_oneui, R.string.charging_source_samsung),
        new Style("hyperos", MAKERS, R.string.charging_style_hyperos, R.string.charging_source_xiaomi),
        new Style("originos", MAKERS, R.string.charging_style_originos, R.string.charging_source_vivo),
        new Style("supercharge", MAKERS, R.string.charging_style_supercharge,
                R.string.charging_source_huawei),
        new Style("moto", MAKERS, R.string.charging_style_moto, R.string.charging_source_moto),
        new Style("nothing", MAKERS, R.string.charging_style_nothing, R.string.charging_source_nothing),
        new Style("bliss_flash", ROMS, R.string.charging_style_bliss_flash,
                R.string.charging_source_bliss),
        new Style("bliss_glow", ROMS, R.string.charging_style_bliss_glow, R.string.charging_source_bliss),
        new Style("bliss_battery", ROMS, R.string.charging_style_bliss_battery,
                R.string.charging_source_bliss),
    };

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mLoader = Executors.newSingleThreadExecutor();
    private final List<Style> mStyles = new ArrayList<>();
    private final List<Speed> mSpeeds = new ArrayList<>();
    private final List<TextView> mSpeedChips = new ArrayList<>();
    private ChargingUi mUi;
    private Context mThemed;
    private ChargingStageView mStage;
    private TextView mName;
    private TextView mSource;
    private MaterialButtonToggleGroup mTabs;
    private Adapter mAdapter;
    private MaterialButton mApply;
    private MaterialButton mTry;
    private TextView mEffectsState;
    private MaterialSwitch mSwitch;
    private MaterialSwitch mAlways;
    private Slider mDim;
    private TextView mDimLabel;
    private boolean mSavedAlways;
    private int mSavedDim;
    private String mStyle;
    private String mApplied;
    private String mGroup;
    private int mSpeed;
    private int mGeneration;

    public static String selected(Context context) {
        if (Settings.System.getIntForUser(context.getContentResolver(),
                Settings.System.CHARGING_ANIMATION, 1, UserHandle.USER_CURRENT) == 0) return NONE;
        String style = Settings.System.getStringForUser(context.getContentResolver(), SETTING,
                UserHandle.USER_CURRENT);
        if (find(style) != null) return style;
        ThemeUtils themes = new ThemeUtils(context);
        for (String key : new String[] {"moto", "nothing"}) {
            if (themes.isOverlayEnabled(OVERLAY_PREFIX + key)) return key;
        }
        return "pixel";
    }

    public static String currentName(Context context) {
        Style style = find(selected(context));
        return context.getString(style != null ? style.name : R.string.charging_off);
    }

    private static Style find(String key) {
        for (Style style : STYLES) {
            if (style.key.equals(key)) {
                return style;
            }
        }
        return null;
    }

    private static boolean isAvailable(Context context, String key) {
        switch (key) {
            case "moto":
            case "nothing":
                try {
                    context.getPackageManager().getPackageInfo(OVERLAY_PREFIX + key, 0);
                    return true;
                } catch (PackageManager.NameNotFoundException e) {
                    return false;
                }
            default:
                return true;
        }
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.LUNARIS;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle state) {
        return inflater.inflate(R.layout.remixer_charging_animation, container, false);
    }

    @Override
    public void onViewCreated(View root, Bundle state) {
        super.onViewCreated(root, state);
        org.lunaris.settings.utils.PreviewPage.attach(requireActivity(), root);
        org.lunaris.settings.utils.PreviewPage.clip(root.findViewById(R.id.charging_scroll));
        requireActivity().setTitle(R.string.charging_animation_title);
        mStyles.clear();
        mSpeeds.clear();
        mSpeedChips.clear();
        mUi = new ChargingUi(requireContext());
        mThemed = new ContextThemeWrapper(requireContext(),
                com.google.android.material.R.style.Theme_Material3_DynamicColors_DayNight);
        for (Style style : STYLES) {
            if (isAvailable(requireContext(), style.key)) {
                mStyles.add(style);
            }
        }
        mApplied = selected(requireContext());
        Style current = find(mApplied);
        mStyle = current != null ? current.key : NONE.equals(mApplied) ? NONE : mStyles.get(0).key;
        mGroup = current != null ? current.group : RR;

        mStage = requireView().findViewById(R.id.charging_phone);
        mName = requireView().findViewById(R.id.charging_name);
        mSource = requireView().findViewById(R.id.charging_source);
        stepButton(R.id.charging_prev, -1);
        stepButton(R.id.charging_next, 1);

        LinearLayout chips = requireView().findViewById(R.id.charging_chips);
        speeds();
        for (Speed speed : mSpeeds) {
            TextView chip = mUi.chip(mThemed, speed.chip, true);
            chip.setOnClickListener(v -> {
                mSpeed = speed.speed;
                update();
                play();
            });
            chips.addView(chip);
            mSpeedChips.add(chip);
        }
        mSpeed = mSpeeds.get(mSpeeds.size() - 1).speed;

        mTry = requireView().findViewById(R.id.charging_try);
        mTry.setStrokeColor(ColorStateList.valueOf(mUi.accent));
        mTry.setTextColor(mUi.accent);
        mTry.setOnClickListener(v -> previewFullScreen());

        mTabs = requireView().findViewById(R.id.charging_tabs);
        mTabs.check(tabFor(mGroup));
        mTabs.addOnButtonCheckedListener((group, id, checked) -> {
            if (checked) {
                mGroup = id == R.id.charging_tab_rr ? RR : id == R.id.charging_tab_makers ? MAKERS : ROMS;
                mAdapter.notifyDataSetChanged();
            }
        });
        RecyclerView grid = requireView().findViewById(R.id.charging_grid);
        grid.setLayoutManager(new GridLayoutManager(requireContext(), 3));
        mAdapter = new Adapter();
        grid.setAdapter(mAdapter);

        GradientDrawable dot = new GradientDrawable();
        dot.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        dot.setGradientCenter(0.5f, 0.8f);
        dot.setGradientRadius(26 * mUi.density);
        dot.setColors(new int[] {mUi.accent, 0xFF3A2A2E});
        dot.setShape(GradientDrawable.OVAL);
        requireView().findViewById(R.id.charging_effects_dot).setBackground(dot);
        mEffectsState = requireView().findViewById(R.id.charging_effects_state);
        requireView().findViewById(R.id.charging_effects).setOnClickListener(
                v -> new SubSettingLauncher(requireContext())
                        .setDestination(ChargingEffectsSettings.class.getName())
                        .setTitleRes(R.string.charging_effects_title)
                        .setSourceMetricsCategory(getMetricsCategory()).launch());

        mApply = requireView().findViewById(R.id.charging_apply);
        bindLockOptions();
        bindSwitch();
        mApply.setOnClickListener(v -> {
            try {
                apply();
            } catch (SecurityException e) {
                android.util.Log.w("ChargingSettings", "Cannot save preferences", e);
            }
            if (mApply.isEnabled()) {
                android.widget.Toast.makeText(requireContext(), R.string.charging_save_error,
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        update();
    }

    private void bindLockOptions() {
        var resolver = requireContext().getContentResolver();
        mSavedAlways = Settings.System.getIntForUser(resolver,
                RrChargingStyles.ALWAYS_ON_LOCKSCREEN, 0, UserHandle.USER_CURRENT) != 0;
        mSavedDim = Math.max(0, Math.min(100, Settings.System.getIntForUser(resolver,
                RrChargingStyles.LOCKSCREEN_DIM, RrChargingStyles.DEFAULT_DIM, UserHandle.USER_CURRENT)));
        mAlways = requireView().findViewById(R.id.charging_always_lock);
        mAlways.setChecked(mSavedAlways);
        mAlways.setOnCheckedChangeListener((button, checked) -> updateLockOptions());
        mDimLabel = requireView().findViewById(R.id.charging_dim_label);
        mDim = requireView().findViewById(R.id.charging_dim_slider);
        mDim.setValueTo(100f);
        mDim.setStepSize(1f);
        mDim.setValue(mSavedDim);
        mDim.setLabelFormatter(value -> Math.round(value) + "%");
        mDim.addOnChangeListener((slider, value, fromUser) -> updateLockOptions());
    }

    private void bindSwitch() {
        mSwitch = requireView().findViewById(R.id.charging_enabled);
        mSwitch.setShowText(false);
        mSwitch.setContentDescription(getString(R.string.charging_animation_switch));
        mSwitch.setChecked(!NONE.equals(mStyle));
        mSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (checked == !NONE.equals(mStyle)) {
                return;
            }
            if (checked) {
                Style applied = find(mApplied);
                choose(applied != null ? applied : mStyles.get(0));
                return;
            }
            mStyle = NONE;
            update();
            play();
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        mEffectsState.setText(ChargingEffectsSettings.summary(requireContext()));
        play();
    }

    @Override
    public void onPause() {
        super.onPause();
        mGeneration++;
        mHandler.removeCallbacksAndMessages(null);
        mStage.setEffect(null);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        mLoader.shutdownNow();
    }

    private int tabFor(String group) {
        return RR.equals(group) ? R.id.charging_tab_rr
                : MAKERS.equals(group) ? R.id.charging_tab_makers : R.id.charging_tab_roms;
    }

    private void stepButton(int id, int dir) {
        ImageButton button = requireView().findViewById(id);
        button.setBackground(mUi.shape(mUi.controlFill, 0, 18, 0));
        button.setImageTintList(ColorStateList.valueOf(mUi.foreground));
        button.setOnClickListener(v -> step(dir));
    }

    private void step(int dir) {
        Style current = find(mStyle);
        int i = current != null ? mStyles.indexOf(current) : -1;
        choose(mStyles.get(Math.floorMod(i + dir, mStyles.size())));
    }

    private void choose(Style style) {
        mStyle = style.key;
        if (!style.group.equals(mGroup)) {
            mGroup = style.group;
            mTabs.check(tabFor(mGroup));
        }
        if (mSwitch != null) {
            mSwitch.setChecked(true);
        }
        update();
        play();
    }

    private void speeds() {
        mSpeeds.add(new Speed(RrChargingView.SPEED_NORMAL, getString(R.string.charging_speed_normal),
                getString(R.string.charging_label_normal)));
        mSpeeds.add(new Speed(RrChargingView.SPEED_FAST, getString(R.string.charging_speed_fast),
                getString(R.string.charging_label_fast)));
        mSpeeds.add(new Speed(RrChargingView.SPEED_SUPER, getString(R.string.charging_speed_super),
                getString(R.string.charging_label_super)));
    }

    private Speed speed() {
        for (Speed speed : mSpeeds) {
            if (speed.speed == mSpeed) {
                return speed;
            }
        }
        return mSpeeds.get(0);
    }

    private void update() {
        Style style = find(mStyle);
        boolean on = style != null;
        mName.setText(on ? style.name : R.string.charging_off);
        mSource.setText(on ? style.source : R.string.charging_off_source);
        for (int i = 0; i < mSpeedChips.size(); i++) {
            mUi.setStageChip(mSpeedChips.get(i), mSpeeds.get(i).speed == mSpeed);
        }
        mTry.setEnabled(on);
        mAdapter.notifyDataSetChanged();
        updateLockOptions();
    }

    private void updateLockOptions() {
        boolean enabled = !NONE.equals(mStyle);
        requireView().findViewById(R.id.charging_lock_options)
                .setVisibility(enabled ? View.VISIBLE : View.GONE);
        boolean showDim = enabled && mAlways.isChecked();
        int dim = Math.round(mDim.getValue());
        mDim.setVisibility(showDim ? View.VISIBLE : View.GONE);
        mDimLabel.setVisibility(mDim.getVisibility());
        mDimLabel.setText(getString(R.string.charging_lock_dim_value, dim));
        mStage.setLockscreenDim(showDim ? dim : -1);
        boolean pending = !Objects.equals(mStyle, mApplied)
                || mAlways.isChecked() != mSavedAlways || dim != mSavedDim;
        mApply.setEnabled(pending);
        mApply.setText(pending ? R.string.charging_apply : R.string.charging_applied);
    }

    private void apply() {
        boolean enabled = !NONE.equals(mStyle);
        var resolver = requireContext().getContentResolver();
        int dim = Math.round(mDim.getValue());
        if (dim != mSavedDim && !Settings.System.putIntForUser(resolver,
                RrChargingStyles.LOCKSCREEN_DIM, dim, UserHandle.USER_CURRENT)) return;
        mSavedDim = dim;
        if (mSavedAlways != mAlways.isChecked() && !Settings.System.putIntForUser(resolver,
                RrChargingStyles.ALWAYS_ON_LOCKSCREEN, mAlways.isChecked() ? 1 : 0,
                UserHandle.USER_CURRENT)) return;
        mSavedAlways = mAlways.isChecked();
        if (Objects.equals(mStyle, mApplied)) {
            updateLockOptions();
            return;
        }
        if (enabled) {
            boolean overlay = "moto".equals(mStyle) || "nothing".equals(mStyle);
            ThemeUtils themes = new ThemeUtils(requireContext());
            String target = "com.android.systemui";
            String pkg = overlay ? OVERLAY_PREFIX + mStyle : target;
            if (overlay || themes.isOverlayEnabled(OVERLAY_PREFIX + "moto")
                    || themes.isOverlayEnabled(OVERLAY_PREFIX + "nothing")) {
                themes.setOverlayEnabled(ThemeUtils.OVERLAY_CATEGORY_CHARGING_ANIMATION, pkg, target);
            }
            // Overlay selections use Lunaris' original wired path.
            if (!Settings.System.putStringForUser(requireContext().getContentResolver(), SETTING,
                    overlay ? null : mStyle, UserHandle.USER_CURRENT)) return;
        }
        if (!Settings.System.putIntForUser(requireContext().getContentResolver(), Settings.System.CHARGING_ANIMATION,
                enabled ? 1 : 0, UserHandle.USER_CURRENT)) return;
        mApplied = selected(requireContext());
        update();
    }

    private void previewFullScreen() {
        if (find(mStyle) == null) {
            return;
        }
        Settings.System.putStringForUser(requireContext().getContentResolver(), PREVIEW,
                mStyle + ":" + SystemClock.uptimeMillis(), UserHandle.USER_CURRENT);
    }

    private void play() {
        int generation = ++mGeneration;
        mHandler.removeCallbacksAndMessages(null);
        mStage.setStatus(null);
        if (find(mStyle) == null) {
            mStage.setEffect(null);
            mStage.setStatus(getString(R.string.charging_off_source));
            return;
        }
        Runnable again = () -> {
            if (generation == mGeneration) {
                mHandler.postDelayed(this::play, REPLAY_MS);
            }
        };
        int level = ChargingUi.batteryLevel(requireContext());
        RrChargingView drawn = RrChargingStyles.drawn(requireContext(), mStyle);
        if (drawn != null) {
            drawn.setLevel(level);
            drawn.setSpeed(mSpeed);
            drawn.setLabel(speed().label);
            drawn.setPortX(0.5f);
            drawn.setPortY(1f);
            mStage.setEffect(drawn);
            mHandler.post(() -> drawn.play(again));
            return;
        }
        switch (mStyle) {
            case "bliss_flash":
            case "bliss_glow":
            case "bliss_battery": {
                BlissChargingAnimationView bliss = new BlissChargingAnimationView(requireContext());
                int style = "bliss_flash".equals(mStyle) ? BlissChargingAnimationView.STYLE_FLASH
                        : "bliss_glow".equals(mStyle) ? BlissChargingAnimationView.STYLE_GLOW_PULSE
                        : BlissChargingAnimationView.STYLE_BATTERY_FILL;
                bliss.configure(style, level, again);
                mStage.setEffect(bliss);
                mHandler.post(bliss::startAnimation);
                break;
            }
            case "pixel":
                mStage.setEffect(new ChargingSketchView(requireContext(), ChargingSketchView.PIXEL, level, mLoader));
                break;
            case "oneplus":
                mStage.setEffect(new ChargingSketchView(requireContext(), ChargingSketchView.ONEPLUS, level, mLoader));
                break;
            case "moto":
                mStage.setEffect(new ChargingSketchView(requireContext(), ChargingSketchView.MOTO, level, mLoader));
                break;
            case "nothing":
                mStage.setEffect(new ChargingSketchView(requireContext(), ChargingSketchView.NOTHING, level, mLoader));
                break;
            default:
                mStage.setEffect(null);
        }
    }

    private List<Style> grid() {
        List<Style> list = new ArrayList<>();
        for (Style style : mStyles) {
            if (style.group.equals(mGroup)) {
                list.add(style);
            }
        }
        return list;
    }

    private static final class Style {
        final String key;
        final String group;
        final int name;
        final int source;

        Style(String key, String group, int name, int source) {
            this.key = key;
            this.group = group;
            this.name = name;
            this.source = source;
        }
    }

    private static final class Speed {
        final int speed;
        final String chip;
        final String label;

        Speed(int speed, String chip, String label) {
            this.speed = speed;
            this.chip = chip;
            this.label = label;
        }
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.remixer_charging_tile, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Style style = grid().get(position);
            boolean selected = style.key.equals(mStyle);
            MaterialCardView card = (MaterialCardView) holder.itemView;
            holder.icon.setImageDrawable(new ChargingGlyph(style.key));
            holder.name.setText(style.name);
            card.setStrokeColor(selected ? mUi.accent : Color.TRANSPARENT);
            card.setCardBackgroundColor(selected ? MaterialColors.getColor(card,
                    com.google.android.material.R.attr.colorSecondaryContainer) : mUi.controlFill);
            card.setSelected(selected);
            card.setContentDescription(getString(style.name));
            card.setOnClickListener(v -> choose(style));
        }

        @Override
        public int getItemCount() {
            return grid().size();
        }
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView name;

        Holder(View view) {
            super(view);
            icon = view.findViewById(R.id.charging_tile_icon);
            name = view.findViewById(R.id.charging_tile_name);
        }
    }
}
