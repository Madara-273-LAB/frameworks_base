/*
 * SPDX-FileCopyrightText: 2026 Project Matrixx
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.panels.ui.compose

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.systemui.Dependency
import com.android.systemui.media.controls.shared.model.MediaData
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CustomColorScheme
import com.android.systemui.qs.panels.ui.compose.infinitegrid.qsTileBorder
import com.android.systemui.res.R
import kotlin.math.abs
import kotlinx.coroutines.delay

internal const val MATRIXX_MEDIA_STYLE_COVER = 0
internal const val MATRIXX_MEDIA_STYLE_TILE = 1

private val CardShape = RoundedCornerShape(24.dp)

/** What the card shows: the open session, or the track that was played last. */
private class CardContent(
    val title: String?,
    val artist: String?,
    val cover: Bitmap?,
    val packageName: String?,
    val idle: Boolean,
    val progress: Float?,
) {
    /** Nothing plays and no track is remembered. */
    val empty: Boolean
        get() = idle && title == null
}

/** Colors of the content on top of the card. */
private class CardColors(val content: Color, val button: Color, val onButton: Color, val chip: Color)

@Composable
internal fun MatrixxMediaCard(
    state: MediaState,
    resume: MediaData?,
    panel: MatrixxPanel,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val artwork = LocalQsMediaArtwork.current
    val controller = state.controller
    var isInViewport by remember { mutableStateOf(false) }

    val idle = !state.hasMedia
    val resumeCover by produceState<Bitmap?>(null, resume?.artwork, artwork) {
        value = resume?.artwork?.let { artwork?.loadCover(it, context) }
    }
    val livePosition = rememberProgress(state, panel.isMediaVisible && isInViewport)
    val remembered = artwork?.retainedCover
    val card = when {
        !idle -> CardContent(
            title = state.title ?: stringResource(R.string.controls_media_title),
            artist = state.artist,
            cover = state.albumArt,
            packageName = controller?.packageName,
            idle = false,
            progress = livePosition,
        )
        resume != null -> CardContent(
            title = resume.song?.toString()?.takeUnless { it.isBlank() } ?: resume.app,
            artist = resume.artist?.toString(),
            cover = resumeCover,
            packageName = resume.packageName,
            idle = true,
            progress = resume.resumeProgress?.toFloat()?.coerceIn(0f, 1f),
        )
        else -> CardContent(
            title = remembered?.first?.title,
            artist = remembered?.first?.artist,
            cover = remembered?.second?.takeIf { remembered.first.title != null },
            packageName = null,
            idle = true,
            progress = null,
        )
    }

    val enabled = !panel.isPreview
    val onPlay: () -> Unit = {
        when {
            !idle -> if (state.isPlaying) {
                controller?.transportControls?.pause()
            } else {
                controller?.transportControls?.play()
            }
            resume?.resumeAction != null -> resume.resumeAction?.run()
            card.empty -> openPlayer(context, controller, null)
            else -> resumePlayback(context, controller)
        }
    }
    val onOutput: () -> Unit = {
        if (idle || controller == null) {
            panel.mediaOutput.createAndShowForSystemRouting()
        } else {
            panel.mediaOutput.createAndShow(
                packageName = controller.packageName,
                aboveStatusBar = false,
                token = controller.sessionToken,
            )
        }
    }

    Box(
        modifier = modifier
            .onVisibilityChanged(minDurationMs = 100, minFractionVisible = 0.5f) {
                isInViewport = it
            }
            .clip(CardShape)
            .qsTileBorder(
                surface = CustomColorScheme.current.qsTileColor,
                content = MaterialTheme.colorScheme.onSurface,
                shape = CardShape,
            )
            .clickable(enabled = enabled) { openPlayer(context, controller, card.packageName) },
    ) {
        if (panel.mediaStyle == MATRIXX_MEDIA_STYLE_TILE) {
            TileCard(state, card, enabled, onPlay, onOutput)
        } else {
            CoverCard(state, card, enabled, onPlay, onOutput)
        }
    }
}

