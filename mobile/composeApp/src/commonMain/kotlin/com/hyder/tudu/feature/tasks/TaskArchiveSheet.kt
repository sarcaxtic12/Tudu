package com.hyder.tudu.feature.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduFloatingSheetModal
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.data.TaskItem
import com.hyder.tudu.shared.TaskLifecycleEngine
import com.hyder.tudu.tactile.compose.glass.curvedScrollEdgeFade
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
    val listState = rememberLazyListState()

    TuduFloatingSheetModal(
        onDismiss = onClose,
        maxHeightFraction = 0.82f,
    ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = "Archive & Calibration",
                        style = AppTheme.typography.headlineMd.copy(color = colors.textPrimary),
                    )
                    BasicText(
                        text = "Est vs. Actual shown for tasks executed in Focus",
                        style = AppTheme.typography.labelMd.copy(color = colors.textMuted),
                    )
                }
                TuduPill(
                    onClick = onClose,
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.GLASS,
                    label = "Done",
                    animationPreset = PillAnimationPreset.POP,
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .curvedScrollEdgeFade(lazyListState = listState),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (localArchivedTasks.isEmpty() && remoteItems.isEmpty()) {
                    item(key = "archive_empty", contentType = "empty") {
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
                    items(localArchivedTasks, key = { "local_${it.id}" }, contentType = { "local_task" }) { task ->
                        ArchivedTaskCalibrationCard(task = task)
                    }
                }

                // Remote >90-day ArchivePager section
                if (remoteItems.isNotEmpty()) {
                    item(key = "archive_remote_header", contentType = "section_header") {
                        BasicText(
                            text = "SERVER HISTORY (>90 DAYS)",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    items(remoteItems, key = { "remote_${it.id}" }, contentType = { "remote_task" }) { remote ->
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

                item(key = "archive_footer", contentType = "footer") {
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
