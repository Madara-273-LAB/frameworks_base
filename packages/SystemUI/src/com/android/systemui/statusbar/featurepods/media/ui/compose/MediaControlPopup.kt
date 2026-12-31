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

package com.android.systemui.statusbar.featurepods.media.ui.compose

import android.graphics.drawable.Drawable
import android.text.format.DateUtils
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import com.android.systemui.common.shared.model.ContentDescription
import com.android.systemui.common.shared.model.Icon as UiIcon
import com.android.systemui.common.ui.compose.Icon as UiIconView
import com.android.systemui.media.controls.shared.model.MediaAction
import com.android.systemui.media.controls.ui.view.WaveformSeekBar
import com.android.systemui.res.R
import com.android.systemui.statusbar.featurepods.media.shared.model.MediaControlChipModel
import com.android.systemui.statusbar.featurepods.popups.shared.DynamicIslandFeatureSettings.POPUP_COLOR_MODE_BLUR
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandOutlineWidth
import com.android.systemui.statusbar.featurepods.popups.ui.compose.PopupSurface
import com.android.systemui.statusbar.featurepods.popups.ui.compose.islandOutline
import com.android.systemui.statusbar.featurepods.popups.ui.compose.pressScale
import com.android.systemui.statusbar.featurepods.popups.ui.compose.rememberAlbumArtAccent
import com.android.systemui.statusbar.featurepods.popups.ui.compose.rememberPopupColorMode
import kotlinx.coroutines.delay

private val MediaPopupMaxWidth = 400.dp
private val MediaPopupShape = RoundedCornerShape(30.dp)

private val ArtworkShape = RoundedCornerShape(14.dp)
private val ArtworkSize = 50.dp
private val AppBadgeSize = 20.dp
private val CardColor = Color(0xFF0C0D10)
private const val BLURRED_CARD_ALPHA = 0.62f
private const val MIN_ACCENT_LUMINANCE = 0.3f
private const val POSITION_UPDATE_MS = 50L

/** Expanded media controls of the dynamic island. */
@Composable
fun MediaControlPopup(
    model: MediaControlChipModel,
    useWaveform: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val artworkDrawable =
        remember(model.artworkIcon) { (model.artworkIcon as? UiIcon.Loaded)?.drawable }
    val artworkAccent =
        rememberAlbumArtAccent(artworkDrawable, fallback = MaterialTheme.colorScheme.primary)
    // The card is dark, so a dark cover must not make the controls disappear.
    val accent =
        if (artworkAccent.luminance() < MIN_ACCENT_LUMINANCE) lerp(artworkAccent, Color.White, 0.45f)
        else artworkAccent
    val onAccent = if (accent.luminance() > 0.4f) Color.Black else Color.White

    MediaPopupCard(artwork = artworkDrawable, accent = accent, modifier = modifier) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier =
                    Modifier.fillMaxWidth().clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = model.openApp != null,
                    ) {
                        model.openApp?.invoke()
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MediaArtwork(model = model)
                Spacer(Modifier.width(14.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = model.songName?.toString().orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        // Long titles move by, the buttons leave little room for them.
                        modifier = Modifier.basicMarquee(),
                    )
                    val subtitle =
                        model.artistName?.toString()?.takeIf { it.isNotBlank() } ?: model.appName
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = LocalContentColor.current.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                MediaActionButton(
                    action = model.previousAction,
                    iconOverrideId = R.drawable.ic_skip_previous_filled,
                    containerColor = Color.Transparent,
                    iconTint = LocalContentColor.current,
                    buttonSize = 42.dp,
                    iconSize = 26.dp,
                )
                Spacer(Modifier.width(2.dp))
                MediaActionButton(
                    action = model.playOrPause,
                    containerColor = accent,
                    iconTint = onAccent,
                    buttonSize = 44.dp,
                    iconSize = 24.dp,
                    emphasized = true,
                )
                Spacer(Modifier.width(2.dp))
                MediaActionButton(
                    action = model.nextAction,
                    iconOverrideId = R.drawable.ic_skip_next_filled,
                    containerColor = Color.Transparent,
                    iconTint = LocalContentColor.current,
                    buttonSize = 42.dp,
                    iconSize = 26.dp,
                )
            }

            if (model.durationMs > 0L) {
                MediaProgressSection(
                    positionMs = model.positionMs,
                    durationMs = model.durationMs,
                    isPlaying = model.isPlaying,
                    canBeScrubbed = model.canBeScrubbed,
                    onSeekTo = model.seekTo,
                    accent = accent,
                    useWaveform = useWaveform,
                )
            }
        }
    }
}

