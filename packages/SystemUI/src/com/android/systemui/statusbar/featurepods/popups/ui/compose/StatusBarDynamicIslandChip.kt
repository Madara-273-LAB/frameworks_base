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

import android.view.DisplayCutout
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.android.systemui.common.shared.model.Icon as IconModel
import com.android.systemui.common.ui.compose.Icon
import com.android.systemui.cutoutprogress.DynamicIslandOutline
import com.android.systemui.statusbar.featurepods.popups.shared.DynamicIslandFeatureSettings
import com.android.systemui.statusbar.featurepods.popups.shared.DynamicIslandFeatureSettings.observeDynamicIslandScale
import com.android.systemui.statusbar.featurepods.popups.ui.model.ColorsModel
import com.android.systemui.statusbar.featurepods.popups.ui.model.PopupChipModel
import com.android.systemui.statusbar.featurepods.popups.ui.model.PopupContentModel
import com.android.systemui.statusbar.featurepods.screenrecord.shared.model.ScreenRecordPopupModel
import com.android.systemui.statusbar.phone.PhoneStatusBarView.IslandCamera
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Single centered status bar capsule styled like a compact dynamic island. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StatusBarDynamicIslandChip(
    viewModel: PopupChipModel.Shown,
    pageCount: Int,
    cutoutSpec: DynamicIslandCutoutSpec,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    onChipBoundsChanged: (Rect) -> Unit = {},
) {
    val isMediaChip = viewModel.popupContent is PopupContentModel.Media
    val chipShape = RoundedCornerShape(50)
    val colors = viewModel.colors
    val (widthScale, heightScale) = rememberDynamicIslandSizeScale()
    val chipContentColor =
        colors.chipContent(
            isPopupShown = viewModel.isPopupShown,
            colorScheme = MaterialTheme.colorScheme,
        )
    val chipOutline =
        rememberIslandOutline(colors, sharedWithIndicator = true)
    val view = LocalView.current
    val boundsModifier =
        Modifier.onGloballyPositioned { coordinates ->
            onChipBoundsChanged(coordinates.boundsInScreen(view))
        }
    val hapticOnTap: () -> Unit = {
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        onTap()
    }
    val mediaOpenApp: (() -> Unit)? =
        (viewModel.popupContent as? PopupContentModel.Media)
            ?.takeIf { it.model.isPlaying }
            ?.model
            ?.openApp
    val hapticOnLongPress: () -> Unit = {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        mediaOpenApp?.invoke()
    }
    if (viewModel.popupContent.isUtilityStatusContent() && viewModel.icons.isNotEmpty()) {
        UtilityStatusIslandChip(
            viewModel = viewModel,
            onTap = hapticOnTap,
            cutoutSpec = cutoutSpec,
            widthScale = widthScale,
            heightScale = heightScale,
            chipContentColor = chipContentColor,
            chipOutline = chipOutline,
            modifier = modifier.then(boundsModifier),
        )
        return
    }

    val compactWidth = compactIslandWidthFor(viewModel.popupContent)?.times(widthScale)
    val hasInlineTimer = viewModel.popupContent is PopupContentModel.Stopwatch
    val trailingDecorationWidth =
        when (val popupContent = viewModel.popupContent) {
            is PopupContentModel.Media ->
                if (popupContent.model.isPlaying) {
                    14.dp
                } else if (pageCount > 1) {
                    11.dp
                } else {
                    0.dp
                }
            is PopupContentModel.ScreenRecord -> 11.dp
            else -> {
                if (pageCount > 1) 11.dp else 0.dp
            }
        }
    val leadingDecorationWidth =
        when {
            viewModel.icons.isEmpty() -> 0.dp
            else -> 18.dp + (8.dp * (viewModel.icons.size - 1))
        }
    val islandMaxWidth =
        if (cutoutSpec.besideCutout) BesideCutoutIslandMaxWidth else CompactIslandMaxWidth
    val maxTextWidth =
        ((islandMaxWidth * widthScale) - 24.dp - leadingDecorationWidth - trailingDecorationWidth)
            .coerceAtLeast(56.dp)

    val collapseState = rememberDynamicIslandCollapseState(viewModel.isPopupShown)
    val verticalPadding = if (cutoutSpec.besideCutout) 0.dp else 7.dp * heightScale
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by
        animateFloatAsState(
            targetValue = if (isPressed) 0.95f else 1f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
            label = "chipPressScale",
        )

    Row(
        modifier =
            modifier
                .then(boundsModifier)
                .then(
                    if (cutoutSpec.besideCutout) Modifier.height(cutoutSpec.height)
                    else Modifier.defaultMinSize(minHeight = 32.dp * heightScale)
                )
                .widthIn(
                    // Beside a camera the pill is only as wide as its content.
                    min =
                        if (cutoutSpec.besideCutout) 0.dp
                        else (compactWidth ?: 0.dp) + cutoutSpec.cameraWidth,
                    max = (compactWidth ?: (islandMaxWidth * widthScale)) + cutoutSpec.cameraWidth,
                )
                .graphicsLayer {
                    scaleX = collapseState.scaleX * pressScale
                    scaleY = collapseState.scaleY * pressScale
                }
                .clip(chipShape)
                .background(Color.Black)
                .border(width = IslandOutlineWidth, brush = chipOutline, shape = chipShape)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = hapticOnTap,
                    onLongClick = mediaOpenApp?.let { { hapticOnLongPress() } },
                )
                .then(if (cutoutSpec.besideCutout) Modifier.animatePillWidth() else Modifier)
                .padding(
                    start =
                        if (cutoutSpec.cameraStart > 0.dp) cutoutSpec.cameraStart
                        else 8.dp * widthScale,
                    end = 12.dp * widthScale + cutoutSpec.cameraEnd,
                    top = verticalPadding,
                    bottom = verticalPadding,
                )
                .graphicsLayer { alpha = collapseState.contentAlpha },
        horizontalArrangement =
            if (isMediaChip && !cutoutSpec.besideCutout) Arrangement.SpaceBetween
            else Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        viewModel.icons.forEachIndexed { index, chipIcon ->
            val isArtworkLike =
                index == 0 &&
                    (viewModel.popupContent.hasArtwork() ||
                        viewModel.popupContent is PopupContentModel.LiveScore)
            Icon(
                icon = chipIcon.icon,
                modifier = Modifier
                    .size(if (isArtworkLike) 18.dp else 16.dp)
                    .then(
                        if (isArtworkLike) {
                            Modifier.clip(CircleShape)
                        } else {
                            Modifier
                        }
                    ),
                tint = if (isArtworkLike) Color.Unspecified else chipContentColor,
            )
        }

        viewModel.chipText
            ?.takeIf {
                !isMediaChip &&
                    viewModel.popupContent !is PopupContentModel.ScreenRecord &&
                    !hasInlineTimer &&
                    it.isNotBlank()
            }
            ?.let { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    color = chipContentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = maxTextWidth),
                )
            }

        when (val popupContent = viewModel.popupContent) {
            is PopupContentModel.Media -> {
                val artworkDrawable = remember(popupContent.model.artworkIcon) {
                    (popupContent.model.artworkIcon as? IconModel.Loaded)?.drawable
                }
                if (popupContent.model.isPlaying) {
                    AudioReactiveBars(
                        isPlaying = true,
                        color = IslandAccents.Music,
                        artworkDrawable = artworkDrawable,
                    )
                } else if (pageCount > 1) {
                    SwipeHint(color = chipContentColor.copy(alpha = 0.72f))
                }
            }
            is PopupContentModel.ScreenRecord ->
                when (val model = popupContent.model) {
                    is ScreenRecordPopupModel.Starting ->
                        StatusContent(
                            text = viewModel.chipText.orEmpty(),
                            color = chipContentColor,
                            showSwipeHint = pageCount > 1,
                        )
                    is ScreenRecordPopupModel.Recording ->
                        StatusContent(
                            text = viewModel.chipText.orEmpty(),
                            color = chipContentColor,
                            showSwipeHint = pageCount > 1,
                        )
                }
            is PopupContentModel.Stopwatch ->
                StatusContent(
                    text =
                        popupContent.model.elapsedTimeText
                            ?: rememberDurationText(
                                popupContent.model.baseElapsedRealtimeMs,
                                popupContent.model.isCountDown,
                            ),
                    color = chipContentColor,
                    showSwipeHint = pageCount > 1,
                )
            else -> {
                if (pageCount > 1) {
                    SwipeHint(color = chipContentColor.copy(alpha = 0.72f))
                }
            }
        }
    }
}

