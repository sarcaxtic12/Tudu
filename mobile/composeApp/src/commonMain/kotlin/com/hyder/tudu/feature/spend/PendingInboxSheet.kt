package com.hyder.tudu.feature.spend

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduDropdown
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSwitch
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.data.CORE_SPEND_CATEGORIES
import com.hyder.tudu.shared.CurrencyCode
import com.hyder.tudu.shared.MoneyFormatter
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.tactile.compose.motion.TuduRollingNumberText
import kotlin.math.roundToInt

/**
 * Full-screen dimmed backdrop + bottom-anchored Liquid Glass sheet for reviewing:
 * 1. Possible Duplicates / Review Pairs (side-by-side CIBC vs. Google Wallet diff cards).
 * 2. Pending Captures (with inline category assignment, large-purchase badge, and 1-tap Approve/Exclude/Dismiss).
 */
@Composable
fun PendingInboxSheet(
    pendingCount: Int,
    reviewPairs: List<PendingReviewPairItem>,
    pendingItems: List<SpendTransactionItem>,
    onApproveAll: () -> Unit,
    onRefresh: () -> Unit,
    onMergePair: (String) -> Unit,
    onKeepBothPair: (String) -> Unit,
    onDismissPair: (String) -> Unit,
    onApproveItem: (txIdBytes: ByteArray, category: String?, isExcludedLarge: Boolean?, saveMerchantRule: Boolean) -> Unit,
    onDismissItem: (txIdBytes: ByteArray) -> Unit,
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
                .fillMaxHeight(0.88f)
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
            // Centered drag handle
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

            // Header Row: "Pending Review (N)" + 1-tap "Approve All" + Close
            var previousPendingCount by remember { mutableIntStateOf(pendingCount) }
            val pendingRollDirection = pendingCount.compareTo(previousPendingCount)
            SideEffect { previousPendingCount = pendingCount }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(
                            text = "Pending Review (",
                            style = AppTheme.typography.headlineMd.tabular().copy(color = colors.textPrimary),
                        )
                        TuduRollingNumberText(
                            value = pendingCount.toString(),
                            numericDirection = pendingRollDirection,
                            style = AppTheme.typography.headlineMd,
                            color = colors.textPrimary,
                        )
                        BasicText(
                            text = ")",
                            style = AppTheme.typography.headlineMd.tabular().copy(color = colors.textPrimary),
                        )
                    }
                    BasicText(
                        text = "Review captures & duplicate pairs before posting",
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

            // Action Bar: Approve All + Refresh
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TuduButton(
                    text = "Approve All",
                    style = TuduButtonStyle.PRIMARY_MONOCHROME,
                    leadingGlyph = TuduIconGlyph.CHECK,
                    enabled = pendingItems.isNotEmpty(),
                    onClick = onApproveAll,
                    modifier = Modifier.weight(1f),
                )
                TuduButton(
                    text = "Refresh",
                    style = TuduButtonStyle.SECONDARY_GLASS,
                    leadingGlyph = TuduIconGlyph.SYNC,
                    onClick = onRefresh,
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (reviewPairs.isEmpty() && pendingItems.isEmpty()) {
                    item(key = "inbox_empty") {
                        TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                            BasicText(
                                text = "Inbox is clear",
                                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            BasicText(
                                text = "Captured CIBC, Google Wallet, and CSV imports will appear here for calm 1-tap approval.",
                                style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                            )
                        }
                    }
                }

                // Section 1: Possible Duplicates / Review Pairs
                if (reviewPairs.isNotEmpty()) {
                    item(key = "section_pairs_header") {
                        BasicText(
                            text = "POSSIBLE DUPLICATES (${reviewPairs.size})",
                            style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                        )
                    }

                    items(reviewPairs, key = { "pair_${it.pairId}" }) { pair ->
                        ReviewPairDiffCard(
                            pair = pair,
                            onMerge = { onMergePair(pair.pairId) },
                            onKeepBoth = { onKeepBothPair(pair.pairId) },
                            onDismiss = { onDismissPair(pair.pairId) },
                        )
                    }
                }

                // Section 2: Pending Captures
                if (pendingItems.isNotEmpty()) {
                    item(key = "section_pending_header") {
                        BasicText(
                            text = "PENDING CAPTURES (${pendingItems.size})",
                            style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                            modifier = Modifier.padding(top = if (reviewPairs.isNotEmpty()) 4.dp else 0.dp),
                        )
                    }

                    items(pendingItems, key = { "pending_${it.idHex}" }) { item ->
                        PendingCaptureCard(
                            item = item,
                            onApprove = { cat, exclude, saveRule ->
                                onApproveItem(item.idBytes, cat, exclude, saveRule)
                            },
                            onDismiss = { onDismissItem(item.idBytes) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReviewPairDiffCard(
    pair: PendingReviewPairItem,
    currency: CurrencyCode = CurrencyCode.CAD,
    onMerge: () -> Unit,
    onKeepBoth: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AppTheme.colors
    val confidencePct = (pair.confidenceScore * 100.0).roundToInt().coerceIn(0, 100)
    val hasHoldWarning = pair.primaryTx?.holdWarning == true || pair.secondaryTx?.holdWarning == true

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppTheme.shapes.card)
            .background(colors.bgSurface1, AppTheme.shapes.card)
            .border(1.dp, colors.alertAccent.copy(alpha = 0.45f), AppTheme.shapes.card)
            .padding(AppTheme.spacing.cardPadding),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                TuduIcon(glyph = TuduIconGlyph.MERGE, tint = colors.alertAccent, size = 15.dp)
                BasicText(
                    text = "Possible Duplicate (CIBC vs Wallet) · $confidencePct%",
                    style = AppTheme.typography.labelMd.tabular().copy(color = colors.alertAccent),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hasHoldWarning) {
                TuduPill(
                    onClick = null,
                    size = TuduPillSize.SM,
                    variant = TuduPillVariant.TONAL,
                    leadingGlyph = TuduIconGlyph.WARNING,
                    label = "Hold",
                    contentColor = colors.alertAccent,
                )
            }
        }

        if (pair.matchReason.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            BasicText(
                text = pair.matchReason,
                style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Side-by-side CIBC vs. Google Wallet diff tiles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PairCandidateTile(
                roleLabel = "PRIMARY",
                tx = pair.primaryTx,
                fallbackId = pair.primaryId,
                currency = currency,
                modifier = Modifier.weight(1f),
            )
            PairCandidateTile(
                roleLabel = "SECONDARY",
                tx = pair.secondaryTx,
                fallbackId = pair.secondaryId,
                currency = currency,
                modifier = Modifier.weight(1f),
            )
        }

        if (hasHoldWarning) {
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(
                text = "Gas/transit provisional hold detected — verify final posted amount before merging.",
                style = AppTheme.typography.labelSm.copy(color = colors.alertAccent),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TuduButton(
                text = "Merge",
                style = TuduButtonStyle.PRIMARY_MONOCHROME,
                leadingGlyph = TuduIconGlyph.MERGE,
                onClick = onMerge,
                modifier = Modifier.weight(1f),
            )
            TuduButton(
                text = "Keep Both",
                style = TuduButtonStyle.SECONDARY_GLASS,
                onClick = onKeepBoth,
            )
            TuduButton(
                text = "Dismiss",
                style = TuduButtonStyle.GHOST,
                onClick = onDismiss,
            )
        }
    }
}

@Composable
private fun PairCandidateTile(
    roleLabel: String,
    tx: SpendTransactionItem?,
    fallbackId: String,
    currency: CurrencyCode = CurrencyCode.CAD,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    Column(
        modifier = modifier
            .clip(AppTheme.shapes.subCard)
            .background(colors.bgSurface2, AppTheme.shapes.subCard)
            .border(1.dp, colors.borderHairline, AppTheme.shapes.subCard)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = tx?.sourceLabel ?: roleLabel,
                style = AppTheme.typography.labelSm.copy(color = colors.priorityAccent),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicText(
            text = tx?.merchantName ?: fallbackId.take(8),
            style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        BasicText(
            text = tx?.let { MoneyFormatter.format(it.homeAmountMinor, currency, includeCode = true) } ?: "—",
            style = AppTheme.typography.labelLg.tabular().copy(color = colors.textPrimary),
        )
        BasicText(
            text = tx?.let { Temporal.formatShortDate(it.logicalDate) } ?: "",
            style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
        )
    }
}

@Composable
internal fun PendingCaptureCard(
    item: SpendTransactionItem,
    currency: CurrencyCode = CurrencyCode.CAD,
    onApprove: (category: String?, isExcludedLarge: Boolean?, saveMerchantRule: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AppTheme.colors
    var selectedCategory by remember(item.idHex) { mutableStateOf(item.category) }
    var saveRule by remember(item.idHex) { mutableStateOf(false) }

    TuduMatteCard(containerColor = colors.bgSurface1) {
        // Top row: Merchant + Formatted Amount
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                BasicText(
                    text = item.merchantName,
                    style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TuduPill(
                        onClick = null,
                        size = TuduPillSize.SM,
                        variant = TuduPillVariant.TONAL,
                        label = item.sourceLabel,
                    )
                    BasicText(
                        text = Temporal.formatShortDate(item.logicalDate),
                        style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                    )
                    if (item.largePurchaseFlagged || item.isExcludedLarge) {
                        TuduPill(
                            onClick = null,
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.TONAL,
                            leadingGlyph = TuduIconGlyph.EXCLUDE,
                            label = "Large Purchase",
                            contentColor = colors.priorityAccent,
                        )
                    }
                    if (item.holdWarning) {
                        TuduPill(
                            onClick = null,
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.TONAL,
                            leadingGlyph = TuduIconGlyph.WARNING,
                            label = "Hold",
                            contentColor = colors.alertAccent,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))
            BasicText(
                text = MoneyFormatter.format(item.homeAmountMinor, currency, includeCode = true),
                style = AppTheme.typography.titleLg.tabular().copy(color = colors.textPrimary),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Inline category selector + Remember merchant rule switch
        TuduDropdown(
            selected = selectedCategory,
            options = CORE_SPEND_CATEGORIES,
            optionLabel = { it },
            onSelect = { chosen ->
                if (chosen != null && chosen != selectedCategory) {
                    selectedCategory = chosen
                    saveRule = true
                }
            },
            prefixLabel = "Category",
            size = TuduPillSize.SM,
            fillWidth = true,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "Save category rule for merchant",
                style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                modifier = Modifier.weight(1f),
            )
            TuduSwitch(
                checked = saveRule,
                onCheckedChange = { saveRule = it },
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 1-tap Approve / Exclude / Dismiss row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TuduButton(
                text = "Approve",
                style = TuduButtonStyle.PRIMARY_MONOCHROME,
                leadingGlyph = TuduIconGlyph.CHECK,
                onClick = { onApprove(selectedCategory, false, saveRule) },
                modifier = Modifier.weight(1f),
            )
            TuduButton(
                text = "Exclude",
                style = TuduButtonStyle.SECONDARY_GLASS,
                leadingGlyph = TuduIconGlyph.EXCLUDE,
                onClick = { onApprove(selectedCategory, true, saveRule) },
            )
            TuduButton(
                text = "Dismiss",
                style = TuduButtonStyle.GHOST,
                onClick = onDismiss,
            )
        }
    }
}
