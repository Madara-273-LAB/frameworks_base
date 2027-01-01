/*
 * Copyright (C) 2026 Project Matrixx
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

package com.android.systemui.qs.panels.ui.compose

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntSizeAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberTileState
import com.android.systemui.qs.panels.ui.compose.selection.InteractiveTileContainer
import com.android.systemui.qs.panels.ui.compose.selection.MutableSelectionState
import com.android.systemui.qs.panels.ui.compose.selection.QSDragAnchorsData
import com.android.systemui.qs.panels.ui.compose.selection.SelectedTileBorderWidth
import com.android.systemui.qs.panels.ui.compose.selection.StaticTileBadge
import com.android.systemui.qs.panels.ui.compose.selection.TileInsets
import com.android.systemui.qs.panels.ui.compose.selection.TileState
import com.android.systemui.qs.panels.ui.compose.selection.rememberResizingState
import com.android.systemui.qs.panels.ui.compose.selection.tileBadgeInset
import com.android.systemui.qs.panels.ui.model.BlockGridCell
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.res.R
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val PlaceholderAlpha = 0.3f

/** What the user can do with the blocks of the [panel] between tiles of these [widths]. */
internal data class MatrixxEditedPanel(
    val panel: MatrixxPanel,
    val widths: List<Int>,
    val columns: Int,
) {
    /** The blocks where they stand now. */
    private val blocks: List<MatrixxBlock>
        get() = panel.blocks(widths, columns).settled(widths, columns, panel.tileRows)

    /** The layout as it is now, with places for the blocks that have not been moved yet. */
    val layout: MatrixxControlsLayout
        get() = panel.layout.with(blocks)

    /** What the tiles and the first page look like with this layout. */
    private fun MatrixxControlsLayout.look(): Pair<List<MatrixxCell>, Int> {
        val panel = panel.copy(layout = this)
        val cells = matrixxGrid(widths, panel.blocks(widths, columns), columns)
        return cells to panel.firstPageSize(widths, columns)
    }

    /**
     * This layout with the [blocks]. A slider that has its row for itself anyway is not saved as a
     * wide one, so that the other one can still be put next to it.
     */
    private fun MatrixxControlsLayout.with(blocks: List<MatrixxBlock>): MatrixxControlsLayout =
        blocks.fold(withBlocks(blocks, columns)) { layout, block ->
            val narrow = layout.copy(wide = layout.wide - block.control)
            if (narrow == layout || narrow.look() != layout.look()) layout else narrow
        }

    /** The layouts for all places that [control] can have. */
    fun moves(control: MatrixxControl): List<MatrixxControlsLayout> {
        // Here the sliders are only as wide as they have to be
        val panel = panel.copy(layout = layout)
        val blocks = panel.blocks(widths, columns)
        val others = blocks.without(control, columns)
        val block =
            blocks.find { it.control == control }
                ?: MatrixxBlock(control, row = 0, column = 0, panel.spanOf(control, columns))
        val shown = panel.layout.copy(hidden = panel.layout.hidden - control)
        val line = panel.line
        // A slider next to the player of Matrixx can also leave it
        val base =
            if (control.isSlider && line.isNotEmpty()) shown.copy(line = shown.line - control)
            else shown
        val canBeBelowAll = panel.useStockMedia && !control.isSlider
        val layouts =
            matrixxPlaces(block, others, widths, columns, panel.tileRows, canBeBelowAll).map {
                base.with(it)
            }
        val rest = line - control
        return when {
            line.isEmpty() -> layouts
            // The player has its places between the sliders in every row
            !control.isSlider ->
                layouts.flatMap { layout ->
                    line.indices.map { layout.withInLine(control, it, rest) }
                }
            else -> {
                val settled = others.settled(widths, columns, panel.tileRows)
                layouts +
                    (0..rest.size).map { shown.withInLine(control, it, rest).with(settled) }
            }
        }
    }

    fun removed(control: MatrixxControl): MatrixxControlsLayout {
        val blocks = blocks
        val player = blocks.find { it.control == control && !control.isSlider }
        val sliders = panel.line - MatrixxControl.Media
        val others =
            if (player == null || sliders.isEmpty()) {
                blocks.without(control, columns)
            } else {
                // The sliders that were next to the player get its row
                val span = matrixxSliderSpan(columns)
                blocks - player +
                    sliders.mapIndexed { index, slider ->
                        MatrixxBlock(slider, player.row, index * (columns - span), span)
                    }
            }
        return panel.layout.copy(hidden = panel.layout.hidden + control).with(others)
    }

    /** Puts a removed block back to its old place, or to the closest one if that is taken. */
    fun added(control: MatrixxControl): MatrixxControlsLayout {
        val shown = layout.copy(hidden = panel.layout.hidden - control)
        val newPanel = panel.copy(layout = shown)
        if (control.isSlider && control in newPanel.line) return shown
        fun MatrixxControlsLayout.place() =
            panel.copy(layout = this).blocks(widths, columns).find { it.control == control }
        val old = panel.layout.copy(hidden = shown.hidden).place() ?: return shown
        return moves(control)
            .mapNotNull { layout -> layout.place()?.let { layout to it } }
            .minWith(
                compareBy({ abs(it.second.row - old.row) }, { abs(it.second.column - old.column) })
            )
            .first
    }

    /** Whether the slider has a whole row in this [layout]. */
    fun fillsRow(control: MatrixxControl, layout: MatrixxControlsLayout = panel.layout): Boolean =
        layout.look().first.any { it.block == control && it.span == columns }

    /** Whether the slider can have half a row and a whole one. */
    fun canResize(control: MatrixxControl): Boolean =
        !fillsRow(control, resized(control, fillsRow = false))

    fun resized(control: MatrixxControl, fillsRow: Boolean): MatrixxControlsLayout {
        val span = if (fillsRow) columns else matrixxSliderSpan(columns)
        fun layoutWith(blocks: List<MatrixxBlock>) =
            panel.layout.with(blocks.settled(widths, columns, panel.tileRows))
        val resized = blocks.resized(control, span, columns)
        val layout = layoutWith(resized)
        if (fillsRow || !fillsRow(control, layout)) return layout
        // There are no tiles for the other half, but the other slider can be there
        return resized
            .settled(widths, columns, panel.tileRows)
            .withOtherSlider(control, widths, columns)
            ?.let(::layoutWith) ?: layout
    }
}

