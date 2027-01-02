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

package com.android.systemui.qs.panels.ui.compose.infinitegrid

import android.provider.Settings
import android.os.UserHandle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastFilter
import androidx.compose.ui.util.fastMap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.animation.scene.ContentScope
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.grid.ui.compose.VerticalSpannedGrid
import com.android.systemui.haptics.msdl.qs.TileHapticsViewModelFactoryProvider
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.qs.flags.QSMaterialExpressiveTiles
import com.android.systemui.qs.panels.shared.model.SizedTileImpl
import com.android.systemui.qs.panels.ui.compose.ButtonGroupGrid
import com.android.systemui.qs.panels.ui.compose.EditTileListState
import com.android.systemui.qs.panels.ui.compose.LocalMatrixxPanel
import com.android.systemui.qs.panels.ui.compose.MatrixxControlsLayout
import com.android.systemui.qs.panels.ui.compose.MatrixxPanelBlock
import com.android.systemui.qs.panels.ui.compose.PaginatableGridLayout
import com.android.systemui.qs.panels.ui.compose.TileListener
import com.android.systemui.qs.panels.ui.compose.blocks
import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberClassicTileRowSpacing
import com.android.systemui.qs.panels.ui.compose.bounceableInfo
import com.android.systemui.qs.panels.ui.compose.matrixxGrid
import com.android.systemui.qs.panels.ui.viewmodel.BounceableTileViewModel
import com.android.systemui.qs.panels.ui.viewmodel.DetailsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.EditTileViewModel
import com.android.systemui.qs.panels.ui.viewmodel.IconTilesViewModel
import com.android.systemui.qs.panels.ui.viewmodel.InfiniteGridViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TextFeedbackContentViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.shared.ui.QuickSettings.Elements.toElementKey
import com.android.systemui.res.R
import javax.inject.Inject
import kotlinx.coroutines.launch

/** How far the tiles are from the sides of the background in the editor. */
internal val QsEditorSidePadding = 10.dp

internal data class QsGridSpacing(val columns: Dp, val rows: Dp, val sidePadding: Dp)

/** The side of the round small tiles, or null if the small tiles fill their cells. */
@Composable
internal fun qsRoundTileSize(classicStyle: Boolean): Dp? = when {
    classicStyle -> classicTileIconBoxSize(rememberQSTileLabelHide())
    rememberQSCardTileIconShapeKey() != null -> CommonTileDefaults.TileHeight
    !rememberAxTileStyle() && rememberTileShapeMode() == 4 -> CommonTileDefaults.TileHeight
    else -> null
}

/**
 * Keeps the round tiles of the card style as far from the sides as the editor does. Nothing moves
 * then when the editor is closed, and the spaces between the tiles are the same.
 */
internal fun QsGridSpacing.withCardSides(roundSize: Dp?, classicStyle: Boolean): QsGridSpacing =
    if (classicStyle || roundSize == null) this
    else copy(sidePadding = maxOf(sidePadding, QsEditorSidePadding))

private fun QsGridSpacing.cellWidth(width: Dp, count: Int) =
    (width - sidePadding * 2 - columns * (count - 1)) / count

/**
 * Makes the columns as wide as the round tiles and gives the rest to the spaces between them. The
 * outer tiles, the large tiles and the controls then end on the same lines. The names of the
 * classic tiles need the whole cell, see [controlInset].
 */
internal fun QsGridSpacing.fitRoundTiles(
    width: Dp, count: Int, roundSize: Dp?, classicStyle: Boolean,
): QsGridSpacing {
    if (classicStyle || roundSize == null || count < 2) return this
    if (cellWidth(width, count) <= roundSize) return this
    return copy(columns = (width - sidePadding * 2 - roundSize * count) / (count - 1))
}

/** How far the round classic tiles are from the sides of their cells. */
internal fun QsGridSpacing.controlInset(
    width: Dp, count: Int, roundSize: Dp?, classicStyle: Boolean,
): Dp =
    if (!classicStyle || roundSize == null) 0.dp
    else ((cellWidth(width, count) - roundSize) / 2).coerceAtLeast(0.dp)

@Composable
internal fun qsGridSpacing(classicStyle: Boolean): QsGridSpacing {
    val useModifiedSpacing = rememberObservedSetting(
        Settings.System.QS_USE_MODIFIED_TILE_SPACING,
        false,
    ) { context ->
        Settings.System.getIntForUser(
            context.contentResolver, Settings.System.QS_USE_MODIFIED_TILE_SPACING,
            0, UserHandle.USER_CURRENT,
        ) != 0
    }
    return if (!classicStyle && useModifiedSpacing) {
        QsGridSpacing(CommonTileDefaults.TileColumnSpacing, CommonTileDefaults.TileRowSpacing, 10.dp)
    } else {
        QsGridSpacing(
            dimensionResource(R.dimen.qs_tile_margin_horizontal),
            if (classicStyle) rememberClassicTileRowSpacing()
            else dimensionResource(R.dimen.qs_tile_margin_vertical),
            0.dp,
        )
    }
}

