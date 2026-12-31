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

package com.android.systemui.statusbar.featurepods.stopwatch.ui.viewmodel

import android.app.Notification
import android.content.Context
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.runtime.getValue
import com.android.systemui.ActivityIntentHelper
import com.android.systemui.common.shared.model.ContentDescription
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.lifecycle.ExclusiveActivatable
import com.android.systemui.lifecycle.Hydrator
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.res.R
import com.android.systemui.statusbar.NotificationLockscreenUserManager
import com.android.systemui.statusbar.featurepods.popups.shared.toSendAction
import com.android.systemui.statusbar.featurepods.popups.shared.model.PopupActionModel
import com.android.systemui.statusbar.featurepods.popups.shared.toActivityLaunchAction
import com.android.systemui.statusbar.featurepods.popups.shared.DynamicIslandFeatureSettings.STOPWATCH
import com.android.systemui.statusbar.featurepods.popups.shared.DynamicIslandFeatureSettings.observeDynamicIslandFeatureEnabled
import com.android.systemui.statusbar.featurepods.popups.ui.model.ChipIcon
import com.android.systemui.statusbar.featurepods.popups.ui.model.ColorsModel
import com.android.systemui.statusbar.featurepods.popups.ui.model.PopupChipId
import com.android.systemui.statusbar.featurepods.popups.ui.model.PopupChipModel
import com.android.systemui.statusbar.featurepods.popups.ui.model.PopupContentModel
import com.android.systemui.statusbar.featurepods.popups.ui.viewmodel.StatusBarPopupChipViewModel
import com.android.systemui.statusbar.featurepods.stopwatch.shared.model.StopwatchPopupModel
import com.android.systemui.statusbar.notification.collection.NotificationEntry
import com.android.systemui.statusbar.notification.collection.notifcollection.CommonNotifCollection
import com.android.systemui.statusbar.notification.collection.notifcollection.NotifCollectionListener
import com.android.systemui.statusbar.policy.KeyguardStateController
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import java.util.Locale
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map

/** ViewModel backing stopwatch notifications inside the dynamic island. */
class StopwatchPopupChipViewModel
@AssistedInject
constructor(
    @Application private val context: Context,
    private val notifCollection: CommonNotifCollection,
    private val activityStarter: ActivityStarter,
    private val activityIntentHelper: ActivityIntentHelper,
    private val lockscreenUserManager: NotificationLockscreenUserManager,
    private val keyguardStateController: KeyguardStateController,
) : StatusBarPopupChipViewModel, ExclusiveActivatable() {
    private val hydrator = Hydrator("StopwatchPopupChipViewModel.hydrator")

    override val chip: PopupChipModel by
        hydrator.hydratedStateOf(
            traceName = "chip",
            initialValue = PopupChipModel.Hidden(PopupChipId.Stopwatch),
            source =
                callbackFlow {
                        val listener =
                            object : NotifCollectionListener {
                                override fun onEntryAdded(entry: NotificationEntry) {
                                    trySend(Unit)
                                }

                                override fun onEntryUpdated(entry: NotificationEntry) {
                                    trySend(Unit)
                                }

                                override fun onEntryRemoved(entry: NotificationEntry, reason: Int) {
                                    trySend(Unit)
                                }

                                override fun onRankingApplied() {
                                    trySend(Unit)
                                }
                            }

                        notifCollection.addCollectionListener(listener)
                        trySend(Unit)
                        awaitClose { notifCollection.removeCollectionListener(listener) }
                    }
                    .map {
                        notifCollection.allNotifs
                            .asSequence()
                            .mapNotNull { entry ->
                                entry.toStopwatchModel(
                                    context = context,
                                    activityStarter = activityStarter,
                                    activityIntentHelper = activityIntentHelper,
                                    lockscreenUserManager = lockscreenUserManager,
                                    keyguardStateController = keyguardStateController,
                                )
                            }
                            .toList()
                            // A paused one must not hide the one that runs.
                            .let { models -> models.firstOrNull { it.isRunning } ?: models.firstOrNull() }
                    }
                    .map(::toPopupChipModel)
                    .combine(
                        observeDynamicIslandFeatureEnabled(context, STOPWATCH)
                    ) { model, enabled ->
                        if (enabled) model else PopupChipModel.Hidden(PopupChipId.Stopwatch)
                    },
        )

    override suspend fun onActivated(): Nothing {
        hydrator.activate()
    }

    private fun toPopupChipModel(model: StopwatchPopupModel?): PopupChipModel {
        if (model == null) {
            return PopupChipModel.Hidden(PopupChipId.Stopwatch)
        }

        return PopupChipModel.Shown(
            chipId = PopupChipId.Stopwatch,
            icons = listOfNotNull(model.icon?.let { ChipIcon(icon = it, onClick = model.onOpen) }),
            chipText = null,
            colors = ColorsModel.DynamicIsland,
            contentDescription = model.title,
            popupContent = PopupContentModel.Stopwatch(model),
        )
    }

    @AssistedFactory
    interface Factory {
        fun create(): StopwatchPopupChipViewModel
    }
}

