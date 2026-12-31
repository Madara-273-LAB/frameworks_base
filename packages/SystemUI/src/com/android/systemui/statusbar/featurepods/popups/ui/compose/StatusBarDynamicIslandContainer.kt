/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.systemui.statusbar.featurepods.popups.ui.compose

import android.graphics.RectF
import android.view.Display
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.android.systemui.cutoutprogress.DynamicIslandOutline
import com.android.systemui.statusbar.featurepods.popups.ui.model.PopupChipId
import com.android.systemui.statusbar.featurepods.popups.ui.model.PopupChipModel
import com.android.systemui.statusbar.phone.PhoneStatusBarView.IslandCamera
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Number of concurrently active tasks at which the island starts showing an icon-only companion
 * "peek" chip beside the main one (ported from SmartIsland's secondary bubble). Matches SmartIsland,
 * which reveals its secondary bubble as soon as a second task exists (e.g. Media + Flashlight); the
 * companion then stands in for the two swipe-hint dots.
 */
private const val COMPANION_MIN_TASKS = 2

/** How long the island takes to shrink back into the camera. */
private const val IslandLeaveMillis = 160L

/**
 * Reports an animated width to the status bar, so that the neighbours slide aside instead of
 * jumping. The content itself is never clipped.
 */
@Composable
private fun Modifier.animateReservedWidth(cutoutSpec: DynamicIslandCutoutSpec): Modifier {
    var targetWidth by remember { mutableIntStateOf(0) }
    val width by
        animateIntAsState(
            targetValue = targetWidth,
            // A spring keeps up with a pill which is changing its width at the same time.
            animationSpec = spring(stiffness = 1500f),
            label = "island_reserved_width",
        )
    return this.layout { measurable, constraints ->
            val placeable = 
                measurable.measure(
                    Constraints()
                )
            // The part around the camera is drawn outside of the row and needs no room in it.
            val outside = cutoutSpec.outsideRowWidth.roundToPx()
            val reserved = (width - outside).coerceIn(0, constraints.maxWidth)
            val height = placeable.height.coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(reserved, height) {
                placeable.place(
                    x = if (cutoutSpec.cameraOnLeft) -outside else reserved + outside - placeable.width,
                    y = (height - placeable.height) / 2 + cutoutSpec.offsetY.roundToPx(),
                )
            }
        }
        .onSizeChanged { targetWidth = it.width }
}

/** The pill around a corner camera without the scale of its animations. */
private fun pillBounds(
    camera: IslandCamera,
    spec: DynamicIslandCutoutSpec,
    width: Int,
    density: Density,
): RectF {
    val height = with(density) { spec.height.toPx() }
    val center = (camera.left + camera.right) / 2f
    val top = camera.centerY - height / 2f
    return if (camera.onLeft) {
        val left = center - height / 2f
        RectF(left, top, left + width, top + height)
    } else {
        val right = center + height / 2f
        RectF(right - width, top, right, top + height)
    }
}

/** Phone-only centered dynamic island that pages through active popup chips. */
@Composable
fun StatusBarDynamicIslandContainer(
    activeChips: List<PopupChipModel.Shown>,
    onMediaControlPopupVisibilityChanged: (Boolean) -> Unit,
    onIslandBoundsChanged: (android.graphics.Rect) -> Unit = {},
    camera: IslandCamera? = null,
    roomPx: Int = Int.MAX_VALUE,
    isAllowed: Boolean = true,
    shadeAlpha: () -> Float = { 1f },
    onIslandShownChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val besideCutout = camera != null
    // Beside a camera the last chips stay for a moment, so that the island can shrink back into it.
    var leavingChips by remember { mutableStateOf(activeChips) }
    LaunchedEffect(activeChips) {
        if (activeChips.isEmpty()) delay(IslandLeaveMillis)
        leavingChips = activeChips
    }
    val chips = if (besideCutout && activeChips.isEmpty()) leavingChips else activeChips
    val presence by
        animateFloatAsState(
            targetValue = if (isAllowed && activeChips.isNotEmpty()) 1f else 0f,
            animationSpec =
                if (isAllowed && activeChips.isNotEmpty()) {
                    spring(dampingRatio = 0.7f, stiffness = 420f)
                } else {
                    tween(IslandLeaveMillis.toInt(), easing = FastOutSlowInEasing)
                },
            label = "island_presence",
        )
    val cutoutSpec = rememberDynamicIslandCutoutSpec(camera)
    val (_, heightScale) = rememberDynamicIslandSizeScale()
    var selectedChipId by remember { mutableStateOf<PopupChipId?>(null) }
    var popupAnchorChip by remember { mutableStateOf<PopupChipModel.Shown?>(null) }
    var popupVisible by remember { mutableStateOf(false) }
    var knownChipIds by remember { mutableStateOf<List<PopupChipId>>(emptyList()) }
    var mainChipBounds by remember { mutableStateOf<Rect?>(null) }
    var companionChipBounds by remember { mutableStateOf<Rect?>(null) }
    var popupOriginBounds by remember { mutableStateOf<Rect?>(null) }
    var lastDirection by remember { mutableIntStateOf(1) }

    LaunchedEffect(chips) {
        val currentChipIds = chips.map { it.chipId }
        val newestChipId =
            if (knownChipIds.isEmpty()) {
                null
            } else {
                currentChipIds.lastOrNull { it !in knownChipIds }
            }
        selectedChipId =
            when {
                newestChipId != null -> newestChipId
                chips.any { it.chipId == selectedChipId } -> selectedChipId
                else -> chips.firstOrNull()?.chipId
            }
        knownChipIds = currentChipIds
    }

    val selectedIndex = chips.indexOfFirst { it.chipId == selectedChipId }.coerceAtLeast(0)
    val selectedChip = chips.getOrNull(selectedIndex)
    val shownChip = activeChips.firstOrNull { it.isPopupShown }

    LaunchedEffect(shownChip) {
        if (shownChip != null) {
            if (popupAnchorChip == null) {
                val fromPeek = shownChip.chipId != selectedChipId
                popupOriginBounds =
                    if (fromPeek && companionChipBounds != null) companionChipBounds else mainChipBounds
            }
            popupAnchorChip = shownChip
            popupVisible = true
        } else if (popupAnchorChip != null) {
            popupVisible = false
            delay(220)
            popupAnchorChip = null
        }
    }

    val isIslandShown = selectedChip != null
    LaunchedEffect(isIslandShown) { onIslandShownChanged(isIslandShown) }

    LaunchedEffect(chips) {
        onMediaControlPopupVisibilityChanged(
            chips.any { it.chipId == PopupChipId.MediaControl && it.isPopupShown }
        )
    }

    // The ring around the camera runs around the island, see DynamicIslandOutline.
    var pillWidth by remember { mutableIntStateOf(0) }
    val popupFold by
        animateFloatAsState(
            targetValue = if (popupVisible) 0f else 1f,
            animationSpec = tween(200),
            label = "island_popup_fold",
        )
    val hostView = LocalView.current
    val currentCamera by rememberUpdatedState(camera)
    val currentShadeAlpha by rememberUpdatedState(shadeAlpha)
    val currentSpec by rememberUpdatedState(cutoutSpec)
    val density = LocalDensity.current
    LaunchedEffect(hostView, density) {
        if (hostView.display?.displayId != Display.DEFAULT_DISPLAY) return@LaunchedEffect
        try {
            snapshotFlow {
                    val pill =
                        currentCamera?.let { pillBounds(it, currentSpec, pillWidth, density) }
                            ?: mainChipBounds?.let { RectF(it.left, it.top, it.right, it.bottom) }
                    pill to presence * currentShadeAlpha() * popupFold
                }
                .collect { (pill, shown) -> DynamicIslandOutline.update(pill, shown) }
        } finally {
            DynamicIslandOutline.update(null, 0f)
        }
    }

    val switchScaleAnim = remember { Animatable(1f) }
    var switchInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(selectedChipId) {
        if (!switchInitialized) {
            switchInitialized = true
            return@LaunchedEffect
        }
        switchScaleAnim.animateTo(0.92f, tween(40, easing = FastOutSlowInEasing))
        switchScaleAnim.animateTo(
            1f,
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 650f),
        )
    }

    fun selectRelative(direction: Int) {
        if (chips.size <= 1) return
        lastDirection = if (direction >= 0) 1 else -1
        val newIndex = (selectedIndex + direction).mod(chips.size)
        val newChip = chips[newIndex]
        selectedChipId = newChip.chipId
        if (popupVisible) {
            newChip.showPopup()
        }
    }

    // When the row gets tight, the companion goes first, then the island shrinks to its icon.
    val (widthScale, _) = rememberDynamicIslandSizeScale()
    val room = with(LocalDensity.current) { roomPx.toDp() }
    val mainWidth =
        selectedChip?.let { 
            besideCutoutIslandWidthFor(it.popupContent) * widthScale + cutoutSpec.cameraWidth +
                8.dp - cutoutSpec.outsideRowWidth
        } ?: 0.dp
    val iconOnly = besideCutout && room < mainWidth
    val companionDiameter =
        if (besideCutout) cutoutSpec.height else DynamicIslandCompanionDiameter * heightScale
    val showCompanion =
        chips.size >= COMPANION_MIN_TASKS &&
            (!besideCutout ||
                room >=
                    mainWidth + DynamicIslandCompanionGap + companionDiameter)
    // Beside a corner cutout the island only grows away from the camera.
    val companionOnRight = if (besideCutout) cutoutSpec.cameraAtStart else lastDirection >= 0
    val companionChip =
        if (showCompanion) {
            chips.getOrNull((selectedIndex + lastDirection).mod(chips.size))
        } else {
            null
        }
    val companionBalance = companionDiameter + DynamicIslandCompanionGap
    val effectivePageCount = if (showCompanion) 1 else chips.size

    Box(
        modifier =
            modifier
                .then(if (besideCutout) Modifier.animateReservedWidth(cutoutSpec) else Modifier)
                // An empty island must not take any space in the status bar.
                .padding(
                    start =
                        when {
                            !isIslandShown || cutoutSpec.cameraStart > 0.dp -> 0.dp
                            besideCutout -> 6.dp
                            else -> 8.dp
                        },
                    end =
                        when {
                            !isIslandShown || cutoutSpec.cameraEnd > 0.dp -> 0.dp
                            besideCutout -> 6.dp
                            else -> 8.dp
                        },
                )
                .offset(x = cutoutSpec.horizontalOffset)
                .onGloballyPositioned { coordinates ->
                    val b = coordinates.boundsInWindow()
                    onIslandBoundsChanged(
                        android.graphics.Rect(
                            b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt(),
                        )
                    )
                },
        contentAlignment = Alignment.Center,
    ) {
        if (selectedChip == null) return@Box

        Row(
            modifier =
                Modifier.graphicsLayer {
                    val scale =
                        if (besideCutout) switchScaleAnim.value * (0.4f + 0.6f * presence)
                        else switchScaleAnim.value
                    // Follows the finger which pulls the shade down.
                    val shade = shadeAlpha()
                    scaleX = scale * (0.9f + 0.1f * shade)
                    scaleY = scale * (0.9f + 0.1f * shade)
                    alpha =
                        shade * if (besideCutout || !isAllowed) presence.coerceIn(0f, 1f) else 1f
                    if (besideCutout && size.width > 0f) {
                        // Grows out of the camera.
                        val camera = cutoutSpec.cameraWidth.toPx() / 2f / size.width
                        transformOrigin =
                            TransformOrigin(if (cutoutSpec.cameraOnLeft) camera else 1f - camera, 0.5f)
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showCompanion && companionChip != null) {
                if (companionOnRight) {
                    // Keeps the main chip centered around the camera.
                    if (!besideCutout) Spacer(modifier = Modifier.width(companionBalance))
                } else {
                    CompanionChip(
                        viewModel = companionChip,
                        diameter = companionDiameter,
                        onTap = { companionChip.showPopup() },
                        onBoundsChanged = { companionChipBounds = it },
                    )
                    Spacer(modifier = Modifier.width(DynamicIslandCompanionGap))
                }
            }

            AnimatedContent(
                targetState = selectedChip.chipId,
                transitionSpec = {
                    if (targetState == initialState) {
                        fadeIn(animationSpec = tween(150)) togetherWith
                            fadeOut(animationSpec = tween(150))
                    } else {
                        val slideDirection =
                            if (
                                chips.indexOfFirst { it.chipId == targetState } >
                                    chips.indexOfFirst { it.chipId == initialState }
                            ) {
                                1
                            } else {
                                -1
                            }
                        (slideInHorizontally(
                            animationSpec = tween(220),
                            initialOffsetX = { fullWidth -> slideDirection * fullWidth / 2 },
                        ) + fadeIn(animationSpec = tween(180))) togetherWith
                            (slideOutHorizontally(
                                animationSpec = tween(200),
                                targetOffsetX = { fullWidth -> -slideDirection * fullWidth / 3 },
                            ) + fadeOut(animationSpec = tween(140)))
                    }
                },
                label = "dynamic_island_chip",
            ) { chipId ->
                val chip = chips.firstOrNull { it.chipId == chipId } ?: return@AnimatedContent
                if (iconOnly) {
                    Row(
                        modifier =
                            Modifier.onSizeChanged { pillWidth = it.width }
                                .clip(CircleShape)
                                .background(Color.Black),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spacer(modifier = Modifier.width(cutoutSpec.cameraStart))
                        CompanionChip(
                            viewModel = chip,
                            diameter = cutoutSpec.height,
                            onTap = { chip.showPopup() },
                            onBoundsChanged = { mainChipBounds = it },
                        )
                        Spacer(modifier = Modifier.width(cutoutSpec.cameraEnd))
                    }
                    return@AnimatedContent
                }
                var dragAccumulator by remember(chipId, chips.size) { mutableFloatStateOf(0f) }
                val dragOffset = remember(chipId, chips.size) { Animatable(0f) }
                val thresholdPx = with(LocalDensity.current) { 36.dp.toPx() }
                val maxFollowPx = with(LocalDensity.current) { 40.dp.toPx() }
                val dragScope = rememberCoroutineScope()

                StatusBarDynamicIslandChip(
                    viewModel = chip,
                    pageCount = effectivePageCount,
                    cutoutSpec = cutoutSpec,
                    onChipBoundsChanged = { bounds -> mainChipBounds = bounds },
                    modifier =
                        Modifier.onSizeChanged { pillWidth = it.width }
                            .graphicsLayer { translationX = dragOffset.value }
                            .pointerInput(chips.size, chip.chipId, besideCutout) {
                                // There is nothing to switch to.
                                if (chips.size <= 1) return@pointerInput
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        val switched =
                                            when {
                                                dragAccumulator <= -thresholdPx -> {
                                                    selectRelative(1)
                                                    true
                                                }
                                                dragAccumulator >= thresholdPx -> {
                                                    selectRelative(-1)
                                                    true
                                                }
                                                else -> false
                                            }
                                        dragAccumulator = 0f
                                        dragScope.launch {
                                            if (switched) {
                                                dragOffset.snapTo(0f)
                                            } else {
                                                dragOffset.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec =
                                                        spring(
                                                            dampingRatio =
                                                                Spring.DampingRatioMediumBouncy,
                                                            stiffness = Spring.StiffnessMedium,
                                                        ),
                                                )
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        dragAccumulator = 0f
                                        dragScope.launch {
                                            dragOffset.animateTo(
                                                targetValue = 0f,
                                                animationSpec =
                                                    spring(
                                                        dampingRatio =
                                                            Spring.DampingRatioMediumBouncy,
                                                        stiffness = Spring.StiffnessMedium,
                                                    ),
                                            )
                                        }
                                    },
                                    onHorizontalDrag = { change, dragAmount ->
                                        dragAccumulator += dragAmount
                                        val target =
                                            (dragAccumulator * 0.5f)
                                                .coerceIn(-maxFollowPx, maxFollowPx)
                                        // Beside a camera the island stays attached to it.
                                        if (!besideCutout) {
                                            dragScope.launch { dragOffset.snapTo(target) }
                                        }
                                        if (chips.size > 1 && abs(dragAccumulator) > 8f) {
                                            change.consume()
                                        }
                                    },
                                )
                            },
                    onTap = {
                        if (chip.isPopupShown) chip.hidePopup() else chip.showPopup()
                    },
                )
            }

            if (showCompanion && companionChip != null) {
                if (companionOnRight) {
                    Spacer(modifier = Modifier.width(DynamicIslandCompanionGap))
                    CompanionChip(
                        viewModel = companionChip,
                        diameter = companionDiameter,
                        onTap = { companionChip.showPopup() },
                        onBoundsChanged = { companionChipBounds = it },
                    )
                } else if (!besideCutout) {
                    Spacer(modifier = Modifier.width(companionBalance))
                }
            }
        }

        popupAnchorChip?.let { anchoredChip ->
            StatusBarPopup(
                viewModel = anchoredChip,
                isVisible = popupVisible,
                chipBoundsInScreen = popupOriginBounds,
                canPage = chips.size > 1,
                pageDirection = lastDirection,
                onPage = { direction -> selectRelative(direction) },
            )
        }
    }
}