/** The sizes of the edited grid. */
internal data class MatrixxEditorGrid(
    val edited: MatrixxEditedPanel,
    /** How far the rows are from the sides and the first one from the top. */
    val side: Dp,
    val top: Dp,
    val width: Dp,
    /** How far the round tiles are from the sides of their columns. */
    val inset: Dp,
    val columnSpacing: Dp,
    val rowSpacing: Dp,
    val tileHeight: Dp,
    val sliderHeight: Dp,
    val playerHeight: Dp,
) {
    val panel: MatrixxPanel
        get() = edited.panel

    val columns: Int
        get() = edited.columns

    fun widthOf(span: Int): Dp =
        (width - columnSpacing * (columns - 1)) / columns * span + columnSpacing * (span - 1)

    fun rowHeight(hasTiles: Boolean, hasPlayer: Boolean): Dp =
        when {
            hasTiles -> tileHeight
            hasPlayer -> playerHeight
            else -> sliderHeight
        }

    /** All places that [control] can have, from the top to the bottom. */
    fun places(control: MatrixxControl): List<MatrixxMove> =
        edited
            .moves(control)
            .map { placeIn(it, control) }
            .sortedWith(compareBy({ it.center.y }, { it.center.x }))

    /** The one of the [places] where [control] is now. */
    fun placeOf(control: MatrixxControl, places: List<MatrixxMove>): MatrixxMove? {
        val layout = edited.layout
        // Two layouts can look the same: the last row of the grid is also below all tiles
        return places.find { it.layout == layout }
            ?: placeIn(layout, control).center.let { now ->
                places.minByOrNull { it.distanceTo(now) }
            }
    }

    private fun placeIn(layout: MatrixxControlsLayout, control: MatrixxControl): MatrixxMove {
        val panel = panel.copy(layout = layout)
        val line = panel.line
        val block = if (control in line) MatrixxControl.Media else control
        val cells = matrixxGrid(edited.widths, panel.blocks(edited.widths, columns), columns)
        val cell = cells.first { it.block == block }
        val rows = cells.groupBy { it.row }.values.map { row ->
            rowHeight(
                hasTiles = row.any { it.tile != null },
                hasPlayer = row.any { it.block == MatrixxControl.Media },
            )
        }
        val rowTop = rows.take(cell.row).fold(top) { sum, height -> sum + height + rowSpacing }
        val y = rowTop + rows[cell.row] / 2
        if (control in line) {
            val spacing = columnSpacing + inset * 2
            val slot = matrixxControlSlots(line, width - inset * 2, columns, spacing)[control]
            return MatrixxMove(layout, DpOffset(side + inset + checkNotNull(slot).center, y))
        }
        val x = side + (widthOf(1) + columnSpacing) * cell.column + widthOf(cell.span) / 2
        return MatrixxMove(layout, DpOffset(x, y), fillsRow = cell.span == columns)
    }
}

