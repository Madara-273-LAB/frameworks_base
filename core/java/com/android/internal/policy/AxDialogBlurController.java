/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.internal.policy;

import android.app.ActivityManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.ArrayMap;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;

import com.android.internal.R;
import com.android.internal.app.AlertActivity;
import com.android.internal.graphics.drawable.AxBlurCustomization;
import com.android.internal.graphics.drawable.AxBlurRimPainter;
import com.android.internal.graphics.drawable.BackgroundBlurDrawable;
import com.android.internal.util.ArrayUtils;

/**
 * Draws the glass rim on dialogs and toasts when the user asks for it. The surface below stays
 * as the app made it, solid and in its own color.
 *
 * @hide
 */
public final class AxDialogBlurController {
    // On a solid surface a wide edge looks like a frame.
    private static final float SOLID_RIM_WIDTH_SCALE = 0.4f;
    private static final float SOLID_RIM_ALPHA = 0.6f;
    private static final String[] BLUR_EXCLUDED_PACKAGES = {
            "com.google.android.inputmethod.latin",
	    "com.google.android.projection.gearhead",
            "com.google.android.youtube",
            "com.google.android.apps.maps",
            "ru.yandex.yandexmaps",
            "ru.yandex.yandexnavi",
            "com.waze",
    };

