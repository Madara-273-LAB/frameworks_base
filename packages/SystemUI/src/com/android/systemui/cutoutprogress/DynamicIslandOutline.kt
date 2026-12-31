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

package com.android.systemui.cutoutprogress

import android.graphics.RectF
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Lets the ring around the camera and the dynamic island share one outline. The ring runs around
 * the island while there is one, and the island hides its own outline meanwhile. Only for the
 * default display and only used on the main thread.
 */
object DynamicIslandOutline {
    /** The island on the screen. */
    @JvmStatic val bounds = RectF()

    /** From 0 when there is no island up to 1 when it is there completely. */
    @JvmStatic
    var presence = 0f
        private set

    /** Whether the ring is drawn right now. */
    var isIndicatorShown by mutableStateOf(false)
        private set

    private var listener: Runnable? = null

    @JvmStatic
    fun setListener(newListener: Runnable?) {
        listener = newListener
    }

    @JvmStatic
    fun reportIndicator(shown: Boolean) {
        isIndicatorShown = shown
    }

    fun update(newBounds: RectF?, newPresence: Float) {
        val shown = if (newBounds == null || newBounds.isEmpty) 0f else newPresence.coerceIn(0f, 1f)
        if (shown == presence && (newBounds == null || newBounds == bounds)) return
        if (newBounds != null) bounds.set(newBounds)
        presence = shown
        listener?.run()
    }
}