/** A place for a block: the layout with the block there and the middle of that place. */
internal class MatrixxMove(
    val layout: MatrixxControlsLayout,
    val center: DpOffset,
    /** Whether it is a whole row, where it does not matter how far to the side the finger is. */
    private val fillsRow: Boolean = false,
) {
    fun distanceTo(point: DpOffset): Float {
        val x = if (fillsRow) 0f else (center.x - point.x).value
        val y = (center.y - point.y).value
        return x * x + y * y
    }
}

/** What the selection of tiles knows the block by. */
internal val MatrixxControl.spec: TileSpec
    get() = TileSpec.create("matrixx_$key")

/** Moves the blocks in the editor. A slider can also leave the player it stands next to. */
internal class MatrixxControlsDrag(
    private val view: View,
    val selection: MutableSelectionState,
    private val onMove: (MatrixxControlsLayout) -> Unit,
    private val onSave: (MatrixxControlsLayout) -> Unit,
) {
    var grid by mutableStateOf<MatrixxEditorGrid?>(null)
    var isRtl = false
    var container: LayoutCoordinates? = null
    private val blocks = mutableMapOf<MatrixxControl, LayoutCoordinates>()

    /** The block under the finger. The player of Matrixx is taken with the sliders next to it. */
    var held by mutableStateOf<MatrixxControl?>(null)
        private set

    /** The size of the place that the block would get. */
    var heldSize by mutableStateOf(IntSize.Zero)
        private set

    /** Where the block was taken from, and how far from there the finger has gone. */
    private var start = Rect.Zero
    private var down = Offset.Zero
    private var moved by mutableStateOf(Offset.Zero)

    private var places = emptyList<MatrixxMove>()
    private var firstPlace: MatrixxMove? = null
    private var place: MatrixxMove? = null

    /** The layouts before and after the last change of a width. */
    private var lastResize: Pair<MatrixxControlsLayout, MatrixxControlsLayout>? = null

    /** The layout that is shown but not saved yet. */
    private var unsaved: MatrixxControlsLayout? = null

    /** Whether the block is under the finger, alone or with its line. */
    fun isHeld(control: MatrixxControl): Boolean =
        held == control ||
            (held == MatrixxControl.Media && grid?.panel?.line?.contains(control) == true)

    /** How far the finger has gone towards the end of the line. */
    fun movedToEnd(): Int = (if (isRtl) -moved.x else moved.x).roundToInt()

    fun onPlaced(control: MatrixxControl, coordinates: LayoutCoordinates) {
        blocks[control] = coordinates
        if (held == control) heldSize = coordinates.size
    }

    private fun boundsOf(coordinates: LayoutCoordinates?): Rect? {
        val parent = container?.takeIf { it.isAttached } ?: return null
        val child = coordinates?.takeIf { it.isAttached } ?: return null
        return parent.localBoundingBoxOf(child, clipBounds = false)
    }

    fun controlAt(position: Offset): MatrixxControl? {
        val grid = grid ?: return null
        return MatrixxControl.entries.find {
            grid.panel.has(it) && boundsOf(blocks[it])?.contains(position) == true
        }
    }

    fun tap(control: MatrixxControl) {
        if (selection.placementEnabled) selection.unSelect()
        else selection.toggleSelection(control.spec)
    }

    fun begin(control: MatrixxControl, position: Offset) {
        val grid = grid ?: return
        start = boundsOf(blocks[control]) ?: return
        save()
        down = position
        moved = Offset.Zero
        heldSize = IntSize(start.width.roundToInt(), start.height.roundToInt())
        places = grid.places(control)
        place = grid.placeOf(control, places)
        firstPlace = place
        held = control
        selection.unSelect()
        // The shade would take a finger that goes up or down and collapse
        view.parent?.requestDisallowInterceptTouchEvent(true)
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    fun move(density: Density, position: Offset) {
        if (held == null) return
        val grid = grid ?: return
        moved = position - down
        val middle =
            with(density) {
                val center = start.center + moved
                val x = center.x.toDp()
                DpOffset(if (isRtl) grid.side * 2 + grid.width - x else x, center.y.toDp())
            }
        val closest = places.minByOrNull { it.distanceTo(middle) } ?: return
        if (closest == place) return
        place = closest
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        show(closest.layout)
    }

    fun end() {
        val control = held ?: return
        held = null
        selection.select(control.spec)
        // It may be back where it was taken from
        if (place == firstPlace) unsaved = null else save()
    }

    /** Where the block under the finger is when it has this [size]. It stays between the sides. */
    fun heldOffset(density: Density, size: IntSize): IntOffset {
        val grid = grid ?: return IntOffset.Zero
        val finger = down + moved
        val x = finger.x - (down.x - start.left) / start.width * size.width
        val y = finger.y - (down.y - start.top) / start.height * size.height
        val side = with(density) { (grid.side + grid.inset).toPx() }
        val end = with(density) { (grid.side * 2 + grid.width).toPx() } - side - size.width
        val left = if (end > side) x.coerceIn(side, end) else (side + end) / 2
        return IntOffset(left.roundToInt(), y.roundToInt())
    }

    private fun show(layout: MatrixxControlsLayout) {
        unsaved = layout
        onMove(layout)
    }

    /** Saves the layout that is shown. */
    fun save() {
        unsaved?.let(onSave)
        unsaved = null
    }

    fun remove(control: MatrixxControl) {
        val grid = grid ?: return
        selection.unSelect()
        show(grid.edited.removed(control))
        save()
    }

    /** Moves the block to the next place, or to the one before if [step] is -1. */
    fun step(control: MatrixxControl, step: Int): Boolean {
        val grid = grid ?: return false
        val places = grid.places(control)
        val now = places.indexOf(grid.placeOf(control, places))
        val next = places.getOrNull(now + step) ?: return false
        show(next.layout)
        save()
        return true
    }

    /** Changes the width, it is not saved yet. Going back to the old width restores everything. */
    fun resize(control: MatrixxControl, fillsRow: Boolean) {
        val edited = grid?.edited ?: return
        if (edited.fillsRow(control) == fillsRow) return
        val now = edited.layout
        val before = lastResize?.takeIf { (_, after) -> after == now }?.first
        val new =
            before?.takeIf { edited.fillsRow(control, it) == fillsRow }
                ?: edited.resized(control, fillsRow)
        lastResize = now to new
        show(new)
    }
}

@Composable
internal fun rememberMatrixxControlsDrag(
    grid: MatrixxEditorGrid?,
    selection: MutableSelectionState,
    onMove: (MatrixxControlsLayout) -> Unit,
    onSave: (MatrixxControlsLayout) -> Unit,
): MatrixxControlsDrag {
    val view = LocalView.current
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnSave by rememberUpdatedState(onSave)
    val drag =
        remember(view, selection) {
            MatrixxControlsDrag(view, selection, { currentOnMove(it) }, { currentOnSave(it) })
        }
    drag.grid = grid
    drag.isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return drag
}

/**
 * Selects a block with a tap and takes it after a long press. Touches of the tiles, the badges and
 * the handle are left alone.
 */
internal fun Modifier.matrixxControlsDrag(drag: MatrixxControlsDrag): Modifier =
    onGloballyPositioned { drag.container = it }
        .pointerInput(drag) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.isConsumed) return@awaitEachGesture
                val control = drag.controlAt(down.position) ?: return@awaitEachGesture
                val press = awaitLongPressOrCancellation(down.id)
                if (press == null) {
                    val up = currentEvent.changes.find { it.id == down.id && it.changedToUp() }
                    if (up != null) {
                        up.consume()
                        drag.tap(control)
                    }
                    return@awaitEachGesture
                }
                drag.begin(control, press.position)
                try {
                    // The grid inside and the page around it scroll after a quick move, so the
                    // moves are taken before either of them gets to see them
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.find { it.id == press.id } ?: break
                        change.consume()
                        if (change.changedToUpIgnoreConsumed()) break
                        drag.move(this, change.position)
                    }
                } finally {
                    drag.end()
                }
            }
        }

