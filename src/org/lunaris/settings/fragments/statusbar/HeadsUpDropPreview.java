/*
 * Copyright (C) 2026 MistOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.lunaris.settings.fragments.statusbar;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.MathUtils;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.android.app.animation.Interpolators;
import com.android.settings.R;

import org.lunaris.settings.utils.PreviewBackdrop;

/**
 * Local adaptation of SystemUI's MistDropHeadsUpAnimator. The same timing, spring,
 * shape and glass calculations run against one sample row inside this viewport.
 * Never modify the window overlay, real status bar, or a notification session.
 */
final class HeadsUpDropPreview extends FrameLayout {
    static final String KEY_ENABLED = "lunaris_heads_up_drop_enabled";
    static final String KEY_ORIGIN = "lunaris_heads_up_drop_origin";
    static final String KEY_CUSTOM_X = "lunaris_heads_up_drop_custom_x";
    static final String KEY_OFFSET_Y = "lunaris_heads_up_drop_offset_y";
    static final String KEY_EXIT = "lunaris_heads_up_drop_exit";
    static final String KEY_SPEED = "lunaris_heads_up_drop_speed";
    static final String KEY_STYLE = "lunaris_heads_up_drop_style";
    private static final String KEY_DYNAMIC_BAR = "ax_dynamic_bar_enabled";

    static final int ORIGIN_AUTO = 0;
    static final int ORIGIN_CUTOUT = 1;
    static final int ORIGIN_ISLAND = 2;
    static final int ORIGIN_LEFT = 3;
    static final int ORIGIN_CENTER = 4;
    static final int ORIGIN_RIGHT = 5;
    static final int ORIGIN_CUSTOM = 6;

    private static final float A_SWELL_START = 40f;
    private static final float A_DRIP = 240f;
    private static final float A_BULGE_END = A_DRIP + 50f;
    private static final float A_IMPACT = A_DRIP + 130f;
    private static final float A_SQUASH_START = A_IMPACT - 30f;
    private static final float A_BREAK = A_IMPACT + 15f;
    private static final float A_GLASS_IN_END = A_IMPACT + 50f;
    private static final float A_GLOW_START = A_IMPACT + 40f;
    private static final float A_GLOW_PEAK = A_IMPACT + 110f;
    private static final float A_GLOW_END = A_IMPACT + 300f;
    private static final float A_REVEAL_START = A_IMPACT + 110f;
    private static final float A_REVEAL_ALPHA_END = A_IMPACT + 260f;
    private static final float A_REVEAL_BLUR_END = A_IMPACT + 330f;
    private static final float A_GLASS_OUT_START = A_IMPACT + 200f;
    private static final float A_GLASS_OUT_END = A_IMPACT + 360f;
    private static final float A_RADIUS_START = A_IMPACT + 250f;
    private static final float A_RADIUS_END = A_IMPACT + 420f;
    private static final float A_TIP_START = A_IMPACT - 10f;
    private static final float A_TIP_END = A_IMPACT + 45f;
    private static final float A_RIPPLE_END = A_IMPACT + 180f;
    private static final float A_SATELLITE_END = A_BREAK + 560f;
    private static final float APPEAR_TOTAL = A_IMPACT + 630f;
    private static final float A_SEED_OUT_START = APPEAR_TOTAL - 160f;

    private static final float A_SEED_SPRING = 260f;
    private static final float A_BULGE_SPRING = 160f;
    private static final float A_HANG_PERIOD = 90f;
    private static final float A_HANG_DECAY = 80f;
    private static final float A_RECOIL_PERIOD = 120f;
    private static final float A_RECOIL_DECAY = 110f;
    private static final float A_WIDTH_SPRING = 260f;
    private static final float A_HEIGHT_SPRING = 340f;
    private static final float A_JELLY_PERIOD = 170f;
    private static final float A_JELLY_DECAY = 190f;
    private static final float A_SURFACE_PERIOD = 220f;
    private static final float A_SURFACE_DECAY = 170f;
    private static final float A_SURFACE_LAG = 25f;
    private static final float A_SAT_ROUND = 45f;

    private static final float DISAPPEAR_TOTAL = 460f;
    private static final float D_SHRINK_END = 200f;
    private static final float D_ROW_FADE_START = 40f;
    private static final float D_ROW_FADE_END = 180f;
    private static final float D_BLOB_IN_END = 90f;
    private static final float D_COLOR_START = 60f;
    private static final float D_SEED_IN_START = 120f;
    private static final float D_SEED_IN_END = 240f;
    private static final float D_NECK_START = 250f;
    private static final float D_RISE_END = 360f;
    private static final float D_SEED_OUT_START = 380f;
    private static final float D_SHAPE_TIME = 90f;
    private static final float D_JIGGLE_PERIOD = 100f;
    private static final float D_JIGGLE_DECAY = 90f;
    private static final float D_GULP_PERIOD = 110f;
    private static final float D_GULP_DECAY = 90f;

    static final int STYLE_CLASSIC = 0;
    static final int STYLE_GLOSSY = 1;
    static final int STYLE_BLUR = 2;

    static final int DEFAULT_SPEED = 75;
    private static final int MIN_SPEED = 25;
    private static final int MAX_SPEED = 200;

    private static final int INK_COLOR = Color.BLACK;

    private final float mDensity;
    private final ArgbEvaluator mArgb = new ArgbEvaluator();

    private static final String[] KEYS = {
            KEY_ENABLED, KEY_ORIGIN, KEY_CUSTOM_X, KEY_OFFSET_Y, KEY_EXIT, KEY_SPEED, KEY_STYLE
    };

    private boolean mEnabled;
    private int mOrigin;
    private int mCustomX;
    private float mOffsetY;
    private boolean mExitEnabled;
    private float mSpeed;
    private int mStyle;

    private final TextView mRow;
    private final View mCamera;
    private final View mReplay;
    private final PreviewBackdrop mBackdrop;
    private final RenderNode mBlurred = new RenderNode("Drop preview backdrop");
    private final Runnable mStart = () -> play(true);
    private final Runnable mDismiss = () -> play(false);
    private ValueAnimator mAnimator;
    private boolean mObserving;
    private final Runnable mRefreshSettings = () -> {
        if (mObserving) refresh(120);
    };
    private final ContentObserver mSettingsObserver = new ContentObserver(
            new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(boolean selfChange) {
            if (!mObserving) return;
            removeCallbacks(mRefreshSettings);
            postOnAnimation(mRefreshSettings);
        }
    };

