/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.systemui.qs.panels.ui.compose.selection

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffset
import androidx.compose.animation.core.animateSize
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import com.android.compose.modifiers.thenIf
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.ActiveTileCornerRadius
import com.android.systemui.common.ui.compose.gestures.dragSpy
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.InactiveCornerRadius
import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberTileShapeMode
import com.android.systemui.qs.panels.ui.compose.selection.SelectionDefaults.BADGE_ANGLE_RAD
import com.android.systemui.qs.panels.ui.compose.selection.SelectionDefaults.BadgeIconSize
import com.android.systemui.qs.panels.ui.compose.selection.SelectionDefaults.BadgeSize
import com.android.systemui.qs.panels.ui.compose.selection.SelectionDefaults.BadgeXOffset
import com.android.systemui.qs.panels.ui.compose.selection.SelectionDefaults.BadgeYOffset
import com.android.systemui.qs.panels.ui.compose.selection.SelectionDefaults.SelectedBorderWidth
import com.android.systemui.qs.panels.ui.compose.selection.SelectionDefaults.decoration
import com.android.systemui.qs.panels.ui.compose.selection.TileState.GreyedOut
import com.android.systemui.qs.panels.ui.compose.selection.TileState.None
import com.android.systemui.qs.panels.ui.compose.selection.TileState.Placeable
import com.android.systemui.qs.panels.ui.compose.selection.TileState.Removable
import com.android.systemui.qs.panels.ui.compose.selection.TileState.Selected
import com.android.systemui.qs.ui.compose.borderOnFocus
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** How far the surface of a tile is from both sides, the top and the bottom of its cell, in px. */
@Immutable
data class TileInsets(val side: Float, val top: Float, val bottom: Float) {
    companion object {
        val None = TileInsets(0f, 0f, 0f)
    }
}

/**
 * Draws a tile decoration and handles click and drag events for them.
 *
 * In states:
 * - [TileState.Removable]: removal icon shown in the top end
 * - [TileState.Selected]: pill shaped handle shown on the end border, as well as a colored border
 *   around the content.
 * - [TileState.None]: nothing
 *
 * @param tileState the state for the tile decoration
 * @param resizingState the [ResizingState] for the tile
 * @param onClick the callback when the tile decoration is clicked
 * @param insets how far the surface of the tile is from the edges of its cell, the border and the
 *   handle follow it
 * @param isResizable whether a selected tile has the handle
 * @param cornerRadius the corners of the border, those of the tiles if it is not specified
 */