/** The frame of a selected block, the same as around a selected tile. */
@Composable
internal fun Modifier.matrixxControlFrame(corner: Dp, visible: Boolean): Modifier {
    val alpha = animateFloatAsState(if (visible) 1f else 0f, label = "MatrixxControlFrame")
    val color = MaterialTheme.colorScheme.primary
    return drawWithContent {
        drawContent()
        val width = SelectedTileBorderWidth.toPx()
        // The line is inside the block, its outer side has the corners of the block
        val radius = (minOf(corner.toPx(), size.minDimension / 2f) - width / 2f).coerceAtLeast(0f)
        drawRoundRect(
            color = color,
            topLeft = Offset(width / 2f, width / 2f),
            size = Size(size.width - width, size.height - width),
            cornerRadius = CornerRadius(radius),
            style = Stroke(width),
            alpha = alpha.value,
        )
    }
}

/** A block between the tiles of the editor. */
@Composable
internal fun MatrixxEditedBlock(
    cell: BlockGridCell,
    hasTiles: Boolean,
    drag: MatrixxControlsDrag,
    modifier: Modifier = Modifier,
) {
    val grid = drag.grid ?: return
    if (cell.control.isSlider) {
        MatrixxEditedSlider(cell, hasTiles, grid, drag, modifier)
    } else if (!grid.panel.useStockMedia) {
        MatrixxControlsLine(
            grid.panel,
            grid.columns,
            grid.columnSpacing,
            grid.inset,
            modifier,
            drag,
        )
    } else {
        // Between the tiles it ends where they do, below them it has the whole width
        val inset = if (grid.panel.isPlayerBelowAll) 0.dp else grid.inset
        Box(modifier.fillMaxWidth().height(grid.playerHeight).padding(horizontal = inset)) {
            MatrixxEditedControl(cell.control, grid.panel, drag, inset)
        }
    }
}

