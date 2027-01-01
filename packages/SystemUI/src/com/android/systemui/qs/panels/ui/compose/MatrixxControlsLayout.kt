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

import android.content.Context
import android.os.UserHandle
import android.provider.Settings
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** What stands in the panel besides the tiles. */
enum class MatrixxControl(val key: String) {
    Media("media"),
    Brightness("brightness"),
    Volume("volume");

    val isSlider: Boolean
        get() = this != Media
}

/**
 * A block in the grid of tiles: [span] columns from the [column] in the [row]. It keeps its place,
 * the tiles fill the room around it.
 */
data class MatrixxBlock(
    val control: MatrixxControl,
    val row: Int,
    val column: Int,
    val span: Int,
) {
    /** Whether it is below all pages, where only the stock player can be. */
    val isBelowAll: Boolean
        get() = row >= BELOW_ALL

    companion object {
        /** Leaves room for the rows that are added above it. */
        const val BELOW_ALL = Int.MAX_VALUE / 2
    }
}

/** A saved place. Without a [column] it is at the end of the row. */
internal data class MatrixxPlace(val row: Int, val column: Int? = 0)

/** What the user has done with the blocks. */
internal data class MatrixxControlsLayout(
    /** The blocks that are not here have never been moved. */
    val places: Map<MatrixxControl, MatrixxPlace> = emptyMap(),
    /** The blocks that are removed. */
    val hidden: Set<MatrixxControl> = emptySet(),
    /** The sliders that fill a whole row, the others need half of it. */
    val wide: Set<MatrixxControl> = emptySet(),
    /** The player of Matrixx and the sliders that stand next to it, from the start to the end. */
    val line: List<MatrixxControl> = MatrixxControl.entries,
) {
    fun serialize() =
        listOf(
                places.entries.joinToString(",") { (control, place) ->
                    "${control.key}=${place.row}.${place.column ?: END}"
                },
                hidden.joinToString(",") { it.key },
                wide.joinToString(",") { it.key },
                line.joinToString(",") { it.key },
            )
            .joinToString(":")

    /** Saves where the [blocks] stand in a grid with this many [columns]. */
    fun withBlocks(blocks: List<MatrixxBlock>, columns: Int): MatrixxControlsLayout {
        val (below, inGrid) = blocks.partition { it.isBelowAll }
        val newPlaces =
            inGrid.associate {
                // It stays at the end when the number of columns changes
                val isAtEnd = it.column > 0 && it.column + it.span == columns
                it.control to MatrixxPlace(it.row, if (isAtEnd) null else it.column)
            }
        val sliders = inGrid.filter { it.control.isSlider }
        val wideSliders = sliders.filter { it.span == columns }
        return copy(
            places = places - below.map { it.control }.toSet() + newPlaces,
            wide = wide - sliders.map { it.control }.toSet() + wideSliders.map { it.control },
        )
    }

    /** Puts [control] in the line in front of the one with this [index] of the [others]. */
    fun withInLine(
        control: MatrixxControl,
        index: Int,
        others: List<MatrixxControl>,
    ): MatrixxControlsLayout {
        val rest = line - control
        val at = others.getOrNull(index)?.let(rest::indexOf) ?: rest.size
        return copy(line = rest.take(at) + control + rest.drop(at))
    }

    companion object {
        const val SETTING = "qs_matrixx_blocks"
        private const val END = "end"

        fun parse(value: String?): MatrixxControlsLayout {
            val parts = value.orEmpty().split(':')
            if (parts.size < 4) return MatrixxControlsLayout()
            fun controlAt(key: String) = MatrixxControl.entries.find { it.key == key }
            fun controlsAt(index: Int) = parts[index].split(',').mapNotNull(::controlAt).distinct()
            val line = controlsAt(3)
            val player = listOf(MatrixxControl.Media)
            return MatrixxControlsLayout(
                places =
                    buildMap {
                        for (place in parts[0].split(',')) {
                            val control = controlAt(place.substringBefore('=')) ?: continue
                            val row = place.substringAfter('=').substringBefore('.').toIntOrNull()
                            if (row == null || row < 0) continue
                            put(control, MatrixxPlace(row, place.substringAfter('.').toIntOrNull()))
                        }
                    },
                hidden = controlsAt(1).toSet(),
                wide = controlsAt(2).filter { it.isSlider }.toSet(),
                line = if (line.containsAll(player)) line else player + line,
            )
        }

        fun save(context: Context, layout: MatrixxControlsLayout?) {
            Settings.System.putStringForUser(
                context.contentResolver, SETTING, layout?.serialize(), UserHandle.USER_CURRENT,
            )
        }
    }
}

/** How many of the [columns] a slider needs. Two of them fit next to each other. */
internal fun matrixxSliderSpan(columns: Int): Int = (columns / 2).coerceAtLeast(1)

