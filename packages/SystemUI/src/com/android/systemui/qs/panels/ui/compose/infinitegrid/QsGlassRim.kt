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

import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.android.internal.graphics.drawable.AxBlurCustomization
import com.android.internal.graphics.drawable.AxBlurRimPainter
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val SHEEN_TOP = 0.1f
private const val SHEEN_BOTTOM = 0.08f
// How far the soft glass fades into the tile, for each part of the width of the rim.
private const val GLOW_SCALE = 5f
// Brightness of the glow from the side of the light to the opposite side.
private val GLOW_ALPHAS = floatArrayOf(0.3f, 0.12f, 0.04f, 0f)
private val GLOW_STOPS = floatArrayOf(0f, 0.4f, 0.7f, 1f)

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

/**
 * Draws [rim] over the content, along the inner side of [shape]. The soft glass has no line, its
 * light fades from the edge into the shape. With some [depth], up to 1, light falls on the top of a
 * filled shape. The middle, where the icon and the text are, stays as it is.
 */
internal fun Modifier.qsGlassRim(
    rim: AxBlurCustomization.Rim,
    shape: Shape,
    depth: Float = 0f,
): Modifier =
    drawWithCache {
        val painter = AxBlurRimPainter()
        val outline = shape.createOutline(size, layoutDirection, this)
        val bounds = outline.bounds
        val radii = (outline as? Outline.Rounded)?.roundRect?.toRadii()
        val path = (outline as? Outline.Generic)?.path?.asAndroidPath()
        val density = density
        val soft = rim.style == AxBlurCustomization.RIM_STYLE_SOFT_GLASS
        val outlinePath = if (soft || depth > 0f) Path().apply { addOutline(outline) } else null
        val glow = if (soft && !bounds.isEmpty) softGlow(rim, bounds, density) else null
        val sheen =
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = SHEEN_TOP * depth),
                0.38f to Color.White.copy(alpha = 0f),
                0.66f to Color.Black.copy(alpha = 0f),
                1f to Color.Black.copy(alpha = SHEEN_BOTTOM * depth),
                startY = bounds.top,
                endY = bounds.bottom,
            )
        onDrawWithContent {
            drawContent()
            if (outlinePath != null) {
                clipPath(outlinePath) {
                    if (depth > 0f) drawRect(sheen)
                    if (glow != null) {
                        drawIntoCanvas { it.nativeCanvas.drawPath(outlinePath.asAndroidPath(), glow) }
                    }
                }
            }
            if (soft) return@onDrawWithContent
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

/** A blurred stroke on the outline. Its outer half is clipped, the inner one fades into the shape. */
private fun softGlow(rim: AxBlurCustomization.Rim, bounds: Rect, density: Float): Paint {
    val width = (rim.edgeWidthDp * GLOW_SCALE * density).coerceAtLeast(1f)
    val direction = Math.toRadians(rim.lightAngleDeg.toDouble())
    val x = cos(direction).toFloat()
    val y = -sin(direction).toFloat()
    val reach = (abs(bounds.width * x) + abs(bounds.height * y)) / 2f
    val color = Color(rim.color)
    val colors =
        IntArray(GLOW_ALPHAS.size) {
            color.copy(alpha = color.alpha * rim.strength * GLOW_ALPHAS[it]).toArgb()
        }
    return Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        maskFilter = BlurMaskFilter(width, BlurMaskFilter.Blur.NORMAL)
        shader =
            LinearGradient(
                bounds.center.x + x * reach,
                bounds.center.y + y * reach,
                bounds.center.x - x * reach,
                bounds.center.y - y * reach,
                colors,
                GLOW_STOPS,
                Shader.TileMode.CLAMP,
            )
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
