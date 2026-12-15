package com.hyder.tudu.feature.spend

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduDropdownPill
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduSwitch
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.data.CORE_SPEND_CATEGORIES
import com.hyder.tudu.shared.Temporal
import kotlin.math.abs

private data class SplitDraftRow(
    val key: Int,
    val category: String,
    val amountInput: String,
)

/**
 * Bottom-anchored Liquid Glass sheet for viewing & editing a ledger transaction:
 * - Merchant label, category selector, "Save rule for future captures" (Tier 1 writeback), notes,
 *   1-tap "Exclude from Budget" toggle.
 * - Multi-Category Splits editor with live remaining-cents tabular counter.
 * - Unmerge button when the transaction was merged from a duplicate pair.
 * - Delete ghost action & Save primary button.
 */
@Composable
fun TransactionDetailSheet(
    item: SpendTransactionItem,
    onSaveEdits: (
        txIdBytes: ByteArray,
        merchantName: String,
        category: String,
        notes: String?,
        isExcludedLarge: Boolean,
        saveMerchantRule: Boolean,
    ) -> Unit,
    onSaveSplits: (txIdBytes: ByteArray, splits: List<Pair<String, Long>>) -> Unit,
    onUnmerge: (txIdOrPairId: String) -> Unit,
    onDelete: (txIdBytes: ByteArray) -> Unit,
    onClose: () -> Unit,
) {
    val colors = AppTheme.colors
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = onClose,
    )

    var merchantInput by remember(item.idHex) { mutableStateOf(item.merchantName) }
    var selectedCategory by remember(item.idHex) { mutableStateOf(item.category) }
    var saveMerchantRule by remember(item.idHex) { mutableStateOf(false) }
    var notesInput by remember(item.idHex) { mutableStateOf(item.notes.orEmpty()) }
    var isExcludedLarge by remember(item.idHex) { mutableStateOf(item.isExcludedLarge) }

    val totalTargetMinor = abs(item.homeAmountMinor)
    var nextSplitKey by remember(item.idHex) { mutableStateOf(item.splits.size + 1) }
    val splitRows = remember(item.idHex, item.splits) {
        mutableStateListOf<SplitDraftRow>().apply {
            item.splits.forEachIndexed { idx, split ->
                add(
                    SplitDraftRow(
                        key = idx + 1,
                        category = split.categoryId,
                        amountInput = formatMinorAsInputString(split.amountMinor),
                    ),
                )
            }
        }
    }

    val parsedSplitMinorList = splitRows.map { parseCadToMinor(it.amountInput) }
    val allocatedMinor = parsedSplitMinorList.sumOf { it ?: 0L }
    val remainingMinor = totalTargetMinor - allocatedMinor
    val allSplitRowsValid = splitRows.isNotEmpty() &&
        parsedSplitMinorList.all { it != null && it > 0L } &&
        remainingMinor == 0L
    val canSaveSplits = (splitRows.isEmpty() && item.splits.isNotEmpty()) || allSplitRowsValid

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
                        .background(colors.textMuted.copy(alpha = 0.4f), CircleShape),
                )
            }

            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val amountDisplay = if (item.isRefundCredit) {
                        "+${formatCadMinor(item.homeAmountMinor, includeCurrencyCode = true)}"
                    } else {
                        "-${formatCadMinor(item.homeAmountMinor, includeCurrencyCode = true)}"
                    }
                    BasicText(
                        text = amountDisplay,
                        style = AppTheme.typography.headlineLg.tabular().copy(
                            color = if (item.isRefundCredit) colors.financeSafe else colors.textPrimary,
                        ),
                    )
                    BasicText(
                        text = "${Temporal.formatShortDate(item.logicalDate)} · ${item.sourceLabel}" +
                            if (item.isRefundCredit) " · Refund" else "",
                        style = AppTheme.typography.labelMd.tabular().copy(color = colors.textMuted),
                    )
                }
                TuduButton(
                    text = "Close",
                    style = TuduButtonStyle.GHOST,
                    onClick = onClose,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Merchant Name
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        text = "MERCHANT",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    TuduTextField(
                        value = merchantInput,
                        onValueChange = { merchantInput = it },
                        placeholder = "Merchant name",
                        singleLine = true,
                    )
                }

                // Category Selector
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        text = "CATEGORY",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CORE_SPEND_CATEGORIES.forEach { category ->
                            val isSelected = selectedCategory.equals(category, ignoreCase = true)
                            TuduChip(
                                text = category,
                                style = if (isSelected) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                                onClick = {
                                    if (!category.equals(item.category, ignoreCase = true)) {
                                        saveMerchantRule = true
                                    }
                                    selectedCategory = category
                                },
                            )
                        }
                    }
                }

                // Save Merchant Rule Toggle (Tier 1 writeback)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = "Save rule for future captures",
                            style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                        )
                        BasicText(
                            text = "Always classify ${merchantInput.trim().ifEmpty { item.merchantName }} as $selectedCategory",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                        )
                    }
                    TuduSwitch(
                        checked = saveMerchantRule,
                        onCheckedChange = { saveMerchantRule = it },
                    )
                }

                // Notes
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        text = "NOTES",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    TuduTextField(
                        value = notesInput,
                        onValueChange = { notesInput = it },
                        placeholder = "Optional notes...",
                        singleLine = false,
                        maxLines = 3,
                    )
                }

                // Exclude from Budget Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = "Exclude from Budget",
                            style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                        )
                        BasicText(
                            text = "Move to Excluded Large Purchases drawer so operating pace stays clean",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                        )
                    }
                    TuduSwitch(
                        checked = isExcludedLarge,
                        onCheckedChange = { isExcludedLarge = it },
                    )
                }

                // Multi-Category Splits Editor
                TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TuduIcon(glyph = TuduIconGlyph.SPLIT, tint = colors.accentPrimary, size = 16.dp)
                            BasicText(
                                text = "Multi-Category Splits",
                                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                            )
                        }
                        TuduChip(
                            text = "+ Add Split",
                            style = TuduChipStyle.GLASS_PILL,
                            onClick = {
                                val nextAmount = if (splitRows.isEmpty()) {
                                    val firstHalf = totalTargetMinor / 2L
                                    val secondHalf = totalTargetMinor - firstHalf
                                    val k1 = nextSplitKey++
                                    val k2 = nextSplitKey++
                                    splitRows.add(SplitDraftRow(k1, selectedCategory, formatMinorAsInputString(firstHalf)))
                                    val altCat = CORE_SPEND_CATEGORIES.firstOrNull { it != selectedCategory } ?: "Other"
                                    splitRows.add(SplitDraftRow(k2, altCat, formatMinorAsInputString(secondHalf)))
                                    return@TuduChip
                                } else {
                                    remainingMinor.coerceAtLeast(0L)
                                }
                                val key = nextSplitKey++
                                splitRows.add(
                                    SplitDraftRow(
                                        key = key,
                                        category = "Other",
                                        amountInput = if (nextAmount > 0L) formatMinorAsInputString(nextAmount) else "",
                                    ),
                                )
                            },
                        )
                    }

                    if (splitRows.isEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        BasicText(
                            text = "Split a receipt across multiple categories (e.g. Costco Groceries + Household). Split amounts must sum exactly to ${formatCadMinor(totalTargetMinor)}.",
                            style = AppTheme.typography.bodySm.tabular().copy(color = colors.textSecondary),
                        )
                    } else {
                        Spacer(modifier = Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            splitRows.forEachIndexed { index, row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TuduDropdownPill(
                                        label = row.category,
                                        options = CORE_SPEND_CATEGORIES,
                                        optionLabel = { it },
                                        onSelect = { cat ->
                                            splitRows[index] = row.copy(category = cat)
                                        },
                                        modifier = Modifier.weight(1.25f),
                                        fillWidth = true,
                                    )
                                    TuduTextField(
                                        value = row.amountInput,
                                        onValueChange = { next ->
                                            if (next.length <= 10 && next.all { it.isDigit() || it == '.' || it == ',' }) {
                                                splitRows[index] = row.copy(amountInput = next)
                                            }
                                        },
                                        placeholder = "0.00",
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(0.95f),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .clickable(
                                                interactionSource = remember(row.key) { MutableInteractionSource() },
                                                indication = null,
                                                role = Role.Button,
                                                onClick = { splitRows.removeAt(index) },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        TuduIcon(glyph = TuduIconGlyph.CLOSE, tint = colors.textMuted, size = 14.dp)
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        val remColor = when {
                            remainingMinor == 0L -> colors.financeSafe
                            remainingMinor > 0L -> colors.financeWarn
                            else -> colors.financeOver
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = if (remainingMinor == 0L) {
                                    "Exact match · ${formatCadMinor(totalTargetMinor)}"
                                } else {
                                    "Remaining: ${formatCadMinor(remainingMinor)}"
                                },
                                style = AppTheme.typography.labelMd.tabular().copy(color = remColor),
                            )
                            TuduButton(
                                text = "Save Splits",
                                style = TuduButtonStyle.SECONDARY_GLASS,
                                enabled = canSaveSplits,
                                onClick = {
                                    val pairs = splitRows.mapNotNull { r ->
                                        val minor = parseCadToMinor(r.amountInput) ?: return@mapNotNull null
                                        r.category to minor
                                    }
                                    onSaveSplits(item.idBytes, pairs)
                                },
                            )
                        }
                    }

                    if (splitRows.isEmpty() && item.splits.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        TuduButton(
                            text = "Clear Saved Splits",
                            style = TuduButtonStyle.GHOST,
                            onClick = { onSaveSplits(item.idBytes, emptyList()) },
                        )
                    }
                }

                // Unmerge section when transaction came from a merged duplicate pair
                if (item.isMerged) {
                    TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                BasicText(
                                    text = "Merged Duplicate Capture",
                                    style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                                )
                                BasicText(
                                    text = "Separate this transaction back into two pending captures in Inbox",
                                    style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            TuduButton(
                                text = "Unmerge",
                                style = TuduButtonStyle.SECONDARY_GLASS,
                                leadingGlyph = TuduIconGlyph.UNMERGE,
                                onClick = { onUnmerge(item.pairId ?: item.idHex) },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
            }

            // Bottom Action Row: Delete Ghost + Save Primary
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TuduButton(
                    text = "Delete",
                    style = TuduButtonStyle.GHOST,
                    leadingGlyph = TuduIconGlyph.TRASH,
                    onClick = { onDelete(item.idBytes) },
                )
                TuduButton(
                    text = "Save",
                    style = TuduButtonStyle.PRIMARY_MONOCHROME,
                    enabled = merchantInput.trim().isNotEmpty(),
                    onClick = {
                        onSaveEdits(
                            item.idBytes,
                            merchantInput.trim(),
                            selectedCategory,
                            notesInput.trim().takeIf { it.isNotEmpty() },
                            isExcludedLarge,
                            saveMerchantRule,
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
