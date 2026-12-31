/*
 * Copyright (C) 2026 Matrixx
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

import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState

/**
 * Decides which of the open media sessions the player in the shade belongs to: the one that plays,
 * otherwise the one that played last. A player which is merely open never takes over.
 */
internal class MediaSessionPicker(
    private val sessionManager: MediaSessionManager?,
    private val onSessionsChanged: () -> Unit,
) {
    private val watched = mutableMapOf<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()

    fun pick(): MediaController? {
        val sessions =
            try {
                sessionManager?.getActiveSessions(null).orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
        watch(sessions)

        // The system keeps the session which started last on top.
        sessions.firstOrNull { it.isInUse() }?.let {
            lastPlayed = it.sessionToken
            return it
        }
        return lastAudible()?.let { token -> sessions.firstOrNull { it.sessionToken == token } }
            ?: sessions.firstOrNull { it.sessionToken == lastPlayed }
            ?: sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PAUSED }
            ?: sessions.firstOrNull()
    }

    fun release() = watch(emptyList())

    /** The session which gets the media keys, that is the app which was heard last. */
    private fun lastAudible(): MediaSession.Token? =
        try {
            sessionManager?.mediaKeyEventSession
        } catch (_: Exception) {
            null
        }

    /** Any of the sessions may start to play, not only the one on the card. */
    private fun watch(sessions: List<MediaController>) {
        val tokens = sessions.map { it.sessionToken }.toSet()
        (watched.keys - tokens).forEach { token ->
            watched.remove(token)?.let { (controller, callback) ->
                controller.unregisterCallback(callback)
            }
        }
        sessions.forEach { controller ->
            if (controller.sessionToken in watched) return@forEach
            val callback =
                object : MediaController.Callback() {
                    private var inUse = controller.isInUse()

                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        // Players report their position all the time, that changes nothing here.
                        if (inUse == state.isInUse()) return
                        inUse = state.isInUse()
                        onSessionsChanged()
                    }

                    override fun onSessionDestroyed() = onSessionsChanged()
                }
            controller.registerCallback(callback)
            watched[controller.sessionToken] = controller to callback
        }
    }

    private fun MediaController.isInUse(): Boolean = playbackState.isInUse()

    /** Loading and skipping are parts of playing, the player must not lose the card meanwhile. */
    private fun PlaybackState?.isInUse(): Boolean =
        when (this?.state) {
            PlaybackState.STATE_PLAYING,
            PlaybackState.STATE_BUFFERING,
            PlaybackState.STATE_CONNECTING,
            PlaybackState.STATE_FAST_FORWARDING,
            PlaybackState.STATE_REWINDING,
            PlaybackState.STATE_SKIPPING_TO_NEXT,
            PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
            PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> true
            else -> false
        }

    private companion object {
        /** Outlives the panel, which is rebuilt each time it opens. */
        var lastPlayed: MediaSession.Token? = null
    }
}