    private final Context mContext;
    private final Window mWindow;
    private final View mRootView;
    private final ContentResolver mResolver;
    private final ArrayMap<View, BackgroundRenderer> mBackgrounds = new ArrayMap<>();
    private final AxBlurCustomization mCustomization;
    private BlurObservers mObservers;
    private final ViewTreeObserver.OnPreDrawListener mPreDrawListener = () -> {
        updateBackgrounds();
        return true;
    };
    private final View.OnAttachStateChangeListener mAttachListener =
            new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View view) {
                    start();
                }

                @Override
                public void onViewDetachedFromWindow(View view) {
                    stop();
                }
            };
    private AxBlurCustomization.Rim mRim = AxBlurCustomization.Rim.NONE;
    private int mGeneration;

    public static AxDialogBlurController create(Window window, DecorView decor, boolean isDialog) {
        if ((!isDialog && !window.isFloating()
                && !(window.getCallback() instanceof AlertActivity))
                || !isSupported(window.getContext())) {
            return null;
        }
        return new AxDialogBlurController(window.getContext(), decor, window);
    }

    public static AxDialogBlurController createToast(Context context, View view,
            WindowManager.LayoutParams params, String packageName) {
        if (params.type != WindowManager.LayoutParams.TYPE_TOAST
                || ArrayUtils.contains(BLUR_EXCLUDED_PACKAGES, packageName)
                || !isSupported(context)) {
            return null;
        }
        return new AxDialogBlurController(context, view, null);
    }

    private static boolean isSupported(Context context) {
        final ApplicationInfo app = context.getApplicationInfo();
        return (app.isSystemApp() || app.isUpdatedSystemApp())
                && !ArrayUtils.contains(BLUR_EXCLUDED_PACKAGES, app.packageName)
                && ActivityManager.isHighEndGfx();
    }

    private AxDialogBlurController(Context context, View rootView, Window window) {
        mContext = context;
        mWindow = window;
        mRootView = rootView;
        mResolver = context.getContentResolver();
        mCustomization = AxBlurCustomization.getInstance(context);
    }

    public void prepare() {
        readSettings();
        updateBackgrounds();
    }

    public void attachToView() {
        mRootView.addOnAttachStateChangeListener(mAttachListener);
        prepare();
        if (mRootView.isAttachedToWindow()) {
            start();
        }
    }

    public void start() {
        final Handler handler = mRootView.getHandler();
        if (mObservers != null || handler == null) return;

        final BlurObservers observers = new BlurObservers(handler);
        mObservers = observers;
        mCustomization.addListener(observers.mCustomizationListener);
        mResolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.DIALOG_BLUR_ENABLED), false,
                observers.mSettingsObserver);
        mRootView.getViewTreeObserver().addOnPreDrawListener(mPreDrawListener);
        updateSettings();
    }

    public void stop() {
        mRootView.removeOnAttachStateChangeListener(mAttachListener);
        final BlurObservers observers = mObservers;
        if (observers != null) {
            mObservers = null;
            mCustomization.removeListener(observers.mCustomizationListener);
            observers.mHandler.removeCallbacks(observers.mUpdateSettings);
            mResolver.unregisterContentObserver(observers.mSettingsObserver);
            if (mRootView.getViewTreeObserver().isAlive()) {
                mRootView.getViewTreeObserver().removeOnPreDrawListener(mPreDrawListener);
            }
        }
        mRim = AxBlurCustomization.Rim.NONE;
        updateBackgrounds();
    }

    private final class BlurObservers {
        private final Handler mHandler;
        private final ContentObserver mSettingsObserver;
        private final Runnable mCustomizationListener;
        private final Runnable mUpdateSettings = () -> {
            if (mObservers == this) updateSettings();
        };

        BlurObservers(Handler handler) {
            mHandler = handler;
            mCustomizationListener = () -> {
                if (Looper.myLooper() == handler.getLooper()) {
                    mUpdateSettings.run();
                } else {
                    handler.removeCallbacks(mUpdateSettings);
                    handler.post(mUpdateSettings);
                }
            };
            mSettingsObserver = new ContentObserver(handler) {
                @Override
                public void onChange(boolean selfChange) {
                    mUpdateSettings.run();
                }
            };
        }
    }

    private void updateSettings() {
        readSettings();
        updateBackgrounds();
        for (int i = 0; i < mBackgrounds.size(); i++) {
            mBackgrounds.keyAt(i).invalidate();
        }
        mRootView.invalidate();
    }

    private void readSettings() {
        final AxBlurCustomization.Rim rim = mCustomization.getState().rim;
        if (!rim.enabled || Settings.System.getInt(
                mResolver, Settings.System.DIALOG_BLUR_ENABLED, 1) == 0) {
            mRim = AxBlurCustomization.Rim.NONE;
        } else if (rim.style == AxBlurCustomization.RIM_STYLE_SOFT_GLASS) {
            mRim = rim.withWidthScale(SOLID_RIM_WIDTH_SCALE);
        } else {
            mRim = rim;
        }
    }

    private void updateBackgrounds() {
        mGeneration++;
        if (mRim.enabled) {
            addBackgrounds(mRootView);
        }
        for (int i = mBackgrounds.size() - 1; i >= 0; i--) {
            final BackgroundRenderer renderer = mBackgrounds.valueAt(i);
            if (renderer.mGeneration != mGeneration) {
                final View view = mBackgrounds.keyAt(i);
                if (view.getAxDialogBlurRenderer() == renderer) {
                    view.setAxDialogBlurRenderer(null);
                }
                mBackgrounds.removeAt(i);
            }
        }
    }

    private void addBackgrounds(View view) {
        if (Boolean.TRUE.equals(view.getTag(R.id.ax_dialog_blur_owned))) return;
        final Drawable background = view.getBackground();
        final boolean fullScreenDecor = mWindow != null && view == mRootView
                && mWindow.getAttributes().width == ViewGroup.LayoutParams.MATCH_PARENT
                && mWindow.getAttributes().height == ViewGroup.LayoutParams.MATCH_PARENT;
        BackgroundRenderer renderer = mBackgrounds.get(view);
        if (!fullScreenDecor && background != null) {
            if (renderer != null && renderer.mBackground == background
                    && view.getAxDialogBlurRenderer() == renderer) {
                renderer.mGeneration = mGeneration;
                return;
            }
            if (background.getOpacity() != PixelFormat.TRANSPARENT) {
                if (surfaceDrawable(background) != null) {
                    renderer = new BackgroundRenderer(view, background);
                    mBackgrounds.put(view, renderer);
                    view.setAxDialogBlurRenderer(renderer);
                    renderer.mGeneration = mGeneration;
                }
                return;
            }
        }
        if (view instanceof ViewGroup) {
            final ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                final View child = group.getChildAt(i);
                if (child instanceof ViewGroup) {
                    addBackgrounds(child);
                }
            }
        }
    }

    private static Drawable surfaceDrawable(Drawable drawable) {
        if (drawable == null || drawable instanceof BackgroundBlurDrawable) return null;
        if (drawable.getCurrent() != drawable) {
            return surfaceDrawable(drawable.getCurrent());
        }
        if (drawable instanceof DrawableWrapper) {
            return surfaceDrawable(((DrawableWrapper) drawable).getDrawable());
        }
        if (drawable instanceof LayerDrawable) {
            final LayerDrawable layers = (LayerDrawable) drawable;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                if (layers.getDrawable(i) instanceof BackgroundBlurDrawable) return null;
            }
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                final Drawable surface = surfaceDrawable(layers.getDrawable(i));
                if (surface != null && surface.getOpacity() != PixelFormat.TRANSPARENT) {
                    return surface;
                }
            }
            return null;
        }
        if (drawable instanceof ColorDrawable) return drawable;
        if (drawable instanceof GradientDrawable) {
            final GradientDrawable gradient = (GradientDrawable) drawable;
            return gradient.getShape() == GradientDrawable.RECTANGLE ? gradient : null;
        }
        return null;
    }

    public final class BackgroundRenderer {
        private final View mView;
        private final Drawable mBackground;
        private final AxBlurRimPainter mRimPainter = new AxBlurRimPainter();
        private int mGeneration;

        private BackgroundRenderer(View view, Drawable background) {
            mView = view;
            mBackground = background;
        }

        public BackgroundRenderer copyForView(View view) {
            return new BackgroundRenderer(view, mBackground);
        }

        public void draw(Canvas canvas, Drawable background) {
            background.draw(canvas);
            if (!mRim.enabled || !canvas.isHardwareAccelerated() || background.getAlpha() == 0
                    || Boolean.TRUE.equals(mView.getTag(R.id.ax_dialog_blur_owned))) {
                return;
            }
            final Drawable surface = surfaceDrawable(background);
            if (surface == null || surface.getBounds().isEmpty()) return;
            final Rect bounds = surface.getBounds();
            float cornerRadius = 0f;
            float[] cornerRadii = null;
            if (surface instanceof GradientDrawable) {
                final GradientDrawable gradient = (GradientDrawable) surface;
                final float[] radii = gradient.getCornerRadii();
                if (radii != null && radii.length >= 8) {
                    cornerRadii = radii;
                } else {
                    cornerRadius = gradient.getCornerRadius();
                }
            }
            final boolean soft = mRim.style == AxBlurCustomization.RIM_STYLE_SOFT_GLASS;
            mRimPainter.draw(
                    canvas,
                    mRim,
                    mView.getResources().getDisplayMetrics().density,
                    bounds.left,
                    bounds.top,
                    bounds.right,
                    bounds.bottom,
                    cornerRadius,
                    cornerRadii,
                    soft ? Math.round(background.getAlpha() * SOLID_RIM_ALPHA)
                            : background.getAlpha());
        }
    }
}