/** A dark card tinted by the cover, with the same outline as the island it grows out of. */
@Composable
internal fun MediaPopupCard(
    artwork: Drawable?,
    accent: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val cardAlpha =
        if (rememberPopupColorMode() == POPUP_COLOR_MODE_BLUR) BLURRED_CARD_ALPHA else 1f
    val outline =
        islandOutline(
            start = colorResource(android.R.color.system_accent1_300),
            end = colorResource(android.R.color.system_accent3_300),
        )
    PopupSurface(shape = MediaPopupShape, modifier = modifier.widthIn(max = MediaPopupMaxWidth)) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .clip(MediaPopupShape)
                        .background(CardColor.copy(alpha = cardAlpha))
                        .drawWithContent {
                            drawContent()
                            // Half of the stroke lies outside and is clipped.
                            drawOutline(
                                MediaPopupShape.createOutline(size, layoutDirection, this),
                                outline,
                                style = Stroke(2f * IslandOutlineWidth.toPx()),
                            )
                        }
            ) {
                val cover =
                    remember(artwork) {
                        // Blurred anyway, a small copy is enough.
                        artwork?.let {
                            runCatching { it.toBitmap(64, 64).asImageBitmap() }.getOrNull()
                        }
                    }
                Crossfade(
                    targetState = cover,
                    animationSpec = tween(450),
                    modifier = Modifier.matchParentSize(),
                    label = "media_popup_cover",
                ) { image ->
                    if (image != null) {
                        Image(
                            bitmap = image,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = 0.5f,
                            modifier = Modifier.fillMaxSize().blur(36.dp),
                        )
                    }
                }
                Box(
                    Modifier.matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(accent.copy(alpha = 0.10f), Color.Transparent)
                            )
                        )
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.30f),
                                    Color.Black.copy(alpha = 0.55f),
                                )
                            )
                        )
                )
                content()
            }
        }
    }
}

@Composable
private fun MediaArtwork(model: MediaControlChipModel) {
    val contentDescription = model.appName?.let { ContentDescription.Loaded(it) }
    val artwork =
        model.artworkIcon
            ?: model.appIcon
            ?: UiIcon.Resource(
                resId = com.android.internal.R.drawable.ic_audio_media,
                contentDescription = contentDescription,
            )
    Box {
        Box(
            modifier =
                Modifier.size(ArtworkSize)
                    .clip(ArtworkShape)
                    .background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            UiIconView(
                icon = artwork,
                modifier = Modifier.size(ArtworkSize),
                tint = Color.Unspecified,
            )
        }
        // Tells which app plays without another line of text.
        val appIcon = model.appIcon
        if (appIcon != null && model.artworkIcon != null) {
            Box(
                modifier =
                    Modifier.align(Alignment.BottomEnd)
                        .offset(x = 5.dp, y = 5.dp)
                        .size(AppBadgeSize)
                        .clip(CircleShape)
                        .background(CardColor),
                contentAlignment = Alignment.Center,
            ) {
                UiIconView(
                    icon = appIcon,
                    modifier = Modifier.size(AppBadgeSize - 5.dp).clip(CircleShape),
                    tint = Color.Unspecified,
                )
            }
        }
    }
}

