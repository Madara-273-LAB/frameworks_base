/*
 * Copyright (C) 2026 MistOS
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
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon as ArtworkIcon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.util.Log
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.core.graphics.drawable.toBitmapOrNull
import com.android.systemui.Dependency
import com.android.systemui.graphics.ImageLoader
import com.android.systemui.media.controls.domain.pipeline.MediaDataManager
import com.android.systemui.media.controls.shared.model.MediaData
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CustomColorScheme
import com.android.systemui.qs.panels.ui.compose.infinitegrid.qsTileBorder
import com.android.systemui.res.R
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal val LocalQsMediaArtwork = staticCompositionLocalOf<QsMediaArtwork?> { null }

internal class QsMediaArtwork(
    val mediaDataManager: MediaDataManager,
    private val imageLoader: ImageLoader,
    private val backgroundDispatcher: CoroutineDispatcher,
) {
    // Keep the most recent cover when the quick settings content leaves composition.
    var retainedCover: Pair<QsMediaTrack, Bitmap>? = null

    suspend fun loadCover(icon: ArtworkIcon, context: Context): Bitmap? =
        withContext(backgroundDispatcher) {
            try {
                val drawable = imageLoader.loadDrawableSync(
                    icon, context, maxWidth = MAX_COVER_SIZE, maxHeight = MAX_COVER_SIZE,
                ) ?: return@withContext null
                val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: MAX_COVER_SIZE
                val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: MAX_COVER_SIZE
                val scale = minOf(1f, MAX_COVER_SIZE.toFloat() / maxOf(width, height))
                drawable.toBitmapOrNull(
                    (width * scale).roundToInt().coerceAtLeast(1),
                    (height * scale).roundToInt().coerceAtLeast(1),
                )?.takeUnless { it.isRecycled }
            } catch (e: RuntimeException) {
                Log.w(TAG, "Unable to load media artwork", e)
                null
            }
        }

    private companion object {
        const val TAG = "QsMediaArtwork"
        const val MAX_COVER_SIZE = 512
    }
}

internal data class QsMediaTrack(
    val session: MediaSession.Token,
    val mediaId: String?,
    val queueId: Long?,
    val title: String?,
    val artist: String?,
    val album: String?,
) {
    fun sameTrack(other: QsMediaTrack): Boolean =
        session == other.session &&
            matchesKnownValue(mediaId, other.mediaId) &&
            matchesKnownValue(queueId, other.queueId) &&
            matchesKnownValue(title, other.title) &&
            matchesKnownValue(artist, other.artist) &&
            matchesKnownValue(album, other.album)

    fun fillMissing(previous: QsMediaTrack?): QsMediaTrack {
        if (previous == null || !sameTrack(previous)) return this
        return copy(
            mediaId = mediaId ?: previous.mediaId,
            queueId = queueId ?: previous.queueId,
            title = title ?: previous.title,
            artist = artist ?: previous.artist,
            album = album ?: previous.album,
        )
    }

    private fun <T> matchesKnownValue(value: T?, other: T?): Boolean =
        value == null || other == null || value == other
}

/** Data holder for the current media playback state. */
private data class MediaState(
    val title: String? = null,
    val artist: String? = null,
    val albumArt: Bitmap? = null,
    val isPlaying: Boolean = false,
    val hasPlayback: Boolean = false,
    val playbackActions: Long = 0L,
    val controller: MediaController? = null,
    val track: QsMediaTrack? = null,
    val displayTitle: String? = null,
    val notificationArtwork: ArtworkIcon? = null,
    val displayIcon: Bitmap? = null,
) {
    val hasMedia: Boolean
        get() = hasPlayback || title != null || albumArt != null ||
            track?.mediaId != null || track?.queueId != null
}