private fun NotificationEntry.toStopwatchModel(
    context: Context,
    activityStarter: ActivityStarter,
    activityIntentHelper: ActivityIntentHelper,
    lockscreenUserManager: NotificationLockscreenUserManager,
    keyguardStateController: KeyguardStateController,
): StopwatchPopupModel? {
    if (!isStopwatchCandidate()) {
        return null
    }

    val notification = sbn.notification
    val chronometer = extractChronometerSnapshot(context) ?: return null
    val isCountDown = chronometer.isCountDown
    // The flags do not tell it, not every clock app marks a running stopwatch as ongoing.
    val running = chronometer.isStarted
    val name =
        if (isCountDown) R.string.dynamic_island_timer_title
        else R.string.dynamic_island_stopwatch_title

    val appLabel = resolveAppLabel(context, sbn.packageName)
    val fallbackIcon =
        Icon.Resource(
            resId =
                if (isCountDown) R.drawable.ic_dynamic_island_timer
                else R.drawable.ic_dynamic_island_stopwatch,
            contentDescription = ContentDescription.Resource(name),
        )

    return StopwatchPopupModel(
        icon = fallbackIcon,
        title = context.getString(name),
        subtitle = appLabel.takeUnless { it.isBlank() },
        baseElapsedRealtimeMs = chronometer.baseElapsedRealtimeMs,
        isRunning = running,
        elapsedTimeText =
            chronometer.elapsedText.takeUnless { running || chronometer.elapsedText.isBlank() },
        onOpen =
            sbn.notification.contentIntent.toActivityLaunchAction(
                activityStarter = activityStarter,
                activityIntentHelper = activityIntentHelper,
                lockscreenUserManager = lockscreenUserManager,
                keyguardStateController = keyguardStateController,
            ),
        actions =
            if (isCountDown) {
                notification.toTimerActions(
                    context,
                    running,
                    isOver = chronometer.baseElapsedRealtimeMs < SystemClock.elapsedRealtime(),
                )
            } else {
                notification.toStopwatchActions(context, running)
            },
        packageName = sbn.packageName,
        isCountDown = isCountDown,
    )
}

private fun NotificationEntry.isStopwatchCandidate(): Boolean {
    val notification = sbn.notification
    if (notification.contentIntent == null) {
        return false
    }
    if (notification.contentView == null) {
        return false
    }

    val searchText =
        buildString {
                append(sbn.packageName)
                append(' ')
                append(resolveAppLabel(context = null, packageName = sbn.packageName))
                append(' ')
                append(notification.contentIntent?.creatorPackage.orEmpty())
                append(' ')
                append(notification.extras.getCharSequence(Notification.EXTRA_TITLE) ?: "")
                append(' ')
                append(notification.extras.getCharSequence(Notification.EXTRA_TEXT) ?: "")
                append(' ')
                append(notification.extras.getCharSequence(Notification.EXTRA_SUB_TEXT) ?: "")
            }
            .lowercase(Locale.ROOT)

    val hasClockHint =
        searchText.contains("stopwatch") ||
            searchText.contains("deskclock") ||
            sbn.packageName.contains("clock", ignoreCase = true)

    return hasClockHint
}

private fun NotificationEntry.extractChronometerSnapshot(context: Context): ChronometerSnapshot? {
    val packageContext =
        runCatching { context.createPackageContext(sbn.packageName, Context.CONTEXT_RESTRICTED) }
            .getOrDefault(context)

    return sequenceOf(
            sbn.notification.contentView,
            sbn.notification.bigContentView,
            sbn.notification.headsUpContentView,
        )
        .filterNotNull()
        .mapNotNull { remoteViews ->
            val rootView =
                runCatching {
                        remoteViews.apply(packageContext, FrameLayout(packageContext))
                    }
                    .getOrNull()
                    ?: return@mapNotNull null
            val chronometer =
                rootView.findChronometer()
                    ?: return@mapNotNull rootView.findTimeText()?.let { time ->
                        // Some clock apps show a plain text while it is paused.
                        ChronometerSnapshot(
                            baseElapsedRealtimeMs = SystemClock.elapsedRealtime(),
                            isCountDown =
                                sbn.notification.channelId.orEmpty().contains("timer", true),
                            elapsedText = time,
                            isStarted = false,
                        )
                    }
            ChronometerSnapshot(
                baseElapsedRealtimeMs = chronometer.base,
                isCountDown = chronometer.isCountDown,
                elapsedText = chronometer.text?.toString().orEmpty(),
                isStarted = chronometer.isStarted(),
            )
        }
        .firstOrNull()
}