@Composable
private fun UtilityStatusIslandChip(
    viewModel: PopupChipModel.Shown,
    onTap: () -> Unit,
    cutoutSpec: DynamicIslandCutoutSpec,
    widthScale: Float = 1f,
    heightScale: Float = 1f,
    chipContentColor: Color,
    chipOutline: Brush,
    modifier: Modifier = Modifier,
) {
    val collapseState = rememberDynamicIslandCollapseState(viewModel.isPopupShown)
    val verticalPadding = if (cutoutSpec.besideCutout) 0.dp else 7.dp * heightScale
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by
        animateFloatAsState(
            targetValue = if (isPressed) 0.95f else 1f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
            label = "utilityChipPressScale",
        )
    val rightSegmentWidth =
        when (viewModel.popupContent) {
            is PopupContentModel.Flashlight -> 52.dp
            is PopupContentModel.Alarm -> 72.dp
            else -> 80.dp
        } * widthScale
    val connectedIslandWidth =
        ((CompactUtilityConnectedIslandChromeWidth * widthScale) +
                cutoutSpec.embeddedGapWidth +
                rightSegmentWidth)
            .coerceIn(
                CompactUtilityConnectedIslandMinWidth * widthScale,
                CompactUtilityConnectedIslandMaxWidth * widthScale,
            )
    val utilityText =
        when (val popupContent = viewModel.popupContent) {
            is PopupContentModel.ScreenRecord ->
                when (val model = popupContent.model) {
                    is ScreenRecordPopupModel.Starting -> "${model.secondsUntilStarted}s"
                    is ScreenRecordPopupModel.Recording ->
                        rememberElapsedDurationText(model.startElapsedRealtimeMs)
                }
            is PopupContentModel.Stopwatch ->
                popupContent.model.elapsedTimeText
                    ?: rememberDurationText(
                        popupContent.model.baseElapsedRealtimeMs,
                        popupContent.model.isCountDown,
                    )
            is PopupContentModel.Alarm -> viewModel.chipText.orEmpty()
            is PopupContentModel.Flashlight -> viewModel.chipText.orEmpty()
            else -> ""
        }

    Row(
        modifier =
            modifier
                .graphicsLayer {
                    scaleX = collapseState.scaleX * pressScale
                    scaleY = collapseState.scaleY * pressScale
                }
                .then(
                    if (cutoutSpec.besideCutout) Modifier.height(cutoutSpec.height)
                    else Modifier.defaultMinSize(minHeight = 32.dp * heightScale)
                )
                .then(
                    if (cutoutSpec.besideCutout) Modifier
                    else Modifier.width(connectedIslandWidth)
                )
                .clip(RoundedCornerShape(50))
                .background(Color.Black)
                .border(width = IslandOutlineWidth, brush = chipOutline, shape = RoundedCornerShape(50))
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onTap,
                )
                .then(if (cutoutSpec.besideCutout) Modifier.animatePillWidth() else Modifier)
                .graphicsLayer { alpha = collapseState.contentAlpha },
        horizontalArrangement = Arrangement.spacedBy(0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(
            modifier =
                Modifier.width(
                    if (cutoutSpec.cameraStart > 0.dp) cutoutSpec.cameraStart
                    else 10.dp * widthScale
                )
        )
        CollapsedGlyphBadge(
            icon = viewModel.icons.first().icon,
            accent = islandChipAccentFor(viewModel.popupContent) ?: chipContentColor,
            content = viewModel.popupContent,
            badgeSize = 20.dp * widthScale,
            iconSize = 13.dp * widthScale,
        )
        Spacer(modifier = Modifier.width(cutoutSpec.embeddedGapWidth))
        Box(
            modifier =
                (if (cutoutSpec.besideCutout) Modifier.widthIn(max = rightSegmentWidth)
                    else Modifier.width(rightSegmentWidth))
                    .padding(
                        start = 6.dp * widthScale,
                        top = verticalPadding,
                        bottom = verticalPadding,
                        end = 6.dp * widthScale,
                    ),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text(
                text = utilityText,
                // Digits of one width, otherwise a running timer would shake the whole row.
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = chipContentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = if (cutoutSpec.besideCutout) Modifier else Modifier.fillMaxWidth(),
            )
        }
        Spacer(modifier = Modifier.width(10.dp * widthScale + cutoutSpec.cameraEnd))
    }
}

