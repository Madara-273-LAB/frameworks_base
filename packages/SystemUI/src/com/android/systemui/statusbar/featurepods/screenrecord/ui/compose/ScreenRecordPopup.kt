/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.systemui.statusbar.featurepods.screenrecord.ui.compose

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.android.systemui.res.R
import com.android.systemui.statusbar.featurepods.media.ui.compose.MediaPopupCard
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandAccents
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandGlyphBadge
import com.android.systemui.statusbar.featurepods.popups.ui.compose.pressScale
import com.android.systemui.statusbar.featurepods.popups.ui.compose.rememberElapsedDurationText
import com.android.systemui.statusbar.featurepods.screenrecord.shared.model.ScreenRecordPopupModel

/** Expanded screen-recording status card for the dynamic island. */
@Composable
fun ScreenRecordPopup(
    model: ScreenRecordPopupModel,
    modifier: Modifier = Modifier,
) {
    val accent = IslandAccents.Recording

    // SmartIsland-style live pulse on the recording dot.
    val pulse = rememberInfiniteTransition(label = "rec_pulse")
    val pulseScale by pulse.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "rec_scale",
    )
    val pulseAlpha by pulse.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "rec_alpha",
    )

    // Everything in one row, as wide and as low as the player.
    MediaPopupCard(artwork = null, accent = accent, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IslandGlyphBadge(accent = accent, size = 44.dp) {
                Box(
                    modifier =
                        Modifier.size(16.dp)
                            .graphicsLayer {
                                scaleX = pulseScale
                                scaleY = pulseScale
                                alpha = pulseAlpha
                            }
                            .background(accent, CircleShape)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = stringResource(R.string.screenrecord_ongoing_screen_only),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(),
                )
                Text(
                    text =
                        when (model) {
                            is ScreenRecordPopupModel.Starting ->
                                stringResource(
                                    R.string.dynamic_island_screen_record_countdown,
                                    model.secondsUntilStarted,
                                )
                            is ScreenRecordPopupModel.Recording ->
                                stringResource(R.string.dynamic_island_screen_record_active)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalContentColor.current.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text =
                    when (model) {
                        is ScreenRecordPopupModel.Starting -> model.secondsUntilStarted.toString()
                        is ScreenRecordPopupModel.Recording ->
                            rememberElapsedDurationText(model.startElapsedRealtimeMs)
                    },
                // Digits of the same width, so the time does not twitch.
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            if (model is ScreenRecordPopupModel.Recording) {
                val stopLabel = stringResource(R.string.screenrecord_stop_label)
                Spacer(Modifier.width(14.dp))
                Box(
                    modifier =
                        Modifier.pressScale(onClick = model.stopRecording)
                            .size(44.dp)
                            .background(accent, CircleShape)
                            .semantics {
                                contentDescription = stopLabel
                                role = Role.Button
                                onClick {
                                    model.stopRecording()
                                    true
                                }
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(15.dp).background(Color.White, RoundedCornerShape(3.dp)))
                }
            }
        }
    }
}