private fun View.findChronometer(): Chronometer? {
    if (this is Chronometer) {
        return this
    }
    if (this is ViewGroup) {
        for (index in 0 until childCount) {
            getChildAt(index).findChronometer()?.let { return it }
        }
    }
    return null
}

private val TimeText = Regex("""[-\u2212]?\p{Nd}{1,3}(:\p{Nd}{2}){1,2}""")

private fun View.findTimeText(): String? {
    if (this is TextView) {
        return text?.toString()?.trim()?.takeIf { TimeText.matches(it) }
    }
    if (this is ViewGroup) {
        for (index in 0 until childCount) {
            getChildAt(index).findTimeText()?.let { return it }
        }
    }
    return null
}

/** There is no getter for it. A chronometer outside of a window does not run even if started. */
private fun Chronometer.isStarted(): Boolean =
    runCatching {
            Chronometer::class.java.getDeclaredField("mStarted").run {
                isAccessible = true
                getBoolean(this@isStarted)
            }
        }
        .getOrDefault(true)

private data class ChronometerSnapshot(
    val baseElapsedRealtimeMs: Long,
    val isCountDown: Boolean,
    val elapsedText: String,
    val isStarted: Boolean,
)

private fun resolveAppLabel(context: Context?, packageName: String): String {
    val safeContext = context ?: return packageName
    return runCatching {
            val pm = safeContext.packageManager
            val appInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(appInfo)?.toString()
        }
        .getOrNull()
        ?.takeUnless { it.isBlank() }
        ?: packageName
}

/** The clock app names the buttons, their order tells what they do. */
private fun Notification.toTimerActions(
    context: Context,
    running: Boolean,
    isOver: Boolean,
): List<PopupActionModel> {
    val actions = actions.orEmpty()
    fun action(index: Int, fallback: Int, icon: Int?, emphasized: Boolean = false) =
        actions.getOrNull(index)?.let { action ->
            action.actionIntent?.toSendAction()?.let {
                PopupActionModel(
                    label = action.title?.toString() ?: context.getString(fallback),
                    onClick = it,
                    emphasized = emphasized,
                    icon = icon,
                    shortText = "+1",
                )
            }
        }

    val reset = R.string.dynamic_island_action_reset
    return when {
        // More than one timer, the only button resets all of them.
        actions.size == 1 -> listOfNotNull(action(0, reset, R.drawable.ic_dynamic_island_reset))
        running && isOver ->
            listOfNotNull(
                action(1, reset, icon = null),
                action(
                    0,
                    R.string.dynamic_island_action_stop,
                    R.drawable.ic_dynamic_island_dismiss,
                    emphasized = true,
                ),
            )
        running ->
            listOfNotNull(
                action(1, reset, icon = null),
                action(
                    0,
                    R.string.controls_media_button_pause,
                    R.drawable.ic_dynamic_island_pause,
                    emphasized = true,
                ),
            )
        else ->
            listOfNotNull(
                action(1, reset, R.drawable.ic_dynamic_island_reset),
                action(
                    0,
                    R.string.dynamic_island_action_resume,
                    R.drawable.ic_dynamic_island_play,
                    emphasized = true,
                ),
            )
    }
}

private fun Notification.toStopwatchActions(
    context: Context,
    running: Boolean,
): List<PopupActionModel> {
    val actions = actions.orEmpty()
    if (actions.isEmpty()) {
        return emptyList()
    }

    // The main button is the last one, at the edge of the card.
    fun action(index: Int, label: Int, icon: Int, emphasized: Boolean = false) =
        actions.getOrNull(index)?.actionIntent?.toSendAction()?.let {
            PopupActionModel(context.getString(label), it, emphasized, icon)
        }
    return if (running) {
        listOfNotNull(
            action(1, R.string.dynamic_island_action_lap, R.drawable.ic_dynamic_island_lap),
            action(
                0,
                R.string.controls_media_button_pause,
                R.drawable.ic_dynamic_island_pause,
                emphasized = true,
            ),
        )
    } else {
        listOfNotNull(
            action(1, R.string.dynamic_island_action_reset, R.drawable.ic_dynamic_island_reset),
            action(
                0,
                R.string.dynamic_island_action_resume,
                R.drawable.ic_dynamic_island_play,
                emphasized = true,
            ),
        )
    }
}