@Composable
private fun StatusContent(
    text: String,
    color: Color,
    showSwipeHint: Boolean,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = color,
            maxLines = 1,
        )
        if (showSwipeHint) {
            SwipeHint(color = color.copy(alpha = 0.72f))
        }
    }
}

@Composable
private fun SwipeHint(color: Color) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(2) {
            Box(
                modifier = Modifier.size(width = 3.dp, height = 3.dp)
                    .background(color = color, shape = CircleShape)
            )
        }
    }
}

private val CompactIslandMaxWidth = 192.dp
private val CompactMediaIslandWidth = 108.dp
private val CompactTimerIslandWidth = 116.dp
private val CompactRecordingIslandWidth = 88.dp
private val CompactAlarmIslandWidth = 92.dp
private val CompactUtilityIslandWidth = 74.dp
private val CompactUtilityConnectedIslandChromeWidth = 42.dp
private val CompactUtilityConnectedIslandMinWidth = 132.dp
private val CompactUtilityConnectedIslandMaxWidth = 188.dp
private val DynamicIslandEmbeddedGapFallbackWidth = 38.dp
private val DynamicIslandBesideCutoutGapWidth = 4.dp
private val DynamicIslandCameraContentGap = 6.dp
private val DynamicIslandCameraRing = 2.dp
internal val IslandOutlineWidth = 1.25.dp
private val BesideCutoutIslandMaxWidth = 132.dp
private val BesideCutoutPlayingIslandWidth = 68.dp
private val BesideCutoutPausedIslandWidth = 48.dp
private val DynamicIslandEmbeddedGapMinWidth = 34.dp
private val DynamicIslandEmbeddedGapMaxWidth = 88.dp
private val DynamicIslandEmbeddedGapSidePadding = 10.dp
internal val DynamicIslandCompanionDiameter = 34.dp
internal val DynamicIslandCompanionGap = 8.dp

