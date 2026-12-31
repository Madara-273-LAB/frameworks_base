/*
 * Copyright (C) 2008 The Android Open Source Project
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

package com.android.systemui.statusbar.phone;

import android.annotation.Nullable;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Insets;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Region;
import android.inputmethodservice.InputMethodService;
import android.os.RemoteException;
import android.util.AttributeSet;
import android.util.Log;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.IWindowManager;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsets;
import android.view.WindowManagerGlobal;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.window.DesktopExperienceFlags;

import androidx.annotation.NonNull;

import com.android.internal.policy.SystemBarUtils;
import com.android.settingslib.Utils;
import com.android.systemui.Gefingerpoken;
import com.android.systemui.res.R;
import com.android.systemui.shade.ShadeExpandsOnStatusBarLongPress;
import com.android.systemui.shade.StatusBarLongPressGestureDetector;
import com.android.systemui.shared.rotation.FloatingRotationButton;
import com.android.systemui.shared.rotation.RotationButtonController;
import com.android.systemui.statusbar.CommandQueue;
import com.android.systemui.statusbar.CommandQueue.Callbacks;
import com.android.systemui.statusbar.core.StatusBarConnectedDisplays;
import com.android.systemui.statusbar.window.StatusBarWindowView;
import com.android.systemui.statusbar.phone.userswitcher.StatusBarUserSwitcherContainer;
import com.android.systemui.statusbar.policy.Offset;
import com.android.systemui.statusbar.window.StatusBarWindowControllerStore;
import com.android.systemui.user.ui.binder.StatusBarUserChipViewBinder;
import com.android.systemui.user.ui.viewmodel.StatusBarUserChipViewModel;
import com.android.systemui.util.leak.RotationUtils;
import com.android.systemui.Dependency;
import com.android.systemui.rotation.RotationPolicyWrapper;

import java.util.ArrayList;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import kotlinx.coroutines.flow.MutableStateFlow;
import kotlinx.coroutines.flow.StateFlow;
import kotlinx.coroutines.flow.StateFlowKt;

public class PhoneStatusBarView extends FrameLayout implements Callbacks {
    private static final String TAG = "PhoneStatusBarView";
    private static final int MIN_NOTIFICATION_ICONS_DP = 14;

    private final CommandQueue mCommandQueue;
    private StatusBarWindowControllerStore mStatusBarWindowControllerStore;
    private boolean mShouldUpdateStatusBarHeightWhenControllerSet = false;
    private int mRotationOrientation = -1;
    private RotationButtonController mRotationButtonController;
    @Nullable
    private View mCutoutSpace;
    @Nullable
    private DisplayCutout mDisplayCutout;
    @Nullable
    private Rect mDisplaySize;
    private int mStatusBarHeight;
    @Nullable
    private Gefingerpoken mTouchEventHandler;
    @Nullable
    private BooleanSupplier mIsStatusBarInteractiveSupplier;
    @Nullable
    private HasCornerCutoutFetcher mHasCornerCutoutFetcher;
    @Nullable
    private InsetsFetcher mInsetsFetcher;
    private int mDensity;
    private float mFontScale;
    private StatusBarLongPressGestureDetector mStatusBarLongPressGestureDetector;
    private final Region mTouchableRegion = Region.obtain();

    private int mStatusBarPaddingStart = 0;
    private int mStatusBarPaddingTop = 0;
    private int mStatusBarPaddingEnd = 0;

    @Nullable
    private ViewGroup mStatusBarContents = null;
    @Nullable
    private View mStartSideContainer;
    @Nullable
    private ViewGroup mCenteredArea;

    /** Width of the camera cutout between the two sides, 0 when it is not between them. */
    private int mCutoutSpaceWidth = 0;

    @Nullable
    private View mIslandView;
    @Nullable
    private Consumer<IslandCamera> mIslandCameraListener;
    @Nullable
    private IslandCamera mIslandCamera;
    @Nullable
    private IntConsumer mIslandRoomListener;
    private int mIslandRoom = Integer.MAX_VALUE;

    /** Views narrowed for lack of space, with the width to restore before the next measure. */
    private final ArrayList<View> mNarrowedViews = new ArrayList<>();
    private final ArrayList<Integer> mNarrowedWidths = new ArrayList<>();
    /** Whether the island sits next to a corner cutout instead of around a centered one. */
    private boolean mIslandBesideCutout = false;
    private final MutableStateFlow<Boolean> mIslandShown =
            StateFlowKt.MutableStateFlow(false);

    /**
     * Draw this many pixels into the left/right side of the cutout to optimally use the space
     */
    private int mCutoutSideNudge = 0;

    private boolean mBrightnessControlEnabled;

    public PhoneStatusBarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mCommandQueue = Dependency.get(CommandQueue.class);

        // Only create FRB here if there is no navbar
        if (!hasNavigationBar()) {
            final Context lightContext = new ContextThemeWrapper(context,
                    Utils.getThemeAttr(context, R.attr.lightIconTheme));
            final Context darkContext = new ContextThemeWrapper(context,
                    Utils.getThemeAttr(context, R.attr.darkIconTheme));
            final int lightIconColor =
                    Utils.getColorAttrDefaultColor(lightContext, R.attr.singleToneColor);
            final int darkIconColor =
                    Utils.getColorAttrDefaultColor(darkContext, R.attr.singleToneColor);
            final FloatingRotationButton floatingRotationButton = new FloatingRotationButton(
                    context,
                    R.string.accessibility_rotate_button, R.layout.rotate_suggestion,
                    R.id.rotate_suggestion, R.dimen.floating_rotation_button_min_margin,
                    R.dimen.rounded_corner_content_padding,
                    R.dimen.floating_rotation_button_taskbar_left_margin,
                    R.dimen.floating_rotation_button_taskbar_bottom_margin,
                    R.dimen.floating_rotation_button_diameter, R.dimen.key_button_ripple_max_width,
                    R.bool.floating_rotation_button_position_left);

            final RotationPolicyWrapper rotationPolicyWrapper =
                    Dependency.get(RotationPolicyWrapper.class);
            mRotationButtonController = new RotationButtonController(rotationPolicyWrapper,
                    lightContext, lightIconColor, darkIconColor,
                    R.drawable.ic_sysbar_rotate_button_ccw_start_0,
                    R.drawable.ic_sysbar_rotate_button_ccw_start_90,
                    R.drawable.ic_sysbar_rotate_button_cw_start_0,
                    R.drawable.ic_sysbar_rotate_button_cw_start_90,
                    () -> getDisplay().getRotation());
            mRotationButtonController.setRotationButton(floatingRotationButton, null);
        }
    }

    @Override
    public void onRotationProposal(final int rotation, boolean isValid) {
        if (mRotationButtonController != null && !hasNavigationBar()) {
            mRotationButtonController.onRotationProposal(rotation, isValid);
        }
    }

    private boolean hasNavigationBar() {
        try {
            IWindowManager windowManager = WindowManagerGlobal.getWindowManagerService();
            return windowManager.hasNavigationBar(Display.DEFAULT_DISPLAY);
        } catch (RemoteException ex) { }
        return false;
    }

    void setLongPressGestureDetector(
            StatusBarLongPressGestureDetector statusBarLongPressGestureDetector) {
        if (ShadeExpandsOnStatusBarLongPress.isEnabled()) {
            mStatusBarLongPressGestureDetector = statusBarLongPressGestureDetector;
        }
    }

    void setTouchEventHandler(Gefingerpoken handler) {
        mTouchEventHandler = handler;
    }

    void setIsStatusBarInteractiveSupplier(BooleanSupplier isStatusBarInteractiveSupplier) {
        mIsStatusBarInteractiveSupplier = isStatusBarInteractiveSupplier;
    }

    void setHasCornerCutoutFetcher(@NonNull HasCornerCutoutFetcher cornerCutoutFetcher) {
        mHasCornerCutoutFetcher = cornerCutoutFetcher;
        updateCutoutLocation();
    }

    void setInsetsFetcher(@NonNull InsetsFetcher insetsFetcher) {
        mInsetsFetcher = insetsFetcher;
        updateSafeInsets();
    }

    void init(StatusBarUserChipViewModel viewModel) {
        StatusBarUserSwitcherContainer container = findViewById(R.id.user_switcher_container);
        StatusBarUserChipViewBinder.bind(container, viewModel);
    }

    /** Updates the status bar's touchable region. */
    public void updateTouchableRegion(Region touchableRegion) {
        mTouchableRegion.set(touchableRegion);
        getViewRootImpl().setTouchableRegion(touchableRegion);
    }

    public void offsetStatusBar(Offset offset) {
        if (mStatusBarContents == null) {
            return;
        }
        mStatusBarContents.setTranslationX(offset.getX());
        mStatusBarContents.setTranslationY(offset.getY());
        invalidate();
    }

    @Override
    public void onFinishInflate() {
        super.onFinishInflate();
        mCutoutSpace = findViewById(R.id.cutout_space_view);
        mStatusBarContents = (ViewGroup) findViewById(R.id.status_bar_contents);
        mStartSideContainer = findViewById(R.id.status_bar_start_side_container);
        mCenteredArea = findViewById(R.id.centered_area);

        updateResources();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (updateDisplayParameters()) {
            updateLayoutForCutout();
            updateWindowHeight();
        }

        if (mRotationButtonController != null && !hasNavigationBar()) {
            mCommandQueue.addCallback(this);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        mDisplayCutout = null;

        if (mRotationButtonController != null) {
            mCommandQueue.removeCallback(this);
        }
    }

    // Per b/300629388, we let the PhoneStatusBarView detect onConfigurationChanged to
    // updateResources, instead of letting the PhoneStatusBarViewController detect onConfigChanged
    // then notify PhoneStatusBarView.
    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateResources();

        // May trigger cutout space layout-ing
        if (updateDisplayParameters()) {
            updateLayoutForCutout();
            requestLayout();
        }
        updateWindowHeight();
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        if (updateDisplayParameters()) {
            updateLayoutForCutout();
            requestLayout();
        }
        return super.onApplyWindowInsets(insets);
    }


    void setExtraStatusBarPaddingDp(int startDp, int topDp, int endDp) {
        int startPx = convertToDip(startDp);
        int topPx = convertToDip(topDp);
        int endPx = convertToDip(endDp);

        if (mStatusBarPaddingStart == startPx
                && mStatusBarPaddingTop == topPx
                && mStatusBarPaddingEnd == endPx) {
            return;
        }

        mStatusBarPaddingStart = startPx;
        mStatusBarPaddingTop = topPx;
        mStatusBarPaddingEnd = endPx;

        updateResources();
        requestLayout();
    }

    private int convertToDip(int padding) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                padding,
                mContext.getResources().getDisplayMetrics()));
    }

    /**
     * @return boolean indicating if we need to update the cutout location / margins
     */
    private boolean updateDisplayParameters() {
        boolean changed = false;
        int newRotation = RotationUtils.getExactRotation(mContext);
        if (newRotation != mRotationOrientation) {
            changed = true;
            mRotationOrientation = newRotation;
        }

        if (!Objects.equals(getRootWindowInsets().getDisplayCutout(), mDisplayCutout)) {
            changed = true;
            mDisplayCutout = getRootWindowInsets().getDisplayCutout();
        }

        Configuration newConfiguration = mContext.getResources().getConfiguration();
        final Rect newSize = newConfiguration.windowConfiguration.getMaxBounds();
        if (!Objects.equals(newSize, mDisplaySize)) {
            changed = true;
            mDisplaySize = newSize;
        }

        int density = newConfiguration.densityDpi;
        if (density != mDensity) {
            changed = true;
            mDensity = density;
        }
        float fontScale = newConfiguration.fontScale;
        if (fontScale != mFontScale) {
            changed = true;
            mFontScale = fontScale;
        }
        return changed;
    }

    @Override
    public boolean onRequestSendAccessibilityEventInternal(View child, AccessibilityEvent event) {
        if (super.onRequestSendAccessibilityEventInternal(child, event)) {
            // The status bar is very small so augment the view that the user is touching
            // with the content of the status bar a whole. This way an accessibility service
            // may announce the current item as well as the entire content if appropriate.
            AccessibilityEvent record = AccessibilityEvent.obtain();
            onInitializeAccessibilityEvent(record);
            dispatchPopulateAccessibilityEvent(record);
            event.appendRecord(record);
            return true;
        }
        return false;
    }

    @Override
    public boolean dispatchHoverEvent(MotionEvent event) {
        if (mIsStatusBarInteractiveSupplier != null
                && !mIsStatusBarInteractiveSupplier.getAsBoolean()) {
            // Consume the event to prevent any calls to #onHoverEvent on status bar view or its
            // components, essentially making the status bar and its children completely
            // non-interactive.
            return true;
        }
        return super.dispatchHoverEvent(event);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (mIsStatusBarInteractiveSupplier != null
                && !mIsStatusBarInteractiveSupplier.getAsBoolean()) {
            // Consume the event to prevent any calls to #onTouchEvent on status bar view or its
            // components, essentially making the status bar and its children completely
            // non-interactive.
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // Touch events outside of the touchable regions are still received by this view. Touch
        // events started within the view should not be handled to allow app handle views behind
        // the status bar to handle the event. ACTION_MOVE and ACTION_UP events outside the
        // touchable region should still be handled so that an open notification shade can be
        // correctly updated and closed.
        if (DesktopExperienceFlags.ENABLE_REMOVE_STATUS_BAR_INPUT_LAYER.isTrue()
                && event.getAction() == MotionEvent.ACTION_DOWN
                && !mTouchableRegion.contains((int) event.getRawX(), (int) event.getRawY())) {
            return false;
        }

        if (ShadeExpandsOnStatusBarLongPress.isEnabled()
                && mStatusBarLongPressGestureDetector != null) {
            mStatusBarLongPressGestureDetector.handleTouch(event);
        }
        if (mTouchEventHandler == null) {
            Log.w(
                    TAG,
                    String.format(
                            "onTouch: No touch handler provided; eating gesture at (%d,%d)",
                            (int) event.getX(),
                            (int) event.getY()
                    )
            );
            return true;
        }
        return mTouchEventHandler.onTouchEvent(event);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        return mTouchEventHandler.onInterceptTouchEvent(event);
    }

    @Override
    public void setImeWindowStatus(int displayId, int vis, int backDisposition,
            boolean showImeSwitcher) {
        if (mRotationButtonController != null) {
            final boolean imeShown = (vis & InputMethodService.IME_VISIBLE) != 0;
            mRotationButtonController.getRotationButton().setCanShowRotationButton(!imeShown);
        }
    }

    public boolean getBrightnessControlEnabled() {
        return mBrightnessControlEnabled;
    }

    public void setBrightnessControlEnabled(boolean enabled) {
        mBrightnessControlEnabled = enabled;
    }

    public void updateResources() {
        mCutoutSideNudge = getResources().getDimensionPixelSize(
                R.dimen.display_cutout_margin_consumption);

        updateStatusBarHeight();
    }

    /**
     * Sets the store responsible for managing the status bar window controller.
     *
     * <p>This setter is used to facilitate dependency injection for the
     * {@link PhoneStatusBarViewController}, which receives the store via Dagger. This avoids
     * using the legacy {@link com.android.systemui.Dependency} pattern directly in the constructor.
     *
     * @param statusBarWindowControllerStore The {@link StatusBarWindowControllerStore} instance
     * to set
     */
    public void setStatusBarWindowControllerStore(
            StatusBarWindowControllerStore statusBarWindowControllerStore) {
        mStatusBarWindowControllerStore = statusBarWindowControllerStore;
        if (mShouldUpdateStatusBarHeightWhenControllerSet) {
            mShouldUpdateStatusBarHeightWhenControllerSet = false;
            updateWindowHeight();
        }
    }

    private void updateStatusBarHeight() {
        final int waterfallTopInset =
                mDisplayCutout == null ? 0 : mDisplayCutout.getWaterfallInsets().top;
        ViewGroup.LayoutParams layoutParams = getLayoutParams();
        mStatusBarHeight = SystemBarUtils.getStatusBarHeight(mContext);
        layoutParams.height = mStatusBarHeight - waterfallTopInset;
        updateSystemIconsContainerHeight();
        updatePaddings();
        setLayoutParams(layoutParams);
    }

    private void updateSystemIconsContainerHeight() {
        View systemIconsContainer = findViewById(R.id.system_icons);
        ViewGroup.LayoutParams layoutParams = systemIconsContainer.getLayoutParams();
        int newSystemIconsHeight =
                getResources().getDimensionPixelSize(R.dimen.status_bar_system_icons_height);
        if (layoutParams.height != newSystemIconsHeight) {
            layoutParams.height = newSystemIconsHeight;
            systemIconsContainer.setLayoutParams(layoutParams);
        }
    }

    private void updatePaddings() {
        int statusBarPaddingStart = getResources().getDimensionPixelSize(
                R.dimen.status_bar_padding_start);

        mStatusBarContents.setPaddingRelative(
                statusBarPaddingStart + mStatusBarPaddingStart,
                getResources().getDimensionPixelSize(R.dimen.status_bar_padding_top) + mStatusBarPaddingTop,
                getResources().getDimensionPixelSize(R.dimen.status_bar_padding_end) + mStatusBarPaddingEnd,
                0);

        if (mCenteredArea != null) {
            mCenteredArea.setPadding(
                    mCenteredArea.getPaddingLeft(),
                    getResources().getDimensionPixelSize(R.dimen.status_bar_padding_top)
                            + mStatusBarPaddingTop,
                    mCenteredArea.getPaddingRight(),
                    mCenteredArea.getPaddingBottom());
        }

        findViewById(R.id.notification_lights_out)
                .setPaddingRelative(0, statusBarPaddingStart + mStatusBarPaddingStart, 0, 0);

        findViewById(R.id.system_icons).setPaddingRelative(
                getResources().getDimensionPixelSize(R.dimen.status_bar_icons_padding_start),
                getResources().getDimensionPixelSize(R.dimen.status_bar_icons_padding_top),
                getResources().getDimensionPixelSize(R.dimen.status_bar_icons_padding_end),
                getResources().getDimensionPixelSize(R.dimen.status_bar_icons_padding_bottom)
        );
    }

    private void updateLayoutForCutout() {
        updateStatusBarHeight();
        updateCutoutLocation();
        updateSafeInsets();
    }

    private void updateCutoutLocation() {
        // Not all layouts have a cutout (e.g., Car)
        if (mCutoutSpace == null) {
            return;
        }

        boolean hasCornerCutout;
        if (mHasCornerCutoutFetcher != null) {
            hasCornerCutout = mHasCornerCutoutFetcher.fetchHasCornerCutout();
        } else {
            Log.e(TAG, "mHasCornerCutoutFetcher unexpectedly null");
            hasCornerCutout = true;
        }

        // A camera next to a corner is at the side as well, even if its area does not reach the edge.
        hasCornerCutout |= getSideCameraInsets() != null;

        updateIslandPlacement(hasCornerCutout);

        // The space stays visible even without a cutout, because onMeasure also uses it to keep
        // both sides away from the centered content.
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) mCutoutSpace.getLayoutParams();
        if (mDisplayCutout == null || mDisplayCutout.isEmpty() || hasCornerCutout) {
            mCutoutSpaceWidth = 0;
            lp.width = 0;
            return;
        }

        Rect bounds = mDisplayCutout.getBoundingRectTop();

        bounds.left = bounds.left + mCutoutSideNudge;
        bounds.right = bounds.right - mCutoutSideNudge;
        mCutoutSpaceWidth = Math.max(0, bounds.width());
        lp.width = mCutoutSpaceWidth;
        lp.height = bounds.height();
    }

    /**
     * Registers the dynamic island. It is drawn around a centered cutout. Next to a corner cutout
     * it becomes a regular item of the row instead, so it grows in one direction only and moves
     * everything else aside.
     */
    public void setIslandView(@NonNull View islandView, @NonNull Consumer<IslandCamera> cameraListener,
            @NonNull IntConsumer roomListener) {
        mIslandView = islandView;
        mIslandCameraListener = cameraListener;
        mIslandRoomListener = roomListener;
        // The island reaches out of the row to include a corner camera.
        setClipChildren(false);
        setClipToPadding(false);
        if (mCenteredArea != null) {
            mCenteredArea.addView(islandView);
        }
        mIslandBesideCutout = false;
        updateCutoutLocation();
    }

    /** Whether the dynamic island currently shows something. */
    public StateFlow<Boolean> isIslandShown() {
        return mIslandShown;
    }

    /** Whether the dynamic island currently shows something at a centered camera. */
    public boolean isIslandShownInCenter() {
        return mIslandShown.getValue() && !mIslandBesideCutout;
    }

    /** Makes room for the island: centered network traffic moves to the end side meanwhile. */
    public void setIslandShown(boolean shown) {
        mIslandShown.setValue(shown);
        updateIslandOverflow();

        final View traffic = findViewById(R.id.network_traffic_holder_center);
        final ViewGroup target =
                shown ? findViewById(R.id.status_bar_end_side_content) : mCenteredArea;
        if (traffic == null || target == null || traffic.getParent() == target) {
            return;
        }
        ((ViewGroup) traffic.getParent()).removeView(traffic);
        // Right after the centered clock, or before everything else on the end side.
        target.addView(traffic, shown ? 0 : Math.min(1, target.getChildCount()));
    }

    private void updateIslandPlacement(boolean hasCornerCutout) {
        if (mIslandView == null || mCenteredArea == null || mStatusBarContents == null) {
            return;
        }

        final Rect cutout = mDisplayCutout == null ? null : mDisplayCutout.getBoundingRectTop();
        // hasCornerCutout is also true when this rotation has no cutout at the top at all.
        final boolean beside = hasCornerCutout && cutout != null && !cutout.isEmpty();
        final ViewGroup target = beside ? mStatusBarContents : mCenteredArea;
        int index = -1;
        if (beside) {
            final int displayWidth =
                    getResources().getConfiguration().windowConfiguration.getMaxBounds().width();
            final boolean cutoutOnLeft = cutout.centerX() < displayWidth / 2;
            final boolean atStart = cutoutOnLeft != isLayoutRtl();
            final int lastIndex = target.getChildCount()
                    - (mIslandView.getParent() == target ? 1 : 0);
            index = atStart ? 0 : lastIndex;
        }

        final boolean moved = mIslandView.getParent() != target
                || (beside && target.indexOfChild(mIslandView) != index);
        if (moved) {
            ((ViewGroup) mIslandView.getParent()).removeView(mIslandView);
            target.addView(mIslandView, index);
        }
        if (mIslandBesideCutout != beside) {
            mIslandBesideCutout = beside;
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        restoreNarrowedViews();
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        if (reserveCenteredSpace()) {
            forceRowLayout();
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
        if (fitRow()) {
            forceRowLayout();
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
        updateIslandRoom();
    }

    private void forceRowLayout() {
        final int[] ids = {
                R.id.status_bar_contents,
                R.id.status_bar_start_side_container,
                R.id.status_bar_start_side_content,
                R.id.status_bar_start_side_except_heads_up,
                R.id.status_bar_end_side_container,
                R.id.status_bar_end_side_content,
                R.id.system_icons,
        };
        for (int id : ids) {
            final View view = findViewById(id);
            if (view != null) {
                view.forceLayout();
            }
        }
    }

    private void restoreNarrowedViews() {
        if (mNarrowedViews.isEmpty()) {
            return;
        }
        for (int i = 0; i < mNarrowedViews.size(); i++) {
            final View view = mNarrowedViews.get(i);
            view.getLayoutParams().width = mNarrowedWidths.get(i);
            view.setClipBounds(null);
        }
        mNarrowedViews.clear();
        mNarrowedWidths.clear();
        forceRowLayout();
    }

    private void narrowView(View view, int width) {
        mNarrowedViews.add(view);
        mNarrowedWidths.add(view.getLayoutParams().width);
        view.getLayoutParams().width = width;
        if (width == 0) {
            view.setClipBounds(new Rect());
        }
    }

    /** Hides the given views one by one until {@code excess} pixels are gained. */
    private int hideUntilFits(int excess, int... ids) {
        for (int id : ids) {
            final View view = findViewById(id);
            if (excess <= 0) {
                break;
            }
            final int width = getNaturalWidth(view);
            if (width > 0) {
                narrowView(view, 0);
                excess -= width;
            }
        }
        return excess;
    }

    private int getNaturalWidth(@Nullable View view) {
        if (view == null || view.getVisibility() == View.GONE) {
            return 0;
        }
        final int height = Math.max(0, mStatusBarContents.getMeasuredHeight()
                - mStatusBarContents.getPaddingTop() - mStatusBarContents.getPaddingBottom());
        view.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
        int width = view.getMeasuredWidth();
        if (view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp) {
            width += lp.getMarginStart() + lp.getMarginEnd();
        }
        return width;
    }

    private int getNaturalChildrenWidth(ViewGroup group) {
        if (group.getVisibility() == View.GONE) {
            return 0;
        }
        int width = group.getPaddingStart() + group.getPaddingEnd();
        for (int i = 0; i < group.getChildCount(); i++) {
            width += getNaturalWidth(group.getChildAt(i));
        }
        return width;
    }

    /** Width of the end side with only the battery and the icons which never collapse. */
    private int getMinimumEndWidth() {
        final View systemIcons = findViewById(R.id.system_icons);
        final View statusIcons = findViewById(R.id.statusIcons);
        if (systemIcons == null || systemIcons.getVisibility() == View.GONE) {
            return 0;
        }
        if (!(statusIcons instanceof StatusIconContainer container)) {
            return systemIcons.getMeasuredWidth();
        }
        return systemIcons.getMeasuredWidth() - statusIcons.getMeasuredWidth()
                + container.getProtectedWidth();
    }

    /**
     * Shares the row between both sides when one of them runs out of space, and then hides the
     * less important items. The clock, the battery and the connection icons always stay.
     *
     * @return whether the row has to be measured again
     */
    private boolean fitRow() {
        final View endContainer = findViewById(R.id.status_bar_end_side_container);
        final View startContent = findViewById(R.id.status_bar_start_side_content);
        final ViewGroup startRow = findViewById(R.id.status_bar_start_side_except_heads_up);
        final ViewGroup endContent = findViewById(R.id.status_bar_end_side_content);
        if (mStartSideContainer == null || mCutoutSpace == null || endContainer == null
                || startContent == null || startRow == null || endContent == null) {
            return false;
        }

        int startWidth = mStartSideContainer.getMeasuredWidth();
        int endWidth = endContainer.getMeasuredWidth();
        if (startContent.getMeasuredWidth() < startWidth
                && endContent.getMeasuredWidth() < endWidth) {
            return false;
        }

        final int clockWidth = getNaturalWidth(findViewById(R.id.clock));
        final int minimumEnd = getMinimumEndWidth();
        final int startRowNeeded = getNaturalChildrenWidth(startRow);
        final int startNeeded = Math.max(startRowNeeded, Math.max(
                getNaturalWidth(findViewById(R.id.lyric_container)),
                getNaturalWidth(findViewById(R.id.heads_up_status_bar_view))));
        final int endNeeded = getNaturalChildrenWidth(endContent);

        // Without anything in the middle the free space goes to the side which needs it.
        if (mCutoutSpace.getLayoutParams().width == 0) {
            final int total = startWidth + endWidth;
            if (startNeeded + endNeeded <= total) {
                startWidth = total - endNeeded;
            } else {
                startWidth = Math.max(Math.min(startNeeded, total / 2), total - endNeeded);
                startWidth = Math.min(startWidth, total - minimumEnd);
                startWidth = Math.max(startWidth, Math.min(clockWidth, total));
            }
            endWidth = total - startWidth;
            final LinearLayout.LayoutParams startLp =
                    (LinearLayout.LayoutParams) mStartSideContainer.getLayoutParams();
            startLp.width = startWidth;
            startLp.weight = 0f;
        }

        int excess = startRowNeeded - startWidth;
        final View notificationIcons = findViewById(R.id.notification_icon_area);
        final int iconsWidth = excess > 0 ? getNaturalWidth(notificationIcons) : 0;
        if (iconsWidth > 0) {
            // The icons collapse into a dot on their own, keep some room for it.
            final int dotWidth = Math.min(iconsWidth, convertToDip(MIN_NOTIFICATION_ICONS_DP));
            final int width = Math.max(dotWidth, iconsWidth - excess);
            narrowView(notificationIcons, width);
            excess -= iconsWidth - width;
        }
        hideUntilFits(excess, R.id.statusbar_logo, R.id.operator_name_frame,
                R.id.network_traffic_holder_start);

        // Whatever is still missing on this side is taken from the system icons.
        final boolean centerTrafficAtEnd = mIslandShown.getValue();
        excess = hideUntilFits(endNeeded - endWidth, R.id.statusbar_logo_right,
                R.id.network_traffic_holder_end);
        if (centerTrafficAtEnd) {
            hideUntilFits(excess, R.id.network_traffic_holder_center);
        }
        return true;
    }

    /**
     * Position of a corner camera in window pixels, for an island which grows out of it.
     *
     * @param rowEdge the edge of the status bar row next to the camera
     * @param centerY the center of the camera
     * @param rowTop the top of the status bar row
     * @param rowBottom the bottom of the status bar row
     */
    public record IslandCamera(int left, int right, int rowEdge, int centerY, int rowTop,
            int rowBottom, boolean onLeft) {}

    /** The camera hole itself, the bounding rectangle of the cutout often reaches the corner. */
    private Rect getCameraBounds() {
        final Rect bounds = new Rect(mDisplayCutout.getBoundingRectTop());
        final Path path = mDisplayCutout.getCutoutPath();
        if (path != null && !path.isEmpty()) {
            final RectF exact = new RectF();
            path.computeBounds(exact);
            final Rect rounded = new Rect();
            exact.roundOut(rounded);
            if (rounded.intersect(bounds)) {
                bounds.set(rounded);
            }
        }
        return bounds;
    }

    /**
     * The space the row has to leave for a camera in the outer quarters of the screen, or null if
     * the camera is in the middle or there is none.
     */
    @Nullable
    private Insets getSideCameraInsets() {
        if (mDisplayCutout == null || mDisplayCutout.getBoundingRectTop().isEmpty()) {
            return null;
        }
        final int displayWidth =
                getResources().getConfiguration().windowConfiguration.getMaxBounds().width();
        final Rect camera = getCameraBounds();
        if (camera.centerX() < displayWidth / 4) {
            return Insets.of(camera.right, 0, 0, 0);
        }
        if (camera.centerX() > displayWidth * 3 / 4) {
            return Insets.of(0, 0, displayWidth - camera.left, 0);
        }
        return null;
    }

    @Nullable
    private IslandCamera getIslandCamera() {
        if (!mIslandBesideCutout || mDisplayCutout == null) {
            return null;
        }
        final Rect bounds = getCameraBounds();
        final boolean onLeft = (mStatusBarContents.indexOfChild(mIslandView) == 0) != isLayoutRtl();
        final int rowEdge = onLeft
                ? getPaddingLeft() + mStatusBarContents.getPaddingLeft()
                : getMeasuredWidth() - getPaddingRight() - mStatusBarContents.getPaddingRight();
        final int rowTop = getPaddingTop() + mStatusBarContents.getPaddingTop();
        final int rowBottom = getPaddingTop() + mStatusBarContents.getMeasuredHeight()
                - mStatusBarContents.getPaddingBottom();
        return new IslandCamera(bounds.left, bounds.right, rowEdge, bounds.centerY(), rowTop,
                rowBottom, onLeft);
    }

    /** A camera at the very bottom of the status bar needs a window which reaches below it. */
    private void updateIslandOverflow() {
        if (!(getRootView() instanceof StatusBarWindowView window)) {
            return;
        }
        int overflow = 0;
        final IslandCamera camera = mIslandCamera;
        if (camera != null && mIslandShown.getValue()) {
            final int margin = Math.round(2 * getResources().getDisplayMetrics().density);
            final int radius = Math.max(camera.rowBottom() - camera.rowTop(),
                    camera.right() - camera.left() + 2 * margin) / 2;
            overflow = Math.max(0, camera.centerY() + radius + 1 - getMeasuredHeight());
        }
        if (overflow > 0) {
            // The bar itself keeps its height, only the island is drawn below it.
            for (ViewParent parent = getParent(); parent instanceof ViewGroup group;
                    parent = parent.getParent()) {
                group.setClipChildren(false);
            }
        }
        window.setBottomOverflow(overflow);
    }

    /** Tells the island how wide it may get before it pushes out something important. */
    private void updateIslandRoom() {
        if (mIslandRoomListener == null || mStatusBarContents == null) {
            return;
        }
        final IslandCamera camera = getIslandCamera();
        if (!Objects.equals(camera, mIslandCamera)) {
            mIslandCamera = camera;
            post(this::updateIslandOverflow);
            post(() -> mIslandCameraListener.accept(camera));
        }

        int room = Integer.MAX_VALUE;
        if (mIslandBesideCutout) {
            final View clock = findViewById(R.id.clock);
            room = mStatusBarContents.getMeasuredWidth() - mStatusBarContents.getPaddingLeft()
                    - mStatusBarContents.getPaddingRight() - getMinimumEndWidth()
                    - (clock.getVisibility() == View.GONE ? 0 : clock.getMeasuredWidth());
        }
        if (room != mIslandRoom) {
            mIslandRoom = room;
            final int newRoom = room;
            post(() -> mIslandRoomListener.accept(newRoom));
        }
    }

    /**
     * The centered area is drawn above the row, so the row has to leave a gap below it. Otherwise
     * a centered clock, network traffic or island covers the icons.
     *
     * @return whether the row has to be measured again
     */
    private boolean reserveCenteredSpace() {
        if (mCutoutSpace == null || mStartSideContainer == null || mCenteredArea == null
                || mStatusBarContents == null) {
            return false;
        }

        int centered = 0;
        if (mCenteredArea.getVisibility() != View.GONE) {
            for (int i = 0; i < mCenteredArea.getChildCount(); i++) {
                final View child = mCenteredArea.getChildAt(i);
                if (child.getVisibility() != View.GONE) {
                    centered += child.getMeasuredWidth();
                }
            }
        }

        int startWidth = 0;
        float startWeight = 1f;
        int spaceWidth = mCutoutSpaceWidth;
        if (centered > mCutoutSpaceWidth) {
            final LayoutParams areaLp = (LayoutParams) mCenteredArea.getLayoutParams();
            final int areaLeft = getPaddingLeft() + areaLp.leftMargin;
            final int areaRight = getMeasuredWidth() - getPaddingRight() - areaLp.rightMargin;
            final int center = (areaLeft + areaRight) / 2;

            int rowLeft = getPaddingLeft() + mStatusBarContents.getPaddingLeft();
            int rowRight = getMeasuredWidth() - getPaddingRight()
                    - mStatusBarContents.getPaddingRight();
            if (mIslandBesideCutout && mIslandView != null) {
                final boolean islandFirst = mStatusBarContents.indexOfChild(mIslandView) == 0;
                if (islandFirst != isLayoutRtl()) {
                    rowLeft += mIslandView.getMeasuredWidth();
                } else {
                    rowRight -= mIslandView.getMeasuredWidth();
                }
            }

            final int gapLeft = Math.max(rowLeft, center - centered / 2);
            final int gapRight = Math.max(gapLeft, Math.min(rowRight, center + centered / 2));
            startWidth = Math.max(0, isLayoutRtl() ? rowRight - gapRight : gapLeft - rowLeft);
            startWeight = 0f;
            spaceWidth = gapRight - gapLeft;
        }

        final LinearLayout.LayoutParams startLp =
                (LinearLayout.LayoutParams) mStartSideContainer.getLayoutParams();
        final LinearLayout.LayoutParams spaceLp =
                (LinearLayout.LayoutParams) mCutoutSpace.getLayoutParams();
        if (startLp.width == startWidth && startLp.weight == startWeight
                && spaceLp.width == spaceWidth) {
            return false;
        }
        startLp.width = startWidth;
        startLp.weight = startWeight;
        spaceLp.width = spaceWidth;
        return true;
    }

    private void updateSafeInsets() {
        if (mInsetsFetcher == null) {
            Log.e(TAG, "mInsetsFetcher unexpectedly null");
            return;
        }

        Insets insets = mInsetsFetcher.fetchInsets();
        final Insets cameraInsets = getSideCameraInsets();
        if (cameraInsets != null) {
            // No change for a cutout which reaches the edge, the fetched insets include it already.
            insets = Insets.max(insets, cameraInsets);
        }
        setPadding(
                insets.left,
                insets.top,
                insets.right,
                getPaddingBottom());

        // Apply negative paddings to centered area layout so that we'll actually be on the center.
        Display display = getDisplay();
        final int winRotation = display != null ? display.getRotation() : Surface.ROTATION_0;
        LayoutParams centeredAreaParams =
                (LayoutParams) findViewById(R.id.centered_area).getLayoutParams();
        centeredAreaParams.leftMargin =
                winRotation == Surface.ROTATION_0 ? -insets.left : 0;
        centeredAreaParams.rightMargin =
                winRotation == Surface.ROTATION_0 ? -insets.right : 0;
    }

    private void updateWindowHeight() {
        if (StatusBarConnectedDisplays.isEnabled()) {
            // Handled directly from StatusBarWindowControllerImpl (for each display)
            return;
        }
        if (mStatusBarWindowControllerStore != null) {
            mStatusBarWindowControllerStore.getDefaultDisplay().refreshStatusBarHeight();
        } else {
            Log.e(TAG, "mStatusBarWindowControllerStore unexpectedly null");
            mShouldUpdateStatusBarHeightWhenControllerSet = true;
        }
    }

    interface HasCornerCutoutFetcher {
        boolean fetchHasCornerCutout();
    }

    interface InsetsFetcher {
        Insets fetchInsets();
    }
}