/** A cell of the grid. It is empty if it has neither a [tile] nor a [block]. */
internal data class MatrixxCell(
    val row: Int,
    val column: Int,
    val span: Int,
    /** The index of the tile. */
    val tile: Int? = null,
    val block: MatrixxControl? = null,
) {
    val isEmpty: Boolean
        get() = tile == null && block == null
}

/** The blocks in each row that has some. Blocks that do not fit next to each other are below. */
private fun List<MatrixxBlock>.inRows(columns: Int): List<List<MatrixxBlock>> {
    val rows = mutableListOf<MutableList<MatrixxBlock>>()
    for (block in sortedWith(compareBy({ it.row }, { it.span < columns }, { it.column }))) {
        val last = rows.lastOrNull()?.last()
        if (last != null && last.row == block.row && last.column + last.span <= block.column) {
            rows.last() += block
        } else {
            rows += mutableListOf(block)
        }
    }
    return rows
}

/**
 * Fills the rows of the grid with tiles of these [widths] around the [blocks]. A block moves a
 * little to the side for a wide tile or if there is no tile for the room in front of it, so there
 * are empty cells only at the ends of rows. A block that is alone in its row fills all of it.
 */
internal fun matrixxGrid(
    widths: List<Int>,
    blocks: List<MatrixxBlock>,
    columns: Int,
): List<MatrixxCell> {
    val cells = mutableListOf<MatrixxCell>()
    val waiting = ArrayDeque(blocks.inRows(columns))
    var tile = 0
    var row = 0
    while (tile < widths.size || waiting.isNotEmpty()) {
        val next = waiting.firstOrNull()
        val isDue = next != null && (next.first().row <= row || tile == widths.size)
        val inRow = if (isDue) waiting.removeFirst() else emptyList()
        var column = 0
        var end = columns - inRow.sumOf { it.span }
        fun addTiles(untilColumn: Int) {
            while (tile < widths.size && column < untilColumn) {
                val width = widths[tile].coerceAtMost(columns)
                if (column + width > end) break
                cells += MatrixxCell(row, column, width, tile = tile++)
                column += width
            }
        }
        for (block in inRow) {
            addTiles(untilColumn = block.column)
            cells += MatrixxCell(row, column, block.span, block = block.control)
            column += block.span
            end += block.span
        }
        addTiles(untilColumn = columns)
        if (inRow.size == 1 && column == inRow.single().span) {
            cells += cells.removeLast().copy(span = columns)
            column = columns
        }
        while (column < columns) cells += MatrixxCell(row, column++, span = 1)
        row++
    }
    return cells
}

/** How many rows the first page has: [tileRows] for the tiles and some for the [blocks]. */
internal fun matrixxPageRows(blocks: List<MatrixxBlock>, columns: Int, tileRows: Int): Int {
    val cells = blocks.sumOf { if (it.isBelowAll) 0 else it.span }
    return tileRows + (cells + columns - 1) / columns
}

/**
 * Moves the blocks up that would not be on the first page. What is below all tiles stays there if
 * the page has room for these tiles, it is only a little higher then.
 */
internal fun List<MatrixxBlock>.onFirstPage(
    widths: List<Int>,
    columns: Int,
    tileRows: Int,
    hasMorePages: Boolean = false,
): List<MatrixxBlock> {
    val cells = matrixxGrid(widths, this, columns)
    val lastTileRow = cells.lastOrNull { it.tile != null }?.row ?: -1
    val betweenTiles = cells.filter { it.row <= lastTileRow }.mapNotNull { it.block }
    val rowsWithTiles = matrixxPageRows(filter { it.control in betweenTiles }, columns, tileRows)
    if (!hasMorePages && lastTileRow < rowsWithTiles) return this
    val pageRows = matrixxPageRows(this, columns, tileRows)
    val (below, onPage) = partition { it.isBelowAll }
    val rows = onPage.inRows(columns)
    return below +
        rows.flatMapIndexed { index, blocks ->
            // The rows of the other blocks need room below it
            blocks.map { it.copy(row = it.row.coerceAtMost(pageRows - (rows.size - index))) }
        }
}

/** The places where the blocks really are between tiles with these [widths]. */
internal fun List<MatrixxBlock>.settled(
    widths: List<Int>,
    columns: Int,
    tileRows: Int,
): List<MatrixxBlock> {
    val blocks = onFirstPage(widths, columns, tileRows)
    val cells = matrixxGrid(widths, blocks, columns).associateBy { it.block }
    return blocks.map {
        val cell = cells.getValue(it.control)
        if (it.isBelowAll) it else it.copy(row = cell.row, column = cell.column)
    }
}

/** Takes [control] out. If it had a whole row, that row is gone and the blocks below move up. */
internal fun List<MatrixxBlock>.without(control: MatrixxControl, columns: Int): List<MatrixxBlock> {
    val block = find { it.control == control } ?: return this
    return (this - block).map {
        val movesUp = block.span == columns && it.row > block.row && !it.isBelowAll
        if (movesUp) it.copy(row = it.row - 1) else it
    }
}

