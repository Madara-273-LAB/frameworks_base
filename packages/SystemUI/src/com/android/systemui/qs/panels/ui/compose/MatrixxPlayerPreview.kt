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
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.MusicNote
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

/** The stock player is lower without its progress bar, see [MatrixxPanel.compactMedia]. */
@Composable
internal fun matrixxPlayerHeight(panel: MatrixxPanel): Dp =
    dimensionResource(
        if (panel.compactMedia) R.dimen.qs_media_session_height_collapsed
        else R.dimen.qs_media_session_height_expanded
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
        Box(
            Modifier.padding(16.dp).size(24.dp).background(colors.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.MusicNote, null,
                Modifier.size(16.dp), tint = colors.onSecondaryContainer,
            )
        }
        Column(Modifier.align(Alignment.BottomCenter)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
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
                if (panel.compactMedia) {
                    PreviewButton(Icons.Filled.SkipPrevious)
                    PreviewButton(Icons.Filled.SkipNext)
                }
                Box(
                    Modifier.size(60.dp, 42.dp).background(colors.secondaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.PlayArrow, null, tint = colors.onSecondaryContainer)
                }
            }
            if (!panel.compactMedia) {
                Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    PreviewButton(Icons.Filled.SkipPrevious)
                    Box(
                        Modifier.weight(1f)
                            .height(3.dp)
                            .background(colors.onSurface.copy(alpha = 0.3f), CircleShape)
                    )
                    PreviewButton(Icons.Filled.SkipNext)
                }
            }
        }
    }
}

@Composable
private fun PreviewButton(icon: ImageVector) {
    Box(Modifier.size(48.dp, 42.dp), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface)
    }
}
