/*
 * SPDX-FileCopyrightText: Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.axdynamicbar.ui

import android.graphics.Rect

/** Visible media chip bounds, addressed by the app and display of the closing task. */
object DynamicBarTransitionState {
    private data class Target(
        val packageName: String,
        val userId: Int,
        val displayId: Int,
        val rotation: Int,
        val bounds: Rect,
    )

    private val targets = mutableMapOf<Any, Target>()

    @Synchronized
    fun update(owner: Any, packageName: String, userId: Int, displayId: Int, rotation: Int,
        bounds: Rect) {
        targets[owner] = Target(packageName, userId, displayId, rotation, Rect(bounds))
    }

    @Synchronized
    fun clear(owner: Any) {
        targets.remove(owner)
    }

    @JvmStatic
    @Synchronized
    fun getTarget(packageName: String, userId: Int, displayId: Int, rotation: Int): Rect? =
        targets.values.firstOrNull {
            it.packageName == packageName && it.userId == userId &&
                it.displayId == displayId && it.rotation == rotation
        }?.let { Rect(it.bounds) }
}
