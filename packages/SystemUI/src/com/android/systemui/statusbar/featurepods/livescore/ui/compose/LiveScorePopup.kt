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

package com.android.systemui.statusbar.featurepods.livescore.ui.compose

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.android.systemui.common.ui.compose.Icon
import com.android.systemui.statusbar.featurepods.livescore.shared.model.LiveScoreChipModel
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandAccents
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandCard
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandCardSubtitle
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandCardTitle
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandCardValue

/** Expanded live-score card surfaced in the dynamic island. */
@Composable
fun LiveScorePopup(model: LiveScoreChipModel, modifier: Modifier = Modifier) {
    IslandCard(
        accent = IslandAccents.Score,
        modifier = modifier,
        onOpen = model.onOpen,
        // The logo keeps its own colors.
        badge = {
            model.icon?.let { Icon(it, modifier = Modifier.size(26.dp), tint = Color.Unspecified) }
        },
        trailing = { IslandCardValue(model.score, Modifier.widthIn(max = 150.dp)) },
    ) {
        IslandCardTitle(model.title?.takeIf { it.isNotBlank() } ?: model.appName)
        model.subtitle?.takeIf { it.isNotBlank() }?.let { IslandCardSubtitle(it) }
    }
}