data class DynamicIslandCutoutSpec(
    val embeddedGapWidth: Dp,
    val horizontalOffset: Dp,
    /** The island grows out of a corner camera, which sits at one end of it. */
    val besideCutout: Boolean = false,
    /** Part of the island around the camera, no content is drawn there. */
    val cameraWidth: Dp = 0.dp,
    /** How far the island reaches out of the status bar row to include the camera. */
    val outsideRowWidth: Dp = 0.dp,
    /** Moves the island to the height of the camera. */
    val offsetY: Dp = 0.dp,
    /** Height at which the ring around the camera is even, set beside a corner camera only. */
    val height: Dp = 0.dp,
    val cameraAtStart: Boolean = true,
    val cameraOnLeft: Boolean = true,
) {
    val cameraStart
        get() = if (cameraAtStart) cameraWidth else 0.dp

    val cameraEnd
        get() = if (cameraAtStart) 0.dp else cameraWidth
}

@Composable
fun rememberDynamicIslandCutoutSpec(camera: IslandCamera? = null): DynamicIslandCutoutSpec {
    if (camera != null) {
        val (_, heightScale) = rememberDynamicIslandSizeScale()
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        return with(LocalDensity.current) {
            // The round end of the pill is concentric with the camera.
            val center = (camera.left + camera.right) / 2f
            val radius =
                maxOf(
                    minOf(
                        (32.dp * heightScale).toPx(),
                        (camera.rowBottom - camera.rowTop).toFloat(),
                    ) / 2f,
                    (camera.right - camera.left) / 2f + DynamicIslandCameraRing.toPx(),
                )
            val contentGap = DynamicIslandCameraContentGap.toPx()
            val cameraWidthPx = radius + (camera.right - camera.left) / 2f + contentGap
            val outsidePx =
                if (camera.onLeft) camera.rowEdge - (center - radius)
                else (center + radius) - camera.rowEdge
            // The status bar window grows when the island reaches below it.
            val offsetPx = camera.centerY - (camera.rowTop + camera.rowBottom) / 2f
            DynamicIslandCutoutSpec(
                embeddedGapWidth = DynamicIslandBesideCutoutGapWidth,
                horizontalOffset = 0.dp,
                besideCutout = true,
                cameraWidth = cameraWidthPx.toDp(),
                outsideRowWidth = outsidePx.coerceAtLeast(0f).toDp(),
                offsetY = offsetPx.toDp(),
                height = (radius * 2f).toDp(),
                cameraAtStart = camera.onLeft != isRtl,
                cameraOnLeft = camera.onLeft,
            )
        }
    }
    val density = LocalDensity.current
    val view = LocalView.current
    val displayCutout = view.rootWindowInsets?.displayCutout ?: view.display?.cutout
    val topCutout = displayCutout?.topBoundingRectOrNull()
    val rootWidthPx =
        when {
            view.rootView.width > 0 -> view.rootView.width
            view.width > 0 -> view.width
            else -> view.resources.configuration.windowConfiguration.maxBounds.width()
        }

    return with(density) {
        if (topCutout == null || rootWidthPx <= 0) {
            DynamicIslandCutoutSpec(
                embeddedGapWidth = DynamicIslandEmbeddedGapFallbackWidth,
                horizontalOffset = 0.dp,
            )
        } else {
            val embeddedGapWidthDp =
                (topCutout.width().toDp() + (DynamicIslandEmbeddedGapSidePadding * 2))
                    .coerceIn(
                        DynamicIslandEmbeddedGapMinWidth,
                        DynamicIslandEmbeddedGapMaxWidth,
                    )
            val horizontalOffsetDp = (topCutout.exactCenterX() - (rootWidthPx / 2f)).toDp()
            DynamicIslandCutoutSpec(
                embeddedGapWidth = embeddedGapWidthDp,
                horizontalOffset = horizontalOffsetDp,
            )
        }
    }
}

