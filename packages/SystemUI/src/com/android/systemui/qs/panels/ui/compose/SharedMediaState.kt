/*
 * Copyright (C) 2024-2026 Lunaris AOSP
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
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

internal data class SharedMediaState(
    val title: String? = null,
    val artist: String? = null,
    val albumArt: Bitmap? = null,
    val isPlaying: Boolean = false,
    val controller: MediaController? = null,
    val packageName: String? = null,
)

@Composable
internal fun rememberMediaState(): SharedMediaState {
    val context = LocalContext.current
    val sessionManager = remember {
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    }

    var mediaState by remember { mutableStateOf(SharedMediaState()) }

    DisposableEffect(Unit) {
        var controllerCallback: MediaController.Callback? = null
        var currentController: MediaController? = null

        var picker: MediaSessionPicker? = null

        fun refreshActiveSessions() {
            val active = picker?.pick()

            // Re-attach the metadata/state callback only when the active controller changes.
            if (currentController?.sessionToken != active?.sessionToken) {
                controllerCallback?.let { cb -> currentController?.unregisterCallback(cb) }
                currentController = active

                if (active != null) {
                    val cb = object : MediaController.Callback() {
                        override fun onMetadataChanged(m: MediaMetadata?) = refreshActiveSessions()
                        override fun onPlaybackStateChanged(s: PlaybackState?) = refreshActiveSessions()
                        override fun onSessionDestroyed() = refreshActiveSessions()
                    }
                    active.registerCallback(cb)
                    controllerCallback = cb
                } else {
                    controllerCallback = null
                }
            }

            if (active == null) {
                mediaState = SharedMediaState()
                return
            }

            val meta = active.metadata
            mediaState = SharedMediaState(
                title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE),
                artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                albumArt = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART),
                isPlaying = active.playbackState?.state == PlaybackState.STATE_PLAYING,
                controller = active,
                packageName = active.packageName,
            )
        }

        picker = MediaSessionPicker(sessionManager) { refreshActiveSessions() }
        refreshActiveSessions()

        val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener {
            refreshActiveSessions()
        }
        try {
            sessionManager?.addOnActiveSessionsChangedListener(sessionListener, null)
        } catch (_: Exception) {}

        onDispose {
            try {
                sessionManager?.removeOnActiveSessionsChangedListener(sessionListener)
            } catch (_: Exception) {}
            picker?.release()
            controllerCallback?.let { cb -> currentController?.unregisterCallback(cb) }
        }
    }

    return mediaState
}
