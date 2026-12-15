package com.hyder.tudu.feature.settings

import androidx.compose.foundation.background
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.data.RawCaptureLogEntry
import com.hyder.tudu.shared.Temporal

/**
 * Full-screen dimmed backdrop + bottom-anchored Liquid Glass sheet displaying raw CIBC,
 * Google Wallet, and local Room outbox notification captures for transparent debugging.
 */
@Composable
fun RawNotificationLogSheet(
    entries: List<RawCaptureLogEntry>,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onFlushOutbox: () -> Unit,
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
                .fillMaxHeight(0.86f)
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
            // Drag Handle
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.textMuted.copy(alpha = 0.40f), CircleShape),
                )
            }

            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = "Raw Notification Capture Log",
                        style = AppTheme.typography.headlineSm.copy(color = colors.textPrimary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(
                        text = if (isLoading) {
                            "Loading captured alerts..."
                        } else {
                            "${entries.size} recent event${if (entries.size == 1) "" else "s"}"
                        },
                        style = AppTheme.typography.labelMd.tabular().copy(color = colors.textMuted),
                    )
                }
                TuduButton(
                    text = "Close",
                    style = TuduButtonStyle.GHOST,
                    onClick = onClose,
                )
            }

            // Quick Action Chips: Refresh & Flush Outbox
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TuduChip(
                    text = if (isLoading) "Refreshing..." else "Refresh",
                    style = TuduChipStyle.GLASS_PILL,
                    leadingGlyph = TuduIconGlyph.SYNC,
                    onClick = onRefresh,
                )
                TuduChip(
                    text = "Flush Outbox",
                    style = TuduChipStyle.NEUTRAL,
                    leadingGlyph = TuduIconGlyph.UPLOAD,
                    onClick = onFlushOutbox,
                )
            }

            // Entries List or Empty State
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (entries.isEmpty() && !isLoading) {
                    item(key = "raw_log_empty") {
                        TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                            BasicText(
                                text = "No notifications captured yet",
                                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            BasicText(
                                text = "Once Notification Access is enabled, CIBC Mobile Banking and Google Wallet alerts appear here along with local outbox delivery status.",
                                style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                            )
                        }
                    }
                } else {
                    items(entries, key = { "raw_${it.id}_${it.postedAtUtc}" }) { entry ->
                        RawCaptureEntryCard(entry = entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun RawCaptureEntryCard(entry: RawCaptureLogEntry) {
    val colors = AppTheme.colors
    val sourceBadge = when {
        entry.isLocalOnly -> "Local Outbox"
        entry.source.equals("CIBC", ignoreCase = true) -> "CIBC"
        entry.source.equals("WALLET", ignoreCase = true) ||
            entry.source.equals("GOOGLE_WALLET", ignoreCase = true) -> "Wallet"
        else -> entry.source.ifBlank { "Capture" }
    }
    val statusNormalized = entry.status.removePrefix("local_").trim()
    val statusUpper = statusNormalized.uppercase()
    val statusDotColor = when {
        statusUpper in setOf("ACCEPTED", "SENT", "APPROVED", "MATCHED") -> colors.financeSafe
        statusUpper in setOf("PENDING", "REVIEW", "RETRYING") -> colors.financeWarn
        statusUpper in setOf("FAILED", "DROPPED", "ERROR", "REDACTED", "IGNORED") -> colors.financeOver
        else -> colors.textMuted
    }
    val formattedTimestamp = remember(entry.postedAtUtc) {
        formatCaptureTimestamp(entry.postedAtUtc)
    }

    TuduMatteCard(
        containerColor = colors.bgSurfaceLow,
        contentPadding = 12.dp,
    ) {
        // Top row: Source badge + Status chip + Timestamp
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TuduChip(
                    text = sourceBadge,
                    style = TuduChipStyle.GLASS_PILL,
                )
                TuduChip(
                    text = statusNormalized.ifEmpty { "unknown" },
                    style = TuduChipStyle.NEUTRAL,
                    dotColor = statusDotColor,
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            BasicText(
                text = formattedTimestamp,
                style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                maxLines = 1,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Title
        if (!entry.title.isNullOrBlank()) {
            BasicText(
                text = entry.title,
                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
        }

        // Body
        if (!entry.body.isNullOrBlank()) {
            BasicText(
                text = entry.body,
                style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        // Package name (+ channel id)
        val pkgLine = buildString {
            append(entry.packageName)
            if (!entry.channelId.isNullOrBlank()) {
                append(" · ")
                append(entry.channelId)
            }
        }
        BasicText(
            text = pkgLine,
            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        if (entry.attemptCount > 0 || !entry.lastError.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            val detail = buildString {
                if (entry.attemptCount > 0) {
                    append("Attempts: ${entry.attemptCount}")
                }
                if (!entry.lastError.isNullOrBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(entry.lastError)
                }
            }
            BasicText(
                text = detail,
                style = AppTheme.typography.labelSm.tabular().copy(color = colors.financeWarn),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun formatCaptureTimestamp(epochMs: Long): String = runCatching {
    val isoDate = Temporal.computeLogicalDate(epochMs = epochMs, cutoffHour = 0)
    val shortDate = Temporal.formatShortDate(isoDate)
    val minuteOfDay = Temporal.localMinuteOfDay(epochMs = epochMs)
    val hh = (minuteOfDay / 60).toString().padStart(2, '0')
    val mm = (minuteOfDay % 60).toString().padStart(2, '0')
    val ss = (((epochMs / 1000L) % 60L) + 60L) % 60L
    "$shortDate · $hh:$mm:${ss.toString().padStart(2, '0')}"
}.getOrDefault(epochMs.toString())