private fun DisplayCutout.topBoundingRectOrNull() =
    getBoundingRectTop().takeUnless { it.isEmpty }

/**
 * Without a cover the player hands over its notification icon, which is often black and has to be
 * tinted to be visible on the island.
 */
private fun PopupContentModel.hasArtwork(): Boolean =
    this is PopupContentModel.Media &&
        model.artworkIcon != null &&
        model.artworkIcon != model.appIcon

private fun PopupContentModel.isUtilityStatusContent(): Boolean {
    return this is PopupContentModel.ScreenRecord ||
        this is PopupContentModel.Stopwatch ||
        this is PopupContentModel.Alarm ||
        this is PopupContentModel.Flashlight
}

/** The outline takes its colors from the wallpaper palette and fades to new ones with it. */
@Composable
private fun rememberIslandOutline(colors: ColorsModel, sharedWithIndicator: Boolean): Brush {
    // The ring around the camera takes the place of the outline while it is active.
    val visibility by
        animateFloatAsState(
            targetValue =
                if (sharedWithIndicator && DynamicIslandOutline.isIndicatorShown) 0f else 1f,
            animationSpec = tween(350),
            label = "island_outline_visibility",
        )
    val isAlert = colors is ColorsModel.DynamicIslandAlert
    val alert = colors.chipContent(isPopupShown = false, colorScheme = MaterialTheme.colorScheme)
    val start by
        animateColorAsState(
            targetValue =
                if (isAlert) alert else colorResource(android.R.color.system_accent1_300),
            animationSpec = tween(500),
            label = "island_outline_start",
        )
    val end by
        animateColorAsState(
            targetValue =
                if (isAlert) alert else colorResource(android.R.color.system_accent3_300),
            animationSpec = tween(500),
            label = "island_outline_end",
        )
    return remember(start, end, visibility) { islandOutline(start, end, visibility) }
}

/** The outline of the island and of the window which opens from it. */
internal fun islandOutline(start: Color, end: Color, visibility: Float = 1f): Brush =
    Brush.linearGradient(
        listOf(start.copy(alpha = 0.85f * visibility), end.copy(alpha = 0.55f * visibility))
    )

