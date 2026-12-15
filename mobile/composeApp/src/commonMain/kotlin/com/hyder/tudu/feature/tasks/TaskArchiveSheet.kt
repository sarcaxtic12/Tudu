package com.hyder.tudu.feature.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.data.TaskItem
import com.hyder.tudu.shared.TaskLifecycleEngine
import kotlin.math.max

/**
 * Midnight Auto-Archive & Reference-Class Calibration Sheet.
 * - Shows Estimated vs. Actual horizontal comparison bars EXCLUSIVELY for tasks run in Tab 2.
 * - Bridges seamlessly beyond the 90-day local Room window using Phase 2 ArchivePager
 *   with a calm offline footer pill when unreachable.
 */
@Composable
fun TaskArchiveSheet(
    localArchivedTasks: List<TaskItem>,
    remoteItems: List<RemoteArchivedTaskItem>,
    remoteHasMore: Boolean,
    remoteLoading: Boolean,
    remoteOffline: Boolean,
    remoteError: String?,
    onLoadMoreRemote: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = AppTheme.colors
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = onClose,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgOuter.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.82f)
                .liquidGlassSurface(
                    shape = AppTheme.shapes.sheetTop,
                    baseColor = colors.bgSurface1.copy(alpha = 0.96f),
                    rimColor = colors.borderGlassRim,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.textMuted.copy(alpha = 0.4f), CircleShape),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    BasicText(
                        text = "Archive & Calibration",
                        style = AppTheme.typography.headlineMd.copy(color = colors.textPrimary),
                    )
                    BasicText(
                        text = "Est vs. Actual shown for tasks executed in Focus",
                        style = AppTheme.typography.labelMd.copy(color = colors.textMuted),
                    )
                }
                TuduButton(
                    text = "Done",
                    style = TuduButtonStyle.GHOST,
                    onClick = onClose,
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (localArchivedTasks.isEmpty() && remoteItems.isEmpty()) {
                    item {
                        TuduMatteCard {
                            BasicText(
                                text = "No archived tasks yet",
                                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            BasicText(
                                text = "Completed tasks stay crossed out in Today until your logical day cutoff, then archive here automatically.",
                                style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                            )
                        }
                    }
                } else {
                    items(localArchivedTasks, key = { "local_${it.id}" }) { task ->
                        ArchivedTaskCalibrationCard(task = task)
                    }
                }

                // Remote >90-day ArchivePager section
                if (remoteItems.isNotEmpty()) {
                    item {
                        BasicText(
                            text = "SERVER HISTORY (>90 DAYS)",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    items(remoteItems, key = { "remote_${it.id}" }) { remote ->
                        TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BasicText(
                                    text = remote.title,
                                    style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                                    modifier = Modifier.weight(1f),
                                )
                                remote.completedLogicalDate?.let { d ->
                                    BasicText(
                                        text = d,
                                        style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (remoteOffline || remoteError != null) {
                            Row(
                                modifier = Modifier
                                    .clip(AppTheme.shapes.pill)
                                    .background(colors.bgSurface2, AppTheme.shapes.pill)
                                    .border(1.dp, colors.borderHairline, AppTheme.shapes.pill)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TuduIcon(glyph = TuduIconGlyph.ARCHIVE, tint = colors.textMuted, size = 14.dp)
                                BasicText(
                                    text = remoteError ?: "Offline — showing 90-day local archive",
                                    style = AppTheme.typography.labelSm.copy(color = colors.textSecondary),
                                )
                            }
                        }
                        if (remoteHasMore) {
                            TuduButton(
                                text = if (remoteLoading) "Loading older archive..." else "Load older history (>90 days)",
                                style = TuduButtonStyle.SECONDARY_GLASS,
                                enabled = !remoteLoading,
                                onClick = onLoadMoreRemote,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchivedTaskCalibrationCard(task: TaskItem) {
    val colors = AppTheme.colors
    TuduMatteCard(containerColor = colors.bgSurfaceLow) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = task.title,
                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                modifier = Modifier.weight(1f),
            )
            task.completedLogicalDate?.let { date ->
                BasicText(
                    text = TasksViewModel.formatHeaderDate(date),
                    style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                )
            }
        }

        // Calibration paired horizontal bar EXCLUSIVELY for tasks run in Tab 2
        if (task.hasFocusSessions) {
            val estSec = (task.estimatedSec ?: 0).toLong()
            val actSec = task.actualFocusSec
            val maxSec = max(1L, max(estSec, actSec))
            val estFrac = (estSec.toFloat() / maxSec.toFloat()).coerceIn(0f, 1f)
            val actFrac = (actSec.toFloat() / maxSec.toFloat()).coerceIn(0f, 1f)
            val isOverEstimate = estSec > 0L && actSec > estSec

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = if (estSec > 0L) {
                        "Est ${TaskLifecycleEngine.formatDurationCompact(estSec)} vs Act ${TaskLifecycleEngine.formatDurationCompact(actSec)}"
                    } else {
                        "Focus logged ${TaskLifecycleEngine.formatDurationCompact(actSec)}"
                    },
                    style = AppTheme.typography.labelMd.tabular().copy(color = colors.textSecondary),
                )
                if (estSec > 0L) {
                    val delta = actSec - estSec
                    val sign = if (delta >= 0L) "+" else "-"
                    val deltaText = "$sign${TaskLifecycleEngine.formatDurationCompact(kotlin.math.abs(delta))}"
                    TuduChip(
                        text = deltaText,
                        style = if (isOverEstimate) TuduChipStyle.PRIORITY_PIN else TuduChipStyle.NEUTRAL,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            if (estSec > 0L) {
                CalibrationBarRow(label = "Est", fraction = estFrac, barColor = colors.accentPrimary)
                Spacer(modifier = Modifier.height(4.dp))
            }
            CalibrationBarRow(
                label = "Act",
                fraction = actFrac,
                barColor = if (isOverEstimate) colors.financeWarn else colors.timerActive,
            )
        } else if (task.tags.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                task.tags.take(2).forEach { tag ->
                    TuduChip(text = tag, style = TuduChipStyle.NEUTRAL)
                }
            }
        }
    }
}

@Composable
private fun CalibrationBarRow(
    label: String,
    fraction: Float,
    barColor: androidx.compose.ui.graphics.Color,
) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicText(
            text = label,
            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
            modifier = Modifier.width(26.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(CircleShape)
                .background(colors.bgSurface3, CircleShape),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0.03f, 1f))
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(barColor, CircleShape),
            )
        }
    }
}
