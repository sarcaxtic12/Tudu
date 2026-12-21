package com.hyder.tudu.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduFloatingSheetModal
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.pillMotionFeedback
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.core.designsystem.verticalScrollFadeMask
import com.hyder.tudu.data.RawCaptureLogEntry
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.tactile.compose.motion.LocalTactileHaptics
import com.hyder.tudu.tactile.compose.motion.LocalTactileReducedMotion
import com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.toComposeSpec
import com.hyder.tudu.tactile.haptics.HapticToken

/**
 * Full-screen dimmed backdrop + bottom-anchored Liquid Glass sheet displaying raw CIBC,
 * Google Wallet, and local Room outbox notification captures for transparent debugging.
 * Tap any capture card to expand full untruncated payload text and diagnostic metadata.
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
    val listState = rememberLazyListState()
    var expandedEntryKey by remember { mutableStateOf<String?>(null) }

    TuduFloatingSheetModal(
        onDismiss = onClose,
        maxHeightFraction = 0.86f,
        showDragHandle = false,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 14.dp),
    ) {
        // Header Row: mirrors TaskComposerCard concentric top-right TuduPillSize.SM alignment
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 36.dp),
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
                        "${entries.size} recent event${if (entries.size == 1) "" else "s"} · tap to inspect"
                    },
                    style = AppTheme.typography.labelMd.tabular().copy(color = colors.textMuted),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            TuduPill(
                onClick = onClose,
                size = TuduPillSize.SM,
                variant = TuduPillVariant.GLASS,
                label = "Close",
                animationPreset = PillAnimationPreset.POP,
                compactVerticalApron = true,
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
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScrollFadeMask(
                    fadeTop = { listState.canScrollBackward },
                    fadeBottom = { listState.canScrollForward },
                ),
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
                    val entryKey = "raw_${entry.id}_${entry.postedAtUtc}"
                    val isExpanded = expandedEntryKey == entryKey
                    RawCaptureEntryCard(
                        entry = entry,
                        expanded = isExpanded,
                        onToggleExpand = {
                            expandedEntryKey = if (isExpanded) null else entryKey
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RawCaptureEntryCard(
    entry: RawCaptureLogEntry,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
) {
    val colors = AppTheme.colors
    val animationEngine = LocalTuduAnimationEngine.current
    val reducedMotion = LocalTactileReducedMotion.current || AppTheme.motion.reducedMotion
    val tactileHaptics = LocalTactileHaptics.current
    val interactionSource = remember(entry.id, entry.postedAtUtc) { MutableInteractionSource() }
    val sizeSpec = animationEngine.lists.placementSpring.toComposeSpec<IntSize>(reducedMotion)
    val fadeSpec = animationEngine.popups.enterFadeSpring.toComposeSpec<Float>(reducedMotion)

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
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = sizeSpec)
            .pillMotionFeedback(
                interactionSource = interactionSource,
                preset = PillAnimationPreset.SETTLE,
                shape = AppTheme.shapes.card,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    tactileHaptics.perform(HapticToken.PRESS_GLASS)
                    onToggleExpand()
                },
            ),
        containerColor = colors.bgSurfaceLow,
        contentPadding = 12.dp,
    ) {
        // Top row: Source badge + Status chip + Timestamp + Expand chevron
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = formattedTimestamp,
                    style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                    maxLines = 1,
                )
                TuduIcon(
                    glyph = if (expanded) TuduIconGlyph.CHEVRON_UP else TuduIconGlyph.CHEVRON_DOWN,
                    tint = colors.textMuted,
                    size = 14.dp,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Title
        if (!entry.title.isNullOrBlank()) {
            BasicText(
                text = entry.title,
                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
        }

        // Body
        if (!entry.body.isNullOrBlank()) {
            BasicText(
                text = entry.body,
                style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                maxLines = if (expanded) Int.MAX_VALUE else 4,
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
            maxLines = if (expanded) Int.MAX_VALUE else 1,
            overflow = TextOverflow.Ellipsis,
        )

        if (!expanded && (entry.attemptCount > 0 || !entry.lastError.isNullOrBlank())) {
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

        // Expanded full diagnostic metadata block
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = sizeSpec) + fadeIn(animationSpec = fadeSpec),
            exit = shrinkVertically(animationSpec = sizeSpec) + fadeOut(animationSpec = fadeSpec),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(AppTheme.shapes.subCard)
                    .background(colors.bgSurface2, AppTheme.shapes.subCard)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RawCaptureDetailRow(label = "Event ID", value = entry.id)
                RawCaptureDetailRow(label = "Source", value = entry.source.ifBlank { "unknown" })
                RawCaptureDetailRow(
                    label = "Delivery",
                    value = if (entry.isLocalOnly) "Local Room outbox" else "Synced on server",
                )
                RawCaptureDetailRow(label = "Raw status", value = entry.status.ifBlank { "unknown" })
                RawCaptureDetailRow(label = "Package", value = entry.packageName)
                if (!entry.channelId.isNullOrBlank()) {
                    RawCaptureDetailRow(label = "Channel", value = entry.channelId)
                }
                RawCaptureDetailRow(label = "Posted UTC", value = "${entry.postedAtUtc} ms")
                if (entry.payloadSha256.isNotBlank()) {
                    RawCaptureDetailRow(label = "Payload SHA-256", value = entry.payloadSha256)
                }
                if (!entry.linkedTransactionId.isNullOrBlank()) {
                    RawCaptureDetailRow(label = "Linked transaction", value = entry.linkedTransactionId)
                }
                if (entry.attemptCount > 0) {
                    RawCaptureDetailRow(label = "Attempts", value = entry.attemptCount.toString())
                }
                if (!entry.lastError.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.borderHairline),
                    )
                    BasicText(
                        text = "Last error",
                        style = AppTheme.typography.labelSm.copy(color = colors.financeWarn),
                    )
                    BasicText(
                        text = entry.lastError,
                        style = AppTheme.typography.monoSm.copy(color = colors.financeOver),
                    )
                }
            }
        }
    }
}

@Composable
private fun RawCaptureDetailRow(
    label: String,
    value: String,
) {
    val colors = AppTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        BasicText(
            text = label,
            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
        )
        BasicText(
            text = value,
            style = AppTheme.typography.monoSm.copy(color = colors.textPrimary),
        )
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