private fun List<MatrixxBlock>.movedDown(fromRow: Int) =
    map { if (it.row >= fromRow) it.copy(row = it.row + 1) else it }

/**
 * Puts [block] between the others. What is there moves aside, or down if one of them needs the
 * whole row. Gives null if there is no room for both of them.
 */
private fun List<MatrixxBlock>.with(block: MatrixxBlock, columns: Int): List<MatrixxBlock>? {
    val needsRow = block.span == columns || any { it.row == block.row && it.span == columns }
    if (needsRow) return movedDown(block.row) + block
    return map { other ->
        if (other.row != block.row) return@map other
        val column =
            (0..columns - other.span)
                .filter { it + other.span <= block.column || it >= block.column + block.span }
                .minByOrNull { abs(it - other.column) } ?: return null
        other.copy(column = column)
    } + block
}

/**
 * All places that [block] can have between the [others] and the tiles with these [widths], from
 * the top to the bottom. Each is given by the blocks as they stand then.
 */
internal fun matrixxPlaces(
    block: MatrixxBlock,
    others: List<MatrixxBlock>,
    widths: List<Int>,
    columns: Int,
    tileRows: Int,
    canBeBelowAll: Boolean = false,
): List<List<MatrixxBlock>> {
    val inGrid = others.filter { !it.isBelowAll }
    val rows = (matrixxGrid(widths, inGrid, columns).lastOrNull()?.row ?: -1) + 1
    // A block below the tiles moves up when the row above it is gone, but it keeps its number
    val lastRow =
        if (canBeBelowAll) rows - 1 else maxOf(rows, inGrid.maxOfOrNull { it.row + 1 } ?: 0)
    val places = buildList {
        for (row in 0..lastRow) {
            for (column in 0..columns - block.span) {
                others.with(block.copy(row = row, column = column), columns)?.let {
                    add(it.settled(widths, columns, tileRows))
                }
            }
        }
        if (canBeBelowAll) add(others + block.copy(row = MatrixxBlock.BELOW_ALL, column = 0))
    }
    return places.distinctBy { blocks ->
        blocks.first { it.control == block.control }.let { it.row to it.column }
    }
}

/**
 * Gives a slider another width. The others keep their rows unless they have to leave this one.
 * Nothing changes if the slider is not one of the blocks, the editor can still show it for a moment
 * after that was undone.
 */
internal fun List<MatrixxBlock>.resized(
    control: MatrixxControl,
    span: Int,
    columns: Int,
): List<MatrixxBlock> {
    val block = find { it.control == control } ?: return this
    val others = this - block
    val sharesRow = others.any { it.row == block.row }
    return (if (span == columns && sharesRow) others.movedDown(block.row) else others) +
        block.copy(column = block.column.coerceAtMost(columns - span), span = span)
}

/**
 * Puts the other slider next to this one. Gives null if there is none or if there are tiles in
 * their rows or between them. The blocks have to be where they really are.
 */
internal fun List<MatrixxBlock>.withOtherSlider(
    control: MatrixxControl,
    widths: List<Int>,
    columns: Int,
): List<MatrixxBlock>? {
    val slider = find { it.control == control } ?: return null
    val other = find { it.control.isSlider && it != slider } ?: return null
    val rows = minOf(slider.row, other.row)..maxOf(slider.row, other.row)
    if (matrixxGrid(widths, this, columns).any { it.tile != null && it.row in rows }) return null
    val span = matrixxSliderSpan(columns)
    // The row of the other one is gone
    return (this - other).map {
        val row = if (it.row > other.row && !it.isBelowAll) it.row - 1 else it.row
        if (it == slider) it.copy(row = row, column = 0, span = span) else it.copy(row = row)
    }.let { moved ->
        val row = moved.first { it.control == control }.row
        moved + other.copy(row = row, column = columns - span, span = span)
    }
}

internal data class MatrixxControlSlot(val start: Dp, val width: Dp) {
    val center: Dp
        get() = start + width / 2
}

/** Puts the blocks of a line on the columns of the tiles, so that their sides are in line. */
internal fun matrixxControlSlots(
    line: List<MatrixxControl>,
    width: Dp,
    columns: Int,
    spacing: Dp,
): Map<MatrixxControl, MatrixxControlSlot> {
    val sliders = line.count { it.isSlider }
    val free = width - spacing * (line.size - 1)
    val sliderWidth =
        if (columns >= 4) {
            val cell = (width - spacing * (columns - 1)) / columns
            cell * (columns / 4) + spacing * (columns / 4 - 1)
        } else {
            free / (sliders + 2)
        }
    var start = 0.dp
    return line.associateWith {
        val own = if (it.isSlider) sliderWidth else free - sliderWidth * sliders
        MatrixxControlSlot(start, own).also { start += own + spacing }
    }
}
