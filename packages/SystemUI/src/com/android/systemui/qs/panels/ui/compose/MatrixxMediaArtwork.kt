/*
 * SPDX-FileCopyrightText: 2026 Project Matrixx
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.panels.ui.compose

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.sin

@Composable
internal fun MatrixxMediaArtwork(
    cover: Bitmap?,
    idle: Boolean,
    playing: Boolean,
    animate: Boolean,
    surface: Color,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val hasCover = cover != null
    val coverAlpha = remember { Animatable(if (hasCover) 1f else 0f) }
    LaunchedEffect(hasCover, animate) {
        when {
            !hasCover -> coverAlpha.snapTo(0f)
            animate -> coverAlpha.animateTo(1f, tween(220, easing = LinearOutSlowInEasing))
            else -> coverAlpha.snapTo(1f)
        }
    }
    val showFallback by remember(hasCover) {
        derivedStateOf { !hasCover || coverAlpha.value < 1f }
    }

    Box(modifier.background(surface)) {
        if (showFallback) {
            MatrixxFallbackCover(
                idle = idle,
                playing = playing,
                animate = animate && !hasCover,
                modifier = Modifier.matchParentSize(),
            )
        }
        if (cover != null) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = coverAlpha.value }) {
                Image(
                    painter = remember(cover) { BitmapPainter(cover.asImageBitmap()) },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
                Box(
                    Modifier.matchParentSize().background(
                        Brush.verticalGradient(
                            0f to colors.surface.copy(alpha = 0.34f),
                            0.46f to colors.surface.copy(alpha = 0.40f),
                            1f to colors.surface.copy(alpha = 0.96f),
                        )
                    )
                )
            }
        }
    }
}

/** Theme colored glow with an equalizer, for silence and for tracks without a cover. */
@Composable
private fun MatrixxFallbackCover(
    idle: Boolean,
    playing: Boolean,
    animate: Boolean,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val moving = animate && playing
    // Blends the resting bars into the moving ones, so that a pause does not jump.
    val energy = animateFloatAsState(
        targetValue = if (moving) 1f else 0f,
        animationSpec = if (animate) tween(450, easing = LinearOutSlowInEasing) else snap(),
        label = "Equalizer energy",
    )
    val running by remember(moving) { derivedStateOf { moving || energy.value > 0f } }
    val phase = if (running) {
        rememberInfiniteTransition(label = "Matrixx equalizer").animateFloat(
            initialValue = 0f,
            targetValue = 2f * PI.toFloat(),
            animationSpec = infiniteRepeatable(tween(3_200, easing = LinearEasing)),
            label = "Equalizer phase",
        )
    } else {
        null
    }

    Box(
        modifier.drawWithCache {
            val reach = maxOf(size.width, size.height).coerceAtLeast(1f)
            val startGlow = Brush.radialGradient(
                listOf(colors.primary.copy(alpha = 0.34f), Color.Transparent),
                center = Offset(size.width * 0.12f, 0f),
                radius = reach * 0.85f,
            )
            val endGlow = Brush.radialGradient(
                listOf(colors.tertiary.copy(alpha = 0.26f), Color.Transparent),
                center = Offset(size.width * 0.92f, size.height * 0.78f),
                radius = reach * 0.75f,
            )
            val lowerScrim = Brush.verticalGradient(
                0.45f to Color.Transparent,
                1f to colors.surface.copy(alpha = if (idle) 0.45f else 0.72f),
            )

            // Leave room for the title, and for the buttons while something plays.
            val centerY = size.height * if (idle) 0.43f else 0.30f
            val barHeight = size.height * if (idle) 0.34f else 0.30f
            val barWidth = minOf(size.width * 0.05f, 8.dp.toPx())
            val step = barWidth * 2f
            val firstX = size.width / 2f - step * (RestingBars.size - 1) / 2f
            val bars = Brush.verticalGradient(
                listOf(colors.primary, colors.tertiary),
                startY = centerY - barHeight / 2f,
                endY = centerY + barHeight / 2f,
            )
            val barsAlpha = if (idle) 0.72f else 1f

            onDrawBehind {
                drawRect(startGlow)
                drawRect(endGlow)
                drawRect(lowerScrim)
                val blend = energy.value
                val angle = phase?.value ?: 0f
                RestingBars.forEachIndexed { index, resting ->
                    // Whole numbers of waves per cycle make the loop seamless.
                    val wave = 0.58f + 0.42f * sin(angle * (2 + index % 3) + index * 1.7f)
                    val height = (barHeight * lerp(resting, wave, blend)).coerceAtLeast(barWidth)
                    drawRoundRect(
                        brush = bars,
                        topLeft = Offset(
                            firstX + index * step - barWidth / 2f,
                            centerY - height / 2f,
                        ),
                        size = Size(barWidth, height),
                        cornerRadius = CornerRadius(barWidth / 2f),
                        alpha = barsAlpha,
                    )
                }
            }
        }
    )
}

private val RestingBars = floatArrayOf(0.26f, 0.5f, 0.78f, 1f, 0.78f, 0.5f, 0.26f)