@Composable
fun IosMusicPlayer(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val artwork = LocalQsMediaArtwork.current
    val sessionManager = remember(context) {
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    }

    var mediaState by remember { mutableStateOf(MediaState()) }

    DisposableEffect(sessionManager, artwork) {
        var controllerCallback: MediaController.Callback? = null
        var currentController: MediaController? = null

        val logic = object {
            fun attachCallback(ctrl: MediaController?) {
                if (currentController?.sessionToken == ctrl?.sessionToken) return
                controllerCallback?.let { cb -> currentController?.unregisterCallback(cb) }
                currentController = ctrl
                controllerCallback = null
                if (ctrl == null) return
                val cb = object : MediaController.Callback() {
                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        if (currentController === ctrl) updateSession(ctrl, metadata)
                    }
                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        refreshActiveSessions()
                    }
                    override fun onSessionDestroyed() {
                        refreshActiveSessions()
                    }
                }
                ctrl.registerCallback(cb)
                controllerCallback = cb
            }

            fun refreshNotificationArtwork() {
                val track = mediaState.track ?: return
                if (mediaState.albumArt != null) return
                mediaState = mediaState.copy(
                    notificationArtwork = notificationArtwork(track, mediaState.displayTitle)
                )
            }

            fun notificationArtwork(track: QsMediaTrack, displayTitle: String?): ArtworkIcon? =
                artwork?.mediaDataManager?.getCurrentUserMediaEntries()?.firstOrNull { entry ->
                    val song = entry.song?.toString()
                    entry.token == track.session && entry.artwork != null &&
                        (track.title == null || track.title == song ||
                            (displayTitle != null && displayTitle == song)) &&
                        (track.artist == null || entry.artist.isNullOrBlank() ||
                            track.artist == entry.artist.toString())
                }?.artwork

            fun refreshActiveSessions() {
                val sessions = try {
                    sessionManager?.getActiveSessions(null) ?: emptyList()
                } catch (_: Exception) { emptyList() }

                val active = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                    ?: sessions.firstOrNull { ctrl ->
                        when (ctrl.playbackState?.state) {
                            PlaybackState.STATE_PAUSED, PlaybackState.STATE_FAST_FORWARDING,
                            PlaybackState.STATE_REWINDING, PlaybackState.STATE_BUFFERING -> true
                            else -> false
                        }
                    } ?: sessions.firstOrNull()

                attachCallback(active)

                if (active == null) {
                    mediaState = MediaState()
                    return
                }

                val controller = currentController ?: return
                updateSession(controller, controller.metadata)
            }

            fun updateSession(active: MediaController, meta: MediaMetadata?) {
                val playback = active.playbackState
                val displayTitle = meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                    ?.takeUnless { it.isBlank() }
                val track = QsMediaTrack(
                    session = active.sessionToken,
                    mediaId = meta?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID),
                    queueId = playback?.activeQueueItemId?.takeUnless {
                        it == MediaSession.QueueItem.UNKNOWN_ID.toLong()
                    },
                    title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                        ?.takeUnless { it.isBlank() } ?: displayTitle,
                    artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                        ?.takeUnless { it.isBlank() }
                        ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                    album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM),
                ).fillMissing(mediaState.track ?: artwork?.retainedCover?.first)
                val embeddedCover = (meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART))?.takeUnless { it.isRecycled }
                mediaState = MediaState(
                    title = track.title,
                    artist = track.artist,
                    albumArt = embeddedCover,
                    isPlaying = playback?.state == PlaybackState.STATE_PLAYING,
                    hasPlayback = playback?.let {
                        it.isActive || (it.state == PlaybackState.STATE_PAUSED && it.position > 0)
                    } ?: false,
                    playbackActions = playback?.actions ?: 0L,
                    controller = active,
                    track = track,
                    displayTitle = displayTitle,
                    notificationArtwork =
                        if (embeddedCover == null) notificationArtwork(track, displayTitle) else null,
                    displayIcon = meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                        ?.takeUnless { it.isRecycled },
                )
            }
        }

        val mediaListener = object : MediaDataManager.Listener {
            override fun onMediaDataLoaded(
                key: String, oldKey: String?, data: MediaData, immediately: Boolean,
            ) {
                if (data.token == mediaState.track?.session) logic.refreshNotificationArtwork()
            }

            override fun onMediaDataRemoved(key: String, userInitiated: Boolean) =
                logic.refreshNotificationArtwork()
        }
        artwork?.mediaDataManager?.addListener(mediaListener)
        logic.refreshActiveSessions()

        val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener {
            logic.refreshActiveSessions()
        }
        try {
            sessionManager?.addOnActiveSessionsChangedListener(sessionListener, null)
        } catch (_: Exception) {}

        onDispose {
            artwork?.mediaDataManager?.removeListener(mediaListener)
            try {
                sessionManager?.removeOnActiveSessionsChangedListener(sessionListener)
            } catch (_: Exception) {}
            controllerCallback?.let { cb -> currentController?.unregisterCallback(cb) }
        }
    }

    val track = mediaState.track
    val embeddedCover = mediaState.albumArt
    val notificationIcon = mediaState.notificationArtwork.takeIf { embeddedCover == null }
    var notificationCover by remember(track, notificationIcon) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(track, notificationIcon, artwork, context) {
        if (artwork != null && notificationIcon != null) {
            notificationCover = artwork.loadCover(notificationIcon, context)
        }
    }
    val cover = embeddedCover ?: notificationCover
    val retained = artwork?.retainedCover?.takeIf { track != null && track.sameTrack(it.first) }
    if (artwork != null && cover != null && track != null &&
        (retained?.first != track || retained?.second !== cover)
    ) {
        SideEffect { artwork.retainedCover = track to cover }
    }
    val playerState = mediaState.copy(albumArt = cover ?: retained?.second ?: mediaState.displayIcon)
    val panel = LocalMatrixxPanel.current
    if (panel != null) {
        MatrixxMediaCard(playerState, panel, modifier)
    } else {
        IosMusicPlayerContent(mediaState = playerState, modifier = modifier)
    }
}

