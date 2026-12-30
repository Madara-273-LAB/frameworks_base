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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.settingslib.volume.domain.interactor.AudioVolumeInteractor
import com.android.settingslib.volume.shared.model.AudioStream
import com.android.systemui.brightness.shared.model.GammaBrightness
import com.android.systemui.brightness.ui.compose.brightnessSliderGradient
import com.android.systemui.brightness.ui.compose.rememberSliderShapeMode
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.brightness.ui.viewmodel.Drag
import com.android.systemui.media.dialog.MediaOutputDialogManager
import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberObservedSetting
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CustomColorScheme
import com.android.systemui.qs.panels.ui.compose.infinitegrid.qsTileBorder
import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberQsTileAccent
import com.android.systemui.res.R
import com.android.systemui.utils.PolicyRestriction
import com.android.systemui.volume.ui.compose.slider.AccessibilityParams
import com.android.systemui.volume.ui.compose.slider.Slider
import com.android.systemui.volume.dialog.sliders.ui.compose.rememberGradientColorMode
import com.android.systemui.volume.dialog.sliders.ui.compose.rememberGradientCustomColors
import com.android.systemui.volume.dialog.sliders.ui.compose.rememberVolumeGradientEnabled
import com.android.systemui.volume.dialog.sliders.ui.rememberVolumeHapticsEnabled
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
    val isPreview: Boolean = false,
)

internal val LocalMatrixxPanel = compositionLocalOf<MatrixxPanel?> { null }

internal val MatrixxControlSpacing = 10.dp
private val MatrixxControlCorner = 24.dp

internal fun matrixxMediaHeight(width: Dp, panel: MatrixxPanel): Dp {
    if (panel.useStockMedia) return 52.dp
    val halfWidth = (width - MatrixxControlSpacing) / 2
    return if (panel.compactMedia) {
        // The tile stacks the cover, the text and the buttons, it needs a little more room.
        val lowest = if (panel.mediaStyle == MATRIXX_MEDIA_STYLE_TILE) 150.dp else 132.dp
        (halfWidth * 0.8f).coerceIn(lowest, 154.dp)
    } else {
        halfWidth.coerceIn(148.dp, 196.dp)
    }
}

/** The media row is a grid item but has no index in the editable tile list. */
internal fun matrixxTileIndexAt(gridIndex: Int, controlsIndex: Int): Int? = when {
    gridIndex == controlsIndex -> null
    controlsIndex in 0 until gridIndex -> gridIndex - 1
    else -> gridIndex
}

@Composable
internal fun MatrixxMediaRow(panel: MatrixxPanel) {
    val spacing = MatrixxControlSpacing
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val height = matrixxMediaHeight(maxWidth, panel)
        val inlineBrightness = panel.brightness.takeIf { panel.brightnessAtTop }
        Row(
            modifier = Modifier.fillMaxWidth().height(height),
            horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
            if (!panel.useStockMedia) {
                IosMusicPlayer(
                    Modifier.weight(if (inlineBrightness == null) 2f else 1f).fillMaxHeight()
                )
            }
            Row(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                val vertical = !panel.useStockMedia
                inlineBrightness?.let {
                    MatrixxBrightnessSlider(it, panel.showAuto, vertical, Modifier.weight(1f))
                }
                MatrixxVolumeSlider(panel.audio, vertical, Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun MatrixxBottomBrightness(panel: MatrixxPanel) {
    val brightness = panel.brightness ?: return
    if (!panel.brightnessAtTop) {
        MatrixxBrightnessSlider(
            brightness,
            panel.showAuto,
            vertical = false,
            modifier = Modifier.fillMaxWidth().height(52.dp),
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
    val radius = when (rememberSliderShapeMode()) {
        1 -> 48.dp
        2 -> 18.dp
        3 -> 0.dp
        else -> MatrixxControlCorner
    }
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
    Slider(
        modifier = modifier.fillMaxHeight().clip(shape).then(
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
            Box(Modifier.fillMaxSize().clip(shape).then(border).background(trackColor)) {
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
