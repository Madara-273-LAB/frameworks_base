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

package com.android.systemui.statusbar.featurepods.alarm.ui.compose

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.android.systemui.common.shared.model.ContentDescription
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.common.ui.compose.Icon as StatusBarIcon
import com.android.systemui.res.R
import com.android.systemui.statusbar.featurepods.alarm.shared.model.AlarmPopupModel
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandAccents
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandCard
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandCardSubtitle
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandCardValue

/** Expanded card of an alarm that is about to ring, rings or is snoozed. */
@Composable
fun AlarmPopup(model: AlarmPopupModel, modifier: Modifier = Modifier) {
    val accent = IslandAccents.Alarm
    val pulse = rememberInfiniteTransition(label = "alarm_pulse")
    val scale by
        pulse.animateFloat(
            initialValue = 0.95f,
            targetValue = 1.06f,
            animationSpec =
                infiniteRepeatable(tween(1000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "alarm_scale",
        )
    IslandCard(
        accent = accent,
        modifier = modifier,
        onOpen = model.onOpen,
        actions = model.actions,
        badge = {
            StatusBarIcon(
                icon =
                    Icon.Resource(
                        resId = R.drawable.ic_dynamic_island_alarm,
                        contentDescription = ContentDescription.Resource(R.string.status_bar_alarm),
                    ),
                modifier =
                    Modifier.size(22.dp).graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
                tint = accent,
            )
        },
    ) {
        IslandCardValue(model.fullTimeText)
        IslandCardSubtitle(listOf(model.title, model.dayText).distinct().joinToString(" · "))
    }
}