@Composable
fun InteractiveTileContainer(
    tileState: TileState,
    resizingState: ResizingState,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
    contentDescription: String? = null,
    iconOnly: Boolean,
    borderScale: () -> Float = { 1f },
    insets: () -> TileInsets = { TileInsets.None },
    isResizable: Boolean = true,
    cornerRadius: Dp = Dp.Unspecified,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val transition: Transition<Decoration> = updateTransition(tileState.decoration(isResizable))
    val decorationColor by transition.animateColor()
    val decorationAngle by transition.animateAngle()
    val decorationSize by transition.animateSize { it.size }
    val decorationOffset by transition.animateOffset { it.offset }
    val decorationAlpha by transition.animateFloat { it.alpha }
    val badgeIconAlpha by transition.animateFloat { it.iconAlpha }
    val selectionBorderAlpha by transition.animateFloat { it.borderAlpha }
    val isIdle = transition.currentState == transition.targetState
    val isDraggable = tileState == Selected && isResizable

    Box(
        modifier.resizable(tileState == Selected, resizingState).selectionBorder(
            MaterialTheme.colorScheme.primary,
            SelectedBorderWidth,
            iconOnly,
            borderScale,
            insets,
            cornerRadius,
        ) {
            selectionBorderAlpha * borderScale().coerceIn(0f, 1f)
        }
    ) {
        content()

        MinimumInteractiveSizeComponent(
            angle = { decorationAngle },
            offset = {
                val tile = insets()
                val toTile = Offset(-tile.side, (tile.top - tile.bottom) / 2f)
                decorationOffset + toTile * selectionBorderAlpha
            },
            excludeSystemGesture = isIdle && isDraggable,
        ) {
            Box(
                Modifier.fillMaxSize()
                    .drawWithCache {
                        val radius = min(decorationSize.width, decorationSize.height) / 2f
                        val cornerRadius = CornerRadius(radius)
                        val path = Path()
                        onDrawWithContent {
                            val rect = Rect(center - decorationSize.center, decorationSize)

                            drawRoundRect(
                                color = decorationColor,
                                topLeft = rect.topLeft,
                                size = rect.size,
                                cornerRadius = cornerRadius,
                            )

                            path.reset()
                            path.addRoundRect(RoundRect(rect, cornerRadius))
                            clipPath(path) { this@onDrawWithContent.drawContent() }
                        }
                    }
                    .graphicsLayer { this.alpha = decorationAlpha }
                    .anchoredDraggable(
                        enabled = isDraggable,
                        state = resizingState.anchoredDraggableState,
                        orientation = Orientation.Horizontal,
                    )
                    .clickable(
                        enabled = isDraggable || (tileState != None && tileState != Selected),
                        onClick = onClick,
                    )
                    .thenIf(isDraggable) {
                        Modifier.dragSpy(
                            onDragStart = resizingState::dragStarted,
                            onDragEnd = resizingState::dragEnded,
                        )
                    }
                    .semantics { contentDescription?.let { this.contentDescription = it } }
            ) {
                val size = with(LocalDensity.current) { BadgeIconSize.toDp() }
                Icon(
                    Icons.Default.Remove,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier =
                        Modifier.size(size).align(Alignment.Center).graphicsLayer {
                            this.alpha = badgeIconAlpha
                        },
                )
            }
        }
    }
}

@Composable
private fun Modifier.selectionBorder(
    selectionColor: Color,
    selectionBorderWidth: Dp,
    iconOnly: Boolean,
    borderScale: () -> Float,
    insets: () -> TileInsets,
    cornerRadius: Dp,
    selectionAlpha: () -> Float = { 0f }
): Modifier {
    val shapeMode = rememberTileShapeMode()
    val borderRadiusPx = with(LocalDensity.current) {
        if (cornerRadius.isSpecified) cornerRadius.toPx()
        else when (shapeMode) {
            1 -> InactiveCornerRadius.toPx()
            2 -> ActiveTileCornerRadius.toPx()
            3 -> 0f
            4 -> InactiveCornerRadius.toPx()
            else -> InactiveCornerRadius.toPx()
        }
    }

    return drawWithContent {
        drawContent()

        val borderWidthPx = selectionBorderWidth.toPx()
        val alpha = selectionAlpha()

        if (shapeMode == 4 && iconOnly && borderScale() == 1f) {
            val w = this.size.width
            val h = this.size.height
            val radius = (min(w, h) - borderWidthPx) / 2f

            drawCircle(
                brush = SolidColor(selectionColor),
                radius = radius,
                center = Offset(w / 2f, h / 2f),
                style = Stroke(borderWidthPx),
                alpha = alpha,
            )
        } else {
            val tile = insets()
            val topLeft = Offset(tile.side + borderWidthPx / 2f, tile.top + borderWidthPx / 2f)
            val sz =
                Size(
                    this.size.width - tile.side * 2 - borderWidthPx,
                    this.size.height - tile.top - tile.bottom - borderWidthPx,
                )

            drawRoundRect(
                brush = SolidColor(selectionColor),
                cornerRadius = CornerRadius(borderRadiusPx),
                topLeft = topLeft,
                size = sz,
                style = Stroke(borderWidthPx),
                alpha = alpha,
            )
        }
    }
}

/**
 * Draws a clickable badge in the top end corner of the parent composable.
 *
 * The badge will fade in and fade out based on whether or not it's enabled.
 *
 * @param icon the [ImageVector] to display in the badge
 * @param contentDescription the content description for the icon
 * @param enabled Whether the badge should be visible and clickable
 * @param onClick the callback when the badge is clicked
 * @param color the color of the badge
 * @param iconColor the color of the icon on the badge
 */