/** Lets the pill breathe with its content. */
private fun Modifier.animatePillWidth(): Modifier =
    animateContentSize(animationSpec = spring(dampingRatio = 0.75f, stiffness = 500f))

/** Largest unscaled width of the island next to a corner cutout. */
internal fun besideCutoutIslandWidthFor(content: PopupContentModel): Dp =
    when {
        content !is PopupContentModel.Media -> BesideCutoutIslandMaxWidth
        content.model.isPlaying -> BesideCutoutPlayingIslandWidth
        else -> BesideCutoutPausedIslandWidth
    }

private fun compactIslandWidthFor(content: PopupContentModel): Dp? {
    return when (content) {
        is PopupContentModel.Media -> CompactMediaIslandWidth
        is PopupContentModel.ScreenRecord ->
            when (content.model) {
                is ScreenRecordPopupModel.Starting -> CompactTimerIslandWidth
                is ScreenRecordPopupModel.Recording -> CompactRecordingIslandWidth
            }
        is PopupContentModel.Stopwatch -> CompactTimerIslandWidth
        is PopupContentModel.Alarm -> CompactAlarmIslandWidth
        is PopupContentModel.Flashlight -> CompactUtilityIslandWidth
        else -> null
    }
}

/** Per-feature glyph accent for the collapsed pill — SmartIsland's colored-glyph motif. */
private fun islandChipAccentFor(content: PopupContentModel): Color? =
    when (content) {
        is PopupContentModel.Flashlight -> IslandAccents.Flashlight
        is PopupContentModel.Alarm -> IslandAccents.Alarm
        is PopupContentModel.Stopwatch ->
            if (content.model.isCountDown) IslandAccents.Timer else IslandAccents.Stopwatch
        is PopupContentModel.ScreenRecord -> IslandAccents.Recording
        else -> null
    }

/**
 * Collapsed-pill leading glyph wrapped in SmartIsland's circular accent badge, carrying the
 * per-feature motion SmartIsland shows in its collapsed island: a pulsing recording indicator, a
 * slowly spinning stopwatch, and a gently breathing alarm. Features without a motif (flashlight)
 * render a still glyph. Sizes are passed pre-scaled by the island's width scale so the badge stays
 * within the cutout-split chrome at every scale.
 */
@Composable
private fun CollapsedGlyphBadge(
    icon: IconModel,
    accent: Color,
    content: PopupContentModel,
    modifier: Modifier = Modifier,
    badgeSize: Dp = 20.dp,
    iconSize: Dp = 13.dp,
) {
    val transition = rememberInfiniteTransition(label = "collapsed_glyph")
    val breathe by
        transition.animateFloat(
            initialValue = 0.92f,
            targetValue = 1.08f,
            animationSpec =
                infiniteRepeatable(tween(1000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "breathe",
        )
    val recScale by
        transition.animateFloat(
            initialValue = 0.9f,
            targetValue = 1.12f,
            animationSpec =
                infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "rec_scale",
        )
    val recAlpha by
        transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "rec_alpha",
        )
    val spin by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Restart),
            label = "spin",
        )

    Box(
        modifier =
            modifier
                .size(badgeSize)
                .clip(CircleShape)
                .background(IslandAccents.badgeFill(accent)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon = icon,
            modifier =
                Modifier.size(iconSize).graphicsLayer {
                    when (content) {
                        is PopupContentModel.ScreenRecord -> {
                            scaleX = recScale
                            scaleY = recScale
                            alpha = recAlpha
                        }
                        is PopupContentModel.Stopwatch ->
                            if (!content.model.isCountDown) rotationZ = spin
                        is PopupContentModel.Alarm -> {
                            scaleX = breathe
                            scaleY = breathe
                        }
                        else -> Unit
                    }
                },
            tint = accent,
        )
    }
}

/**
 * Small icon-only "peek" chip shown beside the main island when several tasks are active, ported
 * from SmartIsland's secondary bubble. It shows album art for media or the feature's accent-tinted
 * glyph otherwise, pops in with a bouncy scale, and squishes on press. It is an independent popup
 * trigger: tapping it opens that task's popup anchored to the peek's own position and folds the peek
 * away in place, without moving it to the centre or disturbing the main chip.
 */
