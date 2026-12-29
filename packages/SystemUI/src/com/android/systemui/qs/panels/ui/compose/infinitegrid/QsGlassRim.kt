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

package com.android.systemui.qs.panels.ui.compose.infinitegrid

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import com.android.internal.graphics.drawable.AxBlurCustomization
import com.android.internal.graphics.drawable.AxBlurRimPainter

/** The rim the user picked for the whole system. */
@Composable
internal fun rememberSystemRim(): AxBlurCustomization.Rim {
    val context = LocalContext.current
    val customization = remember(context) { AxBlurCustomization.getInstance(context) }
    var rim by remember(customization) { mutableStateOf(customization.state.rim) }
    DisposableEffect(customization) {
        val listener = Runnable { rim = customization.state.rim }
        customization.addListener(listener)
        onDispose { customization.removeListener(listener) }
    }
    return rim
}

/** Draws [rim] over the content, along the inner side of [shape]. */
internal fun Modifier.qsGlassRim(rim: AxBlurCustomization.Rim, shape: Shape): Modifier =
    drawWithCache {
        val painter = AxBlurRimPainter()
        val outline = shape.createOutline(size, layoutDirection, this)
        val bounds = outline.bounds
        val radii = (outline as? Outline.Rounded)?.roundRect?.toRadii()
        val path = (outline as? Outline.Generic)?.path?.asAndroidPath()
        val density = density
        onDrawWithContent {
            drawContent()
            drawIntoCanvas {
                painter.draw(
                    it.nativeCanvas,
                    rim,
                    density,
                    bounds.left,
                    bounds.top,
                    bounds.right,
                    bounds.bottom,
                    0f,
                    radii,
                    path,
                    255,
                    null,
                )
            }
        }
    }

private fun RoundRect.toRadii(): FloatArray =
    floatArrayOf(
        topLeftCornerRadius.x,
        topLeftCornerRadius.y,
        topRightCornerRadius.x,
        topRightCornerRadius.y,
        bottomRightCornerRadius.x,
        bottomRightCornerRadius.y,
        bottomLeftCornerRadius.x,
        bottomLeftCornerRadius.y,
    )
