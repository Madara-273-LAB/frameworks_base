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

package com.android.systemui.statusbar.featurepods.popups.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.systemui.statusbar.featurepods.media.ui.compose.MediaPopupCard
import com.android.systemui.statusbar.featurepods.popups.shared.model.PopupActionModel

/** One low row as wide as the player: a badge, two lines of text and round buttons. */
@Composable
internal fun IslandCard(
    accent: Color,
    badge: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    onOpen: (() -> Unit)? = null,
    actions: List<PopupActionModel> = emptyList(),
    trailing: @Composable RowScope.() -> Unit = {},
    text: @Composable ColumnScope.() -> Unit,
) {
    MediaPopupCard(
        artwork = null,
        accent = accent,
        modifier =
            modifier.pressScale(enabled = onOpen != null, pressedScale = 0.97f) { onOpen?.invoke() },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IslandGlyphBadge(accent = accent, size = 44.dp, content = badge)
            Column(modifier = Modifier.weight(1f), content = text)
            trailing()
            actions.forEach { IslandActionButton(it, accent) }
        }
    }
}

/** The name of the card, or what it is about. */
@Composable
internal fun IslandCardTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier.basicMarquee(),
    )
}

@Composable
internal fun IslandCardSubtitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = LocalContentColor.current.copy(alpha = 0.7f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A time or a score, the main thing on its card. */
@Composable
internal fun IslandCardValue(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        // Digits of the same width, so the time does not twitch.
        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun IslandActionButton(action: PopupActionModel, accent: Color) {
    val content = LocalContentColor.current
    val tint = if (action.emphasized) Color.Black.copy(alpha = 0.82f) else content
    Box(
        modifier =
            Modifier.pressScale(onClick = action.onClick)
                .size(44.dp)
                .background(
                    if (action.emphasized) accent else content.copy(alpha = 0.13f),
                    CircleShape,
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = action.label
                    role = Role.Button
                    onClick {
                        action.onClick()
                        true
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        val icon = action.icon
        if (icon != null) {
            Icon(painterResource(icon), null, Modifier.size(22.dp), tint = tint)
        } else {
            Text(
                text = action.shortText ?: action.label.take(2),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = tint,
                maxLines = 1,
            )
        }
    }
}