@Composable
private fun MatrixxMediaCard(state: MediaState, panel: MatrixxPanel, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val controller = state.controller
    val idle = !state.hasMedia
    val context = LocalContext.current
    var isInViewport by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .onVisibilityChanged(minDurationMs = 100, minFractionVisible = 0.5f) {
                isInViewport = it
            }
            .clip(RoundedCornerShape(24.dp))
            .qsTileBorder(
                surface = CustomColorScheme.current.qsTileColor,
                content = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(24.dp),
            )
            .clickable(enabled = !panel.isPreview) { openPlayer(context, controller) },
    ) {
        MatrixxMediaArtwork(
            cover = state.albumArt,
            idle = idle,
            playing = state.isPlaying,
            animate = panel.isMediaVisible && isInViewport && !panel.isPreview,
            surface = CustomColorScheme.current.qsTileColor,
            modifier = Modifier.matchParentSize(),
        )
        Column(
            modifier = Modifier.fillMaxSize().padding(bottom = 4.dp),
        ) {
            FilledTonalIconButton(
                modifier = Modifier.align(Alignment.End).padding(top = 2.dp, end = 2.dp),
                enabled = !panel.isPreview,
                onClick = {
                    if (idle || controller == null) {
                        panel.mediaOutput.createAndShowForSystemRouting()
                    } else {
                        panel.mediaOutput.createAndShow(
                            packageName = controller.packageName,
                            aboveStatusBar = false,
                            token = controller.sessionToken,
                        )
                    }
                },
            ) {
                Icon(
                    Icons.Filled.Headset,
                    stringResource(R.string.quick_settings_media_device_label),
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f)
                    .padding(horizontal = dimensionResource(R.dimen.qs_media_padding)),
                verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = if (idle) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                Text(
                    text = state.title ?: stringResource(
                        if (idle) R.string.qs_matrixx_no_media else R.string.controls_media_title
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!panel.compactMedia && !state.artist.isNullOrBlank()) {
                    Text(
                        text = state.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (idle) {
                MatrixxResumeButton(controller, enabled = !panel.isPreview)
            } else {
                MatrixxTransportControls(state, enabled = !panel.isPreview)
            }
        }
    }
}

/** Opens the player of the session, or the player used last when nothing is playing. */
private fun openPlayer(context: Context, controller: MediaController?) {
    val starter = Dependency.get(ActivityStarter::class.java)
    controller?.sessionActivity?.let {
        starter.postStartActivityDismissingKeyguard(it)
        return
    }
    val pm = context.packageManager
    val lastPlayer = Settings.System.getString(
        context.contentResolver, LAST_PLAYER_SETTING
    )
    val intent = listOfNotNull(controller?.packageName, lastPlayer, DEFAULT_PLAYER)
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

@Composable
private fun MatrixxResumeButton(controller: MediaController?, enabled: Boolean) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        FilledIconButton(
            onClick = { resumePlayback(context, controller) },
            enabled = enabled,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
            ),
        ) {
            Icon(Icons.Filled.PlayArrow, stringResource(R.string.controls_media_button_play))
        }
    }
}

@Composable
private fun MatrixxTransportControls(state: MediaState, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val controls = state.controller?.transportControls
    val actions = state.playbackActions
    val playAction = if (state.isPlaying) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
    val skipColors = IconButtonDefaults.iconButtonColors(
        contentColor = colors.onSurface,
        disabledContentColor = colors.onSurface.copy(alpha = 0.38f),
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = { controls?.skipToPrevious() },
            enabled = enabled && actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L,
            colors = skipColors,
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Filled.SkipPrevious, stringResource(R.string.controls_media_button_prev))
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            FilledIconButton(
                onClick = {
                    if (state.isPlaying) controls?.pause() else controls?.play()
                },
                enabled = enabled && actions and (playAction or PlaybackState.ACTION_PLAY_PAUSE) != 0L,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ),
            ) {
                Icon(
                    if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    stringResource(
                        if (state.isPlaying) R.string.controls_media_button_pause
                        else R.string.controls_media_button_play
                    ),
                )
            }
        }
        IconButton(
            onClick = { controls?.skipToNext() },
            enabled = enabled && actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L,
            colors = skipColors,
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Filled.SkipNext, stringResource(R.string.controls_media_button_next))
        }
    }
}