@Composable
fun StaticTileBadge(
    icon: ImageVector,
    contentDescription: String?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    iconColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    val offset = with(LocalDensity.current) { Offset(BadgeXOffset.toPx(), BadgeYOffset.toPx()) }
    val alpha by animateFloatAsState(if (enabled) 1f else 0f)
    MinimumInteractiveSizeComponent(
        angle = { BADGE_ANGLE_RAD },
        offset = { offset },
        modifier = modifier,
    ) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { this.alpha = alpha }
                .thenIf(enabled) { Modifier.clickable(onClick = onClick) }
        ) {
            val size = with(LocalDensity.current) { BadgeIconSize.toDp() }
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = iconColor,
                modifier =
                    Modifier.size(size).align(Alignment.Center).drawBehind {
                        drawCircle(color, radius = BadgeSize.toPx() / 2)
                    },
            )
        }
    }
}

@Composable
private fun MinimumInteractiveSizeComponent(
    angle: () -> Float,
    offset: () -> Offset,
    modifier: Modifier = Modifier,
    excludeSystemGesture: Boolean = false,
    content: @Composable BoxScope.() -> Unit = {},
) {
    // Use a higher zIndex than the tile to draw over it, and manually create the touch target
    // as we're drawing over neighbor tiles as well.
    val minTouchTargetSize = LocalMinimumInteractiveComponentSize.current
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .zIndex(2f)
                .layout { measurable, constraints ->
                    val size = minTouchTargetSize.roundToPx()
                    val placeable = measurable.measure(Constraints.fixed(size, size))
                    layout(placeable.width, placeable.height) {
                        val radius = constraints.maxHeight / 2f
                        val rotationCenter = Offset(constraints.maxWidth - radius, radius)
                        val position = offsetForAngle(angle(), radius, rotationCenter) + offset()
                        placeable.placeRelative(
                            position.x.roundToInt() - placeable.width / 2,
                            position.y.roundToInt() - placeable.height / 2,
                        )
                    }
                }
                .thenIf(excludeSystemGesture) {
                    Modifier.systemGestureExclusion { Rect(Offset.Zero, it.size.toSize()) }
                }
                .borderOnFocus(MaterialTheme.colorScheme.secondary, CornerSize(50)),
        content = content,
    )
}

@Composable
private fun Modifier.resizable(selected: Boolean, state: ResizingState): Modifier {
    return zIndex(if (selected) 2f else 1f).layout { measurable, constraints ->
        // Grab the width from the resizing state regardless of if the tile is selected or not to
        // animate undo actions
        val width =
            state.anchoredDraggableState.offset.takeIf { !it.isNaN() }?.roundToInt()
                ?: constraints.maxWidth
        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(0, 0) }
    }
}

enum class TileState {
    /** Tile is displayed as-is, no additional decoration needed. */
    None,
    /** Tile can be removed by the user. This is displayed by a badge in the upper end corner. */
    Removable,
    /**
     * Tile is selected and resizable. One tile can be selected at a time in the grid. This is when
     * we display the resizing handle and a highlighted border around the tile.
     */
    Selected,
    /**
     * Tile placeable. This state means that the grid is in placement mode and this tile is
     * selected. It should be highlighted to stand out in the grid.
     */
    Placeable,
    /**
     * Tile is faded out. This state means that the grid is in placement mode and this tile isn't
     * selected. It serves as a target to place the selected tile.
     */
    GreyedOut,
}

/**
 * Animate the angle of the tile decoration based on the previous state
 *
 * Some [TileState] don't have a visible decoration, and the angle should only animate when going
 * between visible states.
 */
@Composable
private fun Transition<Decoration>.animateAngle(): State<Float> {
    val animatable = remember { Animatable(0f) }
    val target = targetState
    LaunchedEffect(target) {
        if (target is VisibleDecoration) {
            // Snap to the target angle when the current decoration isn't visible
            when (currentState) {
                is NoDecoration -> animatable.snapTo(target.angle)
                is VisibleDecoration -> animatable.animateTo(target.angle)
            }
        }
    }
    return animatable.asState()
}

