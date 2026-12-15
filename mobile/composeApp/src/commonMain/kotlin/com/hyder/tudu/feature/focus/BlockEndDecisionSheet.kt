package com.hyder.tudu.feature.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduDropdownPill
import com.hyder.tudu.core.designsystem.TuduSegmentedSwitcher
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.shared.BlockEndAction
import com.hyder.tudu.shared.ExtendScheduleMode
import com.hyder.tudu.shared.ScheduledBlock
import com.hyder.tudu.shared.SegmentKind
import com.hyder.tudu.shared.TaskLifecycleEngine

private enum class ExtendChoice(val label: String) {
    PLUS_5("+5 min"),
    PLUS_10("+10 min"),
    PLUS_15("+15 min"),
    KEEP_GOING("Keep Going (Stopwatch)"),
}

private enum class AdjustChoice(val label: String) {
    SKIP_BREAK("Skip next break"),
    RESIZE_NEXT_SHORTER("Resize next (-10m)"),
    RESIZE_NEXT_LONGER("Resize next (+10m)"),
    END_SESSION_EARLY("End session early"),
}

/**
 * Compact 3-Row Bottom-Anchored Liquid Glass Block-End Decision Sheet
 * modeled directly on Stitch's `tudu_block_end_decision_sheet/code.html`:
 *  1. Read-only header with muted amber `+MM:SS` overtime pill & break-bank preview.
 *  2. Two side-by-side frosted dropdown pills (`Extend` with +5/+10/+15/Keep Going + Shift|Trim toggle; `Adjust`).
 *  3. One full-width monochrome primary CTA.
 */
@Composable
fun BlockEndDecisionSheet(
    activeBlock: ScheduledBlock,
    nextBlock: ScheduledBlock?,
    nextWorkBlock: ScheduledBlock?,
    remainingBreaksMinutes: Int,
    extendScheduleMode: ExtendScheduleMode,
    onExtendScheduleModeChange: (ExtendScheduleMode) -> Unit,
    onAction: (BlockEndAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val overtimeText = TaskLifecycleEngine.formatTimerClock(activeBlock.overtimeSec, isOvertime = true)
    val primaryCtaLabel = when {
        nextBlock == null -> "Complete Session"
        nextBlock.kind == SegmentKind.BREAK -> "Complete & Take ${nextBlock.plannedMinutes}m Break"
        else -> "Complete & Start ${nextBlock.title.take(18)}"
    }
    val nextPreviewText = buildString {
        if (nextBlock != null) {
            append("Up next: ")
            append(if (nextBlock.kind == SegmentKind.BREAK) "${nextBlock.plannedMinutes}m Break" else "${nextBlock.title} (${nextBlock.plannedMinutes}m)")
        } else {
            append("Final block of today's schedule")
        }
        if (remainingBreaksMinutes > 0) {
            append(" · ${remainingBreaksMinutes}m breaks left")
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgOuter.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}, // Consume backdrop touches so sheet stays calm and intentional
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlassSurface(
                    shape = AppTheme.shapes.sheetTop,
                    baseColor = colors.bgSurface1.copy(alpha = 0.92f),
                    rimColor = colors.borderGlassRim,
                )
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Centered grab handle
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.textSecondary.copy(alpha = 0.30f), CircleShape),
                )
            }

            // Row 1: Read-only Context Header + Overtime Amber Badge + Up-next Preview
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BasicText(
                            text = if (activeBlock.kind == SegmentKind.BREAK) "Break Complete" else "Block Complete",
                            style = AppTheme.typography.labelSm.copy(color = colors.textSecondary),
                        )
                        BasicText(
                            text = activeBlock.title,
                            style = AppTheme.typography.headlineMd.copy(color = colors.textHero),
                        )
                    }

                    // Muted Amber Overtime Pill
                    Box(
                        modifier = Modifier
                            .clip(AppTheme.shapes.pill)
                            .background(colors.bgSurface2.copy(alpha = 0.80f), AppTheme.shapes.pill)
                            .border(1.dp, colors.financeWarn.copy(alpha = 0.32f), AppTheme.shapes.pill)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        BasicText(
                            text = overtimeText,
                            style = AppTheme.typography.labelMd.tabular().copy(color = colors.financeWarn),
                        )
                    }
                }

                BasicText(
                    text = nextPreviewText,
                    style = AppTheme.typography.bodySm.tabular().copy(color = colors.textSecondary),
                )
            }

            // Row 2: Two side-by-side Frosted Dropdown Pills (opening upward cleanly)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TuduDropdownPill(
                    label = "Extend",
                    options = ExtendChoice.entries,
                    optionLabel = { it.label },
                    onSelect = { choice ->
                        when (choice) {
                            ExtendChoice.PLUS_5 -> onAction(BlockEndAction.Extend(5, extendScheduleMode))
                            ExtendChoice.PLUS_10 -> onAction(BlockEndAction.Extend(10, extendScheduleMode))
                            ExtendChoice.PLUS_15 -> onAction(BlockEndAction.Extend(15, extendScheduleMode))
                            ExtendChoice.KEEP_GOING -> onAction(BlockEndAction.KeepGoingStopwatch)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    openUpward = true,
                    fillWidth = true,
                    popoverWidth = 236.dp,
                    footerContent = {
                        TuduSegmentedSwitcher(
                            options = ExtendScheduleMode.entries,
                            selectedOption = extendScheduleMode,
                            onSelect = onExtendScheduleModeChange,
                            labelFor = {
                                when (it) {
                                    ExtendScheduleMode.SHIFT_DAY -> "Shift day"
                                    ExtendScheduleMode.TRIM_NEXT -> "Trim next"
                                }
                            },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                            compactRectangular = true,
                        )
                    },
                )

                val nextWorkPlannedMin = nextWorkBlock?.plannedMinutes ?: 30
                TuduDropdownPill(
                    label = "Adjust",
                    options = AdjustChoice.entries,
                    optionLabel = { it.label },
                    onSelect = { choice ->
                        when (choice) {
                            AdjustChoice.SKIP_BREAK -> onAction(BlockEndAction.CompleteAndAdvance(skipNextBreak = true))
                            AdjustChoice.RESIZE_NEXT_SHORTER -> onAction(BlockEndAction.ResizeNext((nextWorkPlannedMin - 10).coerceAtLeast(5)))
                            AdjustChoice.RESIZE_NEXT_LONGER -> onAction(BlockEndAction.ResizeNext((nextWorkPlannedMin + 10).coerceAtMost(120)))
                            AdjustChoice.END_SESSION_EARLY -> onAction(BlockEndAction.EndSessionEarly)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    openUpward = true,
                    fillWidth = true,
                    popoverWidth = 224.dp,
                )
            }

            // Row 3: Primary Full-Width Monochrome CTA Pill
            TuduButton(
                text = primaryCtaLabel,
                style = TuduButtonStyle.PRIMARY_MONOCHROME,
                onClick = { onAction(BlockEndAction.CompleteAndAdvance(skipNextBreak = false)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
