/*
 * Copyright (C) 2027 Project Matrixx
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

package com.android.systemui.qs.panels.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CustomColorScheme
import com.android.systemui.qs.panels.ui.compose.infinitegrid.qsTileBorder
import com.android.systemui.res.R

/** The compact player has a smaller cover, see [MatrixxPanel.compactMedia]. */
@Composable
internal fun matrixxPlayerHeight(panel: MatrixxPanel): Dp =
    dimensionResource(
        if (panel.compactMedia) R.dimen.stock_player_height
        else R.dimen.stock_player_height_large
    )

/**
 * A picture of the stock player for the editor. The player itself is a view that can only be in
 * one place at a time, and it is only there while it has something to play.
 */
@Composable
internal fun MatrixxPlayerPreview(panel: MatrixxPanel, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val surface = CustomColorScheme.current.qsTileColor
    val shape = RoundedCornerShape(panel.cornerOf(MatrixxControl.Media))
    Box(
        modifier
            .clip(shape)
            .qsTileBorder(surface = surface, content = colors.onSurface, shape = shape)
            .background(surface)
    ) {
        val cover = if (panel.compactMedia) 50.dp else 76.dp
        Column(Modifier.padding(start = 14.dp, top = 14.dp, end = 8.dp)) {
            Row(Modifier.height(cover), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(cover)
                        .background(colors.onSurface.copy(alpha = 0.08f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    SoundWave(colors.primary, Modifier.size(24.dp), 2.dp)
                }
                Column(Modifier.weight(1f).padding(start = 14.dp, end = 6.dp)) {
                    Text(
                        stringResource(R.string.qs_matrixx_player),
                        color = colors.onSurface,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(R.string.qs_matrixx_player_hint),
                        color = colors.onSurface.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PreviewButton(Icons.Filled.SkipPrevious)
                Box(
                    Modifier.size(44.dp).background(colors.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.PlayArrow, null, tint = colors.onPrimary)
                }
                PreviewButton(Icons.Filled.SkipNext)
            }
            Box(
                Modifier.padding(top = 2.dp, end = 6.dp).fillMaxWidth().height(36.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.fillMaxWidth()
                        .height(4.dp)
                        .background(colors.onSurface.copy(alpha = 0.18f), CircleShape)
                )
            }
        }
    }
}

@Composable
private fun PreviewButton(icon: ImageVector) {
    Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface)
    }
}
