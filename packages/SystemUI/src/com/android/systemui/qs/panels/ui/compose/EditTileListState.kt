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

package com.android.systemui.qs.panels.ui.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.geometry.Offset
import com.android.systemui.qs.panels.shared.model.SizedTile
import com.android.systemui.qs.panels.shared.model.SizedTileImpl
import com.android.systemui.qs.panels.ui.compose.selection.PlacementEvent
import com.android.systemui.qs.panels.ui.model.BlockGridCell
import com.android.systemui.qs.panels.ui.model.GridCell
import com.android.systemui.qs.panels.ui.model.TileGridCell
import com.android.systemui.qs.panels.ui.model.toGridCells
import com.android.systemui.qs.panels.ui.viewmodel.EditTileViewModel
import com.android.systemui.qs.pipeline.shared.TileSpec

/**
 * Holds the state for the tiles to display and builds a grid using their sizes and the available
 * columns.
 */
class EditTileListState(
    initialTiles: List<EditTileViewModel>,
    initialLargeTiles: Set<TileSpec>,
    val columns: Int,
    val largeTilesSpan: Int,
    initialBlocks: (widths: List<Int>) -> List<MatrixxBlock> = { emptyList() },
) : DragAndDropState {
    override var draggedCell by mutableStateOf<SizedTile<EditTileViewModel>?>(null)
        private set

    override var draggedPosition by mutableStateOf(Offset.Unspecified)
        private set

    override var dragType by mutableStateOf<DragType?>(null)
        private set

    // A dragged cell can be removed if it was added in the drag movement OR if it's marked as
    // removable
    override val isDraggedCellRemovable: Boolean
        get() = dragType == DragType.Add || draggedCell?.tile?.isRemovable ?: false

    override val dragInProgress: Boolean
        get() = draggedCell != null

    /** The blocks that stand between tiles of these widths. */
    private var blocks = initialBlocks

    private val _tiles: SnapshotStateList<GridCell> =
        initialTiles.toGridCells(initialLargeTiles).toMutableStateList()
    val tiles: List<GridCell> = _tiles

    var largeTilesSpecs: Set<TileSpec> = initialLargeTiles
        private set

    /** Update the grid with this new list of tiles and new set of large tileSpecs. */
    fun updateTiles(tiles: List<EditTileViewModel>, largeTiles: Set<TileSpec>) {
        largeTilesSpecs = largeTiles
        tiles.toGridCells(largeTiles).withKeysOf(_tiles.toList()).let {
            _tiles.apply {
                clear()
                addAll(it)
            }
        }
    }

    /** Update the grid with the [blocks] between tiles of these widths, the tiles flow around. */
    fun updateBlocks(blocks: (widths: List<Int>) -> List<MatrixxBlock>) {
        this.blocks = blocks
        regenerateGrid()
    }

    fun tileSpecs(): List<TileSpec> {
        return _tiles.filterIsInstance<TileGridCell>().map { it.tile.tileSpec }
    }

    fun tileWidths(): List<Int> {
        return _tiles.filterIsInstance<TileGridCell>().map { it.width }
    }

    private fun indexOf(tileSpec: TileSpec): Int {
        return _tiles.indexOfFirst { it is TileGridCell && it.tile.tileSpec == tileSpec }
    }

    /** Resize the tile corresponding to the [TileSpec] to [toIcon] */
    fun resizeTile(tileSpec: TileSpec, toIcon: Boolean) {
        val fromIndex = indexOf(tileSpec)
        if (fromIndex != INVALID_INDEX) {
            val cell = _tiles[fromIndex] as TileGridCell

            if (cell.isIcon == toIcon) return

            _tiles[fromIndex] = cell.copy(width = if (toIcon) 1 else largeTilesSpan)
            regenerateGrid(fromIndex, tileSpec)
        }
    }

    override fun isMoving(tileSpec: TileSpec): Boolean {
        return draggedCell?.let { it.tile.tileSpec == tileSpec } ?: false
    }

    override fun onStarted(cell: SizedTile<EditTileViewModel>, dragType: DragType) {
        draggedCell = cell
        this.dragType = dragType
    }

    override fun onTargeting(target: Int, insertAfter: Boolean) {
        val draggedTile = draggedCell ?: return

        val fromIndex = indexOf(draggedTile.tile.tileSpec)
        // The blocks stay where they are
        if (fromIndex == target || _tiles.getOrNull(target) is BlockGridCell) {
            return
        }

        val insertionIndex = if (insertAfter) target + 1 else target
        val oldCells = _tiles.toList()
        if (fromIndex != INVALID_INDEX) {
            val cell = _tiles.removeAt(fromIndex)
            regenerateGrid()
            _tiles.add(insertionIndex.coerceIn(0, _tiles.size), cell)
        } else {
            // Add the tile with a temporary row/col which will get reassigned when
            // regenerating spacers
            _tiles.add(insertionIndex.coerceIn(0, _tiles.size), TileGridCell(draggedTile, 0, 0))
        }

        regenerateGrid(oldCells = oldCells)
    }

    override fun onMoved(offset: Offset) {
        draggedPosition = offset
    }

    override fun movedOutOfBounds() {
        val draggedTile = draggedCell ?: return

        _tiles.removeIf { cell ->
            cell is TileGridCell && cell.tile.tileSpec == draggedTile.tile.tileSpec
        }
        draggedPosition = Offset.Unspecified

        // Regenerate spacers without the dragged tile
        regenerateGrid()
    }

    override fun onDrop() {
        draggedCell = null
        draggedPosition = Offset.Unspecified
        dragType = null

        // Remove the spacers
        regenerateGrid()
    }

    /**
     * Return the appropriate index to move the tile to for the placement [event]
     *
     * The grid includes spacers. As a result, indexes from the grid need to be translated to the
     * corresponding index from [currentTileSpecs].
     */
    fun targetIndexForPlacement(event: PlacementEvent): Int {
        val currentTileSpecs = tileSpecs()
        return when (event) {
            is PlacementEvent.PlaceToTileSpec -> {
                currentTileSpecs.indexOf(event.targetSpec)
            }
            is PlacementEvent.PlaceToIndex -> {
                if (event.targetIndex >= _tiles.size) {
                    currentTileSpecs.size
                } else if (event.targetIndex <= 0) {
                    0
                } else {
                    // The index may point to a spacer, so first find the first tile located
                    // after index, then use its position as a target
                    val targetTile =
                        _tiles.subList(event.targetIndex, _tiles.size).firstOrNull {
                            it is TileGridCell
                        } as? TileGridCell

                    if (targetTile == null) {
                        currentTileSpecs.size
                    } else {
                        val targetIndex = currentTileSpecs.indexOf(targetTile.tile.tileSpec)
                        val fromIndex = currentTileSpecs.indexOf(event.movingSpec)
                        if (fromIndex < targetIndex) targetIndex - 1 else targetIndex
                    }
                }
            }
        }
    }

    private fun List<EditTileViewModel>.toGridCells(largeTiles: Set<TileSpec>): List<GridCell> {
        return map {
                SizedTileImpl(it, if (largeTiles.contains(it.tileSpec)) largeTilesSpan else 1)
            }
            .aroundBlocks()
    }

    private fun List<SizedTile<EditTileViewModel>>.aroundBlocks(): List<GridCell> =
        toGridCells(columns, blocks(map { it.width }))

    /** The tiles that stay in their row are the same items as in the [old] grid, like [resized]. */
    private fun List<GridCell>.withKeysOf(
        old: List<GridCell>,
        resized: TileSpec? = null,
    ): List<GridCell> {
        val oldTiles = old.filterIsInstance<TileGridCell>().associateBy { it.tile.tileSpec }
        return map { cell ->
            if (cell !is TileGridCell) return@map cell
            val oldTile = oldTiles[cell.tile.tileSpec] ?: return@map cell
            val isSameItem = oldTile.row == cell.row || cell.tile.tileSpec == resized
            if (isSameItem) cell.copy(keyRow = oldTile.keyRow) else cell
        }
    }

    /** Regenerate the list of [GridCell] with their new potential rows */
    private fun regenerateGrid(
        resized: TileSpec? = null,
        oldCells: List<GridCell> = _tiles.toList(),
    ) {
        _tiles.filterIsInstance<TileGridCell>().aroundBlocks().withKeysOf(oldCells, resized).let {
            if (it == _tiles.toList()) return
            _tiles.clear()
            _tiles.addAll(it)
        }
    }

    /**
     * Regenerate the list of [GridCell] with their new potential rows from [fromIndex], where the
     * [resized] tile is, leaving cells before that untouched.
     */
    private fun regenerateGrid(fromIndex: Int, resized: TileSpec) {
        // A block in the rows before it can also get another place
        if (_tiles.any { it is BlockGridCell }) return regenerateGrid(resized)

        val fromRow = _tiles[fromIndex].row
        val (pre, post) = _tiles.partition { it.row < fromRow }
        post
            .filterIsInstance<TileGridCell>()
            .toGridCells(columns, startingRow = fromRow)
            .withKeysOf(post, resized)
            .let {
                _tiles.clear()
                _tiles.addAll(pre)
                _tiles.addAll(it)
            }
    }

    companion object {
        const val INVALID_INDEX = -1
    }
}