@Composable
private fun MediaProgressSection(
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    canBeScrubbed: Boolean,
    onSeekTo: ((Long) -> Unit)?,
    accent: Color,
    useWaveform: Boolean = false,
) {
    var isScrubbing by remember { mutableStateOf(false) }
    var displayedPositionMs by remember {
        mutableLongStateOf(positionMs.coerceIn(0L, durationMs))
    }
    val currentSeekAction by rememberUpdatedState(onSeekTo)

    LaunchedEffect(positionMs, durationMs, isPlaying, isScrubbing) {
        if (isScrubbing) return@LaunchedEffect
        val startPositionMs = positionMs.coerceIn(0L, durationMs)
        displayedPositionMs = startPositionMs
        if (!isPlaying) return@LaunchedEffect

        val startMs = System.currentTimeMillis()
        while (displayedPositionMs < durationMs) {
            delay(POSITION_UPDATE_MS)
            displayedPositionMs =
                (startPositionMs + System.currentTimeMillis() - startMs).coerceIn(0L, durationMs)
        }
    }

    var widthPx by remember { mutableIntStateOf(0) }
    fun scrubTo(x: Float) {
        val fraction = (x / widthPx.coerceAtLeast(1)).coerceIn(0f, 1f)
        displayedPositionMs = (fraction * durationMs).toLong()
    }
    val gestureModifier =
        Modifier.onSizeChanged { widthPx = it.width }
            .semantics {
                progressBarRangeInfo =
                    ProgressBarRangeInfo(
                        (displayedPositionMs.toFloat() / durationMs).coerceIn(0f, 1f),
                        0f..1f,
                    )
                if (canBeScrubbed) {
                    setProgress { fraction ->
                        currentSeekAction?.invoke((fraction.coerceIn(0f, 1f) * durationMs).toLong())
                        true
                    }
                }
            }
            .pointerInput(canBeScrubbed, durationMs) {
                if (!canBeScrubbed) return@pointerInput
                detectTapGestures { offset ->
                    scrubTo(offset.x)
                    currentSeekAction?.invoke(displayedPositionMs)
                }
            }
            .pointerInput(canBeScrubbed, durationMs) {
                if (!canBeScrubbed) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isScrubbing = true
                        scrubTo(offset.x)
                    },
                    onDragEnd = {
                        currentSeekAction?.invoke(displayedPositionMs)
                        isScrubbing = false
                    },
                    onDragCancel = { isScrubbing = false },
                    onHorizontalDrag = { change, _ ->
                        scrubTo(change.position.x)
                        change.consume()
                    },
                )
            }

    val elapsed by
        remember(durationMs) { derivedStateOf { formatElapsedTime(displayedPositionMs) } }
    // Digits of the same width, so the time does not twitch.
    val timeStyle = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
    val timeColor = LocalContentColor.current.copy(alpha = 0.6f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = elapsed, style = timeStyle, color = timeColor)
        if (useWaveform) {
            val accentArgb = accent.toArgb()
            AndroidView(
                modifier = Modifier.weight(1f).height(24.dp).then(gestureModifier),
                factory = { context ->
                    WaveformSeekBar(context).apply {
                        max = 10_000
                        followsMediaColors = false
                        isEnabled = false
                    }
                },
                update = { bar ->
                    bar.setWaveformColor(accentArgb)
                    bar.setThumbColor(accentArgb)
                    val target =
                        ((displayedPositionMs.toFloat() / durationMs) * 10_000f)
                            .toInt()
                            .coerceIn(0, 10_000)
                    if (bar.progress != target) bar.progress = target
                    when {
                        isPlaying && !bar.isPlaying -> bar.startWaveAnimation()
                        !isPlaying && bar.isPlaying -> bar.stopWaveAnimation()
                    }
                },
            )
        } else {
            val barHeight by
                animateDpAsState(
                    targetValue = if (isScrubbing) 8.dp else 4.dp,
                    label = "media_popup_progress_height",
                )
            // Taller than the line, so a finger can catch it.
            Canvas(modifier = Modifier.weight(1f).height(24.dp).then(gestureModifier)) {
                val thickness = barHeight.toPx()
                val top = (size.height - thickness) / 2f
                val radius = CornerRadius(thickness / 2f)
                val fraction = (displayedPositionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.18f),
                    topLeft = Offset(0f, top),
                    size = Size(size.width, thickness),
                    cornerRadius = radius,
                )
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(0f, top),
                    size = Size((size.width * fraction).coerceAtLeast(thickness), thickness),
                    cornerRadius = radius,
                )
            }
        }
        Text(text = formatElapsedTime(durationMs), style = timeStyle, color = timeColor)
    }
}

@Composable
private fun MediaActionButton(
    action: MediaAction?,
    containerColor: Color,
    iconTint: Color,
    buttonSize: Dp = 54.dp,
    iconSize: Dp = 22.dp,
    emphasized: Boolean = false,
    iconOverrideId: Int? = null,
) {
    if (action == null || (action.icon == null && iconOverrideId == null)) {
        Spacer(modifier = Modifier.size(buttonSize))
        return
    }

    val haptics = LocalHapticFeedback.current
    val contentDescription =
        action.contentDescription?.toString()?.let { ContentDescription.Loaded(it) }
    Box(
        modifier =
            Modifier.pressScale(enabled = action.action != null) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    action.action?.run()
                }
                .size(buttonSize)
                .clip(CircleShape)
                .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        val actualIcon = if (iconOverrideId != null) {
            UiIcon.Resource(iconOverrideId, contentDescription)
        } else {
            action.icon?.let { UiIcon.Loaded(it, contentDescription) }
        }
        if (actualIcon != null) {
            UiIconView(
                icon = actualIcon,
                modifier = Modifier.size(iconSize).padding(start = if (emphasized) 1.dp else 0.dp),
                tint = iconTint,
            )
        }
    }
}

private fun formatElapsedTime(milliseconds: Long): String {
    return DateUtils.formatElapsedTime(milliseconds / DateUtils.SECOND_IN_MILLIS)
}