@SysUISingleton
class InfiniteGridLayout
@Inject
constructor(
    private val detailsViewModel: DetailsViewModel,
    private val iconTilesViewModel: IconTilesViewModel,
    override val viewModelFactory: InfiniteGridViewModel.Factory,
    private val textFeedbackContentViewModelFactory: TextFeedbackContentViewModel.Factory,
    private val tileHapticsViewModelFactoryProvider: TileHapticsViewModelFactoryProvider,
) : PaginatableGridLayout {

    @Composable
    override fun ContentScope.TileGrid(
        tiles: List<TileViewModel>,
        modifier: Modifier,
        listening: () -> Boolean,
        enableRevealEffect: Boolean,
    ) {
        val viewModel =
            rememberViewModel(traceName = "InfiniteGridLayout.TileGrid") {
                viewModelFactory.create()
            }

        val context = LocalContext.current
        val textFeedbackViewModel =
            rememberViewModel(traceName = "InfiniteGridLayout.TileGrid", key = context) {
                textFeedbackContentViewModelFactory.create(context)
            }
        val columns = viewModel.columnsWithMediaViewModel.columns
        val largeTilesSpan = viewModel.columnsWithMediaViewModel.largeSpan
        val largeTiles by viewModel.iconTilesViewModel.largeTilesState
        val sizedTiles =
            remember(tiles, largeTiles, largeTilesSpan) {
                tiles.map {
                    SizedTileImpl(it, if (largeTiles.contains(it.spec)) largeTilesSpan else 1)
                }
            }
        val squishiness by viewModel.squishinessViewModel.squishiness.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()

        val classicStyle = rememberQSPanelStyle()
        val roundSize = qsRoundTileSize(classicStyle)
        val spacing = qsGridSpacing(classicStyle).withCardSides(roundSize, classicStyle)
        val matrixxPanel = LocalMatrixxPanel.current

        if (QSMaterialExpressiveTiles.isEnabled && matrixxPanel == null) {
            ButtonGroupGrid(
                sizedTiles = sizedTiles,
                columns = columns,
                keys = { it.spec },
                elementKey = { it.spec.toElementKey() },
                horizontalPadding = dimensionResource(R.dimen.qs_tile_margin_horizontal),
                modifier = modifier,
            ) { sizedTile, interactionSource ->
                Tile(
                    tile = sizedTile.tile,
                    iconOnly = iconTilesViewModel.isIconTile(sizedTile.tile.spec),
                    squishiness = { squishiness },
                    tileHapticsViewModelFactoryProvider = tileHapticsViewModelFactoryProvider,
                    coroutineScope = scope,
                    detailsViewModel = detailsViewModel,
                    isVisible = listening,
                    requestToggleTextFeedback = textFeedbackViewModel::requestShowFeedback,
                    enableRevealEffect = enableRevealEffect,
                    bounceableInfo = null,
                    interactionSourceFromParent = interactionSource,
                )
            }
        } else {
            val bounceables =
                remember(sizedTiles) { List(sizedTiles.size) { BounceableTileViewModel() } }
            // The blocks of the panel have their own places, the tiles flow around them in the order
            // they are saved
            val cells =
                remember(sizedTiles, matrixxPanel, columns) {
                    val widths = sizedTiles.fastMap { it.width }
                    val blocks = matrixxPanel?.blocks(widths, columns).orEmpty()
                    matrixxGrid(widths, blocks, columns)
                        // They only keep the blocks below from moving up
                        .fastFilter { !it.isEmpty || blocks.isNotEmpty() }
                }
            val spans = remember(cells) { cells.fastMap { it.span } }

            BoxWithConstraints(modifier) {
                val fitted = spacing.fitRoundTiles(maxWidth, columns, roundSize, classicStyle)
                // The large classic tiles and the controls end where the round tiles do
                val controlInset =
                    spacing.controlInset(maxWidth, columns, roundSize, classicStyle)
                SideEffect {
                    matrixxPanel?.sideInset?.value = controlInset + spacing.sidePadding
                }
                VerticalSpannedGrid(
                    columns = columns,
                    columnSpacing = fitted.columns,
                    rowSpacing = spacing.rows,
                    spans = spans,
                    keys = { index ->
                        val cell = cells[index]
                        cell.tile?.let { sizedTiles[it].tile.spec }
                            ?: cell.block
                            ?: (cell.row to cell.column)
                    },
                    modifier = Modifier.padding(horizontal = spacing.sidePadding),
                ) { spanIndex, column, _, _ ->
                    val cell = cells[spanIndex]
                    if (cell.block != null) {
                        MatrixxPanelBlock(
                            cell.block,
                            checkNotNull(matrixxPanel),
                            hasTiles = cells.fastAny { it.row == cell.row && it.tile != null },
                            columns = columns,
                            spacing = fitted.columns,
                            inset = controlInset,
                        )
                    }
                    val tileIndex = cell.tile ?: return@VerticalSpannedGrid
                    val it = sizedTiles[tileIndex]
                    val previous = cells.getOrNull(spanIndex - 1)?.takeIf { it.row == cell.row }
                    val next = cells.getOrNull(spanIndex + 1)?.takeIf { it.row == cell.row }

                    Element(it.tile.spec.toElementKey(), Modifier) {
                        Tile(
                            tile = it.tile,
                            iconOnly = iconTilesViewModel.isIconTile(it.tile.spec),
                            squishiness = { squishiness },
                            tileHapticsViewModelFactoryProvider = tileHapticsViewModelFactoryProvider,
                            coroutineScope = scope,
                            bounceableInfo =
                                bounceables.bounceableInfo(
                                    it,
                                    index = tileIndex,
                                    column = column,
                                    // A tile does not push the blocks, they are like the side
                                    columns =
                                        if (next?.block != null) column + it.width else columns,
                                    isFirstInRow = previous?.tile == null,
                                    isLastInRow = next?.tile == null,
                                ),
                            modifier =
                                Modifier.padding(horizontal = if (it.isIcon) 0.dp else controlInset),
                            detailsViewModel = detailsViewModel,
                            isVisible = listening,
                            requestToggleTextFeedback = textFeedbackViewModel::requestShowFeedback,
                            enableRevealEffect = enableRevealEffect,
                        )
                    }
                }
            }
        }

        TileListener(tiles, listening)
    }

    @Composable
    override fun EditTileGrid(
        tiles: List<EditTileViewModel>,
        modifier: Modifier,
        onAddTile: (TileSpec, Int) -> Unit,
        onRemoveTile: (TileSpec) -> Unit,
        onSetTiles: (List<TileSpec>) -> Unit,
        onStopEditing: () -> Unit,
    ) {
        val viewModel =
            rememberViewModel(traceName = "InfiniteGridLayout.EditTileGrid") {
                viewModelFactory.create()
            }
        val columnsViewModel =
            rememberViewModel(traceName = "InfiniteGridLayout.EditTileGrid") {
                viewModel.columnsWithMediaViewModelFactory.createWithoutMediaTracking()
            }
        val snapshotViewModel =
            rememberViewModel("InfiniteGridLayout.EditTileGrid") {
                viewModel.snapshotViewModelFactory.create()
            }
        val topBarActionsViewModel =
            rememberViewModel("InfiniteGridLayout.EditTileGrid") {
                viewModel.editTopBarActionsViewModelFactory.create()
            }
        val scrollState = rememberScrollState()
        val coroutineScope = rememberCoroutineScope()
        val context = LocalContext.current
        val dialogDelegate =
            rememberViewModel("InfiniteGridLayout.EditTileGrid") {
                viewModel.resetDialogDelegateFactory.create {
                    // Clear the stack of snapshots on reset
                    snapshotViewModel.clearStack()

                    MatrixxControlsLayout.save(context, null)

                    // Automatically scroll to the top on reset
                    coroutineScope.launch { scrollState.animateScrollTo(0) }
                }
            }
        val actions =
            remember(topBarActionsViewModel) { topBarActionsViewModel.actions.toMutableStateList() }
        val columns = columnsViewModel.columns
        val largeTilesSpan = columnsViewModel.largeSpan
        val largeTiles by viewModel.iconTilesViewModel.largeTilesState

        val currentTiles by rememberUpdatedState(tiles.filter { it.isCurrent })
        val matrixxPanel = LocalMatrixxPanel.current
        val currentLayout by rememberUpdatedState(matrixxPanel?.layout)
        val listState =
            remember(columns, largeTilesSpan) {
                EditTileListState(
                    currentTiles,
                    largeTiles,
                    columns = columns,
                    largeTilesSpan = largeTilesSpan,
                    initialBlocks = { matrixxPanel?.blocks(it, columns).orEmpty() },
                )
            }
        LaunchedEffect(currentTiles, largeTiles) { listState.updateTiles(currentTiles, largeTiles) }

        DefaultEditTileGrid(
            listState = listState,
            allTiles = tiles,
            modifier = modifier,
            scrollState = scrollState,
            snapshotViewModel = snapshotViewModel,
            onStopEditing = onStopEditing,
            topBarActions = actions,
        ) { action ->
            // Opening the dialog doesn't require a snapshot
            if (action != EditAction.ResetGrid) {
                snapshotViewModel.takeSnapshot(
                    currentTiles.map { it.tileSpec },
                    largeTiles,
                    controls = currentLayout?.serialize(),
                )
            }

            when (action) {
                is EditAction.AddTile -> {
                    onAddTile(action.tileSpec, listState.tileSpecs().size)
                }
                is EditAction.InsertTile -> {
                    onAddTile(action.tileSpec, action.position)
                }
                is EditAction.RemoveTile -> {
                    onRemoveTile(action.tileSpec)
                }
                EditAction.ResetGrid -> {
                    dialogDelegate.showDialog()
                }
                is EditAction.ResizeTile -> {
                    iconTilesViewModel.resize(action.tileSpec, action.toIcon)
                }
                is EditAction.SetTiles -> {
                    onSetTiles(action.tileSpecs)
                }
                is SetMatrixxControls -> {
                    MatrixxControlsLayout.save(context, action.layout)
                }
            }
        }
    }
}