@Composable
private fun IosMusicPlayerContent(mediaState: MediaState, modifier: Modifier = Modifier) {
    val trackBg = Color.White.copy(alpha = 0.14f)
    val context = LocalContext.current

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var deviceType by remember { mutableStateOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) }
    DisposableEffect(audioManager) {
        fun updateDevice() {
            val outputs = try { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } catch (_: Exception) { emptyArray() }
            val hasBluetooth = outputs.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            val hasWired = outputs.any { it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
            deviceType = when {
                hasBluetooth -> AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                hasWired -> AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                else -> AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            }
        }
        updateDevice()
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = updateDevice()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = updateDevice()
        }
        audioManager.registerAudioDeviceCallback(cb, null)
        onDispose { audioManager.unregisterAudioDeviceCallback(cb) }
    }

    val deviceIcon = when(deviceType) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> Icons.Filled.Bluetooth
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> Icons.Filled.Headset
        else -> Icons.Filled.Smartphone
    }

    val infiniteTransition = rememberInfiniteTransition(label = "audio_pulse")
    val alphaAnim by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "audio_pulse_alpha"
    )
    val iconAlpha = if (mediaState.isPlaying) alphaAnim else 0.5f

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(24.dp))
            .qsTileBorder(
                surface = CustomColorScheme.current.qsTileColor,
                content = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(24.dp),
            )
            .background(trackBg)
    ) {
        mediaState.albumArt?.let { bmp ->
            Image(
                painter = BitmapPainter(bmp.asImageBitmap()),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(24.dp)),
                alpha = 0.35f,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.1f), Color.Black.copy(alpha = 0.6f))
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (mediaState.albumArt != null) {
                    Image(
                        painter = BitmapPainter(mediaState.albumArt.asImageBitmap()),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.MusicNote,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }

                Spacer(Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = mediaState.title ?: "Not Playing",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = Color.White,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!mediaState.artist.isNullOrBlank()) {
                        Text(
                            text = mediaState.artist,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.8f),
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                Icon(
                    imageVector = deviceIcon,
                    contentDescription = "Audio Output",
                    tint = Color.White.copy(alpha = iconAlpha),
                    modifier = Modifier.size(14.dp),
                )
              }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { mediaState.controller?.transportControls?.skipToPrevious() },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        Icons.Filled.SkipPrevious,
                        contentDescription = "Previous",
                        tint = Color.White.copy(alpha = if (mediaState.controller != null) 1f else 0.5f),
                        modifier = Modifier.size(28.dp),
                    )
                }

                var localIsPlaying by remember(mediaState.controller, mediaState.isPlaying) { mutableStateOf(mediaState.isPlaying) }
                
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.3f))
                        .clickable {
                            val ctrl = mediaState.controller
                            if (ctrl != null) {
                                if (localIsPlaying) {
                                    localIsPlaying = false
                                    ctrl.transportControls.pause()
                                } else {
                                    localIsPlaying = true
                                    ctrl.transportControls.play()
                                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                                    am?.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY))
                                    am?.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY))
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Crossfade(
                        targetState = localIsPlaying,
                        animationSpec = tween(200),
                        label = "play_pause_crossfade"
                    ) { playing ->
                        Icon(
                            imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (playing) "Pause" else "Play",
                            tint = Color.White.copy(alpha = if (mediaState.controller != null) 1f else 0.5f),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

                IconButton(
                    onClick = { mediaState.controller?.transportControls?.skipToNext() },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        Icons.Filled.SkipNext,
                        contentDescription = "Next",
                        tint = Color.White.copy(alpha = if (mediaState.controller != null) 1f else 0.5f),
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
    }
}