/** The cover fills the card, the progress runs around the play button. */
@Composable
private fun CoverCard(
    state: MediaState,
    card: CardContent,
    enabled: Boolean,
    onPlay: () -> Unit,
    onOutput: () -> Unit,
) {
    val colors = if (card.cover != null) coverColors() else themeColors()
    Box(Modifier.fillMaxSize()) {
        if (card.cover != null) {
            CoverImage(card.cover, dimmed = card.idle, Modifier.matchParentSize())
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.22f),
                        0.3f to Color.Black.copy(alpha = 0.04f),
                        0.62f to Color.Black.copy(alpha = 0.64f),
                        1f to Color.Black.copy(alpha = 0.86f),
                    )
                )
            )
        } else {
            WaveBackground(card.idle, Modifier.matchParentSize())
        }
        AppBadge(
            card.packageName, 24.dp,
            Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 12.dp),
        )
        OutputButton(colors, enabled, onOutput, Modifier.align(Alignment.TopEnd))
        if (card.idle) {
            Row(
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .padding(start = 14.dp, end = 10.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    if (!card.empty) {
                        CardLabel(stringResource(R.string.qs_matrixx_last_played), colors.content)
                    }
                    TrackText(card, colors.content, hint = true)
                }
                Spacer(Modifier.width(8.dp))
                PlayButton(false, colors, card.progress, enabled, onPlay)
            }
        } else {
            Column(
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                TrackText(card, colors.content, Modifier.padding(horizontal = 14.dp))
                Spacer(Modifier.height(4.dp))
                Transport(state, colors, enabled) { canPlay ->
                    PlayButton(state.isPlaying, colors, card.progress, canPlay, onPlay)
                }
            }
        }
    }
}