    HeadsUpDropPreview(Context context, View replay) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        mReplay = replay;
        replay.setOnClickListener(v -> refresh(0));
        int tint = context.getColor(android.R.color.system_accent1_200);
        mBackdrop = PreviewBackdrop.forHeadsUpDrop(context);
        setBackground(mBackdrop);
        setClipToOutline(true);
        GradientDrawable border = rounded(Color.TRANSPARENT, 22);
        border.setStroke(Math.max(1, Math.round(dp(1))), (tint & 0xffffff) | 0xb0000000);
        setForeground(border);

        mCamera = new View(context);
        mCamera.setBackground(rounded(Color.BLACK, 16));
        addView(mCamera, new LayoutParams((int) dp(13), (int) dp(13), Gravity.TOP | Gravity.LEFT));

        mRow = new TextView(context);
        mRow.setText(R.string.drop_preview_message);
        mRow.setTextColor(Color.WHITE);
        mRow.setTextSize(13);
        mRow.setSingleLine();
        mRow.setEllipsize(TextUtils.TruncateAt.END);
        mRow.setGravity(Gravity.CENTER_VERTICAL);
        mRow.setPaddingRelative((int) dp(14), 0, (int) dp(14), 0);
        mRow.setCompoundDrawablePadding((int) dp(9));
        mRow.setCompoundDrawablesRelativeWithIntrinsicBounds(
                android.R.drawable.sym_action_chat, 0, android.R.drawable.arrow_down_float, 0);
        mRow.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(tint));
        mRow.setBackground(rounded(ROW_COLOR, 32));
        mRow.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        mRow.setAlpha(0f);
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, (int) dp(56),
                Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        params.setMargins((int) dp(14), 0, (int) dp(14), (int) dp(24));
        addView(mRow, params);
    }

    private static final int ROW_COLOR = 0xff26272c;

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    @Override
    protected void onMeasure(int width, int height) {
        int available = MeasureSpec.getSize(height);
        int target = Math.min(Math.round(dp(184)), Math.round(available * .34f));
        int size = Math.min(available, Math.max(Math.round(dp(96)), target));
        LayoutParams row = (LayoutParams) mRow.getLayoutParams();
        row.height = Math.min(Math.round(dp(56)), Math.round(size * .38f));
        row.bottomMargin = Math.min(Math.round(dp(24)), size / 8);
        super.onMeasure(width, MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        mBlurred.discardDisplayList();
        if (mObserving) refresh(180);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        RectF hole = findTopCutout(this);
        float x = hole == null ? getWidth() / 2f : hole.centerX();
        float y = hole == null ? dp(16) : hole.bottom - Math.min(hole.width(), hole.height()) / 2f;
        mCamera.setX(x - mCamera.getWidth() / 2f);
        mCamera.setY(y - mCamera.getHeight() / 2f);
    }

    void resumePreview() {
        startObserving();
        refresh(180);
    }

    void pausePreview() {
        stopObserving();
        reset();
        mBlurred.discardDisplayList();
    }

    @Override
    protected void onDetachedFromWindow() {
        reset();
        mBlurred.discardDisplayList();
        super.onDetachedFromWindow();
    }

    private void reset() {
        removeCallbacks(mRefreshSettings);
        removeCallbacks(mStart);
        removeCallbacks(mDismiss);
        if (mAnimator != null) {
            mAnimator.removeAllListeners();
            mAnimator.removeAllUpdateListeners();
            mAnimator.cancel();
            mAnimator = null;
        }
        getOverlay().clear();
        mRow.setAnimationMatrix(null);
        mRow.setRenderEffect(null);
        mRow.setAlpha(0f);
    }

    private void refresh(long delay) {
        reset();
        loadSettings();
        mReplay.setEnabled(mEnabled);
        mReplay.setAlpha(mEnabled ? 1f : .45f);
        if (mEnabled && mObserving) postDelayed(mStart, delay);
    }

    private void play(boolean appear) {
        if (!mObserving || !isAttachedToWindow() || mRow.getWidth() <= 0) return;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            mRow.setAlpha(1f);
            return;
        }
        // A plain fade needs no cutout lookup, paths, blur paints or drop geometry.
        Run run = !appear && !mExitEnabled ? null : new Run(appear);
        long duration = run == null ? 180 : Math.round((appear ? APPEAR_TOTAL : DISAPPEAR_TOTAL) / mSpeed);
        mAnimator = ValueAnimator.ofFloat(0f, 1f);
        mAnimator.setDuration(duration);
        mAnimator.setInterpolator(Interpolators.LINEAR);
        if (run != null) {
            run.drawable.setBounds(0, 0, getWidth(), getHeight());
            getOverlay().add(run.drawable);
        }
        mAnimator.addUpdateListener(a -> {
            if (run == null) mRow.setAlpha(1f - a.getAnimatedFraction());
            else run.applyFrame(a.getAnimatedFraction());
        });
        mAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (run != null) getOverlay().remove(run.drawable);
                mAnimator = null;
                mRow.setAnimationMatrix(null);
                mRow.setRenderEffect(null);
                mRow.setAlpha(appear ? 1f : 0f);
                if (appear) postDelayed(mDismiss, 1450);
            }
        });
        mAnimator.start();
    }

    private void startObserving() {
        if (mObserving) return;
        ContentResolver cr = getContext().getContentResolver();
        for (String key : KEYS) {
            cr.registerContentObserver(Settings.Secure.getUriFor(key), false,
                    mSettingsObserver, UserHandle.USER_CURRENT);
        }
        cr.registerContentObserver(Settings.Secure.getUriFor(KEY_DYNAMIC_BAR), false,
                mSettingsObserver, UserHandle.USER_CURRENT);
        cr.registerContentObserver(Settings.System.getUriFor(Settings.System.STATUS_BAR_SHOW_DYNAMIC_ISLAND),
                false, mSettingsObserver, UserHandle.USER_CURRENT);
        mObserving = true;
    }

    private void stopObserving() {
        if (!mObserving) return;
        getContext().getContentResolver().unregisterContentObserver(mSettingsObserver);
        mObserving = false;
    }

    private void loadSettings() {
        ContentResolver cr = getContext().getContentResolver();
        mEnabled = readSecure(cr, KEY_ENABLED, 0) != 0;
        mOrigin = readSecure(cr, KEY_ORIGIN, ORIGIN_AUTO);
        mCustomX = MathUtils.constrain(readSecure(cr, KEY_CUSTOM_X, 50), 0, 100);
        mOffsetY = MathUtils.constrain(readSecure(cr, KEY_OFFSET_Y, 0), -20, 40) * mDensity;
        mExitEnabled = readSecure(cr, KEY_EXIT, 1) != 0;
        mSpeed = MathUtils.constrain(readSecure(cr, KEY_SPEED, DEFAULT_SPEED),
                MIN_SPEED, MAX_SPEED) / 100f;
        mStyle = MathUtils.constrain(readSecure(cr, KEY_STYLE, STYLE_CLASSIC),
                STYLE_CLASSIC, STYLE_BLUR);
    }

    private static int readSecure(ContentResolver cr, String key, int def) {
        try {
            return Settings.Secure.getIntForUser(cr, key, def, UserHandle.USER_CURRENT);
        } catch (Exception e) {
            return def;
        }
    }

    private float dp(float v) {
        return v * mDensity;
    }

    private static float progress(float t, float start, float end) {
        if (end <= start) return t >= end ? 1f : 0f;
        return MathUtils.constrain((t - start) / (end - start), 0f, 1f);
    }

    private static float progress(float t, float start, float end, Interpolator interpolator) {
        return interpolator.getInterpolation(progress(t, start, end));
    }

    private static float spring(float ms, float damping, float responseMs) {
        if (ms <= 0f) return 0f;
        double omega = 2.0 * Math.PI / (responseMs / 1000.0);
        double wd = omega * Math.sqrt(1.0 - damping * damping);
        double t = ms / 1000.0;
        double decay = Math.exp(-damping * omega * t);
        return (float) (1.0 - decay * (Math.cos(wd * t) + (damping * omega / wd) * Math.sin(wd * t)));
    }

    private static float wobble(float ms, float periodMs, float decayMs) {
        if (ms <= 0f) return 0f;
        return (float) (Math.exp(-ms / decayMs) * Math.sin(2.0 * Math.PI * ms / periodMs));
    }

    private static float bell(float t, float start, float end) {
        float p = progress(t, start, end);
        return (float) Math.sin(Math.PI * p);
    }

    private boolean isIslandActive() {
        ContentResolver cr = getContext().getContentResolver();
        try {
            if (Settings.System.getIntForUser(cr, Settings.System.STATUS_BAR_SHOW_DYNAMIC_ISLAND,
                    0, UserHandle.USER_CURRENT) != 0) {
                return true;
            }
        } catch (Exception ignored) {
        }
        return readSecure(cr, KEY_DYNAMIC_BAR, 0) != 0;
    }


    private RectF findTopCutout(View root) {
        WindowInsets insets = root.getRootWindowInsets();
        DisplayCutout cutout = insets == null ? null : insets.getDisplayCutout();
        if (cutout == null || cutout.getBoundingRectTop().isEmpty()) return null;
        Rect top = cutout.getBoundingRectTop();
        float scale = (float) root.getWidth() / Math.max(1, root.getRootView().getWidth());
        float x = top.exactCenterX() * scale;
        float radius = MathUtils.constrain(Math.min(top.width(), top.height()) * scale / 2,
                dp(5), dp(9));
        return new RectF(x - radius, dp(16) - radius, x + radius, dp(16) + radius);
    }

    private static final class Origin {
        float cx;
        float cy;
        float halfW;
        float halfH;
        boolean physical;

        float neckWidth() {
            return 2f * Math.min(halfW, halfH) * 0.8f;
        }
    }

    private Origin resolveOrigin(View root) {
        Origin o = new Origin();
        float width = root.getWidth();
        float statusBar = dp(32);
        RectF cutout = findTopCutout(root);
        int mode = mOrigin;
        if (mode == ORIGIN_AUTO) {
            if (isIslandActive()) {
                mode = ORIGIN_ISLAND;
            } else if (cutout != null) {
                mode = ORIGIN_CUTOUT;
            } else {
                mode = ORIGIN_CENTER;
            }
        }
        if (mode == ORIGIN_CUTOUT && cutout == null) {
            mode = ORIGIN_CENTER;
        }
        float seedRadius = dp(7f);
        switch (mode) {
            case ORIGIN_CUTOUT: {
                float r = Math.min(cutout.width(), cutout.height()) / 2f;
                o.cx = cutout.centerX();
                o.cy = cutout.bottom - r;
                o.halfW = r * 0.92f;
                o.halfH = r * 0.92f;
                o.physical = true;
                break;
            }
            case ORIGIN_ISLAND: {
                o.halfH = Math.max(dp(8f), statusBar * 0.34f);
                o.halfW = o.halfH * 2.6f;
                o.cx = cutout != null && Math.abs(cutout.centerX() - width / 2f) < width * 0.1f
                        ? cutout.centerX() : width / 2f;
                o.cy = cutout != null ? Math.max(cutout.centerY(), statusBar / 2f)
                        : statusBar / 2f;
                o.physical = false;
                break;
            }
            case ORIGIN_LEFT:
                o.cx = Math.max(statusBar * 0.9f, dp(24f));
                o.cy = statusBar / 2f;
                o.halfW = o.halfH = seedRadius;
                break;
            case ORIGIN_RIGHT:
                o.cx = width - Math.max(statusBar * 0.9f, dp(24f));
                o.cy = statusBar / 2f;
                o.halfW = o.halfH = seedRadius;
                break;
            case ORIGIN_CUSTOM: {
                float edge = Math.max(statusBar * 0.5f, dp(12f));
                o.cx = MathUtils.constrain(width * mCustomX / 100f, edge, width - edge);
                o.cy = statusBar / 2f;
                o.halfW = o.halfH = seedRadius;
                break;
            }
            case ORIGIN_CENTER:
            default:
                o.cx = width / 2f;
                o.cy = statusBar / 2f;
                o.halfW = o.halfH = seedRadius;
                break;
        }
        // Keep the full signed offset range. Negative offsets can start above the
        // clipped top edge, as on the real display. Scale travel on short windows.
        float travel = Math.max(0f, mRow.getTop() - o.halfH - dp(2) - o.cy);
        o.cy += mOffsetY * Math.min(1f, travel / dp(40));
        return o;
    }

    private final class Run {
        final View view = mRow;
        final View root = HeadsUpDropPreview.this;
        final boolean appear;
        final int style;
        final DropDrawable drawable;
        final Matrix matrix = new Matrix();
        final RectF rowBounds = new RectF();
        final RectF startBounds = new RectF();
        final RectF blob = new RectF();
        Origin origin;
        int bgColor;
        float rowRadius;
        float dropRadius;
        float capsuleW;
        float capsuleH;
        float satX;
        float satY;
        float satR;
        boolean satSpawned;

        Run(boolean entering) {
            appear = entering;
            style = mStyle;
            drawable = new DropDrawable(mDensity,
                    getResources().getConfiguration().isNightModeActive(), style);
            rowBounds.set(view.getLeft(), view.getTop(), view.getRight(), view.getBottom());
            startBounds.set(rowBounds);
            origin = resolveOrigin(root);
            bgColor = ROW_COLOR;
            rowRadius = rowBounds.height() / 2f;
            dropRadius = Math.max(Math.min(origin.halfW, origin.halfH) * 1.05f, dp(7f));
            capsuleH = Math.min(rowBounds.height() * 0.5f, dp(24f));
            capsuleW = Math.min(rowBounds.width(),
                    Math.max(capsuleH * 2.4f, rowBounds.width() * 0.34f));
        }

        private void applyFrame(float fraction) {
            float total = appear ? APPEAR_TOTAL : DISAPPEAR_TOTAL;
            float t = fraction * total;
            drawable.reset();
            drawable.origin = origin;
            if (appear) {
                appearFrame(t);
            } else {
                disappearFrame(t);
            }
            drawable.invalidateSelf();
        }

        private void appearFrame(float t) {
            DropDrawable d = drawable;
            Origin o = origin;
            RectF r = rowBounds;
            float impactCy = r.top + capsuleH / 2f;
            float impactCx = impactX(r);

            float swell = progress(t, A_SWELL_START, A_DRIP, Interpolators.FAST_OUT_SLOW_IN)
                    * (1f - progress(t, A_DRIP, A_IMPACT, Interpolators.FAST_OUT_SLOW_IN));
            float recoil = wobble(t - A_BREAK, A_RECOIL_PERIOD, A_RECOIL_DECAY);
            float grow = o.physical ? 1f : MathUtils.constrain(spring(t, 0.5f, A_SEED_SPRING), 0f, 1.3f)
                    * (1f - progress(t, A_SEED_OUT_START, APPEAR_TOTAL,
                            Interpolators.FAST_OUT_SLOW_IN));
            d.originScaleX = grow * (1f + 0.10f * swell - 0.06f * recoil);
            d.originScaleY = grow * (1f + 0.20f * swell + 0.10f * recoil);

            if (t < A_DRIP) {
                hideRow();
                return;
            }

            if (t < A_IMPACT) {
                float local = t - A_DRIP;
                float bulge = MathUtils.constrain(spring(local, 0.45f, A_BULGE_SPRING), 0f, 1.25f);
                float rd = dropRadius * bulge;
                float hangY = o.cy + o.halfH * d.originScaleY + dropRadius * 0.9f;
                float fall = progress(t, A_BULGE_END, A_IMPACT, Interpolators.FAST_OUT_LINEAR_IN);
                float cy = MathUtils.lerp(MathUtils.lerp(o.cy, hangY,
                        Math.min(bulge, 1f)), impactCy, fall);
                float jiggle = 0.18f * wobble(local, A_HANG_PERIOD, A_HANG_DECAY);
                float stretch = 1f + 0.30f * fall + jiggle;
                float squash = progress(t, A_SQUASH_START, A_IMPACT,
                        Interpolators.FAST_OUT_SLOW_IN);
                float halfW = MathUtils.lerp(rd * (1f - 0.12f * fall - jiggle * 0.5f),
                        capsuleW / 2f, squash);
                float halfH = MathUtils.lerp(rd * stretch, capsuleH / 2f, squash);
                float bx = MathUtils.lerp(o.cx, impactCx, squash);
                blob.set(bx - halfW, cy - halfH, bx + halfW, cy + halfH);
                d.setShape(blob, halfH, 0f, halfH * 0.25f * squash, 0f);
                d.inkAlpha = 1f;
                float waistStart = Math.min(o.neckWidth(), 2f * rd * 0.85f) * 0.75f;
                float waist = waistStart * (float) Math.pow(1f - fall, 1.6f);
                d.setNeck(o.cx, o.cy, o.neckWidth() * Math.max(d.originScaleX, 0.35f),
                        bx, cy, Math.min(2f * halfH, 2f * halfW) * 0.8f,
                        Math.max(waist, dp(0.8f)));
                d.tip = capsuleH * 0.45f * bell(t, A_TIP_START, A_TIP_END);
                hideRow();
                return;
            }

            float local = t - A_IMPACT;
            float pw = spring(local, 0.72f, A_WIDTH_SPRING);
            float ph = spring(local, 0.48f, A_HEIGHT_SPRING);
            float jelly = 0.045f * wobble(local, A_JELLY_PERIOD, A_JELLY_DECAY);
            float cx = MathUtils.lerp(impactCx, r.centerX(), pw);
            float cy = MathUtils.lerp(impactCy, r.centerY(), ph);
            float maxHalfW = Math.min(cx, root.getWidth() - cx) - dp(3f);
            float halfW = Math.min(MathUtils.lerp(capsuleW / 2f, r.width() / 2f, pw)
                    * (1f + jelly), Math.max(maxHalfW, r.width() / 2f));
            float halfH = Math.max(dp(1f),
                    MathUtils.lerp(capsuleH / 2f, r.height() / 2f, ph) * (1f - jelly));
            blob.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH);

            float radiusMix = progress(t, A_RADIUS_START, A_RADIUS_END,
                    Interpolators.FAST_OUT_SLOW_IN);
            float radius = MathUtils.lerp(halfH, Math.min(rowRadius, halfH), radiusMix);
            float liquid = 1f - radiusMix;
            float bulgeTop = 2f * halfH * 0.09f * wobble(local, A_SURFACE_PERIOD, A_SURFACE_DECAY) * liquid;
            float bulgeBottom = 2f * halfH * 0.12f * wobble(local - A_SURFACE_LAG, A_SURFACE_PERIOD, A_SURFACE_DECAY) * liquid;
            d.setShape(blob, radius, bulgeTop, bulgeBottom, 0f);
            d.tip = capsuleH * 0.45f * bell(t, A_TIP_START, A_TIP_END);

            float glassIn = progress(t, A_IMPACT, A_GLASS_IN_END, Interpolators.FAST_OUT_SLOW_IN);
            float glassOut = 1f - progress(t, A_GLASS_OUT_START, A_GLASS_OUT_END,
                    Interpolators.FAST_OUT_SLOW_IN);
            if (style == STYLE_GLOSSY) {
                d.inkAlpha = glassOut;
                d.shineSweep = progress(t, A_IMPACT, A_GLASS_OUT_START,
                        Interpolators.FAST_OUT_SLOW_IN);
            } else {
                d.inkAlpha = 1f - glassIn;
                d.glassAlpha = glassIn * glassOut;
                d.rimAlpha = glassIn * glassOut;
            }
            if (style == STYLE_CLASSIC) {
                d.glowAlpha = progress(t, A_GLOW_START, A_GLOW_PEAK,
                        Interpolators.FAST_OUT_SLOW_IN)
                        * (1f - progress(t, A_GLOW_PEAK, A_GLOW_END,
                                Interpolators.FAST_OUT_SLOW_IN));
            }

            float ripple = progress(t, A_IMPACT, A_RIPPLE_END, Interpolators.LINEAR_OUT_SLOW_IN);
            if (ripple > 0f && ripple < 1f) {
                d.rippleAlpha = 0.35f * (1f - ripple);
                d.rippleGrow = dp(14f) * ripple;
            }

            if (t < A_BREAK) {
                d.setNeck(o.cx, o.cy, o.neckWidth() * Math.max(d.originScaleX, 0.35f),
                        impactCx, impactCy, capsuleH * 0.8f, dp(0.8f));
            } else if (!satSpawned) {
                satSpawned = true;
                satX = MathUtils.lerp(o.cx, impactCx, 0.45f);
                satY = MathUtils.lerp(o.cy + o.halfH, impactCy - capsuleH / 2f, 0.45f);
                satR = Math.max(dp(2.2f), Math.min(o.halfW, o.halfH) * 0.42f);
            }

            if (satSpawned) {
                float s = progress(t, A_BREAK, A_SATELLITE_END);
                if (s < 1f) {
                    float move = Interpolators.FAST_OUT_SLOW_IN.getInterpolation(s);
                    float size = satR * (1f - Interpolators.FAST_OUT_LINEAR_IN.getInterpolation(s));
                    float elongate = 1f - progress(t, A_BREAK, A_BREAK + A_SAT_ROUND,
                            Interpolators.FAST_OUT_SLOW_IN);
                    d.setSatellite(MathUtils.lerp(satX, o.cx, move),
                            MathUtils.lerp(satY, o.cy + o.halfH * 0.3f, move),
                            size * (1f - 0.25f * elongate), size * (1f + 0.6f * elongate));
                }
            }

            float revealAlpha = progress(t, A_REVEAL_START, A_REVEAL_ALPHA_END,
                    Interpolators.LINEAR_OUT_SLOW_IN);
            float blur = dp(20f) * (1f - progress(t, A_REVEAL_START, A_REVEAL_BLUR_END,
                    Interpolators.FAST_OUT_SLOW_IN));
            d.rowRevealing = revealAlpha > 0f;
            transformRow(blob, revealAlpha, blur);
        }

        private void disappearFrame(float t) {
            DropDrawable d = drawable;
            Origin o = origin;
            RectF s = startBounds;

            float seedIn = progress(t, D_SEED_IN_START, D_SEED_IN_END,
                    Interpolators.FAST_OUT_SLOW_IN);
            float seedOut = progress(t, D_SEED_OUT_START, DISAPPEAR_TOTAL,
                    Interpolators.FAST_OUT_SLOW_IN);
            float grow = o.physical ? 1f : seedIn * (1f - seedOut);
            float gulp = wobble(t - D_RISE_END, D_GULP_PERIOD, D_GULP_DECAY);
            d.originScaleX = grow * (1f + 0.08f * gulp);
            d.originScaleY = grow * (1f + 0.14f * gulp);

            if (t < D_SHRINK_END) {
                float q = progress(t, 0f, D_SHRINK_END, Interpolators.FAST_OUT_SLOW_IN);
                float cx = MathUtils.lerp(s.centerX(), impactX(s), q);
                float halfW = MathUtils.lerp(s.width() / 2f, capsuleW / 2f, q);
                float bottom = MathUtils.lerp(s.bottom, s.top + capsuleH, q);
                blob.set(cx - halfW, s.top, cx + halfW, bottom);
                float radius = MathUtils.lerp(Math.min(rowRadius, blob.height() / 2f),
                        blob.height() / 2f, q);
                d.setShape(blob, radius, 0f, 0f, 0f);
                d.fillColor = (int) mArgb.evaluate(progress(t, D_COLOR_START, D_SHRINK_END,
                        Interpolators.FAST_OUT_SLOW_IN), bgColor, d.inkColor());
                d.fillAlpha = progress(t, 0f, D_BLOB_IN_END, Interpolators.LINEAR_OUT_SLOW_IN);
                float rowAlpha = 1f - progress(t, D_ROW_FADE_START, D_ROW_FADE_END,
                        Interpolators.FAST_OUT_SLOW_IN);
                float blur = dp(22f) * progress(t, 0f, D_ROW_FADE_END,
                        Interpolators.FAST_OUT_SLOW_IN);
                transformRow(blob, rowAlpha, blur);
                return;
            }

            hideRow();
            float rise = progress(t, D_SHRINK_END, D_RISE_END, Interpolators.FAST_OUT_LINEAR_IN);
            float absorb = progress(t, D_RISE_END, DISAPPEAR_TOTAL,
                    Interpolators.FAST_OUT_SLOW_IN);
            float startCy = s.top + capsuleH / 2f;
            float hangY = o.cy + o.halfH + dropRadius * 0.9f;
            float cy = MathUtils.lerp(MathUtils.lerp(startCy, hangY, rise), o.cy, absorb);
            float cx = MathUtils.lerp(impactX(s), o.cx, rise);
            float shape = Interpolators.FAST_OUT_SLOW_IN.getInterpolation(
                    progress(t, D_SHRINK_END, D_SHRINK_END + D_SHAPE_TIME));
            float jiggle = 0.16f * wobble(t - D_SHRINK_END, D_JIGGLE_PERIOD, D_JIGGLE_DECAY);
            float halfW = MathUtils.lerp(capsuleW / 2f, dropRadius * 0.92f, shape)
                    * (1f - jiggle) * (1f - absorb);
            float halfH = MathUtils.lerp(capsuleH / 2f, dropRadius * 1.15f, shape)
                    * (1f + jiggle) * (1f - absorb);
            blob.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH);
            d.setShape(blob, Math.min(halfW, halfH), 0f, 0f, 0f);
            d.inkAlpha = halfW > 0.5f ? 1f : 0f;
            if (t >= D_NECK_START && halfW > 0.5f) {
                float neck = progress(t, D_NECK_START, D_RISE_END,
                        Interpolators.FAST_OUT_SLOW_IN);
                float waist = Math.min(o.neckWidth(), 2f * halfW) * 0.75f * neck;
                d.setNeck(o.cx, o.cy, o.neckWidth() * Math.max(d.originScaleX, 0.35f),
                        cx, cy, Math.min(2f * halfH, 2f * halfW) * 0.8f,
                        Math.max(waist, dp(0.8f)));
            }
        }

        private float impactX(RectF bounds) {
            float half = capsuleW / 2f;
            if (bounds.width() <= capsuleW) return bounds.centerX();
            return MathUtils.constrain(origin.cx, bounds.left + half, bounds.right - half);
        }

        private void hideRow() {
            if (view.getAlpha() == 0f) return;
            view.setAlpha(0f);
            view.setRenderEffect(null);
            view.setAnimationMatrix(null);
        }

        private void transformRow(RectF target, float alpha, float blur) {
            if (alpha <= 0f) {
                hideRow();
                return;
            }
            RectF r = rowBounds;
            if (r.width() <= 0f || r.height() <= 0f) return;
            matrix.reset();
            matrix.setScale(target.width() / r.width(), target.height() / r.height());
            matrix.postTranslate(target.left - r.left, target.top - r.top);
            view.setAnimationMatrix(matrix);
            view.setAlpha(MathUtils.constrain(alpha, 0f, 1f));
            view.setRenderEffect(blur > 0.5f
                    ? RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.DECAL)
                    : null);
        }

    }

    private final class DropDrawable extends Drawable {
        private static final float K = 0.5523f;

        private final Paint mInk = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mGlass = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mRipple = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mGloss = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mShine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mNeck = new Path();
        private final Path mShape = new Path();
        private final Path mUnion = new Path();
        private final Path mPart = new Path();
        private final RectF mTmp = new RectF();
        private final RectF mOriginRect = new RectF();
        private final float mDensity;
        private final int mStyle;
        private final int mGlassColor;
        private final int mGlassBlurColor;
        private final float mGlassBlurRadius;
        private final float mLiquidBlurRadius;
        private final float mGlossAlpha;
        private final float mRimStrength;
        private final int mInkColor;

        final RectF shape = new RectF();
        Origin origin;
        float originScaleX;
        float originScaleY;
        float radius;
        float bulgeTop;
        float bulgeBottom;
        float tip;
        float inkAlpha;
        float fillAlpha;
        int fillColor;
        float glassAlpha;
        boolean rowRevealing;
        float rimAlpha;
        float glowAlpha;
        float rippleAlpha;
        float rippleGrow;
        boolean neckVisible;
        boolean satVisible;
        float satX;
        float satY;
        float satRx;
        float satRy;
        float shineSweep;

        DropDrawable(float density, boolean night, int style) {
            mDensity = density;
            mStyle = style;
            boolean blur = style == STYLE_BLUR;
            int edge = blur && !night ? Color.argb(255, 70, 72, 82) : Color.WHITE;
            mInkColor = blur
                    ? (night ? Color.argb(70, 255, 255, 255) : Color.argb(60, 24, 26, 34))
                    : INK_COLOR;
            mInk.setStyle(Paint.Style.FILL);
            mInk.setColor(mInkColor);
            mFill.setStyle(Paint.Style.FILL);
            mGlass.setStyle(Paint.Style.FILL);
            if (blur) {
                mGlassColor = night ? Color.argb(34, 255, 255, 255) : Color.argb(30, 255, 255, 255);
                mGlassBlurColor = Color.argb(12, 255, 255, 255);
                mGlassBlurRadius = 44f * density;
            } else {
                mGlassColor = night ? Color.argb(92, 255, 255, 255)
                        : Color.argb(190, 255, 255, 255);
                mGlassBlurColor = night ? Color.argb(40, 255, 255, 255)
                        : Color.argb(70, 255, 255, 255);
                mGlassBlurRadius = 30f * density;
            }
            mLiquidBlurRadius = 22f * density;
            mGlossAlpha = blur ? 0.8f : 0.85f;
            mRimStrength = blur ? 0.95f : 0.7f;
            mRim.setStyle(Paint.Style.STROKE);
            mRim.setStrokeWidth((blur ? 1.4f : 1.6f) * density);
            mRim.setColor(edge);
            mGlow.setStyle(Paint.Style.FILL);
            mGlow.setColor(Color.WHITE);
            mGlow.setMaskFilter(new BlurMaskFilter(16f * density, BlurMaskFilter.Blur.NORMAL));
            mRipple.setStyle(Paint.Style.STROKE);
            mRipple.setStrokeWidth(1.2f * density);
            mRipple.setColor(Color.WHITE);
            mGloss.setStyle(Paint.Style.STROKE);
            mGloss.setStrokeWidth(1.3f * density);
            mGloss.setColor(edge);
            mShine.setStyle(Paint.Style.FILL);
            mShine.setColor(Color.WHITE);
            mShine.setMaskFilter(new BlurMaskFilter(1.5f * density, BlurMaskFilter.Blur.NORMAL));
        }

        int inkColor() {
            return mInkColor;
        }

        void reset() {
            shineSweep = 0f;
            originScaleX = 0f;
            originScaleY = 0f;
            shape.setEmpty();
            radius = 0f;
            bulgeTop = 0f;
            bulgeBottom = 0f;
            tip = 0f;
            inkAlpha = 0f;
            fillAlpha = 0f;
            glassAlpha = 0f;
            rowRevealing = false;
            rimAlpha = 0f;
            glowAlpha = 0f;
            rippleAlpha = 0f;
            rippleGrow = 0f;
            neckVisible = false;
            satVisible = false;
        }

        void setShape(RectF rect, float r, float top, float bottom, float tipLength) {
            shape.set(rect);
            radius = r;
            bulgeTop = top;
            bulgeBottom = bottom;
            tip = tipLength;
        }

        void setSatellite(float x, float y, float rx, float ry) {
            satVisible = rx > 0.3f && ry > 0.3f;
            satX = x;
            satY = y;
            satRx = rx;
            satRy = ry;
        }

        void setNeck(float ax, float ay, float topWidth, float bx, float by, float bottomWidth,
                float waist) {
            neckVisible = true;
            float my = MathUtils.lerp(ay, by, 0.55f);
            float mx = MathUtils.lerp(ax, bx, 0.55f);
            float ta = topWidth / 2f;
            float tb = bottomWidth / 2f;
            float tw = waist / 2f;
            float k1 = (my - ay) * 0.55f;
            float k2 = (by - my) * 0.55f;
            mNeck.rewind();
            mNeck.moveTo(ax - ta, ay);
            mNeck.cubicTo(ax - ta, ay + k1, mx - tw, my - k1, mx - tw, my);
            mNeck.cubicTo(mx - tw, my + k2, bx - tb, by - k2, bx - tb, by);
            mNeck.lineTo(bx + tb, by);
            mNeck.cubicTo(bx + tb, by - k2, mx + tw, my + k2, mx + tw, my);
            mNeck.cubicTo(mx + tw, my - k1, ax + ta, ay + k1, ax + ta, ay);
            mNeck.close();
        }

        private void buildShape() {
            RectF r = shape;
            float h = r.height();
            float rr = Math.max(0f, Math.min(radius, Math.min(h, r.width()) / 2f));
            float l = r.left;
            float t = r.top;
            float ri = r.right;
            float b = r.bottom;
            float cy = r.centerY();
            float span = (ri - l) - 2f * rr;
            float c = 4f / 3f;
            mShape.rewind();
            mShape.moveTo(l + rr, t);
            mShape.cubicTo(l + rr + span / 3f, t - bulgeTop * c,
                    ri - rr - span / 3f, t - bulgeTop * c, ri - rr, t);
            if (tip > 0.5f) {
                float rx = rr + tip;
                float hh = h / 2f;
                mShape.cubicTo(ri - rr + rx * K, t, ri + tip, cy - hh * K, ri + tip, cy);
                mShape.cubicTo(ri + tip, cy + hh * K, ri - rr + rx * K, b, ri - rr, b);
            } else {
                mShape.cubicTo(ri - rr + rr * K, t, ri, t + rr - rr * K, ri, t + rr);
                mShape.lineTo(ri, b - rr);
                mShape.cubicTo(ri, b - rr + rr * K, ri - rr + rr * K, b, ri - rr, b);
            }
            mShape.cubicTo(ri - rr - span / 3f, b + bulgeBottom * c,
                    l + rr + span / 3f, b + bulgeBottom * c, l + rr, b);
            if (tip > 0.5f) {
                float rx = rr + tip;
                float hh = h / 2f;
                mShape.cubicTo(l + rr - rx * K, b, l - tip, cy + hh * K, l - tip, cy);
                mShape.cubicTo(l - tip, cy - hh * K, l + rr - rx * K, t, l + rr, t);
            } else {
                mShape.cubicTo(l + rr - rr * K, b, l, b - rr + rr * K, l, b - rr);
                mShape.lineTo(l, t + rr);
                mShape.cubicTo(l, t + rr - rr * K, l + rr - rr * K, t, l + rr, t);
            }
            mShape.close();
        }

        private static int alpha(float a) {
            return Math.round(255f * MathUtils.constrain(a, 0f, 1f));
        }


        // Blur only our local wallpaper. Window blur would sample the app behind Settings.
        private final Path mClip = new Path();

        private void updateBlur(RectF bounds, float corner, float radius, int color, Canvas canvas) {
            if (bounds == null || radius < 1f || !canvas.isHardwareAccelerated()) return;
            if (!mBlurred.hasDisplayList()) {
                mBlurred.setPosition(0, 0, getWidth(), getHeight());
                mBlurred.setRenderEffect(RenderEffect.createBlurEffect(
                        dp(22), dp(22), Shader.TileMode.CLAMP));
                Canvas backdrop = mBlurred.beginRecording();
                mBackdrop.draw(backdrop);
                mBlurred.endRecording();
            }
            mBlurred.setAlpha(Math.min(1f, radius / dp(22)));
            mClip.rewind();
            mClip.addRoundRect(bounds, corner, corner, Path.Direction.CW);
            int save = canvas.save();
            canvas.clipPath(mClip);
            canvas.drawRenderNode(mBlurred);
            canvas.drawColor(color);
            canvas.restoreToCount(save);
        }

        private void drawShine(Canvas canvas, RectF body, float strength) {
            if (strength <= 0.01f || body.isEmpty()) return;
            float w = body.width();
            float h = body.height();
            float ry = Math.max(h * 0.14f, 0.6f * mDensity);
            float rx = Math.max(Math.min(w * 0.16f, h * 0.38f), ry);
            float cx = body.left + Math.min(w * 0.3f, h * 0.55f);
            float cy = body.top + h * 0.3f;
            mTmp.set(cx - rx, cy - ry, cx + rx, cy + ry);
            mShine.setAlpha(alpha(0.8f * strength));
            canvas.drawOval(mTmp, mShine);
        }

        private void drawSweep(Canvas canvas, RectF body, float sweep, float strength) {
            if (sweep <= 0f || sweep >= 1f || strength <= 0.01f || body.isEmpty()) return;
            float h = body.height();
            float rx = Math.min(body.width() * 0.22f, h * 1.4f);
            float ry = Math.max(h * 0.12f, 0.8f * mDensity);
            float cx = MathUtils.lerp(body.left + rx, body.right - rx, sweep);
            float cy = body.top + h * 0.26f;
            mTmp.set(cx - rx, cy - ry, cx + rx, cy + ry);
            mShine.setAlpha(alpha(0.7f * strength * (float) Math.sin(Math.PI * sweep)));
            canvas.drawOval(mTmp, mShine);
        }

        @Override
        public void draw(Canvas canvas) {
            Origin o = origin;
            if (o == null) return;

            boolean hasShape = !shape.isEmpty();
            if (hasShape) buildShape();
            boolean liquid = mStyle != STYLE_CLASSIC;
            boolean blurStyle = mStyle == STYLE_BLUR;

            boolean originVisible = originScaleX > 0.01f && originScaleY > 0.01f;
            float originCorner = 0f;
            if (originVisible) {
                float hw = o.halfW * originScaleX;
                float hh = o.halfH * originScaleY;
                mOriginRect.set(o.cx - hw, o.cy - hh, o.cx + hw, o.cy + hh);
                originCorner = Math.min(hw, hh);
            }
            boolean originMoving = !o.physical || neckVisible
                    || Math.abs(originScaleX - 1f) > 0.005f
                    || Math.abs(originScaleY - 1f) > 0.005f;

            if (hasShape && glowAlpha > 0.003f) {
                mGlow.setAlpha(alpha(glowAlpha * 0.55f));
                canvas.drawPath(mShape, mGlow);
            }

            float shapeCorner = hasShape
                    ? Math.min(radius, Math.min(shape.height(), shape.width()) / 2f) : 0f;
            float liquidShape = blurStyle && hasShape ? Math.max(inkAlpha, fillAlpha) : 0f;
            float shapeBlur = Math.max(mGlassBlurRadius * glassAlpha,
                    mLiquidBlurRadius * liquidShape);
            // A backdrop blur cuts through the window, including any row already drawn.
            if (rowRevealing) shapeBlur = 0f;
            int shapeTint = Color.argb(Math.round(Color.alpha(mGlassBlurColor) * glassAlpha),
                    255, 255, 255);
            updateBlur(hasShape ? shape : null, shapeCorner, shapeBlur, shapeTint, canvas);
            if (blurStyle) {
                updateBlur(originVisible && originMoving ? mOriginRect : null,
                        originCorner, mLiquidBlurRadius, Color.TRANSPARENT, canvas);
                if (satVisible) {
                    mTmp.set(satX - satRx, satY - satRy, satX + satRx, satY + satRy);
                }
                updateBlur(satVisible ? mTmp : null, Math.min(satRx, satRy),
                        mLiquidBlurRadius * 0.6f, Color.TRANSPARENT, canvas);
            }

            boolean shapeIsLiquid = hasShape && inkAlpha > (blurStyle ? 0.99f : 0.3f);
            if (liquid) {
                mUnion.rewind();
                if (originVisible && originMoving) {
                    // Seed the empty path directly before combining overlapping parts.
                    mUnion.addRoundRect(mOriginRect, originCorner, originCorner,
                            Path.Direction.CW);
                }
                if (neckVisible) {
                    mUnion.op(mNeck, Path.Op.UNION);
                }
                if (shapeIsLiquid) {
                    mUnion.op(mShape, Path.Op.UNION);
                }
                if (satVisible) {
                    mPart.rewind();
                    mPart.addOval(satX - satRx, satY - satRy, satX + satRx, satY + satRy,
                            Path.Direction.CW);
                    mUnion.op(mPart, Path.Op.UNION);
                }
            }

            if (blurStyle) {
                if (!mUnion.isEmpty()) {
                    canvas.drawPath(mUnion, mInk);
                }
                if (hasShape && !shapeIsLiquid && inkAlpha > 0.003f) {
                    int base = mInk.getAlpha();
                    mInk.setAlpha(Math.round(base * MathUtils.constrain(inkAlpha, 0f, 1f)));
                    canvas.drawPath(mShape, mInk);
                    mInk.setAlpha(base);
                }
            } else {
                if (originVisible) {
                    canvas.drawRoundRect(mOriginRect, originCorner, originCorner, mInk);
                }
                if (neckVisible) {
                    canvas.drawPath(mNeck, mInk);
                }
                if (satVisible) {
                    mTmp.set(satX - satRx, satY - satRy, satX + satRx, satY + satRy);
                    canvas.drawOval(mTmp, mInk);
                }
                if (hasShape && inkAlpha > 0.003f) {
                    int base = mInk.getAlpha();
                    mInk.setAlpha(Math.round(base * MathUtils.constrain(inkAlpha, 0f, 1f)));
                    canvas.drawPath(mShape, mInk);
                    mInk.setAlpha(base);
                }
            }

            if (liquid) {
                if (!mUnion.isEmpty()) {
                    mGloss.setAlpha(alpha(mGlossAlpha));
                    canvas.drawPath(mUnion, mGloss);
                }
                if (hasShape && !shapeIsLiquid && inkAlpha > 0.003f && !blurStyle) {
                    mGloss.setAlpha(alpha(mGlossAlpha * inkAlpha));
                    canvas.drawPath(mShape, mGloss);
                }
                if (hasShape && inkAlpha > 0.003f) {
                    drawShine(canvas, shape, inkAlpha);
                    if (mStyle == STYLE_GLOSSY) {
                        drawSweep(canvas, shape, shineSweep, inkAlpha);
                    }
                }
                if (originVisible && originMoving) {
                    drawShine(canvas, mOriginRect, 0.8f);
                }
                if (satVisible) {
                    mTmp.set(satX - satRx, satY - satRy, satX + satRx, satY + satRy);
                    drawShine(canvas, mTmp, 0.7f);
                }
            }

            if (hasShape && fillAlpha > 0.003f) {
                mFill.setColor(fillColor);
                mFill.setAlpha(alpha(fillAlpha * Color.alpha(fillColor) / 255f));
                canvas.drawPath(mShape, mFill);
            }
            if (hasShape && glassAlpha > 0.003f) {
                mGlass.setColor(mGlassColor);
                mGlass.setAlpha(alpha(glassAlpha * Color.alpha(mGlassColor) / 255f));
                canvas.drawPath(mShape, mGlass);
            }
            if (hasShape && rimAlpha > 0.003f) {
                mRim.setAlpha(alpha(rimAlpha * mRimStrength));
                canvas.drawPath(mShape, mRim);
            }
            if (hasShape && rippleAlpha > 0.003f) {
                mTmp.set(shape);
                mTmp.inset(-rippleGrow, -rippleGrow);
                float rr = Math.min(radius + rippleGrow, mTmp.height() / 2f);
                mRipple.setAlpha(alpha(rippleAlpha));
                canvas.drawRoundRect(mTmp, rr, rr, mRipple);
            }
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
