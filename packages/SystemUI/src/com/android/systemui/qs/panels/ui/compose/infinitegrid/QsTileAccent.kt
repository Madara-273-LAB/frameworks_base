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

import android.os.UserHandle
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.android.internal.graphics.ColorUtils
import com.android.internal.graphics.drawable.AxBlurCustomization

private const val DEFAULT_CUSTOM_COLOR = 0xFF3A6EA5.toInt()
private const val DEFAULT_DARKENING = 20
private const val MAX_DARKENING = 80
private const val DEFAULT_TRANSPARENCY = 35
private const val MAX_TRANSPARENCY = 60
// Active tiles stay denser than the others, their content has to stay readable.
private const val ACTIVE_TRANSPARENCY = 0.35f
private const val MIN_CONTRAST = 4.5
private const val MIN_BORDER_CONTRAST = 1.5
private const val BORDER_ALPHA = 0.32f
private const val RIM_LIGHTENING = 0.5f
private const val SOFT_RIM_LIGHTENING = 0.85f
private const val FILLED_RIM_LIGHTENING = 0.9f
private const val FILLED_RIM_STRENGTH = 1f
// Tiles are small, so their line is a touch thinner than on the large surfaces.
private const val TILE_RIM_WIDTH = 0.9f
private const val DEFAULT_RIM_STRENGTH = 0.6f
private val BorderWidth = 0.75.dp

/** Colors of an active Quick Settings tile. [content] stays readable on the whole background. */
internal data class QsTileAccent(
    val background: Color,
    val content: Color,
    val gradient: Brush?,
)

/** Follows the theme, or the color picked by the user, darkened by the chosen percentage. */
@Composable
internal fun rememberQsTileAccent(useGradient: Boolean = false): QsTileAccent {
    val scheme = MaterialTheme.colorScheme
    val darkening =
        rememberSystemInt(Settings.System.QS_TILE_ACTIVE_COLOR_DARKENING, DEFAULT_DARKENING)
            .coerceIn(0, MAX_DARKENING) / 100f
    val custom = rememberSystemInt(Settings.System.QS_TILE_CUSTOM_COLOR_ENABLED, 0) == 1
    val customColor = rememberSystemInt(Settings.System.QS_TILE_CUSTOM_COLOR, DEFAULT_CUSTOM_COLOR)

    val base = if (custom) Color(customColor).copy(alpha = 1f) else scheme.primary
    val background = lerp(base, Color.Black, darkening)
    val stops =
        when {
            !useGradient -> null
            rememberGradientColorMode() == 1 -> rememberGradientCustomColors().toList()
            custom -> listOf(base, lerp(base, Color.White, 0.25f))
            else -> listOf(scheme.primary, scheme.tertiary)
        }?.map { lerp(it, Color.Black, darkening) }

    val alpha = 1f - rememberQsTileTransparency() * ACTIVE_TRANSPARENCY
    return QsTileAccent(
        background = background.copy(alpha = alpha),
        content = readableOn(stops ?: listOf(background), scheme.onPrimary),
        gradient = stops?.let { colors -> Brush.linearGradient(colors.map { it.copy(alpha = alpha) }) },
    )
}

/** The part of the tile background that lets the blurred shade through. */
@Composable
internal fun rememberQsTileTransparency(): Float =
    rememberSystemInt(Settings.System.QS_TILE_TRANSPARENCY, DEFAULT_TRANSPARENCY)
        .coerceIn(0, MAX_TRANSPARENCY) / 100f

/**
 * The glass rim shared with the rest of the system, or a faint accent border when it is off. It
 * follows the tile color picked by the user, and stays visible where the accent would not stand
 * out from [surface].
 */
@Composable
internal fun Modifier.qsTileBorder(surface: Color, content: Color, shape: Shape): Modifier {
    val scheme = MaterialTheme.colorScheme
    val custom = rememberSystemInt(Settings.System.QS_TILE_CUSTOM_COLOR_ENABLED, 0) == 1
    val customColor = rememberSystemInt(Settings.System.QS_TILE_CUSTOM_COLOR, DEFAULT_CUSTOM_COLOR)
    val accent = if (custom) Color(customColor).copy(alpha = 1f) else scheme.primary
    val opaqueSurface = surface.compositeOver(scheme.surfaceContainerHigh).copy(alpha = 1f)
    val contrast = ColorUtils.calculateContrast(accent.toArgb(), opaqueSurface.toArgb())
    val systemRim = rememberSystemRim()
    if (systemRim.enabled) {
        val rim = remember(systemRim) { systemRim.withWidthScale(TILE_RIM_WIDTH) }
        val rimColor = if (custom) accent else Color(rim.color)
        if (
            rim.style == AxBlurCustomization.RIM_STYLE_SOFT_GLASS &&
                surface.copy(alpha = 1f) == rememberQsTileAccent().background.copy(alpha = 1f)
        ) {
            // The accent would vanish on itself, so a filled tile gets a bright edge and some depth.
            val light = lerp(rimColor, Color.White, FILLED_RIM_LIGHTENING)
            return qsGlassRim(
                rim.withColor(
                    light.copy(alpha = light.alpha * content.alpha).toArgb(),
                    (rim.strength * FILLED_RIM_STRENGTH).coerceAtMost(1f),
                ),
                shape,
                depth = (rim.strength / DEFAULT_RIM_STRENGTH).coerceAtMost(1f) * content.alpha,
            )
        }
        val rimContrast =
            ColorUtils.calculateContrast(rimColor.copy(alpha = 1f).toArgb(), opaqueSurface.toArgb())
        val visible =
            if (rim.style == AxBlurCustomization.RIM_STYLE_SOFT_GLASS)
                // Nearly white at a low strength: a lighter tone of the tile itself, not a line.
                lerp(rimColor, Color.White, SOFT_RIM_LIGHTENING)
            else if (rimContrast < MIN_BORDER_CONTRAST) lerp(rimColor, Color.White, RIM_LIGHTENING)
            else rimColor
        val faded = visible.copy(alpha = visible.alpha * content.alpha)
        return qsGlassRim(rim.withColor(faded.toArgb()), shape)
    }
    val base = if (contrast < MIN_BORDER_CONTRAST) content else accent
    val color by
        animateColorAsState(
            base.copy(alpha = content.alpha * BORDER_ALPHA),
            label = "QSTileBorderColor",
        )
    return border(BorderWidth, color, shape)
}

@Composable
private fun rememberSystemInt(key: String, default: Int): Int =
    rememberObservedSetting(key, default) { ctx ->
        Settings.System.getIntForUser(ctx.contentResolver, key, default, UserHandle.USER_CURRENT)
    }

/** Keeps [preferred] while it is readable, otherwise takes the better of white and black. */
private fun readableOn(backgrounds: List<Color>, preferred: Color): Color {
    fun contrast(color: Color) =
        backgrounds.minOf {
            ColorUtils.calculateContrast(color.toArgb(), it.copy(alpha = 1f).toArgb())
        }
    if (contrast(preferred) >= MIN_CONTRAST) return preferred
    return if (contrast(Color.White) >= contrast(Color.Black)) Color.White else Color.Black
}
