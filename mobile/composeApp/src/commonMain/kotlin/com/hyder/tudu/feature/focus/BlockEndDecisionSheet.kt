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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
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
 * Obsidian Charcoal Block-End Decision Sheet matching Stitch `07_focus_work_segmenter`:
 *  1. `Overtime +MM:SS` badge (`alertContainer`/`alertAccent`), `Block X complete` headline,
 *     linked task subtitle, and up-next / Break Bank preview.
 *  2. Two side-by-side frosted dropdown pills (`Extend +5m` with Shift/Trim switcher; `Adjust`).
 *  3. Full-width monochrome primary CTA (`Complete & Take Xm Break`).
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
    blockOrdinal: Int? = null,
    breakBankMinutes: Int = remainingBreaksMinutes,
) {
    val colors = AppTheme.colors
    val overtimeText = TaskLifecycleEngine.formatTimerClock(activeBlock.overtimeSec, isOvertime = true)
    val headlineText = when {
        activeBlock.kind == SegmentKind.BREAK -> "Break complete"
        blockOrdinal != null -> "Block $blockOrdinal complete"
        else -> "Block complete"
    }
    val primaryCtaLabel = when {
        nextBlock == null -> "Complete Session"
        nextBlock.kind == SegmentKind.BREAK -> "Complete & Take ${nextBlock.plannedMinutes}m Break"
        else -> "Complete & Start ${nextBlock.title.take(18)}"
    }
    val nextPreviewText = buildString {
        if (nextBlock != null) {
            append("Next: ")
            append(
                if (nextBlock.kind == SegmentKind.BREAK) {
                    "${nextBlock.plannedMinutes}m Break"
                } else {
                    "${nextBlock.title} (${nextBlock.plannedMinutes}m)"
                },
            )
        } else {
            append("Final block of today's schedule")
        }
        if (breakBankMinutes > 0) {
            append(" · Break Bank ${breakBankMinutes}m")
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgOuter.copy(alpha = if (colors.isDark) 0.56f else 0.36f))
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
                .navigationBarsPadding()
                .padding(horizontal = AppTheme.spacing.pageHorizontal, vertical = 16.dp)
                .liquidGlassSurface(
                    shape = AppTheme.shapes.sheetOuter,
                    baseColor = colors.bgSurface1.copy(alpha = 0.94f),
                    rimColor = colors.borderOutline,
                    borderWidth = 2.dp,
                )
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Row 1: Overtime Pill + Block Complete Headline + Linked Task Subtitle
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.alertContainer, CircleShape)
                        .border(1.dp, colors.alertAccent.copy(alpha = 0.35f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    BasicText(
                        text = "Overtime $overtimeText",
                        style = AppTheme.typography.labelSm.tabular().copy(color = colors.alertAccent),
                    )
                }

                BasicText(
                    text = headlineText,
                    style = AppTheme.typography.headlineMd.copy(color = colors.textHero),
                )

                BasicText(
                    text = activeBlock.title,
                    style = AppTheme.typography.titleMd.copy(color = colors.textSecondary),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                BasicText(
                    text = nextPreviewText,
                    style = AppTheme.typography.bodySm.tabular().copy(color = colors.textMuted),
                )
            }

            // Row 2: Two side-by-side Frosted Dropdown Pills (opening upward cleanly)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TuduDropdownPill(
                    label = "Extend +5m",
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