@Composable
internal fun CompanionChip(
    viewModel: PopupChipModel.Shown,
    diameter: Dp,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    onBoundsChanged: (Rect) -> Unit = {},
) {
    val colors = viewModel.colors
    val chipContentColor =
        colors.chipContent(isPopupShown = false, colorScheme = MaterialTheme.colorScheme)
    val chipOutline =
        rememberIslandOutline(colors, sharedWithIndicator = false)
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by
        animateFloatAsState(
            targetValue = if (isPressed) 0.9f else 1f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
            label = "companionPressScale",
        )
    val appear = remember { Animatable(0.3f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 480f)) }
    val popupOpen = viewModel.isPopupShown
    val collapse by
        animateFloatAsState(
            targetValue = if (popupOpen) 0f else 1f,
            animationSpec =
                if (popupOpen) {
                    spring(dampingRatio = 0.9f, stiffness = 500f)
                } else {
                    spring(dampingRatio = 0.65f, stiffness = 520f)
                },
            label = "companionCollapse",
        )

    Box(
        modifier =
            modifier
                .graphicsLayer {
                    val s = pressScale * appear.value * collapse
                    scaleX = s
                    scaleY = s
                    alpha = appear.value * collapse
                }
                .size(diameter)
                .onGloballyPositioned { onBoundsChanged(it.boundsInScreen(view)) }
                .clip(CircleShape)
                .background(Color.Black)
                .border(width = IslandOutlineWidth, brush = chipOutline, shape = CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onTap,
                ),
        contentAlignment = Alignment.Center,
    ) {
        val icon = viewModel.icons.firstOrNull()?.icon
        val content = viewModel.popupContent
        if (icon != null) {
            if (content.hasArtwork()) {
                Icon(
                    icon = icon,
                    modifier = Modifier.size(diameter * 0.72f).clip(CircleShape),
                    tint = Color.Unspecified,
                )
            } else {
                Icon(
                    icon = icon,
                    modifier = Modifier.size(diameter * 0.46f),
                    tint = islandChipAccentFor(content) ?: chipContentColor,
                )
            }
        }
    }
}

@Composable
internal fun rememberDynamicIslandSizeScale(): Pair<Float, Float> {
    val context = LocalContext.current
    val widthScale by
        remember { observeDynamicIslandScale(context, DynamicIslandFeatureSettings.WIDTH_SCALE) }
            .collectAsState(initial = 1f)
    val heightScale by
        remember { observeDynamicIslandScale(context, DynamicIslandFeatureSettings.HEIGHT_SCALE) }
            .collectAsState(initial = 1f)
    return widthScale to heightScale
}

private data class DynamicIslandCollapseState(
    val scaleX: Float,
    val scaleY: Float,
    val contentAlpha: Float,
)

@Composable
private fun rememberDynamicIslandCollapseState(isOpen: Boolean): DynamicIslandCollapseState {
    // 0f = fully expanded pill, 1f = folded away into the popup.
    val progress = remember { Animatable(if (isOpen) 1f else 0f, visibilityThreshold = 0.0005f) }
    val currentIsOpen by rememberUpdatedState(isOpen)

    LaunchedEffect(Unit) {
        snapshotFlow { currentIsOpen }
            .drop(1)
            .collectLatest { open ->
                if (open) {
                    progress.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.9f, stiffness = 500f),
                    )
                } else {
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 520f),
                    )
                }
            }
    }

    val p = progress.value
    val squash = p.coerceIn(0f, 1f)
    val scaleX = (1f - p).coerceAtLeast(0f)
    val scaleY = 1f - 0.18f * squash
    val contentAlpha = ((1f - p) / 0.62f).coerceIn(0f, 1f)
    return DynamicIslandCollapseState(scaleX = scaleX, scaleY = scaleY, contentAlpha = contentAlpha)
}

private fun LayoutCoordinates.boundsInScreen(view: android.view.View): Rect {
    val location = IntArray(2)
    view.getLocationOnScreen(location)
    return boundsInRoot().translate(Offset(location[0].toFloat(), location[1].toFloat()))
}
