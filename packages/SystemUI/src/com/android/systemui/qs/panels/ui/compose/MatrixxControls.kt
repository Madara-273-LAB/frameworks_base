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

import android.media.AudioManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.modifiers.thenIf
import com.android.settingslib.volume.domain.interactor.AudioVolumeInteractor
import com.android.settingslib.volume.shared.model.AudioStream
import com.android.systemui.brightness.shared.model.GammaBrightness
import com.android.systemui.brightness.ui.compose.brightnessSliderGradient
import com.android.systemui.brightness.ui.compose.rememberSliderShapeMode
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.brightness.ui.viewmodel.Drag
import com.android.systemui.media.dialog.MediaOutputDialogManager
import com.android.systemui.qs.panels.ui.compose.infinitegrid.ClassicTileLabel
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CustomColorScheme
import com.android.systemui.qs.panels.ui.compose.infinitegrid.classicTileIconBoxSize
import com.android.systemui.qs.panels.ui.compose.infinitegrid.qsTileBorder
import com.android.systemui.qs.panels.ui.compose.infinitegrid.qsTileHeight
import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberObservedSetting
import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberQSPanelStyle
import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberQSTileLabelHide
import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberQsTileAccent
import com.android.systemui.res.R
import com.android.systemui.utils.PolicyRestriction
import com.android.systemui.volume.dialog.sliders.ui.compose.rememberGradientColorMode
import com.android.systemui.volume.dialog.sliders.ui.compose.rememberGradientCustomColors
import com.android.systemui.volume.dialog.sliders.ui.compose.rememberVolumeGradientEnabled
import com.android.systemui.volume.dialog.sliders.ui.rememberVolumeHapticsEnabled
import com.android.systemui.volume.ui.compose.slider.AccessibilityParams
import com.android.systemui.volume.ui.compose.slider.Slider
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.Channel

internal data class MatrixxPanel(
    val brightness: BrightnessSliderViewModel?,
    val audio: AudioVolumeInteractor,
    val mediaOutput: MediaOutputDialogManager,
    val brightnessAtTop: Boolean,
    val showAuto: Boolean,
    val useStockMedia: Boolean,
    val compactMedia: Boolean,
    val mediaStyle: Int,
    val isMediaVisible: Boolean,
    val layout: MatrixxControlsLayout,
    /** How many rows of tiles are on a page. */
    val tileRows: Int,
    /** How far the outer tiles are from the sides, for what is below the grid. */
    val sideInset: MutableState<Dp>,
    /** The stock player, if there is something to play. */
    val stockMedia: (@Composable () -> Unit)? = null,
    val isPreview: Boolean = false,
    /** Whether there are tiles on other pages, too. */
    val hasMorePages: Boolean = false,
)

/** Whether the block can be in the panel with its settings. */
internal fun MatrixxPanel.canShow(control: MatrixxControl) =
    control != MatrixxControl.Brightness || (brightness != null && brightnessAtTop)

/** Whether the block is in the panel. */
internal fun MatrixxPanel.has(control: MatrixxControl) =
    canShow(control) && control !in layout.hidden

/** Whether the panel has the stock player. It only appears there when it has something to play. */
internal val MatrixxPanel.hasStockPlayer: Boolean
    get() = useStockMedia && has(MatrixxControl.Media)

/** Whether the stock player is below the tiles. It is there until it is moved between them. */
internal val MatrixxPanel.isPlayerBelowAll: Boolean
    get() = useStockMedia && MatrixxControl.Media !in layout.places

/** The player of Matrixx with the sliders next to it. It is empty without that player. */
internal val MatrixxPanel.line: List<MatrixxControl>
    get() =
        if (useStockMedia || !has(MatrixxControl.Media)) emptyList()
        else layout.line.filter { has(it) }

/** How many of the [columns] the block needs. */
internal fun MatrixxPanel.spanOf(control: MatrixxControl, columns: Int): Int {
    // The volume is alone when the brightness is not between the tiles
    val isAlone = layout.places.isEmpty() && !canShow(MatrixxControl.Brightness)
    val fillsRow = !control.isSlider || control in layout.wide || isAlone
    return if (fillsRow) columns else matrixxSliderSpan(columns)
}

