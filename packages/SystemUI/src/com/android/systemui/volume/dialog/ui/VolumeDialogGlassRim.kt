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

package com.android.systemui.volume.dialog.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import com.android.internal.graphics.drawable.AxBlurCustomization
import com.android.internal.graphics.drawable.AxBlurRimPainter

/**
 * Draws the system glass rim over the background of [view]. The corners are read on every draw,
 * because the volume dialog animates them.
 */
class VolumeDialogGlassRim(private val view: View) : Drawable() {
    private val painter = AxBlurRimPainter()
    private val customization = AxBlurCustomization.getInstance(view.context)
    private val density = view.resources.displayMetrics.density
    private val refresh = Runnable {
        rim = customization.state.rim
        invalidateSelf()
    }
    private var rim = customization.state.rim

    override fun draw(canvas: Canvas) {
        if (!rim.enabled) return
        val background = view.background as? GradientDrawable ?: return
        val radii: FloatArray? = background.cornerRadii
        painter.draw(
            canvas,
            rim,
            density,
            bounds.left.toFloat(),
            bounds.top.toFloat(),
            bounds.right.toFloat(),
            bounds.bottom.toFloat(),
            if (radii == null) background.cornerRadius else 0f,
            radii,
            background.alpha,
        )
    }

    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT

    private val attachListener =
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = customization.addListener(refresh)

            override fun onViewDetachedFromWindow(v: View) = customization.removeListener(refresh)
        }

    companion object {
        /** Adds the rim to [view] once, the volume dialog binds its views repeatedly. */
        fun attach(view: View) {
            if (view.foreground is VolumeDialogGlassRim) return
            val rim = VolumeDialogGlassRim(view)
            view.foreground = rim
            view.addOnAttachStateChangeListener(rim.attachListener)
            if (view.isAttachedToWindow) rim.customization.addListener(rim.refresh)
        }
    }
}
