/*
 * Copyright (C) 2018-2025 crDroid Android Project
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

package com.android.systemui.lunaris.batterybar;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.drawable.Animatable;
import android.os.BatteryManager;
import android.provider.Settings;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.MathUtils;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.AnimationUtils;
import android.view.animation.Interpolator;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;

import com.android.systemui.Dependency;
import com.android.systemui.tuner.TunerService;

public class BatteryBar extends RelativeLayout implements Animatable, TunerService.Tunable {

    private static final String TAG = BatteryBar.class.getSimpleName();

    // One sweep of the charging animation, and the rest before the next one
    private static final long SWEEP_DURATION_MS = 1000;
    private static final long SWEEP_PAUSE_MS = 3000;

    // Longer than one frame at 120Hz and shorter than two: draws on every second frame there
    // and on every frame at 60Hz, so the steps stay even.
    private static final long SWEEP_FRAME_DELAY_MS = 10;

    private static final Interpolator SWEEP_INTERPOLATOR = new AccelerateInterpolator();

    // When to use the low battery color
    private static final int BATTERY_LOW_VALUE = 20;

    private boolean mAttached = false;
    private int mBatteryLevel = 0;
    private int mChargingLevel = -1;
    private boolean mBatteryCharging = false;
    private boolean shouldAnimateCharging = true;
    private boolean isAnimating = false;
    private boolean mScreenOff = false;
    private long mSweepStart;
    private final Runnable mSweepStarter = this::startSweep;
    private final Runnable mSweepFrame = this::drawSweep;

    int mLocation;
    private int mColor;
    private int mChargingColor;
    private int mBatteryLowColor;
    private boolean mUseChargingColor;
    private boolean mBlendColor;
    private boolean mBlendColorReversed;

    LinearLayout mBatteryBarLayout;
    View mBatteryBar;

    LinearLayout mChargerLayout;
    View mCharger;

    public static final int STYLE_REGULAR = 0;
    public static final int STYLE_SYMMETRIC = 1;

    boolean vertical = false;

    private static final String STATUSBAR_BATTERY_BAR =
            "system:" + Settings.System.STATUSBAR_BATTERY_BAR;
    private static final String STATUSBAR_BATTERY_BAR_COLOR =
            "system:" + Settings.System.STATUSBAR_BATTERY_BAR_COLOR;
    private static final String STATUSBAR_BATTERY_BAR_CHARGING_COLOR =
            "system:" + Settings.System.STATUSBAR_BATTERY_BAR_CHARGING_COLOR;
    private static final String STATUSBAR_BATTERY_BAR_BATTERY_LOW_COLOR =
            "system:" + Settings.System.STATUSBAR_BATTERY_BAR_BATTERY_LOW_COLOR;
    private static final String STATUSBAR_BATTERY_BAR_ANIMATE =
            "system:" + Settings.System.STATUSBAR_BATTERY_BAR_ANIMATE;
    private static final String STATUSBAR_BATTERY_BAR_ENABLE_CHARGING_COLOR =
            "system:" + Settings.System.STATUSBAR_BATTERY_BAR_ENABLE_CHARGING_COLOR;
    private static final String STATUSBAR_BATTERY_BAR_BLEND_COLOR =
            "system:" + Settings.System.STATUSBAR_BATTERY_BAR_BLEND_COLOR;
    private static final String STATUSBAR_BATTERY_BAR_BLEND_COLOR_REVERSE =
            "system:" + Settings.System.STATUSBAR_BATTERY_BAR_BLEND_COLOR_REVERSE;

    public BatteryBar(Context context) {
        this(context, null);
    }

    public BatteryBar(Context context, boolean isCharging, int currentCharge) {
        this(context, null);

        mBatteryLevel = currentCharge;
        mBatteryCharging = isCharging;
    }

    public BatteryBar(Context context, boolean isCharging, int currentCharge, boolean isVertical) {
        this(context, null);

        mBatteryLevel = currentCharge;
        mBatteryCharging = isCharging;
        vertical = isVertical;
    }

    public BatteryBar(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public BatteryBar(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();

        if (mAttached)
            return;

        mAttached = true;

        mBatteryBarLayout = new LinearLayout(mContext);
        addView(mBatteryBarLayout, new RelativeLayout.LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.MATCH_PARENT));

        mBatteryBar = new View(mContext);
        mBatteryBarLayout.addView(mBatteryBar, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        DisplayMetrics metrics = getContext().getResources().getDisplayMetrics();
        float dp = 4f;
        int pixels = (int) (metrics.density * dp + 0.5f);

        // charger
        mChargerLayout = new LinearLayout(mContext);

        if (vertical)
            addView(mChargerLayout, new RelativeLayout.LayoutParams(LayoutParams.MATCH_PARENT,
                    pixels));
        else
            addView(mChargerLayout, new RelativeLayout.LayoutParams(pixels,
                    LayoutParams.MATCH_PARENT));

        mCharger = new View(mContext);
        mChargerLayout.setVisibility(View.GONE);
        mChargerLayout.addView(mCharger, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        getContext().registerReceiver(mIntentReceiver, filter, null, getHandler());

        Dependency.get(TunerService.class).addTunable(this,
                STATUSBAR_BATTERY_BAR,
                STATUSBAR_BATTERY_BAR_COLOR,
                STATUSBAR_BATTERY_BAR_CHARGING_COLOR,
                STATUSBAR_BATTERY_BAR_BATTERY_LOW_COLOR,
                STATUSBAR_BATTERY_BAR_ANIMATE,
                STATUSBAR_BATTERY_BAR_ENABLE_CHARGING_COLOR,
                STATUSBAR_BATTERY_BAR_BLEND_COLOR,
                STATUSBAR_BATTERY_BAR_BLEND_COLOR_REVERSE);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();

        if (!mAttached)
            return;

        mAttached = false;

        stop();
        Dependency.get(TunerService.class).removeTunable(this);
        getContext().unregisterReceiver(mIntentReceiver);
    }

    private final BroadcastReceiver mIntentReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();

            if (Intent.ACTION_BATTERY_CHANGED.equals(action)) {
                mBatteryLevel = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0);
                mBatteryCharging = intent.getIntExtra(BatteryManager.EXTRA_STATUS, 0) == BatteryManager.BATTERY_STATUS_CHARGING;
                if (mBatteryCharging && mBatteryLevel < 100) {
                    start();
                } else {
                    stop();
                }
                setProgress(mBatteryLevel);
            } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                mScreenOff = true;
                stop();
            } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                mScreenOff = false;
                if (mBatteryCharging && mBatteryLevel < 100) {
                    start();
                }
            }
        }
    };

    @Override
    public void onTuningChanged(String key, String newValue) {
        switch (key) {
            case STATUSBAR_BATTERY_BAR:
                mLocation =
                        TunerService.parseInteger(newValue, 0);
                break;
            case STATUSBAR_BATTERY_BAR_COLOR:
                mColor =
                        TunerService.parseInteger(newValue, 0xff76c124);
                break;
            case STATUSBAR_BATTERY_BAR_CHARGING_COLOR:
                mChargingColor =
                        TunerService.parseInteger(newValue, 0xffffc90f);
                break;
            case STATUSBAR_BATTERY_BAR_BATTERY_LOW_COLOR:
                mBatteryLowColor =
                        TunerService.parseInteger(newValue, 0xfff90028);
                break;
            case STATUSBAR_BATTERY_BAR_ANIMATE:
                shouldAnimateCharging =
                        TunerService.parseIntegerSwitch(newValue, true);
                break;
            case STATUSBAR_BATTERY_BAR_ENABLE_CHARGING_COLOR:
                mUseChargingColor =
                        TunerService.parseIntegerSwitch(newValue, true);
                break;
            case STATUSBAR_BATTERY_BAR_BLEND_COLOR:
                mBlendColor =
                        TunerService.parseIntegerSwitch(newValue, true);
                break;
            case STATUSBAR_BATTERY_BAR_BLEND_COLOR_REVERSE:
                mBlendColorReversed =
                        TunerService.parseIntegerSwitch(newValue, false);
                break;
            default:
                break;
        }
        if (mLocation > 0 && shouldAnimateCharging && mBatteryCharging && mBatteryLevel < 100) {
            start();
        } else {
            stop();
        }
        setProgress(mBatteryLevel);
    }

    private void setProgress(int n) {
        if (vertical) {
            int w = (int) (((getHeight() / 100.0) * n) + 0.5);
            RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) mBatteryBarLayout
                    .getLayoutParams();
            params.height = w;
            mBatteryBarLayout.setLayoutParams(params);

        } else {
            int w = (int) (((getWidth() / 100.0) * n) + 0.5);
            RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) mBatteryBarLayout
                    .getLayoutParams();
            params.width = w;
            mBatteryBarLayout.setLayoutParams(params);
        }
        // Update color
        int color = getColorForPercent(n);
        mBatteryBar.setBackgroundColor(color);
        mCharger.setBackgroundColor(color);
    }

    @Override
    public void start() {
        if (isAnimating || mScreenOff || !shouldAnimateCharging || mChargerLayout == null)
            return;

        isAnimating = true;
        startSweep();
    }

    private void startSweep() {
        mSweepStart = AnimationUtils.currentAnimationTimeMillis();
        moveCharger(0f);
        mChargerLayout.setVisibility(View.VISIBLE);
        postOnAnimation(mSweepFrame);
    }

    private void drawSweep() {
        long time = Math.max(0, AnimationUtils.currentAnimationTimeMillis() - mSweepStart);
        if (time >= SWEEP_DURATION_MS) {
            mChargerLayout.setVisibility(View.INVISIBLE);
            postDelayed(mSweepStarter, SWEEP_PAUSE_MS);
            return;
        }
        moveCharger(SWEEP_INTERPOLATOR.getInterpolation(time / (float) SWEEP_DURATION_MS));
        postOnAnimationDelayed(mSweepFrame, SWEEP_FRAME_DELAY_MS);
    }

    private void moveCharger(float fraction) {
        if (vertical) {
            mChargerLayout.setTranslationX(getX());
            mChargerLayout.setTranslationY(
                    MathUtils.lerp(getHeight(), mBatteryBarLayout.getHeight(), fraction));
        } else {
            mChargerLayout.setTranslationX(
                    MathUtils.lerp(getWidth(), mBatteryBarLayout.getWidth(), fraction));
            mChargerLayout.setTranslationY(getTop());
        }
    }

    @Override
    public void stop() {
        removeCallbacks(mSweepStarter);
        removeCallbacks(mSweepFrame);
        if (mChargerLayout != null) {
            mChargerLayout.setVisibility(View.GONE);
        }
        isAnimating = false;
    }

    @Override
    public boolean isRunning() {
        return isAnimating;
    }

    private static int getBlendColorForPercent(int fullColor, int emptyColor, boolean reversed,
                                        int percentage) {
        float[] newColor = new float[3];
        float[] empty = new float[3];
        float[] full = new float[3];
        Color.colorToHSV(fullColor, full);
        int fullAlpha = Color.alpha(fullColor);
        Color.colorToHSV(emptyColor, empty);
        int emptyAlpha = Color.alpha(emptyColor);
        float blendFactor = percentage/100f;
        if (reversed) {
            if (empty[0] < full[0]) {
                empty[0] += 360f;
            }
            newColor[0] = empty[0] - (empty[0]-full[0])*blendFactor;
        } else {
            if (empty[0] > full[0]) {
                full[0] += 360f;
            }
            newColor[0] = empty[0] + (full[0]-empty[0])*blendFactor;
        }
        if (newColor[0] > 360f) {
            newColor[0] -= 360f;
        } else if (newColor[0] < 0) {
            newColor[0] += 360f;
        }
        newColor[1] = empty[1] + ((full[1]-empty[1])*blendFactor);
        newColor[2] = empty[2] + ((full[2]-empty[2])*blendFactor);
        int newAlpha = (int) (emptyAlpha + ((fullAlpha-emptyAlpha)*blendFactor));
        return Color.HSVToColor(newAlpha, newColor);
    }

    private int getColorForPercent(int percentage) {
        if (mBatteryCharging && mUseChargingColor) {
            return mChargingColor;
        } else if (mBlendColor) {
            return getBlendColorForPercent(mColor, mBatteryLowColor,
                    mBlendColorReversed, percentage);
        } else {
            return percentage > BATTERY_LOW_VALUE ? mColor : mBatteryLowColor;
        }
    }

}