/**
 * Animate the color of the tile decoration based on the previous state
 *
 * Some [TileState] don't have a visible decoration, and the color should only animate when going
 * between visible states.
 */
@Composable
private fun Transition<Decoration>.animateColor(): State<Color> {
    val animatable = remember { androidx.compose.animation.Animatable(Color.Transparent) }
    val target = targetState
    LaunchedEffect(target) {
        if (target is VisibleDecoration) {
            // Snap to the target color when the current decoration isn't visible
            when (currentState) {
                is NoDecoration -> animatable.snapTo(target.color)
                is VisibleDecoration -> animatable.animateTo(target.color)
            }
        }
    }
    return animatable.asState()
}

private fun Size(size: Float) = Size(size, size)

private fun offsetForAngle(angle: Float, radius: Float, center: Offset): Offset {
    return Offset(x = radius * cos(angle) + center.x, y = radius * sin(angle) + center.y)
}

@Stable
sealed interface Decoration {
    val alpha: Float
    val iconAlpha: Float
    val borderAlpha: Float
    val size: Size
    val offset: Offset
}

private data class VisibleDecoration(
    override val alpha: Float = 1f,
    override val iconAlpha: Float,
    override val borderAlpha: Float,
    override val size: Size,
    override val offset: Offset,
    val color: Color,
    val angle: Float,
) : Decoration

private data object NoDecoration : Decoration {
    override val alpha: Float = 0f
    override val iconAlpha: Float = 0f
    override val borderAlpha: Float = 0f
    override val size: Size = Size.Zero
    override val offset: Offset = Offset.Zero
}

internal val SelectedTileBorderWidth = 2.dp

/** How far the middle of the badge is from the end of a tile of this [height]. */
internal fun tileBadgeInset(height: Dp): Dp = height / 2 * (1f - cos(BADGE_ANGLE_RAD)) - BadgeXOffset

private object SelectionDefaults {
    val SelectedBorderWidth = SelectedTileBorderWidth
    val BadgeSize = 24.dp
    val BadgeIconSize = 16.sp
    val BadgeXOffset = -4.dp
    val BadgeYOffset = 4.dp
    val ResizingPillWidth = 8.dp
    val ResizingPillHeight = 16.dp
    const val BADGE_ANGLE_RAD = -.8f
    const val RESIZING_PILL_ANGLE_RAD = 0f

    @Composable
    @ReadOnlyComposable
    fun TileState.decoration(isResizable: Boolean): Decoration {
        return when (this) {
            Removable -> removalBadge()
            Selected ->
                resizingHandle().let {
                    if (isResizable) it else it.copy(alpha = 0f, size = Size.Zero)
                }
            None,
            Placeable,
            GreyedOut -> NoDecoration
        }
    }

    @Composable
    @ReadOnlyComposable
    fun removalBadge(): VisibleDecoration {
        return with(LocalDensity.current) {
            VisibleDecoration(
                iconAlpha = 1f,
                borderAlpha = 0f,
                color = MaterialTheme.colorScheme.primaryContainer,
                size = Size(BadgeSize.toPx()),
                angle = BADGE_ANGLE_RAD,
                offset = Offset(BadgeXOffset.toPx(), BadgeYOffset.toPx()),
            )
        }
    }

    @Composable
    @ReadOnlyComposable
    fun resizingHandle(): VisibleDecoration {
        return with(LocalDensity.current) {
            VisibleDecoration(
                iconAlpha = 0f,
                borderAlpha = 1f,
                color = MaterialTheme.colorScheme.primary,
                size = Size(ResizingPillWidth.toPx(), ResizingPillHeight.toPx()),
                angle = RESIZING_PILL_ANGLE_RAD,
                offset = Offset(-SelectedBorderWidth.toPx(), 0f),
            )
        }
    }
}