/** A calm tile in the color of the cover. */
@Composable
private fun TileCard(
    state: MediaState,
    card: CardContent,
    enabled: Boolean,
    onPlay: () -> Unit,
    onOutput: () -> Unit,
) {
    val artwork = LocalQsMediaArtwork.current
    val tint by produceState<Color?>(null, card.cover, artwork) {
        value = card.cover?.let { artwork?.loadTint(it) }?.let { Color(it) }
    }
    val tinted = tint?.takeIf { card.cover != null }
    val colors = if (tinted != null) coverColors() else themeColors()
    Box(Modifier.fillMaxSize()) {
        if (tinted != null) {
            val shade = if (card.idle) 0.45f else 0.28f
            Box(
                Modifier.matchParentSize().background(tinted).background(
                    Brush.linearGradient(
                        listOf(
                            Color.Black.copy(alpha = shade - 0.2f),
                            Color.Black.copy(alpha = shade + 0.25f),
                        )
                    )
                )
            )
        } else {
            ThemeBackground(Modifier.matchParentSize())
        }
        Column(Modifier.fillMaxSize().padding(top = 10.dp)) {
            Box(Modifier.padding(start = 12.dp).size(44.dp)) {
                if (card.cover != null) {
                    CoverImage(
                        card.cover, dimmed = false,
                        Modifier.matchParentSize().clip(RoundedCornerShape(12.dp)),
                    )
                } else {
                    Box(
                        Modifier.matchParentSize().clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        SoundWave(MaterialTheme.colorScheme.primary, Modifier.size(26.dp), 2.5.dp)
                    }
                }
                AppBadge(
                    card.packageName, 18.dp,
                    Modifier.align(Alignment.BottomEnd).offset(x = 5.dp, y = 5.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                TrackText(card, colors.content)
            }
            if (card.idle) {
                ResumeButton(card, colors, enabled, onPlay)
            } else {
                card.progress?.let { ProgressLine(it, colors.content) }
                Transport(state, colors, enabled) { canPlay ->
                    TapTarget(canPlay, onPlay) {
                        Icon(
                            playIcon(state.isPlaying), playDescription(state.isPlaying),
                            Modifier.size(30.dp), tint = colors.content,
                        )
                    }
                }
            }
        }
        OutputButton(colors, enabled, onOutput, Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun coverColors() = CardColors(
    content = Color.White,
    button = Color.White.copy(alpha = 0.92f),
    onButton = Color.Black.copy(alpha = 0.86f),
    chip = Color.Black.copy(alpha = 0.36f),
)

@Composable
private fun themeColors(): CardColors {
    val colors = MaterialTheme.colorScheme
    return CardColors(
        content = colors.onSurface,
        button = colors.primary,
        onButton = colors.onPrimary,
        chip = colors.onSurface.copy(alpha = 0.12f),
    )
}

@Composable
private fun CoverImage(cover: Bitmap, dimmed: Boolean, modifier: Modifier) {
    val filter = remember(dimmed) {
        if (!dimmed) return@remember null
        val matrix = ColorMatrix().apply { setToSaturation(0.55f) }
        for (row in 0..2) for (column in 0..2) matrix[row, column] *= 0.82f
        ColorFilter.colorMatrix(matrix)
    }
    Image(
        painter = remember(cover) { BitmapPainter(cover.asImageBitmap()) },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        colorFilter = filter,
        modifier = modifier,
    )
}

@Composable
private fun ThemeBackground(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.background(CustomColorScheme.current.qsTileColor).background(
            Brush.linearGradient(
                listOf(colors.primary.copy(alpha = 0.32f), colors.primary.copy(alpha = 0.06f))
            )
        )
    )
}

/** For a track without a cover: the theme color with a calm sound wave above the text. */
@Composable
private fun WaveBackground(idle: Boolean, modifier: Modifier) {
    Box(modifier) {
        ThemeBackground(Modifier.matchParentSize())
        // Keeps clear of the badge and the output button, and of the text below.
        Box(
            Modifier.matchParentSize()
                .padding(start = 48.dp, end = 48.dp, top = 14.dp, bottom = if (idle) 66.dp else 98.dp),
            contentAlignment = Alignment.Center,
        ) {
            SoundWave(
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                Modifier.fillMaxWidth().height(56.dp),
            )
        }
    }
}

private val WaveHeights = floatArrayOf(1f, 0.56f, 0.8f, 0.4f, 0.62f, 0.3f, 0.44f, 0.2f, 0.28f)

/** Even bars, mirrored around the middle and fading out to both sides. */
@Composable
internal fun SoundWave(color: Color, modifier: Modifier, bar: Dp = 4.dp) {
    Canvas(modifier) {
        val width = bar.toPx()
        val step = width * 2
        val side = ((size.width - width) / 2 / step).toInt().coerceIn(0, WaveHeights.lastIndex)
        for (i in -side..side) {
            val distance = abs(i)
            val height = (size.height * WaveHeights[distance]).coerceAtLeast(width)
            drawRoundRect(
                color = color.copy(alpha = color.alpha * (1f - 0.7f * distance / (side + 1))),
                topLeft = Offset(center.x + i * step - width / 2, center.y - height / 2),
                size = Size(width, height),
                cornerRadius = CornerRadius(width / 2),
            )
        }
    }
}

@Composable
private fun TrackText(
    card: CardContent, color: Color, modifier: Modifier = Modifier, hint: Boolean = false,
) {
    Column(modifier) {
        Text(
            text = card.title ?: stringResource(R.string.qs_matrixx_no_media),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = if (card.empty) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
        val second = card.artist?.takeUnless { it.isBlank() }
            ?: if (hint && card.empty) stringResource(R.string.qs_matrixx_open_player) else null
        if (second != null) CardLabel(second, color)
    }
}

@Composable
private fun CardLabel(text: String, color: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = color.copy(alpha = 0.78f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun AppBadge(packageName: String?, size: Dp, modifier: Modifier) {
    val context = LocalContext.current
    val artwork = LocalQsMediaArtwork.current
    val icon by produceState<Bitmap?>(null, packageName, artwork) {
        value = packageName?.let { artwork?.loadAppIcon(it, context) }
    }
    icon?.let {
        Image(
            painter = remember(it) { BitmapPainter(it.asImageBitmap()) },
            contentDescription = null,
            modifier = modifier.size(size).clip(CircleShape),
        )
    }
}

@Composable
private fun OutputButton(
    colors: CardColors, enabled: Boolean, onClick: () -> Unit, modifier: Modifier,
) {
    TapTarget(enabled, onClick, modifier.padding(2.dp)) {
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(colors.chip),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Headset, stringResource(R.string.quick_settings_media_device_label),
                Modifier.size(16.dp), tint = colors.content,
            )
        }
    }
}

@Composable
private fun TapTarget(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier.size(44.dp).clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled || LocalMatrixxPanel.current?.isPreview == true) 1f else 0.38f),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun PlayButton(
    playing: Boolean, colors: CardColors, progress: Float?, enabled: Boolean, onClick: () -> Unit,
) {
    val track = colors.content.copy(alpha = 0.24f)
    val ring = colors.content
    TapTarget(
        enabled, onClick,
        Modifier.drawBehind {
            if (progress == null) return@drawBehind
            val width = 3.dp.toPx()
            val topLeft = Offset(width / 2, width / 2)
            val arc = Size(size.width - width, size.height - width)
            val stroke = Stroke(width, cap = StrokeCap.Round)
            drawArc(track, 0f, 360f, false, topLeft, arc, style = stroke)
            drawArc(ring, -90f, 360f * progress, false, topLeft, arc, style = stroke)
        },
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(colors.button),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                playIcon(playing), playDescription(playing),
                Modifier.size(22.dp), tint = colors.onButton,
            )
        }
    }
}

@Composable
private fun ResumeButton(
    card: CardContent, colors: CardColors, enabled: Boolean, onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
            .height(36.dp).clip(CircleShape).background(colors.button)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp), tint = colors.onButton)
        Spacer(Modifier.width(4.dp))
        Text(
            text = stringResource(
                if (card.empty) R.string.qs_matrixx_open_player else R.string.qs_matrixx_resume
            ),
            style = MaterialTheme.typography.labelLarge,
            color = colors.onButton,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProgressLine(progress: Float, color: Color) {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(3.dp).drawBehind {
            val y = size.height / 2
            val start = Offset(y, y)
            val length = size.width - size.height
            drawLine(
                color.copy(alpha = 0.24f), start, Offset(y + length, y), size.height, StrokeCap.Round
            )
            drawLine(color, start, Offset(y + length * progress, y), size.height, StrokeCap.Round)
        }
    )
}

@Composable
private fun Transport(
    state: MediaState,
    colors: CardColors,
    enabled: Boolean,
    play: @Composable (Boolean) -> Unit,
) {
    val controls = state.controller?.transportControls
    val actions = state.playbackActions
    val playAction = if (state.isPlaying) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkipButton(
            Icons.Filled.SkipPrevious, R.string.controls_media_button_prev, colors,
            enabled && actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L,
        ) { controls?.skipToPrevious() }
        play(enabled && actions and (playAction or PlaybackState.ACTION_PLAY_PAUSE) != 0L)
        SkipButton(
            Icons.Filled.SkipNext, R.string.controls_media_button_next, colors,
            enabled && actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L,
        ) { controls?.skipToNext() }
    }
}

