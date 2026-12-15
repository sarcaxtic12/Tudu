package com.hyder.tudu.feature.spend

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
import androidx.compose.ui.graphics.graphicsLayer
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
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.shared.Temporal

/**
 * Bottom-anchored Liquid Glass sheet displaying >90d historical transactions paged
 * seamlessly via Phase 2 `ArchivePager` (`ArchiveDomain.TRANSACTIONS`).
 */
@Composable
fun TransactionArchiveSheet(
    archiveState: SpendArchiveState,
    onLoadOlder: () -> Unit,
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
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = "Transaction Archive",
                        style = AppTheme.typography.headlineMd.copy(color = colors.textPrimary),
                    )
                    BasicText(
                        text = "Read-only server history beyond 90-day local window",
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
                if (archiveState.items.isEmpty() && !archiveState.isLoading) {
                    item(key = "archive_empty") {
                        TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                            BasicText(
                                text = if (archiveState.isOffline) "Archive unavailable offline" else "No archived transactions found",
                                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            BasicText(
                                text = archiveState.errorMessage
                                    ?: "Transactions older than 90 days are pruned locally and served on demand from your Tudu server.",
                                style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                            )
                        }
                    }
                } else {
                    items(archiveState.items, key = { "arch_${it.id}" }) { item ->
                        ArchivedTransactionRowCard(item = item)
                    }
                }

                item(key = "archive_pagination_footer") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (archiveState.items.isNotEmpty() && (archiveState.isOffline || archiveState.errorMessage != null)) {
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
                                    text = archiveState.errorMessage ?: "Offline — unable to load older pages",
                                    style = AppTheme.typography.labelSm.copy(color = colors.textSecondary),
                                )
                            }
                        }

                        if (archiveState.hasMore || archiveState.isLoading) {
                            TuduButton(
                                text = if (archiveState.isLoading) "Loading older..." else "Load Older",
                                style = TuduButtonStyle.SECONDARY_GLASS,
                                enabled = !archiveState.isLoading,
                                onClick = onLoadOlder,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchivedTransactionRowCard(item: ArchivedTransactionItem) {
    val colors = AppTheme.colors
    val isRefund = item.entryType == "REFUND_CREDIT"

    TuduMatteCard(
        containerColor = colors.bgSurfaceLow,
        contentPadding = 14.dp,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (isRefund) 0.72f else 1f },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                BasicText(
                    text = item.merchantName,
                    style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val dateStr = if (item.logicalDate.isNotBlank()) {
                    Temporal.formatShortDate(item.logicalDate)
                } else {
                    ""
                }
                BasicText(
                    text = buildString {
                        if (dateStr.isNotEmpty()) {
                            append(dateStr)
                            append(" · ")
                        }
                        append(item.category)
                        if (item.source.isNotBlank()) {
                            append(" · ")
                            append(item.source)
                        }
                    },
                    style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!item.notes.isNullOrBlank()) {
                    BasicText(
                        text = item.notes,
                        style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.isExcludedLarge || isRefund) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isRefund) {
                            TuduChip(text = "Refund", style = TuduChipStyle.NEUTRAL)
                        }
                        if (item.isExcludedLarge) {
                            TuduChip(text = "Excluded Large", style = TuduChipStyle.NEUTRAL)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))
            val amountText = if (isRefund) {
                "+${formatCadMinor(item.homeAmountMinor)}"
            } else {
                "-${formatCadMinor(item.homeAmountMinor)}"
            }
            BasicText(
                text = amountText,
                style = AppTheme.typography.titleMd.tabular().copy(
                    color = if (isRefund) colors.financeSafe else colors.textPrimary,
                ),
            )
        }
    }
}