/** The blocks that stand in a grid with this many [columns] between tiles of these [widths]. */
internal fun MatrixxPanel.blocks(widths: List<Int>, columns: Int): List<MatrixxBlock> {
    val line = line
    val blocks =
        MatrixxControl.entries
            .filter { has(it) && (it !in line || it == MatrixxControl.Media) }
            .map {
                val span = spanOf(it, columns)
                val place =
                    layout.places[it]
                        ?: when (it) {
                            MatrixxControl.Media ->
                                MatrixxPlace(if (useStockMedia) MatrixxBlock.BELOW_ALL else 1)
                            MatrixxControl.Brightness -> MatrixxPlace(1)
                            MatrixxControl.Volume -> MatrixxPlace(1, column = null)
                        }
                val column = (place.column ?: columns).coerceIn(0, columns - span)
                MatrixxBlock(it, place.row, column, span)
            }
            .onFirstPage(widths, columns, tileRows, hasMorePages)
    return when {
        isPreview || !hasStockPlayer -> blocks
        // Below the tiles it is also below the page with them
        isPlayerBelowAll -> blocks.filter { !it.isBelowAll }
        stockMedia == null -> blocks.without(MatrixxControl.Media, columns)
        else -> blocks
    }
}

/** How many of the tiles with these [widths] are on the page with the blocks. */
internal fun MatrixxPanel.firstPageSize(widths: List<Int>, columns: Int): Int {
    val blocks = blocks(widths, columns)
    val rows = matrixxPageRows(blocks, columns, tileRows)
    return matrixxGrid(widths, blocks, columns).count { it.tile != null && it.row < rows }
}

/** A slider is as high as the tiles next to it, and a little lower in a row without tiles. */
@Composable
internal fun matrixxSliderHeight(hasTiles: Boolean): Dp =
    when {
        rememberQSPanelStyle() -> classicTileIconBoxSize(rememberQSTileLabelHide())
        hasTiles -> CommonTileDefaults.TileHeight
        else -> 52.dp
    }

internal val LocalMatrixxPanel = compositionLocalOf<MatrixxPanel?> { null }

internal val MatrixxControlSpacing = 10.dp
private val MatrixxControlCorner = 24.dp

@Composable
internal fun MatrixxPanel.cornerOf(control: MatrixxControl): Dp =
    if (control == MatrixxControl.Media && useStockMedia) {
        dimensionResource(R.dimen.media_notification_corner_radius)
    } else {
        matrixxControlCorner(control)
    }

@Composable
internal fun matrixxControlCorner(control: MatrixxControl): Dp =
    if (control != MatrixxControl.Brightness) {
        MatrixxControlCorner
    } else {
        when (rememberSliderShapeMode()) {
            1 -> 48.dp
            2 -> 18.dp
            3 -> 0.dp
            else -> MatrixxControlCorner
        }
    }

internal fun matrixxMediaHeight(width: Dp, panel: MatrixxPanel): Dp {
    val halfWidth = (width - MatrixxControlSpacing) / 2
    return if (panel.compactMedia) {
        // The tile stacks the cover, the text and the buttons, it needs a little more room.
        val lowest = if (panel.mediaStyle == MATRIXX_MEDIA_STYLE_TILE) 150.dp else 132.dp
        (halfWidth * 0.8f).coerceIn(lowest, 154.dp)
    } else {
        halfWidth.coerceIn(148.dp, 196.dp)
    }
}

/** A block between the tiles. */
@Composable
internal fun MatrixxPanelBlock(
    control: MatrixxControl,
    panel: MatrixxPanel,
    hasTiles: Boolean,
    columns: Int,
    spacing: Dp,
    inset: Dp,
    modifier: Modifier = Modifier,
) {
    if (control.isSlider) {
        MatrixxSliderCell(control, hasTiles, inset, modifier) {
            MatrixxControlContent(control, panel, vertical = false)
        }
    } else if (panel.useStockMedia) {
        Box(modifier.padding(horizontal = inset)) { panel.stockMedia?.invoke() }
    } else {
        MatrixxControlsLine(panel, columns, spacing, inset, modifier)
    }
}

/**
 * A slider between the tiles. Next to classic tiles it has its name below like they do.
 *
 * @param isTile whether it has the height of a tile, even in a row without tiles
 */