/** The block under the finger. */
@Composable
internal fun MatrixxHeldBlock(drag: MatrixxControlsDrag) {
    val control = drag.held ?: return
    val grid = drag.grid ?: return
    val panel = grid.panel
    val density = LocalDensity.current
    val isLine = !control.isSlider && !panel.useStockMedia
    val lifted = Modifier.graphicsLayer {
        scaleX = 1.02f
        scaleY = 1.02f
    }
    if (isLine) {
        Box(
            Modifier.padding(horizontal = grid.side)
                .offset { IntOffset(0, drag.heldOffset(density, drag.heldSize).y) }
                .then(lifted)
        ) {
            MatrixxControlsLine(
                panel, grid.columns, grid.columnSpacing, grid.inset, drag = drag, lifted = true,
            )
        }
        return
    }
    val size by animateIntSizeAsState(drag.heldSize, label = "MatrixxHeldSize")
    Box(
        Modifier.absoluteOffset { drag.heldOffset(density, size) }
            .size(with(density) { size.width.toDp() }, with(density) { size.height.toDp() })
            .then(lifted)
            .matrixxControlFrame(panel.cornerOf(control), visible = true)
    ) {
        MatrixxControlContent(control, panel, vertical = control in panel.line)
    }
}

/** While a block is under the finger, its place is marked like the place of a moved tile. */
@Composable
private fun Modifier.placeholder(visible: Boolean, corner: Dp): Modifier =
    if (visible) {
        background(
            MaterialTheme.colorScheme.secondary.copy(alpha = PlaceholderAlpha),
            RoundedCornerShape(corner),
        )
    } else {
        this
    }

