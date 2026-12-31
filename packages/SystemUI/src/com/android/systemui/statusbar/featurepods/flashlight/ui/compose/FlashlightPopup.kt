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

package com.android.systemui.statusbar.featurepods.flashlight.ui.compose

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.systemui.common.shared.model.ContentDescription
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.common.ui.compose.Icon as StatusBarIcon
import com.android.systemui.res.R
import com.android.systemui.statusbar.featurepods.flashlight.shared.model.FlashlightPopupModel
import com.android.systemui.statusbar.featurepods.popups.shared.model.PopupActionModel
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandAccents
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandCard
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandCardSubtitle
import com.android.systemui.statusbar.featurepods.popups.ui.compose.IslandCardTitle

/** Expanded flashlight card surfaced in the dynamic island. */
@Composable
fun FlashlightPopup(model: FlashlightPopupModel, modifier: Modifier = Modifier) {
    val accent = IslandAccents.Flashlight
    IslandCard(
        accent = accent,
        modifier = modifier,
        actions =
            listOf(
                PopupActionModel(
                    label = stringResource(R.string.flashlight_dialog_turn_off),
                    onClick = model.turnOff,
                    emphasized = true,
                    icon = R.drawable.ic_dynamic_island_power,
                )
            ),
        badge = {
            StatusBarIcon(
                icon =
                    Icon.Resource(
                        resId = R.drawable.ic_dynamic_island_flashlight,
                        contentDescription =
                            ContentDescription.Resource(R.string.quick_settings_flashlight_label),
                    ),
                modifier = Modifier.size(22.dp),
                tint = accent,
            )
        },
    ) {
        IslandCardTitle(stringResource(R.string.quick_settings_flashlight_label))
        IslandCardSubtitle(
            model.levelPercent?.let {
                stringResource(R.string.quick_settings_flashlight_tile_level_percentage, it)
            } ?: stringResource(R.string.dynamic_island_flashlight_enabled)
        )
    }
}