@Composable
internal fun MatrixxSliderCell(
    control: MatrixxControl,
    hasTiles: Boolean,
    inset: Dp,
    modifier: Modifier = Modifier,
    sliderModifier: Modifier = Modifier,
    isTile: Boolean = hasTiles,
    showName: Boolean = true,
    slider: @Composable BoxScope.() -> Unit,
) {
    val classicStyle = rememberQSPanelStyle()
    val labelHide = rememberQSTileLabelHide()
    val sliderHeight = matrixxSliderHeight(hasTiles)
    val height = if (isTile) qsTileHeight(classicStyle, labelHide) else sliderHeight
    Column(
        modifier.fillMaxWidth().height(height).padding(horizontal = inset),
        verticalArrangement = if (classicStyle) Arrangement.Center else Arrangement.Top,
    ) {
        Box(sliderModifier.fillMaxWidth().height(sliderHeight), content = slider)
        if (isTile && classicStyle && !labelHide) {
            // The slider itself tells what it is
            val isShown = showName && hasTiles
            Box(Modifier.alpha(if (isShown) 1f else 0f).clearAndSetSemantics {}) {
                ClassicTileLabel(stringResource(control.label))
            }
        }
    }
}

/** The player with its sliders. In the editor [drag] is set, [lifted] is what the finger holds. */
@Composable
internal fun MatrixxControlsLine(
    panel: MatrixxPanel,
    columns: Int,
    spacing: Dp,
    inset: Dp,
    modifier: Modifier = Modifier,
    drag: MatrixxControlsDrag? = null,
    lifted: Boolean = false,
) {
    val line = panel.line
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val slots = matrixxControlSlots(line, maxWidth - inset * 2, columns, spacing + inset * 2)
        Box(
            Modifier.fillMaxWidth()
                .height(matrixxMediaHeight(maxWidth, panel))
                .padding(horizontal = inset)
        ) {
            for (control in line) {
                key(control) {
                    val slot = slots.getValue(control)
                    val start by animateDpAsState(
                        slot.start, if (lifted) spring() else snap(), label = "MatrixxControlStart",
                    )
                    val first = remember { slot.start }
                    val held = lifted && drag?.held == control
                    val frame =
                        if (drag == null || !lifted) Modifier
                        else Modifier.matrixxControlFrame(panel.cornerOf(control), visible = held)
                    Box(
                        Modifier
                            .offset { IntOffset(if (held) 0 else start.roundToPx(), 0) }
                            .thenIf(held) {
                                Modifier
                                    .zIndex(1f)
                                    .offset {
                                        IntOffset(first.roundToPx() + checkNotNull(drag).movedToEnd(), 0)
                                    }
                            }
                            .width(slot.width)
                            .fillMaxHeight()
                            .then(frame)
                    ) {
                        if (drag == null || lifted) {
                            MatrixxControlContent(control, panel, vertical = true)
                        } else {
                            MatrixxEditedControl(control, panel, drag, inset)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MatrixxControlContent(control: MatrixxControl, panel: MatrixxPanel, vertical: Boolean) {
    // A slider keeps following the direction it was created with, so it is replaced when it turns
    key(vertical) {
        when (control) {
            MatrixxControl.Media ->
                if (panel.useStockMedia) MatrixxPlayerPreview(panel, Modifier.fillMaxSize())
                else IosMusicPlayer(Modifier.fillMaxSize())
            MatrixxControl.Brightness ->
                panel.brightness?.let {
                    MatrixxBrightnessSlider(it, panel.showAuto, vertical, Modifier.fillMaxSize())
                }
            MatrixxControl.Volume ->
                MatrixxVolumeSlider(panel.audio, vertical, Modifier.fillMaxSize())
        }
    }
}

@Composable
internal fun MatrixxBottomBrightness(panel: MatrixxPanel, modifier: Modifier = Modifier) {
    val brightness = panel.brightness ?: return
    if (!panel.brightnessAtTop) {
        MatrixxBrightnessSlider(
            brightness,
            panel.showAuto,
            vertical = false,
            modifier = modifier.fillMaxWidth().height(matrixxSliderHeight(hasTiles = false)),
        )
    }
}

@Composable
internal fun MatrixxBrightnessSlider(
    viewModel: BrightnessSliderViewModel,
    showAuto: Boolean,
    vertical: Boolean,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val brightnessChanges = remember(viewModel) { Channel<Drag>(Channel.UNLIMITED) }
    LaunchedEffect(brightnessChanges) {
        for (change in brightnessChanges) viewModel.onDrag(change)
    }
    val policy by viewModel.policyRestriction.collectAsStateWithLifecycle(PolicyRestriction.NoRestriction)
    val overridden by viewModel.brightnessOverriddenByWindow.collectAsStateWithLifecycle()
    val haptics = rememberObservedSetting(Settings.System.QS_BRIGHTNESS_SLIDER_HAPTIC, true) {
        Settings.System.getInt(it.contentResolver, Settings.System.QS_BRIGHTNESS_SLIDER_HAPTIC, 1) != 0
    }
    val radius = matrixxControlCorner(MatrixxControl.Brightness)
    val min = viewModel.minBrightness.value
    val max = viewModel.maxBrightness.value
    val automatic = showAuto && context.resources.getBoolean(
        com.android.internal.R.bool.config_automatic_brightness_available
    )
    val colors = MaterialTheme.colorScheme
    val accent = rememberQsTileAccent()
    val gradient = brightnessSliderGradient(vertical)?.brush
    val restricted = policy as? PolicyRestriction.Restricted
    val preview = LocalMatrixxPanel.current?.isPreview == true
    val action = when {
        preview -> Modifier
        restricted != null -> Modifier.clickable { viewModel.showPolicyRestrictionDialog(restricted) }
        overridden -> Modifier.clickable {
            viewModel.showToast(context, R.string.quick_settings_brightness_unable_adjust_msg)
        }
        else -> Modifier
    }
    val autoMode = viewModel.autoMode
    val current = viewModel.currentBrightness.value.coerceIn(min, max)
    var lastStep by remember(current) { mutableIntStateOf((current - min) * 12 / (max - min).coerceAtLeast(1)) }
    MatrixxSlider(
        modifier = modifier.then(action),
        value = current,
        range = min..max,
        enabled = restricted == null && !overridden,
        label = stringResource(R.string.accessibility_brightness),
        vertical = vertical,
        icon = when {
            !automatic -> R.drawable.ic_brightness_full
            autoMode -> R.drawable.ic_qs_brightness_auto_on
            else -> R.drawable.ic_qs_brightness_auto_off
        },
        fill = accent.background,
        gradient = gradient,
        iconColor = if (gradient == null) accent.content else colors.onPrimary,
        shape = RoundedCornerShape(radius),
        onIconClick = if (automatic && restricted == null) viewModel::onIconClick else null,
        onChange = {
            val step = (it - min) * 12 / (max - min).coerceAtLeast(1)
            if (haptics && step != lastStep) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            lastStep = step
            brightnessChanges.trySend(Drag.Dragging(GammaBrightness(it)))
        },
        onFinish = {
            viewModel.emitBrightnessTouchForFalsing()
            brightnessChanges.trySend(Drag.Stopped(GammaBrightness(it)))
        },
    )
}

@Composable
internal fun MatrixxVolumeSlider(
    audio: AudioVolumeInteractor,
    vertical: Boolean,
    modifier: Modifier,
) {
    val stream = remember { AudioStream(AudioManager.STREAM_MUSIC) }
    val volume by remember(audio) { audio.getAudioStream(stream) }
        .collectAsStateWithLifecycle(initialValue = null)
    val enabled by remember(audio) { audio.canChangeVolume(stream) }
        .collectAsStateWithLifecycle(initialValue = false)
    val changes = remember(audio) { Channel<Int>(Channel.CONFLATED) }
    LaunchedEffect(audio) {
        for (value in changes) audio.setVolume(stream, value)
    }
    val state = volume
    if (state == null) {
        Spacer(modifier)
        return
    }
    val view = LocalView.current
    val haptics = rememberVolumeHapticsEnabled()
    var lastVolume by remember(state.volume) { mutableIntStateOf(state.volume) }
    val colors = MaterialTheme.colorScheme
    val gradient =
        if (rememberVolumeGradientEnabled()) {
            val stops =
                if (rememberGradientColorMode() == 1) {
                    val custom = rememberGradientCustomColors()
                    listOf(custom.startColor, custom.endColor)
                } else {
                    listOf(colors.primary, colors.tertiary)
                }
            if (vertical) Brush.verticalGradient(stops.asReversed()) else Brush.horizontalGradient(stops)
        } else null
    MatrixxSlider(
        modifier = modifier,
        value = state.volume,
        range = state.minVolume..state.maxVolume,
        enabled = enabled,
        label = stringResource(R.string.stream_music),
        vertical = vertical,
        icon = if (state.isMuted) R.drawable.ic_volume_media_mute else R.drawable.ic_volume_media,
        fill = colors.secondaryContainer,
        gradient = gradient,
        iconColor = colors.onSecondaryContainer,
        shape = RoundedCornerShape(MatrixxControlCorner),
        onChange = {
            if (haptics && it != lastVolume) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            lastVolume = it
            changes.trySend(it)
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MatrixxSlider(
    modifier: Modifier,
    value: Int,
    range: IntRange,
    enabled: Boolean,
    label: String,
    vertical: Boolean,
    icon: Int,
    fill: Color,
    gradient: Brush?,
    iconColor: Color,
    shape: RoundedCornerShape,
    onChange: (Int) -> Unit,
    onFinish: ((Int) -> Unit)? = null,
    onIconClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val trackColor = CustomColorScheme.current.qsTileColor
    val preview = LocalMatrixxPanel.current?.isPreview == true
    val view = LocalView.current
    val span = (range.last - range.first).coerceAtLeast(1)
    val fraction = (value - range.first).toFloat() / span
    val description = stringResource(R.string.media_output_dialog_volume_percentage, (fraction * 100).roundToInt())
    val interactions = remember { MutableInteractionSource() }
    var pendingValue by remember { mutableStateOf<Int?>(null) }
    val finish by rememberUpdatedState {
        pendingValue?.let { selected ->
            pendingValue = null
            onFinish?.invoke(selected)
        }
        Unit
    }
    if (onFinish != null) {
        LaunchedEffect(interactions) {
            interactions.interactions.collect { interaction ->
                if (interaction is DragInteraction.Cancel) finish()
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxHeight()) {
        val trackSize = Modifier.requiredSize(maxWidth, maxHeight)
        Slider(
            modifier = Modifier.fillMaxSize().clip(shape).then(
                if (enabled && !preview) {
                    Modifier.pointerInput(view) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            val parent = view.parent
                            parent?.requestDisallowInterceptTouchEvent(true)
                            try {
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Final)
                                } while (event.changes.any { it.pressed })
                            } finally {
                                parent?.requestDisallowInterceptTouchEvent(false)
                            }
                        }
                    }
                } else Modifier
            ),
            value = value.toFloat(),
            valueRange = range.first.toFloat()..range.last.toFloat(),
            isEnabled = !preview && enabled && range.last > range.first,
            isVertical = vertical,
            isReverseDirection = true,
            accessibilityParams = AccessibilityParams(label, description),
            interactionSource = interactions,
            stepDistance = 1f,
            onValueChanged = {
                val selected = it.roundToInt()
                if (onFinish != null) pendingValue = selected
                onChange(selected)
            },
            onValueChangeFinished = { finish() },
            onAccessibilityValueChanged = onFinish?.let { finish -> { finish(it.roundToInt()) } },
            thumb = { _, _ -> Spacer(Modifier.size(0.dp)) },
            track = { state ->
                val level = ((state.value - range.first) / span).coerceIn(0f, 1f)
                val border =
                    Modifier.qsTileBorder(
                        surface = trackColor,
                        content = colors.onSurface,
                        shape = shape,
                    )
                Box(trackSize.clip(shape).then(border).background(trackColor)) {
                    val fillModifier = if (enabled && gradient != null) {
                        Modifier.background(gradient)
                    } else {
                        Modifier.background(if (enabled) fill else colors.surfaceContainerHighest)
                    }
                    val fillBounds =
                        if (vertical) {
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(level)
                        } else {
                            Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(level)
                        }
                    Box(fillBounds.then(fillModifier))
                    val tint = if (level >= 0.25f && enabled) iconColor else colors.onSurface
                    val iconModifier = Modifier
                        .align(if (vertical) Alignment.BottomCenter else Alignment.CenterStart)
                        .size(48.dp)
                    if (onIconClick != null) {
                        IconButton(onClick = onIconClick, modifier = iconModifier, enabled = !preview) {
                            Icon(painterResource(icon), stringResource(R.string.qs_matrixx_auto_brightness), tint = tint)
                        }
                    } else {
                        Box(iconModifier, contentAlignment = Alignment.Center) {
                            Icon(painterResource(icon), contentDescription = null, tint = tint)
                        }
                    }
                }
            },
        )
    }
}