/** While a tile waits for its new place, the blocks are faded like the other tiles. */
@Composable
private fun MatrixxControlsDrag.blockAlpha(): State<Float> =
    animateFloatAsState(if (selection.placementEnabled) .4f else 1f, label = "MatrixxBlockAlpha")

/** A block that cannot be used, only moved. */
@Composable
private fun BoxScope.EditedContent(
    control: MatrixxControl,
    drag: MatrixxControlsDrag,
    vertical: Boolean,
    actions: List<CustomAccessibilityAction> = emptyList(),
) {
    val grid = drag.grid ?: return
    val alpha = if (drag.isHeld(control)) 0f else 1f
    Box(Modifier.matchParentSize().alpha(alpha).clearAndSetSemantics {}) {
        MatrixxControlContent(control, grid.panel, vertical)
    }
    val name = stringResource(control.label)
    val moveBack = stringResource(R.string.qs_matrixx_move_back)
    val moveForward = stringResource(R.string.qs_matrixx_move_forward)
    val remove = stringResource(R.string.accessibility_qs_edit_remove_tile_action)
    // Lies over the block and keeps the touches away from it
    Box(
        Modifier.matchParentSize()
            .clearAndSetSemantics {
                contentDescription = name
                customActions =
                    listOf(
                        CustomAccessibilityAction(moveBack) { drag.step(control, -1) },
                        CustomAccessibilityAction(moveForward) { drag.step(control, 1) },
                        CustomAccessibilityAction(remove) {
                            drag.remove(control)
                            true
                        },
                    ) + actions
            }
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
    )
}