@Composable
private fun SkipButton(
    icon: ImageVector, label: Int, colors: CardColors, enabled: Boolean, onClick: () -> Unit,
) {
    TapTarget(enabled, onClick) {
        Icon(icon, stringResource(label), Modifier.size(24.dp), tint = colors.content)
    }
}

private fun playIcon(playing: Boolean) =
    if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow

@Composable
private fun playDescription(playing: Boolean) = stringResource(
    if (playing) R.string.controls_media_button_pause else R.string.controls_media_button_play
)

/** Position in the track from 0 to 1, or null when the player does not tell its length. */
@Composable
private fun rememberProgress(state: MediaState, visible: Boolean): Float? {
    val playback = state.playback
    val duration = state.duration
    val progress by produceState(positionOf(playback, duration), playback, duration, visible) {
        value = positionOf(playback, duration)
        while (visible && playback?.state == PlaybackState.STATE_PLAYING && duration > 0) {
            delay(1_000)
            value = positionOf(playback, duration)
        }
    }
    return progress
}

private fun positionOf(playback: PlaybackState?, duration: Long): Float? {
    if (playback == null || duration <= 0 || playback.position < 0) return null
    var position = playback.position
    if (playback.state == PlaybackState.STATE_PLAYING && playback.lastPositionUpdateTime > 0) {
        val elapsed = SystemClock.elapsedRealtime() - playback.lastPositionUpdateTime
        position += (elapsed * playback.playbackSpeed).toLong()
    }
    return (position.toFloat() / duration).coerceIn(0f, 1f)
}

/** Opens the player of the session, or the player used last when nothing is playing. */
private fun openPlayer(context: Context, controller: MediaController?, packageName: String?) {
    val starter = Dependency.get(ActivityStarter::class.java)
    controller?.sessionActivity?.let {
        starter.postStartActivityDismissingKeyguard(it)
        return
    }
    val pm = context.packageManager
    val lastPlayer = Settings.System.getString(
        context.contentResolver, LAST_PLAYER_SETTING
    )
    val intent = listOfNotNull(controller?.packageName, packageName, lastPlayer, DEFAULT_PLAYER)
        .firstNotNullOfOrNull { pm.getLaunchIntentForPackage(it) }
        ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    starter.postStartActivityDismissingKeyguard(intent, 0)
}

/** Resumes the open session, or lets the system wake the player used last. */
private fun resumePlayback(context: Context, controller: MediaController?) {
    if (controller != null) {
        controller.transportControls.play()
        return
    }
    val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY))
}

private const val LAST_PLAYER_SETTING = "media_session_last_package_name"
private const val DEFAULT_PLAYER = "org.lineageos.twelve"
