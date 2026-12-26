package org.lunaris.settings.charging;
import org.lunaris.settings.utils.PreviewBackdrop;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.om.OverlayInfo;
import android.content.pm.ApplicationInfo;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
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
import androidx.appcompat.widget.SwitchCompat;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ChargingAnimationSettings extends InstrumentedFragment {
    private static final String SETTING = RrChargingStyles.SETTING;
    private static final String PREVIEW = RrChargingStyles.PREVIEW;
    private static final String SYSTEM_UI = "com.android.systemui";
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

    private final Runnable mReplay = this::play;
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
    private SwitchCompat mSwitch;
    private String mStyle;
    private String mApplied;
    private String mGroup;
    private int mSpeed;
    private int mGeneration;

    private final BroadcastReceiver mOverlayReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // A newly installed, disabled overlay may not change SystemUI resources.
            if (!Intent.ACTION_OVERLAY_CHANGED.equals(intent.getAction())) {
                if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                        && Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())) return;
                String pkg = intent.getData().getSchemeSpecificPart();
                if (find(overlayKey(pkg)) == null && overlays(context).stream()
                        .noneMatch(info -> pkg.equals(info.packageName))) return;
            }
            refreshStyles();
        }
    };

    private static List<OverlayInfo> overlays(Context context) {
        return new ThemeUtils(context).getOverlayInfos(
                ThemeUtils.OVERLAY_CATEGORY_CHARGING_ANIMATION, SYSTEM_UI);
    }

    private static String overlayKey(String pkg) {
        if (pkg.equals(OVERLAY_PREFIX + "moto")) return "moto";
        if (pkg.equals(OVERLAY_PREFIX + "nothing")) return "nothing";
        // Keep the full identity so a store package cannot shadow a built-in key.
        return pkg;
    }

    public static String selected(Context context) {
        return selected(context, overlays(context));
    }

    private static String selected(Context context, List<OverlayInfo> overlays) {
        if (Settings.System.getIntForUser(context.getContentResolver(),
                Settings.System.CHARGING_ANIMATION, 1, UserHandle.USER_CURRENT) == 0) return NONE;
        String style = Settings.System.getStringForUser(context.getContentResolver(), SETTING,
                UserHandle.USER_CURRENT);
        Style builtin = findBuiltin(style);
        if (builtin != null && builtin.pkg == null) return style;
        for (OverlayInfo info : overlays) {
            if (info.isEnabled() && !info.isFabricated) return overlayKey(info.packageName);
        }
        return "pixel";
    }

    public static String currentName(Context context) {
        String key = selected(context);
        if (NONE.equals(key)) return context.getString(R.string.charging_off);
        Style builtin = findBuiltin(key);
        return builtin != null ? context.getString(builtin.name) : label(context, key);
    }

    private static String label(Context context, String pkg) {
        PackageManager pm = context.getPackageManager();
        try {
            String name = pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString()
                    .replaceFirst("(?i)\\s+charging animation(?: overlay)?\\s*$", "").trim();
            if (!name.isEmpty() && !name.equals(pkg)) return name;
        } catch (PackageManager.NameNotFoundException | Resources.NotFoundException ignored) {
            // Package replacement can race a summary refresh.
        }
        String suffix = pkg.substring(pkg.lastIndexOf('.') + 1).replace('_', ' ');
        return suffix.isEmpty() ? pkg : Character.toUpperCase(suffix.charAt(0)) + suffix.substring(1);
    }

    private static Style findBuiltin(String key) {
        for (Style style : STYLES) {
            if (style.key.equals(key)) return style;
        }
        return null;
    }

    private Style find(String key) {
        for (Style style : mStyles) {
            if (style.key.equals(key)) return style;
        }
        return null;
    }

    private void refreshStyles() {
        Context context = requireContext();
        List<OverlayInfo> installed = overlays(context);
        String previous = mApplied;
        mApplied = selected(context, installed);
        mStyles.clear();
        for (Style style : STYLES) {
            if (style.pkg == null || installed.stream().anyMatch(i -> style.pkg.equals(i.packageName))) {
                mStyles.add(style);
            }
        }
        for (OverlayInfo info : installed) {
            if (info.isFabricated || !info.isMutable || find(overlayKey(info.packageName)) != null) {
                continue;
            }
            mStyles.add(new Style(info.packageName, label(context, info.packageName)));
        }
        if (Objects.equals(mStyle, previous) || (!NONE.equals(mStyle) && find(mStyle) == null)) {
            mStyle = find(mApplied) != null ? mApplied : NONE;
        }
        Style current = find(mStyle);
        if (previous == null || !Objects.equals(previous, mApplied)) {
            mGroup = current != null ? current.group : RR;
        }
        if (mAdapter != null) {
            mTabs.check(tabFor(mGroup));
            mSwitch.setChecked(current != null);
            update();
            play();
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
        org.lunaris.settings.utils.PreviewPage.clip(root.findViewById(R.id.charging_viewport));
        root.findViewById(R.id.charging_scroll).setNestedScrollingEnabled(false);
        root.findViewById(R.id.charging_grid).setNestedScrollingEnabled(false);
        requireActivity().setTitle(R.string.charging_animation_title);
        mStyles.clear();
        mSpeeds.clear();
        mSpeedChips.clear();
        mUi = new ChargingUi(requireContext());
        root.findViewById(R.id.charging_stage).setBackground(
                PreviewBackdrop.forAnimation(root.getContext()));
        mThemed = new ContextThemeWrapper(requireContext(),
                com.google.android.material.R.style.Theme_Material3_DynamicColors_DayNight);
        mAdapter = null;
        mApplied = null;
        mStyle = null;
        refreshStyles();

        mStage = requireView().findViewById(R.id.charging_phone);
        root.findViewById(R.id.charging_ripple_shape).setOnClickListener(v -> {
            String[] shapes = getResources().getStringArray(R.array.ripple_shape_entries);
            new android.app.AlertDialog.Builder(requireContext())
                    .setTitle(R.string.charging_ripple_effect_title)
                    .setSingleChoiceItems(shapes, rippleShape(), (dialog, index) -> {
                        dialog.dismiss();
                        if (!isResumed() || !"pixel".equals(mStyle)) return;
                        Settings.System.putIntForUser(requireContext().getContentResolver(),
                                Settings.System.WIRELESS_CHARGING_RIPPLE_SHAPE, index,
                                UserHandle.USER_CURRENT);
                        update();
                        play();
                    }).show();
        });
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
        bindSwitch();
        mApply.setOnClickListener(v -> {
            try {
                apply();
            } catch (SecurityException | IllegalArgumentException e) {
                android.util.Log.w("ChargingSettings", "Cannot save preferences", e);
            }
            if (mApply.isEnabled()) {
                android.widget.Toast.makeText(requireContext(), R.string.charging_save_error,
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        update();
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
        mStage.refreshWallpaper();
        mEffectsState.setText(ChargingEffectsSettings.summary(requireContext()));
        IntentFilter filter = new IntentFilter(Intent.ACTION_OVERLAY_CHANGED);
        filter.addDataScheme("package");
        filter.addDataSchemeSpecificPart(SYSTEM_UI, android.os.PatternMatcher.PATTERN_LITERAL);
        requireContext().registerReceiver(mOverlayReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        IntentFilter packages = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        packages.addAction(Intent.ACTION_PACKAGE_REMOVED);
        packages.addDataScheme("package");
        requireContext().registerReceiver(mOverlayReceiver, packages, Context.RECEIVER_NOT_EXPORTED);
        refreshStyles();
    }

    @Override
    public void onPause() {
        requireContext().unregisterReceiver(mOverlayReceiver);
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
        button.setBackground(mUi.shape(0x33FFFFFF, 0, 18, 0));
        button.setImageTintList(ColorStateList.valueOf(Color.WHITE));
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

    private int rippleShape() {
        int value = Settings.System.getIntForUser(requireContext().getContentResolver(),
                Settings.System.WIRELESS_CHARGING_RIPPLE_SHAPE, 4, UserHandle.USER_CURRENT);
        return value >= 0 && value <= 4 ? value : 4;
    }

    private void updateRippleOptions() {
        boolean pixel = "pixel".equals(mStyle);
        requireView().findViewById(R.id.charging_ripple_options)
                .setVisibility(pixel ? View.VISIBLE : View.GONE);
        if (!pixel) return;
        int shape = rippleShape();
        TextView selector = requireView().findViewById(R.id.charging_ripple_shape_value);
        selector.setText(getResources().getStringArray(R.array.ripple_shape_entries)[shape]);
        android.widget.CompoundButton color = requireView().findViewById(R.id.charging_dynamic_color);
        View row = requireView().findViewById(R.id.charging_dynamic_color_row);
        row.setVisibility(shape < 3 ? View.VISIBLE : View.GONE);
        row.setOnClickListener(v -> color.performClick());
        color.setOnCheckedChangeListener(null);
        color.setChecked(Settings.System.getIntForUser(requireContext().getContentResolver(),
                Settings.System.WIRELESS_CHARGING_DYNAMIC_COLOR, 1, UserHandle.USER_CURRENT) != 0);
        color.setOnCheckedChangeListener((button, checked) -> {
            Settings.System.putIntForUser(requireContext().getContentResolver(),
                    Settings.System.WIRELESS_CHARGING_DYNAMIC_COLOR, checked ? 1 : 0,
                    UserHandle.USER_CURRENT);
            play();
        });
    }

    private void update() {
        updateRippleOptions();
        Style style = find(mStyle);
        boolean on = style != null;
        requireView().findViewById(R.id.charging_chips).setVisibility(View.VISIBLE);
        mName.setText(on ? style.title(requireContext()) : getString(R.string.charging_off));
        mSource.setText(on ? style.source : R.string.charging_off_source);
        for (int i = 0; i < mSpeedChips.size(); i++) {
            mUi.setStageChip(mSpeedChips.get(i), mSpeeds.get(i).speed == mSpeed);
        }
        mTry.setEnabled(on && (style.label == null || style.key.equals(mApplied)));
        mAdapter.notifyDataSetChanged();
        boolean pending = !Objects.equals(mStyle, mApplied);
        mApply.setEnabled(pending);
        mApply.setText(pending ? R.string.charging_apply : R.string.charging_applied);
    }

    private void apply() {
        boolean enabled = !NONE.equals(mStyle);
        if (enabled) {
            Style style = find(mStyle);
            if (style == null) return;
            boolean overlay = style.pkg != null;
            ThemeUtils themes = new ThemeUtils(requireContext());
            List<OverlayInfo> installed = overlays(requireContext());
            if (overlay && installed.stream().noneMatch(i -> style.pkg.equals(i.packageName))) return;
            if (overlay || installed.stream().anyMatch(OverlayInfo::isEnabled)) {
                themes.setOverlayEnabled(ThemeUtils.OVERLAY_CATEGORY_CHARGING_ANIMATION,
                        overlay ? style.pkg : SYSTEM_UI, SYSTEM_UI);
                if (overlay && !themes.isOverlayEnabled(style.pkg)) return;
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
        Style style = find(mStyle);
        if (style == null) return;
        // An empty preview key asks SystemUI to render the currently enabled overlay.
        if (style.label != null && !style.key.equals(selected(requireContext()))) return;
        String key = style.label != null ? "" : style.key;
        Settings.System.putStringForUser(requireContext().getContentResolver(), PREVIEW,
                key + ":" + SystemClock.uptimeMillis(), UserHandle.USER_CURRENT);
    }

    private void play() {
        if (!isResumed()) return;
        int generation = ++mGeneration;
        mHandler.removeCallbacks(mReplay);
        if (find(mStyle) == null) {
            mStage.setEffect(null);
            mStage.setStatus(getString(R.string.charging_off_source));
            return;
        }
        mStage.setStatus(null);
        Style current = find(mStyle);
        if (current.label != null) {
            ImageView art = new ImageView(requireContext());
            art.setScaleType(ImageView.ScaleType.FIT_CENTER);
            bindIcon(art, current);
            art.setScaleX(0.36f);
            art.setScaleY(0.36f);
            mStage.setEffect(art);
            return;
        }
        Runnable again = () -> {
            if (generation == mGeneration) {
                mHandler.postDelayed(mReplay, REPLAY_MS);
            }
        };
        int level = ChargingUi.batteryLevel(requireContext());
        if ("pixel".equals(mStyle)) {
            // The production renderer starts its animators in the constructor.
            // Wait for the phone to have a real viewport before starting its clock.
            mStage.postOnAnimation(() -> {
                if (generation != mGeneration || !isResumed()) return;
                mStage.setEffect(com.android.systemui.charging.WirelessChargingLayout
                        .createPreview(requireActivity(), level));
                mHandler.postDelayed(mReplay, 4200L);
            });
            return;
        }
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

    private void bindIcon(ImageView view, Style style) {
        view.setTag(style);
        if (style.label == null) {
            view.setImageDrawable(new ChargingGlyph(style.key));
            return;
        }
        Context context = view.getContext().getApplicationContext();
        if (style.iconState != null) {
            view.setImageDrawable(style.iconState.newDrawable());
            return;
        }
        view.setImageDrawable(new ChargingGlyph("rr_lightning"));
        mLoader.execute(() -> {
            Drawable icon = style.loadIcon(context);
            if (icon == null) return;
            mHandler.post(() -> {
                if (!isResumed() || view.getTag() != style) return;
                style.iconState = icon.getConstantState();
                view.setImageDrawable(icon);
            });
        });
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
        final String pkg;
        final String label;

        Style(String pkg, String label) {
            this.key = pkg;
            this.pkg = pkg;
            this.label = label;
            group = MAKERS;
            name = 0;
            source = R.string.charging_source_store;
        }

        String title(Context context) {
            return label != null ? label : context.getString(name);
        }

        private Drawable.ConstantState iconState;

        Drawable loadIcon(Context context) {
            PackageManager pm = context.getPackageManager();
            try {
                ApplicationInfo app = pm.getApplicationInfo(pkg, 0);
                if (app.icon != 0) return app.loadIcon(pm);
                Resources res = pm.getResourcesForApplication(app);
                int id = res.getIdentifier("charging_circle_bolt", "drawable", pkg);
                if (id != 0) return res.getDrawable(id, null);
            } catch (PackageManager.NameNotFoundException | Resources.NotFoundException ignored) {
                // The overlay may have been updated while the tile was bound.
            }
            return null;
        }

        Style(String key, String group, int name, int source) {
            this.key = key;
            this.group = group;
            this.name = name;
            this.source = source;
            pkg = "moto".equals(key) || "nothing".equals(key) ? OVERLAY_PREFIX + key : null;
            label = null;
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
            bindIcon(holder.icon, style);
            holder.name.setText(style.title(holder.itemView.getContext()));
            card.setStrokeColor(selected ? mUi.accent : Color.TRANSPARENT);
            card.setCardBackgroundColor(selected ? MaterialColors.getColor(card,
                    com.google.android.material.R.attr.colorSecondaryContainer) : mUi.controlFill);
            card.setSelected(selected);
            card.setContentDescription(holder.name.getText());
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