/** A player or a slider next to it in the editor, [inset] from the side. */
@Composable
internal fun BoxScope.MatrixxEditedControl(
    control: MatrixxControl,
    panel: MatrixxPanel,
    drag: MatrixxControlsDrag,
    inset: Dp,
) {
    val corner = panel.cornerOf(control)
    val isHeld = drag.isHeld(control)
    val alpha by drag.blockAlpha()
    Box(
        Modifier.matchParentSize()
            .graphicsLayer { this.alpha = alpha }
            .onGloballyPositioned { drag.onPlaced(control, it) }
            .placeholder(isHeld, corner)
            .matrixxControlFrame(corner, !isHeld && drag.selection.selection == control.spec)
    ) {
        EditedContent(control, drag, vertical = control in panel.line)
    }
    // The badge is on the round corner of the block, where tiles have it
    BoxWithConstraints(Modifier.matchParentSize()) {
        val radius = minOf(corner, maxWidth / 2, maxHeight / 2)
        // The badge needs the room of a touch target
        val room = maxOf(radius * 2, LocalMinimumInteractiveComponentSize.current)
        // It is right above or below the badges of the tiles in the same column
        val shift =
            drag.grid?.let { tileBadgeInset(room) - tileBadgeInset(it.tileHeight) + inset }
                ?: 0.dp
        Box(Modifier.align(Alignment.TopEnd).offset(x = shift).size(room)) {
            StaticTileBadge(
                icon = Icons.Default.Remove,
                contentDescription = null,
                enabled = !isHeld && !drag.selection.placementEnabled,
                onClick = { drag.remove(control) },
                modifier = Modifier.clearAndSetSemantics {},
                color = MaterialTheme.colorScheme.primaryContainer,
                iconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/**
 * A slider between the tiles of the editor. It has the badge, the frame and the handle of a tile:
 * the handle makes it as wide as the grid or half as wide.
 */
@Composable
private fun MatrixxEditedSlider(
    cell: BlockGridCell,
    hasTiles: Boolean,
    grid: MatrixxEditorGrid,
    drag: MatrixxControlsDrag,
    modifier: Modifier,
) {
    val control = cell.control
    val corner = grid.panel.cornerOf(control)
    val density = LocalDensity.current
    val isHeld = drag.isHeld(control)
    val tileState by rememberTileState(control.spec, isRemovable = true, drag.selection)
    val isHalf = cell.width < grid.columns
    val resizingState = rememberResizingState(control.spec, startsAsIcon = isHalf)
    val canResize = remember(grid.edited) { grid.edited.canResize(control) }
    if (tileState == TileState.Selected) {
        LaunchedEffect(resizingState, drag) {
            launch {
                snapshotFlow { resizingState.temporaryResizeOperation }
                    .drop(1)
                    .collect { drag.resize(control, fillsRow = !it.toIcon) }
            }
            snapshotFlow { resizingState.finalResizeOperation }
                .drop(1)
                .collect { drag.save() }
        }
    }
    // The width of the cell together with what it means
    var cellWidth by remember { mutableStateOf<QSDragAnchorsData?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(cellWidth, resizingState.isDragActive, grid.width, grid.columnSpacing) {
        val data = cellWidth?.takeIf { !resizingState.isDragActive } ?: return@LaunchedEffect
        val half = with(density) { grid.widthOf(matrixxSliderSpan(grid.columns)).toPx() }
        val whole = with(density) { grid.width.toPx() }
        resizingState.updateAnchors(
            min = if (data.isIcon) data.width.toFloat() else half,
            max = if (data.isIcon) whole else data.width.toFloat(),
        )
        scope.launch {
            // A slider that was let go may still be on its way to the other width
            resizingState.awaitSettled()
            cellWidth?.let { resizingState.updateCurrentValue(it.isIcon) }
        }
    }

    val sliderHeight = matrixxSliderHeight(hasTiles)
    // Where the slider is in the height of a tile
    var sliderTop by remember { mutableIntStateOf(0) }
    val toggleSize = stringResource(R.string.accessibility_qs_edit_toggle_tile_size_action)
    val remove = stringResource(R.string.accessibility_qs_edit_remove_tile_action)
    val alpha by drag.blockAlpha()
    InteractiveTileContainer(
        tileState = if (isHeld) TileState.None else tileState,
        resizingState = resizingState,
        modifier =
            modifier
                .onSizeChanged { cellWidth = QSDragAnchorsData(isHalf, it.width) }
                // In a row without tiles it is still as high as a tile, so the badge is where the
                // tiles have it. What is above and below the slider is outside of the row
                .layout { measurable, constraints ->
                    val height = grid.tileHeight.roundToPx()
                    val placeable =
                        measurable.measure(
                            constraints.copy(minHeight = height, maxHeight = height)
                        )
                    val rowHeight = if (hasTiles) height else sliderHeight.roundToPx()
                    layout(placeable.width, rowHeight) {
                        placeable.place(0, if (hasTiles) 0 else -sliderTop)
                    }
                },
        onClick = {
            if (tileState == TileState.Selected) {
                scope.launch { resizingState.toggleCurrentValue() }
            } else {
                drag.remove(control)
            }
        },
        contentDescription = if (tileState == TileState.Selected) toggleSize else remove,
        iconOnly = false,
        isResizable = canResize,
        insets = {
            with(density) {
                val top = sliderTop.toFloat()
                val bottom = (grid.tileHeight - sliderHeight).toPx() - top
                TileInsets(grid.inset.toPx(), top, bottom)
            }
        },
        cornerRadius = corner,
    ) {
        MatrixxSliderCell(
            control,
            hasTiles,
            grid.inset,
            Modifier.graphicsLayer { this.alpha = alpha },
            sliderModifier =
                Modifier.onPlaced { sliderTop = it.positionInParent().y.roundToInt() }
                    .onGloballyPositioned { drag.onPlaced(control, it) }
                    .placeholder(isHeld, corner),
            isTile = true,
            showName = !isHeld,
        ) {
            EditedContent(
                control,
                drag,
                vertical = false,
                actions =
                    if (!canResize) emptyList()
                    else {
                        listOf(
                            CustomAccessibilityAction(toggleSize) {
                                drag.resize(control, fillsRow = isHalf)
                                drag.save()
                                true
                            }
                        )
                    },
            )
        }
    }
}

internal val MatrixxControl.label: Int
    get() = when (this) {
        MatrixxControl.Media -> R.string.qs_matrixx_player
        MatrixxControl.Brightness -> R.string.qs_matrixx_brightness
        MatrixxControl.Volume -> R.string.qs_matrixx_volume
    }
